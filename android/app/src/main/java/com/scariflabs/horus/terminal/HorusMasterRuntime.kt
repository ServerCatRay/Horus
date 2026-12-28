package com.scariflabs.horus.terminal

import android.content.Context

/**
 * One in-process gate shared by the React Native device module and the
 * HORUS-MASTER foreground service. The service intentionally runs in the
 * default app process; process death destroys this in-memory grant.
 */
internal object HorusMasterRuntime {
  @Volatile private var instance: HorusMasterGate? = null

  fun gate(context: Context): HorusMasterGate {
    instance?.let { return it }
    return synchronized(this) {
      instance ?: run {
        val app = context.applicationContext
        val preferences = app.getSharedPreferences("horus_profile", Context.MODE_PRIVATE)
        HorusMasterGate(
          ownerStore = AndroidHorusMasterOwnerStore(preferences),
          verifyPassword = { distro, password -> PasswordGate.verify(app, distro, password) },
          grantDurationMs = {
            preferences.getLong("horus_master_duration_ms", HorusMasterGate.DEFAULT_GRANT_DURATION_MS)
          },
        ).also { instance = it }
      }
    }
  }
}
