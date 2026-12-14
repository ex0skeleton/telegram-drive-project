package com.teledrive.app.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed AndroidKeyStore vault storing sensitive configuration, TDLib DB key,
 * and vault passphrase key material encrypted with AES-256-GCM.
 */
class KeystoreVault(context: Context) {
  private val prefs: SharedPreferences =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private fun getOrCreateKeyStoreAesKey(): SecretKey {
    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec =
      KeyGenParameterSpec.Builder(
          KEY_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .setUserAuthenticationRequired(false)
        .build()
    keyGenerator.init(spec)
    return keyGenerator.generateKey()
  }

  private fun encryptString(plaintext: String): String {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKeyStoreAesKey())
    val iv = cipher.iv
    val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
    val combined = ByteArray(iv.size + ciphertext.size)
    System.arraycopy(iv, 0, combined, 0, iv.size)
    System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
    return Base64.encodeToString(combined, Base64.NO_WRAP)
  }

  private fun decryptString(encoded: String): String? {
    return runCatching {
      val combined = Base64.decode(encoded, Base64.NO_WRAP)
      if (combined.size <= 12) return null
      val iv = combined.copyOfRange(0, 12)
      val ciphertext = combined.copyOfRange(12, combined.size)
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateKeyStoreAesKey(), GCMParameterSpec(128, iv))
      String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }.getOrNull()
  }

  fun putSecret(key: String, value: String?) {
    prefs.edit {
      if (value == null) remove(key) else putString(key, encryptString(value))
    }
  }

  fun getSecret(key: String): String? {
    val raw = prefs.getString(key, null) ?: return null
    return decryptString(raw)
  }

  fun putSecretBytes(key: String, bytes: ByteArray?) {
    putSecret(key, bytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) })
  }

  fun getSecretBytes(key: String): ByteArray? =
    getSecret(key)?.let { runCatching { Base64.decode(it, Base64.NO_WRAP) }.getOrNull() }

  /**
   * Returns a persistent 32-byte encryption key for TDLib's local SQLite cache.
   */
  fun getOrCreateTdlibDbKey(): ByteArray {
    getSecretBytes(KEY_TDLIB_DB)?.let { if (it.size == 32) return it }
    val generated = ByteArray(32).also { SecureRandom().nextBytes(it) }
    putSecretBytes(KEY_TDLIB_DB, generated)
    return generated
  }

  /**
   * Returns an active vault master key: either user-passphrase-derived (if passphrase configured)
   * or a hardware-Keystore-wrapped automatic 256-bit vault key so encryption works immediately.
   */
  fun getOrCreateAutoVaultKey(): ByteArray {
    getSecretBytes(KEY_AUTO_VAULT)?.let { if (it.size == 32) return it }
    val generated = ByteArray(32).also { SecureRandom().nextBytes(it) }
    putSecretBytes(KEY_AUTO_VAULT, generated)
    return generated
  }

  var apiId: Int
    get() = getSecret(KEY_API_ID)?.toIntOrNull() ?: 0
    set(value) = putSecret(KEY_API_ID, if (value > 0) value.toString() else null)

  var apiHash: String
    get() = getSecret(KEY_API_HASH).orEmpty()
    set(value) = putSecret(KEY_API_HASH, value.takeIf { it.isNotBlank() })

  var driveChatId: Long?
    get() = getSecret(KEY_DRIVE_CHAT_ID)?.toLongOrNull()
    set(value) = putSecret(KEY_DRIVE_CHAT_ID, value?.toString())

  var publicShareChatId: Long?
    get() = getSecret(KEY_PUBLIC_CHAT_ID)?.toLongOrNull()
    set(value) = putSecret(KEY_PUBLIC_CHAT_ID, value?.toString())

  var publicShareChannelUsername: String
    get() = getSecret(KEY_PUBLIC_CHANNEL_USERNAME).orEmpty()
    set(value) = putSecret(KEY_PUBLIC_CHANNEL_USERNAME, value.takeIf { it.isNotBlank() })

  var manifestMessageId: Long?
    get() = getSecret(KEY_MANIFEST_MSG_ID)?.toLongOrNull()
    set(value) = putSecret(KEY_MANIFEST_MSG_ID, value?.toString())

  var isDemoMode: Boolean
    get() = prefs.getBoolean(KEY_DEMO_MODE, false)
    set(value) = prefs.edit { putBoolean(KEY_DEMO_MODE, value) }

  var encryptionByDefault: Boolean
    get() = prefs.getBoolean(KEY_ENCRYPT_DEFAULT, true)
    set(value) = prefs.edit { putBoolean(KEY_ENCRYPT_DEFAULT, value) }

  var biometricLockEnabled: Boolean
    get() = prefs.getBoolean(KEY_BIOMETRIC_LOCK, false)
    set(value) = prefs.edit { putBoolean(KEY_BIOMETRIC_LOCK, value) }

  var screenshotProtectionEnabled: Boolean
    get() = prefs.getBoolean(KEY_SCREENSHOT_PROTECT, true)
    set(value) = prefs.edit { putBoolean(KEY_SCREENSHOT_PROTECT, value) }

  var hasCustomPassphrase: Boolean
    get() = getSecretBytes(KEY_PASSPHRASE_SALT) != null && getSecretBytes(KEY_PASSPHRASE_VERIFIER) != null
    private set(_) {}

  fun setCustomPassphrase(passphrase: String): ByteArray {
    val salt = PassphraseKdf.generateSalt()
    val derived = PassphraseKdf.deriveMasterKey(passphrase, salt)
    val verifier = PassphraseKdf.computeVerifier(derived)
    putSecretBytes(KEY_PASSPHRASE_SALT, salt)
    putSecretBytes(KEY_PASSPHRASE_VERIFIER, verifier)
    putSecretBytes(KEY_ACTIVE_VAULT_KEY, derived)
    return derived
  }

  fun unlockWithPassphrase(passphrase: String): ByteArray? {
    val salt = getSecretBytes(KEY_PASSPHRASE_SALT) ?: return null
    val verifier = getSecretBytes(KEY_PASSPHRASE_VERIFIER) ?: return null
    val derived = PassphraseKdf.deriveMasterKey(passphrase, salt)
    if (!PassphraseKdf.verifyMasterKey(derived, verifier)) return null
    putSecretBytes(KEY_ACTIVE_VAULT_KEY, derived)
    return derived
  }

  fun getActiveVaultKey(): ByteArray {
    if (hasCustomPassphrase) {
      getSecretBytes(KEY_ACTIVE_VAULT_KEY)?.let { if (it.size == 32) return it }
    }
    return getOrCreateAutoVaultKey()
  }

  fun clearAllSecrets() {
    prefs.edit { clear() }
  }

  companion object {
    private const val PREFS_NAME = "teledrive_secure_vault"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "teledrive_master_wrap_key"
    private const val KEY_TDLIB_DB = "tdlib_db_key"
    private const val KEY_AUTO_VAULT = "auto_vault_key"
    private const val KEY_ACTIVE_VAULT_KEY = "active_vault_key"
    private const val KEY_PASSPHRASE_SALT = "passphrase_salt"
    private const val KEY_PASSPHRASE_VERIFIER = "passphrase_verifier"
    private const val KEY_API_ID = "tg_api_id"
    private const val KEY_API_HASH = "tg_api_hash"
    private const val KEY_DRIVE_CHAT_ID = "tg_drive_chat_id"
    private const val KEY_PUBLIC_CHAT_ID = "tg_public_chat_id"
    private const val KEY_PUBLIC_CHANNEL_USERNAME = "tg_public_username"
    private const val KEY_MANIFEST_MSG_ID = "tg_manifest_msg_id"
    private const val KEY_DEMO_MODE = "demo_mode"
    private const val KEY_ENCRYPT_DEFAULT = "encrypt_default"
    private const val KEY_BIOMETRIC_LOCK = "biometric_lock"
    private const val KEY_SCREENSHOT_PROTECT = "screenshot_protect"
  }
}
