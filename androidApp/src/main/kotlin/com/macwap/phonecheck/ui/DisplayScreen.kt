package com.macwap.phonecheck.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.macwap.phonecheck.MainActivity
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.DisplayProbe
import com.macwap.phonecheck.check.Fingerprint
import com.macwap.phonecheck.check.ScreenAnswers
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.check.Status
import kotlin.math.roundToInt

private enum class FullTest { NONE, COLORS, TOUCH, MULTI }

/** Answers survive leaving the screen so the verdict can be rebuilt. */
private object DisplayState {
  var answers = ScreenAnswers()
  var askAfterColors = false
}

@Composable
fun DisplayScreen(activity: MainActivity, back: () -> Unit) {
  val context = LocalContext.current
  val facts = remember { DisplayProbe.facts(context) }
  val ref = remember { AppState.db(context).forThisPhone() }
  var full by remember { mutableStateOf(FullTest.NONE) }
  var asking by remember { mutableStateOf(DisplayState.askAfterColors) }
  var q by remember { mutableStateOf(0) }

  fun updateScreenVerdict() {
    val fp = Session.results[CheckId.FINGERPRINT]?.status?.let { if (it == Status.PASS) true else if (it == Status.FAIL) false else null }
    Session.put(DisplayProbe.screenCheck(facts, ref, DisplayState.answers, fp))
  }

  LaunchedEffect(Unit) { if (Session.results[CheckId.SCREEN] == null) updateScreenVerdict() }

  if (full != FullTest.NONE) {
    DisposableEffect(Unit) {
      activity.setTestMode(true)
      onDispose { activity.setTestMode(false) }
    }
    when (full) {
      FullTest.COLORS -> ColorTest {
        full = FullTest.NONE; asking = true; q = 0; DisplayState.askAfterColors = true
      }
      FullTest.TOUCH -> TouchGridTest { touched, total ->
        full = FullTest.NONE
        val missing = total - touched
        Session.put(
          CheckId.TOUCH,
          if (missing == 0) Status.PASS else Status.WARN,
          if (missing == 0) "All $total areas respond" else "$missing of $total areas did not respond: possible dead touch zone",
          if (missing > 0) listOf("Run the test again and swipe slowly over the grey squares to be sure.") else emptyList(),
        )
      }
      FullTest.MULTI -> MultiTouchTest { max ->
        full = FullTest.NONE
        Session.put(
          CheckId.MULTITOUCH,
          when { max >= 5 -> Status.PASS; max >= 2 -> Status.WARN; else -> Status.FAIL },
          when { max >= 5 -> "$max fingers at once"; max >= 2 -> "Only $max fingers at once: original screens usually take 5 to 10"; else -> "Multi-touch not working" },
        )
      }
      FullTest.NONE -> {}
    }
    return
  }

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding()) {
    item { ScreenTitle("Display", "Original screen or replaced?", back) }
    item {
      Card {
        InfoRow("Touch controller", facts.touchDevices.ifEmpty { listOf("not reported") }.joinToString(", "))
        InfoRow("Refresh rates", facts.refreshRates.joinToString(", ") { "${it.roundToInt()} Hz" })
        InfoRow("HDR", facts.hdrTypes.ifEmpty { listOf("none") }.joinToString(", "))
        InfoRow("Resolution", "${facts.widthPx} x ${facts.heightPx}, ${facts.densityDpi} dpi")
        InfoRow("Fingerprint", facts.fingerprintText)
        if (ref != null) {
          InfoRow("Original (${if (ref.verified) "shop" else "example"})",
            listOfNotNull(ref.panel, ref.maxHz?.let { "$it Hz" }, ref.hdr?.let { if (it) "HDR" else "no HDR" },
              ref.fingerprint?.replace('_', ' '), ref.touchIc.takeIf { it.isNotEmpty() }?.joinToString("/")).joinToString(", "))
        }
        ResultRow(CheckId.SCREEN)
      }
    }
    item { SectionLabel("Visual tests") }
    item {
      Card {
        if (asking) {
          when (q) {
            0 -> AskRow("On the black screen, did you see any light, glow or bright patches?") {
              DisplayState.answers = DisplayState.answers.copy(glowOnBlack = it); q = 1
            }
            1 -> AskRow("Did you see dead or stuck dots, lines or dark spots on any colour?") {
              DisplayState.answers = DisplayState.answers.copy(deadPixels = it); q = 2
            }
            else -> AskRow("Any colour tint, burn-in ghost images or uneven brightness?") {
              DisplayState.answers = DisplayState.answers.copy(tint = it)
              asking = false; DisplayState.askAfterColors = false
              val a = DisplayState.answers
              Session.put(
                CheckId.COLORS,
                when { a.deadPixels == true -> Status.FAIL; a.tint == true -> Status.WARN; else -> Status.PASS },
                when {
                  a.deadPixels == true -> "Dead or stuck pixels / lines seen"
                  a.tint == true -> "Tint, burn-in or uneven brightness seen"
                  else -> "No dead pixels, colours even"
                },
              )
              updateScreenVerdict()
            }
          }
        } else {
          ResultRow(CheckId.COLORS)
          MainButton("Colour and dead pixel test") { full = FullTest.COLORS }
          Note("Brightness goes to full. Black, white, red, green, blue and grey fill the screen.")
        }
      }
    }
    item {
      Card {
        ResultRow(CheckId.TOUCH)
        MainButton("Touch grid test") { full = FullTest.TOUCH }
        Spacer(Modifier.height(8.dp))
        ResultRow(CheckId.MULTITOUCH)
        MainButton("Multi-touch test") { full = FullTest.MULTI }
      }
    }
    item {
      Card {
        ResultRow(CheckId.FINGERPRINT)
        MainButton("Fingerprint test", enabled = facts.hasFingerprint) {
          Fingerprint.test(activity) { Session.put(it); updateScreenVerdict() }
        }
        Note(if (facts.hasFingerprint) "A replaced screen often breaks an under-screen fingerprint. A saved fingerprint is needed." else "This phone reports no fingerprint sensor.")
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}

