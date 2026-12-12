package expo.modules.upwell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkChecksTest {
  private val a = "cert-a".toByteArray()
  private val b = "cert-b".toByteArray()

  @Test
  fun fingerprintsAreSha256Hex() {
    val f = ApkChecks.fingerprints(listOf(a)).single()
    assertEquals(64, f.length)
    assertEquals(f, ApkChecks.fingerprints(listOf(a.copyOf())).single())
  }

  @Test
  fun signersMustOverlap() {
    val installed = ApkChecks.fingerprints(listOf(a))
    assertTrue(ApkChecks.sameSigners(installed, ApkChecks.fingerprints(listOf(a))))
    // Key rotation: the new APK's lineage still contains the installed key.
    assertTrue(ApkChecks.sameSigners(installed, ApkChecks.fingerprints(listOf(a, b))))
    assertFalse(ApkChecks.sameSigners(installed, ApkChecks.fingerprints(listOf(b))))
    assertFalse(ApkChecks.sameSigners(emptySet(), ApkChecks.fingerprints(listOf(a))))
  }
}
