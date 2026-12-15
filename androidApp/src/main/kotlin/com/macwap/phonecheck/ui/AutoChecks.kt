package com.macwap.phonecheck.ui

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.nfc.NfcManager
import android.os.Build
import android.telephony.TelephonyManager
import android.bluetooth.BluetoothManager
import android.net.wifi.WifiManager
import com.macwap.phonecheck.check.Attestation
import com.macwap.phonecheck.check.BatteryProbe
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.DeviceInfo
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.check.Status
import com.macwap.phonecheck.data.DeviceDb
import android.media.AudioManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.macwap.phonecheck.check.AutoTests
import com.macwap.phonecheck.check.CheckItem
import com.macwap.phonecheck.check.LocationCheck
import com.macwap.phonecheck.check.SettingsCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object AppState {
  private var db: DeviceDb? = null
  fun db(context: Context): DeviceDb = db ?: DeviceDb(context.applicationContext).also { db = it }

  @Volatile var attestation: Attestation.Result? = null

  fun prefs(context: Context) = context.getSharedPreferences("phonecheck", Context.MODE_PRIVATE)
  fun shopName(context: Context): String = prefs(context).getString("shop", "Mac Technology") ?: ""
  fun setShopName(context: Context, v: String) = prefs(context).edit().putString("shop", v).apply()
}

fun isOnline(context: Context): Boolean {
  val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
  val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
  return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

/** One line of the quick check list. */
enum class StepState { WAIT, RUN, DONE }
class QuickStep(val key: String, val title: String) {
  var state by mutableStateOf(StepState.WAIT)
  var status by mutableStateOf<Status?>(null)
  var detail by mutableStateOf("")
}

/**
 * The quick check: everything the phone can judge by itself, one after another on background threads.
 * It lives outside the screens, so it keeps running while the user opens other pages.
 */
object QuickCheck {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var job: Job? = null
  var running by mutableStateOf(false); private set
  var startedOnce = false; private set

  val steps = listOf(
    QuickStep("identity", "Official device"),
    QuickStep("software", "Software and root"),
    QuickStep("hardware", "Hardware matches model"),
    QuickStep("settings", "Security and settings"),
    QuickStep("battery", "Battery health"),
    QuickStep("network", "SIM, Wi-Fi, Bluetooth"),
    QuickStep("sensors", "Sensors"),
    QuickStep("vibration", "Vibration"),
    QuickStep("speaker", "Loudspeaker and mic"),
    QuickStep("earpiece", "Earpiece"),
    QuickStep("gps", "GPS"),
  )
  val done get() = steps.count { it.state == StepState.DONE }

  fun start(context: Context) {
    if (running) return
    val app = context.applicationContext
    startedOnce = true
    running = true
    steps.forEach { it.state = StepState.WAIT; it.status = null; it.detail = "" }
    job = scope.launch {
      try { runAll(app) } finally { withContext(Dispatchers.Main) { running = false } }
    }
  }

  fun stop() { job?.cancel() }

  private suspend fun step(key: String, block: suspend (QuickStep) -> List<CheckItem>) {
    val s = steps.first { it.key == key }
    s.state = StepState.RUN
    val items = runCatching { block(s) }.getOrElse { e ->
      if (e is kotlinx.coroutines.CancellationException) throw e
      s.detail = "Could not run: ${e.message ?: e.javaClass.simpleName}"; emptyList()
    }
    items.forEach { Session.putAuto(it) }
    items.firstOrNull()?.let { first ->
      s.status = items.maxByOrNull { it.status.rank }?.status
      if (s.detail.isEmpty() || key == "gps") s.detail = first.summary
    }
    s.state = StepState.DONE
  }

  private suspend fun runAll(c: Context) {
    val db = AppState.db(c)
    val ref = db.forThisPhone()
    var att: Attestation.Result? = null
    step("identity") {
      val a = withContext(Dispatchers.IO) { Attestation.run(c, isOnline(c)) }
      att = a; AppState.attestation = a
      listOf(Attestation.verdict(a))
    }
    step("software") { listOf(DeviceInfo.softwareCheck(c)) }
    step("hardware") { listOf(DeviceInfo.hardwareCheck(c, ref, att?.model)) }
    step("settings") { listOf(SettingsCheck.check(c)) }
    step("battery") { listOf(BatteryProbe.healthCheck(BatteryProbe.snapshot(c), BatteryProbe.designMah(c, ref))) }
    step("network") { listOf(connectivityCheck(c)) }
    step("sensors") { listOf(AutoTests.sensors(c)) }
    step("vibration") { listOf(AutoTests.vibration(c)) }
    val am = c.getSystemService(AudioManager::class.java)
    val music = am.getStreamVolume(AudioManager.STREAM_MUSIC)
    val call = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
    try {
      runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 7 / 10, 0) }
      runCatching { am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL), 0) }
      step("speaker") { AutoTests.speakerAndMic(c) }
      step("earpiece") { listOfNotNull(AutoTests.earpiece(c)) }
    } finally {
      runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, music, 0) }
      runCatching { am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, call, 0) }
    }
    step("gps") { s ->
      listOf(LocationCheck.run(c) { p -> s.detail = "${p.seen} satellites seen, ${p.seconds} s" })
    }
  }
}

fun connectivityCheck(context: Context): com.macwap.phonecheck.check.CheckItem {
  val pm = context.packageManager
  val notes = mutableListOf<String>()
  var status = Status.PASS
  var summary = ""
  val tm = context.getSystemService(TelephonyManager::class.java)
  if (tm != null && pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
    @Suppress("DEPRECATION")
    val slots = if (Build.VERSION.SDK_INT >= 30) tm.activeModemCount else tm.phoneCount
    val states = (0 until slots).map { tm.getSimState(it) }
    val ready = states.count { it == TelephonyManager.SIM_STATE_READY }
    notes += "SIM slots: $slots, SIM ready: $ready"
    if (states.any { it == TelephonyManager.SIM_STATE_NETWORK_LOCKED }) {
      status = Status.WARN; summary = "SIM is network locked: phone is carrier-locked"
    } else if (states.any { it == TelephonyManager.SIM_STATE_CARD_IO_ERROR }) {
      status = Status.WARN; summary = "SIM card error: check SIM tray or SIM reader"
    } else if (ready == 0) {
      status = Status.INFO; summary = "No SIM detected: insert a SIM to test the SIM reader"
    } else summary = "SIM works ($ready of $slots), "
    if (ready > 0) {
      val op = tm.networkOperatorName
      if (!op.isNullOrBlank()) notes += "Network: $op"
    }
  } else { notes += "No mobile network support"; status = Status.INFO; summary = "No mobile network" }
  val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
  notes += "Wi-Fi: " + when { wifi == null -> "not supported"; wifi.isWifiEnabled -> "on"; else -> "off" }
  val bt = context.getSystemService(BluetoothManager::class.java)?.adapter
  notes += "Bluetooth: " + if (bt == null) "not supported" else runCatching { if (bt.isEnabled) "on" else "off" }.getOrDefault("present")
  val nfc = context.getSystemService(NfcManager::class.java)?.defaultAdapter
  notes += "NFC: " + when { nfc == null -> "not supported"; nfc.isEnabled -> "on"; else -> "off" }
  notes += "Tip: connect to Wi-Fi and pair a Bluetooth device to be sure both radios work."
  if (status == Status.PASS) summary += "Wi-Fi, Bluetooth present"
  return com.macwap.phonecheck.check.CheckItem(CheckId.CONNECTIVITY, status, summary, notes)
}
