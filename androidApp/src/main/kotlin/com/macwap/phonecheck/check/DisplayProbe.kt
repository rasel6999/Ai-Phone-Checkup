package com.macwap.phonecheck.check

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.InputDevice
import com.macwap.phonecheck.data.DeviceRef
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class DisplayFacts(
  val touchDevices: List<String>,
  val refreshRates: List<Float>,
  val maxHz: Int,
  val hdrTypes: List<String>,
  val widthPx: Int,
  val heightPx: Int,
  val densityDpi: Int,
  val inches: Double,
  val hasFingerprint: Boolean,
  val underDisplayHint: Boolean,
  val sideHint: Boolean,
) {
  val fingerprintText: String
    get() = when {
      !hasFingerprint -> "none"
      underDisplayHint -> "yes, under the screen"
      sideHint -> "yes, side key"
      else -> "yes"
    }
}

/** Screen-related answers the user gives during the visual tests. */
data class ScreenAnswers(
  val panel: String? = null,          // what the user says it looks like: OLED or LCD (if no reference)
  val glowOnBlack: Boolean? = null,
  val deadPixels: Boolean? = null,
  val tint: Boolean? = null,
)

object DisplayProbe {

  fun facts(context: Context): DisplayFacts {
    val im = context.getSystemService(InputManager::class.java)
    val touch = im.inputDeviceIds.toList().mapNotNull { im.getInputDevice(it) }
      .filter { it.supportsSource(InputDevice.SOURCE_TOUCHSCREEN) }
      .map { it.name }
      .distinct()

    val dm = context.getSystemService(DisplayManager::class.java)
    val d = dm.getDisplay(Display.DEFAULT_DISPLAY)
    val rates = d.supportedModes.map { it.refreshRate }.distinctBy { it.roundToInt() }.sorted()
    val mode = d.mode

    @Suppress("DEPRECATION")
    val hdr = (if (Build.VERSION.SDK_INT >= 34) mode.supportedHdrTypes else d.hdrCapabilities?.supportedHdrTypes)
      ?.map { hdrName(it) }?.distinct() ?: emptyList()

    val metrics = DisplayMetrics()
    @Suppress("DEPRECATION") d.getRealMetrics(metrics)
    val w = mode.physicalWidth
    val h = mode.physicalHeight
    val inches = if (metrics.xdpi > 0 && metrics.ydpi > 0) {
      val wi = metrics.widthPixels / metrics.xdpi
      val hi = metrics.heightPixels / metrics.ydpi
      sqrt((wi * wi + hi * hi).toDouble())
    } else 0.0

    val pm = context.packageManager
    return DisplayFacts(
      touchDevices = touch,
      refreshRates = rates,
      maxHz = rates.maxOrNull()?.roundToInt() ?: 60,
      hdrTypes = hdr,
      widthPx = w,
      heightPx = h,
      densityDpi = metrics.densityDpi,
      inches = inches,
      hasFingerprint = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT),
      underDisplayHint = frameworkArrayNotEmpty("config_udfps_sensor_props") || frameworkArrayNotEmpty("config_udfps_location_x_y_radius"),
      sideHint = frameworkArrayNotEmpty("config_sfps_sensor_props"),
    )
  }

  private fun hdrName(t: Int) = when (t) {
    1 -> "Dolby Vision"
    2 -> "HDR10"
    3 -> "HLG"
    4 -> "HDR10+"
    else -> "HDR type $t"
  }

  /** Reads an integer array from the Android framework config, used by Pixel-style phones for fingerprint position. */
  private fun frameworkArrayNotEmpty(name: String): Boolean = runCatching {
    val r = Resources.getSystem()
    val id = r.getIdentifier(name, "array", "android")
    id != 0 && r.getIntArray(id).isNotEmpty()
  }.getOrDefault(false)

  /**
   * Decides whether the screen looks original. All findings are hints ("likely"), never proof:
   * software can limit refresh rate and some phones never report HDR.
   */
  fun screenCheck(f: DisplayFacts, ref: DeviceRef?, a: ScreenAnswers, fingerprintWorks: Boolean?): CheckItem {
    val notes = mutableListOf<String>()
    var score = 0  // number of signs of a replaced screen
    val panel = ref?.panel ?: a.panel

    notes += "Touch controller: ${f.touchDevices.ifEmpty { listOf("not reported") }.joinToString(", ")}"
    if (ref != null && ref.touchIc.isNotEmpty()) {
      val ok = f.touchDevices.any { name -> ref.touchIc.any { name.contains(it, ignoreCase = true) } }
      if (ok) notes += "Touch controller matches the original"
      else { score += 2; notes += "Touch controller differs from the original (${ref.touchIc.joinToString("/")}): screen likely replaced" }
    }

    notes += "Highest refresh rate: ${f.maxHz} Hz"
    if (ref?.maxHz != null) {
      if (f.maxHz + 2 < ref.maxHz) {
        score += 2
        notes += "Original screen supports ${ref.maxHz} Hz but this one only ${f.maxHz} Hz: screen likely replaced (many copy screens are 60 Hz)"
      } else notes += "Refresh rate matches the original (${ref.maxHz} Hz)"
    }

    if (ref?.hdr == true) {
      if (f.hdrTypes.isEmpty()) { score += 1; notes += "Original supports HDR but this screen reports none: possible replacement" }
      else notes += "HDR present: ${f.hdrTypes.joinToString()}"
    }

    if (ref?.fingerprint == "under_display") {
      when {
        !f.hasFingerprint -> { score += 2; notes += "Original has an under-screen fingerprint but none is reported: screen likely replaced with a copy" }
        fingerprintWorks == false -> { score += 1; notes += "Under-screen fingerprint did not read: screen or sensor may be replaced" }
        fingerprintWorks == true -> notes += "Under-screen fingerprint works"
      }
    }

    when {
      panel == "OLED" && a.glowOnBlack == true -> { score += 2; notes += "Black screen shows light. A real OLED is fully dark: screen likely replaced with an LCD/copy" }
      panel == "OLED" && a.glowOnBlack == false -> notes += "Black screen is fully dark, as an OLED should be"
      panel == "LCD" && a.glowOnBlack == true -> notes += "Light on black is normal for an LCD backlight"
      panel == null && a.glowOnBlack == true -> notes += "Black shows light, so this is an LCD screen. If this model came with OLED, the screen was replaced"
      panel == null && a.glowOnBlack == false -> notes += "Black is fully dark, so this is an OLED screen"
    }

    val status = when {
      score >= 1 -> Status.WARN
      ref == null && a.glowOnBlack == null -> Status.INFO
      else -> Status.PASS
    }
    val summary = when {
      score >= 2 -> "Screen likely replaced"
      score == 1 -> "Screen possibly replaced"
      ref == null -> "No reference for ${Build.MODEL}: compare with an original phone"
      else -> "Screen looks original"
    }
    return CheckItem(CheckId.SCREEN, status, summary, notes)
  }
}
