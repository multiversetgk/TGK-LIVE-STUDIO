package com.tgk.studio.feature.livestudio

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import kotlinx.coroutines.delay

/**
 * "Focus mode": before a heavy game goes live, asks Android to drop the BACKGROUND processes of every other app so the
 * game, the emulator and TGK keep the RAM. Android does not let one app force-stop another, so apps that are on screen,
 * playing through a foreground service, or restarted by the system can come back; this only clears what is cached.
 */
object FocusBooster {
    data class Result(val closedApps: Int, val freedMb: Long, val strong: Boolean = false)

    const val PREFS = "tgk_live_prefs"
    const val KEY_ENABLED = "focus_mode"
    const val KEY_LAST_GAME = "last_game_pkg"
    const val KEY_LAST_NOTE = "focus_last_note"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, on).apply()
    }

    fun lastNote(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_NOTE, null)

    /** Apps that must never be touched: this app, the game, the launcher, keyboard, phone and SMS apps. */
    private fun protectedPackages(context: Context, keep: Set<String>): Set<String> {
        val pm = context.packageManager
        val out = HashSet<String>(keep)
        out += context.packageName
        runCatching {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.let { out += it }
        }
        runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore('/')?.takeIf { it.isNotBlank() }?.let { out += it }
        }
        runCatching {
            (context.getSystemService(Context.TELECOM_SERVICE) as? android.telecom.TelecomManager)
                ?.defaultDialerPackage?.let { out += it }
        }
        runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(context)?.let { out += it } }
        out += "com.android.systemui"
        out += "com.google.android.gms"
        out += ShizukuCleaner.SHIZUKU_PACKAGE   // stopping the helper would switch Strong clean off
        return out
    }

    @Suppress("DEPRECATION")
    suspend fun boost(context: Context, keep: Set<String>): Result {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val protectedSet = protectedPackages(app, keep)
        val pm = app.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val targets = runCatching { pm.queryIntentActivities(launcher, 0) }.getOrDefault(emptyList())
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { ai ->
                ai.packageName !in protectedSet &&
                    !ai.packageName.startsWith("com.tgk.") &&   // TGK RETRO and other TGK apps are the game / the tools
                    // Pure system apps stay; user apps and updated ones (YouTube, Chrome, ...) are the big RAM users.
                    ((ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)
            }
        val before = availMb(am)
        var closed = 0
        var strong = false
        // Strong clean first (real "Force stop" through Shizuku); the normal clean is the fallback / the extra pass.
        if (ShizukuCleaner.state() == ShizukuCleaner.State.READY) {
            val n = ShizukuCleaner.forceStop(targets.map { it.packageName })
            if (n > 0) { closed = n; strong = true }
        }
        if (!strong) {
            for (ai in targets) {
                if (runCatching { am.killBackgroundProcesses(ai.packageName) }.isSuccess) closed++
            }
        }
        delay(if (strong) 1500 else 900)
        val freed = (availMb(am) - before).coerceAtLeast(0L)
        val result = Result(closed, freed, strong)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAST_NOTE, "${result.closedApps}|${result.freedMb}|${if (strong) 1 else 0}")
            .apply()
        return result
    }

    private fun availMb(am: ActivityManager): Long {
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.availMem / (1024L * 1024L)
    }
}
