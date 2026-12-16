package com.macwap.phonecheck.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.macwap.phonecheck.Screen
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.report.EasySummary
import com.macwap.phonecheck.report.Report

private data class Section(val screen: Screen, val title: String, val hint: String, val icon: ImageVector, val tint: Color, val ids: List<CheckId>)

private val sections = listOf(
  Section(Screen.IDENTITY, "Identity and security", "Official device, root, IMEI, clone, locks", Icons.Rounded.VerifiedUser, Tint.Identity,
    listOf(CheckId.IDENTITY, CheckId.SOFTWARE, CheckId.IMEI, CheckId.HARDWARE, CheckId.SETTINGS)),
  Section(Screen.DISPLAY, "Display", "Original screen, touch, pixels, fingerprint", Icons.Rounded.Smartphone, Tint.Display,
    listOf(CheckId.SCREEN, CheckId.TOUCH, CheckId.MULTITOUCH, CheckId.COLORS, CheckId.FINGERPRINT)),
  Section(Screen.BATTERY, "Battery", "Health, copy battery, load test, charging", Icons.Rounded.BatteryChargingFull, Tint.Battery,
    listOf(CheckId.BATTERY, CheckId.LOAD, CheckId.CHARGING)),
  Section(Screen.SOUND, "Sound", "Speaker, earpiece, mic, headphones L/R", Icons.AutoMirrored.Rounded.VolumeUp, Tint.Sound,
    listOf(CheckId.SPEAKER, CheckId.EARPIECE, CheckId.MIC, CheckId.HEADPHONE_LEFT, CheckId.HEADPHONE_RIGHT, CheckId.HEADSET_MIC)),
  Section(Screen.MORE, "Camera and more", "Cameras, flash, vibration, buttons, sensors, SIM, GPS", Icons.Rounded.CameraAlt, Tint.Camera,
    listOf(CheckId.CAMERA_BACK, CheckId.CAMERA_FRONT, CheckId.FLASH, CheckId.VIBRATION, CheckId.BUTTONS, CheckId.SENSORS, CheckId.CONNECTIVITY, CheckId.LOCATION)),
)

@Composable
fun HomeScreen(go: (Screen) -> Unit) {
  val context = LocalContext.current
  val ref = remember { AppState.db(context).forThisPhone() }
  val items = Report.items()
  var showSteps by remember { mutableStateOf(true) }

  // Start the quick check by itself the first time the app opens.
  LaunchedEffect(Unit) { if (!QuickCheck.startedOnce) QuickCheck.start(context) }

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding()) {
    item(key = "head") {
      Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text("AI Phone Checkup", style = androidx.compose.material3.MaterialTheme.typography.headlineLarge)
          Text("${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
            color = Palette.Sub, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
          Text(
            if (ref != null) "Reference: ${ref.name}${if (ref.verified) " (shop verified)" else " (example, not verified)"}"
            else "No reference for this model yet",
            color = if (ref?.verified == true) Palette.Green else Palette.Sub, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp),
          )
        }
      }
    }

    item(key = "overall") {
      Card {
        val easy = EasySummary.make(items)
        Row(verticalAlignment = Alignment.CenterVertically) {
          ProgressRing(
            if (QuickCheck.running) QuickCheck.fraction else items.size / CheckId.entries.size.toFloat(),
            if (items.isEmpty() || QuickCheck.running) Palette.Blue else Session.overall().color(),
          )
          Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(if (items.isEmpty()) "Ready to check" else easy.verdict.label,
              style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
            Text(Report.overallText(items), color = Palette.Sub, fontSize = 14.sp)
            val left = CheckId.entries.size - items.size
            Text(
              if (left == 0) "All ${CheckId.entries.size} tests done" else "${items.size} of ${CheckId.entries.size} tested · $left pending",
              color = Palette.Sub, fontSize = 13.sp,
            )
            if (items.isNotEmpty() && left > 0 && !QuickCheck.running)
              Text("Result so far, final after all tests", color = Palette.Sub, fontSize = 12.sp)
          }
        }
        AnimatedVisibility(QuickCheck.running, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
          QuickCheck.current?.let { NowTesting(it) }
        }
        Spacer(Modifier.height(14.dp))
        val pendingIds = CheckId.entries.count { Session.results[it] == null }
        if (QuickCheck.running) {
          SoftButton("Stop quick check", Modifier.fillMaxWidth(), icon = Icons.Rounded.Stop) { QuickCheck.stop() }
        } else if (QuickCheck.startedOnce && pendingIds > 0) {
          MainButton("Test the rest one by one ($pendingIds)", icon = Icons.Rounded.TouchApp) { Guide.start(); go(Screen.GUIDE) }
          Spacer(Modifier.height(8.dp))
          SoftButton("Run quick check again", Modifier.fillMaxWidth(), icon = Icons.Rounded.Refresh) { QuickCheck.start(context); showSteps = true }
        } else {
          MainButton(if (QuickCheck.startedOnce) "Run quick check again" else "Run quick check", icon = Icons.Rounded.Refresh) {
            QuickCheck.start(context); showSteps = true
          }
        }
        if (QuickCheck.startedOnce) {
          Row(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).clickable { showSteps = !showSteps }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val p = QuickCheck.pendingCount
            Text(
              "Automatic: ${QuickCheck.done - p} of ${QuickCheck.steps.size} done" + if (p > 0) " · $p pending" else "",
              color = Palette.Sub, fontSize = 14.sp, modifier = Modifier.weight(1f),
            )
            Icon(if (showSteps) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null, tint = Palette.Sub)
          }
          AnimatedVisibility(showSteps) {
            Column { QuickCheck.steps.forEach { StepRow(it) } }
          }
        } else Note("Checks official device, security, battery, SIM, sensors, vibration, speaker, mic and GPS by itself. Keep the phone on a table.")
      }
    }

    item(key = "actions") {
      Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ActionTile("Report", Icons.Rounded.QrCode2, Tint.Identity, Modifier.weight(1f)) { go(Screen.REPORT) }
        ActionTile("AI helper", Icons.Rounded.AutoAwesome, Tint.Ai, Modifier.weight(1f)) { go(Screen.AI) }
        ActionTile("One by one", Icons.Rounded.TouchApp, Tint.Other, Modifier.weight(1f)) { if (Guide.queue.isEmpty()) Guide.start(); go(Screen.GUIDE) }
      }
    }

    item(key = "tests") { SectionLabel("Tests") }
    sections.forEach { s -> item(key = s.title) { SectionCard(s) { go(s.screen) } } }

    item(key = "more") { SectionLabel("More") }
    item(key = "links") {
      Card {
        NavLine("Full device details", "Chip, RAM, storage, cameras, network, build", Icons.Rounded.Info, Tint.Identity) { go(Screen.DETAILS) }
        NavLine("Shop reference database", "Save original phones to compare against", Icons.Rounded.Storage, Tint.Display) { go(Screen.REFERENCE) }
        NavLine("New check", "Clear all results for the next phone", Icons.Rounded.Refresh, Tint.Sound, divider = false) {
          QuickCheck.stop(); Session.clear(); Guide.queue.clear()
        }
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}

@Composable
private fun ProgressRing(fraction: Float, color: Color) {
  val p by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(700), label = "ring")
  Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
    Canvas(Modifier.size(68.dp)) {
      val w = 7.dp.toPx()
      drawArc(Palette.CardHigh, 0f, 360f, false, style = Stroke(w))
      drawArc(color, -90f, 360f * p, false, style = Stroke(w, cap = StrokeCap.Round))
    }
    Text("${(p * 100).toInt()}%", fontSize = 15.sp, fontWeight = FontWeight.Bold)
  }
}

/** The big "now testing" panel: pulsing icon, what is happening right now, and a moving bar. */
@Composable
private fun NowTesting(s: QuickStep) {
  val pulse = rememberInfiniteTransition(label = "pulse")
  val scale by pulse.animateFloat(0.9f, 1.08f, infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "scale")
  val glow by pulse.animateFloat(0.15f, 0.4f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "glow")
  val bar by animateFloatAsState(s.progress, tween(400), label = "bar")
  val index = QuickCheck.steps.indexOf(s) + 1
  Column(
    Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(18.dp)).background(Palette.CardHigh).padding(14.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(56.dp).scale(scale).clip(RoundedCornerShape(28.dp)).background(Palette.Blue.copy(alpha = glow)))
        Icon(stepIcon(s.key), null, tint = Palette.Blue, modifier = Modifier.size(28.dp).scale(scale))
      }
      Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Text("Test $index of ${QuickCheck.steps.size}", color = Palette.Sub, fontSize = 12.sp)
        Text(s.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        AnimatedContent(
          targetState = if (s.key == "gps" && s.detail.isNotEmpty()) s.detail else s.working,
          transitionSpec = { (fadeIn(tween(300)) + slideInVertically { it / 2 }) togetherWith fadeOut(tween(200)) },
          label = "line",
        ) { line -> Text(line, color = Palette.Sub, fontSize = 13.sp, maxLines = 2) }
      }
    }
    Box(Modifier.fillMaxWidth().padding(top = 12.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Palette.Line)) {
      Box(Modifier.fillMaxWidth(bar).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Palette.Blue))
    }
  }
}

@Composable
private fun StepRow(s: QuickStep) {
  val alpha by animateFloatAsState(if (s.state == StepState.WAIT) 0.45f else 1f, tween(400), label = "alpha")
  val manual = s.detail == com.macwap.phonecheck.check.Session.MANUAL_OK
  val undo = Modifier.pointerInput(manual) {
    if (manual) detectTapGestures(onDoubleTap = {
      stepIds(s.key).forEach { com.macwap.phonecheck.check.Session.undoApprove(it) }
      s.status = null; s.pending = true; s.detail = "Pending: not confirmed automatically, test it by hand"
    })
  }
  Row(Modifier.fillMaxWidth().alpha(alpha).then(undo).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    IconTile(stepIcon(s.key), s.status?.color() ?: if (s.state == StepState.RUN || s.pending) Palette.Blue else Palette.Sub, 32)
    Column(Modifier.weight(1f).padding(start = 12.dp)) {
      Text(s.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
      AnimatedVisibility(s.state == StepState.DONE && s.detail.isNotEmpty(), enter = fadeIn() + expandVertically()) {
        if (manual) Text("Approved by hand · double tap to undo", color = Palette.Green, fontSize = 12.sp, maxLines = 2)
        else Text(s.detail, color = Palette.Sub, fontSize = 12.sp, maxLines = 2)
      }
    }
    when {
      s.state == StepState.RUN -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Palette.Blue)
      s.pending -> Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Pending", color = Palette.Amber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(8.dp))
        ApproveButton(stepIds(s.key), 28) { s.pending = false; s.status = com.macwap.phonecheck.check.Status.PASS; s.detail = com.macwap.phonecheck.check.Session.MANUAL_OK }
      }
      manual -> Text("Manual OK", color = Palette.Green, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
      s.status != null -> Icon(s.status!!.icon(), null, tint = s.status!!.color(), modifier = Modifier.size(20.dp))
      s.state == StepState.DONE -> Icon(Icons.Rounded.Info, null, tint = Palette.Sub, modifier = Modifier.size(20.dp))
      else -> Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(Palette.Line))
    }
  }
}

@Composable
private fun ActionTile(title: String, icon: ImageVector, tint: Color, modifier: Modifier, onClick: () -> Unit) {
  Column(
    modifier.clip(RoundedCornerShape(20.dp)).background(Palette.Card).clickable(onClick = onClick).padding(vertical = 14.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    IconTile(icon, tint, 44)
    Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
  }
}

@Composable
private fun SectionCard(s: Section, onClick: () -> Unit) {
  val done = s.ids.mapNotNull { Session.results[it] }
  Column(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(22.dp))
      .background(Palette.Card).clickable(onClick = onClick).padding(16.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      IconTile(s.icon, s.tint, 46)
      Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Text(s.title, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
        Text(s.hint, color = Palette.Sub, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
      }
      Text("${done.size}/${s.ids.size}", color = Palette.Sub, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
      Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Palette.Sub)
    }
    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
      s.ids.forEach { id -> Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Session.results[id]?.status?.color() ?: Palette.CardHigh)) }
    }
  }
}

@Composable
fun NavLine(title: String, sub: String, icon: ImageVector, tint: Color, divider: Boolean = true, onClick: () -> Unit) {
  Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically) {
    IconTile(icon, tint, 38)
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
      Text(title, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
      Text(sub, color = Palette.Sub, fontSize = 13.sp)
    }
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Palette.Sub)
  }
  if (divider) Box(Modifier.fillMaxWidth().padding(start = 52.dp).height(1.dp).background(Palette.Line))
}


/** The report lines each quick check step fills. */
fun stepIds(key: String): List<CheckId> = when (key) {
  "identity" -> listOf(CheckId.IDENTITY)
  "software" -> listOf(CheckId.SOFTWARE)
  "hardware" -> listOf(CheckId.HARDWARE)
  "settings" -> listOf(CheckId.SETTINGS)
  "battery" -> listOf(CheckId.BATTERY)
  "network" -> listOf(CheckId.CONNECTIVITY)
  "sensors" -> listOf(CheckId.SENSORS)
  "vibration" -> listOf(CheckId.VIBRATION)
  "speaker" -> listOf(CheckId.SPEAKER, CheckId.MIC)
  "earpiece" -> listOf(CheckId.EARPIECE)
  "gps" -> listOf(CheckId.LOCATION)
  else -> emptyList()
}
