package com.scariflabs.horus.terminal

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/**
 * Creates a per-use HMAC key in Android Keystore. The key cannot be used until
 * Android authenticates a strong biometric for this exact CryptoObject.
 * HORUS receives only the success/failure result, never biometric data.
 */
internal class HorusMasterBiometricAuthenticator(context: Context) {
  private val appContext = context.applicationContext

  fun canAuthenticate(): Int =
    BiometricManager.from(appContext).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)

  fun newCryptoObject(): BiometricPrompt.CryptoObject {
    val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
    val key = (keyStore.getKey(KEY_ALIAS, null) as? SecretKey) ?: createKey()
    val mac = Mac.getInstance(HMAC_ALGORITHM).apply { init(key) }
    return BiometricPrompt.CryptoObject(mac)
  }

  /** Recreates an invalidated biometric key after the owner has authenticated with the password. */
  fun refreshAfterPasswordAuthentication() {
    if (canAuthenticate() != BiometricManager.BIOMETRIC_SUCCESS) return
    val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
    keyStore.deleteEntry(KEY_ALIAS)
    createKey()
  }

  /** Proves the CryptoObject was unlocked by Android's biometric prompt. */
  fun verify(result: BiometricPrompt.AuthenticationResult): Boolean {
    val mac = result.cryptoObject?.mac ?: return false
    return try {
      val challenge = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
      mac.doFinal(challenge).isNotEmpty()
    } catch (_: Exception) {
      false
    }
  }

  private fun createKey(): SecretKey {
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, ANDROID_KEY_STORE)
    val builder = KeyGenParameterSpec.Builder(
      KEY_ALIAS,
      KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY,
    )
      .setKeySize(256)
      .setDigests(KeyProperties.DIGEST_SHA256)
      .setUserAuthenticationRequired(true)
      .setInvalidatedByBiometricEnrollment(true)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      builder.setUserAuthenticationParameters(
        0,
        KeyProperties.AUTH_BIOMETRIC_STRONG,
      )
    } else {
      // -1 requires authentication for every cryptographic operation on API 24-29.
      builder.setUserAuthenticationValidityDurationSeconds(-1)
    }
    generator.init(builder.build())
    return generator.generateKey()
  }

  companion object {
    private const val ANDROID_KEY_STORE = "AndroidKeyStore"
    private const val HMAC_ALGORITHM = "HmacSHA256"
    private const val KEY_ALIAS = "horus.master.biometric.hmac.v1"
  }
}
