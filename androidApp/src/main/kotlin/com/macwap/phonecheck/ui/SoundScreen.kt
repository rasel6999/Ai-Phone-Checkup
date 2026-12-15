package com.macwap.phonecheck.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.macwap.phonecheck.check.AudioTests
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.MicLevel
import com.macwap.phonecheck.check.Route
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.check.Side
import com.macwap.phonecheck.check.Status
import kotlinx.coroutines.launch
import java.util.Locale

private enum class Ask { NONE, SPEAKER, EARPIECE, MIC, LEFT, RIGHT, HEADSET_MIC }

@Composable
fun SoundScreen(back: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf<String?>(null) }
  var ask by remember { mutableStateOf(Ask.NONE) }
  var micLevels by remember { mutableStateOf<List<Pair<String, MicLevel>>>(emptyList()) }
  var headsetLevel by remember { mutableStateOf<MicLevel?>(null) }
  var phones by remember { mutableStateOf(AudioTests.headphones(context)) }
  var headsetMic by remember { mutableStateOf(AudioTests.headsetMic(context)) }
  var micAllowed by remember {
    mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
  }
  val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micAllowed = it }

  // Headphones plugged in or out, wired, USB-C or Bluetooth.
  DisposableEffect(Unit) {
    val am = context.getSystemService(AudioManager::class.java)
    val cb = object : AudioDeviceCallback() {
      override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) { phones = AudioTests.headphones(context); headsetMic = AudioTests.headsetMic(context) }
      override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) { phones = AudioTests.headphones(context); headsetMic = AudioTests.headsetMic(context) }
    }
    am.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
    onDispose { am.unregisterAudioDeviceCallback(cb) }
  }

  fun play(label: String, side: Side, route: Route, next: Ask, freq: Double = 1000.0) {
    busy = label
    scope.launch {
      runCatching { AudioTests.tone(context, side, route, freq) }
      busy = null; ask = next
    }
  }

  fun answer(id: CheckId, ok: Boolean, good: String, bad: String) {
    Session.put(id, if (ok) Status.PASS else Status.FAIL, if (ok) good else bad)
    ask = Ask.NONE
  }

  fun testMics() {
    if (!micAllowed) { permission.launch(Manifest.permission.RECORD_AUDIO); return }
    scope.launch {
      val out = mutableListOf<Pair<String, MicLevel>>()
      val clips = mutableListOf<ShortArray>()
      for ((name, src) in listOf("Bottom mic" to MediaRecorder.AudioSource.MIC, "Top mic" to MediaRecorder.AudioSource.CAMCORDER)) {
        busy = "$name: speak now…"
        val pcm = runCatching { AudioTests.record(3000, null, src) }.getOrNull() ?: continue
        out += name to AudioTests.level(pcm); clips += pcm
      }
      micLevels = out
      busy = "Playing back what was recorded…"
      clips.forEach { runCatching { AudioTests.playPcm(AudioTests.normalize(it), stereo = false) } }
      busy = null
      val silent = out.filter { it.second.peakDb < -45 }
      if (out.isEmpty()) Session.put(CheckId.MIC, Status.FAIL, "Microphone could not record")
      else if (silent.isNotEmpty()) Session.put(CheckId.MIC, Status.FAIL, "${silent.joinToString { it.first }} almost silent: mic may be blocked or broken",
        out.map { "${it.first}: peak ${fmt(it.second.peakDb)} dB" })
      else ask = Ask.MIC
    }
  }

  fun testHeadsetMic() {
    val dev = headsetMic ?: return
    if (!micAllowed) { permission.launch(Manifest.permission.RECORD_AUDIO); return }
    scope.launch {
      busy = "Speak into the headset mic…"
      val pcm = runCatching { AudioTests.record(3000, dev) }.getOrNull()
      if (pcm == null) { busy = null; Session.put(CheckId.HEADSET_MIC, Status.FAIL, "Headset mic could not record"); return@launch }
      headsetLevel = AudioTests.level(pcm)
      busy = "Playing back…"
      runCatching { AudioTests.playPcm(AudioTests.normalize(pcm), stereo = false, preferred = phones.firstOrNull()) }
      busy = null
      if (headsetLevel!!.peakDb < -45) Session.put(CheckId.HEADSET_MIC, Status.FAIL, "Headset mic almost silent: check the jack/port or headset")
      else ask = Ask.HEADSET_MIC
    }
  }

  LazyColumn(Modifier.fillMaxSize().systemBarsPadding()) {
    item { ScreenTitle("Sound", "Speaker, earpiece, microphones, headphones", back) }
    busy?.let { item { Card { Text(it, style = androidx.compose.material3.MaterialTheme.typography.titleMedium, color = Palette.Blue) } } }
    item {
      Card {
        ResultRow(CheckId.SPEAKER)
        if (ask == Ask.SPEAKER) AskRow("Did you hear a clear tone from the loudspeaker, without buzzing?") {
          answer(CheckId.SPEAKER, it, "Loudspeaker clear", "Loudspeaker not heard or distorted")
        } else MainButton("Play loudspeaker", enabled = busy == null) { play("Playing on loudspeaker…", Side.BOTH, Route.SPEAKER, Ask.SPEAKER) }
        Note("Turn the media volume up first.")
      }
    }
    item {
      Card {
        ResultRow(CheckId.EARPIECE)
        if (ask == Ask.EARPIECE) AskRow("Holding the phone to your ear, did you hear the tone from the earpiece?") {
          answer(CheckId.EARPIECE, it, "Earpiece clear", "Earpiece not heard: callers won't be heard")
        } else MainButton("Play earpiece", enabled = busy == null) { play("Playing on earpiece, hold the phone to your ear…", Side.BOTH, Route.EARPIECE, Ask.EARPIECE, 600.0) }
      }
    }
    item {
      Card {
        ResultRow(CheckId.MIC)
        micLevels.forEach { (n, l) -> InfoRow(n, "peak ${fmt(l.peakDb)} dB, average ${fmt(l.rmsDb)} dB") }
        if (ask == Ask.MIC) AskRow("Did you hear your own voice clearly in both recordings?") {
          answer(CheckId.MIC, it, "Microphones record clearly", "Recording is unclear or noisy")
          if (it) Session.put(CheckId.MIC, Status.PASS, "Microphones record clearly", micLevels.map { m -> "${m.first}: peak ${fmt(m.second.peakDb)} dB" })
        } else MainButton(if (micAllowed) "Test microphones" else "Allow microphone", enabled = busy == null) { testMics() }
        Note("Speak normally for 3 seconds into each. Then the recordings play back.")
      }
    }
    item { SectionLabel("Headphones") }
    item {
      Card {
        Text(
          if (phones.isEmpty()) "Plug in headphones (3.5 mm, USB-C) or connect Bluetooth earphones."
          else "Connected: " + phones.joinToString { AudioTests.describe(it) },
          style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
          color = if (phones.isEmpty()) Palette.Sub else Palette.Green,
        )
        Spacer(Modifier.height(6.dp))
        ResultRow(CheckId.HEADPHONE_LEFT)
        if (ask == Ask.LEFT) AskRow("Did you hear it ONLY in the LEFT ear?") {
          answer(CheckId.HEADPHONE_LEFT, it, "Left channel OK", "Left channel missing or swapped")
        } else MainButton("Play left", enabled = phones.isNotEmpty() && busy == null) { play("Playing in left ear…", Side.LEFT, Route.HEADPHONE, Ask.LEFT) }
        Spacer(Modifier.height(6.dp))
        ResultRow(CheckId.HEADPHONE_RIGHT)
        if (ask == Ask.RIGHT) AskRow("Did you hear it ONLY in the RIGHT ear?") {
          answer(CheckId.HEADPHONE_RIGHT, it, "Right channel OK", "Right channel missing or swapped")
        } else MainButton("Play right", enabled = phones.isNotEmpty() && busy == null) { play("Playing in right ear…", Side.RIGHT, Route.HEADPHONE, Ask.RIGHT) }
        Note("Use headphones you know are good, so a fault points to the phone's jack or port.")
      }
    }
    item {
      Card {
        ResultRow(CheckId.HEADSET_MIC)
        headsetLevel?.let { InfoRow("Level", "peak ${fmt(it.peakDb)} dB") }
        if (ask == Ask.HEADSET_MIC) AskRow("Did you hear your voice from the headset mic?") {
          answer(CheckId.HEADSET_MIC, it, "Headset mic works", "Headset mic not working")
        } else MainButton("Test headset mic", enabled = headsetMic != null && busy == null) { testHeadsetMic() }
        Note(if (headsetMic == null) "Needs a wired or USB-C headset with a mic. Bluetooth mics are not tested." else "Headset mic found.")
      }
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}

private fun fmt(d: Double) = String.format(Locale.US, "%.0f", d)

