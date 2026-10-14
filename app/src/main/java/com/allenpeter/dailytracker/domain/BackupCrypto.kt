package com.allenpeter.dailytracker.domain

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-protected backups: AES-256-GCM with a key made from the password (PBKDF2, 120,000
 * rounds, random salt). Without the password the backup can't be read — not even by us.
 */
object BackupCrypto {
    private const val ROUNDS = 120_000

    data class Sealed(val salt: String, val iv: String, val data: String)

    class WrongPassword : Exception("That password doesn't open this backup.")

    fun seal(plain: String, password: String): Sealed {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        val out = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return Sealed(b64.encodeToString(salt), b64.encodeToString(iv), b64.encodeToString(out))
    }

    fun open(sealed: Sealed, password: String): String {
        val b64 = Base64.getDecoder()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        return try {
            cipher.init(Cipher.DECRYPT_MODE, key(password, b64.decode(sealed.salt)), GCMParameterSpec(128, b64.decode(sealed.iv)))
            String(cipher.doFinal(b64.decode(sealed.data)), Charsets.UTF_8)
        } catch (e: javax.crypto.AEADBadTagException) {
            throw WrongPassword()
        }
    }

    private fun key(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }
}
