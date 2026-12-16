package com.example

import com.example.util.ageOn
import java.util.Calendar
import java.util.GregorianCalendar
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {
  private val today = GregorianCalendar(2026, Calendar.DECEMBER, 15)

  @Test fun eighteenthBirthday() {
    assertEquals(17, ageOn("2008", "12", "16", today))
    assertEquals(18, ageOn("2008", "12", "15", today))
    assertEquals(18, ageOn("2008", "12", "14", today))
  }

  @Test fun rejectsInvalidDates() {
    assertEquals(0, ageOn("2005", "2", "29", today))
    assertEquals(0, ageOn("2004", "04", "31", today))
    assertEquals(0, ageOn("2004", "13", "1", today))
    assertEquals(0, ageOn("2004", "01", "0", today))
    assertEquals(0, ageOn("", "", "", today))
    assertEquals(22, ageOn("2004", "02", "29", today))
  }
}
