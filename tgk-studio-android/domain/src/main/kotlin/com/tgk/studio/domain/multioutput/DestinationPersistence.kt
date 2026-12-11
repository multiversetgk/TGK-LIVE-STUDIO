package com.tgk.studio.domain.multioutput

/**
 * Durable storage for configured multistream destinations so they survive an app restart.
 * Implementations must only ever see the already Keystore-encrypted stream key
 * ([OutputDestinationConfig.encryptedStreamKey]) — never a plaintext key.
 */
interface DestinationPersistence {
    /** Returns previously saved destinations, or an empty list when nothing (valid) was saved. */
    fun load(): List<OutputDestinationConfig>

    /** Replaces the saved set with [destinations]. */
    fun save(destinations: List<OutputDestinationConfig>)
}
