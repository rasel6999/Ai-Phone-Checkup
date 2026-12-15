package com.macwap.phonecheck.check

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.multi.GenericMultipleBarcodeReader

/**
 * Android never lets a normal app read the IMEI, but the number is printed as barcodes on the
 * *#06# screen, the box and the SIM tray sticker. This reads every barcode in a picture and keeps
 * the 15-digit numbers whose check digit is right.
 */
object ImeiScan {

  fun load(c: Context, uri: Uri, maxSide: Int = 2400): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
    c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
  }.getOrNull()

  /** All valid IMEIs found, in the order they appear from top to bottom. */
  fun find(bmp: Bitmap): List<String> {
    val found = LinkedHashMap<String, Float>()
    for (b in listOf(bmp, crop(bmp, top = true), crop(bmp, top = false))) {
      decodeAll(b).forEach { (text, y) -> numbers(text).forEach { n -> if (n !in found) found[n] = y } }
      if (found.size >= 2) break
    }
    return found.entries.sortedBy { it.value }.map { it.key }
  }

  private fun crop(b: Bitmap, top: Boolean): Bitmap {
    val h = b.height / 2
    return Bitmap.createBitmap(b, 0, if (top) 0 else b.height - h, b.width, h)
  }

  private fun decodeAll(b: Bitmap): List<Pair<String, Float>> = runCatching {
    val px = IntArray(b.width * b.height)
    b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
    val bin = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(b.width, b.height, px)))
    val hints = mapOf(
      DecodeHintType.TRY_HARDER to true,
      DecodeHintType.POSSIBLE_FORMATS to listOf(
        BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.CODE_93, BarcodeFormat.ITF,
        BarcodeFormat.EAN_13, BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX,
      ),
    )
    GenericMultipleBarcodeReader(MultiFormatReader()).decodeMultiple(bin, hints).map { r ->
      r.text to (r.resultPoints?.map { it.y }?.average()?.toFloat() ?: 0f)
    }
  }.getOrDefault(emptyList())

  private fun numbers(text: String): List<String> =
    Regex("(?<!\\d)\\d{15}(?!\\d)").findAll(text).map { it.value }
      .filter { Imei.luhnOk(it) && it.toSet().size > 1 }.distinct().toList()
}
