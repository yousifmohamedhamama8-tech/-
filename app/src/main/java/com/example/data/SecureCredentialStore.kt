package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.router.RouterConnectionConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.secureCredsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "net_control_secure_creds"
)

/**
 * Stores router credentials locally with AES-256-GCM encryption backed by Android Keystore.
 * - Never hardcodes default credentials.
 * - Prefills only the editable default gateway IP (192.168.1.1).
 * - Encrypted preferences file is excluded from Android backup & device transfer rules.
 */
class SecureCredentialStore(private val context: Context) {

    private object Keys {
        val ROUTER_HOST = stringPreferencesKey("router_host")
        val ROUTER_PORT = intPreferencesKey("router_port")
        val USE_HTTPS = booleanPreferencesKey("use_https")
        val USERNAME_ENC = stringPreferencesKey("username_enc")
        val PASSWORD_ENC = stringPreferencesKey("password_enc")
        val HAS_SAVED_CREDS = booleanPreferencesKey("has_saved_creds")
    }

    val configFlow: Flow<RouterConnectionConfig> = context.secureCredsDataStore.data.map { prefs ->
        RouterConnectionConfig(
            host = prefs[Keys.ROUTER_HOST]?.takeIf { it.isNotBlank() }
                ?: RouterConnectionConfig.DEFAULT_ROUTER_HOST,
            port = prefs[Keys.ROUTER_PORT] ?: RouterConnectionConfig.DEFAULT_ROUTER_PORT,
            username = prefs[Keys.USERNAME_ENC]?.let { decrypt(it) }.orEmpty(),
            password = prefs[Keys.PASSWORD_ENC]?.let { decrypt(it) }.orEmpty(),
            useHttps = prefs[Keys.USE_HTTPS] ?: false
        )
    }

    val hasSavedCredentialsFlow: Flow<Boolean> = context.secureCredsDataStore.data.map { prefs ->
        prefs[Keys.HAS_SAVED_CREDS] == true && !prefs[Keys.USERNAME_ENC].isNullOrBlank()
    }

    suspend fun getConfig(): RouterConnectionConfig = configFlow.first()

    suspend fun saveConfig(config: RouterConnectionConfig) {
        val encUser = encrypt(config.username)
        val encPass = encrypt(config.password)
        context.secureCredsDataStore.edit { prefs ->
            prefs[Keys.ROUTER_HOST] = config.host.trim()
            prefs[Keys.ROUTER_PORT] = config.port
            prefs[Keys.USE_HTTPS] = config.useHttps
            prefs[Keys.USERNAME_ENC] = encUser
            prefs[Keys.PASSWORD_ENC] = encPass
            prefs[Keys.HAS_SAVED_CREDS] = config.username.isNotBlank()
        }
    }

    suspend fun clearCredentials() {
        context.secureCredsDataStore.edit { prefs ->
            prefs.remove(Keys.USERNAME_ENC)
            prefs.remove(Keys.PASSWORD_ENC)
            prefs[Keys.HAS_SAVED_CREDS] = false
        }
    }

    private fun getOrCreateSecretKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    private fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        val key = getOrCreateSecretKey() ?: return ""
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + cipherBytes.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        }
    }

    private fun decrypt(encoded: String): String {
        if (encoded.isEmpty()) return ""
        val key = getOrCreateSecretKey() ?: return ""
        return try {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size < 14) return ""
            val ivLen = combined[0].toInt() and 0xFF
            if (combined.size <= 1 + ivLen) return ""
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "net_control_router_cred_aes_gcm_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}
