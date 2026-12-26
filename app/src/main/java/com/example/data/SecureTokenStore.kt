package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.model.AuthMethod
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * تخزين آمن لرمز GitHub وحالة OAuth CSRF باستخدام مفتاح AES-GCM داخل Android Keystore.
 * لا يتم حفظ التوكن كنص صريح ولا طباعته في السجلات.
 */
class SecureTokenStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return "$ivB64:$dataB64"
    }

    private fun decrypt(payload: String): String? {
        return runCatching {
            val parts = payload.split(":")
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val data = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val spec = GCMParameterSpec(GCM_TAG_BITS, iv)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), spec)
            String(cipher.doFinal(data), Charsets.UTF_8)
        }.getOrNull()
    }

    fun saveSession(
        token: String,
        method: AuthMethod,
        refreshToken: String? = null,
        expiresInSeconds: Long? = null
    ) {
        val encryptedToken = encrypt(token.trim())
        val editor = prefs.edit()
            .putString(KEY_TOKEN, encryptedToken)
            .putString(KEY_AUTH_METHOD, method.code)
        val cleanRefresh = refreshToken?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanRefresh != null && method == AuthMethod.OAUTH) {
            editor.putString(KEY_REFRESH_TOKEN, encrypt(cleanRefresh))
        } else if (method == AuthMethod.PAT || refreshToken == null) {
            editor.remove(KEY_REFRESH_TOKEN)
        }
        if (expiresInSeconds != null && expiresInSeconds > 0L && method == AuthMethod.OAUTH) {
            editor.putLong(KEY_EXPIRES_AT_MS, System.currentTimeMillis() + expiresInSeconds * 1000L)
        } else {
            editor.remove(KEY_EXPIRES_AT_MS)
        }
        editor.apply()
    }

    fun getToken(): String? {
        val payload = prefs.getString(KEY_TOKEN, null) ?: return null
        return decrypt(payload)?.takeIf { it.isNotBlank() }
    }

    fun getRefreshToken(): String? {
        val payload = prefs.getString(KEY_REFRESH_TOKEN, null) ?: return null
        return decrypt(payload)?.takeIf { it.isNotBlank() }
    }

    fun getTokenExpiresAtMs(): Long? {
        return if (prefs.contains(KEY_EXPIRES_AT_MS)) prefs.getLong(KEY_EXPIRES_AT_MS, 0L) else null
    }

    fun isTokenExpiringSoon(marginMs: Long = EXPIRY_REFRESH_MARGIN_MS): Boolean {
        val expiresAt = getTokenExpiresAtMs() ?: return false
        return System.currentTimeMillis() + marginMs >= expiresAt
    }

    fun getAuthMethod(): AuthMethod {
        val code = prefs.getString(KEY_AUTH_METHOD, AuthMethod.OAUTH.code)
        return if (code == AuthMethod.PAT.code) AuthMethod.PAT else AuthMethod.OAUTH
    }

    fun savePendingOAuthState(state: String) {
        prefs.edit().putString(KEY_OAUTH_STATE, encrypt(state)).apply()
    }

    fun consumePendingOAuthState(): String? {
        val payload = prefs.getString(KEY_OAUTH_STATE, null)
        prefs.edit().remove(KEY_OAUTH_STATE).apply()
        return payload?.let { decrypt(it) }
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT_MS)
            .remove(KEY_AUTH_METHOD)
            .remove(KEY_OAUTH_STATE)
            .apply()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "giti_app_token_aes_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val PREFS_NAME = "giti_secure_session_prefs"
        const val KEY_TOKEN = "enc_gh_token"
        const val KEY_REFRESH_TOKEN = "enc_gh_refresh_token"
        const val KEY_EXPIRES_AT_MS = "gh_token_expires_at_ms"
        const val KEY_AUTH_METHOD = "gh_auth_method"
        const val KEY_OAUTH_STATE = "enc_oauth_state"
        const val EXPIRY_REFRESH_MARGIN_MS = 5L * 60L * 1000L
    }
}
