package com.macwap.phonecheck.ui

import androidx.compose.material.icons.rounded.Done

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.CheckItem
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.check.Status

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null) {
  Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 8.dp)) {
    if (onBack != null) {
      Box(
        Modifier.size(44.dp).clip(CircleShape).background(Palette.Card).clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
      ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Palette.Text, modifier = Modifier.size(22.dp)) }
      Spacer(Modifier.height(10.dp))
    }
    Text(title, style = androidx.compose.material3.MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 8.dp))
    if (subtitle != null) Text(subtitle, style = androidx.compose.material3.MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp, top = 2.dp))
  }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  Column(
    modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp)
      .clip(RoundedCornerShape(22.dp))
      .background(Palette.Card)
      .padding(16.dp)
      .animateContentSize(),
    content = content,
  )
}

@Composable
fun SectionLabel(text: String) {
  Text(text, color = Palette.Sub, fontSize = 14.sp, fontWeight = FontWeight.Medium,
    modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 2.dp))
}

@Composable
fun StatusDot(status: Status?, size: Int = 10) {
  Box(Modifier.size(size.dp).clip(CircleShape).background(status?.color() ?: Palette.Line))
}

fun Status.icon(): ImageVector = when (this) {
  Status.PASS -> Icons.Rounded.CheckCircle
  Status.INFO -> Icons.Rounded.Info
  Status.WARN -> Icons.Rounded.Warning
  Status.FAIL -> Icons.Rounded.Error
}

@Composable
fun StatusChip(status: Status?, manual: Boolean = false) {
  val text = if (manual) "Manual OK" else status?.label ?: "Not run"
  val c = if (manual) Palette.Green else status?.color() ?: Palette.Sub
  Row(
    Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.14f)).padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (manual) { Icon(Icons.Rounded.Done, null, tint = c, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
    else if (status != null) { Icon(status.icon(), null, tint = c, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp)) }
    Text(text, color = c, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
  }
}

/** A result line: title, status, summary, details that open on tap. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ResultRow(id: CheckId, item: CheckItem? = Session.results[id]) {
  var open by remember { mutableStateOf(false) }
  val manual = item?.summary == Session.MANUAL_OK
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).combinedClickable(
    enabled = item != null,
    onDoubleClick = if (manual) ({ Session.undoApprove(id) }) else null,
  ) { open = !open }.padding(vertical = 8.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      IconTile(id.icon(), id.tint(), 36)
      Spacer(Modifier.width(12.dp))
      Text(id.title, style = androidx.compose.material3.MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
      StatusChip(item?.status, manual)
      if (item?.status != Status.PASS) { Spacer(Modifier.width(6.dp)); ApproveButton(listOf(id)) }
    }
    if (item != null) Column(Modifier.padding(start = 48.dp)) {
      Text(if (manual) "Approved by hand · double tap to undo" else item.summary, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, color = if (manual) Palette.Green else Palette.Sub,
        modifier = Modifier.padding(top = 4.dp), maxLines = if (open) 10 else 2, overflow = TextOverflow.Ellipsis)
      if (open) item.details.forEach {
        Text("• $it", style = androidx.compose.material3.MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
      }
      if (!open && item.details.isNotEmpty()) Text("Tap for details", color = Palette.Blue, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
    }
  }
}

@Composable
fun InfoRow(label: String, value: String) {
  Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
    Text(label, color = Palette.Sub, fontSize = 14.sp, modifier = Modifier.width(140.dp))
    Text(value, color = Palette.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
  }
}

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
  Button(
    onClick = onClick, enabled = enabled && !busy,
    modifier = modifier.fillMaxWidth().height(50.dp),
    shape = RoundedCornerShape(25.dp),
    colors = ButtonDefaults.buttonColors(containerColor = Palette.Blue, contentColor = androidx.compose.ui.graphics.Color.White),
  ) {
    if (busy) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = androidx.compose.ui.graphics.Color.White); Spacer(Modifier.width(10.dp)) }
    else if (icon != null) { Icon(icon, null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
    Text(text, maxLines = 1, fontWeight = FontWeight.SemiBold)
  }
}

@Composable
fun SoftButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, onClick: () -> Unit) {
  OutlinedButton(
    onClick = onClick, enabled = enabled, modifier = modifier.height(46.dp),
    shape = RoundedCornerShape(23.dp), contentPadding = PaddingValues(horizontal = 14.dp),
    border = null,
    colors = ButtonDefaults.outlinedButtonColors(containerColor = Palette.CardHigh, contentColor = Palette.Text),
  ) {
    if (icon != null) { Icon(icon, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
    Text(text, maxLines = 1, fontSize = 14.sp, overflow = TextOverflow.Ellipsis)
  }
}

/** Yes / No answer pair used after a test the user judges by ear or eye. */
@Composable
fun AskRow(question: String, yes: String = "Yes", no: String = "No", onAnswer: (Boolean) -> Unit) {
  Column(Modifier.padding(top = 10.dp)) {
    Text(question, style = androidx.compose.material3.MaterialTheme.typography.bodyLarge)
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      SoftButton(yes, Modifier.weight(1f), icon = Icons.Rounded.CheckCircle) { onAnswer(true) }
      SoftButton(no, Modifier.weight(1f), icon = Icons.Rounded.Close) { onAnswer(false) }
    }
  }
}

@Composable
fun ButtonRow(content: @Composable RowScope.() -> Unit) {
  Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
fun Note(text: String) {
  Text(text, style = androidx.compose.material3.MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
}


/** Marks tests as OK by hand, for when the person checked it themselves. Keeps the earlier finding in the details. */
fun approve(ids: List<CheckId>) { ids.forEach { Session.approve(it) } }

/** Small round tick button. */
@Composable
fun ApproveButton(ids: List<CheckId>, size: Int = 30, onDone: () -> Unit = {}) {
  Box(
    Modifier.size(size.dp).clip(RoundedCornerShape(50)).background(Palette.Green.copy(alpha = 0.16f))
      .clickable { approve(ids); onDone() },
    contentAlignment = Alignment.Center,
  ) {
    Icon(androidx.compose.material.icons.Icons.Rounded.Done, "Approve", tint = Palette.Green, modifier = Modifier.size((size * 0.6f).dp))
  }
}
