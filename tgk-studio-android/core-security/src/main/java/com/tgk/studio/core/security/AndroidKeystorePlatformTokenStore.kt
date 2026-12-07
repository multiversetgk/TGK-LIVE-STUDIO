package com.tgk.studio.core.security

import android.content.Context
import android.content.SharedPreferences
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.platform.OAuthTokenBundle
import com.tgk.studio.domain.platform.PlatformTokenStore
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hardware-backed Android Keystore implementation of [PlatformTokenStore].
 *
 * Every OAuth access/refresh token bundle is serialized and encrypted with a per-account
 * AES-256-GCM key inside AndroidKeyStore before being persisted to backup-excluded storage.
 * Raw credentials are never stored in plaintext or logged.
 */
@Singleton
class AndroidKeystorePlatformTokenStore @Inject constructor(
    @ApplicationContext context: Context,
    private val secretStore: KeystoreSecretStore,
) : PlatformTokenStore {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

    override suspend fun saveTokens(
        platform: DestinationPlatform,
        accountId: String,
        bundle: OAuthTokenBundle,
    ): TgkResult<String> {
        val alias = aliasFor(platform, accountId)
        val payloadJson = JSONObject().apply {
            put("accountId", bundle.accountId)
            put("accessToken", bundle.accessToken)
            put("refreshToken", bundle.refreshToken ?: JSONObject.NULL)
            put("expiresAtEpochMs", bundle.expiresAtEpochMs)
            put("tokenType", bundle.tokenType)
            put("scopes", JSONArray(bundle.scopes.sorted()))
        }.toString()

        val encrypted = when (val enc = secretStore.encrypt(alias, payloadJson)) {
            is TgkResult.Failure -> return enc
            is TgkResult.Success -> enc.data
        }

        prefs.edit().putString(prefKey(platform, accountId), encrypted).apply()
        return TgkResult.Success(alias)
    }

    override suspend fun loadTokens(
        platform: DestinationPlatform,
        accountId: String,
    ): TgkResult<OAuthTokenBundle> {
        val encrypted = prefs.getString(prefKey(platform, accountId), null)
            ?: return TgkResult.Failure(
                TgkError.Authentication(
                    code = "KEYSTORE_TOKEN_MISSING",
                    userMessage = "Authorization credentials not found for ${platform.name} account.",
                    requiresReauth = true,
                ),
            )

        val decrypted = when (val dec = secretStore.decrypt(aliasFor(platform, accountId), encrypted)) {
            is TgkResult.Failure -> return dec
            is TgkResult.Success -> dec.data
        }

        return try {
            val obj = JSONObject(decrypted)
            val scopesArray = obj.optJSONArray("scopes") ?: JSONArray()
            val scopes = buildSet {
                for (i in 0 until scopesArray.length()) {
                    add(scopesArray.getString(i))
                }
            }
            val refresh = if (obj.isNull("refreshToken")) null else obj.optString("refreshToken")
            TgkResult.Success(
                OAuthTokenBundle(
                    accountId = obj.getString("accountId"),
                    accessToken = obj.getString("accessToken"),
                    refreshToken = refresh?.takeIf { it.isNotBlank() },
                    expiresAtEpochMs = obj.getLong("expiresAtEpochMs"),
                    scopes = scopes,
                    tokenType = obj.optString("tokenType", "Bearer"),
                ),
            )
        } catch (_: Exception) {
            TgkResult.Failure(
                TgkError.Security(
                    code = "KEYSTORE_TOKEN_CORRUPT",
                    userMessage = "Stored credentials could not be parsed. Please re-authorize.",
                ),
            )
        }
    }

    override suspend fun deleteTokens(
        platform: DestinationPlatform,
        accountId: String,
    ): TgkResult<Unit> {
        prefs.edit().remove(prefKey(platform, accountId)).apply()
        return secretStore.deleteKey(aliasFor(platform, accountId))
    }

    override suspend fun listAccountIds(platform: DestinationPlatform): List<String> {
        val prefix = "${platform.name}:"
        return prefs.all.keys
            .filter { it.startsWith(prefix) }
            .map { it.removePrefix(prefix) }
            .sorted()
    }

    companion object {
        private const val PREFS_FILE = "tgk_studio_encrypted_platform_tokens"

        fun aliasFor(platform: DestinationPlatform, accountId: String): String {
            val safeId = accountId.replace(Regex("[^A-Za-z0-9_-]"), "_")
            return "tgk_tok_${platform.name.lowercase()}_$safeId"
        }

        private fun prefKey(platform: DestinationPlatform, accountId: String): String =
            "${platform.name}:$accountId"
    }
}
