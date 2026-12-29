package com.scariflabs.horus.terminal

import android.content.SharedPreferences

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
 * Stores the single local HORUS owner profile in app-private preferences.
 *
 * Ownership is never inferred from JavaScript. A claim is accepted only
 * after the native gate verifies the existing HORUS profile password.
 * This intentionally uses HORUS' original login system rather than a
 * second credential store or Android Keystore.
 *
 * Because the owner marker is not cryptographically signed, this protects
 * against ordinary app-level misuse, not an attacker with root or the
 * ability to modify the app's private data.
 */
internal class AndroidHorusMasterOwnerStore(
  private val preferences: SharedPreferences,
) : HorusMasterOwnerStore {

  @Synchronized
  override fun read(): HorusMasterOwnerRecord {
    val owner = preferences.getString(KEY_OWNER_DISTRO, null) ?: return HorusMasterOwnerRecord.Unclaimed
    return if (owner in ProfileUsersCore.DISTROS) {
      HorusMasterOwnerRecord.Valid(owner)
    } else {
      HorusMasterOwnerRecord.Invalid
    }
  }

  @Synchronized
  override fun claim(distro: String): Boolean {
    if (distro !in ProfileUsersCore.DISTROS || read() !== HorusMasterOwnerRecord.Unclaimed) return false
    val committed = preferences.edit().putString(KEY_OWNER_DISTRO, distro).commit()
    if (!committed) {
      // SharedPreferences can update its in-memory map before disk I/O fails.
      // Clear that transient value too, so this process cannot treat it as a claim.
      preferences.edit().remove(KEY_OWNER_DISTRO).commit()
      return false
    }
    return (read() as? HorusMasterOwnerRecord.Valid)?.distro == distro
  }

  companion object {
    private const val KEY_OWNER_DISTRO = "horus_master_owner_distro"
  }
}
