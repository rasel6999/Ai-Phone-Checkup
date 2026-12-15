package com.macwap.phonecheck.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.MediaStore
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import com.macwap.phonecheck.KeyBus
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.DeviceInfo
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.check.Status
import com.macwap.phonecheck.check.LocationCheck
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GpsFixed
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/** Camera app intent. `true` asks for the front camera (most camera apps honour one of these extras). */
private class TakePhoto : ActivityResultContract<Boolean, Bitmap?>() {
  override fun createIntent(context: Context, input: Boolean) = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
    if (input) {
      putExtra("android.intent.extras.CAMERA_FACING", 1)
      putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
      putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
      putExtra("camerafacing", "front")
    }
  }
  override fun parseResult(resultCode: Int, intent: Intent?): Bitmap? =
    if (resultCode == Activity.RESULT_OK && intent != null) IntentCompat.getParcelableExtra(intent, "data", Bitmap::class.java) else null
}

private data class SensorSpec(val type: Int, val name: String, val threshold: Float, val hint: String)

private val sensorSpecs = listOf(
  SensorSpec(Sensor.TYPE_ACCELEROMETER, "Accelerometer", 1.5f, "tilt the phone"),
  SensorSpec(Sensor.TYPE_GYROSCOPE, "Gyroscope", 0.5f, "turn the phone"),
  SensorSpec(Sensor.TYPE_MAGNETIC_FIELD, "Compass", 8f, "turn the phone around"),
  SensorSpec(Sensor.TYPE_PROXIMITY, "Proximity", 0.5f, "cover the top of the screen"),
  SensorSpec(Sensor.TYPE_LIGHT, "Light", 10f, "cover the top, then show it light"),
  SensorSpec(Sensor.TYPE_PRESSURE, "Barometer", 0f, "reading appears by itself"),
)

@Composable
fun MoreScreen(back: () -> Unit) {
  val context = LocalContext.current
  val cams = remember { DeviceInfo.cameras(context) }
  var photo by remember { mutableStateOf<Pair<Boolean, Bitmap>?>(null) }
  val camera = rememberLauncherForActivityResult(TakePhoto()) { bmp -> bmp?.let { photo = (pendingFront to it) } }
  var askFlash by remember { mutableStateOf(false) }
  var askVibe by remember { mutableStateOf(false) }

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding()) {
    item { ScreenTitle("Camera and more", null, back) }
    item {
      Card {
        cams.forEach { c -> InfoRow("Camera ${c.id}", String.format(Locale.US, "%s, %.1f MP%s", c.facing, c.megapixels, if (c.flash) ", flash" else "")) }
        if (cams.isEmpty()) Text("No cameras reported", color = Palette.Sub)
        ResultRow(CheckId.CAMERA_BACK)
        ResultRow(CheckId.CAMERA_FRONT)
        val p = photo
        if (p != null) {
          Image(p.second.asImageBitmap(), null, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().height(220.dp).padding(top = 8.dp).clip(RoundedCornerShape(14.dp)))
          val id = if (p.first) CheckId.CAMERA_FRONT else CheckId.CAMERA_BACK
          AskRow("Is the ${if (p.first) "front" else "back"} photo sharp, without spots, lines or haze?") { ok ->
            Session.put(id, if (ok) Status.PASS else Status.FAIL, if (ok) "Photo clear" else "Photo has spots, blur or lines: check lens and camera")
            photo = null
          }
        } else {
          ButtonRow {
            SoftButton("Back camera", Modifier.weight(1f)) { pendingFront = false; runCatching { camera.launch(false) } }
            SoftButton("Front camera", Modifier.weight(1f)) { pendingFront = true; runCatching { camera.launch(true) } }
          }
          Note("Opens the phone's camera app. Take a photo and come back. In the camera app, try every lens (wide, zoom) and focus too.")
        }
      }
    }
    item {
      Card {
        ResultRow(CheckId.FLASH)
        if (askFlash) AskRow("Did the flashlight turn on?") { ok ->
          setTorch(context, false); askFlash = false
          Session.put(CheckId.FLASH, if (ok) Status.PASS else Status.FAIL, if (ok) "Flashlight works" else "Flashlight did not light")
        } else MainButton("Turn on flashlight", enabled = cams.any { it.flash }) {
          if (setTorch(context, true)) askFlash = true
          else Session.put(CheckId.FLASH, Status.FAIL, "Flashlight could not be turned on")
        }
        Spacer(Modifier.height(8.dp))
        ResultRow(CheckId.VIBRATION)
        if (askVibe) AskRow("Did the phone vibrate strongly?") { ok ->
          askVibe = false
          Session.put(CheckId.VIBRATION, if (ok) Status.PASS else Status.FAIL, if (ok) "Vibration works" else "Vibration weak or not working")
        } else MainButton("Vibrate") { vibrate(context); askVibe = true }
      }
    }
    item { ButtonsCard() }
    item { SensorsCard() }
    item { GpsCard() }
    item {
      Card {
        ResultRow(CheckId.CONNECTIVITY)
        SoftButton("Check SIM, Wi-Fi, Bluetooth, NFC", Modifier.fillMaxWidth()) { Session.put(connectivityCheck(context)) }
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}

private var pendingFront = false

private fun setTorch(context: Context, on: Boolean): Boolean = runCatching {
  val cm = context.getSystemService(CameraManager::class.java)
  val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
  cm.setTorchMode(id, on); true
}.getOrDefault(false)

private fun vibrate(context: Context) {
  val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java).defaultVibrator
  else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
  v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 200, 600), -1))
}

@Composable
private fun ButtonsCard() {
  val context = LocalContext.current
  val seen = remember { mutableStateMapOf<String, Boolean>() }
  fun update() {
    val up = seen["Volume up"] == true; val down = seen["Volume down"] == true
    if (up && down) Session.put(CheckId.BUTTONS, Status.PASS, "Buttons work: ${seen.keys.joinToString()}")
  }
  DisposableEffect(Unit) {
    KeyBus.listener = { e ->
      val name = when (e.keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> "Volume up"
        KeyEvent.KEYCODE_VOLUME_DOWN -> "Volume down"
        KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> "Headset button"
        KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Headset next/previous"
        KeyEvent.KEYCODE_CAMERA -> "Camera key"
        else -> null
      }
      if (name != null && e.action == KeyEvent.ACTION_DOWN) { seen[name] = true; update() }
      name != null
    }
    val r = object : BroadcastReceiver() {
      override fun onReceive(c: Context?, i: Intent?) { seen["Power"] = true; update() }
    }
    if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(r, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
    else context.registerReceiver(r, IntentFilter(Intent.ACTION_SCREEN_OFF))
    onDispose {
      KeyBus.listener = null
      runCatching { context.unregisterReceiver(r) }
      if (Session.results[CheckId.BUTTONS] == null && seen.isNotEmpty()) {
        val missing = listOf("Volume up", "Volume down").filter { seen[it] != true }
        Session.put(CheckId.BUTTONS, Status.WARN, "Not pressed or not working: ${missing.joinToString()}")
      }
    }
  }
  Card {
    ResultRow(CheckId.BUTTONS)
    Text("Press volume up, volume down, and power (screen off then on). Headset buttons count too.",
      style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf("Volume up", "Volume down", "Power").forEach { n ->
        StatusChipText(n, seen[n] == true)
      }
    }
    val extra = seen.keys.filter { it !in setOf("Volume up", "Volume down", "Power") }
    if (extra.isNotEmpty()) Note("Also seen: ${extra.joinToString()}")
  }
}

@Composable
private fun StatusChipText(text: String, on: Boolean) {
  Text(text, fontSize = 13.sp, color = if (on) Palette.Green else Palette.Sub,
    modifier = Modifier.clip(RoundedCornerShape(50))
      .background(if (on) Palette.Green.copy(alpha = 0.15f) else Palette.CardHigh)
      .padding(horizontal = 12.dp, vertical = 6.dp))
}

@Composable
private fun SensorsCard() {
  val context = LocalContext.current
  val sm = remember { context.getSystemService(SensorManager::class.java) }
  val present = remember { sensorSpecs.mapNotNull { s -> sm.getDefaultSensor(s.type)?.let { s to it } } }
  val values = remember { mutableStateMapOf<Int, String>() }
  val ok = remember { mutableStateMapOf<Int, Boolean>() }

  fun saveResult() {
    if (present.isEmpty()) { Session.put(CheckId.SENSORS, Status.INFO, "No sensors reported"); return }
    val bad = present.filter { ok[it.first.type] != true }.map { it.first.name }
    Session.put(
      CheckId.SENSORS, if (bad.isEmpty()) Status.PASS else Status.WARN,
      if (bad.isEmpty()) "All ${present.size} sensors respond" else "No response yet: ${bad.joinToString()}",
      present.map { "${it.first.name}: ${it.second.name}" },
    )
  }

  DisposableEffect(Unit) {
    val lo = HashMap<Int, Float>(); val hi = HashMap<Int, Float>(); val lastUi = HashMap<Int, Long>()
    val l = object : SensorEventListener {
      override fun onSensorChanged(e: SensorEvent) {
        val t = e.sensor.type
        val v = if (t == Sensor.TYPE_ACCELEROMETER || t == Sensor.TYPE_GYROSCOPE || t == Sensor.TYPE_MAGNETIC_FIELD)
          e.values.take(3).sumOf { abs(it).toDouble() }.toFloat() else e.values[0]
        lo[t] = minOf(lo[t] ?: v, v); hi[t] = maxOf(hi[t] ?: v, v)
        val spec = sensorSpecs.first { it.type == t }
        // Same rule as the quick check: a sensor that sends a valid reading works, no need to move the phone.
        // Proximity and light only report when something changes, so a steady value is normal.
        val alive = when (t) {
          Sensor.TYPE_PROXIMITY -> v >= 0f && v <= e.sensor.maximumRange + 0.5f
          Sensor.TYPE_LIGHT -> v >= 0f
          Sensor.TYPE_PRESSURE -> v > 300f
          else -> e.values.take(3).all { it.isFinite() } && (v > 0f || (hi[t]!! - lo[t]!!) > spec.threshold)
        }
        if (ok[t] != true && alive) { ok[t] = true; saveResult() }
        val now = SystemClock.uptimeMillis()
        if (now - (lastUi[t] ?: 0) > 150) {  // keep the UI light: about 6 updates a second per sensor
          lastUi[t] = now
          values[t] = e.values.take(3).joinToString("  ") { String.format(Locale.US, "%.1f", it) }
        }
      }
      override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }
    present.forEach { sm.registerListener(l, it.second, SensorManager.SENSOR_DELAY_UI) }
    onDispose { sm.unregisterListener(l); if (ok.isNotEmpty()) saveResult() }
  }

  Card {
    ResultRow(CheckId.SENSORS)
    present.forEach { (spec, _) ->
      Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(spec.name, color = if (ok[spec.type] == true) Palette.Green else Palette.Text, fontSize = 14.sp, modifier = Modifier.weight(0.9f))
        Text(values[spec.type] ?: spec.hint, color = Palette.Sub, fontSize = 13.sp, modifier = Modifier.weight(1.4f))
      }
    }
    val missing = sensorSpecs.filter { s -> present.none { it.first.type == s.type } }
    if (missing.isNotEmpty()) Note("Not in this phone: ${missing.joinToString { it.name }}")
  }
}


@Composable
private fun GpsCard() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  var progress by remember { mutableStateOf("") }
  Card {
    ResultRow(CheckId.LOCATION)
    if (busy && progress.isNotEmpty()) Note(progress)
    SoftButton(if (busy) "Searching for satellites…" else "Test GPS", Modifier.fillMaxWidth(), icon = Icons.Rounded.GpsFixed) {
      if (busy) return@SoftButton
      busy = true
      progress = ""
      scope.launch {
        val r = LocationCheck.run(context, 45) { p ->
          progress = "${p.seconds}s: ${p.seen} satellites seen, ${p.used} used" + if (p.fix) ", location found" else ""
        }
        Session.put(r)
        busy = false
      }
    }
    Note("Works best near a window or outside. Needs location turned on.")
  }
}
