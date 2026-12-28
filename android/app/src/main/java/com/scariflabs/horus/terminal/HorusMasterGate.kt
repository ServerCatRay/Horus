package com.scariflabs.horus.terminal

/**
 * Native owner gate for HORUS-MASTER.
 *
 * The trigger is only a request. First-time ownership requires an explicit
 * confirmation and a successful native password check. Owner identity is
 * accepted only from the Keystore-authenticated installation record.
 */
internal class HorusMasterGate(
  private val ownerStore: HorusMasterOwnerStore,
  private val verifyPassword: (distro: String, password: String?) -> ProfileUsersCore.Check,
  private val clock: () -> Long = android.os.SystemClock::elapsedRealtime,
) {
  enum class Decision {
    GRANTED,
    NOT_REQUESTED,
    INVALID_PROFILE,
    OWNER_CLAIM_CONFIRMATION_REQUIRED,
    NOT_OWNER,
    INCORRECT_PASSWORD,
    LOCKED,
    UNAVAILABLE,
  }

  private var grantExpiresAtMs = 0L

  @Synchronized
  fun request(
    input: String,
    distro: String?,
    password: String?,
    confirmOwnerClaim: Boolean = false,
  ): Decision {
    if (!TRIGGER_PATTERN.containsMatchIn(input)) return Decision.NOT_REQUESTED
    if (distro == null || distro !in ProfileUsersCore.DISTROS) return Decision.INVALID_PROFILE

    val ownerRecord = ownerStore.read()
    when (ownerRecord) {
      HorusMasterOwnerRecord.Unclaimed -> if (!confirmOwnerClaim) {
        return Decision.OWNER_CLAIM_CONFIRMATION_REQUIRED
      }
      is HorusMasterOwnerRecord.Valid -> if (ownerRecord.distro != distro) {
        return Decision.NOT_OWNER
      }
      HorusMasterOwnerRecord.Invalid -> return Decision.UNAVAILABLE
    }

    return when (verifyPassword(distro, password)) {
      ProfileUsersCore.Check.Success -> {
        if (ownerRecord === HorusMasterOwnerRecord.Unclaimed && !ownerStore.claim(distro)) {
          return Decision.UNAVAILABLE
        }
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
    const val GRANT_LIFETIME_MS = 15L * 60L * 1000L
    private val TRIGGER_PATTERN = Regex("(?:^|[^A-Z0-9_-])HORUS-MASTER(?:$|[^A-Z0-9_-])")
  }
}
