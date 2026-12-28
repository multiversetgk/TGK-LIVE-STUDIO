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
        recordPreviousExit(app)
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

    /**
     * Some deaths leave no Java stack trace: Android kills the app when the phone runs out of memory (a heavy
     * game next to a live stream), or a native crash / ANR happens. Android 11+ remembers why the last process ended,
     * so on the next launch that reason is written to the same file and shown with the crash text.
     */
    fun recordPreviousExit(context: Context) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return
        runCatching {
            val app = context.applicationContext
            val file = File(app.filesDir, FILE)
            if (file.exists()) return // a Java crash was already recorded
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val info = am.getHistoricalProcessExitReasons(app.packageName, 0, 1).firstOrNull() ?: return
            val prefs = app.getSharedPreferences("tgk_crashlog", Context.MODE_PRIVATE)
            if (info.timestamp <= prefs.getLong("last_exit_ts", 0L)) return
            prefs.edit().putLong("last_exit_ts", info.timestamp).apply()
            val name = when (info.reason) {
                android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY (phone ki RAM khatam, Android ne app band kiya)"
                android.app.ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED (system ne process kill kiya, aksar RAM ki wajah se)"
                android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE (native / codec crash)"
                android.app.ApplicationExitInfo.REASON_ANR -> "ANR (app atak gaya)"
                android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
                android.app.ApplicationExitInfo.REASON_CRASH -> "CRASH"
                else -> return // normal closes (user swipe, app update, ...) are not reported
            }
            val rssMb = info.rss / 1024
            val lastFreeMb = prefs.getLong("last_free_mb", -1L)
            val lastCapture = prefs.getString("last_capture_info", null)
            val extra = if (lastFreeMb >= 0L || !lastCapture.isNullOrBlank()) {
                "\nLast snapshot: freeRAM=${if (lastFreeMb >= 0L) "$lastFreeMb MB" else "?"} · ${lastCapture ?: "-"}"
            } else ""
            val text = "Android ne bataya: $name\n" +
                "Description: ${info.description ?: "-"}\n" +
                "RAM jab band hua (RSS): ${rssMb} MB, importance: ${info.importance}$extra\n" +
                "Time: ${java.text.SimpleDateFormat("dd MMM HH:mm:ss", java.util.Locale.US).format(java.util.Date(info.timestamp))}"
            file.writeText(text)
        }
    }

    /** Returns the saved crash text (and clears it) or null when the last run ended normally. */
    fun consume(context: Context): String? = runCatching {
        val f = File(context.applicationContext.filesDir, FILE)
        if (!f.exists()) null else f.readText().also { f.delete() }
    }.getOrNull()
}
