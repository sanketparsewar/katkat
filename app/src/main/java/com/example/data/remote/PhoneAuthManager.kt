package com.example.data.remote

import android.app.Activity
import com.example.BuildConfig
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import java.util.concurrent.TimeUnit

internal fun smsCodeLength(msg91: Boolean = BuildConfig.USE_MSG91): Int = if (msg91) 4 else 6

internal fun validSmsCode(code: String, msg91: Boolean = BuildConfig.USE_MSG91): Boolean =
  code.length == smsCodeLength(msg91) && code.all { it in '0'..'9' }

class PhoneAuthManager {
  private val auth get() = runCatching { FirebaseAuth.getInstance() }.getOrNull()
  private var request = 0
  private var expectedPhone = ""
  private var sentId = ""
  private var signingIn = false
  private var resendToken: PhoneAuthProvider.ForceResendingToken? = null
  private val functions by lazy { FirebaseFunctions.getInstance("asia-south1") }

  val isAvailable get() = auth != null
  val currentUserId: String?
    get() = auth?.currentUser?.takeIf { !it.isAnonymous && !it.phoneNumber.isNullOrBlank() }?.uid

  fun sendVerificationCode(
    activity: Activity,
    fullPhoneNumber: String,
    onCodeSent: (verificationId: String) -> Unit,
    onAutoVerified: () -> Unit,
    onError: (errorMessage: String) -> Unit
  ) {
    val client = auth ?: return onError("Phone sign-in is unavailable. Please try later.")
    if (!fullPhoneNumber.matches(Regex("[+]91[0-9]{10}"))) {
      return onError("SMS verification is available for Indian numbers only.")
    }
    if (signingIn) return onError("Verification in progress.")
    val attempt = ++request
    if (expectedPhone != fullPhoneNumber) {
      sentId = ""
      resendToken = null
    }
    expectedPhone = fullPhoneNumber
    if (BuildConfig.USE_MSG91) {
      functions.getHttpsCallable("requestKatkatSms").call(mapOf("phone" to fullPhoneNumber))
        .addOnCompleteListener { task ->
          if (attempt != request) return@addOnCompleteListener
          val id = if (task.isSuccessful) (task.result.data as? Map<*, *>)?.get("id") as? String else null
          if (id.isNullOrBlank()) {
            onError(smsError(task.exception))
          } else {
            sentId = id
            onCodeSent(id)
          }
        }
      return
    }
    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
      override fun onVerificationCompleted(credential: PhoneAuthCredential) {
        if (attempt == request) signIn(client, credential, onAutoVerified, onError)
      }

      override fun onVerificationFailed(e: FirebaseException) {
        if (attempt == request) onError("Could not verify this number. Check it and try again later.")
      }

      override fun onCodeSent(id: String, token: PhoneAuthProvider.ForceResendingToken) {
        if (attempt != request) return
        resendToken = token
        sentId = id
        onCodeSent(id)
      }
    }
    try {
      val options = PhoneAuthOptions.newBuilder(client)
        .setActivity(activity)
        .setPhoneNumber(fullPhoneNumber)
        .setTimeout(60L, TimeUnit.SECONDS)
        .setCallbacks(callbacks)
        .apply { resendToken?.let { setForceResendingToken(it) } }
        .build()
      PhoneAuthProvider.verifyPhoneNumber(options)
    } catch (_: Exception) {
      onError("Could not request a code. Please try again.")
    }
  }

  fun verifyCode(verificationId: String, code: String, onSuccess: () -> Unit, onError: (String) -> Unit) {
    val client = auth ?: return onError("Phone sign-in is unavailable.")
    if (verificationId.isBlank() || verificationId != sentId || !validSmsCode(code)) {
      return onError("Request a new code and enter all the digits.")
    }
    if (BuildConfig.USE_MSG91) {
      if (signingIn) return onError("Verification in progress.")
      signingIn = true
      val attempt = request
      val data = mapOf("id" to verificationId, "phone" to expectedPhone, "code" to code)
      functions.getHttpsCallable("verifyKatkatSms").call(data).addOnCompleteListener { task ->
        if (attempt != request) return@addOnCompleteListener
        val token = if (task.isSuccessful) (task.result.data as? Map<*, *>)?.get("token") as? String else null
        if (token.isNullOrBlank()) {
          signingIn = false
          onError(smsError(task.exception))
        } else {
          client.signInWithCustomToken(token).addOnCompleteListener { result ->
            finishSignIn(attempt, result, onSuccess, onError)
          }
        }
      }
      return
    }
    signIn(client, PhoneAuthProvider.getCredential(verificationId, code), onSuccess, onError)
  }

  private fun signIn(client: FirebaseAuth, credential: PhoneAuthCredential, success: () -> Unit, error: (String) -> Unit) {
    if (signingIn) return error("Verification in progress.")
    val attempt = request
    signingIn = true
    client.signInWithCredential(credential).addOnCompleteListener { result ->
      finishSignIn(attempt, result, success, error)
    }
  }

  private fun smsError(exception: Exception?): String =
    when ((exception as? FirebaseFunctionsException)?.code) {
      FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED -> "Too many attempts. Wait before trying again."
      FirebaseFunctionsException.Code.INVALID_ARGUMENT -> "Check the number or code. Request a new code if it expired."
      else -> "Phone verification is unavailable. Please try again later."
    }

  private fun finishSignIn(
    attempt: Int,
    result: com.google.android.gms.tasks.Task<com.google.firebase.auth.AuthResult>,
    success: () -> Unit,
    error: (String) -> Unit
  ) {
    if (attempt != request) return
    signingIn = false
    if (result.isSuccessful && result.result.user?.phoneNumber == expectedPhone && currentUserId != null) {
      cancelVerification()
      success()
    } else {
      error("Verification failed. Check the code or request a new one.")
    }
  }

  fun cancelVerification() {
    request++
    resendToken = null
    signingIn = false
    sentId = ""
    expectedPhone = ""
  }

  fun signOut() {
    cancelVerification()
    auth?.signOut()
  }
}
