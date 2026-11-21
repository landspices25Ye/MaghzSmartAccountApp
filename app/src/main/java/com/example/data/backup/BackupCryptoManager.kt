package com.example.data.backup

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupDecryptionException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class EncryptedBackupHeaderInfo(
    val format: BackupFormat,
    val isAuto: Boolean,
    val isScheduled: Boolean,
    val timestamp: Long,
    val transactionCount: Int,
    val cashBoxCount: Int,
    val partyCount: Int
)

data class DecryptedBackupPayload(
    val plainBytes: ByteArray,
    val header: EncryptedBackupHeaderInfo
)

/**
 * Handles AES-256-GCM encryption & decryption for local Room DB and JSON backup files,
 * using PBKDF2WithHmacSHA256 key derivation and authenticated unencrypted metadata headers.
 */
object BackupCryptoManager {

    private val MAGIC = "SMBKENC1".toByteArray(Charsets.US_ASCII) // 8 bytes
    private const val CONTAINER_VERSION: Byte = 1

    private const val SALT_LENGTH_BYTES = 16
    private const val IV_LENGTH_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 65_536
    private const val KEY_LENGTH_BITS = 256

    private const val CRYPTO_PREFS_NAME = "backup_crypto_preferences"
    private const val KEY_ENCRYPT_ENABLED = "backup_encryption_enabled"
    private const val KEY_PREFERRED_FORMAT = "backup_preferred_format"
    private const val KEY_ENCRYPTED_PASSPHRASE = "backup_encrypted_passphrase"
    private const val KEY_PASSPHRASE_IV = "backup_passphrase_iv"
    private const val KEY_PASSPHRASE_KEYSTORE_BACKED = "backup_passphrase_keystore"
    private const val KEYSTORE_ALIAS = "SmartAccountantBackupPassphraseKey"

    private val secureRandom = SecureRandom()

    fun isEncrypted(bytes: ByteArray): Boolean {
        if (bytes.size < MAGIC.size) return false
        for (i in MAGIC.indices) {
            if (bytes[i] != MAGIC[i]) return false
        }
        return true
    }

    fun isEncryptedFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < MAGIC.size) return false
        return try {
            file.inputStream().use { input ->
                val header = ByteArray(MAGIC.size)
                val read = input.read(header)
                read == MAGIC.size && isEncrypted(header)
            }
        } catch (_: Exception) {
            false
        }
    }

    fun isEncryptionEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(CRYPTO_PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_ENCRYPT_ENABLED, false)
    }

    fun setEncryptionEnabled(context: Context, enabled: Boolean) {
        val prefs = context.getSharedPreferences(CRYPTO_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_ENCRYPT_ENABLED, enabled).apply()
    }

    fun getPreferredBackupFormat(context: Context): BackupFormat {
        val prefs = context.getSharedPreferences(CRYPTO_PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PREFERRED_FORMAT, BackupFormat.ROOM_DB.name)
        return try {
            BackupFormat.valueOf(raw ?: BackupFormat.ROOM_DB.name)
        } catch (_: Exception) {
            BackupFormat.ROOM_DB
        }
    }

    fun setPreferredBackupFormat(context: Context, format: BackupFormat) {
        val prefs = context.getSharedPreferences(CRYPTO_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_PREFERRED_FORMAT, format.name).apply()
    }

    fun hasSavedPassphrase(context: Context): Boolean {
        return !getSavedPassphrase(context).isNullOrEmpty()
    }

    fun savePassphrase(context: Context, passphrase: String) {
        val trimmed = passphrase.trim()
        require(trimmed.isNotEmpty()) { "Passphrase cannot be empty" }
        val prefs = context.getSharedPreferences(CRYPTO_PREFS_NAME, Context.MODE_PRIVATE)
        try {
            val secretKey = getOrCreateKeyStoreKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val encryptedBytes = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            val ivBytes = cipher.iv
            prefs.edit()
                .putString(KEY_ENCRYPTED_PASSPHRASE, Base64.encodeToString(encryptedBytes, Base64.NO_WRAP))
                .putString(KEY_PASSPHRASE_IV, Base64.encodeToString(ivBytes, Base64.NO_WRAP))
                .putBoolean(KEY_PASSPHRASE_KEYSTORE_BACKED, true)
                .apply()
        } catch (_: Exception) {
            // Fallback for JVM/Robolectric test environments without AndroidKeyStore hardware provider
            val fallbackSalt = ByteArray(16).also { secureRandom.nextBytes(it) }
            val derived = deriveKey("SmartAccountantLocalFallbackKey_${context.packageName}", fallbackSalt)
            val iv = ByteArray(IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, derived, GCMParameterSpec(GCM_TAG_BITS, iv))
            val encrypted = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(fallbackSalt.size + iv.size + encrypted.size)
            System.arraycopy(fallbackSalt, 0, combined, 0, fallbackSalt.size)
            System.arraycopy(iv, 0, combined, fallbackSalt.size, iv.size)
            System.arraycopy(encrypted, 0, combined, fallbackSalt.size + iv.size, encrypted.size)
            prefs.edit()
                .putString(KEY_ENCRYPTED_PASSPHRASE, Base64.encodeToString(combined, Base64.NO_WRAP))
                .remove(KEY_PASSPHRASE_IV)
                .putBoolean(KEY_PASSPHRASE_KEYSTORE_BACKED, false)
                .apply()
        }
    }

    fun getSavedPassphrase(context: Context): String? {
        val prefs = context.getSharedPreferences(CRYPTO_PREFS_NAME, Context.MODE_PRIVATE)
        val encoded = prefs.getString(KEY_ENCRYPTED_PASSPHRASE, null) ?: return null
        val isKeyStoreBacked = prefs.getBoolean(KEY_PASSPHRASE_KEYSTORE_BACKED, true)
        return try {
            if (isKeyStoreBacked) {
                val ivStr = prefs.getString(KEY_PASSPHRASE_IV, null) ?: return null
                val secretKey = getOrCreateKeyStoreKey()
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    secretKey,
                    GCMParameterSpec(GCM_TAG_BITS, Base64.decode(ivStr, Base64.NO_WRAP))
                )
                val decrypted = cipher.doFinal(Base64.decode(encoded, Base64.NO_WRAP))
                String(decrypted, Charsets.UTF_8)
            } else {
                val combined = Base64.decode(encoded, Base64.NO_WRAP)
                if (combined.size <= 16 + IV_LENGTH_BYTES) return null
                val salt = combined.copyOfRange(0, 16)
                val iv = combined.copyOfRange(16, 16 + IV_LENGTH_BYTES)
                val ciphertext = combined.copyOfRange(16 + IV_LENGTH_BYTES, combined.size)
                val derived = deriveKey("SmartAccountantLocalFallbackKey_${context.packageName}", salt)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, derived, GCMParameterSpec(GCM_TAG_BITS, iv))
                String(cipher.doFinal(ciphertext), Charsets.UTF_8)
            }
        } catch (_: Exception) {
            null
        }
    }

    fun clearSavedPassphrase(context: Context) {
        val prefs = context.getSharedPreferences(CRYPTO_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_ENCRYPTED_PASSPHRASE)
            .remove(KEY_PASSPHRASE_IV)
            .remove(KEY_PASSPHRASE_KEYSTORE_BACKED)
            .apply()
    }

    fun encrypt(
        plainBytes: ByteArray,
        passphrase: String,
        format: BackupFormat,
        isAuto: Boolean,
        isScheduled: Boolean,
        timestamp: Long,
        transactionCount: Int,
        cashBoxCount: Int,
        partyCount: Int
    ): ByteArray {
        val trimmed = passphrase.trim()
        require(trimmed.isNotEmpty()) { "كلمة مرور التشفير لا يمكن أن تكون فارغة" }

        val metaJson = JSONObject().apply {
            put("timestamp", timestamp)
            put("txCount", transactionCount)
            put("boxCount", cashBoxCount)
            put("partyCount", partyCount)
            put("format", format.name)
            put("isAuto", isAuto)
            put("isScheduled", isScheduled)
        }.toString().toByteArray(Charsets.UTF_8)

        require(metaJson.size <= 65_535) { "Metadata header too large" }

        val formatCode: Byte = if (format == BackupFormat.ROOM_DB) 1 else 2
        val originCode: Byte = when {
            isScheduled -> 2
            isAuto -> 1
            else -> 0
        }

        val headerStream = ByteArrayOutputStream()
        DataOutputStream(headerStream).use { dos ->
            dos.write(MAGIC)
            dos.writeByte(CONTAINER_VERSION.toInt())
            dos.writeByte(formatCode.toInt())
            dos.writeByte(originCode.toInt())
            dos.writeShort(metaJson.size)
            dos.write(metaJson)
        }
        val headerBytes = headerStream.toByteArray()

        val salt = ByteArray(SALT_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_LENGTH_BYTES).also { secureRandom.nextBytes(it) }
        val key = deriveKey(trimmed, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(headerBytes)
        val ciphertext = cipher.doFinal(plainBytes)

        val output = ByteArrayOutputStream(headerBytes.size + salt.size + iv.size + ciphertext.size)
        output.write(headerBytes)
        output.write(salt)
        output.write(iv)
        output.write(ciphertext)
        return output.toByteArray()
    }

    fun inspectHeader(bytes: ByteArray): EncryptedBackupHeaderInfo? {
        if (!isEncrypted(bytes) || bytes.size < MAGIC.size + 5) return null
        return try {
            val parsed = parseHeader(bytes)
            parsed.info
        } catch (_: Exception) {
            null
        }
    }

    fun inspectEncryptedFile(file: File): EncryptedBackupHeaderInfo? {
        if (!file.exists() || !file.isFile) return null
        return try {
            file.inputStream().use { input ->
                val prefix = ByteArray(MAGIC.size + 5)
                if (input.read(prefix) != prefix.size) return null
                if (!isEncrypted(prefix)) return null
                val metaLen = ByteBuffer.wrap(prefix, MAGIC.size + 3, 2).short.toInt() and 0xFFFF
                if (metaLen > 32_768) return null
                val metaBytes = ByteArray(metaLen)
                DataInputStream(input).readFully(metaBytes)
                val fullHeader = ByteArray(prefix.size + metaLen)
                System.arraycopy(prefix, 0, fullHeader, 0, prefix.size)
                System.arraycopy(metaBytes, 0, fullHeader, prefix.size, metaLen)
                parseHeader(fullHeader).info
            }
        } catch (_: Exception) {
            null
        }
    }

    fun decrypt(encryptedBytes: ByteArray, passphrase: String): DecryptedBackupPayload {
        val trimmed = passphrase.trim()
        if (trimmed.isEmpty()) {
            throw BackupDecryptionException("يرجى إدخال كلمة مرور فك التشفير")
        }
        if (!isEncrypted(encryptedBytes)) {
            throw BackupDecryptionException("صيغة الملف المشفر غير معروفة أو غير صالحة")
        }

        val parsed = try {
            parseHeader(encryptedBytes)
        } catch (e: Exception) {
            throw BackupDecryptionException("تلف في ترويسة الملف المشفر", e)
        }

        val headerEnd = parsed.headerLength
        val minSize = headerEnd + SALT_LENGTH_BYTES + IV_LENGTH_BYTES + 16
        if (encryptedBytes.size < minSize) {
            throw BackupDecryptionException("الملف المشفر غير مكتمل أو تالف")
        }

        val aad = encryptedBytes.copyOfRange(0, headerEnd)
        val salt = encryptedBytes.copyOfRange(headerEnd, headerEnd + SALT_LENGTH_BYTES)
        val iv = encryptedBytes.copyOfRange(headerEnd + SALT_LENGTH_BYTES, headerEnd + SALT_LENGTH_BYTES + IV_LENGTH_BYTES)
        val ciphertext = encryptedBytes.copyOfRange(headerEnd + SALT_LENGTH_BYTES + IV_LENGTH_BYTES, encryptedBytes.size)

        return try {
            val key = deriveKey(trimmed, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aad)
            val plain = cipher.doFinal(ciphertext)
            DecryptedBackupPayload(plainBytes = plain, header = parsed.info)
        } catch (e: Exception) {
            throw BackupDecryptionException("كلمة المرور غير صحيحة أو أن الملف تالف", e)
        }
    }

    private data class ParsedHeader(
        val headerLength: Int,
        val info: EncryptedBackupHeaderInfo
    )

    private fun parseHeader(bytes: ByteArray): ParsedHeader {
        val version = bytes[MAGIC.size]
        require(version == CONTAINER_VERSION) { "Unsupported container version: $version" }
        val formatCode = bytes[MAGIC.size + 1].toInt()
        val originCode = bytes[MAGIC.size + 2].toInt()
        val metaLen = ByteBuffer.wrap(bytes, MAGIC.size + 3, 2).short.toInt() and 0xFFFF
        val metaStart = MAGIC.size + 5
        require(bytes.size >= metaStart + metaLen) { "Truncated header" }
        val metaJsonStr = String(bytes, metaStart, metaLen, Charsets.UTF_8)
        val meta = JSONObject(metaJsonStr)

        val format = when (formatCode) {
            1 -> BackupFormat.ROOM_DB
            2 -> BackupFormat.JSON
            else -> try {
                BackupFormat.valueOf(meta.optString("format", BackupFormat.ROOM_DB.name))
            } catch (_: Exception) {
                BackupFormat.ROOM_DB
            }
        }
        val isScheduled = originCode == 2 || meta.optBoolean("isScheduled", false)
        val isAuto = isScheduled || originCode == 1 || meta.optBoolean("isAuto", false)

        return ParsedHeader(
            headerLength = metaStart + metaLen,
            info = EncryptedBackupHeaderInfo(
                format = format,
                isAuto = isAuto,
                isScheduled = isScheduled,
                timestamp = meta.optLong("timestamp", System.currentTimeMillis()),
                transactionCount = meta.optInt("txCount", 0),
                cashBoxCount = meta.optInt("boxCount", 0),
                partyCount = meta.optInt("partyCount", 0)
            )
        )
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun getOrCreateKeyStoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore")
        keyStore.load(null)
        val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }
}
