package com.macwap.phonecheck.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Smartphone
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.macwap.phonecheck.check.Status
import com.macwap.phonecheck.data.History
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(back: () -> Unit) {
  val context = LocalContext.current
  var list by remember { mutableStateOf<List<History.Entry>?>(null) }
  var open by remember { mutableStateOf<Long?>(null) }
  var query by remember { mutableStateOf("") }
  var reload by remember { mutableStateOf(0) }
  LaunchedEffect(reload) { list = withContext(Dispatchers.IO) { History.list(context) } }
  val fmt = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.US) }
  val shown = list.orEmpty().filter { query.isBlank() || it.phone.contains(query, true) || it.imei.contains(query) }

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding()) {
    item { ScreenTitle("History", "${list?.size ?: 0} saved reports", back) }
    if (!list.isNullOrEmpty()) item {
      OutlinedTextField(query, { query = it }, label = { Text("Search model or IMEI") }, singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
    }
    if (list != null && list!!.isEmpty()) item {
      Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconTile(Icons.Rounded.History, Tint.Identity, 40)
          Text("No saved reports yet. Open Report and tap Save to history.", color = Palette.Sub, fontSize = 14.sp,
            modifier = Modifier.padding(start = 14.dp))
        }
      }
    }
    items(shown, key = { it.id }) { e ->
      Card {
        Row(Modifier.fillMaxWidth().clickable { open = if (open == e.id) null else e.id }, verticalAlignment = Alignment.CenterVertically) {
          IconTile(Icons.Rounded.Smartphone, e.status.color(), 40)
          Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(e.phone, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
            Text(fmt.format(Date(e.savedAt)) + if (e.imei.isNotBlank()) " · IMEI ${e.imei}" else "", color = Palette.Sub, fontSize = 13.sp)
          }
          StatusChip(e.status)
        }
        Text(e.verdict, color = e.status.color(), fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
        Text(e.result, color = Palette.Sub, fontSize = 13.sp)
        if (open == e.id) {
          Spacer(Modifier.height(8.dp))
          e.lines.forEach { l ->
            val parts = l.split("|", limit = 3)
            val st = runCatching { Status.valueOf(parts[0]) }.getOrDefault(Status.INFO)
            Row(Modifier.padding(vertical = 3.dp)) {
              Text("●", color = st.color(), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
              Spacer(Modifier.width(8.dp))
              Text("${parts.getOrElse(1) { "" }}: ${parts.getOrElse(2) { "" }}", fontSize = 13.sp)
            }
          }
          ReportActions(
            title = "AI Phone Checkup report",
            text = { e.fullText },
            qrText = { e.qrText.ifBlank { null } },
            fileName = "phone-check-${e.id}.pdf",
          )
          SoftButton("Delete", Modifier.fillMaxWidth().padding(top = 8.dp), icon = Icons.Rounded.Delete) {
            History.delete(context, e.id); open = null; reload++
          }
        }
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}
