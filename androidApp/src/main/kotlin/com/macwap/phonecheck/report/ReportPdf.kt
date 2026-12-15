package com.macwap.phonecheck.report

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/** A4 PDF of a report, for sharing and printing. */
object ReportPdf {
  private const val W = 595
  private const val H = 842
  private const val M = 40

  fun build(context: Context, title: String, text: String, qrText: String?, fileName: String): File {
    val doc = PdfDocument()
    val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.5f; color = Color.BLACK }
    val head = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; color = Color.BLACK; typeface = Typeface.DEFAULT_BOLD }
    val small = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f; color = Color.DKGRAY }
    val width = W - 2 * M
    val layout = StaticLayout.Builder.obtain(text, 0, text.length, body, width).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
    val qr: Bitmap? = qrText?.let { runCatching { Report.qrBitmap(it, 360) }.getOrNull() }

    var line = 0
    var pageNo = 1
    do {
      val page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
      val c = page.canvas
      var top = M.toFloat()
      if (pageNo == 1) {
        c.drawText(title, M.toFloat(), top + 20, head)
        top += 34
        if (qr != null) {
          val s = 150
          c.drawBitmap(qr, null, Rect(W - M - s, M, W - M, M + s), null)
          c.drawText("Scan for a short summary", (W - M - s).toFloat(), (M + s + 12).toFloat(), small)
          top = maxOf(top, (M + s + 24).toFloat())
        }
      }
      val bottom = H - M - 16
      val startY = layout.getLineTop(line)
      var end = line
      while (end < layout.lineCount && layout.getLineBottom(end) - startY <= bottom - top) end++
      if (end == line && line < layout.lineCount) end = line + 1  // always move on
      if (end > line) {
        c.save()
        c.translate(M.toFloat(), top - startY)
        c.clipRect(0, startY, width, layout.getLineBottom(end - 1))
        layout.draw(c)
        c.restore()
      }
      c.drawText("AI Phone Checkup  ·  page $pageNo", M.toFloat(), (H - M).toFloat(), small)
      doc.finishPage(page)
      line = end
      pageNo++
    } while (line < layout.lineCount)
    val dir = File(context.cacheDir, "share").also { it.mkdirs() }
    val file = File(dir, fileName)
    FileOutputStream(file).use { doc.writeTo(it) }
    doc.close()
    return file
  }

  fun share(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
      type = "application/pdf"
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share report PDF").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }

  /** Opens the system print dialog (printer or "Save as PDF"). Needs an Activity context. */
  fun print(context: Context, file: File, jobName: String) {
    val pm = context.getSystemService(PrintManager::class.java) ?: return
    pm.print(jobName, object : PrintDocumentAdapter() {
      override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, cancel: CancellationSignal?, cb: LayoutResultCallback, extras: Bundle?) {
        if (cancel?.isCanceled == true) { cb.onLayoutCancelled(); return }
        cb.onLayoutFinished(PrintDocumentInfo.Builder(file.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
      }
      override fun onWrite(pages: Array<out PageRange>?, dest: ParcelFileDescriptor, cancel: CancellationSignal?, cb: WriteResultCallback) {
        runCatching {
          FileInputStream(file).use { i -> FileOutputStream(dest.fileDescriptor).use { o -> i.copyTo(o) } }
        }.onSuccess { cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }
          .onFailure { cb.onWriteFailed(it.message) }
      }
    }, PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build())
  }
}
