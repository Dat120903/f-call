package com.fcall.app.core.security

import android.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phone number encryption/decryption and masking utilities
 */
@Singleton
class FCallSecurityManager @Inject constructor() {

    companion object {
        private const val ALGORITHM = "AES/CBC/PKCS5Padding"
        private const val KEY_ALGORITHM = "AES"
        private const val SECRET_KEY_FACTORY = "PBKDF2WithHmacSHA256"
        private const val ITERATION_COUNT = 65536
        private const val KEY_LENGTH = 256
        
        private const val SALT = "FCallSecureSalt2024"
        private const val IV = "FCallInitVector!"  // 16 bytes
        private const val HASH_SALT = "FCallSecretHashingSalt2024"
    }

    private var secretKey: SecretKeySpec? = null

    fun initialize(masterKey: String) {
        val factory = SecretKeyFactory.getInstance(SECRET_KEY_FACTORY)
        val spec = PBEKeySpec(masterKey.toCharArray(), SALT.toByteArray(), ITERATION_COUNT, KEY_LENGTH)
        val tmp = factory.generateSecret(spec)
        secretKey = SecretKeySpec(tmp.encoded, KEY_ALGORITHM)
    }

    fun encryptPhone(phoneNumber: String): String {
        val key = secretKey ?: throw IllegalStateException("FCallSecurityManager not initialized")
        val cipher = Cipher.getInstance(ALGORITHM)
        val ivSpec = IvParameterSpec(IV.toByteArray())
        cipher.init(Cipher.ENCRYPT_MODE, key, ivSpec)
        val encrypted = cipher.doFinal(phoneNumber.toByteArray())
        return Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    fun decryptPhone(encryptedPhone: String): String {
        val key = secretKey ?: throw IllegalStateException("FCallSecurityManager not initialized")
        val cipher = Cipher.getInstance(ALGORITHM)
        val ivSpec = IvParameterSpec(IV.toByteArray())
        cipher.init(Cipher.DECRYPT_MODE, key, ivSpec)
        val decoded = Base64.decode(encryptedPhone, Base64.NO_WRAP)
        val decrypted = cipher.doFinal(decoded)
        return String(decrypted)
    }

    fun maskPhone(phoneNumber: String): String {
        if (phoneNumber.any { it.isLetter() }) return phoneNumber
        val cleaned = phoneNumber.replace(Regex("[^0-9]"), "")
        return when {
            cleaned.length >= 10 -> {
                val visible = cleaned.substring(0, cleaned.length - 4)
                if (visible.length > 6) "${visible.substring(0, 6)}-XXXX" else "$visible-XXXX"
            }
            cleaned.length >= 4 -> "${cleaned.substring(0, cleaned.length - 4)}-XXXX"
            else -> "XXXX"
        }
    }

    fun normalizePhone(phone: String): String {
        if (phone.any { it.isLetter() }) return phone.trim()
        var cleaned = phone.trim()
        if (cleaned.startsWith("+84")) cleaned = "0" + cleaned.substring(3)
        else if (cleaned.startsWith("84")) cleaned = "0" + cleaned.substring(2)
        return cleaned.replace(Regex("[^0-9]"), "")
    }

    fun generatePhoneHash(phoneNumber: String): String {
        val input = normalizePhone(phoneNumber) + HASH_SALT
        val bytes = java.security.MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun getLastTwoDigits(phoneNumber: String): String {
        val cleaned = normalizePhone(phoneNumber)
        return if (cleaned.length >= 2) cleaned.takeLast(2) else cleaned
    }

    fun formatPhone(phone: String): String {
        val cleaned = phone.replace(Regex("[^0-9]"), "")
        return when {
            cleaned.length == 10 -> "${cleaned.substring(0,4)} ${cleaned.substring(4,7)} ${cleaned.substring(7)}"
            cleaned.length == 11 -> "${cleaned.substring(0,3)} ${cleaned.substring(3,6)} ${cleaned.substring(6,9)} ${cleaned.substring(9)}"
            else -> cleaned
        }
    }
}
