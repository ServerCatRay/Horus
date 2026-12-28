package com.scariflabs.horus.terminal

/**
 * Native owner gate for HORUS-MASTER.
 *
 * The trigger is only a request. The first successfully reauthenticated
 * profile claims ownership on this installation; later requests must use
 * that same distribution. The grant lives only in this process and expires
 * after inactivity. Call revoke() when the owner session ends.
 */
internal class HorusMasterGate(
  private val store: ProfileKeyValues,
  private val verifyPassword: (distro: String, password: String?) -> ProfileUsersCore.Check,
  private val clock: () -> Long = android.os.SystemClock::elapsedRealtime,
) {
  enum class Decision {
    GRANTED,
    NOT_REQUESTED,
    INVALID_PROFILE,
    NOT_OWNER,
    INCORRECT_PASSWORD,
    LOCKED,
    UNAVAILABLE,
  }

  private var grantExpiresAtMs = 0L

  @Synchronized
  fun request(input: String, distro: String?, password: String?): Decision {
    if (!TRIGGER_PATTERN.containsMatchIn(input)) return Decision.NOT_REQUESTED
    if (distro == null || distro !in ProfileUsersCore.DISTROS) return Decision.INVALID_PROFILE

    val ownerDistro = store.string(KEY_OWNER_DISTRO)
    if (ownerDistro != null && ownerDistro != distro) return Decision.NOT_OWNER

    return when (verifyPassword(distro, password)) {
      ProfileUsersCore.Check.Success -> {
        // Claim is written only after a real password verification succeeds.
        if (ownerDistro == null) store.commit(mapOf(KEY_OWNER_DISTRO to distro))
        grantExpiresAtMs = clock() + GRANT_LIFETIME_MS
        Decision.GRANTED
      }
      ProfileUsersCore.Check.Incorrect -> Decision.INCORRECT_PASSWORD
      is ProfileUsersCore.Check.Locked -> Decision.LOCKED
      ProfileUsersCore.Check.Unavailable -> Decision.UNAVAILABLE
    }
  }

  @Synchronized
  fun isActive(): Boolean {
    if (grantExpiresAtMs == 0L || clock() >= grantExpiresAtMs) {
      grantExpiresAtMs = 0L
      return false
    }
    return true
  }

  @Synchronized
  fun revoke() {
    grantExpiresAtMs = 0L
  }

  companion object {
    private const val KEY_OWNER_DISTRO = "horus_master_owner_distro"
    const val GRANT_LIFETIME_MS = 15L * 60L * 1000L
    private val TRIGGER_PATTERN = Regex("(?:^|[^A-Z0-9_-])HORUS-MASTER(?:$|[^A-Z0-9_-])")
  }
}
