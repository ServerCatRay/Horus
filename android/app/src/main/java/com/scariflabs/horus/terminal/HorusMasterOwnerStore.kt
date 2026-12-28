package com.scariflabs.horus.terminal

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

internal sealed class HorusMasterOwnerRecord {
  object Unclaimed : HorusMasterOwnerRecord()
  data class Valid(val distro: String) : HorusMasterOwnerRecord()
  object Invalid : HorusMasterOwnerRecord()
}

internal interface HorusMasterOwnerStore {
  fun read(): HorusMasterOwnerRecord
  fun claim(distro: String): Boolean
}

/**
 * Authenticates the installation owner record with an HMAC key held by
 * Android Keystore. Legacy unsigned owner values are deliberately invalid:
 * they must never be silently trusted or replaced by a new claimant.
 */
internal class AndroidHorusMasterOwnerStore(
  private val preferences: SharedPreferences,
  private val keyStoreFactory: () -> KeyStore = { KeyStore.getInstance(ANDROID_KEY_STORE) },
  private val keyGeneratorFactory: () -> KeyGenerator = {
    KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ANDROID_KEY_STORE)
  },
) : HorusMasterOwnerStore {

  @Synchronized
  override fun read(): HorusMasterOwnerRecord {
    val owner = preferences.getString(KEY_OWNER_DISTRO, null)
    val signature = preferences.getString(KEY_OWNER_SIGNATURE, null)
    if (owner == null && signature == null) {
      return HorusMasterOwnerRecord.Unclaimed
    }
    if (owner == null || signature.isNullOrBlank() || owner !in ProfileUsersCore.DISTROS) {
      return HorusMasterOwnerRecord.Invalid
    }

    return try {
      val keyStore = keyStoreFactory().apply { load(null) }
      val key = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        ?: return HorusMasterOwnerRecord.Invalid
      val supplied = Base64.decode(signature, Base64.NO_WRAP)
      val expected = hmac(key, owner)
      if (MessageDigest.isEqual(expected, supplied)) {
        HorusMasterOwnerRecord.Valid(owner)
      } else {
        HorusMasterOwnerRecord.Invalid
      }
    } catch (_: Exception) {
      HorusMasterOwnerRecord.Invalid
    }
  }

  @Synchronized
  override fun claim(distro: String): Boolean {
    if (distro !in ProfileUsersCore.DISTROS || read() !== HorusMasterOwnerRecord.Unclaimed) return false
    return try {
      val key = getOrCreateKey()
      val signature = Base64.encodeToString(hmac(key, distro), Base64.NO_WRAP)
      val committed = preferences.edit()
        .putString(KEY_OWNER_DISTRO, distro)
        .putString(KEY_OWNER_SIGNATURE, signature)
        .commit()
      if (!committed) {
        // SharedPreferences updates its in-memory map before disk I/O. Clear
        // that transient claim too, so a failed commit cannot grant this run.
        preferences.edit()
          .remove(KEY_OWNER_DISTRO)
          .remove(KEY_OWNER_SIGNATURE)
          .commit()
        false
      } else {
        (read() as? HorusMasterOwnerRecord.Valid)?.distro == distro
      }
    } catch (_: Exception) {
      false
    }
  }

  private fun getOrCreateKey(): SecretKey {
    val keyStore = keyStoreFactory().apply { load(null) }
    val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val generator = keyGeneratorFactory()
    generator.init(
      KeyGenParameterSpec.Builder(
        KEY_ALIAS,
        KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
      )
        .setKeySize(256)
        .setDigests(KeyProperties.DIGEST_SHA256)
        .build(),
    )
    return generator.generateKey()
  }

  private fun hmac(key: SecretKey, distro: String): ByteArray {
    val mac = Mac.getInstance(HMAC_ALGORITHM)
    mac.init(key)
    mac.update(RECORD_DOMAIN.toByteArray(Charsets.UTF_8))
    mac.update(byteArrayOf(0))
    return mac.doFinal(distro.toByteArray(Charsets.UTF_8))
  }

  companion object {
    private const val ANDROID_KEY_STORE = "AndroidKeyStore"
    private const val HMAC_ALGORITHM = "HmacSHA256"
    private const val KEY_ALIAS = "horus.master.owner.hmac.v1"
    private const val RECORD_DOMAIN = "HORUS-MASTER-OWNER-V1"
    private const val KEY_OWNER_DISTRO = "horus_master_owner_distro"
    private const val KEY_OWNER_SIGNATURE = "horus_master_owner_signature"
  }
}
