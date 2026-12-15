package com.macwap.phonecheck.check

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.location.LocationManager
import android.os.Build
import android.provider.Settings

/** Settings a buyer should know about: locks, management apps, developer options, location. */
object SettingsCheck {

  /** Device admin apps that are part of the phone and harmless. */
  private val knownSafeAdmins = listOf(
    "com.google.android.gms", "com.android.", "com.samsung.", "com.sec.", "com.google.android.apps.work",
    "com.miui.", "com.xiaomi.", "com.huawei.", "com.hihonor.", "com.oplus.", "com.coloros.", "com.oneplus.",
    "com.vivo.", "com.motorola.", "com.lge.", "com.sonymobile.", "com.transsion.", "com.realme.",
  )

  private fun global(c: Context, key: String, def: Int = 0) = runCatching { Settings.Global.getInt(c.contentResolver, key, def) }.getOrDefault(def)
  private fun globalF(c: Context, key: String) = runCatching { Settings.Global.getFloat(c.contentResolver, key, 1f) }.getOrDefault(1f)

  fun locationOn(c: Context): Boolean {
    val lm = c.getSystemService(LocationManager::class.java) ?: return false
    return if (Build.VERSION.SDK_INT >= 28) lm.isLocationEnabled else lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
  }

  fun check(c: Context): CheckItem {
    val notes = mutableListOf<String>()
    var status = Status.PASS
    val problems = mutableListOf<String>()
    fun raise(s: Status, msg: String) { if (s.rank > status.rank) status = s; problems += msg }

    // Management / lock apps: finance locks and company management can lock the phone later.
    val dpm = c.getSystemService(DevicePolicyManager::class.java)
    val admins = runCatching { dpm?.activeAdmins.orEmpty() }.getOrDefault(emptyList())
    val pm = c.packageManager
    val unknown = admins.filter { a ->
      val sys = runCatching { pm.getApplicationInfo(a.packageName, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 }.getOrDefault(false)
      !sys && knownSafeAdmins.none { a.packageName.startsWith(it) }
    }
    admins.forEach { a ->
      val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(a.packageName, 0)).toString() }.getOrDefault(a.packageName)
      notes += "Device admin app: $label (${a.packageName})"
    }
    if (unknown.isNotEmpty()) raise(Status.FAIL, "Management or lock app active: ${unknown.joinToString { it.packageName }}")
    if (admins.isEmpty()) notes += "No device admin apps"

    // Screen lock and accounts (Factory Reset Protection).
    val secure = c.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
    notes += "Screen lock: " + if (secure) "set" else "none"
    if (secure) raise(Status.WARN, "Screen lock is set: the seller must remove it and their accounts before the sale")
    notes += "Before buying: the seller should remove their Google and maker accounts and reset the phone, or it may lock after reset (FRP)."

    // Developer options and debugging.
    val dev = global(c, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) == 1
    val adb = global(c, Settings.Global.ADB_ENABLED) == 1
    notes += "Developer options: " + if (dev) "on" else "off"
    notes += "USB debugging: " + if (adb) "on" else "off"
    if (adb) raise(Status.WARN, "USB debugging is on")
    val anim = globalF(c, Settings.Global.ANIMATOR_DURATION_SCALE)
    val trans = globalF(c, Settings.Global.TRANSITION_ANIMATION_SCALE)
    if (anim != 1f || trans != 1f) {
      notes += "Animation speed changed (animator ${anim}x, transition ${trans}x)"
      raise(Status.WARN, "Animation speed changed in developer options: this can hide a slow phone")
    }

    // Bootloader.
    when (SysProps["sys.oem_unlock_allowed"]) {
      "1" -> { notes += "OEM unlocking: allowed"; raise(Status.WARN, "OEM unlocking is allowed (bootloader can be unlocked)") }
      "0" -> notes += "OEM unlocking: not allowed"
    }
    SysProps["ro.boot.flash.locked"]?.let { notes += "Bootloader locked: " + if (it == "1") "yes" else "no" }

    // Other settings.
    notes += "Location: " + if (locationOn(c)) "on" else "off"
    notes += "Airplane mode: " + if (global(c, Settings.Global.AIRPLANE_MODE_ON) == 1) "on" else "off"
    notes += "Automatic time: " + if (global(c, Settings.Global.AUTO_TIME, 1) == 1) "on" else "off"
    val enc = runCatching { dpm?.storageEncryptionStatus }.getOrNull()
    notes += "Storage encryption: " + when (enc) {
      DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE, DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER -> "on"
      DevicePolicyManager.ENCRYPTION_STATUS_INACTIVE -> "off"
      else -> "unknown"
    }
    val font = c.resources.configuration.fontScale
    if (font != 1f) notes += "Font size changed (${font}x)"

    val summary = when {
      problems.isEmpty() -> "No lock or management apps, settings normal"
      else -> problems.first() + if (problems.size > 1) " (+${problems.size - 1} more)" else ""
    }
    return CheckItem(CheckId.SETTINGS, status, summary, problems.drop(1) + notes)
  }
}
