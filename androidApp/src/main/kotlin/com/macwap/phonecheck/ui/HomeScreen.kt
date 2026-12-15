package com.macwap.phonecheck.ui

import android.os.Build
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.macwap.phonecheck.Screen
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.check.Status
import com.macwap.phonecheck.report.Report
import kotlinx.coroutines.launch

private data class Section(val screen: Screen, val title: String, val hint: String, val ids: List<CheckId>)

private val sections = listOf(
  Section(Screen.IDENTITY, "Identity", "Official device, root, IMEI, clone check",
    listOf(CheckId.IDENTITY, CheckId.SOFTWARE, CheckId.IMEI, CheckId.HARDWARE)),
  Section(Screen.DISPLAY, "Display", "Original screen, touch, pixels, fingerprint",
    listOf(CheckId.SCREEN, CheckId.TOUCH, CheckId.MULTITOUCH, CheckId.COLORS, CheckId.FINGERPRINT)),
  Section(Screen.BATTERY, "Battery", "Health, copy battery, load test, charging",
    listOf(CheckId.BATTERY, CheckId.LOAD, CheckId.CHARGING)),
  Section(Screen.SOUND, "Sound", "Speaker, earpiece, mic, headphones left and right",
    listOf(CheckId.SPEAKER, CheckId.EARPIECE, CheckId.MIC, CheckId.HEADPHONE_LEFT, CheckId.HEADPHONE_RIGHT, CheckId.HEADSET_MIC)),
  Section(Screen.MORE, "Camera and more", "Cameras, flash, vibration, buttons, sensors, SIM",
    listOf(CheckId.CAMERA_BACK, CheckId.CAMERA_FRONT, CheckId.FLASH, CheckId.VIBRATION, CheckId.BUTTONS, CheckId.SENSORS, CheckId.CONNECTIVITY)),
)

@Composable
fun HomeScreen(go: (Screen) -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var running by remember { mutableStateOf(false) }
  val ref = remember { AppState.db(context).forThisPhone() }
  val items = Report.items()

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding()) {
    item {
      Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp)) {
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
    item {
      Card {
        val overall = if (items.isEmpty()) null else Session.overall()
        Row(verticalAlignment = Alignment.CenterVertically) {
          StatusDot(overall, 14)
          Text(Report.overallText(items), style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 10.dp).weight(1f))
        }
        Text("${items.size} of ${CheckId.entries.size} tests done", color = Palette.Sub, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(12.dp))
        MainButton(if (running) "Checking…" else "Run automatic checks", busy = running) {
          running = true
          scope.launch { runCatching { runAutoChecks(context) }; running = false }
        }
        Note("Checks official device, root, clone hardware, battery and SIM in a few seconds. Then do the tests below one by one.")
      }
    }
    item { SectionLabel("Tests") }
    sections.forEach { s ->
      item(key = s.title) { SectionCard(s) { go(s.screen) } }
    }
    item { SectionLabel("Results") }
    item {
      Card {
        NavLine("Report and QR code", "Share the result with the buyer") { go(Screen.REPORT) }
        NavLine("AI helper", "Plain explanation, price estimate, photo damage check") { go(Screen.AI) }
        NavLine("Full device details", "Chip, RAM, storage, cameras, network, build") { go(Screen.DETAILS) }
        NavLine("Shop reference database", "Save original phones to compare against") { go(Screen.REFERENCE) }
        NavLine("New check", "Clear all results for the next phone", divider = false) { Session.clear() }
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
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
      Column(Modifier.weight(1f)) {
        Text(s.title, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
        Text(s.hint, color = Palette.Sub, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
      }
      Text("${done.size}/${s.ids.size}", color = Palette.Sub, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
      Text("  ›", color = Palette.Sub, fontSize = 20.sp)
    }
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      s.ids.forEach { id -> Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Session.results[id]?.status?.color() ?: Palette.CardHigh)) }
    }
  }
}

@Composable
fun NavLine(title: String, sub: String, divider: Boolean = true, onClick: () -> Unit) {
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(title, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
        Text(sub, color = Palette.Sub, fontSize = 13.sp)
      }
      Text("›", color = Palette.Sub, fontSize = 20.sp)
    }
  }
  if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Line))
}

