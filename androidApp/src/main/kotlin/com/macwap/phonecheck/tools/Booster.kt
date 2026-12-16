package com.macwap.phonecheck.tools

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Environment
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * What a normal app may do to free memory: ask Android to close apps that sit in the background
 * (not the ones on screen or playing music). Android may start some again by itself.
 */
object Booster {
  data class Mem(val totalMb: Long, val availMb: Long, val low: Boolean) {
    val usedMb get() = totalMb - availMb
    val usedFraction get() = if (totalMb == 0L) 0f else usedMb / totalMb.toFloat()
  }
  data class Result(val closed: Int, val freedMb: Long, val before: Mem, val after: Mem)

  fun mem(c: Context): Mem {
    val am = c.getSystemService(ActivityManager::class.java)
    val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    return Mem(mi.totalMem / 1_048_576, mi.availMem / 1_048_576, mi.lowMemory)
  }

  suspend fun boost(c: Context): Result = withContext(Dispatchers.Default) {
    val before = mem(c)
    val am = c.getSystemService(ActivityManager::class.java)
    val pm = c.packageManager
    @Suppress("DEPRECATION")
    val apps = pm.getInstalledApplications(0)
      .filter { it.packageName != c.packageName && (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
    var closed = 0
    apps.forEach { runCatching { am.killBackgroundProcesses(it.packageName); closed++ } }
    Runtime.getRuntime().gc()
    delay(1500)
    val after = mem(c)
    Result(closed, (after.availMb - before.availMb).coerceAtLeast(0), before, after)
  }

  data class Storage(val totalGb: Double, val freeGb: Double, val cacheMb: Double)

  fun storage(c: Context): Storage {
    val st = StatFs(Environment.getDataDirectory().path)
    val gb = 1_000_000_000.0
    return Storage(st.totalBytes / gb, st.availableBytes / gb, (dirSize(c.cacheDir) + (c.externalCacheDir?.let { dirSize(it) } ?: 0)) / 1_048_576.0)
  }

  fun clearOwnCache(c: Context) {
    c.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
    c.externalCacheDir?.listFiles()?.forEach { it.deleteRecursively() }
  }

  private fun dirSize(f: File): Long = if (f.isFile) f.length() else f.listFiles()?.sumOf { dirSize(it) } ?: 0
}
