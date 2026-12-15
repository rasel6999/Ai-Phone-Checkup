package com.macwap.phonecheck.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.macwap.phonecheck.check.BatteryProbe
import com.macwap.phonecheck.check.DeviceInfo
import com.macwap.phonecheck.check.DisplayProbe
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.data.DeviceRef
import com.macwap.phonecheck.report.Report

@Composable
fun ReferenceScreen(back: () -> Unit) {
  val context = LocalContext.current
  val db = remember { AppState.db(context) }
  val facts = remember { DisplayProbe.facts(context) }
  val existing = remember { db.forThisPhone() }
  var version by remember { mutableIntStateOf(0) }
  var message by remember { mutableStateOf<String?>(null) }

  var name by remember { mutableStateOf(existing?.name ?: "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}") }
  var panel by remember { mutableStateOf(existing?.panel ?: "OLED") }
  var fp by remember {
    mutableStateOf(existing?.fingerprint ?: when { !facts.hasFingerprint -> "none"; facts.underDisplayHint -> "under_display"; facts.sideHint -> "side"; else -> "under_display" })
  }
  var mah by remember { mutableStateOf((existing?.batteryMah ?: BatteryProbe.designMah(context, null)?.first)?.toString() ?: "") }

  val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) {
      message = runCatching {
        val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
        "Imported ${db.importShopJson(text)} phones"
      }.getOrElse { "Could not read that file" }
      version++
    }
  }

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
    item { ScreenTitle("Shop reference", "Save a known-original phone so the next ${Build.MODEL} can be compared", back) }
    item {
      Card {
        Text("Only save from a phone you are sure has its original screen, battery and parts.",
          style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, color = Palette.Amber)
        InfoRow("Model", Build.MODEL)
        InfoRow("Touch controller", facts.touchDevices.joinToString().ifBlank { "not reported" })
        InfoRow("Max refresh", "${facts.maxHz} Hz")
        InfoRow("HDR", facts.hdrTypes.ifEmpty { listOf("none") }.joinToString())
        InfoRow("Chip", DeviceInfo.socText())
        InfoRow("Cameras", DeviceInfo.cameras(context).size.toString())
        OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        OutlinedTextField(mah, { mah = it.filter(Char::isDigit).take(5) }, label = { Text("Battery design capacity (mAh)") }, singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        Text("Screen type", color = Palette.Sub, modifier = Modifier.padding(top = 12.dp))
        ButtonRow { listOf("OLED", "LCD").forEach { p -> SoftButton(if (panel == p) "• $p" else p, Modifier.weight(1f)) { panel = p } } }
        Text("Fingerprint", color = Palette.Sub, modifier = Modifier.padding(top = 12.dp))
        ButtonRow {
          listOf("under_display" to "Screen", "side" to "Side", "rear" to "Back", "none" to "None").forEach { (k, l) ->
            SoftButton(if (fp == k) "• $l" else l, Modifier.weight(1f)) { fp = k }
          }
        }
        Spacer(Modifier.height(12.dp))
        MainButton("Save as original reference") {
          val soc = listOf(Build.HARDWARE, Build.BOARD).plus(if (Build.VERSION.SDK_INT >= 31) listOf(Build.SOC_MODEL) else emptyList())
            .filter { it.isNotBlank() && it != Build.UNKNOWN }.map { it.lowercase() }.distinct()
          db.saveShopRef(
            DeviceRef(
              models = listOf(Build.MODEL), name = name.trim(), panel = panel, maxHz = facts.maxHz,
              hdr = facts.hdrTypes.isNotEmpty(), fingerprint = fp, batteryMah = mah.toIntOrNull(),
              socHints = soc, touchIc = facts.touchDevices, cameras = DeviceInfo.cameras(context).size,
              verified = true, source = "shop",
            ),
            Session.imei.takeIf { it.length == 15 }?.take(8),
          )
          version++
          message = "Saved. ${Build.MODEL} phones will now be compared with this one." +
            if (Session.imei.length == 15) " IMEI model code (TAC) saved too." else " Tip: check the IMEI first to also save its model code."
        }
        message?.let { Note(it) }
      }
    }
    item { SectionLabel("Database") }
    item {
      Card {
        if (version >= 0) InfoRow("Shop phones", db.shopCount().toString())
        InfoRow("All models", db.all.size.toString())
        ButtonRow {
          SoftButton("Export", Modifier.weight(1f)) { Report.share(context, db.exportShopJson(), "AI Phone Checkup shop database") }
          SoftButton("Import", Modifier.weight(1f)) { importer.launch(arrayOf("application/json", "text/*", "*/*")) }
        }
        Note("Export sends the list to another shop phone or to the developer to bundle in the next version.")
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}
