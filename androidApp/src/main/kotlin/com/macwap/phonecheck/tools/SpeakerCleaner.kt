package com.macwap.phonecheck.tools

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Pushes water out of the speaker grille with a loud low tone (about 165 Hz, the same idea as the
 * water lock on watches). The cone moves a lot at low frequency, which shakes the drops out.
 * Runs on its own thread so the screen stays smooth.
 */
object SpeakerCleaner {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var job: Job? = null
  var running by mutableStateOf(false); private set
  var progress by mutableFloatStateOf(0f); private set
  var phase by mutableStateOf(""); private set

  const val SECONDS = 30
  private const val RATE = 44100

  fun start(c: Context, earpiece: Boolean) {
    if (running) return
    val app = c.applicationContext
    running = true; progress = 0f
    job = scope.launch {
      val am = app.getSystemService(AudioManager::class.java)
      val stream = if (earpiece) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
      val oldVol = am.getStreamVolume(stream)
      val oldMode = am.mode
      runCatching { am.setStreamVolume(stream, am.getStreamMaxVolume(stream), 0) }
      if (earpiece) runCatching { am.mode = AudioManager.MODE_IN_COMMUNICATION; @Suppress("DEPRECATION") am.isSpeakerphoneOn = false }
      val usage = if (earpiece) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA
      val chunk = RATE / 10
      val track = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(chunk * 4)
        .build()
      val vib = vibrator(app)
      val buf = ShortArray(chunk)
      var t = 0L
      val total = SECONDS * RATE.toLong()
      try {
        track.play()
        while (isActive && t < total) {
          val sec = t / RATE
          // Steady 165 Hz, with short pulses every few seconds: the stop and start knocks drops loose.
          val pulse = (sec % 5) == 4L
          phase = if (pulse) "Pulsing to knock drops loose" else "Pushing water out at 165 Hz"
          for (i in 0 until chunk) {
            val n = t + i
            val on = !pulse || ((n * 4 / RATE) % 2 == 0L)
            buf[i] = if (on) (sin(2 * PI * 165.0 * n / RATE) * 32000).toInt().toShort() else 0
          }
          track.write(buf, 0, chunk)
          if (t % RATE == 0L) runCatching { vib?.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE)) }
          t += chunk
          progress = t / total.toFloat()
        }
      } finally {
        runCatching { track.stop() }; track.release()
        runCatching { am.setStreamVolume(stream, oldVol, 0) }
        if (earpiece) runCatching { am.mode = oldMode }
        running = false; phase = ""
      }
    }
  }

  fun stop() { job?.cancel() }

  private fun vibrator(c: Context): Vibrator? = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(VibratorManager::class.java)?.defaultVibrator
  else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)
}
