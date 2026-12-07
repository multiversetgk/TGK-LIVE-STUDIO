package com.tgk.studio.core.security.di

import com.tgk.studio.core.security.AndroidKeystorePlatformTokenStore
import com.tgk.studio.core.security.AndroidKeystoreSecretStore
import com.tgk.studio.core.security.KeystoreSecretStore
import com.tgk.studio.domain.platform.PlatformTokenStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {
    @Binds
    @Singleton
    abstract fun bindKeystoreSecretStore(
        impl: AndroidKeystoreSecretStore,
    ): KeystoreSecretStore

    @Binds
    @Singleton
    abstract fun bindPlatformTokenStore(
        impl: AndroidKeystorePlatformTokenStore,
    ): PlatformTokenStore
}
