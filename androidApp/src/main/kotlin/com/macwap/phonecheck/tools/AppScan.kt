package com.macwap.phonecheck.tools

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/** Lists installed apps with where they came from, and flags apps that hold strong powers. */
object AppScan {
  data class App(
    val pkg: String,
    val name: String,
    val source: String,
    val trusted: Boolean,
    val system: Boolean,
    val flags: List<String>,
    val installedAt: Long,
  )

  private val stores = mapOf(
    "com.android.vending" to "Play Store",
    "com.sec.android.app.samsungapps" to "Galaxy Store",
    "com.huawei.appmarket" to "Huawei AppGallery",
    "com.xiaomi.market" to "Xiaomi GetApps",
    "com.xiaomi.mipicks" to "Xiaomi GetApps",
    "com.oppo.market" to "OPPO App Market",
    "com.heytap.market" to "OPPO App Market",
    "com.bbk.appstore" to "vivo App Store",
    "com.amazon.venezia" to "Amazon Appstore",
    "com.google.android.feedback" to "Play Store",
  )
  private val sideload = mapOf(
    "com.google.android.packageinstaller" to "Installed from a file (APK)",
    "com.android.packageinstaller" to "Installed from a file (APK)",
    "com.samsung.android.packageinstaller" to "Installed from a file (APK)",
    "com.android.shell" to "Installed by computer (ADB)",
  )

  fun scan(c: Context): List<App> {
    val pm = c.packageManager
    val access = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
    val notif = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty()
    val admins = runCatching {
      c.getSystemService(DevicePolicyManager::class.java)?.activeAdmins?.map { it.packageName }.orEmpty()
    }.getOrDefault(emptyList()).toSet()
    @Suppress("DEPRECATION")
    val list = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
    return list.mapNotNull { p ->
      val ai = p.applicationInfo ?: return@mapNotNull null
      val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
      if (system && (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) return@mapNotNull null
      val installer = runCatching {
        if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(p.packageName).let { it.initiatingPackageName ?: it.installingPackageName }
        else @Suppress("DEPRECATION") pm.getInstallerPackageName(p.packageName)
      }.getOrNull()
      val source = when {
        installer == null -> if (system) "Came with the phone" else "Unknown source"
        installer in stores -> stores.getValue(installer)
        installer in sideload -> sideload.getValue(installer)
        else -> "Installed by ${runCatching { pm.getApplicationLabel(pm.getApplicationInfo(installer, 0)).toString() }.getOrDefault(installer)}"
      }
      val trusted = system || installer in stores
      val perms = p.requestedPermissions?.toSet().orEmpty()
      val flags = buildList {
        if (access.contains(p.packageName)) add("Accessibility on: can read and control the screen")
        if (p.packageName in admins) add("Device admin")
        if (notif.contains(p.packageName)) add("Reads notifications")
        if ("android.permission.READ_SMS" in perms || "android.permission.RECEIVE_SMS" in perms) add("Can read SMS")
        if ("android.permission.REQUEST_INSTALL_PACKAGES" in perms) add("Can install other apps")
        if ("android.permission.SYSTEM_ALERT_WINDOW" in perms) add("Can draw over other apps")
      }
      App(p.packageName, ai.loadLabel(pm).toString(), source, trusted, system, flags, p.firstInstallTime)
    }.filter { it.pkg != c.packageName }
      .sortedWith(compareBy({ it.trusted }, { -it.flags.size }, { it.name.lowercase() }))
  }
}
