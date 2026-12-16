package com.macwap.phonecheck.tools

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date

/**
 * Reads how much RAM each app uses, through the phone's own Wireless debugging.
 * The app pairs once with a code from Settings, then runs "dumpsys meminfo" on the phone itself.
 * Nothing leaves the phone: the connection goes to 127.0.0.1.
 */
object AdbRam {
  enum class State { IDLE, SEARCHING, WAIT_CODE, PAIRING, CONNECTING, READING, READY, ERROR }

  data class AppRam(val pkg: String, val name: String, val kb: Long, val processes: Int, val system: Boolean)

  var state by mutableStateOf(State.IDLE)
  var message by mutableStateOf("")
  var apps by mutableStateOf<List<AppRam>>(emptyList())
  var totalKb by mutableStateOf(0L)
  /** Port of the pairing service once Settings shows a pairing code. */
  var pairPort by mutableStateOf(0)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private const val PREF = "adb"
  private const val CHANNEL = "pairing"
  private const val NOTE_ID = 4711
  private const val ACTION_CODE = "com.macwap.phonecheck.PAIR_CODE"
  private const val KEY_CODE = "code"

  fun supported(): Boolean = Build.VERSION.SDK_INT >= 30

  fun paired(c: Context): Boolean = c.getSharedPreferences(PREF, 0).getBoolean("paired", false)

  // ---------------- key and certificate ----------------

  private class Manager(c: Context) : AbsAdbConnectionManager() {
    private val key: PrivateKey
    private val cert: Certificate

    init {
      setApi(Build.VERSION.SDK_INT)
      val dir = File(c.filesDir, "adb").apply { mkdirs() }
      val keyFile = File(dir, "key.pk8")
      val certFile = File(dir, "cert.der")
      if (keyFile.exists() && certFile.exists()) {
        key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
        cert = CertificateFactory.getInstance("X.509").generateCertificate(certFile.inputStream())
      } else {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val name = X500Name("CN=AI Phone Checkup")
        val now = System.currentTimeMillis()
        val holder = JcaX509v3CertificateBuilder(
          name, BigInteger.valueOf(now), Date(now - 86_400_000L), Date(now + 3650L * 86_400_000L), name, pair.public,
        ).build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private))
        cert = JcaX509CertificateConverter().getCertificate(holder)
        key = pair.private
        keyFile.writeBytes(key.encoded)
        certFile.writeBytes(cert.encoded)
      }
    }

    override fun getPrivateKey(): PrivateKey = key
    override fun getCertificate(): Certificate = cert
    override fun getDeviceName(): String = "AI Phone Checkup"
  }

  @Volatile private var manager: Manager? = null
  private fun manager(c: Context): Manager = manager ?: synchronized(this) { manager ?: Manager(c.applicationContext).also { manager = it } }

  // ---------------- Settings shortcuts ----------------

  /** Opens Developer options, scrolled to Wireless debugging where the phone allows it. */
  fun openWirelessDebugging(c: Context) {
    val tries = listOf(
      Intent("android.settings.WIRELESS_DEBUGGING_SETTINGS"),
      Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":settings:fragment_args_key", "toggle_adb_wireless"),
      Intent(Settings.ACTION_DEVICE_INFO_SETTINGS),
    )
    for (i in tries) if (runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
  }

  fun developerOptionsOn(c: Context): Boolean =
    Settings.Global.getInt(c.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1

  // ---------------- pairing ----------------

  private var nsd: NsdManager? = null
  private var listener: NsdManager.DiscoveryListener? = null
  private var receiver: BroadcastReceiver? = null

  /** Starts looking for the pairing code dialog and shows a notification where the code can be typed. */
  fun startPairing(c: Context) {
    val app = c.applicationContext
    stopSearch()
    state = State.SEARCHING
    pairPort = 0
    message = "Open Wireless debugging and tap Pair device with pairing code"
    listenForCode(app)
    notifySearching(app)
    discover(app, "_adb-tls-pairing._tcp") { port ->
      pairPort = port
      state = State.WAIT_CODE
      message = "Type the 6-digit code from the Settings screen"
      notifyAskCode(app)
    }
  }

  fun pair(c: Context, code: String) {
    val app = c.applicationContext
    val port = pairPort
    if (port == 0) { message = "Open the pairing code screen first"; return }
    state = State.PAIRING
    message = "Pairing…"
    scope.launch {
      val ok = runCatching { manager(app).pair("127.0.0.1", port, code.trim()) }
      if (ok.getOrDefault(false)) {
        app.getSharedPreferences(PREF, 0).edit().putBoolean("paired", true).apply()
        stopSearch()
        notifyDone(app, "Paired. Go back to AI Phone Checkup to see RAM per app.")
        state = State.CONNECTING
        read(app)
      } else {
        state = State.WAIT_CODE
        message = "Pairing failed: " + (ok.exceptionOrNull()?.message ?: "wrong code?") + ". Try the code again."
        notifyAskCode(app, "Wrong code or it expired. Try again.")
      }
    }
  }

  private fun discover(app: Context, type: String, onPort: (Int) -> Unit) {
    val m = app.getSystemService(NsdManager::class.java) ?: return
    nsd = m
    val l = object : NsdManager.DiscoveryListener {
      override fun onDiscoveryStarted(serviceType: String) {}
      override fun onDiscoveryStopped(serviceType: String) {}
      override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { state = State.ERROR; message = "Could not search for Wireless debugging (error $errorCode)" }
      override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
      override fun onServiceLost(info: NsdServiceInfo) {}
      @Suppress("DEPRECATION")
      override fun onServiceFound(info: NsdServiceInfo) {
        runCatching {
          m.resolveService(info, object : NsdManager.ResolveListener {
            override fun onResolveFailed(i: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceResolved(i: NsdServiceInfo) { if (i.port > 0) onPort(i.port) }
          })
        }
      }
    }
    listener = l
    runCatching { m.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l) }
  }

  private fun stopSearch() {
    listener?.let { l -> runCatching { nsd?.stopServiceDiscovery(l) } }
    listener = null
  }

  /** Reads the port of the paired connection from mDNS, connects and reads meminfo. */
  fun refresh(c: Context) {
    val app = c.applicationContext
    if (state == State.READING || state == State.CONNECTING) return
    state = State.CONNECTING
    message = "Connecting to Wireless debugging…"
    scope.launch { read(app) }
  }

  private suspend fun read(app: Context) {
    val m = manager(app)
    if (!m.isConnected) {
      val ok = runCatching { m.connectTls(app, 8_000) }
      if (!ok.getOrDefault(false)) {
        state = State.ERROR
        message = when {
          !developerOptionsOn(app) -> "Developer options are off. Turn them on, then Wireless debugging."
          ok.exceptionOrNull()?.javaClass?.simpleName == "AdbPairingRequiredException" -> {
            app.getSharedPreferences(PREF, 0).edit().putBoolean("paired", false).apply()
            "The phone forgot the pairing. Pair again."
          }
          else -> "Wireless debugging is off or Wi-Fi is not connected. Turn it on and tap Read again."
        }
        return
      }
    }
    state = State.READING
    message = "Reading memory of every app…"
    val out = runCatching { shell(m, "dumpsys meminfo") }
    out.onSuccess { text ->
      val list = parse(app, text)
      apps = list
      totalKb = list.sumOf { it.kb }
      state = State.READY
      message = if (list.isEmpty()) "The phone gave no memory list" else ""
    }.onFailure {
      runCatching { m.disconnect() }
      state = State.ERROR
      message = "Lost the connection: ${it.message ?: it.javaClass.simpleName}. Tap Read again."
    }
  }

  private suspend fun shell(m: AbsAdbConnectionManager, cmd: String): String = withContext(Dispatchers.IO) {
    m.openStream("shell:$cmd").use { s -> s.openInputStream().bufferedReader().readText() }
  }

  /** Stops an app (it can start again by itself later). */
  fun stopApp(c: Context, pkg: String) {
    val app = c.applicationContext
    scope.launch {
      val m = manager(app)
      runCatching { shell(m, "am force-stop $pkg") }
      apps = apps.filter { it.pkg != pkg }
      totalKb = apps.sumOf { it.kb }
    }
  }

  private val line = Regex("""^\s*([\d,]+)K:\s+(\S+)\s+\(pid\s+(\d+)""")

  /** Takes the "Total RSS by process" list (Android 14+) or "Total PSS by process" (older) and groups it by app. */
  private fun parse(c: Context, text: String): List<AppRam> {
    val lines = text.lines()
    val start = lines.indexOfFirst { it.startsWith("Total RSS by process") }.takeIf { it >= 0 }
      ?: lines.indexOfFirst { it.startsWith("Total PSS by process") }
    if (start < 0) return emptyList()
    val pm = c.packageManager
    val byPkg = LinkedHashMap<String, Pair<Long, Int>>()
    for (l in lines.drop(start + 1)) {
      if (l.isBlank()) break
      val m = line.find(l) ?: continue
      val kb = m.groupValues[1].replace(",", "").toLongOrNull() ?: continue
      val pkg = m.groupValues[2].substringBefore(':')
      val old = byPkg[pkg] ?: (0L to 0)
      byPkg[pkg] = (old.first + kb) to (old.second + 1)
    }
    return byPkg.map { (pkg, v) ->
      val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
      AppRam(
        pkg = pkg,
        name = ai?.let { pm.getApplicationLabel(it).toString() } ?: pkg,
        kb = v.first, processes = v.second,
        system = ai == null || (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
      )
    }.sortedByDescending { it.kb }
  }

  // ---------------- notification with a text box for the code ----------------

  private fun channel(app: Context): NotificationManager {
    val nm = app.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel(CHANNEL, "Wireless debugging pairing", NotificationManager.IMPORTANCE_HIGH))
    return nm
  }

  @SuppressLint("MissingPermission")
  private fun notifySearching(app: Context) {
    val n = android.app.Notification.Builder(app, CHANNEL)
      .setSmallIcon(android.R.drawable.ic_dialog_info)
      .setContentTitle("Waiting for the pairing code")
      .setContentText("In Wireless debugging, tap Pair device with pairing code")
      .setOngoing(true).build()
    runCatching { channel(app).notify(NOTE_ID, n) }
  }

  @SuppressLint("MissingPermission")
  private fun notifyAskCode(app: Context, text: String = "Type the 6-digit code shown on the screen") {
    val input = RemoteInput.Builder(KEY_CODE).setLabel("Pairing code").build()
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
    val pi = PendingIntent.getBroadcast(app, 7, Intent(ACTION_CODE).setPackage(app.packageName), flags)
    val action = android.app.Notification.Action.Builder(null, "Enter code", pi).addRemoteInput(input).build()
    val n = android.app.Notification.Builder(app, CHANNEL)
      .setSmallIcon(android.R.drawable.ic_dialog_info)
      .setContentTitle("Pairing code found")
      .setContentText(text)
      .addAction(action).setOngoing(true).build()
    runCatching { channel(app).notify(NOTE_ID, n) }
  }

  @SuppressLint("MissingPermission")
  private fun notifyDone(app: Context, text: String) {
    val n = android.app.Notification.Builder(app, CHANNEL)
      .setSmallIcon(android.R.drawable.ic_dialog_info)
      .setContentTitle("AI Phone Checkup").setContentText(text).setAutoCancel(true).build()
    runCatching { channel(app).notify(NOTE_ID, n) }
  }

  fun cancelPairing(c: Context) {
    stopSearch()
    runCatching { c.getSystemService(NotificationManager::class.java).cancel(NOTE_ID) }
    if (state != State.READY) { state = State.IDLE; message = "" }
  }

  private fun listenForCode(app: Context) {
    if (receiver != null) return
    val r = object : BroadcastReceiver() {
      override fun onReceive(ctx: Context, intent: Intent) {
        val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_CODE)?.toString().orEmpty()
        if (code.isNotBlank()) pair(ctx, code)
      }
    }
    if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, IntentFilter(ACTION_CODE), Context.RECEIVER_NOT_EXPORTED)
    else @Suppress("UnspecifiedRegisterReceiverFlag") app.registerReceiver(r, IntentFilter(ACTION_CODE))
    receiver = r
  }
}
