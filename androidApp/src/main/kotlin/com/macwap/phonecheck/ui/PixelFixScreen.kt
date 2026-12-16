package com.macwap.phonecheck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.macwap.phonecheck.MainActivity
import kotlinx.coroutines.delay

/** Flashes pure colours fast for a few minutes. It can wake a stuck pixel; a dead (black) pixel can't be fixed by software. */
@Composable
fun PixelFixScreen(activity: MainActivity, back: () -> Unit) {
  var minutes by remember { mutableIntStateOf(0) }
  if (minutes == 0) {
    LazyColumn(Modifier.fillMaxSize().systemBarsPadding()) {
      item { ScreenTitle("Dead pixel fixer", "For stuck pixels that show one colour", back) }
      item {
        Card {
          Text("The screen will flash red, green, blue, white and black very fast. Tap the screen to stop.", fontSize = 15.sp)
          Note("Warning: fast flashing light. Don't use it if flashing light affects you. It can help a stuck coloured pixel. A black dead pixel or a line can't be fixed by software.")
          Spacer(Modifier.height(10.dp))
          MainButton("Run 2 minutes", icon = Icons.Rounded.PlayArrow) { minutes = 2 }
          Spacer(Modifier.height(8.dp))
          SoftButton("Run 10 minutes", androidx.compose.ui.Modifier) { minutes = 10 }
        }
      }
    }
    return
  }
  val colors = remember { listOf(Color.Red, Color.Green, Color.Blue, Color.White, Color.Black) }
  var i by remember { mutableIntStateOf(0) }
  var left by remember { mutableStateOf(minutes * 60) }
  DisposableEffect(Unit) { activity.setTestMode(true); onDispose { activity.setTestMode(false) } }
  LaunchedEffect(Unit) {
    val end = System.currentTimeMillis() + minutes * 60_000L
    while (System.currentTimeMillis() < end) {
      delay(40); i++
      left = ((end - System.currentTimeMillis()) / 1000).toInt()
    }
    minutes = 0
  }
  Box(Modifier.fillMaxSize().background(colors[i % colors.size]).clickable { minutes = 0 }, contentAlignment = Alignment.BottomCenter) {
    Column(Modifier.padding(32.dp)) {
      Text("${left / 60}:${(left % 60).toString().padStart(2, '0')}  ·  tap to stop", color = Color.Gray, fontSize = 13.sp)
    }
  }
}
