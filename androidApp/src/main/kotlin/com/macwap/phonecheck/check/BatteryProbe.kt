package com.macwap.phonecheck.check

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import com.macwap.phonecheck.data.DeviceRef
import kotlin.math.abs
import kotlin.math.roundToInt

data class BatterySnapshot(
  val levelPct: Int,
  val chargeMah: Int?,        // remaining charge from the fuel gauge
  val currentMa: Int?,        // negative = discharging on most phones
  val voltageMv: Int,
  val tempC: Float,
  val health: Int,
  val technology: String,
  val plugged: Int,
  val status: Int,
  val cycleCount: Int?,
  val cycleSource: String?,
) {
  val pluggedText get() = when (plugged) {
    BatteryManager.BATTERY_PLUGGED_AC -> "charger"
    BatteryManager.BATTERY_PLUGGED_USB -> "USB"
    BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless"
    0 -> "not plugged"
    else -> "dock"
  }
  val healthText get() = when (health) {
    BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
    BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
    BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
    BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
    BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
    BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
    else -> "Unknown"
  }
  /** Full capacity estimated from remaining charge and level, or null if the gauge gives nothing. */
  val estimatedFullMah: Int? get() =
    if (chargeMah != null && chargeMah > 0 && levelPct >= 5) (chargeMah * 100.0 / levelPct).roundToInt() else null
}

data class LoadSample(val tSec: Int, val currentMa: Int?, val voltageMv: Int, val levelPct: Int, val tempC: Float)

object BatteryProbe {

  fun snapshot(context: Context): BatterySnapshot {
    val bm = context.getSystemService(BatteryManager::class.java)
    val i: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val pct = if (level >= 0 && scale > 0) (level * 100f / scale).roundToInt() else bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

    val counter = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
    // Most phones report µAh; a few report mAh. Charge under 20000 can only be mAh on a real phone.
    val chargeMah = when {
      counter == Long.MIN_VALUE || counter <= 0 -> null
      counter < 20_000 -> counter.toInt()
      else -> (counter / 1000).toInt()
    }

    val cycles: Pair<Int, String>? = run {
      if (Build.VERSION.SDK_INT >= 34) {
        val c = i?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1) ?: -1
        if (c >= 0) return@run c to "Android"
      }
      listOf(
        "/sys/class/power_supply/battery/cycle_count",
        "/sys/class/power_supply/battery/battery_cycle",
        "/sys/class/power_supply/bms/cycle_count",
      ).firstNotNullOfOrNull { p -> readSmallFile(p)?.toIntOrNull()?.let { it to "system file" } }
    }

    return BatterySnapshot(
      levelPct = pct,
      chargeMah = chargeMah,
      currentMa = currentMa(bm),
      voltageMv = i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0,
      tempC = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f,
      health = i?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0) ?: 0,
      technology = i?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "-",
      plugged = i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0,
      status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, 0) ?: 0,
      cycleCount = cycles?.first,
      cycleSource = cycles?.second,
    )
  }

  /** CURRENT_NOW is µA on most phones and mA on some (often Samsung). */
  fun currentMa(bm: BatteryManager): Int? {
    val raw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
    if (raw == Int.MIN_VALUE || raw == 0) return null
    return if (abs(raw) < 20_000) raw else raw / 1000
  }

  /** Design capacity: model reference first, then Android's power profile. */
  fun designMah(context: Context, ref: DeviceRef?): Pair<Int, String>? {
    ref?.batteryMah?.let { return it to "model reference" }
    return runCatching {
      val cls = Class.forName("com.android.internal.os.PowerProfile")
      val pp = cls.getConstructor(Context::class.java).newInstance(context)
      val cap = (cls.getMethod("getBatteryCapacity").invoke(pp) as Double).roundToInt()
      if (cap in 1000..20000) cap to "phone's power profile" else null
    }.getOrNull()
  }

  fun healthCheck(s: BatterySnapshot, design: Pair<Int, String>?): CheckItem {
    val notes = mutableListOf<String>()
    var status = Status.PASS
    var headline: String? = null
    fun raise(st: Status, msg: String) { notes += msg; if (st.rank > status.rank) { status = st; headline = msg } }

    notes += "Level ${s.levelPct}%, ${s.voltageMv} mV, ${s.tempC} °C, ${s.technology}, health ${s.healthText}"
    if (s.health != BatteryManager.BATTERY_HEALTH_GOOD && s.health != BatteryManager.BATTERY_HEALTH_UNKNOWN) {
      raise(Status.FAIL, "Android reports battery health: ${s.healthText}")
    }

    val est = s.estimatedFullMah
    var pctOfDesign: Int? = null
    if (est == null) {
      raise(Status.WARN, "Phone gives no charge reading. Some phones never do, but it is common with copy batteries that have no proper gauge chip")
    } else {
      notes += "Estimated full capacity: $est mAh"
      if (s.levelPct < 20) notes += "Level is low, so the estimate is rough. Best results between 50% and 100%"
      if (design != null) {
        pctOfDesign = (est * 100.0 / design.first).roundToInt()
        notes += "Design capacity: ${design.first} mAh (${design.second}) -> about $pctOfDesign%"
        when {
          pctOfDesign > 115 -> raise(Status.WARN, "Battery reports more than the original capacity ($pctOfDesign%): likely a copy battery or an uncalibrated gauge")
          pctOfDesign < 70 -> raise(Status.FAIL, "Battery is weak: about $pctOfDesign% of original capacity")
          pctOfDesign < 80 -> raise(Status.WARN, "Battery is worn: about $pctOfDesign% of original capacity")
        }
      } else notes += "Design capacity unknown: add it to the model reference"
    }

    val cycles = s.cycleCount
    if (cycles != null) {
      notes += "Charge cycles: $cycles (${s.cycleSource})"
      if (cycles > 800) raise(Status.WARN, "High cycle count: $cycles")
    } else {
      notes += "Charge cycles: not reported by this phone (Android 14+ phones usually show it)"
    }

    notes += "A newly replaced battery can read wrong until one full charge from low to 100%."

    val summary = headline ?: when {
      pctOfDesign != null -> "Good, about $pctOfDesign% of original capacity"
      est != null -> "Estimated $est mAh"
      else -> "Looks OK"
    }
    return CheckItem(CheckId.BATTERY, status, summary, notes)
  }

  fun loadVerdict(samples: List<LoadSample>, design: Int?): CheckItem {
    if (samples.size < 10) return CheckItem(CheckId.LOAD, Status.INFO, "Load test stopped too early")
    val first = samples.first(); val last = samples.last()
    val minV = samples.minOf { it.voltageMv }
    val drop = first.voltageMv - minV
    val levelDrop = first.levelPct - last.levelPct
    val currents = samples.mapNotNull { it.currentMa?.let(::abs) }
    val avg = if (currents.isNotEmpty()) currents.average().roundToInt() else null
    val minutes = (last.tSec - first.tSec) / 60.0
    val notes = mutableListOf(
      "Duration ${last.tSec}s, voltage ${first.voltageMv} -> ${last.voltageMv} mV (lowest $minV mV)",
      "Level ${first.levelPct}% -> ${last.levelPct}%, temperature ${first.tempC} -> ${last.tempC} °C",
    )
    avg?.let { notes += "Average drain $it mA" }
    // Expected % used in the test from the measured drain; a much larger real drop means the gauge or cells are weak.
    if (avg != null && design != null && minutes > 0) {
      val expectedPct = avg * minutes / 60.0 / design * 100
      notes += String.format(java.util.Locale.US, "Expected level drop about %.1f%%, real drop %d%%", expectedPct, levelDrop)
    }
    var status = Status.PASS
    var summary = "Holds voltage well under load"
    if (minV < 3400 && first.levelPct > 30) { status = Status.FAIL; summary = "Voltage falls below 3.4 V under load at ${first.levelPct}%: weak or copy battery" }
    else if (drop > 350) { status = Status.WARN; summary = "Voltage drops ${drop} mV under load: battery may be weak" }
    if (levelDrop >= 4 && minutes <= 3.5) { status = Status.FAIL; summary = "Level fell $levelDrop% in ${minutes.roundToInt()} min: battery drains too fast" }
    else if (levelDrop == 3 && minutes <= 3.5 && status == Status.PASS) { status = Status.WARN; summary = "Level fell 3% in ${minutes.roundToInt()} min" }
    if (first.tempC > 0 && last.tempC - first.tempC > 8) { notes += "Battery warmed ${"%.1f".format(last.tempC - first.tempC)} °C" }
    return CheckItem(CheckId.LOAD, status, summary, notes)
  }
}
