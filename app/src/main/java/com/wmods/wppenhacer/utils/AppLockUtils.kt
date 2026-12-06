package com.wmods.wppenhacer.utils

import java.security.MessageDigest

object AppLockUtils {
    const val PREF_ENABLED = "wa_applock_enabled"
    const val PREF_PIN_BUTTON = "wa_applock_pin"
    const val PREF_PIN_HASH = "wa_applock_pin_hash"
    const val PREF_TIMEOUT = "wa_applock_timeout"

    fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
