package com.tgk.studio.di

import com.tgk.studio.core.media.codec.AndroidConcurrentEncoderPreflightProbe
import com.tgk.studio.domain.multioutput.ConcurrentEncoderPreflightProbe
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Real-device test: can this phone run two H.264 encoders at once (needed for 16:9 + 9:16)? */
@Module
@InstallIn(SingletonComponent::class)
abstract class EncoderPreflightModule {
    @Binds
    abstract fun bindPreflight(impl: AndroidConcurrentEncoderPreflightProbe): ConcurrentEncoderPreflightProbe
}
