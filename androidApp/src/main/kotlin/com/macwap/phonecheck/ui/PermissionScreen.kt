package com.macwap.phonecheck.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private class Need(val perms: List<String>, val icon: ImageVector, val tint: Color, val title: String, val why: String)

private val needs = buildList {
  add(Need(listOf(Manifest.permission.RECORD_AUDIO), Icons.Rounded.Mic, Tint.Sound, "Microphone", "Speaker, earpiece, mic and headset tests"))
  add(Need(listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), Icons.Rounded.GpsFixed, Tint.Other, "Location", "GPS test: counts satellites"))
  add(Need(listOf(Manifest.permission.READ_PHONE_STATE), Icons.Rounded.PhoneAndroid, Tint.Identity, "Phone", "SIM and mobile network details"))
  if (Build.VERSION.SDK_INT >= 31)
    add(Need(listOf(Manifest.permission.BLUETOOTH_CONNECT), Icons.Rounded.Bluetooth, Tint.Identity, "Nearby devices", "Bluetooth check"))
  if (Build.VERSION.SDK_INT >= 29)
    add(Need(listOf(Manifest.permission.ACTIVITY_RECOGNITION), Icons.AutoMirrored.Rounded.DirectionsWalk, Tint.Battery, "Physical activity", "Step counter sensor"))
}

fun allPermissions(): Array<String> = needs.flatMap { it.perms }.toTypedArray()

private fun granted(c: Context, p: String) = c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

object Setup {
  fun done(c: Context) = AppState.prefs(c).getBoolean("setup_done", false)
  fun markDone(c: Context) = AppState.prefs(c).edit().putBoolean("setup_done", true).apply()
}

/** First screen: asks for every permission at once, then starts the quick check. */
@Composable
fun PermissionScreen(onDone: () -> Unit) {
  val context = LocalContext.current
  var tick by remember { mutableIntStateOf(0) }
  val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
    tick++
    Setup.markDone(context)
    onDone()
  }

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    item {
      Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 12.dp)) {
        IconTile(stepIcon("ai"), Tint.Ai, 64)
        Spacer(Modifier.height(18.dp))
        Text("AI Phone Checkup", style = androidx.compose.material3.MaterialTheme.typography.headlineLarge)
        Text("Checks a used phone in a few minutes. Allow these once, and most tests run by themselves.",
          color = Palette.Sub, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
      }
    }
    item {
      Card {
        needs.forEachIndexed { i, n ->
          val ok = remember(tick) { n.perms.all { granted(context, it) } }
          Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(n.icon, n.tint, 40)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
              Text(n.title, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
              Text(n.why, color = Palette.Sub, fontSize = 13.sp)
            }
            if (ok) Icon(Icons.Rounded.CheckCircle, "Allowed", tint = Palette.Green, modifier = Modifier.size(22.dp))
          }
        }
      }
    }
    item {
      Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        MainButton("Allow and start", icon = Icons.Rounded.PlayArrow) { ask.launch(allPermissions()) }
        Spacer(Modifier.height(10.dp))
        SoftButton("Skip for now", Modifier.fillMaxWidth()) { Setup.markDone(context); onDone() }
        Note("Nothing leaves the phone unless you share a report or use the AI helper. Keep the phone on a table during the quick check: it plays short tones and vibrates.")
        Spacer(Modifier.width(1.dp))
      }
    }
  }
}
