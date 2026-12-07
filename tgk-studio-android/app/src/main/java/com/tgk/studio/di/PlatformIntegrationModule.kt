package com.tgk.studio.di

import android.os.Build
import com.tgk.studio.domain.creator.CreatorStudioManager
import com.tgk.studio.domain.gaming.GamingScreencastController
import com.tgk.studio.domain.platform.PlatformAdapter
import com.tgk.studio.domain.platform.PlatformAdapterRegistry
import com.tgk.studio.domain.studio.BroadcastPreparationService
import com.tgk.studio.domain.studio.StudioOverlayService
import com.tgk.studio.domain.studio.StudioSceneService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Provides [PlatformAdapterRegistry] and shared studio composition, preparation & gaming screencast
 * services across all Hilt feature ViewModels and BroadcastForegroundService.
 */
@Module
@InstallIn(SingletonComponent::class)
object PlatformIntegrationModule {

    @Provides
    @Singleton
    fun providePlatformAdapterRegistry(
        adapters: Set<@JvmSuppressWildcards PlatformAdapter>,
    ): PlatformAdapterRegistry = PlatformAdapterRegistry(adapters)

    @Provides
    @Singleton
    fun provideStudioSceneService(): StudioSceneService = StudioSceneService()

    @Provides
    @Singleton
    fun provideStudioOverlayService(): StudioOverlayService = StudioOverlayService()

    @Provides
    @Singleton
    fun provideBroadcastPreparationService(): BroadcastPreparationService = BroadcastPreparationService()

    @Provides
    @Singleton
    fun provideGamingScreencastController(): GamingScreencastController =
        GamingScreencastController(initialApiLevel = Build.VERSION.SDK_INT)

    @Provides
    @Singleton
    fun provideCreatorStudioManager(): CreatorStudioManager = CreatorStudioManager()
}
