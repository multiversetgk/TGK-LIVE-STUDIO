package com.tgk.studio.core.media.di

import com.tgk.studio.core.media.codec.AndroidEncoderHardwareLimitsProvider
import com.tgk.studio.core.media.codec.AndroidEncoderPipelineFactory
import com.tgk.studio.core.media.codec.AndroidMediaCodecCapabilityProvider
import com.tgk.studio.core.media.codec.EncoderCapabilityProvider
import com.tgk.studio.core.media.gl.GlEsVideoCompositor
import com.tgk.studio.core.media.gl.VideoCompositor
import com.tgk.studio.domain.multioutput.EncoderHardwareLimitsProvider
import com.tgk.studio.domain.multioutput.EncoderPipelineFactory
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class MediaBindModule {
    @Binds
    @Singleton
    abstract fun bindEncoderCapabilityProvider(
        impl: AndroidMediaCodecCapabilityProvider,
    ): EncoderCapabilityProvider

    @Binds
    @Singleton
    abstract fun bindEncoderHardwareLimitsProvider(
        impl: AndroidEncoderHardwareLimitsProvider,
    ): EncoderHardwareLimitsProvider

    @Binds
    @Singleton
    abstract fun bindEncoderPipelineFactory(
        impl: AndroidEncoderPipelineFactory,
    ): EncoderPipelineFactory
}

@Module
@InstallIn(SingletonComponent::class)
object MediaProvideModule {
    @Provides
    fun provideVideoCompositor(): VideoCompositor = GlEsVideoCompositor()
}
