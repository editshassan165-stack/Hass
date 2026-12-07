package com.example.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM credential vault for third-party API keys
 * (Groq, OpenRouter, Pexels, Pixabay) and YouTube OAuth tokens.
 * Keys are encrypted at rest and never written to Firestore, logs, or unmasked UI fields.
 */
class EncryptedVault(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    enum class SecretKeyId(val storageKey: String, val label: String) {
        GROQ_API_KEY("enc_groq_api_key", "Groq API Key"),
        OPENROUTER_API_KEY("enc_openrouter_api_key", "OpenRouter API Key"),
        PEXELS_API_KEY("enc_pexels_api_key", "Pexels API Key"),
        PIXABAY_API_KEY("enc_pixabay_api_key", "Pixabay API Key"),
        YOUTUBE_ACCESS_TOKEN("enc_youtube_access_token", "YouTube Access Token"),
        YOUTUBE_ACCOUNT_EMAIL("enc_youtube_account_email", "YouTube Account Email")
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun saveSecret(id: SecretKeyId, plainText: String) {
        val trimmed = plainText.trim()
        if (trimmed.isEmpty()) {
            deleteSecret(id)
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
        val encoded = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(encrypted, Base64.NO_WRAP)
        prefs.edit().putString(id.storageKey, encoded).apply()
    }

    fun getSecret(id: SecretKeyId): String? {
        val stored = prefs.getString(id.storageKey, null) ?: return null
        val parts = stored.split(":", limit = 2)
        if (parts.size != 2) return null
        return try {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun hasSecret(id: SecretKeyId): Boolean = !getSecret(id).isNullOrBlank()

    fun getMaskedPreview(id: SecretKeyId): String {
        val value = getSecret(id) ?: return ""
        return maskSecret(value)
    }

    fun deleteSecret(id: SecretKeyId) {
        prefs.edit().remove(id.storageKey).apply()
    }

    fun clearYouTubeCredentials() {
        deleteSecret(SecretKeyId.YOUTUBE_ACCESS_TOKEN)
        deleteSecret(SecretKeyId.YOUTUBE_ACCOUNT_EMAIL)
    }

    companion object {
        private const val PREFS_NAME = "hassan_ai_secure_vault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "hassan_ai_vault_aes256"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        fun maskSecret(raw: String): String {
            val clean = raw.trim()
            if (clean.length <= 8) return "••••••••"
            val prefix = clean.take(4)
            val suffix = clean.takeLast(4)
            return "$prefix••••••$suffix"
        }
    }
}
