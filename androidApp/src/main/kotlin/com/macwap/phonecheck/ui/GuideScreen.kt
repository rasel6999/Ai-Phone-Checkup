package com.macwap.phonecheck.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.macwap.phonecheck.Screen
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.Session
import kotlinx.coroutines.delay

/**
 * The guided path: every test that has no result yet, one after another.
 * Lives outside the screen, so it remembers where the user was while a test screen is open.
 */
object Guide {
  val queue = mutableStateListOf<CheckId>()
  var index by mutableIntStateOf(0)
  val skipped = mutableStateListOf<CheckId>()

  /** Tests with no result yet. IMEI comes last, as it is the one that needs the dialer. */
  fun pending(): List<CheckId> = CheckId.entries.filter { Session.results[it] == null }.sortedBy { it == CheckId.IMEI }

  fun start() {
    queue.clear(); queue.addAll(pending()); skipped.clear(); index = 0
  }

  val current: CheckId? get() = queue.getOrNull(index)
  val doneCount: Int get() = queue.count { Session.results[it] != null }
  fun next() { if (index < queue.size) index++ }
  fun skip() { current?.let { if (it !in skipped) skipped.add(it) }; next() }
  /** Goes back to tests that were skipped, if any are still open. */
  fun retrySkipped() {
    val left = skipped.filter { Session.results[it] == null }
    skipped.clear(); queue.clear(); queue.addAll(left); index = 0
  }
}

fun screenFor(id: CheckId): Screen = when (id.group) {
  "Identity" -> Screen.IDENTITY
  "Display" -> Screen.DISPLAY
  "Battery" -> Screen.BATTERY
  "Sound" -> Screen.SOUND
  else -> Screen.MORE
}

/** What the user does for each test, in a few plain words. */
fun howTo(id: CheckId): String = when (id) {
  CheckId.IDENTITY -> "The app asks the phone's secure chip if it is genuine. Turn on internet for the best result."
  CheckId.SOFTWARE -> "Checks for root and modified software. Just open it and wait."
  CheckId.IMEI -> "Open *#06#, take a screenshot, come back and tap Read from screenshot. The app reads the IMEI barcodes and checks them. It is at the bottom of the page."
  CheckId.HARDWARE -> "Compares chip, RAM and storage with the original model. Just open it and wait."
  CheckId.SETTINGS -> "Checks screen lock, admin apps and developer options. Just open it and wait."
  CheckId.SCREEN -> "Answer a few questions about the screen. Look for a different tint, light at the edges or a lifted glass."
  CheckId.TOUCH -> "Draw over every box on the screen with your finger until all boxes turn green."
  CheckId.MULTITOUCH -> "Put several fingers on the screen at once. The app counts them."
  CheckId.COLORS -> "Tap through full-screen colours and look closely for dead pixels, lines or burn-in."
  CheckId.FINGERPRINT -> "Touch the fingerprint sensor with a finger the seller has saved."
  CheckId.BATTERY -> "Reads the battery health. Just open it and wait."
  CheckId.LOAD -> "Runs the phone hard for a short while and watches how fast the battery drops."
  CheckId.CHARGING -> "Plug in the charger. The app checks that charging starts and how fast."
  CheckId.SPEAKER -> "Play the tone on the loudspeaker and say if you hear it clearly, without crackle."
  CheckId.EARPIECE -> "Hold the phone to your ear like a call and listen for the tone."
  CheckId.MIC -> "Record a few words and play them back to hear the microphone."
  CheckId.HEADPHONE_LEFT -> "Plug in headphones and listen: the tone should play only on the left."
  CheckId.HEADPHONE_RIGHT -> "Keep the headphones in: the tone should play only on the right."
  CheckId.HEADSET_MIC -> "Speak into the headphone microphone and play it back."
  CheckId.CAMERA_BACK -> "Take a photo with the back camera and check it is sharp, with no spots."
  CheckId.CAMERA_FRONT -> "Take a selfie with the front camera and check it is clear."
  CheckId.FLASH -> "Turn on the flashlight and say if it lights."
  CheckId.VIBRATION -> "Put the phone on the table, start vibration and feel it."
  CheckId.BUTTONS -> "Press volume up, volume down and the other buttons one by one."
  CheckId.SENSORS -> "Cover the top of the screen with your hand to test proximity and light."
  CheckId.CONNECTIVITY -> "Checks SIM, Wi-Fi, Bluetooth and NFC. Insert a SIM for the best result."
  CheckId.LOCATION -> "Go near a window or outside and start the GPS test."
}

@Composable
fun GuideScreen(go: (Screen) -> Unit, back: () -> Unit) {
  LaunchedEffect(Unit) { if (Guide.queue.isEmpty()) Guide.start() }
  val cur = Guide.current
  val curResult = cur?.let { Session.results[it] }

  // When the user comes back with a result, show it a moment, then move on by itself.
  LaunchedEffect(cur, curResult) {
    if (cur != null && curResult != null) { delay(900); if (Guide.current == cur) Guide.next() }
  }

  val total = Guide.queue.size
  val bar by animateFloatAsState(if (total == 0) 1f else Guide.doneCount / total.toFloat(), tween(500), label = "guide")

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding()) {
    item { ScreenTitle("Test one by one", "Every test the quick check could not finish", back) }
    item {
      Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("${Guide.doneCount} of $total done", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
          if (Guide.skipped.isNotEmpty()) Text("${Guide.skipped.size} skipped", color = Palette.Sub, fontSize = 13.sp)
        }
        Box(Modifier.fillMaxWidth().padding(top = 10.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Palette.Line)) {
          Box(Modifier.fillMaxWidth(bar).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Palette.Green))
        }
      }
    }
    item {
      AnimatedContent(
        targetState = cur,
        transitionSpec = { (fadeIn(tween(300)) + slideInHorizontally { it / 3 }) togetherWith fadeOut(tween(200)) },
        label = "guideCard",
      ) { id ->
        if (id == null) {
          Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
              IconTile(Icons.Rounded.CheckCircle, Palette.Green, 56)
              Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(if (total == 0) "Nothing left to test" else "All tests done", style = MaterialTheme.typography.titleLarge)
                Text("Open the report to see the result and share it.", color = Palette.Sub, fontSize = 14.sp)
              }
            }
            Spacer(Modifier.height(14.dp))
            MainButton("See the report", icon = Icons.Rounded.QrCode2) { go(Screen.REPORT) }
            if (Guide.skipped.any { Session.results[it] == null }) {
              Spacer(Modifier.height(8.dp))
              SoftButton("Go back to skipped tests", Modifier.fillMaxWidth()) { Guide.retrySkipped() }
            }
          }
        } else {
          Card {
            Text("Test ${Guide.index + 1} of $total", color = Palette.Sub, fontSize = 13.sp)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
              IconTile(id.icon(), id.tint(), 60)
              Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(id.title, style = MaterialTheme.typography.titleLarge)
                Text(id.group, color = Palette.Sub, fontSize = 13.sp)
              }
              Session.results[id]?.let { StatusChip(it.status, Session.isManual(id)) }
            }
            Text(howTo(id), fontSize = 15.sp, modifier = Modifier.padding(top = 12.dp))
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
              MainButton("Start this test", Modifier.weight(1f), icon = Icons.Rounded.PlayArrow) { go(screenFor(id)) }
              Spacer(Modifier.size(10.dp))
              ApproveButton(listOf(id), 52)
            }
            Text("Tap the tick if you already checked it yourself.", color = Palette.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(8.dp))
            SoftButton("Skip for now", Modifier.fillMaxWidth(), icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight) { Guide.skip() }
          }
        }
      }
    }
    if (total > 0) {
      item { SectionLabel("All tests in this round") }
      item {
        Card {
          Guide.queue.forEachIndexed { i, id ->
            val r = Session.results[id]
            val isCur = i == Guide.index
            val waiting = r == null && !isCur
            Row(
              Modifier.fillMaxWidth().alpha(if (waiting && id !in Guide.skipped) 0.5f else 1f).padding(vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconTile(id.icon(), if (isCur) Palette.Blue else id.tint(), 32)
              Text(id.title, fontSize = 15.sp, fontWeight = if (isCur) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.weight(1f).padding(start = 12.dp))
              when {
                r != null -> Icon(r.status.icon(), null, tint = r.status.color(), modifier = Modifier.size(20.dp))
                id in Guide.skipped -> Text("Skipped", color = Palette.Amber, fontSize = 12.sp)
                isCur -> Icon(Icons.Rounded.TouchApp, null, tint = Palette.Blue, modifier = Modifier.size(20.dp))
                else -> Text("Pending", color = Palette.Sub, fontSize = 12.sp)
              }
            }
          }
        }
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}
