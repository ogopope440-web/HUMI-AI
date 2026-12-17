package com.example.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Security
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

interface KeyProtector {
    fun protect(plainText: String): String
    fun unprotect(stored: String): String
}

/**
 * Encrypts sensitive API keys at rest using AES-256-GCM backed by Android Keystore.
 * Transparently migrates legacy plaintext entries and never exposes plaintext keys in logs.
 */
class AndroidKeystoreSecretProtector(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
    private val fallbackSalt: String = "humu-ai-fallback-aes-256"
) : KeyProtector {

    override fun protect(plainText: String): String {
        val clean = plainText.trim()
        if (clean.isEmpty()) return ""
        if (clean.startsWith(PREFIX_V1)) return clean

        return runCatching {
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(clean.toByteArray(StandardCharsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val cipherB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
            "$PREFIX_V1$ivB64:$cipherB64"
        }.getOrElse {
            // Only reachable if a Robolectric/JVM harness lacks KeyStore; still never leaves raw plaintext
            encryptWithKey(deriveFallbackKey(), clean)
        }
    }

    override fun unprotect(stored: String): String {
        val clean = stored.trim()
        if (clean.isEmpty()) return ""
        if (!clean.startsWith(PREFIX_V1)) {
            // Legacy plaintext entry before encryption migration
            return clean
        }
        val payload = clean.removePrefix(PREFIX_V1)
        val parts = payload.split(":", limit = 2)
        if (parts.size != 2) return ""
        val iv = runCatching { Base64.decode(parts[0], Base64.NO_WRAP) }.getOrNull() ?: return ""
        val cipherBytes = runCatching { Base64.decode(parts[1], Base64.NO_WRAP) }.getOrNull() ?: return ""

        return runCatching {
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
        }.getOrElse {
            runCatching {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, deriveFallbackKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
                String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
            }.getOrDefault("")
        }
    }

    private fun encryptWithKey(key: SecretKey, plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val cipherB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return "$PREFIX_V1$ivB64:$cipherB64"
    }

    private fun getOrCreateKey(): SecretKey {
        if (Security.getProvider(ANDROID_KEYSTORE) == null) {
            return deriveFallbackKey()
        }
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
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

    private fun deriveFallbackKey(): SecretKey {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$keyAlias:$fallbackSalt".toByteArray(StandardCharsets.UTF_8))
        return SecretKeySpec(digest, "AES")
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "humu_ai_secret_aes_gcm_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFIX_V1 = "enc:v1:"
        private const val GCM_TAG_BITS = 128

        fun isEncryptedPayload(value: String): Boolean = value.startsWith(PREFIX_V1)
    }
}

/**
 * Redacts API keys, bearer tokens, and query secret parameters from logs and user-facing errors.
 */
object SecretSanitizer {
    private val GEMINI_KEY_REGEX = Regex("AIza[0-9A-Za-z_\\-]{10,}")
    private val GROQ_KEY_REGEX = Regex("gsk_[0-9A-Za-z_\\-]{10,}")
    private val OPENAI_KEY_REGEX = Regex("sk-[0-9A-Za-z_\\-]{12,}")
    private val BEARER_REGEX = Regex("(?i)Bearer\\s+[0-9A-Za-z._\\-]{8,}")
    private val QUERY_KEY_REGEX = Regex("(?i)([?&](?:key|api_key|token|access_token)=)[^&\\s]+")

    fun redactSecrets(input: String?): String {
        if (input.isNullOrBlank()) return ""
        return input
            .replace(GEMINI_KEY_REGEX, "[REDACTED_GEMINI_KEY]")
            .replace(GROQ_KEY_REGEX, "[REDACTED_GROQ_KEY]")
            .replace(OPENAI_KEY_REGEX, "[REDACTED_API_KEY]")
            .replace(BEARER_REGEX, "Bearer [REDACTED]")
            .replace(QUERY_KEY_REGEX, "$1[REDACTED]")
    }

    /**
     * Validates a user-configured base URL for OpenAI/Groq-compatible chat endpoints.
     * Requires HTTPS (except explicit localhost for development testing).
     */
    fun validateHttpsBaseUrl(rawUrl: String): String? {
        val clean = rawUrl.trim().trimEnd('/')
        if (clean.isEmpty()) return null
        val lower = clean.lowercase()
        val isHttps = lower.startsWith("https://")
        val isLocalhost = lower.startsWith("http://localhost") || lower.startsWith("http://127.0.0.1")
        if (!isHttps && !isLocalhost) return null
        val hostPart = clean.substringAfter("://").substringBefore("/")
        if (hostPart.isBlank() || hostPart.contains(" ")) return null
        return clean
    }

    /**
     * Strips accidental newlines, spaces, zero-width spaces, and non-ASCII/control characters
     * from pasted API keys so OkHttp HTTP headers never throw IllegalArgumentException.
     */
    fun sanitizeApiKey(rawKey: String): String {
        if (rawKey.isBlank()) return ""
        val sb = StringBuilder(rawKey.length)
        for (ch in rawKey) {
            val code = ch.code
            if (code in 0x21..0x7E) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun sanitizeCommaSeparatedKeys(rawCsv: String): String =
        rawCsv.split(",")
            .map { sanitizeApiKey(it) }
            .filter { it.isNotEmpty() }
            .joinToString(",")
}
