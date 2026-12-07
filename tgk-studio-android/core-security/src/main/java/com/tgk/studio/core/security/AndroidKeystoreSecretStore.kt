package com.tgk.studio.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hardware-backed Android Keystore AES-256-GCM encryption boundary for RTMP stream keys
 * and OAuth PKCE refresh tokens. Keys never leave the Android Keystore TEE/StrongBox.
 */
interface KeystoreSecretStore {
    fun encrypt(alias: String, plaintext: String): TgkResult<String>
    fun decrypt(alias: String, encodedPayload: String): TgkResult<String>
    fun deleteKey(alias: String): TgkResult<Unit>
}

@Singleton
class AndroidKeystoreSecretStore @Inject constructor() : KeystoreSecretStore {

    override fun encrypt(alias: String, plaintext: String): TgkResult<String> = try {
        val secretKey = getOrCreateSecretKey(alias)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size).apply {
            this[0] = iv.size.toByte()
            System.arraycopy(iv, 0, this, 1, iv.size)
            System.arraycopy(ciphertext, 0, this, 1 + iv.size, ciphertext.size)
        }
        TgkResult.Success(Base64.encodeToString(combined, Base64.NO_WRAP))
    } catch (_: Exception) {
        TgkResult.Failure(
            TgkError.Security(userMessage = "Unable to encrypt secret using Android Keystore."),
        )
    }

    override fun decrypt(alias: String, encodedPayload: String): TgkResult<String> = try {
        val secretKey = getSecretKey(alias)
            ?: return TgkResult.Failure(
                TgkError.Security(userMessage = "Keystore alias not found."),
            )
        val combined = Base64.decode(encodedPayload, Base64.NO_WRAP)
        val ivLength = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLength)
        val ciphertext = combined.copyOfRange(1 + ivLength, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        val plaintext = cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
        TgkResult.Success(plaintext)
    } catch (_: Exception) {
        TgkResult.Failure(
            TgkError.Security(userMessage = "Unable to decrypt secret using Android Keystore."),
        )
    }

    override fun deleteKey(alias: String): TgkResult<Unit> = try {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (keyStore.containsAlias(alias)) {
            keyStore.deleteEntry(alias)
        }
        TgkResult.Success(Unit)
    } catch (_: Exception) {
        TgkResult.Failure(
            TgkError.Security(userMessage = "Unable to delete Android Keystore alias."),
        )
    }

    private fun getSecretKey(alias: String): SecretKey? {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        return (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun getOrCreateSecretKey(alias: String): SecretKey {
        getSecretKey(alias)?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            KEYSTORE_PROVIDER,
        )
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private companion object {
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_LENGTH_BITS = 128
    }
}
