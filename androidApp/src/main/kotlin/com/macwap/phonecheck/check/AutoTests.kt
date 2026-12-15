package com.macwap.phonecheck.check

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sqrt

/** Tests that judge themselves, so they can run in the quick check without the user listening or looking. */
object AutoTests {
  private const val RATE = 44_100

  /** Power of one frequency in a slice of audio (Goertzel). */
  private fun power(pcm: ShortArray, from: Int, to: Int, freq: Double): Double {
    val k = 2 * cos(2 * PI * freq / RATE)
    var s1 = 0.0; var s2 = 0.0
    for (i in from until to.coerceAtMost(pcm.size)) {
      val s0 = pcm[i] + k * s1 - s2
      s2 = s1; s1 = s0
    }
    val n = (to.coerceAtMost(pcm.size) - from).coerceAtLeast(1)
    return (s1 * s1 + s2 * s2 - k * s1 * s2) / n
  }

  data class Loop(val db: Double, val heard: Boolean)

  /** Plays a tone on [route] while the bottom mic listens. Returns how far the tone rose above the room noise. */
  suspend fun loopback(context: Context, route: Route, freq: Double, needDb: Double): Loop = coroutineScope {
    val rec = async { AudioTests.record(2200) }
    delay(500)
    AudioTests.tone(context, Side.BOTH, route, freq, 1100)
    val pcm = rec.await()
    val quiet = power(pcm, RATE / 10, RATE * 4 / 10, freq).coerceAtLeast(1e-3)  // before the tone starts
    // The loudest 300 ms window while the tone plays.
    var loud = 0.0
    var at = RATE / 2
    while (at + RATE * 3 / 10 < pcm.size) { loud = maxOf(loud, power(pcm, at, at + RATE * 3 / 10, freq)); at += RATE / 10 }
    val db = 10 * log10(loud.coerceAtLeast(1e-3) / quiet)
    Loop(db, db >= needDb)
  }

  private fun micAllowed(c: Context) = c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

  /** Loudspeaker heard by the microphone means both work. */
  suspend fun speakerAndMic(c: Context): List<CheckItem> {
    if (!micAllowed(c)) return listOf(CheckItem(CheckId.MIC, Status.INFO, "Microphone permission not given"))
    val r = runCatching { loopback(c, Route.SPEAKER, 1500.0, 15.0) }.getOrNull()
      ?: return listOf(CheckItem(CheckId.SPEAKER, Status.INFO, "Automatic sound test could not run: test by ear"))
    val note = listOf("Tone rose ${fmt(r.db)} dB above room noise (auto test)")
    return if (r.heard) listOf(
      CheckItem(CheckId.SPEAKER, Status.PASS, "Loudspeaker works (heard by the mic)", note),
      CheckItem(CheckId.MIC, Status.PASS, "Microphone works (heard the loudspeaker)", note + "Test the second mic by ear in Sound"),
    ) else listOf(
      CheckItem(CheckId.SPEAKER, Status.WARN, "Speaker or mic not confirmed automatically: test both by ear in Sound", note),
    )
  }

  /** The earpiece is quiet, so a miss here only means "test by ear". */
  suspend fun earpiece(c: Context): CheckItem? {
    if (!micAllowed(c)) return null
    val r = runCatching { loopback(c, Route.EARPIECE, 1200.0, 8.0) }.getOrNull() ?: return null
    return if (r.heard) CheckItem(CheckId.EARPIECE, Status.PASS, "Earpiece works (heard by the mic)", listOf("Tone rose ${fmt(r.db)} dB (auto test)"))
    else CheckItem(CheckId.EARPIECE, Status.INFO, "Earpiece not confirmed automatically: test by ear in Sound", listOf("Tone rose ${fmt(r.db)} dB (auto test)"))
  }

  private fun vibrator(c: Context): Vibrator? = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
  else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)

  /** Vibrates and feels it with the accelerometer. */
  suspend fun vibration(c: Context): CheckItem {
    val v = vibrator(c)
    if (v == null || !v.hasVibrator()) return CheckItem(CheckId.VIBRATION, Status.FAIL, "No vibration motor reported")
    val sm = c.getSystemService(SensorManager::class.java)
    val acc = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return CheckItem(CheckId.VIBRATION, Status.INFO, "Vibration motor present: test by hand in Camera and more")
    val quiet = ArrayList<Float>(); val shaking = ArrayList<Float>()
    val phase = java.util.concurrent.atomic.AtomicInteger(0)
    val thread = HandlerThread("vibe").also { it.start() }
    val l = object : SensorEventListener {
      override fun onSensorChanged(e: SensorEvent) {
        val m = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
        synchronized(this) { when (phase.get()) { 0 -> quiet.add(m); 1 -> shaking.add(m); else -> false } }
      }
      override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }
    try {
      val h = Handler(thread.looper)
      // Fastest rate needs HIGH_SAMPLING_RATE_SENSORS on Android 12+; fall back to 200 Hz if refused.
      val ok = runCatching { sm.registerListener(l, acc, SensorManager.SENSOR_DELAY_FASTEST, h) }.getOrDefault(false)
      if (!ok) sm.registerListener(l, acc, 5000, h)
      delay(700)
      phase.set(1)
      v.vibrate(VibrationEffect.createOneShot(900, VibrationEffect.DEFAULT_AMPLITUDE))
      delay(900)
      phase.set(2)
    } finally { sm.unregisterListener(l); thread.quitSafely() }
    fun spread(x: List<Float>): Double {
      if (x.size < 5) return 0.0
      val mean = x.average()
      return sqrt(x.sumOf { (it - mean) * (it - mean) } / x.size)
    }
    val q = synchronized(l) { spread(quiet) }; val s = synchronized(l) { spread(shaking) }
    val note = listOf("Shake while vibrating ${fmt3(s)} vs still ${fmt3(q)} m/s² (auto test)")
    return when {
      s > 0.03 && s > q * 2.5 -> CheckItem(CheckId.VIBRATION, Status.PASS, "Vibration works (felt by the motion sensor)", note)
      q > 0.15 -> CheckItem(CheckId.VIBRATION, Status.INFO, "Phone was moving: put it on a table and test vibration again", note)
      else -> CheckItem(CheckId.VIBRATION, Status.WARN, "Vibration weak or not felt: test by hand in Camera and more", note)
    }
  }

  private val sensorNames = linkedMapOf(
    Sensor.TYPE_ACCELEROMETER to "Accelerometer", Sensor.TYPE_GYROSCOPE to "Gyroscope",
    Sensor.TYPE_MAGNETIC_FIELD to "Compass", Sensor.TYPE_PROXIMITY to "Proximity",
    Sensor.TYPE_LIGHT to "Light", Sensor.TYPE_PRESSURE to "Barometer",
  )

  /** Every sensor present should send data within a moment. */
  suspend fun sensors(c: Context): CheckItem {
    val sm = c.getSystemService(SensorManager::class.java) ?: return CheckItem(CheckId.SENSORS, Status.INFO, "No sensors reported")
    val present = sensorNames.keys.mapNotNull { t -> sm.getDefaultSensor(t)?.let { t to it } }
    if (present.isEmpty()) return CheckItem(CheckId.SENSORS, Status.INFO, "No sensors reported")
    val got = java.util.concurrent.ConcurrentHashMap<Int, Boolean>()
    val thread = HandlerThread("sensors").also { it.start() }
    val l = object : SensorEventListener {
      override fun onSensorChanged(e: SensorEvent) { got[e.sensor.type] = true }
      override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }
    try {
      present.forEach { sm.registerListener(l, it.second, SensorManager.SENSOR_DELAY_UI, Handler(thread.looper)) }
      delay(1800)
    } finally { sm.unregisterListener(l); thread.quitSafely() }
    // Proximity and light only send on change on some phones, so silence there is not a fault yet.
    val onChange = setOf(Sensor.TYPE_PROXIMITY, Sensor.TYPE_LIGHT)
    val silent = present.filter { got[it.first] != true && it.first !in onChange }.map { sensorNames[it.first]!! }
    val waiting = present.filter { got[it.first] != true && it.first in onChange }.map { sensorNames[it.first]!! }
    val notes = present.map { "${sensorNames[it.first]}: ${it.second.name}" + if (got[it.first] == true) " (data)" else " (no data yet)" } +
      sensorNames.filterKeys { t -> present.none { it.first == t } }.values.map { "$it: not in this phone" }
    return when {
      silent.isNotEmpty() -> CheckItem(CheckId.SENSORS, Status.WARN, "No data from: ${silent.joinToString()}", notes)
      waiting.isNotEmpty() -> CheckItem(CheckId.SENSORS, Status.INFO, "${present.size - waiting.size} sensors send data; cover the top of the screen to test ${waiting.joinToString(" and ")}", notes)
      else -> CheckItem(CheckId.SENSORS, Status.PASS, "All ${present.size} sensors send data", notes)
    }
  }

  private fun fmt(d: Double) = String.format(Locale.US, "%.0f", d)
  private fun fmt3(d: Double) = String.format(Locale.US, "%.3f", d)
}
