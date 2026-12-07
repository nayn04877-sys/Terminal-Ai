package com.forgelab.aiterminal.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Android Keystore-backed AES-256-GCM encrypted store for API keys, custom secret headers,
 * and SSH credentials/private keys. Never logs secret values.
 */
class EncryptedSecretStore(context: Context) {

    private val prefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        EncryptedSharedPreferences.create(
            context,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun putApiKey(providerId: String, apiKey: String) {
        prefs.edit().putString("api_key_$providerId", apiKey).apply()
    }

    fun getApiKey(providerId: String): String {
        return prefs.getString("api_key_$providerId", "") ?: ""
    }

    fun deleteApiKey(providerId: String) {
        prefs.edit().remove("api_key_$providerId").apply()
    }

    fun putSshSecret(profileId: String, secret: String) {
        prefs.edit().putString("ssh_secret_$profileId", secret).apply()
    }

    fun getSshSecret(profileId: String): String {
        return prefs.getString("ssh_secret_$profileId", "") ?: ""
    }

    fun deleteSshSecret(profileId: String) {
        prefs.edit().remove("ssh_secret_$profileId").apply()
    }

    companion object {
        private const val FILE_NAME = "forgelab_encrypted_secrets"
    }
}
