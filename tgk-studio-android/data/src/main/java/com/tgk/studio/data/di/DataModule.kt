package com.tgk.studio.data.di

import android.content.Context
import androidx.room.Room
import com.tgk.studio.core.coroutines.DefaultDispatcherProvider
import com.tgk.studio.core.coroutines.DispatcherProvider
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.security.KeystoreSecretStore
import com.tgk.studio.data.local.SceneDao
import com.tgk.studio.data.local.SceneEntity
import com.tgk.studio.data.local.StreamDestinationDao
import com.tgk.studio.data.local.StreamDestinationEntity
import com.tgk.studio.data.local.TgkDatabase
import com.tgk.studio.domain.model.OrientationProfile
import com.tgk.studio.domain.model.PlatformType
import com.tgk.studio.domain.model.SceneDefinition
import com.tgk.studio.domain.model.StreamDestination
import com.tgk.studio.domain.repository.SceneRepository
import com.tgk.studio.domain.repository.StreamDestinationRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomStreamDestinationRepository @Inject constructor(
    private val dao: StreamDestinationDao,
    private val secretStore: KeystoreSecretStore,
) : StreamDestinationRepository {

    override fun observeDestinations(): Flow<List<StreamDestination>> =
        dao.observeAll().map { entities ->
            entities.map { entity ->
                StreamDestination(
                    id = entity.id,
                    accountLabel = entity.accountLabel,
                    platform = PlatformType.valueOf(entity.platform),
                    ingestUrl = entity.ingestUrl,
                    keystoreSecretAlias = entity.keystoreSecretAlias,
                    isEnabled = entity.isEnabled,
                )
            }
        }

    override suspend fun upsertDestination(
        destination: StreamDestination,
        plainStreamKey: String,
    ): TgkResult<Unit> {
        val encrypted = secretStore.encrypt(destination.keystoreSecretAlias, plainStreamKey)
        return when (encrypted) {
            is TgkResult.Failure -> encrypted
            is TgkResult.Success -> {
                dao.upsert(
                    StreamDestinationEntity(
                        id = destination.id,
                        accountLabel = destination.accountLabel,
                        platform = destination.platform.name,
                        ingestUrl = destination.ingestUrl,
                        encryptedStreamKey = encrypted.data,
                        keystoreSecretAlias = destination.keystoreSecretAlias,
                        isEnabled = destination.isEnabled,
                    ),
                )
                TgkResult.Success(Unit)
            }
        }
    }

    override suspend fun setDestinationEnabled(id: String, enabled: Boolean): TgkResult<Unit> {
        dao.updateEnabled(id, enabled)
        return TgkResult.Success(Unit)
    }

    override suspend fun deleteDestination(id: String): TgkResult<Unit> {
        dao.deleteById(id)
        secretStore.deleteKey("tgk_stream_key_$id")
        return TgkResult.Success(Unit)
    }
}

@Singleton
class RoomSceneRepository @Inject constructor(
    private val dao: SceneDao,
) : SceneRepository {

    override fun observeScenes(): Flow<List<SceneDefinition>> =
        dao.observeAll().map { entities ->
            entities.map { entity ->
                SceneDefinition(
                    id = entity.id,
                    name = entity.name,
                    sortOrder = entity.sortOrder,
                    orientationProfile = OrientationProfile.valueOf(entity.orientationProfile),
                )
            }
        }

    override suspend fun saveScene(scene: SceneDefinition): TgkResult<Unit> = try {
        dao.upsert(
            SceneEntity(
                id = scene.id,
                name = scene.name,
                sortOrder = scene.sortOrder,
                orientationProfile = scene.orientationProfile.name,
            ),
        )
        TgkResult.Success(Unit)
    } catch (_: Exception) {
        TgkResult.Failure(TgkError.Unexpected(userMessage = "Failed to save scene configuration."))
    }

    override suspend fun deleteScene(sceneId: String): TgkResult<Unit> {
        dao.deleteById(sceneId)
        return TgkResult.Success(Unit)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun provideDispatchers(): DispatcherProvider = DefaultDispatcherProvider()

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): TgkDatabase =
        Room.databaseBuilder(context, TgkDatabase::class.java, "tgk_studio.db")
            .fallbackToDestructiveMigration(dropAllTables = false)
            .build()

    @Provides
    fun provideStreamDestinationDao(db: TgkDatabase): StreamDestinationDao =
        db.streamDestinationDao()

    @Provides
    fun provideSceneDao(db: TgkDatabase): SceneDao = db.sceneDao()

    @Provides
    @Singleton
    fun provideStreamDestinationRepository(
        impl: RoomStreamDestinationRepository,
    ): StreamDestinationRepository = impl

    @Provides
    @Singleton
    fun provideSceneRepository(
        impl: RoomSceneRepository,
    ): SceneRepository = impl
}
