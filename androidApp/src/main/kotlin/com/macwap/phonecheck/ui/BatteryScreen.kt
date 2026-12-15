package com.macwap.phonecheck.ui

import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.macwap.phonecheck.MainActivity
import com.macwap.phonecheck.check.BatteryProbe
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.LoadSample
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.check.Status
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun BatteryScreen(activity: MainActivity, back: () -> Unit) {
  val context = LocalContext.current
  val ref = remember { AppState.db(context).forThisPhone() }
  val design = remember { BatteryProbe.designMah(context, ref) }
  var snap by remember { mutableStateOf(BatteryProbe.snapshot(context)) }
  val scope = rememberCoroutineScope()

  // Live reading every 2 s; also watches for the charger for the port test.
  LaunchedEffect(Unit) {
    if (Session.results[CheckId.BATTERY] == null) Session.put(BatteryProbe.healthCheck(snap, design))
    while (isActive) {
      delay(2000)
      val s = BatteryProbe.snapshot(context)
      snap = s
      if (s.plugged != 0 && s.status == BatteryManager.BATTERY_STATUS_CHARGING && Session.results[CheckId.CHARGING]?.status != Status.PASS) {
        val ma = s.currentMa?.let(::abs)
        val slow = ma != null && ma < 300 && s.plugged == BatteryManager.BATTERY_PLUGGED_AC && s.levelPct < 90
        Session.put(
          CheckId.CHARGING, if (slow) Status.WARN else Status.PASS,
          if (slow) "Charges slowly: $ma mA on a wall charger (check port, cable, charger)"
          else "Charging works (${s.pluggedText}${ma?.let { ", $it mA" } ?: ""})",
        )
      }
    }
  }

  // Load test state.
  val samples = remember { mutableStateListOf<LoadSample>() }
  var job by remember { mutableStateOf<Job?>(null) }
  var minutes by remember { mutableIntStateOf(2) }
  val running = job?.isActive == true

  DisposableEffect(Unit) { onDispose { job?.cancel(); activity.keepScreenOn(false) } }

  fun startLoad() {
    samples.clear()
    val busy = AtomicBoolean(true)
    job = scope.launch {
      activity.keepScreenOn(true)
      val threads = (1..Runtime.getRuntime().availableProcessors()).map {
        Thread {
          var x = 1.0
          while (busy.get()) { x = sin(x) + 1.0001 }
        }.apply { priority = Thread.MIN_PRIORITY; start() }
      }
      try {
        val total = minutes * 60
        for (t in 0..total) {
          val s = BatteryProbe.snapshot(context)
          samples += LoadSample(t, s.currentMa, s.voltageMv, s.levelPct, s.tempC)
          delay(1000)
        }
        Session.put(BatteryProbe.loadVerdict(samples.toList(), design?.first))
      } finally {
        busy.set(false)
        activity.keepScreenOn(false)
        job = null
      }
    }
  }

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding()) {
    item { ScreenTitle("Battery", "Health, copy battery, charging", back) }
    item {
      Card {
        InfoRow("Level", "${snap.levelPct}%  (${snap.pluggedText})")
        InfoRow("Voltage", "${snap.voltageMv} mV")
        InfoRow("Current", snap.currentMa?.let { "$it mA" } ?: "not reported")
        InfoRow("Temperature", "${snap.tempC} °C")
        InfoRow("Charge now", snap.chargeMah?.let { "$it mAh" } ?: "not reported")
        InfoRow("Estimated full", snap.estimatedFullMah?.let { "$it mAh" } ?: "-")
        InfoRow("Design", design?.let { "${it.first} mAh (${it.second})" } ?: "unknown")
        InfoRow("Cycles", snap.cycleCount?.toString() ?: "not reported")
        InfoRow("Health (Android)", snap.healthText)
        InfoRow("Type", snap.technology)
        ResultRow(CheckId.BATTERY)
        SoftButton("Check again", Modifier.fillMaxWidth()) { Session.put(BatteryProbe.healthCheck(BatteryProbe.snapshot(context), design)) }
      }
    }
    item { SectionLabel("Load test") }
    item {
      Card {
        Text("Unplug the charger. The phone works hard for a few minutes while the app watches voltage and level. Weak or copy batteries sag fast.",
          style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
        if (!running) {
          ButtonRow {
            listOf(1, 2, 3).forEach { m -> SoftButton(if (m == minutes) "• $m min" else "$m min", Modifier.weight(1f)) { minutes = m } }
          }
          Spacer(Modifier.height(10.dp))
          MainButton("Start load test", enabled = snap.plugged == 0) { startLoad() }
          if (snap.plugged != 0) Note("Unplug the charger first.")
        } else {
          val done = samples.size.toFloat() / (minutes * 60 + 1)
          LinearProgressIndicator(progress = { done }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
          samples.lastOrNull()?.let { s ->
            Text("${s.tSec}s · ${s.voltageMv} mV · ${s.currentMa?.let { "${abs(it)} mA" } ?: "-"} · ${s.levelPct}% · ${s.tempC} °C",
              color = Palette.Sub, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
          }
          Spacer(Modifier.height(10.dp))
          SoftButton("Stop", Modifier.fillMaxWidth()) { job?.cancel(); Session.put(BatteryProbe.loadVerdict(samples.toList(), design?.first)) }
        }
        if (samples.size > 2) VoltageChart(samples)
        ResultRow(CheckId.LOAD)
      }
    }
    item { SectionLabel("Charging port") }
    item {
      Card {
        Text("Plug in a charger. The result appears by itself when charging starts.", style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
        ResultRow(CheckId.CHARGING)
        Row { Note("Wiggle the cable gently: if charging stops and starts, the port is loose.") }
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}

@Composable
private fun VoltageChart(samples: List<LoadSample>) {
  Canvas(Modifier.fillMaxWidth().height(120.dp).padding(top = 12.dp)) {
    val vs = samples.map { it.voltageMv }
    val lo = vs.min() - 20; val hi = vs.max() + 20
    val span = (hi - lo).coerceAtLeast(1)
    val path = Path()
    samples.forEachIndexed { i, s ->
      val x = size.width * i / (samples.size - 1).coerceAtLeast(1)
      val y = size.height * (1f - (s.voltageMv - lo).toFloat() / span)
      if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawLine(Palette.Line, Offset(0f, size.height), Offset(size.width, size.height), 2f)
    drawPath(path, Palette.Blue, style = Stroke(4f))
  }
}
