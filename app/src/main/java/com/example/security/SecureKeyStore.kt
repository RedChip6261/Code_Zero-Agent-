package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.core.UiElement
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware/Keystore-backed AES-256-GCM storage for the user's Gemini API key.
 * Keys are never written in plaintext, never logged, and excluded from Android backups.
 */
class SecureKeyStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveApiKey(rawKey: String): Boolean {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            clearApiKey()
            return true
        }
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            prefs.edit()
                .putString(KEY_CIPHER, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .apply()
            true
        }.getOrDefault(false)
    }

    fun getApiKey(): String? {
        val cipherB64 = prefs.getString(KEY_CIPHER, null) ?: return null
        val ivB64 = prefs.getString(KEY_IV, null) ?: return null
        return runCatching {
            val cipherBytes = Base64.decode(cipherB64, Base64.NO_WRAP)
            val ivBytes = Base64.decode(ivB64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateSecretKey(),
                GCMParameterSpec(GCM_TAG_BITS, ivBytes)
            )
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
    }

    fun hasApiKey(): Boolean = !getApiKey().isNullOrBlank()

    fun getMaskedApiKey(): String {
        val key = getApiKey() ?: return ""
        if (key.length <= 8) return "••••••••"
        return "${key.take(4)}••••••${key.takeLast(4)}"
    }

    fun clearApiKey() {
        prefs.edit().remove(KEY_CIPHER).remove(KEY_IV).apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val PREFS_NAME = "code_zero_secure_prefs"
        private const val KEY_ALIAS = "code_zero_gemini_aes_key"
        private const val KEY_CIPHER = "enc_gemini_api_key"
        private const val KEY_IV = "enc_gemini_api_iv"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128

        private val SENSITIVE_PACKAGE_TOKENS = listOf(
            "bank", "paytm", "phonepe", "gpay", "tez", "paisa", "upi", "bhim", "cred",
            "wallet", "hdfc", "icici", "sbi", "axis", "kotak",
            "password", "bitwarden", "1password", "lastpass", "keepass",
            "authenticator", "otp", "biometric", "keyguard", "systemui.keyguard",
            "credential", "stripe", "paypal"
        )

        private val SECRET_PATTERNS = listOf(
            Regex("""AIza[0-9A-Za-z\-_]{20,}"""),
            Regex("""\b\d{4,8}\b(?=\s*(?:otp|pin|code|cvv))""", RegexOption.IGNORE_CASE),
            Regex("""\b(?:\d[ -]*?){13,16}\b""")
        )

        fun isSensitivePackage(packageName: String): Boolean {
            val lower = packageName.lowercase()
            return SENSITIVE_PACKAGE_TOKENS.any { lower.contains(it) }
        }

        fun hasSensitiveInputs(elements: List<UiElement>): Boolean =
            elements.any { it.isPassword }

        fun redactForLogging(input: String): String {
            var out = input
            for (pattern in SECRET_PATTERNS) {
                out = out.replace(pattern, "[REDACTED]")
            }
            return out
        }

        fun isValidKeyFormat(key: String): Boolean {
            val trimmed = key.trim()
            return trimmed.length >= 20 && !trimmed.contains(" ") && !trimmed.contains("\n")
        }
    }
}
