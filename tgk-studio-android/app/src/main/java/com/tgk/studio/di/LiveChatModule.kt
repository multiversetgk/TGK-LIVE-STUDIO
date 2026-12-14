package com.tgk.studio.di

import com.tgk.studio.domain.interaction.ChatPlatformSource
import com.tgk.studio.domain.interaction.LiveChatPlatformProvider
import com.tgk.studio.integrations.facebook.FacebookLiveChatProvider
import com.tgk.studio.integrations.youtube.YouTubeLiveChatProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Official live chat providers, looked up by platform. */
@Module
@InstallIn(SingletonComponent::class)
object LiveChatModule {
    @Provides
    @Singleton
    fun provideChatProviders(
        youtube: YouTubeLiveChatProvider,
        facebook: FacebookLiveChatProvider,
    ): Map<ChatPlatformSource, @JvmSuppressWildcards LiveChatPlatformProvider> = mapOf(
        ChatPlatformSource.YOUTUBE to youtube,
        ChatPlatformSource.FACEBOOK_LIVE to facebook,
    )
}
