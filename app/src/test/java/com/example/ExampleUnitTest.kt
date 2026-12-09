package com.example

import com.example.ui.auth.mapPhoneAuthError
import com.example.ui.auth.normalizePhoneToE164
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun normalizePhoneToE164_handlesLocalAndInternationalNumbers() {
    assertEquals("+256755711754", normalizePhoneToE164("0755 711 754", "+256"))
    assertEquals("+256755711754", normalizePhoneToE164("755-711-754", "+256"))
    assertEquals("+256755711754", normalizePhoneToE164("+256 755 711 754", "+256"))
    assertEquals("+256755711754", normalizePhoneToE164("256755711754", "+256"))
    assertEquals("+254712345678", normalizePhoneToE164("00254712345678", "+256"))
    assertEquals("+14155552671", normalizePhoneToE164("415-555-2671", "+1"))
    assertNull(normalizePhoneToE164("", "+256"))
    assertNull(normalizePhoneToE164("123", "+256"))
  }

  @Test
  fun mapPhoneAuthError_flagsQuotaAndSuggestsGoogleFallback() {
    val (msg, cooldown) = mapPhoneAuthError(IllegalStateException("QUOTA_EXCEEDED"))
    assertTrue(cooldown)
    assertTrue(msg.contains("Google", ignoreCase = true))

    val (integrityMsg, integrityCooldown) = mapPhoneAuthError(
      IllegalStateException("Integrity API error (-9): Binding to the service in the Play Store has failed")
    )
    assertTrue(!integrityCooldown)
    assertTrue(integrityMsg.contains("Play Integrity", ignoreCase = true))
    assertTrue(integrityMsg.contains("Google", ignoreCase = true))

    val (billingMsg, _) = mapPhoneAuthError(IllegalStateException("BILLING_NOT_ENABLED"))
    assertTrue(billingMsg.contains("Google", ignoreCase = true))
  }
}
