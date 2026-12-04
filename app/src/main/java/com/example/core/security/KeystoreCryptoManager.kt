package com.example.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Hardware-backed Android Keystore AES-256-GCM encryption engine for camera credentials,
 * PBKDF2WithHmacSHA256 salted hashing for user passwords and PINs, and passphrase-derived
 * AES-256-GCM encryption for portable backup files.
 */
class KeystoreCryptoManager(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) {
    private val secureRandom = SecureRandom()

    @Volatile
    private var inMemoryFallbackKey: SecretKey? = null

    val isHardwareKeystoreAvailable: Boolean
        get() = runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE)
            ks.load(null)
            true
        }.getOrDefault(false)

    private fun getOrCreateMasterKey(): SecretKey {
        return try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
            if (existing != null) {
                existing.secretKey
            } else {
                val keyGen = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES,
                    ANDROID_KEYSTORE
                )
                val spec = KeyGenParameterSpec.Builder(
                    keyAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build()
                keyGen.init(spec)
                keyGen.generateKey()
            }
        } catch (_: Exception) {
            // Robolectric / JVM test environment where AndroidKeyStore provider is unavailable.
            inMemoryFallbackKey ?: synchronized(this) {
                inMemoryFallbackKey ?: KeyGenerator.getInstance("AES").apply {
                    init(256, secureRandom)
                }.generateKey().also { inMemoryFallbackKey = it }
            }
        }
    }

    /** Encrypts plaintext with AES-256-GCM returning "v1:<iv_b64>:<cipher_b64>". */
    fun encryptSecret(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return buildString {
            append(FORMAT_PREFIX)
            append(Base64.encodeToString(iv, Base64.NO_WRAP))
            append(":")
            append(Base64.encodeToString(ciphertext, Base64.NO_WRAP))
        }
    }

    /** Decrypts a string created by [encryptSecret]. Returns empty string if input is blank or tampered. */
    fun decryptSecret(encoded: String): String {
        if (encoded.isBlank()) return ""
        if (!encoded.startsWith(FORMAT_PREFIX)) return ""
        val payload = encoded.removePrefix(FORMAT_PREFIX)
        val parts = payload.split(":")
        if (parts.size != 2) return ""
        return runCatching {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrDefault("")
    }

    /** Hashes a password or PIN with PBKDF2WithHmacSHA256 and a fresh 16-byte random salt. */
    fun hashPasscode(secret: String, iterations: Int = PBKDF2_ITERATIONS): String {
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val derived = derivePbkdf2(secret.toCharArray(), salt, iterations, 256)
        return "pbkdf2:$iterations:${Base64.encodeToString(salt, Base64.NO_WRAP)}:${Base64.encodeToString(derived, Base64.NO_WRAP)}"
    }

    /** Constant-time verification against a hash produced by [hashPasscode]. */
    fun verifyPasscode(secret: String, storedHash: String): Boolean {
        val parts = storedHash.split(":")
        if (parts.size != 4 || parts[0] != "pbkdf2") return false
        val iterations = parts[1].toIntOrNull()?.takeIf { it in 10_000..500_000 } ?: return false
        return runCatching {
            val salt = Base64.decode(parts[2], Base64.NO_WRAP)
            val expected = Base64.decode(parts[3], Base64.NO_WRAP)
            val actual = derivePbkdf2(secret.toCharArray(), salt, iterations, expected.size * 8)
            MessageDigest.isEqual(expected, actual)
        }.getOrDefault(false)
    }

    /** Encrypts a backup JSON payload using a user-supplied passphrase (AES-256-GCM + PBKDF2). */
    fun encryptWithPassphrase(plaintext: String, passphrase: String): String {
        require(passphrase.length >= 6) { "Passphrase must be at least 6 characters" }
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val keyBytes = derivePbkdf2(passphrase.toCharArray(), salt, BACKUP_PBKDF2_ITERATIONS, 256)
        val key = SecretKeySpec(keyBytes, "AES")
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return "scpro-enc-v1:$BACKUP_PBKDF2_ITERATIONS:" +
            "${Base64.encodeToString(salt, Base64.NO_WRAP)}:" +
            "${Base64.encodeToString(iv, Base64.NO_WRAP)}:" +
            Base64.encodeToString(ciphertext, Base64.NO_WRAP)
    }

    /** Decrypts a backup envelope created by [encryptWithPassphrase]. */
    fun decryptWithPassphrase(envelope: String, passphrase: String): Result<String> {
        return runCatching {
            val parts = envelope.trim().split(":")
            require(parts.size == 5 && parts[0] == "scpro-enc-v1") { "Invalid encrypted backup format" }
            val iterations = parts[1].toIntOrNull()?.takeIf { it in 10_000..500_000 }
                ?: error("Unsupported KDF iteration count")
            val salt = Base64.decode(parts[2], Base64.NO_WRAP)
            val iv = Base64.decode(parts[3], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[4], Base64.NO_WRAP)
            val keyBytes = derivePbkdf2(passphrase.toCharArray(), salt, iterations, 256)
            val key = SecretKeySpec(keyBytes, "AES")
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }
    }

    fun generateSecureToken(byteLength: Int = 24): String {
        val bytes = ByteArray(byteLength).also { secureRandom.nextBytes(it) }
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun derivePbkdf2(chars: CharArray, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray {
        val spec = PBEKeySpec(chars, salt, iterations, keyBits)
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "smart_cam_pro_master_aes_v1"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val FORMAT_PREFIX = "v1:"
        private const val PBKDF2_ITERATIONS = 120_000
        private const val BACKUP_PBKDF2_ITERATIONS = 150_000
    }
}
