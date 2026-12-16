package com.macwap.phonecheck.ui

import android.content.Context
import android.content.Intent
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette as PaletteIcon
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.macwap.phonecheck.Screen
import com.macwap.phonecheck.tools.Booster
import com.macwap.phonecheck.tools.SpeakerCleaner
import com.macwap.phonecheck.tools.StorageHealth
import com.macwap.phonecheck.tools.Usage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun ToolsScreen(go: (Screen) -> Unit) {
  LazyColumn(Modifier.fillMaxSize().systemBarsPadding()) {
    item { ScreenTitle("Tools", "Clean, speed up and look inside the phone") }
    item { RamCard() }
    item { SpeakerCard() }
    item { StorageCard() }
    item { SectionLabel("Apps") }
    item {
      Card {
        NavLine("App scanner", "Apps not from Play Store, and apps with strong powers", Icons.Rounded.Security, Tint.Identity) {
          AppsTab.tab = 0; go(Screen.APPS)
        }
        NavLine("Apps used today", "Which apps ran and for how long", Icons.Rounded.Timer, Tint.Sound) {
          AppsTab.tab = 2; go(Screen.APPS)
        }
        val ctx = LocalContext.current
        NavLine("Battery use by app", "Opens the phone's own battery page", Icons.Rounded.BatteryChargingFull, Tint.Battery, divider = false) {
          openFirst(ctx, Intent(Intent.ACTION_POWER_USAGE_SUMMARY), Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        }
      }
    }
    item { SectionLabel("Screen") }
    item {
      Card {
        NavLine("Dead pixel fixer", "Flashes colours fast to wake up stuck pixels", Icons.Rounded.PaletteIcon, Tint.Display, divider = false) {
          go(Screen.PIXEL_FIX)
        }
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}

object AppsTab { var tab = 0 }

fun openFirst(c: Context, vararg intents: Intent) {
  for (i in intents) if (runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
}

@Composable
fun Bar(fraction: Float, color: Color, height: Int = 10) {
  val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(600), label = "bar")
  Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(height.dp)).background(Palette.Line)) {
    Box(Modifier.fillMaxWidth(f).height(height.dp).clip(RoundedCornerShape(height.dp)).background(color))
  }
}

@Composable
private fun ToolHeader(title: String, sub: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    IconTile(icon, tint, 44)
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
      Text(title, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
      Text(sub, color = Palette.Sub, fontSize = 13.sp)
    }
  }
}

@Composable
private fun RamCard() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var mem by remember { mutableStateOf(Booster.mem(context)) }
  var busy by remember { mutableStateOf(false) }
  var result by remember { mutableStateOf("") }
  LaunchedEffect(Unit) { while (true) { delay(2000); if (!busy) mem = withContext(Dispatchers.Default) { Booster.mem(context) } } }
  Card {
    ToolHeader("RAM booster", "Closes apps waiting in the background", Icons.Rounded.Memory, Tint.Identity)
    Spacer(Modifier.height(14.dp))
    Row {
      Text(String.format(Locale.US, "%.1f GB used of %.1f GB", mem.usedMb / 1024.0, mem.totalMb / 1024.0), fontSize = 15.sp, modifier = Modifier.weight(1f))
      Text("${(mem.usedFraction * 100).toInt()}%", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
    Spacer(Modifier.height(8.dp))
    Bar(mem.usedFraction, if (mem.usedFraction > 0.85f) Palette.Amber else Palette.Blue)
    if (mem.low) Text("Memory is low right now", color = Palette.Amber, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    Spacer(Modifier.height(14.dp))
    MainButton(if (busy) "Closing background apps…" else "Free RAM", busy = busy, icon = Icons.Rounded.Bolt) {
      busy = true; result = ""
      scope.launch {
        val r = Booster.boost(context)
        mem = r.after; busy = false
        result = if (r.freedMb > 0) "Freed ${r.freedMb} MB by closing background apps" else "Already clean: nothing more could be freed"
      }
    }
    AnimatedVisibility(result.isNotEmpty()) { Text(result, color = Palette.Green, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp)) }
    Spacer(Modifier.height(8.dp))
    SoftButton("See RAM per app", Modifier.fillMaxWidth(), icon = Icons.Rounded.List) { Usage.openRunningServices(context) }
    Note("Android doesn't let apps see other apps' memory, so this opens the phone's own Running services page. It needs Developer options turned on.")
  }
}

@Composable
private fun SpeakerCard() {
  val context = LocalContext.current
  Card {
    ToolHeader("Speaker water cleaner", "A loud low tone shakes water out of the grille", Icons.AutoMirrored.Rounded.VolumeUp, Tint.Sound)
    Spacer(Modifier.height(12.dp))
    if (SpeakerCleaner.running) {
      Text(SpeakerCleaner.phase, fontSize = 14.sp)
      Spacer(Modifier.height(8.dp))
      Bar(SpeakerCleaner.progress, Palette.Blue)
      Text("${(SpeakerCleaner.SECONDS * (1 - SpeakerCleaner.progress)).toInt()} s left", color = Palette.Sub, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
      Spacer(Modifier.height(10.dp))
      SoftButton("Stop", Modifier.fillMaxWidth(), icon = Icons.Rounded.Stop) { SpeakerCleaner.stop() }
    } else {
      ButtonRow {
        MainButton("Loudspeaker", Modifier.weight(1f), icon = Icons.AutoMirrored.Rounded.VolumeUp) { SpeakerCleaner.start(context, earpiece = false) }
        SoftButton("Earpiece", Modifier.weight(1f), icon = Icons.Rounded.Hearing) { SpeakerCleaner.start(context, earpiece = true) }
      }
    }
    Note("Hold the phone with the speaker facing down. Runs ${SpeakerCleaner.SECONDS} seconds at full volume. Run it 2 or 3 times if sound is still muffled.")
  }
}

@Composable
private fun StorageCard() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var st by remember { mutableStateOf(Booster.storage(context)) }
  var testing by remember { mutableStateOf(false) }
  var prog by remember { mutableStateOf(0f) }
  var line by remember { mutableStateOf("") }
  var res by remember { mutableStateOf<StorageHealth.Result?>(null) }
  var job by remember { mutableStateOf<Job?>(null) }
  val used = st.totalGb - st.freeGb
  Card {
    ToolHeader("Storage", "Space, health and speed", Icons.Rounded.Storage, Tint.Display)
    Spacer(Modifier.height(14.dp))
    Row {
      Text(String.format(Locale.US, "%.0f GB used of %.0f GB", used, st.totalGb), fontSize = 15.sp, modifier = Modifier.weight(1f))
      Text(String.format(Locale.US, "%.0f GB free", st.freeGb), color = Palette.Sub, fontSize = 14.sp)
    }
    Spacer(Modifier.height(8.dp))
    Bar((used / st.totalGb).toFloat(), if (st.freeGb < st.totalGb * 0.1) Palette.Amber else Palette.Blue)
    Spacer(Modifier.height(14.dp))
    if (testing) {
      Text(line, fontSize = 14.sp)
      Spacer(Modifier.height(8.dp))
      Bar(prog, Palette.Green)
      Spacer(Modifier.height(10.dp))
      SoftButton("Stop test", Modifier.fillMaxWidth(), icon = Icons.Rounded.Stop) { job?.cancel(); testing = false }
    } else {
      MainButton("Test storage health", icon = Icons.Rounded.Speed, enabled = st.freeGb > 1.0) {
        testing = true; res = null; prog = 0f
        job = scope.launch {
          res = runCatching {
            StorageHealth.run(context) { p, l -> prog = p; line = l }
          }.getOrNull()
          testing = false
        }
      }
    }
    res?.let { r ->
      Column(Modifier.padding(top = 10.dp)) {
        Text(r.verdict, color = if (r.dataOk && r.writeMBs >= 15 && r.readMBs >= 40) Palette.Green else Palette.Amber,
          fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        InfoRow("Write speed", String.format(Locale.US, "%.0f MB/s", r.writeMBs))
        InfoRow("Read speed", String.format(Locale.US, "%.0f MB/s", r.readMBs))
        InfoRow("Data check", if (r.dataOk) "${r.sizeMb} MB written and read back exactly" else "Data came back different")
        InfoRow("Chip wear", r.wear ?: "Not readable on this phone without root")
      }
    }
    Spacer(Modifier.height(8.dp))
    ButtonRow {
      SoftButton(String.format(Locale.US, "Clear app cache (%.0f MB)", st.cacheMb), Modifier.weight(1f), icon = Icons.Rounded.Delete) {
        scope.launch { withContext(Dispatchers.IO) { Booster.clearOwnCache(context) }; st = Booster.storage(context) }
      }
    }
    Spacer(Modifier.height(8.dp))
    SoftButton("Open phone storage cleaner", Modifier.fillMaxWidth(), icon = Icons.Rounded.Storage) {
      openFirst(context, Intent(StorageManager.ACTION_MANAGE_STORAGE), Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
    }
    Note("UFS phones usually write above 100 MB/s and read above 300 MB/s. Older eMMC phones are slower.")
  }
}
