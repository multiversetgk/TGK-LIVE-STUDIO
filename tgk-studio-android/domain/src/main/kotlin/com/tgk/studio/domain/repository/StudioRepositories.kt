package com.tgk.studio.domain.repository

import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.model.SceneDefinition
import com.tgk.studio.domain.model.StreamDestination
import kotlinx.coroutines.flow.Flow

interface StreamDestinationRepository {
    fun observeDestinations(): Flow<List<StreamDestination>>
    suspend fun upsertDestination(
        destination: StreamDestination,
        plainStreamKey: String,
    ): TgkResult<Unit>
    suspend fun setDestinationEnabled(id: String, enabled: Boolean): TgkResult<Unit>
    suspend fun deleteDestination(id: String): TgkResult<Unit>
}

interface SceneRepository {
    fun observeScenes(): Flow<List<SceneDefinition>>
    suspend fun saveScene(scene: SceneDefinition): TgkResult<Unit>
    suspend fun deleteScene(sceneId: String): TgkResult<Unit>
}
