package com.tgk.studio.core.i18n

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** App languages. English is the default; Hinglish (Hindi written in English letters) is selectable in Settings. */
enum class TgkLanguage(val code: String, val label: String) {
    ENGLISH("en", "English"),
    HINGLISH("hinglish", "Hinglish"),
    ;

    companion object {
        fun fromCode(code: String?): TgkLanguage = entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}

/**
 * Tiny runtime translator: every user-facing text is written as `TgkI18n.t("English", "Hinglish")`.
 * The chosen language is applied when the app starts and the screen is recreated after a switch, so plain
 * calls work everywhere (UI, view models, services) without Context.
 */
object TgkI18n {
    private val _language = MutableStateFlow(TgkLanguage.ENGLISH)
    val language: StateFlow<TgkLanguage> = _language

    fun setLanguage(language: TgkLanguage) {
        _language.value = language
    }

    fun t(en: String, hinglish: String): String =
        if (_language.value == TgkLanguage.HINGLISH) hinglish else en
}
