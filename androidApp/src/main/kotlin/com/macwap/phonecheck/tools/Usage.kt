package com.macwap.phonecheck.tools

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import java.util.Calendar

/** Which apps ran today and for how long. Needs "Usage access", which the user turns on in Settings. */
object Usage {
  data class Row(val pkg: String, val name: String, val foregroundMin: Long, val lastUsed: Long)

  fun allowed(c: Context): Boolean {
    val ops = c.getSystemService(AppOpsManager::class.java) ?: return false
    val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
    else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
    return mode == AppOpsManager.MODE_ALLOWED
  }

  fun openSettings(c: Context) {
    runCatching { c.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
  }

  fun today(c: Context): List<Row> {
    val um = c.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
    val start = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
    val pm = c.packageManager
    return um.queryAndAggregateUsageStats(start, System.currentTimeMillis()).values
      .filter { it.totalTimeInForeground > 30_000 || it.lastTimeUsed >= start }
      .mapNotNull { s ->
        val name = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(s.packageName, 0)).toString() }.getOrNull() ?: return@mapNotNull null
        Row(s.packageName, name, s.totalTimeInForeground / 60_000, s.lastTimeUsed)
      }
      .sortedByDescending { it.foregroundMin * 1_000_000_000L + it.lastUsed / 1000 }
  }

  /** The system page that lists running apps with their memory (Developer options > Running services). */
  fun openRunningServices(c: Context) {
    val tries = listOf(
      Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.Settings\$DevRunningServicesActivity")),
      Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.RunningServices")),
      Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
      Intent("android.settings.MEMORY_CARD_SETTINGS"),
    )
    for (i in tries) if (runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
  }
}
