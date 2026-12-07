package com.tgk.studio.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class PlatformType {
    YOUTUBE,
    FACEBOOK_LIVE,
    CUSTOM_RTMP,
}

@Serializable
enum class OrientationProfile {
    PORTRAIT_9_16,
    LANDSCAPE_16_9,
}

@Serializable
data class StreamDestination(
    val id: String,
    val accountLabel: String,
    val platform: PlatformType,
    val ingestUrl: String,
    val keystoreSecretAlias: String,
    val isEnabled: Boolean,
)

@Serializable
data class SceneDefinition(
    val id: String,
    val name: String,
    val sortOrder: Int,
    val orientationProfile: OrientationProfile,
)

@Serializable
data class AudioChannelConfig(
    val channelId: String,
    val label: String,
    val gainDb: Float,
    val isMuted: Boolean,
    val isInternalAudioCapture: Boolean,
)
