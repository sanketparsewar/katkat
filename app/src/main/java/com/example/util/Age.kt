package com.example.util

import java.util.Calendar
import java.util.GregorianCalendar

internal fun ageOn(year: String, month: String, day: String, today: Calendar = Calendar.getInstance()): Int {
  if (year.length != 4) return 0
  val y = year.toIntOrNull() ?: return 0
  val m = month.toIntOrNull() ?: return 0
  val d = day.toIntOrNull() ?: return 0
  val date = GregorianCalendar(today.timeZone).apply {
    clear()
    isLenient = false
    set(y, m - 1, d)
  }
  if (runCatching { date.timeInMillis }.isFailure) return 0
  val currentMonth = today.get(Calendar.MONTH) + 1
  val beforeBirthday = currentMonth < m || (currentMonth == m && today.get(Calendar.DAY_OF_MONTH) < d)
  return today.get(Calendar.YEAR) - y - if (beforeBirthday) 1 else 0
}
