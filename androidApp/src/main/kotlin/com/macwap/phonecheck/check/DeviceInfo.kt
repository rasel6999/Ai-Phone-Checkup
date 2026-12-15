package com.macwap.phonecheck.check

import android.app.ActivityManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.wifi.WifiManager
import android.nfc.NfcManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.telephony.TelephonyManager
import com.macwap.phonecheck.data.DeviceRef
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class InfoSection(val title: String, val rows: List<Pair<String, String>>)

data class CameraFacts(val id: String, val facing: String, val megapixels: Double, val flash: Boolean)

object DeviceInfo {

  fun gb(bytes: Long): String = String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)

  fun ramBytes(context: Context): Long {
    val mi = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(mi)
    return mi.totalMem
  }

  fun storageBytes(): Pair<Long, Long> {
    val s = StatFs(Environment.getDataDirectory().path)
    return s.totalBytes to s.availableBytes
  }

  fun cameras(context: Context): List<CameraFacts> = runCatching {
    val cm = context.getSystemService(CameraManager::class.java)
    cm.cameraIdList.map { id ->
      val c = cm.getCameraCharacteristics(id)
      val facing = when (c.get(CameraCharacteristics.LENS_FACING)) {
        CameraCharacteristics.LENS_FACING_FRONT -> "Front"
        CameraCharacteristics.LENS_FACING_BACK -> "Back"
        else -> "External"
      }
      val px = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
      val mp = if (px != null) px.width * px.height / 1_000_000.0 else 0.0
      CameraFacts(id, facing, mp, c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true)
    }
  }.getOrDefault(emptyList())

  fun cpuMaxMhz(): Int? {
    val freqs = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull {
      readSmallFile("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq")?.toLongOrNull()
    }
    return freqs.maxOrNull()?.let { (it / 1000).toInt() }
  }

  fun cpuInfoHardware(): String? = readSmallFile("/proc/cpuinfo")?.lines()
    ?.firstOrNull { it.startsWith("Hardware", ignoreCase = true) }?.substringAfter(':')?.trim()

  fun socText(): String = buildList {
    add(Build.HARDWARE); add(Build.BOARD)
    if (Build.VERSION.SDK_INT >= 31) { add(Build.SOC_MANUFACTURER); add(Build.SOC_MODEL) }
    cpuInfoHardware()?.let { add(it) }
    SysProps.first("ro.soc.model", "ro.board.platform", "ro.hardware.chipname")?.let { add(it) }
  }.filter { it.isNotBlank() && it != Build.UNKNOWN }.distinct().joinToString(" / ")

  fun hasPackage(context: Context, pkg: String): String? = runCatching {
    context.packageManager.getPackageInfo(pkg, 0).versionName ?: "installed"
  }.getOrNull()

  fun salesCode(): String? = SysProps.first("ro.csc.sales_code", "ro.boot.sales_code", "persist.omc.sales_code", "ro.oem.key1")

  fun collect(context: Context): List<InfoSection> {
    val pm = context.packageManager
    val sections = mutableListOf<InfoSection>()
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    sections += InfoSection("Phone", buildList {
      add("Manufacturer" to Build.MANUFACTURER)
      add("Brand" to Build.BRAND)
      add("Model" to Build.MODEL)
      add("Device" to Build.DEVICE)
      add("Product" to Build.PRODUCT)
      salesCode()?.let { add("Sales region code (CSC)" to it) }
      SysProps.first("ro.product.first_api_level", "ro.board.first_api_level")?.let { add("Launched with Android API" to it) }
      add("Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
      add("Security patch" to Build.VERSION.SECURITY_PATCH)
      add("Build" to Build.DISPLAY)
      add("Build date" to date.format(Date(Build.TIME)))
      add("Build type" to "${Build.TYPE} / ${Build.TAGS}")
      add("Fingerprint" to Build.FINGERPRINT)
      add("Baseband" to (Build.getRadioVersion() ?: "-"))
      add("Bootloader" to Build.BOOTLOADER)
      add("Kernel" to (System.getProperty("os.version") ?: "-"))
      SysProps["ro.treble.enabled"]?.let { add("Project Treble" to it) }
    })

    val (total, free) = storageBytes()
    sections += InfoSection("Chip and memory", buildList {
      add("Chip" to socText())
      add("CPU cores" to Runtime.getRuntime().availableProcessors().toString())
      cpuMaxMhz()?.let { add("CPU max speed" to "$it MHz") }
      add("ABI" to Build.SUPPORTED_ABIS.joinToString(", "))
      add("RAM" to gb(ramBytes(context)))
      add("Storage" to "${gb(total)} total, ${gb(free)} free")
    })

    val d = DisplayProbe.facts(context)
    sections += InfoSection("Display", buildList {
      add("Resolution" to "${d.widthPx} x ${d.heightPx}")
      add("Size (approx.)" to String.format(Locale.US, "%.1f inch", d.inches))
      add("Density" to "${d.densityDpi} dpi")
      add("Refresh rates" to d.refreshRates.joinToString(", ") { "${it.roundToInt()} Hz" })
      add("HDR" to d.hdrTypes.ifEmpty { listOf("none") }.joinToString(", "))
      add("Touch controller" to d.touchDevices.ifEmpty { listOf("not found") }.joinToString(", "))
      add("Fingerprint sensor" to d.fingerprintText)
    })

    val cams = cameras(context)
    sections += InfoSection("Cameras", cams.map { c ->
      "Camera ${c.id}" to String.format(Locale.US, "%s, %.1f MP%s", c.facing, c.megapixels, if (c.flash) ", flash" else "")
    }.ifEmpty { listOf("Cameras" to "none found") })

    sections += InfoSection("Connectivity", buildList {
      val tm = context.getSystemService(TelephonyManager::class.java)
      if (tm != null && pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
        @Suppress("DEPRECATION")
        val slots = if (Build.VERSION.SDK_INT >= 30) tm.activeModemCount else tm.phoneCount
        add("SIM slots" to slots.toString())
        for (i in 0 until slots) add("SIM ${i + 1}" to simState(tm.getSimState(i)))
      } else add("Mobile network" to "not supported")
      val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
      if (wifi != null) {
        add("Wi-Fi" to if (wifi.isWifiEnabled) "on" else "off")
        add("Wi-Fi 5 GHz" to yesNo(wifi.is5GHzBandSupported))
        if (Build.VERSION.SDK_INT >= 30) {
          add("Wi-Fi 6 GHz" to yesNo(wifi.is6GHzBandSupported))
          add("Wi-Fi 6 (ax)" to yesNo(wifi.isWifiStandardSupported(6)))
        }
      }
      val bt = context.getSystemService(BluetoothManager::class.java)?.adapter
      add("Bluetooth" to when {
        bt == null -> "not supported"
        else -> runCatching { if (bt.isEnabled) "on" else "off" }.getOrDefault("present")
      })
      val nfc = context.getSystemService(NfcManager::class.java)?.defaultAdapter
      add("NFC" to when { nfc == null -> "not supported"; nfc.isEnabled -> "on"; else -> "off" })
      add("GPS" to yesNo(pm.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS)))
      add("Infrared" to yesNo(pm.hasSystemFeature(PackageManager.FEATURE_CONSUMER_IR)))
    })

    sections += InfoSection("Google", buildList {
      add("Google Play services" to (hasPackage(context, "com.google.android.gms") ?: "not installed"))
      add("Play Store" to (hasPackage(context, "com.android.vending") ?: "not installed"))
      add("Developer options" to yesNo(Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1))
      add("USB debugging" to yesNo(Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1))
    })
    return sections
  }

  private fun yesNo(b: Boolean) = if (b) "yes" else "no"

  private fun simState(s: Int) = when (s) {
    TelephonyManager.SIM_STATE_READY -> "SIM ready"
    TelephonyManager.SIM_STATE_ABSENT -> "empty"
    TelephonyManager.SIM_STATE_PIN_REQUIRED -> "PIN locked"
    TelephonyManager.SIM_STATE_PUK_REQUIRED -> "PUK locked"
    TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "network locked"
    TelephonyManager.SIM_STATE_NOT_READY -> "not ready"
    TelephonyManager.SIM_STATE_PERM_DISABLED -> "disabled"
    TelephonyManager.SIM_STATE_CARD_IO_ERROR -> "card error"
    TelephonyManager.SIM_STATE_CARD_RESTRICTED -> "restricted"
    else -> "unknown"
  }

  // ---------------------------------------------------------------- software / root

  private val suPaths = listOf(
    "/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/data/local/xbin/su",
    "/data/local/bin/su", "/data/local/su", "/system/sd/xbin/su", "/system/bin/failsafe/su",
    "/system/app/Superuser.apk", "/system/xbin/daemonsu",
  )
  private val rootApps = listOf(
    "com.topjohnwu.magisk", "io.github.vvb2060.magisk", "me.weishu.kernelsu", "eu.chainfire.supersu",
    "com.koushikdutta.superuser", "com.noshufou.android.su", "com.kingroot.kinguser", "com.zachspong.temprootremovejb",
  )

  fun softwareCheck(context: Context): CheckItem {
    val notes = mutableListOf<String>()
    var status = Status.PASS
    var headline = "Official software, no root found"
    fun raise(s: Status, msg: String) {
      notes += msg
      if (s.rank > status.rank) { status = s; headline = msg }
    }

    val su = suPaths.filter { File(it).exists() }
    val apps = rootApps.filter { hasPackage(context, it) != null }
    if (su.isNotEmpty() || apps.isNotEmpty()) raise(Status.FAIL, "Rooted: ${(su + apps).joinToString(", ")}")
    if (Build.TAGS?.contains("test-keys") == true) raise(Status.WARN, "ROM signed with test keys: likely a custom or unofficial ROM")
    if (Build.TYPE != "user") raise(Status.WARN, "Build type is '${Build.TYPE}', normal shop phones are 'user'")
    if (SysProps["ro.debuggable"] == "1" || SysProps["ro.secure"] == "0") raise(Status.WARN, "System is in debug mode")
    when (SysProps["ro.boot.verifiedbootstate"]) {
      "orange" -> raise(Status.WARN, "Bootloader unlocked (verified boot orange)")
      "yellow" -> raise(Status.WARN, "Custom boot signing key (verified boot yellow)")
      "red" -> raise(Status.FAIL, "System failed verification (verified boot red)")
      "green" -> notes += "Verified boot: green"
    }
    if (SysProps["ro.boot.vbmeta.device_state"] == "unlocked" || SysProps["ro.boot.flash.locked"] == "0") {
      raise(Status.WARN, "Bootloader reports unlocked")
    }
    when (SysProps.first("ro.boot.warranty_bit", "ro.warranty_bit")) {
      "1" -> raise(Status.WARN, "Samsung Knox warranty bit tripped: software was modified at some time")
      "0" -> notes += "Samsung Knox warranty bit: 0 (never tripped)"
    }
    if (!Build.FINGERPRINT.startsWith(Build.BRAND, ignoreCase = true)) {
      raise(Status.WARN, "Build fingerprint doesn't start with brand '${Build.BRAND}': ROM may be from another phone")
    }
    if (hasPackage(context, "com.google.android.gms") == null) raise(Status.INFO, "Google Play services not installed")
    if (Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1) notes += "USB debugging is on"
    val patch = Build.VERSION.SECURITY_PATCH
    runCatching {
      val ageDays = (System.currentTimeMillis() - SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(patch)!!.time) / 86_400_000
      if (ageDays > 730) raise(Status.INFO, "Security patch is ${ageDays / 365} years old ($patch)")
    }
    return CheckItem(CheckId.SOFTWARE, status, headline, notes)
  }

  /** Compares chip and cameras with the model reference to catch clone phones. */
  fun hardwareCheck(context: Context, ref: DeviceRef?, attestedModel: String?): CheckItem {
    val notes = mutableListOf<String>()
    var status = Status.PASS
    if (attestedModel != null && !attestedModel.equals(Build.MODEL, ignoreCase = true)) {
      return CheckItem(CheckId.HARDWARE, Status.FAIL,
        "Secure chip says model '$attestedModel' but the phone shows '${Build.MODEL}': likely a fake or modified phone",
        listOf("Hardware-attested model: $attestedModel", "Model shown by software: ${Build.MODEL}"))
    }
    if (attestedModel != null) notes += "Model confirmed by the phone's secure chip: $attestedModel"
    if (ref == null) {
      return CheckItem(CheckId.HARDWARE, if (attestedModel != null) Status.PASS else Status.INFO,
        if (attestedModel != null) "Model confirmed by secure chip" else "No reference for this model yet",
        notes + "Save a reference from a known-original ${Build.MODEL} to compare chip and cameras.")
    }
    val soc = socText().lowercase()
    if (ref.socHints.isNotEmpty()) {
      if (ref.socHints.any { soc.contains(it.lowercase()) }) notes += "Chip matches ${ref.name} ($soc)"
      else { status = Status.FAIL; notes += "Chip '$soc' does not match ${ref.name} (expected ${ref.socHints.joinToString("/")}): likely a clone phone" }
    }
    if (ref.cameras != null) {
      val n = cameras(context).size
      if (n < ref.cameras) { if (status != Status.FAIL) status = Status.WARN; notes += "Only $n cameras visible, original shows ${ref.cameras}" }
      else notes += "Camera count matches ($n)"
    }
    val summary = when (status) {
      Status.FAIL -> "Chip does not match ${ref.name}: likely a clone"
      Status.WARN -> "Some hardware differs from ${ref.name}"
      else -> "Hardware matches ${ref.name}"
    }
    return CheckItem(CheckId.HARDWARE, status, summary, notes)
  }
}
