package com.tgk.studio.engine

import com.tgk.studio.core.coroutines.DispatcherProvider
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.security.KeystoreSecretStore
import com.tgk.studio.domain.multioutput.DestinationAdapter
import com.tgk.studio.domain.multioutput.DestinationAdapterRegistry
import com.tgk.studio.domain.multioutput.EncoderHardwareLimitsProvider
import com.tgk.studio.domain.multioutput.EncoderPipelineFactory
import com.tgk.studio.domain.multioutput.EncoderProfileManager
import com.tgk.studio.domain.multioutput.MasterCaptureController
import com.tgk.studio.domain.multioutput.MultiOutputEngine
import com.tgk.studio.domain.multioutput.OutputCapacityManager
import com.tgk.studio.domain.multioutput.OutputSessionManager
import com.tgk.studio.domain.multioutput.OutputTransportFactory
import com.tgk.studio.domain.multioutput.StreamSecretDecryptor
import com.tgk.studio.domain.multioutput.StreamSecretProtector
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class MultiOutputBindModule {
    @Binds
    @Singleton
    abstract fun bindMasterCaptureController(
        impl: AndroidMultiOutputMasterCapture,
    ): MasterCaptureController

    @Binds
    @Singleton
    abstract fun bindScenePreviewController(
        impl: AndroidScenePreviewController,
    ): com.tgk.studio.domain.multioutput.ScenePreviewController

    @Binds
    @Singleton
    abstract fun bindMultiOutputEngine(
        impl: OutputSessionManager,
    ): MultiOutputEngine
}

@Module
@InstallIn(SingletonComponent::class)
object MultiOutputProvideModule {

    @Provides
    @Singleton
    fun provideDestinationAdapterRegistry(
        adapters: Set<@JvmSuppressWildcards DestinationAdapter>,
    ): DestinationAdapterRegistry = DestinationAdapterRegistry(adapters)

    @Provides
    @Singleton
    fun provideEncoderProfileManager(): EncoderProfileManager = EncoderProfileManager()

    @Provides
    @Singleton
    fun provideOutputCapacityManager(
        limitsProvider: EncoderHardwareLimitsProvider,
        profileManager: EncoderProfileManager,
    ): OutputCapacityManager = OutputCapacityManager(
        limitsProvider = limitsProvider,
        profileManager = profileManager,
    )

    @Provides
    @Singleton
    fun provideStreamSecretDecryptor(
        secretStore: KeystoreSecretStore,
    ): StreamSecretDecryptor = object : StreamSecretDecryptor {
        override fun decrypt(alias: String, encryptedPayload: String): TgkResult<String> =
            secretStore.decrypt(alias, encryptedPayload)
    }

    @Provides
    @Singleton
    fun provideStreamSecretProtector(
        secretStore: KeystoreSecretStore,
    ): StreamSecretProtector = object : StreamSecretProtector {
        override fun encryptStreamKey(alias: String, plainStreamKey: String): TgkResult<String> =
            secretStore.encrypt(alias, plainStreamKey)
    }

    @Provides
    @Singleton
    fun provideDestinationPersistence(
        @dagger.hilt.android.qualifiers.ApplicationContext context: android.content.Context,
    ): com.tgk.studio.domain.multioutput.DestinationPersistence = FileDestinationPersistence(context)

    @Provides
    @Singleton
    fun provideOutputSessionManager(
        adapterRegistry: DestinationAdapterRegistry,
        profileManager: EncoderProfileManager,
        capacityManager: OutputCapacityManager,
        masterCapture: MasterCaptureController,
        encoderPipelineFactory: EncoderPipelineFactory,
        transportFactory: OutputTransportFactory,
        secretDecryptor: StreamSecretDecryptor,
        dispatchers: DispatcherProvider,
        persistence: com.tgk.studio.domain.multioutput.DestinationPersistence,
    ): OutputSessionManager = OutputSessionManager(
        adapterRegistry = adapterRegistry,
        profileManager = profileManager,
        capacityManager = capacityManager,
        masterCapture = masterCapture,
        encoderPipelineFactory = encoderPipelineFactory,
        transportFactory = transportFactory,
        secretDecryptor = secretDecryptor,
        ioDispatcher = dispatchers.io,
        defaultDispatcher = dispatchers.default,
        persistence = persistence,
    )
}
