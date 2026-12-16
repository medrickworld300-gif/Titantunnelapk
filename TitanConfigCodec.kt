package com.titan.tunnel.core.config

import com.titan.tunnel.core.model.ConfigLocks
import com.titan.tunnel.core.model.Profile
import com.titan.tunnel.data.TitanJson
import kotlinx.serialization.encodeToString
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Format .titan : "TITAN1" | sel(16) | iv(12) | AES-256-GCM(JSON du profil).
 * Clé dérivée par PBKDF2-HMAC-SHA256 depuis la phrase secrète (ou une clé interne si vide).
 *
 * Les verrous (payload, SNI, serveur, données mobiles, anti-root) sont appliqués par l'application :
 * ils dissuadent la modification courante mais ne remplacent pas une vraie protection côté serveur.
 */
object TitanConfigCodec {
    private const val MAGIC = "TITAN1"
    private const val ITERATIONS = 120_000
    private const val DEFAULT_PASSPHRASE = "titan-tunnel-default-key"

    fun export(
        profile: Profile,
        passphrase: String,
        validityDays: Int?,
        locks: ConfigLocks
    ): ByteArray {
        val toExport = profile.copy(
            expiresAt = validityDays?.let { System.currentTimeMillis() + it * 86_400_000L },
            locks = locks,
            imported = true
        )
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, deriveKey(passphrase, salt), GCMParameterSpec(128, iv))
            updateAAD(MAGIC.toByteArray())
        }
        val ciphertext = cipher.doFinal(TitanJson.encodeToString(toExport).toByteArray())
        return MAGIC.toByteArray() + salt + iv + ciphertext
    }

    fun import(bytes: ByteArray, passphrase: String): Result<Profile> = runCatching {
        val header = MAGIC.toByteArray()
        require(bytes.size > header.size + 28 && bytes.copyOfRange(0, header.size).contentEquals(header)) {
            "Fichier .titan invalide"
        }
        val salt = bytes.copyOfRange(header.size, header.size + 16)
        val iv = bytes.copyOfRange(header.size + 16, header.size + 28)
        val data = bytes.copyOfRange(header.size + 28, bytes.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, deriveKey(passphrase, salt), GCMParameterSpec(128, iv))
            updateAAD(header)
        }
        val profile = TitanJson.decodeFromString<Profile>(String(cipher.doFinal(data)))
        profile.expiresAt?.let { require(it > System.currentTimeMillis()) { "Configuration expirée" } }
        profile.copy(id = java.util.UUID.randomUUID().toString(), imported = true)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val pass = passphrase.ifEmpty { DEFAULT_PASSPHRASE }
        val spec = PBEKeySpec(pass.toCharArray(), salt, ITERATIONS, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(key, "AES")
    }
}
