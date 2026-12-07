package com.tgk.studio.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "stream_destinations")
data class StreamDestinationEntity(
    @PrimaryKey val id: String,
    val accountLabel: String,
    val platform: String,
    val ingestUrl: String,
    val encryptedStreamKey: String,
    val keystoreSecretAlias: String,
    val isEnabled: Boolean,
)

@Entity(tableName = "scenes")
data class SceneEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int,
    val orientationProfile: String,
)

@Dao
interface StreamDestinationDao {
    @Query("SELECT * FROM stream_destinations ORDER BY accountLabel ASC")
    fun observeAll(): Flow<List<StreamDestinationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: StreamDestinationEntity)

    @Query("UPDATE stream_destinations SET isEnabled = :enabled WHERE id = :id")
    suspend fun updateEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM stream_destinations WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SceneDao {
    @Query("SELECT * FROM scenes ORDER BY sortOrder ASC")
    fun observeAll(): Flow<List<SceneEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SceneEntity)

    @Query("DELETE FROM scenes WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(
    entities = [
        StreamDestinationEntity::class,
        SceneEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class TgkDatabase : RoomDatabase() {
    abstract fun streamDestinationDao(): StreamDestinationDao
    abstract fun sceneDao(): SceneDao
}
