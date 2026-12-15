package com.macwap.phonecheck.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Serverless AI: the phone talks straight to an OpenAI-compatible API with the key the shop types in.
 * The key is never in the APK or the repo; it lives only in this app's private storage on this phone.
 */
object AiClient {

  const val DEFAULT_URL = "https://api.openai.com/v1"
  const val DEFAULT_MODEL = "gpt-4o-mini"

  data class Settings(val baseUrl: String, val key: String, val model: String) {
    val ready get() = key.isNotBlank() && baseUrl.startsWith("https://") && model.isNotBlank()
  }

  private fun prefs(c: Context) = c.getSharedPreferences("ai", Context.MODE_PRIVATE)

  fun load(c: Context) = prefs(c).let {
    Settings(
      it.getString("url", DEFAULT_URL) ?: DEFAULT_URL,
      it.getString("key", "") ?: "",
      it.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL,
    )
  }

  fun save(c: Context, s: Settings) = prefs(c).edit()
    .putString("url", s.baseUrl.trim().trimEnd('/'))
    .putString("key", s.key.trim())
    .putString("model", s.model.trim())
    .apply()

  /** One chat message. `imageJpeg` is attached to a user message when set. */
  data class Msg(val role: String, val text: String, val imageJpeg: ByteArray? = null)

  /** Blocking call; run it off the main thread. Returns the answer or throws with a readable message. */
  fun chat(s: Settings, messages: List<Msg>): String {
    require(s.ready) { "Add your API key in AI settings first." }
    val arr = JSONArray()
    messages.forEach { m ->
      val obj = JSONObject().put("role", m.role)
      if (m.imageJpeg == null) obj.put("content", m.text)
      else obj.put("content", JSONArray()
        .put(JSONObject().put("type", "text").put("text", m.text))
        .put(JSONObject().put("type", "image_url").put("image_url", JSONObject()
          .put("url", "data:image/jpeg;base64," + Base64.encodeToString(m.imageJpeg, Base64.NO_WRAP)))))
      arr.put(obj)
    }
    val body = JSONObject().put("model", s.model).put("messages", arr).toString()

    val conn = URL(s.baseUrl.trimEnd('/') + "/chat/completions").openConnection() as HttpURLConnection
    try {
      conn.requestMethod = "POST"
      conn.connectTimeout = 20_000
      conn.readTimeout = 90_000
      conn.doOutput = true
      conn.setRequestProperty("Content-Type", "application/json")
      conn.setRequestProperty("Authorization", "Bearer ${s.key}")
      conn.outputStream.use { it.write(body.toByteArray()) }
      val code = conn.responseCode
      val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
      if (code !in 200..299) {
        val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }.getOrNull()
        throw IllegalStateException(when (code) {
          401 -> "The API key was not accepted (401)."
          429 -> "Limit reached or no credit on this key (429). ${msg ?: ""}".trim()
          else -> "AI error $code. ${msg ?: text.take(200)}".trim()
        })
      }
      return JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content").trim()
    } finally {
      conn.disconnect()
    }
  }

  /** Reads a photo, shrinks it to at most `max` px on the long side and returns JPEG bytes. */
  fun photoJpeg(c: Context, uri: Uri, max: Int = 1280): ByteArray? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= max) sample *= 2
    val bmp = c.contentResolver.openInputStream(uri)?.use {
      BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    val scale = max.toFloat() / maxOf(bmp.width, bmp.height)
    val out = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
    ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
  }.getOrNull()
}
