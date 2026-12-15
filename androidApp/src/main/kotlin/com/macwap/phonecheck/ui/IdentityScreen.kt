package com.macwap.phonecheck.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.macwap.phonecheck.check.ImeiScan
import java.io.File
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.macwap.phonecheck.check.Attestation
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.DeviceInfo
import com.macwap.phonecheck.check.Imei
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.check.SettingsCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun IdentityScreen(back: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  var imei1 by remember { mutableStateOf(Session.imei) }
  var imei2 by remember { mutableStateOf("") }
  var scanning by remember { mutableStateOf(false) }
  var scanMsg by remember { mutableStateOf("") }
  var shotUri by remember { mutableStateOf<Uri?>(null) }

  fun readImei(uri: Uri) {
    scanning = true; scanMsg = ""
    scope.launch {
      val found = withContext(Dispatchers.Default) { ImeiScan.load(context, uri)?.let { ImeiScan.find(it) } ?: emptyList() }
      scanning = false
      if (found.isEmpty()) {
        scanMsg = "No IMEI barcode found. Make sure the barcodes are fully visible and sharp, or type the number."
      } else {
        imei1 = found[0]; imei2 = found.getOrElse(1) { "" }
        scanMsg = "Found ${found.size} IMEI${if (found.size > 1) "s" else ""} in the picture"
        Session.imei = imei1
        Session.put(Imei.check(imei1, imei2, AppState.db(context)))
      }
    }
  }
  val pickShot = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> u?.let { readImei(it) } }
  val takeShot = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) shotUri?.let { readImei(it) } }

  fun runIdentity() {
    busy = true
    scope.launch {
      val db = AppState.db(context)
      val r = withContext(Dispatchers.IO) { Attestation.run(context, isOnline(context)) }
      AppState.attestation = r
      Session.put(Attestation.verdict(r))
      withContext(Dispatchers.Default) {
        Session.put(DeviceInfo.softwareCheck(context))
        Session.put(DeviceInfo.hardwareCheck(context, db.forThisPhone(), r.model))
        Session.put(SettingsCheck.check(context))
      }
      busy = false
    }
  }

  LaunchedEffect(Unit) { if (Session.results[CheckId.IDENTITY] == null) runIdentity() }

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
    item { ScreenTitle("Identity", "Is this a genuine, unmodified phone?", back) }
    item {
      Card {
        ResultRow(CheckId.IDENTITY)
        ResultRow(CheckId.SOFTWARE)
        ResultRow(CheckId.HARDWARE)
        ResultRow(CheckId.SETTINGS)
        Spacer(Modifier.height(6.dp))
        MainButton(if (busy) "Checking…" else "Check again", busy = busy) { runIdentity() }
        Note("The phone's secure chip signs its own state with a key Google certified. A fake phone or a modified ROM can't forge that. Internet lets the app also check Google's list of leaked keys.")
      }
    }
    item { SectionLabel("IMEI") }
    item {
      Card {
        Text("Android never lets an app read the IMEI by itself, so the app reads its barcode instead.",
          style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
        Text("1. Open *#06#  2. Take a screenshot  3. Come back and tap Read from screenshot. Or scan the barcode on the box.",
          color = Palette.Sub, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        ButtonRow {
          SoftButton("Open *#06#", Modifier.weight(1f), icon = Icons.Rounded.Pin) {
            runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode("*#06#")))) }
          }
          SoftButton("Scan box", Modifier.weight(1f), icon = Icons.Rounded.QrCode2) {
            val dir = File(context.cacheDir, "scan").apply { mkdirs() }
            val f = File(dir, "imei.jpg")
            val u = FileProvider.getUriForFile(context, context.packageName + ".files", f)
            shotUri = u
            runCatching { takeShot.launch(u) }
          }
        }
        Spacer(Modifier.height(8.dp))
        MainButton(if (scanning) "Reading barcodes…" else "Read from screenshot", busy = scanning, icon = Icons.Rounded.Image) {
          pickShot.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        if (scanMsg.isNotEmpty()) Text(scanMsg, color = Palette.Sub, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        OutlinedTextField(
          value = imei1, onValueChange = { imei1 = it.filter(Char::isDigit).take(15) },
          label = { Text("IMEI 1") }, singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
        OutlinedTextField(
          value = imei2, onValueChange = { imei2 = it.filter(Char::isDigit).take(15) },
          label = { Text("IMEI 2 (dual SIM, optional)") }, singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
        Spacer(Modifier.height(10.dp))
        MainButton("Check IMEI", enabled = imei1.isNotEmpty()) {
          Session.imei = imei1
          Session.put(Imei.check(imei1, imei2, AppState.db(context)))
        }
        ResultRow(CheckId.IMEI)
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}
