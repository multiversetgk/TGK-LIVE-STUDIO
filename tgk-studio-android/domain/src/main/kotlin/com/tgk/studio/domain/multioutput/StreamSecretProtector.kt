package com.tgk.studio.domain.multioutput

import com.tgk.studio.core.result.TgkResult

/**
 * Pure domain boundary for protecting broadcast stream keys at rest via Android Keystore
 * without coupling UI feature modules directly to :core-security.
 */
interface StreamSecretProtector {
    fun encryptStreamKey(alias: String, plainStreamKey: String): TgkResult<String>
}
