package com.scariflabs.horus.terminal

import android.app.ActivityManager
import android.app.AlertDialog
import android.app.NotificationManager
import android.text.InputType
import android.widget.EditText
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.provider.Settings
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.module.annotations.ReactModule

/** Small, app-private bridge for the launcher skin and local Alpine login. */
@ReactModule(name = HorusDeviceModule.NAME)
class HorusDeviceModule(
  private val appContext: ReactApplicationContext,
) : ReactContextBaseJavaModule(appContext) {

  private val preferences by lazy {
    appContext.getSharedPreferences(PROFILE_PREFERENCES, Context.MODE_PRIVATE)
  }

  private val horusMasterGate by lazy { HorusMasterRuntime.gate(appContext) }

  private val horusMasterBiometric by lazy { HorusMasterBiometricAuthenticator(appContext) }

  override fun getName(): String = NAME

  /** Owner claim and every later master grant require Android biometric auth or explicit password fallback. */
  @ReactMethod
  fun requestHorusMaster(request: ReadableMap, promise: Promise) {
    val completion = HorusMasterRequestCompletion()
    val input = request.takeIf { it.hasKey("input") }?.getString("input") ?: ""
    val distro = request.takeIf { it.hasKey("distro") }?.getString("distro")
    val password = request.takeIf { it.hasKey("password") }?.getString("password")
    val preflight = try {
      horusMasterGate.inspectRequest(input, distro)
    } catch (_: Exception) {
      resolveHorusMasterDecision(HorusMasterGate.Decision.UNAVAILABLE, promise, completion)
      return
    }
    if (preflight != null && preflight != HorusMasterGate.Decision.OWNER_CLAIM_CONFIRMATION_REQUIRED) {
      resolveHorusMasterDecision(preflight, promise, completion)
      return
    }
    val confirmClaim = preflight == HorusMasterGate.Decision.OWNER_CLAIM_CONFIRMATION_REQUIRED
    if (!confirmClaim) {
      startHorusMasterAuthentication(input, requireNotNull(distro), password, false, promise, completion)
      return
    }

    val activity = appContext.currentActivity
    if (activity == null || activity.isFinishing) {
      resolveHorusMasterDecision(HorusMasterGate.Decision.UNAVAILABLE, promise, completion)
      return
    }
    activity.runOnUiThread {
      if (completion.isCompleted()) return@runOnUiThread
      if (activity.isFinishing || activity.isDestroyed) {
        resolveHorusMasterDecision(HorusMasterGate.Decision.UNAVAILABLE, promise, completion)
        return@runOnUiThread
      }
      try {
        AlertDialog.Builder(activity)
        .setTitle("Claim this HORUS installation?")
        .setMessage(
          "This profile will become the only owner allowed to request HORUS-MASTER on this device. " +
            "Continue only if you are the device owner. This ownership cannot be transferred from another profile.",
        )
        .setNegativeButton("CANCEL") { _, _ ->
          resolveHorusMasterStatus("owner_claim_cancelled", promise, completion)
        }
        .setPositiveButton("CLAIM OWNERSHIP") { _, _ ->
          if (completion.isCompleted()) return@setPositiveButton
          startHorusMasterAuthentication(input, requireNotNull(distro), password, true, promise, completion)
        }
        .setOnCancelListener { resolveHorusMasterStatus("owner_claim_cancelled", promise, completion) }
        .show()
      } catch (_: Exception) {
        resolveHorusMasterDecision(HorusMasterGate.Decision.UNAVAILABLE, promise, completion)
      }
    }
  }

  private fun startHorusMasterAuthentication(
    input: String,
    distro: String,
    password: String?,
    confirmOwnerClaim: Boolean,
    promise: Promise,
    completion: HorusMasterRequestCompletion,
  ) {
    val activity = appContext.currentActivity
    if (activity == null || activity.isFinishing || activity.isDestroyed) {
      resolveHorusMasterDecision(HorusMasterGate.Decision.UNAVAILABLE, promise, completion)
      return
    }
    activity.runOnUiThread {
      if (completion.isCompleted()) return@runOnUiThread
      if (activity.isFinishing || activity.isDestroyed) {
        resolveHorusMasterDecision(HorusMasterGate.Decision.UNAVAILABLE, promise, completion)
        return@runOnUiThread
      }
      val canAuthenticate = runCatching { horusMasterBiometric.canAuthenticate() }
        .getOrDefault(BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE)
      if (canAuthenticate != BiometricManager.BIOMETRIC_SUCCESS) {
        // Devices without an enrolled strong biometric may use the existing password gate.
        completeHorusMasterPasswordFallback(input, distro, password, confirmOwnerClaim, promise, completion)
        return@runOnUiThread
      }

      val cryptoObject = try {
        horusMasterBiometric.newCryptoObject()
      } catch (_: Exception) {
        completeHorusMasterPasswordFallback(input, distro, password, confirmOwnerClaim, promise, completion)
        return@runOnUiThread
      }
      val fragmentActivity = activity as? FragmentActivity
      if (fragmentActivity == null) {
        completeHorusMasterPasswordFallback(input, distro, password, confirmOwnerClaim, promise, completion)
        return@runOnUiThread
      }
      val prompt = BiometricPrompt(
        fragmentActivity,
        ContextCompat.getMainExecutor(fragmentActivity),
        object : BiometricPrompt.AuthenticationCallback() {
          override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            if (completion.isCompleted()) return
            if (activity.isFinishing || activity.isDestroyed) {
              resolveHorusMasterDecision(HorusMasterGate.Decision.UNAVAILABLE, promise, completion)
              return
            }
            if (!completion.claim()) return
            val decision = try {
              if (horusMasterBiometric.verify(result)) {
                horusMasterGate.requestAfterBiometric(input, distro, confirmOwnerClaim)
              } else {
                HorusMasterGate.Decision.UNAVAILABLE
              }
            } catch (_: Exception) {
              HorusMasterGate.Decision.UNAVAILABLE
            }
            resolveHorusMasterDecision(decision, promise, completion, completionClaimed = true)
          }

          override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            if (completion.isCompleted()) return
            if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
              // The user explicitly selected the password fallback.
              completeHorusMasterPasswordFallback(input, distro, password, confirmOwnerClaim, promise, completion)
            } else {
              resolveHorusMasterStatus("biometric_cancelled", promise, completion)
            }
          }
        },
      )
      val promptInfo = BiometricPrompt.PromptInfo.Builder()
        .setTitle("HORUS-MASTER")
        .setSubtitle("Confirma que eres el propietario de HORUS")
        .setDescription("Usa la biometría fuerte configurada en Android o selecciona usar contraseña.")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        .setNegativeButtonText("Usar contraseña")
        .build()
      try {
        prompt.authenticate(promptInfo, cryptoObject)
      } catch (_: Exception) {
        completeHorusMasterPasswordFallback(input, distro, password, confirmOwnerClaim, promise, completion)
      }
    }
  }

  private fun completeHorusMasterPasswordFallback(
    input: String,
    distro: String,
    suppliedPassword: String?,
    confirmOwnerClaim: Boolean,
    promise: Promise,
    completion: HorusMasterRequestCompletion,
  ) {
    if (!suppliedPassword.isNullOrEmpty()) {
      if (!completion.claim()) return
      val decision = try {
        horusMasterGate.request(input, distro, suppliedPassword, confirmOwnerClaim)
      } catch (_: Exception) {
        HorusMasterGate.Decision.UNAVAILABLE
      }
      if (decision == HorusMasterGate.Decision.GRANTED) {
        runCatching { horusMasterBiometric.refreshAfterPasswordAuthentication() }
      }
      resolveHorusMasterDecision(decision, promise, completion, completionClaimed = true)
      return
    }
    val activity = appContext.currentActivity
    if (activity == null || activity.isFinishing || activity.isDestroyed) {
      resolveHorusMasterDecision(HorusMasterGate.Decision.UNAVAILABLE, promise, completion)
      return
    }
    activity.runOnUiThread {
      if (completion.isCompleted()) return@runOnUiThread
      if (activity.isFinishing || activity.isDestroyed) {
        resolveHorusMasterDecision(HorusMasterGate.Decision.UNAVAILABLE, promise, completion)
        return@runOnUiThread
      }
      val passwordField = EditText(activity).apply {
        hint = "Contraseña del perfil propietario"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        setSingleLine(true)
      }
      try {
        AlertDialog.Builder(activity)
        .setTitle("Autenticación alternativa")
        .setMessage("Introduce la contraseña del perfil propietario de HORUS.")
        .setView(passwordField)
        .setNegativeButton("CANCELAR") { _, _ ->
          resolveHorusMasterStatus("password_cancelled", promise, completion)
        }
        .setPositiveButton("VERIFICAR") { _, _ ->
          if (!completion.claim()) return@setPositiveButton
          val decision = try {
            horusMasterGate.request(input, distro, passwordField.text?.toString(), confirmOwnerClaim)
          } catch (_: Exception) {
            HorusMasterGate.Decision.UNAVAILABLE
          }
          if (decision == HorusMasterGate.Decision.GRANTED) {
            runCatching { horusMasterBiometric.refreshAfterPasswordAuthentication() }
          }
          resolveHorusMasterDecision(decision, promise, completion, completionClaimed = true)
        }
        .setOnCancelListener { resolveHorusMasterStatus("password_cancelled", promise, completion) }
        .show()
      } catch (_: Exception) {
        resolveHorusMasterDecision(HorusMasterGate.Decision.UNAVAILABLE, promise, completion)
      }
    }
  }

  private fun resolveHorusMasterStatus(status: String, promise: Promise, completion: HorusMasterRequestCompletion) {
    if (!completion.claim()) return
    promise.resolve(Arguments.createMap().apply {
      putString("status", status)
      putBoolean("active", runCatching { horusMasterGate.isActive() }.getOrDefault(false))
    })
  }

  private fun resolveHorusMasterDecision(
    decision: HorusMasterGate.Decision,
    promise: Promise,
    completion: HorusMasterRequestCompletion,
    completionClaimed: Boolean = false,
  ) {
    if (!completionClaimed && !completion.claim()) return
    if (decision == HorusMasterGate.Decision.GRANTED) {
      val notificationsEnabled = try {
        (appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
          ?.areNotificationsEnabled() == true
      } catch (_: Exception) {
        false
      }
      if (!notificationsEnabled) {
        horusMasterGate.revoke()
        promise.resolve(Arguments.createMap().apply {
          putString("status", "notifications_required")
          putBoolean("active", false)
        })
        return
      }
      try {
        ContextCompat.startForegroundService(
          appContext,
          Intent(appContext, HorusMasterForegroundService::class.java),
        )
      } catch (_: RuntimeException) {
        horusMasterGate.revoke()
        promise.resolve(Arguments.createMap().apply {
          putString("status", "background_service_unavailable")
          putBoolean("active", false)
        })
        return
      }
    }
    promise.resolve(Arguments.createMap().apply {
      putString("status", if (decision == HorusMasterGate.Decision.GRANTED) "success" else decision.name.lowercase())
      putBoolean("active", runCatching { horusMasterGate.isActive() }.getOrDefault(false))
    })
  }

  /** Zero disables time expiry; app lock, logout and process death still revoke the grant. */
  @ReactMethod
  fun getHorusMasterDuration(distro: String, promise: Promise) {
    if (!horusMasterGate.isOwner(distro)) {
      promise.reject("not_owner", "Only the registered HORUS owner can read this setting.")
      return
    }
    promise.resolve(preferences.getLong(KEY_MASTER_DURATION_MS, HorusMasterGate.DEFAULT_GRANT_DURATION_MS).toDouble())
  }

  /** Configure the next grant's expiry: zero means manual/session revocation only. */
  @ReactMethod
  fun setHorusMasterDuration(distro: String, durationMs: Double, promise: Promise) {
    if (!horusMasterGate.isOwner(distro)) {
      promise.reject("not_owner", "Only the registered HORUS owner can change this setting.")
      return
    }
    val value = durationMs.toLong()
    val valid = durationMs.isFinite() && durationMs == value.toDouble() &&
      (value == 0L || value in HorusMasterGate.MIN_CONFIGURABLE_DURATION_MS..HorusMasterGate.MAX_CONFIGURABLE_DURATION_MS)
    if (!valid) {
      promise.reject("invalid_duration", "Duration must be zero or between one minute and 365 days.")
      return
    }
    val saved = preferences.edit().putLong(KEY_MASTER_DURATION_MS, value).commit()
    if (!saved) {
      promise.reject("duration_save_failed", "Could not save HORUS-MASTER duration.")
      return
    }
    promise.resolve(value.toDouble())
  }

  @ReactMethod
  fun getHorusMasterOwnershipStatus(distro: String, promise: Promise) {
    promise.resolve(horusMasterGate.ownershipStatus(distro))
  }

  @ReactMethod
  fun isHorusMasterOwner(distro: String, promise: Promise) {
    promise.resolve(horusMasterGate.isOwner(distro))
  }

  @ReactMethod
  fun isHorusMasterActive(promise: Promise) {
    promise.resolve(horusMasterGate.isActive())
  }

  /** Must be called when the owner session ends or the app locks. */
  @ReactMethod
  fun revokeHorusMaster(promise: Promise) {
    horusMasterGate.revoke()
    appContext.stopService(Intent(appContext, HorusMasterForegroundService::class.java))
    promise.resolve(null)
  }

  @ReactMethod
  fun getDeviceSnapshot(promise: Promise) {
    try {
      val stat = StatFs(appContext.filesDir.absolutePath)
      val memory = ActivityManager.MemoryInfo()
      val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
      activityManager.getMemoryInfo(memory)
      val battery = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
      val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
      val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
      val batteryPercent = if (level >= 0 && scale > 0) {
        (level.toDouble() / scale.toDouble() * 100.0).coerceIn(0.0, 100.0)
      } else {
        0.0
      }
      promise.resolve(
        Arguments.createMap().apply {
          putDouble("freeStorageBytes", stat.availableBytes.toDouble().coerceAtLeast(0.0))
          putDouble("totalStorageBytes", stat.totalBytes.toDouble().coerceAtLeast(0.0))
          putDouble("freeMemoryBytes", memory.availMem.toDouble().coerceAtLeast(0.0))
          putDouble("totalMemoryBytes", memory.totalMem.toDouble().coerceAtLeast(0.0))
          putBoolean("wifiConnected", isWifiConnected())
          putBoolean("online", isOnline())
          putDouble("batteryPercent", batteryPercent)
          putDouble("capturedAtMs", System.currentTimeMillis().toDouble())
        },
      )
    } catch (_: Exception) {
      promise.reject("device_snapshot_failed", "device metrics unavailable")
    }
  }

  /** The configured users, at most one per distribution. */
  @ReactMethod
  fun getProfile(promise: Promise) {
    val core = PasswordGate.users(appContext)
    val users = core.users()
    promise.resolve(
      Arguments.createMap().apply {
        putBoolean("configured", users.isNotEmpty())
        putBoolean("accountIntro", core.needsAccountIntro())
        if (users.isNotEmpty()) putBoolean("hasPassword", true)
        putArray(
          "users",
          Arguments.createArray().apply {
            users.forEach { user ->
              pushMap(
                Arguments.createMap().apply {
                  putString("distro", user.distro)
                  putString("username", user.username)
                  putString("avatar", user.avatar)
                },
              )
            }
          },
        )
      },
    )
  }

  /** The upgrade card on Home was opened or closed; never show it again. */
  @ReactMethod
  fun dismissAccountIntro(promise: Promise) {
    runCatching { PasswordGate.users(appContext).dismissAccountIntro() }
    promise.resolve(null)
  }

  /** Adds the user for one distribution. Never replaces an existing user, or its lock could be reset without the password. */
  @ReactMethod
  fun saveProfile(request: ReadableMap, promise: Promise) {
    fun text(key: String) = request.takeIf { it.hasKey(key) }?.getString(key)
    val distro = text("distro")
    val username = text("username")
    val avatar = text("avatar")
    val password = text("password")
    val result = if (distro == null || username == null || avatar == null || password == null) {
      null
    } else {
      PasswordGate.create(appContext, distro, username, avatar, password)
    }
    promise.resolve(
      Arguments.createMap().apply {
        when (result) {
          ProfileUsersCore.CreateResult.CREATED -> putString("status", "success")
          null -> {
            putString("status", "error")
            putString("errorCode", "invalid_request")
          }
          else -> {
            putString("status", "error")
            putString("errorCode", result.name.lowercase())
          }
        }
      },
    )
  }

  /** Renames the signed-in user or changes their avatar; a rename restarts SSH as the new name. */
  @ReactMethod
  fun updateProfile(request: ReadableMap, promise: Promise) {
    fun text(key: String) = request.takeIf { it.hasKey(key) }?.getString(key)
    val distro = text("distro")
    val username = text("username")
    val avatar = text("avatar")
    val before = distro?.let { TerminalGuestIdentity.readStoredUsername(appContext, it) }
    val result = if (distro == null || username == null || avatar == null) null else PasswordGate.update(appContext, distro, username, avatar)
    if (result == ProfileUsersCore.UpdateResult.UPDATED && before != username) {
      RemoteAccessController(appContext).restartIfEnabled()
    }
    promise.resolve(
      Arguments.createMap().apply {
        when (result) {
          ProfileUsersCore.UpdateResult.UPDATED -> putString("status", "success")
          null -> {
            putString("status", "error")
            putString("errorCode", "invalid_request")
          }
          else -> {
            putString("status", "error")
            putString("errorCode", result.name.lowercase())
          }
        }
      },
    )
  }

  /** Checks one user's password against the shared attempt limit. */
  @ReactMethod
  fun verifyPassword(request: ReadableMap, promise: Promise) {
    val distro = request.takeIf { it.hasKey("distro") }?.getString("distro")
    val password = request.takeIf { it.hasKey("password") }?.getString("password")
    val result = Arguments.createMap()
    if (distro == null) {
      result.putString("status", "error")
      promise.resolve(result)
      return
    }
    when (val check = PasswordGate.verify(appContext, distro, password)) {
      ProfileUsersCore.Check.Success -> result.putString("status", "success")
      is ProfileUsersCore.Check.Locked -> {
        result.putString("status", "locked")
        result.putDouble("retryAfterMs", check.retryAfterMs.toDouble())
      }
      ProfileUsersCore.Check.Incorrect, ProfileUsersCore.Check.Unavailable -> result.putString("status", "error")
    }
    promise.resolve(result)
  }

  /** Whether Android will let sessions keep running and tell the user about them. */
  @ReactMethod
  fun getBackgroundPermissions(promise: Promise) {
    val notifications = (appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
      .areNotificationsEnabled()
    val power = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    val batteryUnrestricted = power.isIgnoringBatteryOptimizations(appContext.packageName)
    promise.resolve(
      Arguments.createMap().apply {
        putBoolean("notifications", notifications)
        putBoolean("batteryUnrestricted", batteryUnrestricted)
      },
    )
  }

  /** Shows Android's own "let Horus run in the background" dialog. */
  @ReactMethod
  fun requestBatteryUnrestricted(promise: Promise) {
    promise.resolve(
      openSystemScreen(
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${appContext.packageName}")),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
      ),
    )
  }

  /** For when the notification prompt was refused for good. */
  @ReactMethod
  fun openNotificationSettings(promise: Promise) {
    val appNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
    } else {
      Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${appContext.packageName}"))
    }
    promise.resolve(openSystemScreen(appNotifications, null))
  }

  private fun openSystemScreen(primary: Intent, fallback: Intent?): Boolean {
    val activity = appContext.currentActivity
    val launcher = activity ?: appContext
    for (intent in listOfNotNull(primary, fallback)) {
      if (activity == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      try {
        launcher.startActivity(intent)
        return true
      } catch (_: RuntimeException) {
        // Some vendors remove these screens; try the next one.
      }
    }
    return false
  }

  @ReactMethod
  fun getRemoteAccess(promise: Promise) {
    try {
      promise.resolve(remoteAccessMap(RemoteAccessController(appContext).snapshot()))
    } catch (_: Exception) {
      promise.resolve(Arguments.createMap().apply { putString("status", "error") })
    }
  }

  @ReactMethod
  fun setRemoteAccessEnabled(enabled: Boolean, promise: Promise) {
    try {
      val controller = RemoteAccessController(appContext)
      if (enabled) controller.enable() else controller.disable()
      promise.resolve(remoteAccessMap(controller.snapshot()))
    } catch (_: Exception) {
      promise.resolve(Arguments.createMap().apply { putString("status", "error") })
    }
  }

  @ReactMethod
  fun revokeRemoteComputer(fingerprint: String, promise: Promise) {
    try {
      val controller = RemoteAccessController(appContext)
      controller.store.removeKey(fingerprint)
      promise.resolve(remoteAccessMap(controller.snapshot()))
    } catch (_: Exception) {
      promise.resolve(Arguments.createMap().apply { putString("status", "error") })
    }
  }

  private fun remoteAccessMap(snapshot: RemoteAccessController.Snapshot) = Arguments.createMap().apply {
    putString("status", "success")
    putBoolean("enabled", snapshot.enabled)
    putString("state", snapshot.state)
    putString("detail", snapshot.detail)
    putInt("port", RemoteAccess.PORT)
    putArray(
      "computers",
      Arguments.createArray().apply {
        snapshot.keys.forEach { key ->
          pushMap(
            Arguments.createMap().apply {
              putString("fingerprint", key.fingerprint)
              putString("label", key.label)
              putBoolean("managed", key.managed)
            },
          )
        }
      },
    )
  }

  @ReactMethod
  fun getGithubAccount(promise: Promise) {
    val username = preferences.getString(KEY_GITHUB_USERNAME, null)
    val avatarUrl = preferences.getString(KEY_GITHUB_AVATAR_URL, null)
    promise.resolve(
      Arguments.createMap().apply {
        if (username != null && GITHUB_USERNAME_PATTERN.matches(username)) {
          putString("username", username)
          if (avatarUrl != null && GITHUB_AVATAR_PATH_PATTERN.matches(avatarUrl)) putString("avatarUrl", avatarUrl)
        }
      },
    )
  }

  @ReactMethod
  fun saveGithubAccount(request: ReadableMap, promise: Promise) {
    val username = request.takeIf { it.hasKey("username") }?.getString("username")
    val avatarUrl = request.takeIf { it.hasKey("avatarUrl") }?.getString("avatarUrl")
    if (username == null || !GITHUB_USERNAME_PATTERN.matches(username) ||
      (avatarUrl != null && !GITHUB_AVATAR_PATH_PATTERN.matches(avatarUrl))
    ) {
      promise.resolve(Arguments.createMap().apply { putString("status", "error") })
      return
    }
    preferences.edit().apply {
      putString(KEY_GITHUB_USERNAME, username)
      if (avatarUrl == null) remove(KEY_GITHUB_AVATAR_URL) else putString(KEY_GITHUB_AVATAR_URL, avatarUrl)
    }.apply()
    promise.resolve(Arguments.createMap().apply { putString("status", "success") })
  }

  @ReactMethod
  fun clearGithubAccount(promise: Promise) {
    preferences.edit()
      .remove(KEY_GITHUB_USERNAME)
      .remove(KEY_GITHUB_AVATAR_URL)
      .apply()
    promise.resolve(Arguments.createMap().apply { putString("status", "success") })
  }

  private fun isWifiConnected(): Boolean {
    val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
  }

  /** A network Android has validated as reaching the internet. */
  private fun isOnline(): Boolean {
    val manager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
      capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
  }

  companion object {
  const val NAME = "HorusDevice"
    private const val PROFILE_PREFERENCES = "horus_profile"
    private const val KEY_MASTER_DURATION_MS = "horus_master_duration_ms"
    private const val KEY_GITHUB_USERNAME = "github_username"
    private const val KEY_GITHUB_AVATAR_URL = "github_avatar_url"
    private val GITHUB_USERNAME_PATTERN = Regex("[A-Za-z0-9][A-Za-z0-9-]{0,38}")
    private val GITHUB_AVATAR_PATH_PATTERN = Regex("https://avatars\\.githubusercontent\\.com/[A-Za-z0-9._~!$'()*+,;=:@%/-]{1,256}")
  }
}
