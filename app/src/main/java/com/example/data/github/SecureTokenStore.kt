package com.example.data.github

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class GitHubOAuthSession(
    val accessToken: String,
    val login: String,
    val displayName: String,
    val avatarUrl: String,
    val scope: String
)

/**
 * Encrypts GitHub OAuth2 access tokens using an AES-256-GCM key stored in Android Keystore
 * before writing ciphertext to MODE_PRIVATE preferences scoped by Firebase user UID.
 */
class SecureTokenStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveSession(firebaseUid: String, session: GitHubOAuthSession) {
        if (firebaseUid.isBlank() || session.accessToken.isBlank()) return
        try {
            val encryptedToken = encryptString(session.accessToken)
            prefs.edit()
                .putString(keyFor(firebaseUid, "enc_tok"), encryptedToken)
                .putString(keyFor(firebaseUid, "login"), session.login)
                .putString(keyFor(firebaseUid, "name"), session.displayName)
                .putString(keyFor(firebaseUid, "avatar"), session.avatarUrl)
                .putString(keyFor(firebaseUid, "scope"), session.scope)
                .apply()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to securely encrypt GitHub OAuth session", e)
        }
    }

    fun loadSession(firebaseUid: String): GitHubOAuthSession? {
        if (firebaseUid.isBlank()) return null
        val encrypted = prefs.getString(keyFor(firebaseUid, "enc_tok"), null) ?: return null
        val decrypted = try {
            decryptString(encrypted)
        } catch (e: Exception) {
            Log.w(TAG, "Stored OAuth token could not be decrypted; clearing stale entry")
            clearSession(firebaseUid)
            return null
        }
        if (decrypted.isBlank()) return null
        return GitHubOAuthSession(
            accessToken = decrypted,
            login = prefs.getString(keyFor(firebaseUid, "login"), "").orEmpty(),
            displayName = prefs.getString(keyFor(firebaseUid, "name"), "").orEmpty(),
            avatarUrl = prefs.getString(keyFor(firebaseUid, "avatar"), "").orEmpty(),
            scope = prefs.getString(keyFor(firebaseUid, "scope"), "repo read:user").orEmpty()
        )
    }

    fun clearSession(firebaseUid: String) {
        if (firebaseUid.isBlank()) return
        prefs.edit()
            .remove(keyFor(firebaseUid, "enc_tok"))
            .remove(keyFor(firebaseUid, "login"))
            .remove(keyFor(firebaseUid, "name"))
            .remove(keyFor(firebaseUid, "avatar"))
            .remove(keyFor(firebaseUid, "scope"))
            .apply()
    }

    fun saveGeminiApiKey(profileKey: String, apiKey: String) {
        val cleaned = apiKey.trim()
        if (profileKey.isBlank() || cleaned.isEmpty()) return
        try {
            prefs.edit()
                .putString(keyFor(profileKey, "enc_gemini_key"), encryptString(cleaned))
                .apply()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to securely encrypt Gemini API key", e)
        }
    }

    fun loadGeminiApiKey(profileKey: String): String? {
        if (profileKey.isBlank()) return null
        val encrypted = prefs.getString(keyFor(profileKey, "enc_gemini_key"), null) ?: return null
        return try {
            decryptString(encrypted).takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.w(TAG, "Stored Gemini API key could not be decrypted; clearing stale entry")
            clearGeminiApiKey(profileKey)
            null
        }
    }

    fun clearGeminiApiKey(profileKey: String) {
        if (profileKey.isBlank()) return
        prefs.edit().remove(keyFor(profileKey, "enc_gemini_key")).apply()
    }

    fun saveCustomGitHubClientId(profileKey: String, clientId: String) {
        val cleaned = clientId.trim()
        if (profileKey.isBlank()) return
        if (cleaned.isEmpty()) {
            clearCustomGitHubClientId(profileKey)
            return
        }
        prefs.edit().putString(keyFor(profileKey, "gh_client_id"), cleaned).apply()
    }

    fun loadCustomGitHubClientId(profileKey: String): String? {
        if (profileKey.isBlank()) return null
        return prefs.getString(keyFor(profileKey, "gh_client_id"), null)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun clearCustomGitHubClientId(profileKey: String) {
        if (profileKey.isBlank()) return
        prefs.edit().remove(keyFor(profileKey, "gh_client_id")).apply()
    }

    private fun keyFor(uid: String, suffix: String): String = "gh_${uid}_$suffix"

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) return existing.secretKey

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

    private fun encryptString(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptString(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > GCM_IV_LENGTH) { "Invalid encrypted payload" }
        val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
        val ciphertext = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        val plainBytes = cipher.doFinal(ciphertext)
        return String(plainBytes, StandardCharsets.UTF_8)
    }

    private companion object {
        const val TAG = "SecureTokenStore"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "diffcraft_github_oauth_aes_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_LENGTH = 12
        const val GCM_TAG_BITS = 128
        const val PREFS_NAME = "diffcraft_secure_oauth_vault"
    }
}
