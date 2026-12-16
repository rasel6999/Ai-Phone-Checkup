package com.macwap.phonecheck.report

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.macwap.phonecheck.check.CheckId
import com.macwap.phonecheck.check.CheckItem
import com.macwap.phonecheck.check.Session
import com.macwap.phonecheck.check.Status
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Report {

  fun items(): List<CheckItem> = CheckId.entries.mapNotNull { Session.results[it] }

  fun overallText(items: List<CheckItem>): String {
    val fail = items.count { it.status == Status.FAIL }
    val warn = items.count { it.status == Status.WARN }
    return when {
      items.isEmpty() -> "No tests done yet"
      fail > 0 -> "$fail problem${if (fail > 1) "s" else ""}" + if (warn > 0) ", $warn to check" else ""
      warn > 0 -> "$warn thing${if (warn > 1) "s" else ""} to check"
      else -> "All ${items.size} tests passed"
    }
  }

  private fun stamp() = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(Session.startedAt))

  private fun mark(s: Status) = when (s) { Status.PASS -> "OK"; Status.INFO -> "--"; Status.WARN -> "!"; Status.FAIL -> "XX" }

  /** Short text for the QR code: problems in full, passed tests by name only, so the code stays easy to scan. */
  fun qrText(shop: String): String {
    val items = items()
    return buildString {
      appendLine("AI PHONE CHECKUP REPORT")
      appendLine("${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE}")
      if (Session.imei.isNotBlank()) appendLine("IMEI ${Session.imei}")
      appendLine(stamp())
      appendLine("Result: ${overallText(items)}")
      appendLine("Verdict: ${EasySummary.make(items).verdict.label}")
      items.filter { it.status == Status.FAIL || it.status == Status.WARN }.forEach {
        appendLine("[${mark(it.status)}] ${it.id.title}: ${it.summary.take(70)}")
      }
      val ok = items.filter { it.status == Status.PASS }.joinToString(", ") { it.id.title + if (it.summary == Session.MANUAL_OK) " (manual)" else "" }
      if (ok.isNotEmpty()) appendLine("[OK] $ok")
      if (shop.isNotBlank()) appendLine("Checked by $shop")
      append("Software check only: 'likely' means a hint, not proof.")
    }
  }

  /** Full text report for sharing. */
  fun fullText(shop: String): String = buildString {
    appendLine("AI PHONE CHECKUP REPORT")
    if (shop.isNotBlank()) appendLine("Checked by $shop")
    appendLine("${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}), Android ${Build.VERSION.RELEASE}, patch ${Build.VERSION.SECURITY_PATCH}")
    if (Session.imei.isNotBlank()) appendLine("IMEI: ${Session.imei}")
    appendLine("Date: ${stamp()}")
    appendLine("Result: ${overallText(items())}")
    appendLine()
    append(EasySummary.text(EasySummary.make(items())))
    var group = ""
    items().forEach { item ->
      if (item.id.group != group) { group = item.id.group; appendLine(); appendLine("== $group ==") }
      appendLine("[${mark(item.status)}] ${item.id.title}: ${item.summary}")
      item.details.forEach { appendLine("    - $it") }
    }
    appendLine()
    append("This is a software check. Words like 'likely replaced' are hints, not proof. Some phones don't report every value.")
  }

  fun qrBitmap(text: String, size: Int = 720): Bitmap {
    val hints = mapOf(
      EncodeHintType.CHARACTER_SET to "UTF-8",
      EncodeHintType.MARGIN to 1,
      EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
    )
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
    val px = IntArray(m.width * m.height)
    for (y in 0 until m.height) for (x in 0 until m.width) px[y * m.width + x] = if (m[x, y]) Color.BLACK else Color.WHITE
    return Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.RGB_565)
  }

  fun share(context: Context, text: String, subject: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_SUBJECT, subject)
      putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, subject).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }
}
