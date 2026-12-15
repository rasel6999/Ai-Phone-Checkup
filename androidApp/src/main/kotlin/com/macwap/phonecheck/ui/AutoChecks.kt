package com.macwap.phonecheck.ui

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.nfc.NfcManager
import android.os.Build
import android.telephony.TelephonyManager
import android.bluetooth.BluetoothManager
import android.net.wifi.WifiManager
import com.macwap.phonecheck.check.Attestation
import com.macwap.phonecheck.check.BatteryProbe
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.DeviceInfo
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.check.Status
import com.macwap.phonecheck.data.DeviceDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AppState {
  private var db: DeviceDb? = null
  fun db(context: Context): DeviceDb = db ?: DeviceDb(context.applicationContext).also { db = it }

  @Volatile var attestation: Attestation.Result? = null

  fun prefs(context: Context) = context.getSharedPreferences("phonecheck", Context.MODE_PRIVATE)
  fun shopName(context: Context): String = prefs(context).getString("shop", "Mac Technology") ?: ""
  fun setShopName(context: Context, v: String) = prefs(context).edit().putString("shop", v).apply()
}

fun isOnline(context: Context): Boolean {
  val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
  val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
  return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

/** Runs every check that needs no help from the user. */
suspend fun runAutoChecks(context: Context) = withContext(Dispatchers.Default) {
  val db = AppState.db(context)
  val ref = db.forThisPhone()
  val att = withContext(Dispatchers.IO) { Attestation.run(context, isOnline(context)) }
  AppState.attestation = att
  Session.put(Attestation.verdict(att))
  Session.put(DeviceInfo.softwareCheck(context))
  Session.put(DeviceInfo.hardwareCheck(context, ref, att.model))
  val snap = BatteryProbe.snapshot(context)
  Session.put(BatteryProbe.healthCheck(snap, BatteryProbe.designMah(context, ref)))
  Session.put(connectivityCheck(context))
}

fun connectivityCheck(context: Context): com.macwap.phonecheck.check.CheckItem {
  val pm = context.packageManager
  val notes = mutableListOf<String>()
  var status = Status.PASS
  var summary = ""
  val tm = context.getSystemService(TelephonyManager::class.java)
  if (tm != null && pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
    @Suppress("DEPRECATION")
    val slots = if (Build.VERSION.SDK_INT >= 30) tm.activeModemCount else tm.phoneCount
    val states = (0 until slots).map { tm.getSimState(it) }
    val ready = states.count { it == TelephonyManager.SIM_STATE_READY }
    notes += "SIM slots: $slots, SIM ready: $ready"
    if (states.any { it == TelephonyManager.SIM_STATE_NETWORK_LOCKED }) {
      status = Status.WARN; summary = "SIM is network locked: phone is carrier-locked"
    } else if (states.any { it == TelephonyManager.SIM_STATE_CARD_IO_ERROR }) {
      status = Status.WARN; summary = "SIM card error: check SIM tray or SIM reader"
    } else if (ready == 0) {
      status = Status.INFO; summary = "No SIM detected: insert a SIM to test the SIM reader"
    } else summary = "SIM works ($ready of $slots), "
    if (ready > 0) {
      val op = tm.networkOperatorName
      if (!op.isNullOrBlank()) notes += "Network: $op"
    }
  } else { notes += "No mobile network support"; status = Status.INFO; summary = "No mobile network" }
  val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
  notes += "Wi-Fi: " + when { wifi == null -> "not supported"; wifi.isWifiEnabled -> "on"; else -> "off" }
  val bt = context.getSystemService(BluetoothManager::class.java)?.adapter
  notes += "Bluetooth: " + if (bt == null) "not supported" else runCatching { if (bt.isEnabled) "on" else "off" }.getOrDefault("present")
  val nfc = context.getSystemService(NfcManager::class.java)?.defaultAdapter
  notes += "NFC: " + when { nfc == null -> "not supported"; nfc.isEnabled -> "on"; else -> "off" }
  notes += "Tip: connect to Wi-Fi and pair a Bluetooth device to be sure both radios work."
  if (status == Status.PASS) summary += "Wi-Fi, Bluetooth present"
  return com.macwap.phonecheck.check.CheckItem(CheckId.CONNECTIVITY, status, summary, notes)
}
