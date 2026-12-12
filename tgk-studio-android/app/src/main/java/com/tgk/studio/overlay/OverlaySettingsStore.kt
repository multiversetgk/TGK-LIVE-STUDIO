package com.tgk.studio.overlay

import android.content.Context
import android.content.SharedPreferences
import com.tgk.studio.feature.settings.overlay.OverlayPanelSize
import com.tgk.studio.feature.settings.overlay.OverlayPrefs
import com.tgk.studio.feature.settings.overlay.OverlaySettingsGateway
import com.tgk.studio.feature.settings.overlay.OverlayTab
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Persists the floating-overlay look & behaviour so it survives restarts. */
@Singleton
class OverlaySettingsStore @Inject constructor(
    @ApplicationContext context: Context,
) : OverlaySettingsGateway {

    private val store: SharedPreferences? =
        runCatching { context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE) }.getOrNull()

    private val _prefs = MutableStateFlow(load())
    override val prefs: StateFlow<OverlayPrefs> = _prefs.asStateFlow()

    override fun update(transform: (OverlayPrefs) -> OverlayPrefs) {
        val next = sanitize(transform(_prefs.value))
        _prefs.value = next
        runCatching {
            store?.edit()
                ?.putBoolean(KEY_ENABLED, next.enabledDuringLive)
                ?.putInt(KEY_OPACITY, next.opacityPercent)
                ?.putString(KEY_SIZE, next.size.name)
                ?.putStringSet(KEY_HIDDEN, next.hiddenTabs.map { it.name }.toSet())
                ?.putInt(KEY_AUTO_OFF, next.privacyAutoOffSec)
                ?.apply()
        }
    }

    private fun load(): OverlayPrefs {
        val s = store ?: return OverlayPrefs()
        return sanitize(
            OverlayPrefs(
                enabledDuringLive = s.getBoolean(KEY_ENABLED, true),
                opacityPercent = s.getInt(KEY_OPACITY, OverlayPrefs().opacityPercent),
                size = runCatching { OverlayPanelSize.valueOf(s.getString(KEY_SIZE, null).orEmpty()) }
                    .getOrDefault(OverlayPanelSize.MEDIUM),
                hiddenTabs = s.getStringSet(KEY_HIDDEN, emptySet()).orEmpty()
                    .mapNotNull { name -> runCatching { OverlayTab.valueOf(name) }.getOrNull() }
                    .toSet(),
                privacyAutoOffSec = s.getInt(KEY_AUTO_OFF, 0),
            ),
        )
    }

    private fun sanitize(p: OverlayPrefs) = p.copy(
        opacityPercent = p.opacityPercent.coerceIn(OverlayPrefs.MIN_OPACITY, OverlayPrefs.MAX_OPACITY),
        privacyAutoOffSec = p.privacyAutoOffSec.coerceAtLeast(0),
    )

    private companion object {
        const val PREFS_FILE = "tgk_overlay_settings"
        const val KEY_ENABLED = "enabled_during_live"
        const val KEY_OPACITY = "opacity"
        const val KEY_SIZE = "size"
        const val KEY_HIDDEN = "hidden_tabs"
        const val KEY_AUTO_OFF = "privacy_auto_off_sec"
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class OverlaySettingsModule {
    @Binds
    abstract fun bindOverlaySettingsGateway(impl: OverlaySettingsStore): OverlaySettingsGateway
}
