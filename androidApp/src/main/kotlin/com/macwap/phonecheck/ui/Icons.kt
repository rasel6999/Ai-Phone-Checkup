package com.macwap.phonecheck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraFront
import androidx.compose.material.icons.rounded.CameraRear
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.macwap.phonecheck.check.CheckId

/** One colour per area so the eye finds a test fast. */
object Tint {
  val Identity = Color(0xFF3E91FF)
  val Display = Color(0xFFAF7BFF)
  val Battery = Color(0xFF34C759)
  val Sound = Color(0xFFFF9F0A)
  val Camera = Color(0xFFFF5E8A)
  val Other = Color(0xFF32C5D2)
  val Ai = Color(0xFFFFC53D)
}

fun CheckId.icon(): ImageVector = when (this) {
  CheckId.IDENTITY -> Icons.Rounded.VerifiedUser
  CheckId.SOFTWARE -> Icons.Rounded.Security
  CheckId.IMEI -> Icons.Rounded.Pin
  CheckId.HARDWARE -> Icons.Rounded.Memory
  CheckId.SETTINGS -> Icons.Rounded.AdminPanelSettings
  CheckId.SCREEN -> Icons.Rounded.Smartphone
  CheckId.TOUCH -> Icons.Rounded.TouchApp
  CheckId.MULTITOUCH -> Icons.Rounded.TouchApp
  CheckId.COLORS -> Icons.Rounded.Palette
  CheckId.FINGERPRINT -> Icons.Rounded.Fingerprint
  CheckId.BATTERY -> Icons.Rounded.BatteryChargingFull
  CheckId.LOAD -> Icons.Rounded.Bolt
  CheckId.CHARGING -> Icons.Rounded.Usb
  CheckId.SPEAKER -> Icons.AutoMirrored.Rounded.VolumeUp
  CheckId.EARPIECE -> Icons.Rounded.Hearing
  CheckId.MIC -> Icons.Rounded.Mic
  CheckId.HEADPHONE_LEFT, CheckId.HEADPHONE_RIGHT -> Icons.Rounded.Headphones
  CheckId.HEADSET_MIC -> Icons.Rounded.HeadsetMic
  CheckId.CAMERA_BACK -> Icons.Rounded.CameraRear
  CheckId.CAMERA_FRONT -> Icons.Rounded.CameraFront
  CheckId.FLASH -> Icons.Rounded.FlashlightOn
  CheckId.VIBRATION -> Icons.Rounded.Vibration
  CheckId.BUTTONS -> Icons.Rounded.SmartButton
  CheckId.SENSORS -> Icons.Rounded.Sensors
  CheckId.CONNECTIVITY -> Icons.Rounded.SimCard
  CheckId.LOCATION -> Icons.Rounded.GpsFixed
}

fun CheckId.tint(): Color = when (group) {
  "Identity" -> Tint.Identity
  "Display" -> Tint.Display
  "Battery" -> Tint.Battery
  "Sound" -> Tint.Sound
  "Camera" -> Tint.Camera
  else -> Tint.Other
}

/** Icon on a soft rounded tile in its area colour. */
@Composable
fun IconTile(icon: ImageVector, tint: Color, size: Int = 40, modifier: Modifier = Modifier) {
  Box(
    modifier.size(size.dp).clip(RoundedCornerShape((size * 0.32f).dp)).background(tint.copy(alpha = 0.16f)),
    contentAlignment = Alignment.Center,
  ) { Icon(icon, null, tint = tint, modifier = Modifier.size((size * 0.55f).dp)) }
}

/** Icons for the quick check steps. */
fun stepIcon(key: String): ImageVector = when (key) {
  "identity" -> Icons.Rounded.VerifiedUser
  "software" -> Icons.Rounded.Security
  "hardware" -> Icons.Rounded.Memory
  "settings" -> Icons.Rounded.Tune
  "battery" -> Icons.Rounded.BatteryChargingFull
  "network" -> Icons.Rounded.SimCard
  "sensors" -> Icons.Rounded.Sensors
  "vibration" -> Icons.Rounded.Vibration
  "speaker" -> Icons.AutoMirrored.Rounded.VolumeUp
  "earpiece" -> Icons.Rounded.Hearing
  "gps" -> Icons.Rounded.GpsFixed
  "ai" -> Icons.Rounded.AutoAwesome
  else -> Icons.Rounded.CameraAlt
}
