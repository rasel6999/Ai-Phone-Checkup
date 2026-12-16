package com.macwap.phonecheck.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.macwap.phonecheck.tools.AdbRam
import com.macwap.phonecheck.tools.AdbRam.State
import java.util.Locale

private fun mb(kb: Long): String = if (kb >= 1024 * 1024) String.format(Locale.US, "%.1f GB", kb / 1048576.0) else "${kb / 1024} MB"

@Composable
fun RamAppsScreen(back: () -> Unit) {
  val context = LocalContext.current
  var code by remember { mutableStateOf("") }
  var showSystem by remember { mutableStateOf(false) }
  val notifyAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { AdbRam.startPairing(context) }

  // Already paired: read straight away.
  LaunchedEffect(Unit) { if (AdbRam.supported() && AdbRam.paired(context) && AdbRam.state != State.READY) AdbRam.refresh(context) }

  val busy = AdbRam.state in setOf(State.CONNECTING, State.READING, State.PAIRING)
  val shown = AdbRam.apps.filter { showSystem || !it.system }
  val top = AdbRam.apps.firstOrNull()?.kb ?: 1L

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding()) {
    item { ScreenTitle("RAM per app", "Which apps use the most memory right now", back) }

    if (!AdbRam.supported()) item {
      Card {
        Text("Needs Android 11 or newer", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Note("This phone has no Wireless debugging, so apps can't read other apps' memory here.")
      }
    } else if (!AdbRam.paired(context) && AdbRam.state != State.READY) item {
      Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconTile(Icons.Rounded.Link, Palette.Blue, 40)
          Text("Connect once with Wireless debugging", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp))
        }
        Note("Android only shows other apps' memory to Wireless debugging. The connection stays inside this phone, nothing goes online.")
        Step(1, "Turn on Developer options: Settings > About phone > Software information, tap Build number 7 times.", AdbRam.developerOptionsOn(context))
        Step(2, "Connect to Wi-Fi, then turn on Wireless debugging.", null)
        Step(3, "Tap Start pairing here, then in Wireless debugging tap Pair device with pairing code.", null)
        Step(4, "Type the 6-digit code in the notification, or below.", null)
        ButtonRow {
          SoftButton("Wireless debugging", Modifier.weight(1f), icon = Icons.Rounded.Settings) { AdbRam.openWirelessDebugging(context) }
          MainButton("Start pairing", Modifier.weight(1f), busy = AdbRam.state == State.PAIRING) {
            if (Build.VERSION.SDK_INT >= 33 &&
              context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) notifyAsk.launch(Manifest.permission.POST_NOTIFICATIONS)
            else AdbRam.startPairing(context)
          }
        }
        if (AdbRam.state == State.SEARCHING) Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
          CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Palette.Blue)
          Text("Waiting for the pairing code screen…", color = Palette.Sub, fontSize = 13.sp, modifier = Modifier.padding(start = 10.dp))
        }
        if (AdbRam.state == State.WAIT_CODE || AdbRam.state == State.PAIRING) {
          OutlinedTextField(
            value = code, onValueChange = { v -> code = v.filter { it.isDigit() }.take(6) },
            label = { Text("Pairing code") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
          )
          MainButton("Pair", Modifier.padding(top = 8.dp), enabled = code.length == 6, busy = AdbRam.state == State.PAIRING) { AdbRam.pair(context, code) }
        }
        if (AdbRam.message.isNotEmpty()) Text(AdbRam.message, fontSize = 13.sp,
          color = if (AdbRam.state == State.ERROR) Palette.Red else Palette.Sub, modifier = Modifier.padding(top = 10.dp))
      }
    } else {
      item {
        Card {
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Rounded.Memory, Palette.Blue, 44)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
              Text(if (AdbRam.state == State.READY) "${mb(AdbRam.totalKb)} used by ${AdbRam.apps.size} apps" else "RAM per app",
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
              Text("Memory each app holds right now", color = Palette.Sub, fontSize = 13.sp)
            }
          }
          if (AdbRam.message.isNotEmpty()) Text(AdbRam.message, fontSize = 13.sp,
            color = if (AdbRam.state == State.ERROR) Palette.Red else Palette.Sub, modifier = Modifier.padding(top = 10.dp))
          ButtonRow {
            MainButton("Read again", Modifier.weight(1f), busy = busy, icon = Icons.Rounded.Refresh) { AdbRam.refresh(context) }
            SoftButton(if (showSystem) "Hide system" else "Show system", Modifier.weight(1f)) { showSystem = !showSystem }
          }
          if (AdbRam.state == State.ERROR) {
            SoftButton("Open Wireless debugging", Modifier.fillMaxWidth().padding(top = 10.dp), icon = Icons.Rounded.Settings) { AdbRam.openWirelessDebugging(context) }
            SoftButton("Pair again", Modifier.fillMaxWidth().padding(top = 10.dp), icon = Icons.Rounded.Link) {
              context.getSharedPreferences("adb", 0).edit().putBoolean("paired", false).apply(); AdbRam.cancelPairing(context)
            }
          }
          Note("Stop closes an app now. Apps that are always needed, like messengers, can start again by themselves.")
        }
      }
      items(shown, key = { it.pkg }) { a ->
        Row(
          Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp))
            .background(Palette.Card).padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(a.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
              Text(mb(a.kb), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = when { a.kb > 500 * 1024 -> Palette.Red; a.kb > 250 * 1024 -> Palette.Amber; else -> Palette.Text })
            }
            Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Palette.Line)) {
              Box(Modifier.fillMaxWidth((a.kb.toFloat() / top).coerceIn(0.02f, 1f)).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Palette.Blue))
            }
            Text(if (a.system) "System" + (if (a.processes > 1) " · ${a.processes} processes" else "") else if (a.processes > 1) "${a.processes} processes" else "App",
              color = Palette.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
          }
          if (!a.system) {
            Spacer(Modifier.width(10.dp))
            Box(
              Modifier.size(36.dp).clip(RoundedCornerShape(18.dp)).background(Palette.Red.copy(alpha = 0.15f))
                .clickable { AdbRam.stopApp(context, a.pkg) },
              contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.StopCircle, "Stop", tint = Palette.Red, modifier = Modifier.size(22.dp)) }
          }
        }
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}


@Composable
private fun Step(n: Int, text: String, done: Boolean?) {
  Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
    Box(Modifier.size(24.dp).clip(RoundedCornerShape(12.dp)).background(if (done == true) Palette.Green else Palette.CardHigh), contentAlignment = Alignment.Center) {
      Text("$n", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    Text(text, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp).weight(1f))
  }
}
