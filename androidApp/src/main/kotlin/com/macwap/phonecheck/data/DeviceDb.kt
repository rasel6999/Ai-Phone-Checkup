package com.macwap.phonecheck.data

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What an original phone of one model should look like. */
data class DeviceRef(
  val models: List<String>,
  val name: String,
  val panel: String? = null,          // OLED or LCD
  val maxHz: Int? = null,
  val hdr: Boolean? = null,
  val fingerprint: String? = null,    // under_display, side, rear, none
  val batteryMah: Int? = null,
  val socHints: List<String> = emptyList(),
  val touchIc: List<String> = emptyList(),
  val cameras: Int? = null,
  val verified: Boolean = false,      // true = saved from a known-original phone
  val source: String = "bundled",     // bundled or shop
) {
  fun matches(model: String): Boolean = models.any { p ->
    model.equals(p, ignoreCase = true) ||
      (p.startsWith("SM-", ignoreCase = true) && model.startsWith(p, ignoreCase = true))
  }

  fun toJson(): JSONObject = JSONObject().apply {
    put("models", JSONArray(models))
    put("name", name)
    panel?.let { put("panel", it) }
    maxHz?.let { put("maxHz", it) }
    hdr?.let { put("hdr", it) }
    fingerprint?.let { put("fingerprint", it) }
    batteryMah?.let { put("batteryMah", it) }
    put("socHints", JSONArray(socHints))
    put("touchIc", JSONArray(touchIc))
    cameras?.let { put("cameras", it) }
    put("verified", verified)
  }

  companion object {
    fun fromJson(o: JSONObject, source: String) = DeviceRef(
      models = o.optJSONArray("models").strings(),
      name = o.optString("name"),
      panel = o.optString("panel").ifBlank { null },
      maxHz = o.optInt("maxHz", 0).takeIf { it > 0 },
      hdr = if (o.has("hdr")) o.optBoolean("hdr") else null,
      fingerprint = o.optString("fingerprint").ifBlank { null },
      batteryMah = o.optInt("batteryMah", 0).takeIf { it > 0 },
      socHints = o.optJSONArray("socHints").strings(),
      touchIc = o.optJSONArray("touchIc").strings(),
      cameras = o.optInt("cameras", 0).takeIf { it > 0 },
      verified = o.optBoolean("verified", source == "shop"),
      source = source,
    )
  }
}

data class TacRef(val tac: String, val name: String, val source: String)

private fun JSONArray?.strings(): List<String> =
  if (this == null) emptyList() else (0 until length()).map { getString(it) }.filter { it.isNotBlank() }

/**
 * Bundled examples from assets/devices.json plus the shop's own references saved on this phone
 * (files/shop_devices.json). Shop entries win over bundled ones for the same model.
 */
class DeviceDb(private val context: Context) {
  private val shopFile get() = File(context.filesDir, "shop_devices.json")

  @Volatile private var cache: Pair<List<DeviceRef>, List<TacRef>>? = null

  private fun load(): Pair<List<DeviceRef>, List<TacRef>> {
    cache?.let { return it }
    val devices = mutableListOf<DeviceRef>()
    val tacs = mutableListOf<TacRef>()
    fun read(text: String, source: String) {
      val root = JSONObject(text)
      root.optJSONArray("devices")?.let { a -> for (i in 0 until a.length()) devices += DeviceRef.fromJson(a.getJSONObject(i), source) }
      root.optJSONArray("tac")?.let { a ->
        for (i in 0 until a.length()) {
          val o = a.getJSONObject(i)
          val tac = o.optString("tac")
          if (tac.length == 8) tacs += TacRef(tac, o.optString("name"), source)
        }
      }
    }
    runCatching { read(shopFile.readText(), "shop") }
    runCatching { read(context.assets.open("devices.json").bufferedReader().use { it.readText() }, "bundled") }
    return (devices to tacs).also { cache = it }
  }

  val all: List<DeviceRef> get() = load().first

  fun forThisPhone(): DeviceRef? = forModel(Build.MODEL)

  fun forModel(model: String): DeviceRef? = all.firstOrNull { it.matches(model) }

  fun tac(tac: String): TacRef? = load().second.firstOrNull { it.tac == tac }

  fun shopCount(): Int = all.count { it.source == "shop" }

  /** Saves (or replaces) the reference for this model in the shop database. */
  fun saveShopRef(ref: DeviceRef, tac: String?) {
    val root = runCatching { JSONObject(shopFile.readText()) }.getOrElse { JSONObject().put("version", 1) }
    val old = root.optJSONArray("devices") ?: JSONArray()
    val kept = JSONArray()
    for (i in 0 until old.length()) {
      val o = old.getJSONObject(i)
      if (!DeviceRef.fromJson(o, "shop").models.any { m -> ref.models.any { it.equals(m, true) } }) kept.put(o)
    }
    kept.put(ref.toJson())
    root.put("devices", kept)
    if (tac != null && tac.length == 8) {
      val tacs = root.optJSONArray("tac") ?: JSONArray()
      val keptTac = JSONArray()
      for (i in 0 until tacs.length()) if (tacs.getJSONObject(i).optString("tac") != tac) keptTac.put(tacs.getJSONObject(i))
      keptTac.put(JSONObject().put("tac", tac).put("name", ref.name))
      root.put("tac", keptTac)
    }
    shopFile.writeText(root.toString(1))
    cache = null
  }

  fun exportShopJson(): String = runCatching { shopFile.readText() }.getOrDefault("{\"version\":1,\"devices\":[],\"tac\":[]}")

  /** Merges a JSON file from another shop phone. Returns how many devices were added. */
  fun importShopJson(text: String): Int {
    val incoming = JSONObject(text)
    val list = incoming.optJSONArray("devices") ?: return 0
    var n = 0
    for (i in 0 until list.length()) {
      saveShopRef(DeviceRef.fromJson(list.getJSONObject(i), "shop").copy(verified = true, source = "shop"), null); n++
    }
    incoming.optJSONArray("tac")?.let { t ->
      val root = runCatching { JSONObject(shopFile.readText()) }.getOrElse { JSONObject().put("version", 1) }
      val tacs = root.optJSONArray("tac") ?: JSONArray()
      val known = (0 until tacs.length()).map { tacs.getJSONObject(it).optString("tac") }.toMutableSet()
      for (i in 0 until t.length()) {
        val o = t.getJSONObject(i)
        if (o.optString("tac").length == 8 && known.add(o.optString("tac"))) tacs.put(o)
      }
      root.put("tac", tacs)
      shopFile.writeText(root.toString(1))
      cache = null
    }
    return n
  }
}
