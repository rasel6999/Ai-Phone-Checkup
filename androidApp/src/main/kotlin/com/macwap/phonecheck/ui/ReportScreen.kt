package com.macwap.phonecheck.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.report.EasySummary
import com.macwap.phonecheck.report.Report
import com.macwap.phonecheck.report.ReportPdf
import com.macwap.phonecheck.data.History
import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ReportScreen(back: () -> Unit) {
  val context = LocalContext.current
  var shop by remember { mutableStateOf(AppState.shopName(context)) }
  val items = Report.items()
  val qrText = Report.qrText(shop)
  val qr by produceState<ImageBitmap?>(null, qrText) {
    value = withContext(Dispatchers.Default) { runCatching { Report.qrBitmap(qrText).asImageBitmap() }.getOrNull() }
  }

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
    item { ScreenTitle("Report", Report.overallText(items), back) }
    item {
      val easy = EasySummary.make(items)
      SectionLabel("Easy summary")
      Card {
        Text(easy.verdict.label, style = androidx.compose.material3.MaterialTheme.typography.titleLarge, color = when (easy.verdict) {
          EasySummary.Verdict.GOOD -> Palette.Green
          EasySummary.Verdict.CAREFUL -> Palette.Amber
          EasySummary.Verdict.AVOID -> Palette.Red
          EasySummary.Verdict.NONE -> Palette.Sub
        })
        easy.lines.forEach { Text("• $it", modifier = Modifier.padding(top = 6.dp)) }
        Note("Made on this phone from the test results. 'Likely' means a hint, not proof.")
      }
    }
    item {
      Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
          StatusDot(if (items.isEmpty()) null else Session.overall(), 14)
          Text(Report.overallText(items), style = androidx.compose.material3.MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 10.dp))
        }
        Box(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp)) {
          qr?.let { Image(it, "Report QR code", filterQuality = FilterQuality.None, modifier = Modifier.fillMaxWidth().aspectRatio(1f)) }
        }
        Note("The buyer scans this with any phone camera to see the result as text.")
        OutlinedTextField(shop, { shop = it; AppState.setShopName(context, it) }, label = { Text("Shop name on report") },
          singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        Spacer(Modifier.height(10.dp))
        var saved by remember { mutableStateOf(false) }
        MainButton(if (saved) "Saved in history" else "Save to history", enabled = items.isNotEmpty(), icon = Icons.Rounded.Save) {
          History.saveCurrent(context, shop); saved = true
        }
        ReportActions(
          title = "AI Phone Checkup report",
          text = { Report.fullText(shop) },
          qrText = { Report.qrText(shop) },
          fileName = "phone-check-${Build.MODEL.replace(Regex("[^A-Za-z0-9-]"), "_")}.pdf",
          enabled = items.isNotEmpty(),
          beforeSend = { History.saveCurrent(context, shop); saved = true },
        )
      }
    }
    if (items.isNotEmpty()) {
      CheckId.entries.map { it.group }.distinct().forEach { g ->
        val ids = CheckId.entries.filter { it.group == g }
        item(key = g) {
          SectionLabel(g)
          Card { ids.forEach { ResultRow(it) } }
        }
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}

/** Share as PDF, print, or share as plain text. The PDF is made on a background thread. */
@Composable
fun ReportActions(
  title: String,
  text: () -> String,
  qrText: () -> String?,
  fileName: String,
  enabled: Boolean = true,
  beforeSend: () -> Unit = {},
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  fun pdf(then: (java.io.File) -> Unit) {
    if (busy) return
    busy = true
    beforeSend()
    val t = text(); val q = qrText()
    scope.launch {
      val f = withContext(Dispatchers.Default) { runCatching { ReportPdf.build(context, title, t, q, fileName) }.getOrNull() }
      busy = false
      f?.let(then)
    }
  }
  ButtonRow {
    SoftButton("PDF", Modifier.weight(1f), enabled = enabled && !busy, icon = Icons.Rounded.PictureAsPdf) { pdf { ReportPdf.share(context, it) } }
    SoftButton("Print", Modifier.weight(1f), enabled = enabled && !busy, icon = Icons.Rounded.Print) { pdf { ReportPdf.print(context, it, title) } }
    SoftButton("Text", Modifier.weight(1f), enabled = enabled, icon = Icons.Rounded.Share) { beforeSend(); Report.share(context, text(), title) }
  }
}
