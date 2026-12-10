package com.jaadu.assistant

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Local owner PIN verifier. Only a salted PBKDF2 hash is persisted; the PIN is never stored.
 * This is a local app gate, not a replacement for Android device authentication.
 */
class OwnerAuth(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("jaadu_owner_auth", Context.MODE_PRIVATE)
    private val random = SecureRandom()

    fun isConfigured(): Boolean = !prefs.getString("pin_hash", null).isNullOrBlank()

    @Synchronized
    fun create(pin: String): Boolean {
        if (!pin.matches(Regex("\\d{6,12}")) || isConfigured()) return false
        val salt = ByteArray(16).also(random::nextBytes)
        val hash = derive(pin, salt)
        return prefs.edit()
            .putString("pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pin_hash", Base64.encodeToString(hash, Base64.NO_WRAP))
            .apply()
            .let { true }
    }

    fun verify(pin: String): Boolean {
        if (!pin.matches(Regex("\\d{6,12}"))) return false
        val saltText = prefs.getString("pin_salt", null) ?: return false
        val hashText = prefs.getString("pin_hash", null) ?: return false
        return runCatching {
            val salt = Base64.decode(saltText, Base64.NO_WRAP)
            val expected = Base64.decode(hashText, Base64.NO_WRAP)
            MessageDigest.isEqual(expected, derive(pin, salt))
        }.getOrDefault(false)
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 160_000, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
