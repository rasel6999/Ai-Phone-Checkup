package com.macwap.phonecheck.check

import android.os.Build
import com.macwap.phonecheck.data.DeviceDb

/**
 * Android 10+ doesn't let normal apps read the IMEI, so the user types it from *#06#.
 * We can check that it is well-formed and, from the shop's own TAC list, which model it belongs to.
 * Blacklist/stolen status needs a paid GSMA service and is not checked here.
 */
object Imei {

  fun luhnOk(imei: String): Boolean {
    if (imei.length != 15 || !imei.all { it.isDigit() }) return false
    var sum = 0
    imei.reversed().forEachIndexed { i, c ->
      var d = c - '0'
      if (i % 2 == 1) { d *= 2; if (d > 9) d -= 9 }
      sum += d
    }
    return sum % 10 == 0
  }

  private fun reportingBody(prefix: String) = when (prefix) {
    "01" -> "PTCRB (USA)"
    "35" -> "BABT (UK), used by many brands"
    "86" -> "TAF (China)"
    "99" -> "GHA (global)"
    else -> "code $prefix"
  }

  private val knownFake = setOf("000000000000000", "123456789012347", "111111111111116", "004999010640000", "012345678901237")

  fun check(imei1: String, imei2: String, db: DeviceDb): CheckItem {
    val a = imei1.filter { it.isDigit() }
    val b = imei2.filter { it.isDigit() }
    if (a.isEmpty()) return CheckItem(CheckId.IMEI, Status.INFO, "Not entered")
    val notes = mutableListOf<String>()
    var status = Status.PASS
    var headline = "IMEI is valid"
    fun raise(s: Status, msg: String) { notes += msg; if (s.rank > status.rank) { status = s; headline = msg } }

    for ((label, v) in listOf("IMEI 1" to a, "IMEI 2" to b).filter { it.second.isNotEmpty() }) {
      when {
        v.length != 15 -> raise(Status.FAIL, "$label has ${v.length} digits, must be 15")
        v in knownFake || v.toSet().size == 1 -> raise(Status.FAIL, "$label is a known fake/placeholder number: the IMEI was likely changed")
        !luhnOk(v) -> raise(Status.FAIL, "$label check digit is wrong: not a real IMEI, likely changed or typed wrong")
        else -> {
          notes += "$label ${v.take(8)}-${v.drop(8)}: check digit OK, issued by ${reportingBody(v.take(2))}"
          val tac = db.tac(v.take(8))
          if (tac != null) {
            val modelHit = db.forModel(Build.MODEL)?.name
            if (modelHit != null && !tac.name.equals(modelHit, true)) {
              raise(Status.WARN, "$label belongs to ${tac.name} (shop list), but this phone is $modelHit: IMEI may be changed")
            } else notes += "$label model in shop list: ${tac.name}"
          } else notes += "$label model (TAC ${v.take(8)}) not in the shop list yet"
        }
      }
    }
    if (a.length == 15 && b.length == 15 && a.take(8) != b.take(8)) {
      notes += "IMEI 1 and 2 have different TACs. Usually they match on dual-SIM phones, but not always"
    }
    notes += "Compare with the IMEI on the box and the SIM tray sticker."
    notes += "Stolen/blacklist status is not checked (needs a paid GSMA service)."
    return CheckItem(CheckId.IMEI, status, headline, notes)
  }
}
