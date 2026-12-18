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

    /**
     * Ask Android for the entire screen (default on). TGK opens the chosen game itself after the permission, so a
     * single-app capture would otherwise be locked to TGK (or a game that is not open yet) and show a blank picture.
     */
    fun captureEntireScreen(context: Context): Boolean = prefs(context).getBoolean(CAPTURE_ENTIRE_SCREEN, true)
    fun setCaptureEntireScreen(context: Context, on: Boolean) = prefs(context).edit().putBoolean(CAPTURE_ENTIRE_SCREEN, on).apply()
}
