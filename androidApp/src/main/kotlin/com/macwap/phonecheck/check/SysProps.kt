package com.macwap.phonecheck.check

import java.io.File

/** System properties read once through the `getprop` command (works for normal apps). */
object SysProps {
  @Volatile private var all: Map<String, String>? = null

  fun load(): Map<String, String> {
    all?.let { return it }
    val map = HashMap<String, String>()
    runCatching {
      val p = ProcessBuilder("getprop").redirectErrorStream(true).start()
      p.inputStream.bufferedReader().useLines { lines ->
        val re = Regex("""^\[(.+?)]: \[(.*)]$""")
        lines.forEach { line -> re.find(line)?.let { map[it.groupValues[1]] = it.groupValues[2] } }
      }
      p.waitFor()
    }
    return map.also { all = it }
  }

  operator fun get(key: String): String? = load()[key]?.takeIf { it.isNotBlank() }

  fun first(vararg keys: String): String? = keys.firstNotNullOfOrNull { get(it) }
}

/** Reads a small text file, or null if it can't be read (many /sys files are blocked by SELinux). */
fun readSmallFile(path: String): String? = runCatching {
  File(path).takeIf { it.canRead() }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
}.getOrNull()
