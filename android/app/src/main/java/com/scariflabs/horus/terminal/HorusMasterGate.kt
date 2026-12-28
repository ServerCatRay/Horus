package com.scariflabs.horus.terminal

/**
 * Native owner gate for HORUS-MASTER.
 *
 * The trigger is only a request. First-time ownership requires explicit
 * native confirmation plus either a verified biometric operation or the
 * existing native password check. Owner identity comes from the signed
 * Android Keystore installation record.
 */
internal class HorusMasterGate(
  private val ownerStore: HorusMasterOwnerStore,
  private val verifyPassword: (distro: String, password: String?) -> ProfileUsersCore.Check,
  private val clock: () -> Long = android.os.SystemClock::elapsedRealtime,
  private val grantDurationMs: () -> Long = { DEFAULT_GRANT_DURATION_MS },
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

  private var grantActive = false
  private var grantExpiresAtMs: Long? = null

  @Synchronized
  fun request(
    input: String,
    distro: String?,
    password: String?,
    confirmOwnerClaim: Boolean = false,
  ): Decision {
    val preflight = inspectRequest(input, distro, confirmOwnerClaim)
    if (preflight != null) return preflight
    return when (verifyPassword(requireNotNull(distro), password)) {
      ProfileUsersCore.Check.Success -> grant(requireNotNull(distro), confirmOwnerClaim)
      ProfileUsersCore.Check.Incorrect -> Decision.INCORRECT_PASSWORD
      is ProfileUsersCore.Check.Locked -> Decision.LOCKED
      ProfileUsersCore.Check.Unavailable -> Decision.UNAVAILABLE
    }
  }

  /** Called only after Android BiometricPrompt returns a verified CryptoObject. */
  @Synchronized
  fun requestAfterBiometric(
    input: String,
    distro: String?,
    confirmOwnerClaim: Boolean = false,
  ): Decision {
    val preflight = inspectRequest(input, distro, confirmOwnerClaim)
    if (preflight != null) return preflight
    return grant(requireNotNull(distro), confirmOwnerClaim)
  }

  @Synchronized
  fun inspectRequest(input: String, distro: String?, confirmOwnerClaim: Boolean = false): Decision? {
    if (!TRIGGER_PATTERN.containsMatchIn(input)) return Decision.NOT_REQUESTED
    if (distro == null || distro !in ProfileUsersCore.DISTROS) return Decision.INVALID_PROFILE

    when (val ownerRecord = ownerStore.read()) {
      HorusMasterOwnerRecord.Unclaimed -> if (!confirmOwnerClaim) {
        return Decision.OWNER_CLAIM_CONFIRMATION_REQUIRED
      }
      is HorusMasterOwnerRecord.Valid -> if (ownerRecord.distro != distro) {
        return Decision.NOT_OWNER
      }
      HorusMasterOwnerRecord.Invalid -> return Decision.UNAVAILABLE
    }
    return null
  }

  private fun grant(distro: String, confirmOwnerClaim: Boolean): Decision {
    when (val currentRecord = ownerStore.read()) {
      HorusMasterOwnerRecord.Unclaimed -> {
        if (!confirmOwnerClaim || !ownerStore.claim(distro)) return Decision.UNAVAILABLE
      }
      is HorusMasterOwnerRecord.Valid -> {
        if (currentRecord.distro != distro) return Decision.NOT_OWNER
      }
      HorusMasterOwnerRecord.Invalid -> return Decision.UNAVAILABLE
    }
    val configuredDuration = grantDurationMs().coerceAtLeast(0L)
    grantExpiresAtMs = if (configuredDuration == 0L) null else clock() + configuredDuration
    grantActive = true
    return Decision.GRANTED
  }

  @Synchronized
  fun ownershipStatus(distro: String?): String {
    if (distro == null || distro !in ProfileUsersCore.DISTROS) return "invalid_profile"
    return when (val record = ownerStore.read()) {
      HorusMasterOwnerRecord.Unclaimed -> "unclaimed"
      is HorusMasterOwnerRecord.Valid -> if (record.distro == distro) "owner" else "not_owner"
      HorusMasterOwnerRecord.Invalid -> "unavailable"
    }
  }

  @Synchronized
  fun isOwner(distro: String?): Boolean = ownershipStatus(distro) == "owner"

  @Synchronized
  fun isActive(): Boolean {
    if (!grantActive) return false
    val expiresAt = grantExpiresAtMs
    if (expiresAt != null && clock() >= expiresAt) {
      revoke()
      return false
    }
    return true
  }

  /**
   * Remaining lease time for the foreground service. Null means a valid
   * manual lease (no time expiry); zero means inactive or expired.
   */
  @Synchronized
  fun remainingGrantMs(): Long? {
    if (!isActive()) return 0L
    val expiresAt = grantExpiresAtMs ?: return null
    return (expiresAt - clock()).coerceAtLeast(0L)
  }

  /** Runs a privileged operation while holding the grant lock, so revocation cannot race its authorization check. */
  @Synchronized
  fun <T> runIfActive(action: () -> T): T? {
    if (!isActive()) return null
    return action()
  }

  @Synchronized
  fun revoke() {
    grantActive = false
    grantExpiresAtMs = null
  }

  companion object {
    /** Zero means no time-based expiry; app lock/logout/process death still revoke. */
    const val DEFAULT_GRANT_DURATION_MS = 0L
    const val MIN_CONFIGURABLE_DURATION_MS = 60L * 1000L
    const val MAX_CONFIGURABLE_DURATION_MS = 365L * 24L * 60L * 60L * 1000L
    private val TRIGGER_PATTERN = Regex("(?:^|[^A-Z0-9_-])HORUS-MASTER(?:$|[^A-Z0-9_-])")
  }
}
