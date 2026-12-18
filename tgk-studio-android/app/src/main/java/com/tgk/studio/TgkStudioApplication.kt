package com.tgk.studio

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class TgkStudioApplication : Application() {
    @Inject lateinit var overlayLayoutStore: OverlayLayoutStore

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        com.tgk.studio.core.ui.settings.TgkSettings.applyLanguage(this)
        // Hilt injects fields in super.onCreate(); restore the saved overlay layouts before any screen reads them.
        overlayLayoutStore.start()
    }
}
