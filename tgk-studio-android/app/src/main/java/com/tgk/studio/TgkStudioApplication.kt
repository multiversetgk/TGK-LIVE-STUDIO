package com.tgk.studio

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class TgkStudioApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        com.tgk.studio.core.ui.settings.TgkSettings.applyLanguage(this)
    }
}
