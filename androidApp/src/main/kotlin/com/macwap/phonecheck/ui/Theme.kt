package com.macwap.phonecheck.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.macwap.phonecheck.check.Status

object Palette {
  val Bg = Color(0xFF000000)
  val Card = Color(0xFF171717)
  val CardHigh = Color(0xFF262626)
  val Line = Color(0xFF2E2E2E)
  val Blue = Color(0xFF3E91FF)
  val Green = Color(0xFF34C759)
  val Amber = Color(0xFFFFB020)
  val Red = Color(0xFFFF453A)
  val Text = Color(0xFFF2F2F2)
  val Sub = Color(0xFF9A9A9A)
}

fun Status.color(): Color = when (this) {
  Status.PASS -> Palette.Green
  Status.INFO -> Palette.Sub
  Status.WARN -> Palette.Amber
  Status.FAIL -> Palette.Red
}

@Composable
fun PhoneCheckTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = darkColorScheme(
      primary = Palette.Blue,
      onPrimary = Color.White,
      secondary = Palette.Blue,
      background = Palette.Bg,
      onBackground = Palette.Text,
      surface = Palette.Card,
      onSurface = Palette.Text,
      surfaceVariant = Palette.CardHigh,
      onSurfaceVariant = Palette.Sub,
      outline = Palette.Line,
      error = Palette.Red,
    ),
    typography = Typography(
      headlineLarge = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Palette.Text),
      titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Palette.Text),
      titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Palette.Text),
      bodyLarge = TextStyle(fontSize = 16.sp, color = Palette.Text),
      bodyMedium = TextStyle(fontSize = 14.sp, color = Palette.Text),
      bodySmall = TextStyle(fontSize = 13.sp, color = Palette.Sub),
      labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    ),
    content = content,
  )
}
