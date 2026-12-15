package com.macwap.phonecheck.report

import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.CheckItem
import com.macwap.phonecheck.check.Status

/**
 * Plain-language verdict for ordinary buyers, made on the phone from the results (no internet, no AI server).
 * Words stay careful: "likely" problems are hints, not proof.
 */
object EasySummary {

  enum class Verdict(val label: String) {
    NONE("No tests done yet"),
    GOOD("Looks good to buy"),
    CAREFUL("Buy with care"),
    AVOID("Better not to buy"),
  }

  data class Result(val verdict: Verdict, val lines: List<String>)

  /** Problems that alone make a phone a bad buy. */
  private val serious = setOf(CheckId.IDENTITY, CheckId.HARDWARE, CheckId.IMEI, CheckId.TOUCH, CheckId.CHARGING)

  private fun plain(id: CheckId, s: Status): String {
    val bad = s == Status.FAIL
    return when (id) {
      CheckId.IDENTITY -> if (bad) "Google could not confirm this is a genuine phone. It may be fake or modified." else "Could not fully confirm the phone is genuine."
      CheckId.SOFTWARE -> if (bad) "The phone is rooted or runs modified software." else "Something unusual in the software."
      CheckId.IMEI -> if (bad) "The IMEI number is not valid." else "Double-check the IMEI number."
      CheckId.HARDWARE -> if (bad) "The hardware inside does not match this model. It may be a clone." else "Some hardware details do not match."
      CheckId.SCREEN -> if (bad) "The screen has been replaced." else "The screen is likely replaced."
      CheckId.TOUCH -> "Some parts of the touch screen do not respond."
      CheckId.MULTITOUCH -> "Multi-finger touch is not working right."
      CheckId.COLORS -> "Spots, dead pixels or colour problems on the screen."
      CheckId.FINGERPRINT -> "Fingerprint does not work properly."
      CheckId.BATTERY -> if (bad) "Battery is weak and needs replacing soon." else "Battery is not in full health or may be replaced."
      CheckId.LOAD -> "Battery drops fast under load."
      CheckId.CHARGING -> "Problem with the charging port."
      CheckId.SPEAKER -> "Problem with the loudspeaker."
      CheckId.EARPIECE -> "Problem with the call speaker."
      CheckId.MIC -> "Problem with the microphone."
      CheckId.HEADPHONE_LEFT, CheckId.HEADPHONE_RIGHT -> "No sound on one side of the headphones."
      CheckId.HEADSET_MIC -> "Headset microphone does not work."
      CheckId.CAMERA_BACK -> "Problem with the back camera."
      CheckId.CAMERA_FRONT -> "Problem with the front camera."
      CheckId.FLASH -> "Flashlight does not work."
      CheckId.VIBRATION -> "Vibration does not work."
      CheckId.BUTTONS -> "Some buttons do not work."
      CheckId.SENSORS -> "Some sensors do not work."
      CheckId.CONNECTIVITY -> "Problem with SIM, Wi-Fi or Bluetooth."
      CheckId.SETTINGS -> if (bad) "A management or lock app is active on the phone. Ask the seller to remove it." else "Some settings need attention before you buy (lock, accounts or developer options)."
      CheckId.LOCATION -> "GPS did not find satellites."
    }
  }

  fun make(items: List<CheckItem>): Result {
    if (items.isEmpty()) return Result(Verdict.NONE, emptyList())
    val problems = items.filter { it.status == Status.FAIL || it.status == Status.WARN }
      .sortedByDescending { it.status.rank }
    val fails = problems.count { it.status == Status.FAIL }
    val verdict = when {
      problems.any { it.status == Status.FAIL && it.id in serious } || fails >= 3 -> Verdict.AVOID
      problems.isNotEmpty() -> Verdict.CAREFUL
      else -> Verdict.GOOD
    }
    val lines = problems.map { plain(it.id, it.status) }.distinct().toMutableList()
    if (problems.isEmpty()) lines += "All ${items.size} tests done so far are fine."
    val left = CheckId.entries.size - items.size
    if (left > 0) lines += "$left tests not done yet."
    return Result(verdict, lines)
  }

  fun text(r: Result): String = buildString {
    appendLine("Verdict: ${r.verdict.label}")
    r.lines.forEach { appendLine("- $it") }
  }
}
