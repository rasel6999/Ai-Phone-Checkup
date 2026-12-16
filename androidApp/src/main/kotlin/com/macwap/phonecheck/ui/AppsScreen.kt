package com.macwap.phonecheck.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Shop
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Info
import com.macwap.phonecheck.tools.AppActions
import kotlinx.coroutines.launch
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

  val scope = rememberCoroutineScope()
  var selecting by remember { mutableStateOf(false) }
  val selected = remember { mutableStateListOf<String>() }
  var openPkg by remember { mutableStateOf<String?>(null) }
  var scanTick by remember { mutableIntStateOf(0) }
  val queue = remember { ArrayDeque<String>() }
  var removed by remember { mutableIntStateOf(0) }
  var queueTotal by remember { mutableIntStateOf(0) }

  // Android asks about each uninstall in turn; when one answer comes back, the next one starts.
  lateinit var uninstallNext: () -> Unit
  val uninstall = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    uninstallNext()
  }
  var lastPkg by remember { mutableStateOf<String?>(null) }
  uninstallNext = {
    lastPkg?.let { if (!AppActions.isInstalled(context, it)) removed++ }
    val next = queue.removeFirstOrNull()
    lastPkg = next
    if (next != null) runCatching { uninstall.launch(AppActions.uninstallIntent(next)) }.onFailure { uninstallNext() }
    else { selected.clear(); selecting = false; openPkg = null; scanTick++ }
  }
  fun startUninstall(pkgs: List<String>) {
    queue.clear(); queue.addAll(pkgs); removed = 0; queueTotal = pkgs.size; lastPkg = null; uninstallNext()
  }

  val pickApk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) scope.launch { AppActions.installApk(context, uri) }
  }
  // A finished install changes the list.
  LaunchedEffect(AppActions.installMessage) { if (AppActions.installMessage == "Installed") scanTick++ }

  LaunchedEffect(scanTick) { apps = withContext(Dispatchers.Default) { AppScan.scan(context) } }
  // Coming back from the Usage access page: check again and load.
  LaunchedEffect(tab) {
    while (tab == 2 && !usageAllowed) { kotlinx.coroutines.delay(1000); usageAllowed = Usage.allowed(context) }
  }
  LaunchedEffect(usageAllowed, tab) {
    if (tab == 2 && usageAllowed && usage == null) usage = withContext(Dispatchers.Default) { Usage.today(context) }
  }

  val outside = apps?.filter { !it.trusted }.orEmpty()
  val shown = when (tab) { 0 -> outside; else -> apps.orEmpty() }

  Box(Modifier.fillMaxSize().systemBarsPadding()) {
  LazyColumn(Modifier.fillMaxSize()) {
    item { ScreenTitle("Apps", "Where apps came from and what they can do", back) }
    item {
      Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Not from store (${outside.size})", tab == 0, Modifier.weight(1f)) { tab = 0 }
        Chip("All (${apps?.size ?: 0})", tab == 1, Modifier.weight(1f)) { tab = 1 }
        Chip("Used today", tab == 2, Modifier.weight(1f)) { tab = 2 }
      }
    }
    if (tab < 2) {
      if (apps == null) item { Loading("Scanning installed apps…") }
      else {
        item {
          Card {
            val danger = apps!!.count { it.risk == AppScan.Risk.DANGER }
            val caution = apps!!.count { it.risk == AppScan.Risk.CAUTION }
            Text(
              when {
                outside.isEmpty() -> "Every installed app came from a trusted store or the phone maker"
                else -> "${outside.size} apps from outside a trusted store"
              },
              fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
              color = if (danger > 0) Palette.Red else if (caution > 0) Palette.Amber else Palette.Green,
            )
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
              Legend(Palette.Red, "$danger risky")
              Legend(Palette.Amber, "$caution check")
              Legend(Palette.Green, "${apps!!.size - danger - caution} safe")
            }
            Note("Red: from outside a store and can read SMS, notifications or the screen, or control the phone. Yellow: from outside a store. Green: Play Store, Galaxy Store or the phone maker. Tap an app for actions, hold to select several.")
            ButtonRow {
              SoftButton(if (selecting) "Cancel select" else "Select", Modifier.weight(1f), icon = Icons.Rounded.CheckCircle) {
                selecting = !selecting; selected.clear()
              }
              SoftButton("Install APK", Modifier.weight(1f), icon = Icons.Rounded.InstallMobile) {
                if (AppActions.canInstall(context)) pickApk.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
                else { AppActions.installMessage = "Allow AI Phone Checkup to install apps, then tap Install APK again"; AppActions.openInstallPermission(context) }
              }
            }
            SoftButton("Open Play Store", Modifier.fillMaxWidth().padding(top = 10.dp), icon = Icons.Rounded.Shop) { AppActions.openPlayStore(context) }
            AppActions.installMessage?.let {
              Text(it, fontSize = 13.sp, color = if (it == "Installed") Palette.Green else if (it.startsWith("Install failed") || it.startsWith("Could not")) Palette.Red else Palette.Sub,
                modifier = Modifier.padding(top = 8.dp))
            }
            if (queueTotal > 0 && queue.isEmpty() && lastPkg == null)
              Text("Uninstalled $removed of $queueTotal", fontSize = 13.sp, color = Palette.Sub, modifier = Modifier.padding(top = 6.dp))
          }
        }
        items(shown, key = { it.pkg }) { a ->
          AppRow(
            a, selecting, a.pkg in selected, open = openPkg == a.pkg,
            onTap = {
              if (selecting) { if (a.pkg in selected) selected.remove(a.pkg) else selected.add(a.pkg) }
              else openPkg = if (openPkg == a.pkg) null else a.pkg
            },
            onHold = { selecting = true; if (a.pkg !in selected) selected.add(a.pkg) },
            onUninstall = { startUninstall(listOf(a.pkg)) },
          )
        }
        if (selecting) item { Spacer(Modifier.height(80.dp)) }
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
  if (selecting && tab < 2) {
    Row(
      Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Palette.Bg).padding(16.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      SoftButton(if (selected.size == shown.size && shown.isNotEmpty()) "Clear all" else "Select all", Modifier.weight(1f)) {
        if (selected.size == shown.size) selected.clear() else { selected.clear(); selected.addAll(shown.map { it.pkg }) }
      }
      MainButton("Uninstall (${selected.size})", Modifier.weight(1f), enabled = selected.isNotEmpty(), icon = Icons.Rounded.Delete) {
        startUninstall(selected.toList())
      }
    }
  }
  }
}

@Composable
private fun Legend(c: androidx.compose.ui.graphics.Color, text: String) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(c))
    Text(text, fontSize = 13.sp, color = Palette.Sub, modifier = Modifier.padding(start = 6.dp))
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(
  a: AppScan.App, selecting: Boolean, checked: Boolean, open: Boolean,
  onTap: () -> Unit, onHold: () -> Unit, onUninstall: () -> Unit,
) {
  val context = LocalContext.current
  val color = when (a.risk) { AppScan.Risk.DANGER -> Palette.Red; AppScan.Risk.CAUTION -> Palette.Amber; AppScan.Risk.SAFE -> Palette.Green }
  Column(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp))
      .background(if (checked) Palette.CardHigh else Palette.Card)
      .combinedClickable(onLongClick = onHold, onClick = onTap).padding(12.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (selecting) {
        Icon(if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
          tint = if (checked) Palette.Blue else Palette.Sub, modifier = Modifier.size(24.dp))
        Spacer(Modifier.size(10.dp))
      }
      AppIcon(a.pkg)
      Column(Modifier.weight(1f).padding(start = 12.dp)) {
        Text(a.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Text(a.source, color = color, fontSize = 12.sp)
        a.flags.forEach { Text("• $it", color = Palette.Sub, fontSize = 12.sp) }
      }
      Icon(
        when (a.risk) { AppScan.Risk.DANGER -> Icons.Rounded.Error; AppScan.Risk.CAUTION -> Icons.Rounded.Warning; AppScan.Risk.SAFE -> Icons.Rounded.VerifiedUser },
        null, tint = color, modifier = Modifier.size(20.dp),
      )
    }
    if (open && !selecting) {
      Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SoftButton(if (a.system) "Remove updates" else "Uninstall", Modifier.weight(1f), icon = Icons.Rounded.Delete) { onUninstall() }
        SoftButton(if (a.galaxy) "Galaxy Store" else "Play Store", Modifier.weight(1f), icon = Icons.Rounded.Shop) {
          AppActions.openInStore(context, a.pkg, a.galaxy)
        }
      }
      SoftButton("App info", Modifier.fillMaxWidth().padding(top = 8.dp), icon = Icons.Rounded.Info) { AppActions.openAppInfo(context, a.pkg) }
    }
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
