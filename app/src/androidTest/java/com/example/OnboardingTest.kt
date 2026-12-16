package com.example

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test

class OnboardingTest {
  @get:Rule val compose = createAndroidComposeRule<MainActivity>()

  @Test fun firebaseIsConfiguredAndSignedOutAccessIsRestricted() {
    val app = com.google.firebase.FirebaseApp.getInstance()
    val context = compose.activity.applicationContext
    org.junit.Assert.assertEquals(context.packageName, app.applicationContext.packageName)
    org.junit.Assert.assertTrue(app.options.applicationId.isNotBlank())
    org.junit.Assert.assertFalse(app.options.projectId.isNullOrBlank())
    org.junit.Assert.assertFalse(app.options.storageBucket.isNullOrBlank())
    org.junit.Assert.assertTrue(com.example.data.remote.PhoneAuthManager().isAvailable)
    org.junit.Assert.assertFalse(com.example.data.remote.FirestoreManager().isAvailable)
    org.junit.Assert.assertTrue(com.example.data.remote.FirebaseStorageManager().isAvailable)
  }

  @Test fun welcomeAndPhoneValidation() {
    compose.mainClock.advanceTimeBy(6000)
    compose.waitUntil(30000) {
      runCatching { compose.onNodeWithTag("welcome_get_started_button").fetchSemanticsNode() }.isSuccess
    }
    compose.onNodeWithTag("welcome_get_started_button").performClick()
    compose.onNodeWithTag("send_otp_button").assertIsNotEnabled()
    val phone = compose.onNodeWithTag("phone_number_input")
    phone.performTextInput("912345678")
    compose.onNodeWithTag("send_otp_button").assertIsNotEnabled()
    phone.performTextInput("9")
    compose.onNodeWithTag("send_otp_button").assertIsEnabled()
  }
}
