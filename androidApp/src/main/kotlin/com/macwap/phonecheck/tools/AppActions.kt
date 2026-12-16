package com.macwap.phonecheck.tools

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Uninstall, reinstall from a store, and install an APK file. Android always asks the person to confirm each one. */
object AppActions {

  /** Intent that opens Android's own uninstall question for [pkg]. */
  fun uninstallIntent(pkg: String): Intent =
    Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).putExtra(Intent.EXTRA_RETURN_RESULT, true)

  fun isInstalled(c: Context, pkg: String): Boolean =
    runCatching { c.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)

  /** Opens the app's page in Galaxy Store or Play Store, so a clean copy can be installed from there. */
  fun openInStore(c: Context, pkg: String, galaxy: Boolean) {
    val tries = buildList {
      if (galaxy) add(Intent(Intent.ACTION_VIEW, Uri.parse("samsungapps://ProductDetail/$pkg")))
      add(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).setPackage("com.android.vending"))
      add(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")))
    }
    for (i in tries) if (runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
  }

  fun openPlayStore(c: Context) {
    val i = c.packageManager.getLaunchIntentForPackage("com.android.vending")
      ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps"))
    runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
  }

  fun openAppInfo(c: Context, pkg: String) {
    runCatching { c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
  }

  // ---- APK install ----

  /** Last message about an APK install, shown on the Apps screen. */
  var installMessage by mutableStateOf<String?>(null)
  var installing by mutableStateOf(false)

  fun canInstall(c: Context): Boolean =
    Build.VERSION.SDK_INT < 26 || c.packageManager.canRequestPackageInstalls()

  /** Opens the page where the person allows this app to install apps. */
  fun openInstallPermission(c: Context) {
    runCatching {
      c.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
  }

  private const val ACTION = "com.macwap.phonecheck.INSTALL_RESULT"
  private var receiver: BroadcastReceiver? = null

  /** Copies the chosen APK into an install session. Android then shows its own Install question. */
  suspend fun installApk(c: Context, uri: Uri) {
    val app = c.applicationContext
    installing = true
    installMessage = "Preparing the install…"
    listen(app)
    val ok = withContext(Dispatchers.IO) {
      runCatching {
        val pi = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        val id = pi.createSession(params)
        pi.openSession(id).use { session ->
          app.contentResolver.openInputStream(uri)!!.use { input ->
            session.openWrite("base.apk", 0, -1).use { out -> input.copyTo(out); session.fsync(out) }
          }
          val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
          val pending = PendingIntent.getBroadcast(app, id, Intent(ACTION).setPackage(app.packageName), flags)
          session.commit(pending.intentSender)
        }
      }
    }
    ok.exceptionOrNull()?.let { installing = false; installMessage = "Could not read that file as an app: ${it.message ?: it.javaClass.simpleName}" }
  }

  private fun listen(app: Context) {
    if (receiver != null) return
    val r = object : BroadcastReceiver() {
      override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
          PackageInstaller.STATUS_PENDING_USER_ACTION -> {
            @Suppress("DEPRECATION")
            val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            else intent.getParcelableExtra(Intent.EXTRA_INTENT)
            installMessage = "Confirm the install on the Android screen"
            confirm?.let { runCatching { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
          }
          PackageInstaller.STATUS_SUCCESS -> { installing = false; installMessage = "Installed" }
          PackageInstaller.STATUS_FAILURE_ABORTED -> { installing = false; installMessage = "Install cancelled" }
          else -> {
            installing = false
            installMessage = "Install failed: " + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "unknown reason")
          }
        }
      }
    }
    if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED)
    else @Suppress("UnspecifiedRegisterReceiverFlag") app.registerReceiver(r, IntentFilter(ACTION))
    receiver = r
  }
}
