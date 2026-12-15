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
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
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
class QuickStep(val key: String, val title: String, val estimateMs: Long, val lines: List<String>) {
  var state by mutableStateOf(StepState.WAIT)
  var status by mutableStateOf<Status?>(null)
  var detail by mutableStateOf("")
  /** What the step is doing right now, changes every second so the user sees it working. */
  var working by mutableStateOf("")
  var progress by mutableStateOf(0f)
  /** Could not be confirmed automatically: it waits for a hand test, it is not a failure. */
  var pending by mutableStateOf(false)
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
    QuickStep("identity", "Official device", 4200, listOf("Asking the secure chip to sign its state", "Checking Google's certificate chain", "Checking the bootloader lock", "Checking the system is untouched")),
    QuickStep("software", "Software and root", 2600, listOf("Looking for root apps", "Checking system files", "Reading the Android build")),
    QuickStep("hardware", "Hardware matches model", 2600, listOf("Reading chip, RAM and storage", "Comparing with the original model")),
    QuickStep("settings", "Security and settings", 2800, listOf("Checking screen lock and admin apps", "Checking developer options", "Checking location, time and encryption")),
    QuickStep("battery", "Battery health", 2600, listOf("Reading battery capacity", "Comparing with the design capacity", "Checking temperature and voltage")),
    QuickStep("network", "SIM, Wi-Fi, Bluetooth", 2600, listOf("Reading SIM slots", "Checking Wi-Fi and Bluetooth", "Checking NFC")),
    QuickStep("sensors", "Sensors", 3000, listOf("Reading accelerometer and gyroscope", "Reading compass and light sensor", "Checking proximity sensor")),
    QuickStep("vibration", "Vibration", 3000, listOf("Keep the phone on the table", "Feeling the vibration motor")),
    QuickStep("speaker", "Loudspeaker and mic", 3500, listOf("Playing a tone on the loudspeaker", "Listening with the microphone", "Measuring the sound")),
    QuickStep("earpiece", "Earpiece", 3500, listOf("Playing a tone on the earpiece", "Listening with the microphone")),
    QuickStep("gps", "GPS", 45000, listOf("Searching for satellites", "Waiting for a location fix")),
  )
  val done get() = steps.count { it.state == StepState.DONE }
  val pendingCount get() = steps.count { it.state == StepState.DONE && it.pending }
  val current get() = steps.firstOrNull { it.state == StepState.RUN }
  /** Smooth overall progress of the quick check, 0..1. */
  val fraction get() = (steps.sumOf { if (it.state == StepState.DONE) 1.0 else it.progress.toDouble() } / steps.size).toFloat()

  fun start(context: Context) {
    if (running) return
    val app = context.applicationContext
    startedOnce = true
    running = true
    steps.forEach { it.state = StepState.WAIT; it.status = null; it.detail = ""; it.working = ""; it.progress = 0f; it.pending = false }
    job = scope.launch {
      try { runAll(app) } finally { withContext(Dispatchers.Main) { running = false } }
    }
  }

  fun stop() { job?.cancel() }

  /**
   * Runs one step at a calm pace: the real work runs at once on a background thread, while the screen
   * shows what is being checked and a moving bar. A fast step still stays on screen for a moment,
   * so the user can follow every test instead of seeing a blink.
   */
  /**
   * [handTest]: for tests a machine can only confirm, not deny (sound, vibration, sensors, GPS).
   * A miss there is saved as nothing, and the step shows "pending" for the guided hand test.
   */
  private suspend fun step(key: String, handTest: Boolean = false, block: suspend (QuickStep) -> List<CheckItem>) = coroutineScope {
    val s = steps.first { it.key == key }
    val minMs = minOf(s.estimateMs, 2400L)
    val start = SystemClock.elapsedRealtime()
    s.working = s.lines.first()
    s.progress = 0f
    s.state = StepState.RUN
    val ticker = launch {
      var i = 0
      while (isActive) {
        delay(120)
        val t = SystemClock.elapsedRealtime() - start
        // Eases toward 95 % over the expected time, never claims done before it is.
        val eased = 0.95f * (1f - Math.exp(-2.2 * t / s.estimateMs).toFloat())
        if (eased > s.progress) s.progress = eased
        val line = ((t / 1100L).toInt()) % s.lines.size
        if (line != i) { i = line; s.working = s.lines[line] }
      }
    }
    val all = runCatching { block(s) }.getOrElse { e ->
      if (e is kotlinx.coroutines.CancellationException) throw e
      emptyList()
    }
    val items = if (handTest) all.filter { it.status == Status.PASS } else all
    val left = minMs - (SystemClock.elapsedRealtime() - start)
    if (left > 0) delay(left)
    ticker.cancel()
    s.progress = 1f
    items.forEach { Session.putAuto(it) }
    if (items.isEmpty() || (handTest && items.size < all.size)) {
      s.pending = true
      s.status = null
      s.detail = "Pending: not confirmed automatically, test it by hand"
    } else {
      s.status = items.maxByOrNull { it.status.rank }?.status
      s.detail = items.first().summary
    }
    s.state = StepState.DONE
    delay(450) // a short pause so the result is seen before the next test starts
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
    step("sensors", handTest = true) { listOf(AutoTests.sensors(c)) }
    step("vibration", handTest = true) { listOf(AutoTests.vibration(c)) }
    val am = c.getSystemService(AudioManager::class.java)
    val music = am.getStreamVolume(AudioManager.STREAM_MUSIC)
    val call = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
    try {
      runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 7 / 10, 0) }
      runCatching { am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL), 0) }
      step("speaker", handTest = true) { AutoTests.speakerAndMic(c) }
      step("earpiece", handTest = true) { listOfNotNull(AutoTests.earpiece(c)) }
    } finally {
      runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, music, 0) }
      runCatching { am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, call, 0) }
    }
    step("gps", handTest = true) { s ->
      listOf(LocationCheck.run(c) { p ->
        s.detail = "${p.seen} satellites seen, ${p.used} used, ${p.seconds} s"
        val f = (p.seconds / 45f).coerceAtMost(0.97f)
        if (f > s.progress) s.progress = f
      })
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
