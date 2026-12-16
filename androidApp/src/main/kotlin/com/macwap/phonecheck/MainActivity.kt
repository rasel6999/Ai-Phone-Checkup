@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.macwap.phonecheck

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.unit.dp
import com.macwap.phonecheck.ui.AppsScreen
import com.macwap.phonecheck.ui.PixelFixScreen
import com.macwap.phonecheck.ui.RamAppsScreen
import com.macwap.phonecheck.ui.ToolsScreen
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.macwap.phonecheck.ui.AiScreen
import com.macwap.phonecheck.ui.HistoryScreen
import com.macwap.phonecheck.ui.PermissionScreen
import com.macwap.phonecheck.ui.Setup
import com.macwap.phonecheck.ui.BatteryScreen
import com.macwap.phonecheck.ui.DetailsScreen
import com.macwap.phonecheck.ui.DisplayScreen
import com.macwap.phonecheck.ui.HomeScreen
import com.macwap.phonecheck.ui.GuideScreen
import com.macwap.phonecheck.ui.IdentityScreen
import com.macwap.phonecheck.ui.MoreScreen
import com.macwap.phonecheck.ui.Palette
import com.macwap.phonecheck.ui.PhoneCheckTheme
import com.macwap.phonecheck.ui.ReferenceScreen
import com.macwap.phonecheck.ui.ReportScreen
import com.macwap.phonecheck.ui.SoundScreen

enum class Screen { WELCOME, HOME, GUIDE, IDENTITY, DISPLAY, BATTERY, SOUND, MORE, DETAILS, REPORT, AI, HISTORY, REFERENCE, TOOLS, APPS, PIXEL_FIX, RAM_APPS }

/** Volume and media keys go to whichever test is listening. */
object KeyBus {
  @Volatile var listener: ((KeyEvent) -> Boolean)? = null
}

class MainActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    setContent { PhoneCheckTheme { App(this) } }
  }

  /** Full-screen mode for colour and touch tests: hides bars, max brightness, screen stays on. */
  fun setTestMode(on: Boolean) {
    val c = WindowCompat.getInsetsController(window, window.decorView)
    if (on) {
      c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      c.hide(WindowInsetsCompat.Type.systemBars())
      window.attributes = window.attributes.apply { screenBrightness = 1f }
      window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else {
      c.show(WindowInsetsCompat.Type.systemBars())
      window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
      window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
  }

  fun keepScreenOn(on: Boolean) {
    if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
  }

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    val l = KeyBus.listener
    if (l != null && l(event)) return true
    return super.dispatchKeyEvent(event)
  }
}

@Composable
private fun App(activity: MainActivity) {
  val stack = remember { mutableStateListOf(if (Setup.done(activity)) Screen.HOME else Screen.WELCOME) }
  val go: (Screen) -> Unit = { stack.add(it) }
  val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
  BackHandler(enabled = stack.size > 1) { back() }

  val top = stack.last()
  val showBar = tabs.any { it.first == top }
  Column(Modifier.fillMaxSize().background(Palette.Bg)) {
  Box(Modifier.weight(1f).then(if (showBar) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier)) {
    AnimatedContent(
      targetState = stack.last(),
      transitionSpec = {
        val forward = targetState.ordinal >= initialState.ordinal && targetState != Screen.HOME
        (slideInHorizontally(tween(260)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(220))) togetherWith
          (slideOutHorizontally(tween(260)) { if (forward) -it / 4 else it / 4 } + fadeOut(tween(180)))
      },
      label = "nav",
    ) { screen ->
      when (screen) {
        Screen.WELCOME -> PermissionScreen { stack.clear(); stack.add(Screen.HOME) }
        Screen.HOME -> HomeScreen(go)
        Screen.GUIDE -> GuideScreen(go, back)
        Screen.IDENTITY -> IdentityScreen(back)
        Screen.DISPLAY -> DisplayScreen(activity, back)
        Screen.BATTERY -> BatteryScreen(activity, back)
        Screen.SOUND -> SoundScreen(back)
        Screen.MORE -> MoreScreen(back)
        Screen.DETAILS -> DetailsScreen(back)
        Screen.REPORT -> ReportScreen(back)
        Screen.AI -> AiScreen(back)
        Screen.HISTORY -> HistoryScreen(back)
        Screen.REFERENCE -> ReferenceScreen(back)
        Screen.TOOLS -> ToolsScreen(go)
        Screen.APPS -> AppsScreen(back)
        Screen.PIXEL_FIX -> PixelFixScreen(activity, back)
        Screen.RAM_APPS -> RamAppsScreen(back)
      }
    }
  }
  if (showBar) BottomBar(top) { t -> stack.clear(); stack.add(Screen.HOME); if (t != Screen.HOME) stack.add(t) }
  }
}

private val tabs = listOf(
  Triple(Screen.HOME, "Check", Icons.Rounded.VerifiedUser),
  Triple(Screen.TOOLS, "Tools", Icons.Rounded.Build),
  Triple(Screen.HISTORY, "History", Icons.Rounded.History),
  Triple(Screen.AI, "AI", Icons.Rounded.AutoAwesome),
)

/** The bottom menu. Shown on the four main pages only, so tests keep the whole screen. */
@Composable
private fun BottomBar(current: Screen, onTab: (Screen) -> Unit) {
  NavigationBar(containerColor = Palette.Card, tonalElevation = 0.dp) {
    tabs.forEach { (screen, label, icon) ->
      NavigationBarItem(
        selected = current == screen,
        onClick = { onTab(screen) },
        icon = { Icon(icon, label) },
        label = { Text(label) },
        colors = NavigationBarItemDefaults.colors(
          selectedIconColor = Palette.Blue, selectedTextColor = Palette.Blue,
          indicatorColor = Palette.Blue.copy(alpha = 0.16f),
          unselectedIconColor = Palette.Sub, unselectedTextColor = Palette.Sub,
        ),
      )
    }
  }
}
