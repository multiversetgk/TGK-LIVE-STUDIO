package com.tgk.studio.integrations.rtmp

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.media.codec.EncodedAudioPacket
import com.tgk.studio.core.media.codec.EncodedVideoPacket
import com.tgk.studio.core.result.TgkResult
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Real-server interop: pushes a synthetic 10s H.264 + AAC stream through [RtmpSocketTransport] into an
 * actual RTMP server (ffmpeg in listen mode) and checks what the server really received.
 * Skipped when ffmpeg is not installed. Writes a human-readable report to build/reports/rtmp-interop.txt.
 *
 * Video PTS and audio PTS deliberately use unrelated clocks (like the phone does).
 */
class RtmpFfmpegInteropTest {

    private fun run(vararg cmd: String, timeoutSec: Long = 60): Pair<Int, String> {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) { p.destroyForcibly(); return -1 to out }
        return p.exitValue() to out
    }

    private fun nals(d: ByteArray): List<ByteArray> {
        val st = ArrayList<Int>(); var i = 0
        while (i + 3 < d.size) {
            if (d[i] == 0.toByte() && d[i + 1] == 0.toByte() && d[i + 2] == 1.toByte()) { st += i; i += 3 }
            else if (d[i] == 0.toByte() && d[i + 1] == 0.toByte() && d[i + 2] == 0.toByte() && d[i + 3] == 1.toByte()) { st += i; i += 4 }
            else i++
        }
        return st.mapIndexed { k, s -> d.copyOfRange(s, if (k + 1 < st.size) st[k + 1] else d.size) }
    }

    private fun nalType(n: ByteArray): Int = n[if (n[2] == 1.toByte()) 3 else 4].toInt() and 0x1f

    @Test
    fun `ffmpeg rtmp server receives video and audio from RtmpSocketTransport`() = runBlocking {
        assumeTrue("ffmpeg not installed", runCatching { run("ffmpeg", "-version").first == 0 }.getOrDefault(false))
        val report = StringBuilder()
        val reportFile = File("build/reports/rtmp-interop.txt").also { it.parentFile.mkdirs() }
        try {
            val dir = File("build/interop").also { it.mkdirs() }
            val v = File(dir, "v.h264"); val a = File(dir, "a.aac"); val out = File(dir, "out.flv")
            out.delete()
            val g1 = run("ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", "testsrc=size=1280x720:rate=30", "-t", "10",
                "-pix_fmt", "yuv420p", "-c:v", "libx264", "-profile:v", "baseline", "-preset", "veryfast", "-g", "60",
                "-b:v", "4000k", "-bsf:v", "h264_mp4toannexb", "-f", "h264", v.path)
            val g2 = run("ffmpeg", "-y", "-loglevel", "error", "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=44100", "-t", "10",
                "-ac", "2", "-c:a", "aac", "-b:a", "128k", "-f", "adts", a.path)
            assertThat(g1.first).isEqualTo(0); assertThat(g2.first).isEqualTo(0)

            val all = nals(v.readBytes())
            val cfg = all.filter { nalType(it) == 7 || nalType(it) == 8 }.take(2).fold(ByteArray(0)) { x, y -> x + y }
            val frames = all.filter { nalType(it) == 1 || nalType(it) == 5 }
            val aac = a.readBytes(); val ad = ArrayList<ByteArray>(); var p = 0; var asc = ByteArray(0)
            while (p + 7 < aac.size) {
                val len = ((aac[p + 3].toInt() and 3) shl 11) or ((aac[p + 4].toInt() and 0xff) shl 3) or ((aac[p + 5].toInt() and 0xff) shr 5)
                if (asc.isEmpty()) {
                    val fi = (aac[p + 2].toInt() shr 2) and 0xf
                    val ch = ((aac[p + 2].toInt() and 1) shl 2) or ((aac[p + 3].toInt() and 0xff) shr 6)
                    val b = (2 shl 11) or (fi shl 7) or (ch shl 3)
                    asc = byteArrayOf((b shr 8).toByte(), b.toByte())
                }
                ad += aac.copyOfRange(p + 7, p + len); p += len
            }
            report.appendLine("input: videoFrames=${frames.size} audioFrames=${ad.size} spsPpsBytes=${cfg.size}")

            val port = ServerSocket(0).use { it.localPort }
            val rx = ProcessBuilder("ffmpeg", "-y", "-loglevel", "info", "-listen", "1", "-i", "rtmp://127.0.0.1:$port/live/testkey",
                "-c", "copy", "-f", "flv", out.path).redirectErrorStream(true).start()
            val rxLog = StringBuffer()
            Thread { rx.inputStream.bufferedReader().forEachLine { rxLog.appendLine(it) } }.also { it.isDaemon = true }.start()
            delay(2000)

            val t = RtmpSocketTransport(ioDispatcher = Dispatchers.IO)
            val conn = t.connect("rtmp://127.0.0.1:$port/live", "testkey")
            report.appendLine("connect: ${if (conn is TgkResult.Success) "OK" else conn.toString()}")
            assertThat(conn).isInstanceOf(TgkResult.Success::class.java)

            val vBase = 7_000_000_000L; val aBase = System.nanoTime() / 1000
            report.appendLine("send cfg video: ${t.sendVideo(EncodedVideoPacket(cfg, vBase, false, true))}")
            report.appendLine("send cfg audio: ${t.sendAudio(EncodedAudioPacket(asc, aBase, true))}")
            val start = System.currentTimeMillis(); var ai = 0; var vFail = 0
            for ((i, f) in frames.withIndex()) {
                val vt = i * 1_000_000L / 30
                val isKey = nalType(f) == 5
                if (t.sendVideo(EncodedVideoPacket(f, vBase + vt, isKey, false)) is TgkResult.Failure) { vFail++; break }
                while (ai < ad.size && ai * 1_024_000_000L / 44100 <= vt) {
                    t.sendAudio(EncodedAudioPacket(ad[ai], aBase + ai * 1_024_000_000L / 44100, false)); ai++
                }
                val wait = start + vt / 1000 + 33 - System.currentTimeMillis()
                if (wait > 0) delay(wait)
            }
            report.appendLine("sent: wallMs=${System.currentTimeMillis() - start} audioSent=$ai videoSendFailures=$vFail")
            delay(1000)
            t.disconnect()
            if (!rx.waitFor(20, TimeUnit.SECONDS)) rx.destroyForcibly()
            report.appendLine("ffmpeg server exit=${rx.exitValue()} outBytes=${out.length()}")
            report.appendLine("--- ffmpeg server log (tail) ---")
            report.appendLine(rxLog.toString().lines().takeLast(25).joinToString("\n"))

            val probe = run("ffprobe", "-v", "error", "-count_packets", "-show_entries",
                "stream=codec_type,codec_name,nb_read_packets,width,height,duration", "-of", "default=nw=1", out.path)
            report.appendLine("--- ffprobe of what the server received ---")
            report.appendLine(probe.second)
            val vPk = Regex("""codec_type=video\s+[\s\S]*?nb_read_packets=(\d+)""").find(probe.second)?.groupValues?.get(1)?.toIntOrNull()
                ?: Regex("""nb_read_packets=(\d+)[\s\S]*?codec_type=video""").find(probe.second)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val aPk = Regex("""codec_type=audio[\s\S]*?nb_read_packets=(\d+)""").find(probe.second)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            report.appendLine("parsed: videoPackets=$vPk audioPackets=$aPk")
            val verdict = vPk >= frames.size * 9 / 10 && aPk >= ad.size * 9 / 10
            report.appendLine("VERDICT: ${if (verdict) "PASS - server received video and audio" else "FAIL - media missing at server"}")
            assertThat(vPk).isAtLeast(frames.size * 9 / 10)
            assertThat(aPk).isAtLeast(ad.size * 9 / 10)
        } catch (t: Throwable) {
            report.appendLine("EXCEPTION: $t")
            throw t
        } finally {
            reportFile.writeText(report.toString())
        }
    }
}
