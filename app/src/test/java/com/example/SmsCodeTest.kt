package com.example

import com.example.data.remote.validSmsCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsCodeTest {
  @Test fun msg91RequiresExactlyFourDigitsIncludingLeadingZeros() {
    assertTrue(validSmsCode("0001", true))
    for (code in listOf("", "123", "01234", "012345", "1234567", "12a4", " 1234")) assertFalse(validSmsCode(code, true))
  }

  @Test fun firebaseStillRequiresSixDigits() {
    assertFalse(validSmsCode("0123", false))
    assertTrue(validSmsCode("012345", false))
  }
}
