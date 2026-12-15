package com.macwap.phonecheck.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil

/** Full-screen solid colours. Tap to go to the next one. */
@Composable
fun ColorTest(onDone: () -> Unit) {
  val colors = remember {
    listOf(
      Color.Black to "Black: an OLED must look completely off. Look for light patches or a glow.",
      Color.White to "White: look for dark spots, yellow patches, shadows.",
      Color(0xFFFF0000) to "Red: look for dots of another colour.",
      Color(0xFF00FF00) to "Green: look for dots of another colour.",
      Color(0xFF0000FF) to "Blue: look for dots of another colour.",
      Color(0xFF808080) to "Grey: look for burn-in (ghost images of icons or keyboard).",
    )
  }
  var i by remember { mutableIntStateOf(0) }
  var showHint by remember { mutableIntStateOf(0) }
  val (c, hint) = colors[i]
  Box(
    Modifier.fillMaxSize().background(c).clickable(
      interactionSource = remember { MutableInteractionSource() }, indication = null,
    ) {
      if (i < colors.lastIndex) { i++; showHint = 0 } else onDone()
    },
  ) {
    // The hint shows only until the first tap on each colour would be confusing, so keep it short and small at the bottom.
    if (showHint == 0) {
      Text(
        "${i + 1}/${colors.size}  $hint\nTap for next",
        color = if (c == Color.Black || c == Color(0xFF0000FF)) Color(0xFF555555) else Color(0xFF222222),
        fontSize = 13.sp,
        modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp),
      )
    }
  }
}

/** Grid of squares; every square must be touched. */
@Composable
fun TouchGridTest(onResult: (touched: Int, total: Int) -> Unit) {
  BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
    val density = LocalDensity.current
    val wPx = with(density) { maxWidth.toPx() }
    val hPx = with(density) { maxHeight.toPx() }
    val target = with(density) { 46.dp.toPx() }
    val cols = (wPx / target).toInt().coerceAtLeast(4)
    val rows = (hPx / target).toInt().coerceAtLeast(6)
    val cw = wPx / cols
    val ch = hPx / rows
    val touched = remember { BooleanArray(cols * rows) }
    var version by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(0) }

    fun mark(p: Offset) {
      val c = (p.x / cw).toInt(); val r = (p.y / ch).toInt()
      if (c in 0 until cols && r in 0 until rows) {
        val k = r * cols + c
        if (!touched[k]) {
          touched[k] = true; count++; version++
          if (count == touched.size) onResult(count, touched.size)
        }
      }
    }

    Canvas(
      Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope {
          while (true) {
            val ev = awaitPointerEvent()
            ev.changes.forEach { ch2 ->
              if (ch2.pressed) {
                // Fill in the path between samples so fast swipes don't skip squares.
                val from = ch2.previousPosition; val to = ch2.position
                val steps = ceil((to - from).getDistance() / (minOf(cw, ch) / 3)).toInt().coerceIn(1, 60)
                for (s in 0..steps) mark(from + (to - from) * (s / steps.toFloat()))
                ch2.consume()
              }
            }
          }
        }
      },
    ) {
      if (version < 0) return@Canvas  // reading version redraws after each new square
      for (r in 0 until rows) for (c in 0 until cols) {
        val on = touched[r * cols + c]
        drawRect(
          color = if (on) Color(0xFF34C759) else Color(0xFF1C1C1C),
          topLeft = Offset(c * cw + 1, r * ch + 1), size = Size(cw - 2, ch - 2),
        )
      }
    }
    Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Text("${touched.size - count} left · Done", color = Color.White, fontSize = 15.sp,
        modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xCC3E91FF))
          .clickable { onResult(count, touched.size) }.padding(horizontal = 18.dp, vertical = 10.dp))
    }
  }
}

/** Shows a circle under every finger and remembers the most fingers seen at once. */
@Composable
fun MultiTouchTest(onDone: (maxFingers: Int) -> Unit) {
  val points = remember { mutableStateMapOf<Long, Offset>() }
  var max by remember { mutableIntStateOf(0) }
  Box(Modifier.fillMaxSize().background(Color.Black)) {
    Canvas(
      Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope {
          while (true) {
            val ev = awaitPointerEvent()
            ev.changes.forEach { c ->
              if (c.pressed) points[c.id.value] = c.position else points.remove(c.id.value)
              c.consume()
            }
            if (points.size > max) max = points.size
          }
        }
      },
    ) {
      val colors = listOf(Color(0xFF3E91FF), Color(0xFF34C759), Color(0xFFFFB020), Color(0xFFFF453A), Color(0xFFBF5AF2))
      points.values.forEachIndexed { i, p ->
        drawCircle(colors[i % colors.size].copy(alpha = 0.35f), radius = 110f, center = p)
        drawCircle(colors[i % colors.size], radius = 110f, center = p, style = Stroke(6f))
      }
    }
    Column(Modifier.align(Alignment.TopCenter).padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text("${points.size}", color = Color.White, fontSize = 72.sp)
      Text("Put as many fingers as you can on the screen. Most seen: $max", color = Color(0xFF9A9A9A), fontSize = 14.sp)
    }
    Text("Done", color = Color.White, fontSize = 16.sp,
      modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 60.dp).clip(RoundedCornerShape(22.dp))
        .background(Color(0xFF3E91FF)).clickable { onDone(max) }.padding(horizontal = 36.dp, vertical = 12.dp))
  }
}
