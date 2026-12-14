package com.tgk.studio

import android.content.Context
import com.tgk.studio.core.logging.StreamKeyRedactor
import java.io.File

/**
 * Tiny on-device crash recorder. The last uncaught exception is written (redacted, shortened) to a private
 * file and shown once on the next launch, so a crash can be diagnosed from a screenshot without adb/logcat.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"
    private const val MAX_CHARS = 3500

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val text = StreamKeyRedactor.redact(
                    "Thread: ${thread.name}\n" + android.util.Log.getStackTraceString(error),
                ).take(MAX_CHARS)
                File(app.filesDir, FILE).writeText(text)
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Returns the saved crash text (and clears it) or null when the last run ended normally. */
    fun consume(context: Context): String? = runCatching {
        val f = File(context.applicationContext.filesDir, FILE)
        if (!f.exists()) null else f.readText().also { f.delete() }
    }.getOrNull()
}
