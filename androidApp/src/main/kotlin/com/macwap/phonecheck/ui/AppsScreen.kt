package com.macwap.phonecheck.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.macwap.phonecheck.tools.AppScan
import com.macwap.phonecheck.tools.Usage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private val iconCache = HashMap<String, ImageBitmap?>()

@Composable
fun AppsScreen(back: () -> Unit) {
  val context = LocalContext.current
  var tab by remember { mutableIntStateOf(AppsTab.tab) }
  var apps by remember { mutableStateOf<List<AppScan.App>?>(null) }
  var usage by remember { mutableStateOf<List<Usage.Row>?>(null) }
  var usageAllowed by remember { mutableStateOf(Usage.allowed(context)) }

  LaunchedEffect(Unit) { apps = withContext(Dispatchers.Default) { AppScan.scan(context) } }
  // Coming back from the Usage access page: check again and load.
  LaunchedEffect(tab) {
    while (tab == 2 && !usageAllowed) { kotlinx.coroutines.delay(1000); usageAllowed = Usage.allowed(context) }
  }
  LaunchedEffect(usageAllowed, tab) {
    if (tab == 2 && usageAllowed && usage == null) usage = withContext(Dispatchers.Default) { Usage.today(context) }
  }

  val outside = apps?.filter { !it.trusted }.orEmpty()
  val shown = when (tab) { 0 -> outside; else -> apps.orEmpty() }

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding()) {
    item { ScreenTitle("Apps", "Where apps came from and what they can do", back) }
    item {
      Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Not from Play (${outside.size})", tab == 0, Modifier.weight(1f)) { tab = 0 }
        Chip("All (${apps?.size ?: 0})", tab == 1, Modifier.weight(1f)) { tab = 1 }
        Chip("Used today", tab == 2, Modifier.weight(1f)) { tab = 2 }
      }
    }
    if (tab < 2) {
      if (apps == null) item { Loading("Scanning installed apps…") }
      else {
        item {
          Card {
            val risky = apps!!.count { it.flags.isNotEmpty() && !it.trusted }
            Text(
              when {
                outside.isEmpty() -> "Every installed app came from a trusted store"
                risky > 0 -> "${outside.size} apps from outside the Play Store, $risky of them with strong powers"
                else -> "${outside.size} apps from outside the Play Store"
              },
              fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
              color = if (risky > 0) Palette.Amber else if (outside.isEmpty()) Palette.Green else Palette.Text,
            )
            Note("Apps from files or unknown sources are not always bad, but spy and fake apps come this way. Tap an app to open its settings and uninstall it.")
          }
        }
        items(shown, key = { it.pkg }) { a -> AppRow(a) }
      }
    } else {
      if (!usageAllowed) item {
        Card {
          Text("Turn on Usage access for AI Phone Checkup", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
          Note("Android shows which apps ran only after you allow it once in Settings. Find AI Phone Checkup in the list, turn it on and come back.")
          Spacer(Modifier.height(8.dp))
          MainButton("Open Usage access", icon = Icons.Rounded.Settings) { Usage.openSettings(context) }
        }
      } else if (usage == null) item { Loading("Reading today's app use…") }
      else {
        item { Card { Text("${usage!!.size} apps used today. Screen time is how long each was open on screen.", color = Palette.Sub, fontSize = 14.sp) } }
        items(usage!!, key = { it.pkg }) { u -> UsageRow(u) }
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}

@Composable
private fun Chip(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
  Box(
    modifier.clip(RoundedCornerShape(20.dp)).background(if (on) Palette.Blue else Palette.Card).clickable(onClick = onClick).padding(vertical = 10.dp),
    contentAlignment = Alignment.Center,
  ) { Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (on) androidx.compose.ui.graphics.Color.White else Palette.Text, maxLines = 1) }
}

@Composable
private fun Loading(text: String) {
  Row(Modifier.fillMaxWidth().padding(24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Palette.Blue)
    Text(text, color = Palette.Sub, modifier = Modifier.padding(start = 12.dp))
  }
}

@Composable
private fun AppIcon(pkg: String) {
  val context = LocalContext.current
  val img by produceState(iconCache[pkg], pkg) {
    if (!iconCache.containsKey(pkg)) {
      value = withContext(Dispatchers.IO) {
        runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
      }
      iconCache[pkg] = value
    }
  }
  Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Palette.CardHigh)) {
    img?.let { Image(it, null, Modifier.fillMaxSize()) }
  }
}

private fun openAppInfo(c: android.content.Context, pkg: String) {
  runCatching { c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
private fun AppRow(a: AppScan.App) {
  val context = LocalContext.current
  Row(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Palette.Card)
      .clickable { openAppInfo(context, a.pkg) }.padding(12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    AppIcon(a.pkg)
    Column(Modifier.weight(1f).padding(start = 12.dp)) {
      Text(a.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
      Text(a.source, color = if (a.trusted) Palette.Sub else Palette.Amber, fontSize = 12.sp)
      a.flags.forEach { Text("• $it", color = Palette.Sub, fontSize = 12.sp) }
    }
    if (!a.trusted && a.flags.isNotEmpty()) Icon(Icons.Rounded.Warning, null, tint = Palette.Amber, modifier = Modifier.size(20.dp))
  }
}

@Composable
private fun UsageRow(u: Usage.Row) {
  val context = LocalContext.current
  Row(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(Palette.Card)
      .clickable { openAppInfo(context, u.pkg) }.padding(12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    AppIcon(u.pkg)
    Column(Modifier.weight(1f).padding(start = 12.dp)) {
      Text(u.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
      Text("Last used " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(u.lastUsed)), color = Palette.Sub, fontSize = 12.sp)
    }
    Text(if (u.foregroundMin >= 60) "${u.foregroundMin / 60} h ${u.foregroundMin % 60} m" else "${u.foregroundMin} m",
      fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
  }
}
