package com.scariflabs.horus.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HorusMasterGateTest {
  private class FakeOwnerStore(
    var record: HorusMasterOwnerRecord = HorusMasterOwnerRecord.Unclaimed,
    var allowClaim: Boolean = true,
  ) : HorusMasterOwnerStore {
    override fun read(): HorusMasterOwnerRecord = record
    override fun claim(distro: String): Boolean {
      if (!allowClaim || record !== HorusMasterOwnerRecord.Unclaimed || distro !in ProfileUsersCore.DISTROS) return false
      record = HorusMasterOwnerRecord.Valid(distro)
      return true
    }
  }

  private var now = 10_000L
  private val ownerStore = FakeOwnerStore()
  private val gate = HorusMasterGate(
    ownerStore = ownerStore,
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
  fun ownershipStatusDistinguishesUnclaimedOwnerOtherProfileAndInvalidRecord() {
    assertEquals("unclaimed", gate.ownershipStatus("alpine"))
    assertEquals("invalid_profile", gate.ownershipStatus("ubuntu"))
    ownerStore.record = HorusMasterOwnerRecord.Valid("alpine")
    assertEquals("owner", gate.ownershipStatus("alpine"))
    assertEquals("not_owner", gate.ownershipStatus("debian"))
    ownerStore.record = HorusMasterOwnerRecord.Invalid
    assertEquals("unavailable", gate.ownershipStatus("alpine"))
  }

  @Test
  fun triggerAloneNeverGrantsAccess() {
    assertEquals(HorusMasterGate.Decision.NOT_REQUESTED, gate.request("hello", "alpine", "owner-secret", true))
    assertFalse(gate.isActive())
  }

  @Test
  fun firstClaimRequiresExplicitConfirmationBeforePasswordCanGrant() {
    assertEquals(
      HorusMasterGate.Decision.OWNER_CLAIM_CONFIRMATION_REQUIRED,
      gate.request("HORUS-MASTER", "debian", "owner-secret"),
    )
    assertFalse(gate.isActive())
    assertEquals(HorusMasterOwnerRecord.Unclaimed, ownerStore.read())

    assertEquals(
      HorusMasterGate.Decision.GRANTED,
      gate.request("HORUS-MASTER", "debian", "owner-secret", confirmOwnerClaim = true),
    )
    assertEquals(HorusMasterOwnerRecord.Valid("debian"), ownerStore.read())
    assertTrue(gate.isActive())
  }

  @Test
  fun failedPasswordCannotClaimOwner() {
    assertEquals(
      HorusMasterGate.Decision.INCORRECT_PASSWORD,
      gate.request("HORUS-MASTER", "alpine", "wrong", confirmOwnerClaim = true),
    )
    assertEquals(HorusMasterOwnerRecord.Unclaimed, ownerStore.read())
    assertFalse(gate.isActive())
  }

  @Test
  fun onlyTheClaimedOwnerProfileCanRequestAdministration() {
    ownerStore.record = HorusMasterOwnerRecord.Valid("alpine")
    assertEquals(HorusMasterGate.Decision.GRANTED, gate.request("HORUS-MASTER", "alpine", "owner-secret"))
    assertEquals(HorusMasterGate.Decision.NOT_OWNER, gate.request("HORUS-MASTER", "debian", "owner-secret"))
    assertTrue(gate.isActive())
  }

  @Test
  fun failedOwnerRecordPersistenceCannotGrantAccess() {
    val failingStore = FakeOwnerStore(allowClaim = false)
    val failingGate = HorusMasterGate(
      ownerStore = failingStore,
      verifyPassword = { _, _ -> ProfileUsersCore.Check.Success },
      clock = { now },
    )
    assertEquals(
      HorusMasterGate.Decision.UNAVAILABLE,
      failingGate.request("HORUS-MASTER", "alpine", "owner-secret", confirmOwnerClaim = true),
    )
    assertFalse(failingGate.isActive())
    assertEquals(HorusMasterOwnerRecord.Unclaimed, failingStore.read())
  }

  @Test
  fun invalidOwnerRecordFailsClosed() {
    ownerStore.record = HorusMasterOwnerRecord.Invalid
    assertEquals(HorusMasterGate.Decision.UNAVAILABLE, gate.request("HORUS-MASTER", "alpine", "owner-secret", true))
    assertFalse(gate.isActive())
  }

  @Test
  fun ownerSelectedDurationControlsExpiryAndCanBeRevoked() {
    ownerStore.record = HorusMasterOwnerRecord.Valid("alpine")
    val configuredGate = HorusMasterGate(
      ownerStore = ownerStore,
      verifyPassword = { _, _ -> ProfileUsersCore.Check.Success },
      clock = { now },
      grantDurationMs = { 5L * 60L * 1000L },
    )
    assertEquals(HorusMasterGate.Decision.GRANTED, configuredGate.request("HORUS-MASTER", "alpine", "owner-secret"))
    now += 5L * 60L * 1000L
    assertFalse(configuredGate.isActive())
  }

  @Test
  fun zeroDurationHasNoTimeExpiryButStillSupportsManualRevocation() {
    ownerStore.record = HorusMasterOwnerRecord.Valid("alpine")
    val manualGate = HorusMasterGate(
      ownerStore = ownerStore,
      verifyPassword = { _, _ -> ProfileUsersCore.Check.Success },
      clock = { now },
      grantDurationMs = { 0L },
    )
    assertEquals(HorusMasterGate.Decision.GRANTED, manualGate.request("HORUS-MASTER", "alpine", "owner-secret"))
    now += 10L * 365L * 24L * 60L * 60L * 1000L
    assertTrue(manualGate.isActive())
    assertEquals(null, manualGate.remainingGrantMs())
    manualGate.revoke()
    assertFalse(manualGate.isActive())
    assertEquals(0L, manualGate.remainingGrantMs())
  }

  @Test
  fun verifiedBiometricCanGrantWithoutPasswordButCannotSkipOwnerClaimConfirmation() {
    val biometricGate = HorusMasterGate(
      ownerStore = FakeOwnerStore(),
      verifyPassword = { _, _ -> throw AssertionError("biometric path must not request password") },
      clock = { now },
    )
    assertEquals(
      HorusMasterGate.Decision.OWNER_CLAIM_CONFIRMATION_REQUIRED,
      biometricGate.requestAfterBiometric("HORUS-MASTER", "alpine"),
    )
    assertEquals(
      HorusMasterGate.Decision.GRANTED,
      biometricGate.requestAfterBiometric("HORUS-MASTER", "alpine", confirmOwnerClaim = true),
    )
    assertTrue(biometricGate.isActive())
  }

  @Test
  fun ownerRecordIsRevalidatedImmediatelyBeforeGrant() {
    var reads = 0
    val changingStore = object : HorusMasterOwnerStore {
      override fun read(): HorusMasterOwnerRecord {
        reads += 1
        return if (reads == 1) HorusMasterOwnerRecord.Valid("alpine") else HorusMasterOwnerRecord.Invalid
      }
      override fun claim(distro: String): Boolean = false
    }
    val changingGate = HorusMasterGate(
      ownerStore = changingStore,
      verifyPassword = { _, _ -> throw AssertionError("biometric path must not request password") },
      clock = { now },
    )
    assertEquals(
      HorusMasterGate.Decision.UNAVAILABLE,
      changingGate.requestAfterBiometric("HORUS-MASTER", "alpine"),
    )
    assertFalse(changingGate.isActive())
  }

  @Test
  fun nativePasswordLockoutPreventsMasterGrant() {
    val lockedGate = HorusMasterGate(
      ownerStore = FakeOwnerStore(HorusMasterOwnerRecord.Valid("alpine")),
      verifyPassword = { _, _ -> ProfileUsersCore.Check.Locked(30_000L) },
      clock = { now },
    )
    assertEquals(HorusMasterGate.Decision.LOCKED, lockedGate.request("HORUS-MASTER", "alpine", "owner-secret"))
    assertFalse(lockedGate.isActive())
  }

  @Test
  fun invalidProfileCannotClaimOwner() {
    assertEquals(HorusMasterGate.Decision.INVALID_PROFILE, gate.request("HORUS-MASTER", "ubuntu", "owner-secret", true))
    assertEquals(HorusMasterOwnerRecord.Unclaimed, ownerStore.read())
  }

  @Test
  fun triggerMustBeASeparateToken() {
    assertEquals(HorusMasterGate.Decision.NOT_REQUESTED, gate.request("XHORUS-MASTER", "alpine", "owner-secret", true))
    assertEquals(HorusMasterGate.Decision.NOT_REQUESTED, gate.request("HORUS-MASTER-extra", "alpine", "owner-secret", true))
  }
  @Test
  fun privilegedOperationRunsOnlyWhileGrantIsActive() {
    ownerStore.record = HorusMasterOwnerRecord.Valid("alpine")
    assertEquals(HorusMasterGate.Decision.GRANTED, gate.request("HORUS-MASTER", "alpine", "owner-secret"))
    assertEquals("completed", gate.runIfActive { "completed" })
    gate.revoke()
    var invoked = false
    assertEquals(null, gate.runIfActive { invoked = true; "should-not-run" })
    assertFalse(invoked)
  }

  @Test
  fun privilegedOperationRejectsAnExpiredGrant() {
    ownerStore.record = HorusMasterOwnerRecord.Valid("alpine")
    val expiringGate = HorusMasterGate(
      ownerStore = ownerStore,
      verifyPassword = { _, _ -> ProfileUsersCore.Check.Success },
      clock = { now },
      grantDurationMs = { 1_000L },
    )
    assertEquals(HorusMasterGate.Decision.GRANTED, expiringGate.request("HORUS-MASTER", "alpine", "owner-secret"))
    now += 1_000L
    var invoked = false
    assertEquals(null, expiringGate.runIfActive { invoked = true })
    assertFalse(invoked)
  }

}
