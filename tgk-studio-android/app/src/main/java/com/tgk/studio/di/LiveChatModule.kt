package com.tgk.studio.di

import com.tgk.studio.domain.interaction.ChatPlatformSource
import com.tgk.studio.domain.interaction.LiveChatPlatformProvider
import com.tgk.studio.integrations.facebook.FacebookLiveChatProvider
import com.tgk.studio.integrations.youtube.YouTubeLiveChatProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import javax.inject.Singleton

/** Official live chat providers, looked up by platform. */
@Module
@InstallIn(SingletonComponent::class)
object LiveChatModule {
    @Provides
    @Singleton
    fun provideChatProviders(
        httpClient: OkHttpClient,
    ): Map<ChatPlatformSource, @JvmSuppressWildcards LiveChatPlatformProvider> = mapOf(
        ChatPlatformSource.YOUTUBE to YouTubeLiveChatProvider(httpClient),
        ChatPlatformSource.FACEBOOK_LIVE to FacebookLiveChatProvider(httpClient),
    )
}
