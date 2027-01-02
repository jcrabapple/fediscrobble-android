package app.fediscrobble.android.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.tokenDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "fediscrobble_secure_token"
)

open class SecureTokenStore(private val context: Context) {
    private val keyAlias = "fediscrobble_token_aes_key"
    private val encryptedTokenKey = stringPreferencesKey("encrypted_token_v1")
    private val encryptedProxyUserKey = stringPreferencesKey("encrypted_proxy_username_v1")
    private val encryptedProxyPassKey = stringPreferencesKey("encrypted_proxy_password_v1")
    private val encryptedAutomationSecretKey = stringPreferencesKey("encrypted_automation_secret_v1")
    private val encryptedPendingPkceVerifierKey = stringPreferencesKey("encrypted_pending_pkce_verifier_v1")
    private val mutex = Mutex()

    val tokenFlow: Flow<String?> = context.tokenDataStore.data.map { prefs ->
        val encoded = prefs[encryptedTokenKey] ?: return@map null
        decryptSafe(encoded)
    }

    open suspend fun getToken(): String? = tokenFlow.first()

    open suspend fun saveToken(token: String) {
        val clean = token.trim()
        require(clean.isNotEmpty()) { "Token cannot be blank" }
        mutex.withLock {
            val encrypted = encrypt(clean)
            context.tokenDataStore.edit { prefs ->
                prefs[encryptedTokenKey] = encrypted
            }
        }
    }

    open suspend fun clearToken() {
        mutex.withLock {
            context.tokenDataStore.edit { prefs ->
                prefs.remove(encryptedTokenKey)
            }
        }
    }

    open suspend fun getProxyUsername(): String? {
        val encoded = context.tokenDataStore.data.first()[encryptedProxyUserKey] ?: return null
        return decryptSafe(encoded)
    }

    open suspend fun getProxyPassword(): String? {
        val encoded = context.tokenDataStore.data.first()[encryptedProxyPassKey] ?: return null
        return decryptSafe(encoded)
    }

    open suspend fun saveProxyCredentials(username: String, password: String) {
        val cleanUser = username.trim()
        mutex.withLock {
            context.tokenDataStore.edit { prefs ->
                if (cleanUser.isEmpty()) {
                    prefs.remove(encryptedProxyUserKey)
                    prefs.remove(encryptedProxyPassKey)
                } else {
                    prefs[encryptedProxyUserKey] = encrypt(cleanUser)
                    if (password.isNotEmpty()) {
                        prefs[encryptedProxyPassKey] = encrypt(password)
                    } else {
                        prefs.remove(encryptedProxyPassKey)
                    }
                }
            }
        }
    }

    open suspend fun clearProxyCredentials() {
        mutex.withLock {
            context.tokenDataStore.edit { prefs ->
                prefs.remove(encryptedProxyUserKey)
                prefs.remove(encryptedProxyPassKey)
            }
        }
    }

    open suspend fun getAutomationSecret(): String? {
        val encoded = context.tokenDataStore.data.first()[encryptedAutomationSecretKey] ?: return null
        return decryptSafe(encoded)
    }

    suspend fun saveAutomationSecret(secret: String) {
        val clean = secret.trim()
        require(clean.isNotEmpty()) { "Automation secret cannot be blank" }
        mutex.withLock {
            val encrypted = encrypt(clean)
            context.tokenDataStore.edit { prefs ->
                prefs[encryptedAutomationSecretKey] = encrypted
            }
        }
    }

    suspend fun rotateAutomationSecret(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02x".format(it) }
        saveAutomationSecret(hex)
        return hex
    }

    suspend fun clearAutomationSecret() {
        mutex.withLock {
            context.tokenDataStore.edit { prefs ->
                prefs.remove(encryptedAutomationSecretKey)
            }
        }
    }

    open suspend fun getPendingPkceVerifier(): String? {
        val encoded = context.tokenDataStore.data.first()[encryptedPendingPkceVerifierKey] ?: return null
        return decryptSafe(encoded)
    }

    open suspend fun savePendingPkceVerifier(verifier: String) {
        val clean = verifier.trim()
        require(clean.isNotEmpty()) { "PKCE verifier cannot be blank" }
        mutex.withLock {
            val encrypted = encrypt(clean)
            context.tokenDataStore.edit { prefs ->
                prefs[encryptedPendingPkceVerifierKey] = encrypted
            }
        }
    }

    open suspend fun clearPendingPkceVerifier() {
        mutex.withLock {
            context.tokenDataStore.edit { prefs ->
                prefs.remove(encryptedPendingPkceVerifierKey)
            }
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        val key = getOrCreateSecretKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "$ivB64:$ctB64"
    }

    private fun decryptSafe(encoded: String): String? {
        val parts = encoded.split(':')
        if (parts.size != 2) return null
        return try {
            val iv = Base64.decode(parts[0], Base64.DEFAULT)
            val ciphertext = Base64.decode(parts[1], Base64.DEFAULT)
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val key = keyStore.getKey(keyAlias, null) as? SecretKey ?: return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
