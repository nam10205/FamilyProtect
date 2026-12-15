package com.example.familyprotect.core

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Local-only vault encrypting sensitive family verification prompts (secret question / agreed clue)
 * via Android Keystore AES-256-GCM on physical devices, with standard JCE AES-GCM fallback for JVM tests.
 * Never transmitted to backend servers or Telegram.
 */
object LocalSecretVault {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "fp_family_secret_v1"
    private const val KEYSTORE_PREFIX = "ak1:"
    private const val FALLBACK_PREFIX = "lc1:"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12

    fun encrypt(plaintext: String, deviceSalt: String): String {
        val clean = plaintext.trim()
        if (clean.isEmpty()) return ""
        return runCatching {
            val key = getOrCreateAndroidKey()
            KEYSTORE_PREFIX + encryptWithKey(clean, key)
        }.getOrElse {
            FALLBACK_PREFIX + encryptWithKey(clean, deriveLocalAesKey(deviceSalt))
        }
    }

    fun decrypt(stored: String, deviceSalt: String): String {
        val raw = stored.trim()
        if (raw.isEmpty()) return ""
        return when {
            raw.startsWith(KEYSTORE_PREFIX) -> runCatching {
                val key = getOrCreateAndroidKey()
                decryptWithKey(raw.removePrefix(KEYSTORE_PREFIX), key)
            }.getOrDefault("")
            raw.startsWith(FALLBACK_PREFIX) -> runCatching {
                decryptWithKey(raw.removePrefix(FALLBACK_PREFIX), deriveLocalAesKey(deviceSalt))
            }.getOrDefault("")
            else -> raw // Legacy plaintext before migration
        }
    }

    fun isEncryptedEnvelope(stored: String): Boolean =
        stored.startsWith(KEYSTORE_PREFIX) || stored.startsWith(FALLBACK_PREFIX)

    private fun getOrCreateAndroidKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private fun deriveLocalAesKey(deviceSalt: String): SecretKey {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("fp-local-clue:$deviceSalt".toByteArray(Charsets.UTF_8))
        return SecretKeySpec(digest, "AES")
    }

    private fun encryptWithKey(plaintext: String, key: SecretKey): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = ByteArray(GCM_IV_BYTES).also { SecureRandom().nextBytes(it) }
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ct = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val ivHex = encodeHex(iv)
        val ctHex = encodeHex(ct)
        return "$ivHex:$ctHex"
    }

    private fun decryptWithKey(payload: String, key: SecretKey): String {
        val parts = payload.split(":", limit = 2)
        if (parts.size != 2) return ""
        val iv = decodeHex(parts[0]) ?: return ""
        val ct = decodeHex(parts[1]) ?: return ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    private fun encodeHex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            append(HEX_CHARS[v ushr 4])
            append(HEX_CHARS[v and 0x0F])
        }
    }

    private fun decodeHex(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private val HEX_CHARS = "0123456789abcdef".toCharArray()
}
