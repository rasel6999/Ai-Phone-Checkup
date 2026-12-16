package com.macwap.phonecheck.tools

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlin.random.Random

/**
 * A short write and read test in the app's own folder. Worn or fake storage is usually slow,
 * or gives back different data than was written.
 */
object StorageHealth {
  data class Result(val writeMBs: Double, val readMBs: Double, val dataOk: Boolean, val sizeMb: Int, val wear: String?) {
    val verdict: String get() = when {
      !dataOk -> "Storage gave back wrong data: it may be failing or fake"
      writeMBs < 15 || readMBs < 40 -> "Storage is slow: it may be worn, old eMMC, or nearly full"
      else -> "Storage is healthy and fast"
    }
  }

  suspend fun run(c: Context, sizeMb: Int = 256, onProgress: (Float, String) -> Unit): Result = withContext(Dispatchers.IO) {
    val f = File(c.filesDir, "speedtest.bin")
    val block = ByteArray(4 * 1024 * 1024)
    val blocks = sizeMb / 4
    val md = MessageDigest.getInstance("SHA-256")
    val rnd = Random(System.nanoTime())
    try {
      var t0 = System.nanoTime()
      RandomAccessFile(f, "rw").use { raf ->
        for (i in 0 until blocks) {
          coroutineContext.ensureActive()
          rnd.nextBytes(block); md.update(block); raf.write(block)
          onProgress(i / (blocks * 2f), "Writing ${(i + 1) * 4} of $sizeMb MB")
        }
        raf.fd.sync()
      }
      val writeS = (System.nanoTime() - t0) / 1e9
      val want = md.digest()
      // Drop our own reference so the read comes from storage, not memory, as far as an app can.
      t0 = System.nanoTime()
      val md2 = MessageDigest.getInstance("SHA-256")
      RandomAccessFile(f, "r").use { raf ->
        for (i in 0 until blocks) {
          coroutineContext.ensureActive()
          raf.readFully(block); md2.update(block)
          onProgress(0.5f + i / (blocks * 2f), "Reading ${(i + 1) * 4} of $sizeMb MB")
        }
      }
      val readS = (System.nanoTime() - t0) / 1e9
      Result(sizeMb / writeS, sizeMb / readS, md2.digest().contentEquals(want), sizeMb, wearLevel())
    } finally { f.delete() }
  }

  /** The chip's own wear estimate. Most phones block this without root, so it is often null. */
  private fun wearLevel(): String? {
    val paths = listOf(
      "/sys/block/mmcblk0/device/life_time",
      "/sys/class/mmc_host/mmc0/mmc0:0001/life_time",
    ) + (File("/sys/devices/platform/soc").listFiles()?.filter { it.name.contains("ufs") }?.flatMap {
      listOf("${it.path}/health_descriptor/life_time_estimation_a", "${it.path}/health_descriptor/life_time_estimation_b")
    } ?: emptyList())
    for (p in paths) {
      val v = runCatching { File(p).readText().trim() }.getOrNull() ?: continue
      val n = v.split(Regex("\\s+")).firstOrNull()?.removePrefix("0x")?.toIntOrNull(16) ?: continue
      if (n in 1..11) return if (n == 11) "Chip reports it is past its rated life" else "Chip reports ${(n - 1) * 10}-${n * 10}% of its life used"
    }
    return null
  }
}
