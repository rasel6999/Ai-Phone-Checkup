package com.macwap.phonecheck.check

import android.app.Activity
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal

/** Asks for the fingerprint with the system dialog. Needs a fingerprint saved in Settings. */
object Fingerprint {

  fun enrolled(activity: Activity): Boolean? {
    if (Build.VERSION.SDK_INT < 29) return null
    val bm = activity.getSystemService(BiometricManager::class.java) ?: return null
    val r = if (Build.VERSION.SDK_INT >= 30) bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
    else @Suppress("DEPRECATION") bm.canAuthenticate()
    return when (r) {
      BiometricManager.BIOMETRIC_SUCCESS -> true
      BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> false
      else -> null
    }
  }

  /** [onResult]: item to store. Sensor reading a wrong finger still counts as the sensor working. */
  fun test(activity: Activity, onResult: (CheckItem) -> Unit) {
    if (Build.VERSION.SDK_INT < 28) {
      onResult(CheckItem(CheckId.FINGERPRINT, Status.INFO, "Test needs Android 9 or newer: unlock the phone with the fingerprint instead"))
      return
    }
    if (enrolled(activity) == false) {
      onResult(CheckItem(CheckId.FINGERPRINT, Status.INFO, "No fingerprint saved. Add one in Settings, then test again"))
      return
    }
    var sawFailedRead = false
    val builder = BiometricPrompt.Builder(activity)
      .setTitle("Fingerprint test")
      .setSubtitle("Touch the fingerprint sensor")
      .setNegativeButton("Cancel", activity.mainExecutor) { _, _ ->
        onResult(
          if (sawFailedRead) CheckItem(CheckId.FINGERPRINT, Status.PASS, "Sensor reads (finger not matched)")
          else CheckItem(CheckId.FINGERPRINT, Status.INFO, "Test cancelled"),
        )
      }
    if (Build.VERSION.SDK_INT >= 30) builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
    builder.build().authenticate(CancellationSignal(), activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
      override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
        onResult(CheckItem(CheckId.FINGERPRINT, Status.PASS, "Fingerprint reads and matches",
          listOf("If the phone also has strong face unlock, make sure you used the finger, not the face.")))
      }

      override fun onAuthenticationFailed() { sawFailedRead = true }

      override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
        val item = when (errorCode) {
          BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, BiometricPrompt.BIOMETRIC_ERROR_CANCELED ->
            if (sawFailedRead) CheckItem(CheckId.FINGERPRINT, Status.PASS, "Sensor reads (finger not matched)")
            else CheckItem(CheckId.FINGERPRINT, Status.INFO, "Test cancelled")
          BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE, BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT ->
            CheckItem(CheckId.FINGERPRINT, Status.FAIL, "Fingerprint hardware not working: ${errString ?: errorCode}")
          BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS ->
            CheckItem(CheckId.FINGERPRINT, Status.INFO, "No fingerprint saved. Add one in Settings, then test again")
          BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT, BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT ->
            CheckItem(CheckId.FINGERPRINT, if (sawFailedRead) Status.PASS else Status.INFO, "Too many tries, locked for now. Sensor did read")
          else -> CheckItem(CheckId.FINGERPRINT, Status.WARN, "Error: ${errString ?: errorCode}")
        }
        onResult(item)
      }
    })
  }
}
