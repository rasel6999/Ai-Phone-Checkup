package com.macwap.phonecheck.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.macwap.phonecheck.check.DeviceInfo
import com.macwap.phonecheck.check.InfoSection
import com.macwap.phonecheck.report.Report
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DetailsScreen(back: () -> Unit) {
  val context = LocalContext.current
  val sections by produceState<List<InfoSection>?>(null) {
    value = withContext(Dispatchers.Default) { DeviceInfo.collect(context) }
  }
  LazyColumn(Modifier.fillMaxSize().systemBarsPadding()) {
    item { ScreenTitle("Device details", null, back) }
    val list = sections
    if (list == null) item { Card { Text("Reading…", color = Palette.Sub) } }
    else {
      items(list, key = { it.title }) { s ->
        SectionLabel(s.title)
        Card { s.rows.forEach { (k, v) -> InfoRow(k, v) } }
      }
      item {
        Card {
          SoftButton("Share details") {
            Report.share(context, list.joinToString("\n\n") { s -> s.title + "\n" + s.rows.joinToString("\n") { "${it.first}: ${it.second}" } }, "Device details")
          }
        }
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}
