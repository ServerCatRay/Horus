package com.scariflabs.horus.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HorusMasterGateTest {
  private class MapValues : ProfileKeyValues {
    val values = mutableMapOf<String, Any>()
    override fun string(key: String): String? = values[key] as? String
    override fun int(key: String, default: Int): Int = values[key] as? Int ?: default
    override fun long(key: String, default: Long): Long = values[key] as? Long ?: default
    override fun commit(changes: Map<String, Any?>) {
      for ((key, value) in changes) if (value == null) values.remove(key) else values[key] = value
    }
  }

  private var now = 10_000L
  private val store = MapValues()
  private val gate = HorusMasterGate(
    store = store,
    verifyPassword = { distro, password ->
      if (distro in ProfileUsersCore.DISTROS && password == "owner-secret") {
        ProfileUsersCore.Check.Success
      } else {
        ProfileUsersCore.Check.Incorrect
      }
    },
    clock = { now },
  )

  @Test
  fun triggerAloneNeverGrantsAccess() {
    assertEquals(HorusMasterGate.Decision.NOT_REQUESTED, gate.request("hello", "alpine", "owner-secret"))
    assertFalse(gate.isActive())
  }

  @Test
  fun firstSuccessfulReauthenticationClaimsOwnerAndGrantsTemporaryAccess() {
    assertEquals(HorusMasterGate.Decision.GRANTED, gate.request("HORUS-MASTER", "debian", "owner-secret"))
    assertEquals("debian", store.string("horus_master_owner_distro"))
    assertTrue(gate.isActive())
  }

  @Test
  fun failedPasswordCannotClaimOwner() {
    assertEquals(HorusMasterGate.Decision.INCORRECT_PASSWORD, gate.request("HORUS-MASTER", "alpine", "wrong"))
    assertEquals(null, store.string("horus_master_owner_distro"))
    assertFalse(gate.isActive())
  }

  @Test
  fun onlyTheClaimedOwnerProfileCanRequestAdministration() {
    assertEquals(HorusMasterGate.Decision.GRANTED, gate.request("HORUS-MASTER", "alpine", "owner-secret"))
    assertEquals(HorusMasterGate.Decision.NOT_OWNER, gate.request("HORUS-MASTER", "debian", "owner-secret"))
    assertTrue(gate.isActive())
  }

  @Test
  fun grantExpiresAndCanBeRevoked() {
    gate.request("HORUS-MASTER", "alpine", "owner-secret")
    now += HorusMasterGate.GRANT_LIFETIME_MS
    assertFalse(gate.isActive())

    gate.request("HORUS-MASTER", "alpine", "owner-secret")
    gate.revoke()
    assertFalse(gate.isActive())
  }

  @Test
  fun nativePasswordLockoutPreventsMasterGrant() {
    val lockedGate = HorusMasterGate(
      store = MapValues(),
      verifyPassword = { _, _ -> ProfileUsersCore.Check.Locked(30_000L) },
      clock = { now },
    )
    assertEquals(HorusMasterGate.Decision.LOCKED, lockedGate.request("HORUS-MASTER", "alpine", "owner-secret"))
    assertFalse(lockedGate.isActive())
  }

  @Test
  fun invalidProfileCannotClaimOwner() {
    assertEquals(HorusMasterGate.Decision.INVALID_PROFILE, gate.request("HORUS-MASTER", "ubuntu", "owner-secret"))
    assertEquals(null, store.string("horus_master_owner_distro"))
  }

  @Test
  fun triggerMustBeASeparateToken() {
    assertEquals(HorusMasterGate.Decision.NOT_REQUESTED, gate.request("XHORUS-MASTER", "alpine", "owner-secret"))
    assertEquals(HorusMasterGate.Decision.NOT_REQUESTED, gate.request("HORUS-MASTER-extra", "alpine", "owner-secret"))
  }
}
