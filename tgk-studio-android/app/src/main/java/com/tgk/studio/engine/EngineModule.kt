package com.tgk.studio.engine

import com.tgk.studio.domain.streaming.MediaEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class EngineModule {
    @Binds
    @Singleton
    abstract fun bindMediaEngine(impl: TgkMediaEngine): MediaEngine
}
