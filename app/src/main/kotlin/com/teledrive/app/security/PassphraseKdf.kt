package com.teledrive.app.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PBKDF2-HMAC-SHA256 key derivation and per-file share-token serialization.
 */
object PassphraseKdf {
  private const val ITERATIONS = 210_000
  private const val KEY_BITS = 256
  private const val SALT_BYTES = 16
  private val random = SecureRandom()

  fun generateSalt(): ByteArray = ByteArray(SALT_BYTES).also { random.nextBytes(it) }

  fun deriveMasterKey(passphrase: String, salt: ByteArray): ByteArray {
    require(passphrase.isNotEmpty()) { "Passphrase cannot be empty" }
    val spec = PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, KEY_BITS)
    return try {
      SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
      spec.clearPassword()
    }
  }

  fun computeVerifier(masterKey: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(
      "TeleDrive-Verifier-v1".toByteArray(Charsets.UTF_8) + masterKey,
    )

  fun verifyMasterKey(masterKey: ByteArray, expectedVerifier: ByteArray): Boolean =
    MessageDigest.isEqual(computeVerifier(masterKey), expectedVerifier)

  fun encodeShareKey(fileKey: ByteArray): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(fileKey)

  fun decodeShareKey(token: String): ByteArray =
    Base64.getUrlDecoder().decode(token.trim())
}
