package com.macwap.phonecheck.check

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** GPS receiver test: counts satellites and waits for a fix. */
object LocationCheck {

  data class Progress(val seen: Int, val used: Int, val seconds: Int, val fix: Boolean)

  fun hasPermission(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

  @SuppressLint("MissingPermission")
  suspend fun run(c: Context, timeoutSec: Int = 45, onProgress: (Progress) -> Unit = {}): CheckItem {
    val lm = c.getSystemService(LocationManager::class.java)
      ?: return CheckItem(CheckId.LOCATION, Status.INFO, "No location hardware")
    if (!c.packageManager.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS))
      return CheckItem(CheckId.LOCATION, Status.INFO, "This phone has no GPS")
    if (!hasPermission(c)) return CheckItem(CheckId.LOCATION, Status.INFO, "Location permission not given: allow it to test GPS")
    if (!SettingsCheck.locationOn(c)) return CheckItem(CheckId.LOCATION, Status.WARN, "Location is turned off: turn it on to test GPS")

    val main = Handler(Looper.getMainLooper())
    var seen = 0; var used = 0; var best = 0f; var fix: Location? = null
    val constellations = mutableSetOf<String>()
    val start = SystemClock.elapsedRealtime()
    val gnss = object : GnssStatus.Callback() {
      override fun onSatelliteStatusChanged(s: GnssStatus) {
        seen = maxOf(seen, s.satelliteCount)
        var u = 0
        for (i in 0 until s.satelliteCount) {
          if (s.usedInFix(i)) u++
          best = maxOf(best, s.getCn0DbHz(i))
          constellations += when (s.getConstellationType(i)) {
            GnssStatus.CONSTELLATION_GPS -> "GPS"; GnssStatus.CONSTELLATION_GLONASS -> "GLONASS"
            GnssStatus.CONSTELLATION_BEIDOU -> "BeiDou"; GnssStatus.CONSTELLATION_GALILEO -> "Galileo"
            GnssStatus.CONSTELLATION_QZSS -> "QZSS"; GnssStatus.CONSTELLATION_IRNSS -> "NavIC"
            else -> "Other"
          }
        }
        used = maxOf(used, u)
      }
    }
    val listener = LocationListener { fix = it }
    try {
      lm.registerGnssStatusCallback(gnss, main)
      lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
      withTimeoutOrNull(timeoutSec * 1000L) {
        while (fix == null) {
          delay(500)
          val sec = ((SystemClock.elapsedRealtime() - start) / 1000).toInt()
          onProgress(Progress(seen, used, sec, false))
          if (seen >= 4 && sec >= 20 && used == 0 && best < 20f) break // weak signal indoors: satellites seen is enough
        }
      }
    } finally {
      runCatching { lm.removeUpdates(listener) }
      runCatching { lm.unregisterGnssStatusCallback(gnss) }
    }
    val sec = ((SystemClock.elapsedRealtime() - start) / 1000).toInt()
    onProgress(Progress(seen, used, sec, fix != null))
    val notes = buildList {
      add("Satellites seen: $seen, used for fix: $used")
      if (constellations.isNotEmpty()) add("Systems: ${constellations.sorted().joinToString()}")
      if (best > 0) add("Best signal: ${best.toInt()} dB-Hz")
      fix?.let { add("Accuracy: about ${it.accuracy.toInt()} m") }
    }
    return when {
      fix != null -> CheckItem(CheckId.LOCATION, Status.PASS, "GPS works: location found in $sec s ($used satellites)", notes)
      seen > 0 -> CheckItem(CheckId.LOCATION, Status.PASS, "GPS receiver works: $seen satellites seen (no fix indoors)", notes)
      else -> CheckItem(CheckId.LOCATION, Status.WARN, "No satellites seen in $sec s: try again near a window or outside", notes)
    }
  }
}
