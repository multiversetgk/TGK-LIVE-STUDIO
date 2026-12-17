package com.tgk.studio.feature.livestudio

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Marks moments during a live/recording; saved as a YouTube-chapters style text list. */
object StreamMarkers {
    fun formatElapsed(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        return "%02d:%02d:%02d".format(Locale.US, total / 3600, (total % 3600) / 60, total % 60)
    }

    /** "00:00:00 Start" first (YouTube chapters need it), then one line per marker. */
    fun toText(markersMs: List<Long>): String = buildString {
        appendLine("00:00:00 Start")
        markersMs.sorted().forEachIndexed { i, ms -> appendLine("${formatElapsed(ms)} Marker ${i + 1}") }
    }

    /** Writes the list next to the recordings. Returns the file, or null if nothing to save / write failed. */
    fun save(dir: File, markersMs: List<Long>): File? {
        if (markersMs.isEmpty()) return null
        return runCatching {
            dir.mkdirs()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            File(dir, "TGK_markers_$stamp.txt").also { it.writeText(toText(markersMs)) }
        }.getOrNull()
    }
}
