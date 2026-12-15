package com.macwap.phonecheck.check

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

enum class Side { LEFT, RIGHT, BOTH }
enum class Route { DEFAULT, SPEAKER, EARPIECE, HEADPHONE }

data class MicLevel(val peakDb: Double, val rmsDb: Double)

object AudioTests {
  private const val RATE = 44_100
  private const val ZERO: Short = 0

  private val headphoneOutTypes = buildSet {
    add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES); add(AudioDeviceInfo.TYPE_WIRED_HEADSET)
    add(AudioDeviceInfo.TYPE_USB_HEADSET); add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
    if (Build.VERSION.SDK_INT >= 31) { add(AudioDeviceInfo.TYPE_BLE_HEADSET); add(AudioDeviceInfo.TYPE_BLE_SPEAKER) }
  }
  private val headsetMicTypes = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET)

  fun headphones(context: Context): List<AudioDeviceInfo> =
    context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
      .filter { it.type in headphoneOutTypes }

  fun headsetMic(context: Context): AudioDeviceInfo? =
    context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_INPUTS)
      .firstOrNull { it.type in headsetMicTypes }

  fun describe(d: AudioDeviceInfo): String {
    val kind = when (d.type) {
      AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "3.5 mm headphones"
      AudioDeviceInfo.TYPE_WIRED_HEADSET -> "3.5 mm headset with mic"
      AudioDeviceInfo.TYPE_USB_HEADSET -> "USB-C headset"
      AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
      else -> "Bluetooth LE"
    }
    val name = d.productName?.toString()?.takeIf { it.isNotBlank() && it != Build.MODEL }
    return if (name != null) "$kind ($name)" else kind
  }

  private fun output(context: Context, type: Int): AudioDeviceInfo? =
    context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == type }

  /** Plays a tone on one or both stereo channels through the chosen route. */
  suspend fun tone(context: Context, side: Side, route: Route, freq: Double = 1000.0, ms: Int = 1500) = withContext(Dispatchers.IO) {
    val am = context.getSystemService(AudioManager::class.java)
    val frames = RATE * ms / 1000
    val pcm = ShortArray(frames * 2)
    val fade = RATE / 50
    for (n in 0 until frames) {
      val env = minOf(1.0, n / fade.toDouble(), (frames - n) / fade.toDouble())
      val v = (sin(2 * PI * freq * n / RATE) * 0.8 * env * Short.MAX_VALUE).toInt().toShort()
      pcm[2 * n] = if (side != Side.RIGHT) v else ZERO
      pcm[2 * n + 1] = if (side != Side.LEFT) v else ZERO
    }
    val usage = if (route == Route.EARPIECE) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA
    val oldMode = am.mode
    if (route == Route.EARPIECE) setEarpiece(am, true)
    try {
      playPcm(pcm, stereo = true, usage = usage, preferred = when (route) {
        Route.SPEAKER -> output(context, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        Route.EARPIECE -> output(context, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
        Route.HEADPHONE -> headphones(context).firstOrNull()
        Route.DEFAULT -> null
      })
    } finally {
      if (route == Route.EARPIECE) { setEarpiece(am, false); am.mode = oldMode }
    }
  }

  @Suppress("DEPRECATION")
  private fun setEarpiece(am: AudioManager, on: Boolean) {
    if (on) {
      am.mode = AudioManager.MODE_IN_COMMUNICATION
      if (Build.VERSION.SDK_INT >= 31) {
        am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
          ?.let { am.setCommunicationDevice(it) }
      } else am.isSpeakerphoneOn = false
    } else {
      if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
    }
  }

  suspend fun playPcm(pcm: ShortArray, stereo: Boolean, usage: Int = AudioAttributes.USAGE_MEDIA, preferred: AudioDeviceInfo? = null) =
    withContext(Dispatchers.IO) {
      val channels = if (stereo) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
      val track = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(channels).build())
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(pcm.size * 2)
        .build()
      try {
        preferred?.let { track.setPreferredDevice(it) }
        track.write(pcm, 0, pcm.size)
        track.play()
        val frames = if (stereo) pcm.size / 2 else pcm.size
        delay(frames * 1000L / RATE + 150)
        track.stop()
      } finally { track.release() }
    }

  /** Records [ms] of mono audio. Needs RECORD_AUDIO. [device] picks a headset mic. */
  @SuppressLint("MissingPermission")
  suspend fun record(ms: Int, device: AudioDeviceInfo? = null, source: Int = MediaRecorder.AudioSource.MIC): ShortArray =
    withContext(Dispatchers.IO) {
      val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
      val rec = AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(min, 8192))
      val out = ShortArray(RATE * ms / 1000)
      try {
        device?.let { rec.setPreferredDevice(it) }
        rec.startRecording()
        var off = 0
        while (off < out.size) {
          val n = rec.read(out, off, minOf(4096, out.size - off))
          if (n <= 0) break
          off += n
        }
        rec.stop()
      } finally { rec.release() }
      out
    }

  fun level(pcm: ShortArray): MicLevel {
    // Skip the first 150 ms: many phones start with a click.
    val s = pcm.drop(RATE * 15 / 100)
    if (s.isEmpty()) return MicLevel(-120.0, -120.0)
    val peak = s.maxOf { abs(it.toInt()) }.coerceAtLeast(1)
    val rms = sqrt(s.sumOf { it.toDouble() * it } / s.size).coerceAtLeast(1.0)
    return MicLevel(20 * log10(peak / 32768.0), 20 * log10(rms / 32768.0))
  }

  /** Makes quiet recordings loud enough to hear on playback. */
  fun normalize(pcm: ShortArray): ShortArray {
    val peak = pcm.maxOfOrNull { abs(it.toInt()) }?.coerceAtLeast(1) ?: 1
    val gain = minOf(8.0, 26000.0 / peak)
    return ShortArray(pcm.size) { (pcm[it] * gain).toInt().coerceIn(-32768, 32767).toShort() }
  }
}
