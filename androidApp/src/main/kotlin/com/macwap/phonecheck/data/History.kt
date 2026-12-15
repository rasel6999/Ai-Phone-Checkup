package com.macwap.phonecheck.data

import android.content.Context
import android.os.Build
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.check.Status
import com.macwap.phonecheck.report.EasySummary
import com.macwap.phonecheck.report.Report
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Saved reports, one small JSON file each, in the app's private storage. */
object History {

  data class Entry(
    val id: Long,           // when the check started; one entry per checked phone
    val savedAt: Long,
    val phone: String,
    val imei: String,
    val verdict: String,
    val overall: String,    // PASS / WARN / FAIL / INFO
    val result: String,
    val shop: String,
    val fullText: String,
    val qrText: String,
    val lines: List<String>, // "STATUS|title|summary"
  ) {
    val status get() = runCatching { Status.valueOf(overall) }.getOrDefault(Status.INFO)
  }

  private fun dir(c: Context) = File(c.filesDir, "history").also { it.mkdirs() }

  /** Saves the current check. Saving the same phone again replaces its entry. */
  fun saveCurrent(c: Context, shop: String): Entry? {
    val items = Report.items()
    if (items.isEmpty()) return null
    val e = Entry(
      id = Session.startedAt,
      savedAt = System.currentTimeMillis(),
      phone = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}",
      imei = Session.imei,
      verdict = EasySummary.make(items).verdict.label,
      overall = Session.overall().name,
      result = Report.overallText(items),
      shop = shop,
      fullText = Report.fullText(shop),
      qrText = Report.qrText(shop),
      lines = items.map { "${it.status.name}|${it.id.title}|${it.summary}" },
    )
    val o = JSONObject()
      .put("id", e.id).put("savedAt", e.savedAt).put("phone", e.phone).put("imei", e.imei)
      .put("verdict", e.verdict).put("overall", e.overall).put("result", e.result).put("shop", e.shop)
      .put("fullText", e.fullText).put("qrText", e.qrText).put("lines", JSONArray(e.lines))
    File(dir(c), "${e.id}.json").writeText(o.toString())
    return e
  }

  fun list(c: Context): List<Entry> = dir(c).listFiles { f -> f.name.endsWith(".json") }.orEmpty()
    .mapNotNull { f -> runCatching { parse(JSONObject(f.readText())) }.getOrNull() }
    .sortedByDescending { it.savedAt }

  fun delete(c: Context, id: Long) { File(dir(c), "$id.json").delete() }

  private fun parse(o: JSONObject): Entry {
    val arr = o.optJSONArray("lines") ?: JSONArray()
    return Entry(
      o.getLong("id"), o.optLong("savedAt"), o.optString("phone"), o.optString("imei"), o.optString("verdict"),
      o.optString("overall", "INFO"), o.optString("result"), o.optString("shop"), o.optString("fullText"),
      o.optString("qrText"), (0 until arr.length()).map { arr.getString(it) },
    )
  }
}
