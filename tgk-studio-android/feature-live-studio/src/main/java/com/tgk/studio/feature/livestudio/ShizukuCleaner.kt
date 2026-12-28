package com.tgk.studio.feature.livestudio

import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/**
 * "Strong clean": a normal app can only ask Android to drop other apps' BACKGROUND processes (they often come back at
 * once, so almost no RAM is freed). With the free Shizuku helper app running, this app may run the same command that
 * "Force stop" in App info runs, so the other apps really stop. Everything here is optional: without Shizuku the
 * normal clean in [FocusBooster] is used.
 */
object ShizukuCleaner {
    enum class State { NOT_RUNNING, NEED_PERMISSION, READY }

    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE = 4107
    private val SAFE_NAME = Regex("^[A-Za-z0-9_.]+$")

    fun state(): State = runCatching {
        when {
            !Shizuku.pingBinder() -> State.NOT_RUNNING
            Shizuku.isPreV11() -> State.NOT_RUNNING
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> State.READY
            else -> State.NEED_PERMISSION
        }
    }.getOrDefault(State.NOT_RUNNING)

    /** Shows Shizuku's own "allow TGK Studio?" dialog. */
    fun requestPermission() {
        runCatching { Shizuku.requestPermission(REQUEST_CODE) }
    }

    /** Force-stops every package in [packages]. Returns how many Android confirmed (-1 when Shizuku could not run it). */
    suspend fun forceStop(packages: Collection<String>): Int {
        val names = packages.filter { SAFE_NAME.matches(it) }.distinct()
        if (names.isEmpty()) return 0
        if (state() != State.READY) return -1
        return withContext(Dispatchers.IO) {
            withTimeoutOrNull(30_000L) {
                runCatching {
                    // `cmd activity force-stop` is the same call as the "Force stop" button; one shell runs them all.
                    val script = "for p in ${names.joinToString(" ")}; do cmd activity force-stop \"\$p\" >/dev/null 2>&1 && echo ok; done"
                    // Shizuku keeps newProcess private (the supported way is a bound service, which needs more setup).
                    val m = Shizuku::class.java.getDeclaredMethod(
                        "newProcess",
                        Array<String>::class.java,
                        Array<String>::class.java,
                        String::class.java,
                    )
                    m.isAccessible = true
                    val process = m.invoke(null, arrayOf("sh", "-c", script), null, null) as Process
                    try {
                        process.outputStream.close()
                        val okLines = process.inputStream.bufferedReader().useLines { lines -> lines.count { it.trim() == "ok" } }
                        process.waitFor()
                        okLines
                    } finally {
                        runCatching { process.destroy() }
                    }
                }.getOrDefault(-1)
            } ?: -1
        }
    }
}
