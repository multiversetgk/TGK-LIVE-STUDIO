package com.tgk.studio.core.audio.di

import com.tgk.studio.core.audio.AndroidAudioMixerEngine
import com.tgk.studio.domain.audio.AudioMixerEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AudioModule {
    @Binds
    @Singleton
    abstract fun bindAudioMixerEngine(impl: AndroidAudioMixerEngine): AudioMixerEngine
}
