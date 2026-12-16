package com.macwap.phonecheck.check

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshots.SnapshotStateMap

enum class Status(val label: String, val rank: Int) {
  PASS("OK", 0),
  INFO("Info", 1),
  WARN("Check", 2),
  FAIL("Problem", 3),
}

/** One line of the final report. */
data class CheckItem(
  val id: CheckId,
  val status: Status,
  val summary: String,
  val details: List<String> = emptyList(),
)

/** Fixed order of the report. */
enum class CheckId(val title: String, val group: String) {
  IDENTITY("Official device (key attestation)", "Identity"),
  SOFTWARE("Software and root", "Identity"),
  IMEI("IMEI", "Identity"),
  HARDWARE("Hardware matches model", "Identity"),
  SETTINGS("Security and settings", "Identity"),
  SCREEN("Screen original", "Display"),
  TOUCH("Touch grid", "Display"),
  MULTITOUCH("Multi-touch", "Display"),
  COLORS("Dead pixels and colours", "Display"),
  FINGERPRINT("Fingerprint", "Display"),
  BATTERY("Battery health", "Battery"),
  LOAD("Battery load test", "Battery"),
  CHARGING("Charging port", "Battery"),
  SPEAKER("Loudspeaker", "Sound"),
  EARPIECE("Earpiece", "Sound"),
  MIC("Microphone", "Sound"),
  HEADPHONE_LEFT("Headphone left", "Sound"),
  HEADPHONE_RIGHT("Headphone right", "Sound"),
  HEADSET_MIC("Headset microphone", "Sound"),
  CAMERA_BACK("Back camera", "Camera"),
  CAMERA_FRONT("Front camera", "Camera"),
  FLASH("Flashlight", "Camera"),
  VIBRATION("Vibration", "Other"),
  BUTTONS("Buttons", "Other"),
  SENSORS("Sensors", "Other"),
  CONNECTIVITY("SIM, Wi-Fi, Bluetooth, NFC", "Other"),
  LOCATION("GPS and location", "Other"),
}

/** Results of the current check. Lives for the whole process so screens can come and go. */
object Session {
  val results: SnapshotStateMap<CheckId, CheckItem> = mutableStateMapOf()
  var imei: String = ""
  var startedAt: Long = System.currentTimeMillis()

  fun put(item: CheckItem) { results[item.id] = item; autoIds -= item.id }

  fun put(id: CheckId, status: Status, summary: String, details: List<String> = emptyList()) =
    put(CheckItem(id, status, summary, details))

  /** Summary text of a result the person approved by hand. */
  const val MANUAL_OK = "Approved by hand"
  private val beforeApproval = mutableMapOf<CheckId, CheckItem?>()

  fun isManual(id: CheckId): Boolean = results[id]?.summary == MANUAL_OK

  /** Marks a test OK by hand and remembers what it was, so a double tap can undo it. */
  fun approve(id: CheckId) {
    val old = results[id]
    if (old?.summary == MANUAL_OK) return
    beforeApproval[id] = old
    put(CheckItem(id, Status.PASS, MANUAL_OK,
      listOfNotNull(old?.let { "Before approval: ${it.status.label}, ${it.summary}" }) + (old?.details ?: emptyList())))
  }

  /** Takes a hand approval back: the earlier result returns, or the test goes back to not run. */
  fun undoApprove(id: CheckId) {
    if (!isManual(id)) return
    val old = beforeApproval.remove(id)
    if (old == null) results.remove(id) else results[id] = old
  }

  fun clear() {
    results.clear()
    beforeApproval.clear()
    autoIds.clear()
    imei = ""
    startedAt = System.currentTimeMillis()
  }

  /** Saves an automatic result unless the user already gave one by hand. */
  fun putAuto(item: CheckItem) { if (results[item.id] == null || item.id in autoIds) { results[item.id] = item; autoIds += item.id } }
  private val autoIds = mutableSetOf<CheckId>()
  fun manual(id: CheckId) { autoIds -= id }

  fun overall(): Status = results.values.maxByOrNull { it.status.rank }?.status ?: Status.INFO
}
