package com.tgk.studio.core.ui.settings

import android.content.Context

/** App-wide switches that really change behaviour. Stored in one small preferences file, read where they apply. */
object TgkSettings {
    private const val FILE = "tgk_settings"
    private const val AUTO_RECONNECT = "auto_reconnect"
    private const val CONFIRM_STOP = "confirm_stop"
    private const val KEEP_SCREEN_ON = "keep_screen_on"
    private const val CHAT_ON_GAME = "chat_on_game"
    private const val LANGUAGE = "language"
    private const val CAPTURE_ENTIRE_SCREEN = "capture_entire_screen"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Re-connect a dropped live output by itself (login se live). Default on. */
    fun autoReconnect(context: Context): Boolean = prefs(context).getBoolean(AUTO_RECONNECT, true)
    fun setAutoReconnect(context: Context, on: Boolean) = prefs(context).edit().putBoolean(AUTO_RECONNECT, on).apply()

    /** Ask "Live band karein?" before ending a live. Default on. */
    fun confirmStop(context: Context): Boolean = prefs(context).getBoolean(CONFIRM_STOP, true)
    fun setConfirmStop(context: Context, on: Boolean) = prefs(context).edit().putBoolean(CONFIRM_STOP, on).apply()

    /** Keep the phone screen awake while the Live screen is open. Default on. */
    fun keepScreenOn(context: Context): Boolean = prefs(context).getBoolean(KEEP_SCREEN_ON, true)
    fun setKeepScreenOn(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEEP_SCREEN_ON, on).apply()

    /** App language: English by default, Hinglish optional. */
    fun language(context: Context): com.tgk.studio.core.i18n.TgkLanguage =
        com.tgk.studio.core.i18n.TgkLanguage.fromCode(prefs(context).getString(LANGUAGE, null))

    fun setLanguage(context: Context, language: com.tgk.studio.core.i18n.TgkLanguage) {
        prefs(context).edit().putString(LANGUAGE, language.code).apply()
        com.tgk.studio.core.i18n.TgkI18n.setLanguage(language)
    }

    /** Loads the saved language into the translator; call once at app start. */
    fun applyLanguage(context: Context) = com.tgk.studio.core.i18n.TgkI18n.setLanguage(language(context))

    /** Show viewers' live chat as a transparent overlay over the game (for the streamer). Default on. */
    fun chatOnGame(context: Context): Boolean = prefs(context).getBoolean(CHAT_ON_GAME, true)
    fun setChatOnGame(context: Context, on: Boolean) = prefs(context).edit().putBoolean(CHAT_ON_GAME, on).apply()

    /** How see-through the chat bubbles over the game are (0.1 = almost invisible .. 1 = solid). Streamer-only view. */
    fun chatOpacity(context: Context): Float = prefs(context).getFloat("chat_opacity", 0.45f)
    fun setChatOpacity(context: Context, value: Float) = prefs(context).edit().putFloat("chat_opacity", value.coerceIn(0.1f, 1f)).apply()

    /** Saved chat window rectangle in pixels (x, y, width, height); null until the streamer moves/resizes it. */
    fun chatBox(context: Context): IntArray? {
        val p = prefs(context)
        if (!p.contains("chat_box_w")) return null
        return intArrayOf(p.getInt("chat_box_x", 0), p.getInt("chat_box_y", 0), p.getInt("chat_box_w", 0), p.getInt("chat_box_h", 0))
    }
    fun setChatBox(context: Context, x: Int, y: Int, w: Int, h: Int) =
        prefs(context).edit().putInt("chat_box_x", x).putInt("chat_box_y", y).putInt("chat_box_w", w).putInt("chat_box_h", h).apply()

    /**
     * Ask Android for the entire screen (default OFF, like Prism). Off = Android's own "Share one app" picker lists the
     * running apps and the live shows only the app the streamer picked (no TGK game picker needed). On = whole screen,
     * and TGK opens the game it was told to.
     */
    fun captureEntireScreen(context: Context): Boolean {
        val p = prefs(context)
        // The old default was "entire screen" and some phones saved it. Once, move everyone to the Prism-style
        // "Share one app" picker; after that the Settings switch is respected as the user leaves it.
        if (!p.getBoolean("capture_mode_v2", false)) {
            p.edit().remove(CAPTURE_ENTIRE_SCREEN).putBoolean("capture_mode_v2", true).apply()
        }
        return p.getBoolean(CAPTURE_ENTIRE_SCREEN, false)
    }
    fun setCaptureEntireScreen(context: Context, on: Boolean) = prefs(context).edit().putBoolean(CAPTURE_ENTIRE_SCREEN, on).apply()
}
