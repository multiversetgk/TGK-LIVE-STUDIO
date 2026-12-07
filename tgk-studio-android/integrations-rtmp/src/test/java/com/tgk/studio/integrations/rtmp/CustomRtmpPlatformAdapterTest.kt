package com.tgk.studio.integrations.rtmp

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.security.KeystoreSecretStore
import com.tgk.studio.domain.platform.BroadcastCreateRequest
import kotlinx.coroutines.test.runTest
import org.junit.Test

class CustomRtmpPlatformAdapterTest {

    @Test
    fun `encrypts stream key via Keystore, supports rtmp and rtmps, and never exposes key in toString`() = runTest {
        val deletedAliases = mutableListOf<String>()
        val store = object : KeystoreSecretStore {
            override fun encrypt(alias: String, plaintext: String): TgkResult<String> =
                TgkResult.Success("KEYSTORE_CIPHER:$alias:${plaintext.reversed()}")

            override fun decrypt(alias: String, encodedPayload: String): TgkResult<String> =
                TgkResult.Success(encodedPayload.substringAfterLast(':').reversed())

            override fun deleteKey(alias: String): TgkResult<Unit> {
                deletedAliases.add(alias)
                return TgkResult.Success(Unit)
            }
        }

        val adapter = CustomRtmpPlatformAdapter(store)
        val secretKey = "live_super_secret_rtmps_98765"

        val configured = adapter.configureProfile(
            profileId = "relay-1",
            displayName = "Primary Nginx RTMPS",
            serverUrl = "rtmps://ingest.tgk-broadcast.example:443/live",
            plainStreamKey = secretKey,
        )
        assertThat(configured).isInstanceOf(TgkResult.Success::class.java)

        val broadcastRes = adapter.createBroadcast("relay-1", BroadcastCreateRequest(title = "Relay Test"))
        assertThat(broadcastRes).isInstanceOf(TgkResult.Success::class.java)
        val broadcast = (broadcastRes as TgkResult.Success).data
        assertThat(broadcast.boundStream?.useTls).isTrue()
        assertThat(broadcast.boundStream?.encryptedStreamKeyRef).startsWith("KEYSTORE_CIPHER:")
        assertThat(broadcast.toString()).doesNotContain(secretKey)
        assertThat(broadcast.boundStream.toString()).doesNotContain(secretKey)

        // Just-in-time decrypt recovers exact key for RtmpSocketTransport
        val decrypted = adapter.decryptStreamKeyForTransport("relay-1")
        assertThat((decrypted as TgkResult.Success).data).isEqualTo(secretKey)

        // Revoking wipes Android Keystore alias
        adapter.revokeAccount("relay-1")
        assertThat(deletedAliases).contains("tgk_rtmp_key_relay-1")
    }

    @Test
    fun `rejects non-rtmp schemes and empty stream keys`() = runTest {
        val noopStore = object : KeystoreSecretStore {
            override fun encrypt(alias: String, plaintext: String) = TgkResult.Success("enc")
            override fun decrypt(alias: String, encodedPayload: String) = TgkResult.Success("dec")
            override fun deleteKey(alias: String) = TgkResult.Success(Unit)
        }
        val adapter = CustomRtmpPlatformAdapter(noopStore)

        val badUrl = adapter.configureProfile(
            profileId = "bad-1",
            displayName = "Bad",
            serverUrl = "https://example.com/live",
            plainStreamKey = "key123",
        )
        assertThat(badUrl).isInstanceOf(TgkResult.Failure::class.java)
        assertThat((badUrl as TgkResult.Failure).error).isInstanceOf(TgkError.Validation::class.java)

        val blankKey = adapter.configureProfile(
            profileId = "bad-2",
            displayName = "Blank Key",
            serverUrl = "rtmp://ingest.example.com/live",
            plainStreamKey = "   ",
        )
        assertThat(blankKey).isInstanceOf(TgkResult.Failure::class.java)
        assertThat((blankKey as TgkResult.Failure).error.code).isEqualTo("RTMP_STREAM_KEY_REQUIRED")
    }
}
