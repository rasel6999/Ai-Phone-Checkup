package com.macwap.phonecheck.check

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec

/**
 * Android key attestation. The phone's secure chip (TEE or StrongBox) signs a statement about
 * itself: is the bootloader locked, is the software verified, which brand/model it is. The
 * certificate chain must end at Google's attestation root, so a fake phone or a modified ROM
 * can't simply make it up. Works offline; the revocation list is checked when online.
 */
object Attestation {

  data class Result(
    val error: String? = null,
    val securityLevel: String = "-",
    val attestationVersion: Int = 0,
    val chainLength: Int = 0,
    val chainValid: Boolean = false,
    val googleRoot: Boolean = false,
    val challengeOk: Boolean = false,
    val revoked: List<String>? = null,   // null = not checked (offline)
    val deviceLocked: Boolean? = null,
    val bootState: String? = null,
    val osVersion: Int? = null,
    val osPatch: Int? = null,
    val brand: String? = null,
    val device: String? = null,
    val product: String? = null,
    val manufacturer: String? = null,
    val model: String? = null,
    val idAttestation: Boolean = false,
  )

  private const val OID = "1.3.6.1.4.1.11129.2.1.17"
  private const val ALIAS = "phonecheck_attestation"

  fun run(context: Context, online: Boolean): Result {
    val challenge = ByteArray(32).also { SecureRandom().nextBytes(it) }
    val chain = try {
      generate(challenge, withIds = Build.VERSION.SDK_INT >= 31)
    } catch (e: Throwable) {
      try { generate(challenge, withIds = false) } catch (e2: Throwable) {
        return Result(error = "This phone could not create an attestation (${e2.javaClass.simpleName})")
      }
    }
    if (chain.isEmpty()) return Result(error = "No certificate chain returned")

    val chainValid = runCatching {
      for (i in 0 until chain.size - 1) chain[i].verify(chain[i + 1].publicKey)
      chain.last().verify(chain.last().publicKey)
      true
    }.getOrDefault(false)

    val rootKeys = googleRoots(context, online).map { it.publicKey.encoded.toList() }
    val googleRoot = rootKeys.any { it == chain.last().publicKey.encoded.toList() }

    val revoked = if (online) runCatching { revokedSerials(chain) }.getOrNull() else null

    val ext = chain.firstNotNullOfOrNull { it.getExtensionValue(OID) }
      ?: return Result(error = "Certificate has no attestation data", chainLength = chain.size,
        chainValid = chainValid, googleRoot = googleRoot, revoked = revoked)

    return try {
      val desc = Der.parse(Der.parse(ext).content)  // extension value is an OCTET STRING around the KeyDescription
      val f = desc.children()
      val version = f[0].int().toInt()
      val level = when (f[1].int().toInt()) { 0 -> "Software"; 1 -> "TEE (secure chip area)"; 2 -> "StrongBox (separate secure chip)"; else -> "Unknown" }
      val ch = f[4].content
      val sw = f[6].children().associateBy { it.tag }
      val hw = f[7].children().associateBy { it.tag }
      fun field(tag: Int) = hw[tag] ?: sw[tag]
      fun str(tag: Int) = field(tag)?.inner()?.content?.let { String(it, Charsets.UTF_8) }
      fun num(tag: Int) = field(tag)?.inner()?.int()?.toInt()
      val rot = field(704)?.inner()?.children()
      Result(
        securityLevel = level,
        attestationVersion = version,
        chainLength = chain.size,
        chainValid = chainValid,
        googleRoot = googleRoot,
        challengeOk = ch.contentEquals(challenge),
        revoked = revoked,
        deviceLocked = rot?.getOrNull(1)?.bool(),
        bootState = rot?.getOrNull(2)?.int()?.toInt()?.let {
          when (it) { 0 -> "Verified"; 1 -> "Self-signed"; 2 -> "Unverified"; 3 -> "Failed"; else -> "Unknown" }
        },
        osVersion = num(705),
        osPatch = num(706),
        brand = str(710), device = str(711), product = str(712), manufacturer = str(716), model = str(717),
        idAttestation = field(717) != null,
      )
    } catch (e: Throwable) {
      Result(error = "Could not read attestation data (${e.javaClass.simpleName})", chainLength = chain.size,
        chainValid = chainValid, googleRoot = googleRoot, revoked = revoked)
    }
  }

  private fun generate(challenge: ByteArray, withIds: Boolean): List<X509Certificate> {
    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    runCatching { ks.deleteEntry(ALIAS) }
    val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
      .setDigests(KeyProperties.DIGEST_SHA256)
      .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
      .setAttestationChallenge(challenge)
    if (withIds && Build.VERSION.SDK_INT >= 31) spec.setDevicePropertiesAttestationIncluded(true)
    KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
      initialize(spec.build())
      generateKeyPair()
    }
    val chain = ks.getCertificateChain(ALIAS)?.map { it as X509Certificate } ?: emptyList()
    runCatching { ks.deleteEntry(ALIAS) }
    return chain
  }

  private fun googleRoots(context: Context, online: Boolean): List<X509Certificate> {
    val cf = CertificateFactory.getInstance("X.509")
    fun parse(json: String) = JSONArray(json).let { a ->
      (0 until a.length()).mapNotNull { i ->
        runCatching { cf.generateCertificate(ByteArrayInputStream(a.getString(i).toByteArray())) as X509Certificate }.getOrNull()
      }
    }
    val bundled = runCatching {
      parse(context.assets.open("google_attestation_roots.json").bufferedReader().use { it.readText() })
    }.getOrDefault(emptyList())
    val fresh = if (online) runCatching { parse(httpGet("https://android.googleapis.com/attestation/root")) }.getOrDefault(emptyList()) else emptyList()
    return bundled + fresh
  }

  private fun revokedSerials(chain: List<X509Certificate>): List<String> {
    val entries = JSONObject(httpGet("https://android.googleapis.com/attestation/status")).getJSONObject("entries")
    return chain.map { it.serialNumber.toString(16).lowercase() }.filter { entries.has(it) }
  }

  private fun httpGet(url: String): String {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 8000; c.readTimeout = 15000
    c.setRequestProperty("Cache-Control", "max-age=0")
    return try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
  }

  fun verdict(r: Result): CheckItem {
    val notes = mutableListOf<String>()
    if (r.error != null) {
      return CheckItem(CheckId.IDENTITY, Status.WARN, "Couldn't check: ${r.error}",
        listOf("Old or uncertified phones may not support key attestation. Without it the phone can't prove it is genuine."))
    }
    notes += "Security level: ${r.securityLevel}, attestation v${r.attestationVersion}, ${r.chainLength} certificates"
    notes += if (r.googleRoot) "Signed by Google's attestation root" else "Not signed by Google's root"
    r.deviceLocked?.let { notes += if (it) "Bootloader locked" else "Bootloader UNLOCKED" }
    r.bootState?.let { notes += "Verified boot: $it" }
    r.osPatch?.let { notes += "Patch level in secure chip: ${it / 100}-${(it % 100).toString().padStart(2, '0')}" }
    if (r.model != null) notes += "Secure chip identity: ${listOfNotNull(r.manufacturer, r.brand, r.model, r.device).joinToString(" / ")}"
    else notes += "This phone doesn't share its model through attestation (normal before Android 12)"
    when (r.revoked) {
      null -> notes += "Revocation list not checked (offline)"
      else -> notes += if (r.revoked.isEmpty()) "Not on Google's revocation list" else "REVOKED certificates: ${r.revoked.joinToString()}"
    }

    val (status, summary) = when {
      !r.chainValid -> Status.FAIL to "Attestation signatures are broken: can't trust this phone"
      !r.challengeOk -> Status.FAIL to "Attestation answer doesn't match the request: likely faked"
      r.revoked?.isNotEmpty() == true -> Status.FAIL to "Google has revoked this phone's attestation keys (leaked or abused)"
      r.securityLevel == "Software" -> Status.WARN to "No secure chip attestation: can't prove the phone is genuine"
      !r.googleRoot -> Status.WARN to "Attestation not signed by Google: not a Google-certified phone, or fake"
      r.bootState == "Failed" -> Status.FAIL to "Software failed verification"
      r.deviceLocked == false -> Status.WARN to "Genuine hardware, but bootloader is unlocked"
      r.bootState != null && r.bootState != "Verified" -> Status.WARN to "Genuine hardware, but software isn't the official one"
      patchMismatch(r.osPatch) -> Status.WARN to "Secure chip patch level differs from what Android shows: software may be faked"
      else -> Status.PASS to "Genuine Google-certified hardware, bootloader locked, official software"
    }
    return CheckItem(CheckId.IDENTITY, status, summary, notes)
  }

  private fun patchMismatch(osPatch: Int?): Boolean {
    if (osPatch == null || osPatch <= 0) return false
    val shown = Build.VERSION.SECURITY_PATCH.replace("-", "").take(6).toIntOrNull() ?: return false
    return shown != osPatch
  }
}

/** Just enough DER to read the attestation extension. */
class Der(val tagClass: Int, val constructed: Boolean, val tag: Int, val content: ByteArray) {
  fun children(): List<Der> {
    val out = mutableListOf<Der>()
    var i = 0
    while (i < content.size) {
      val (d, next) = read(content, i)
      out += d; i = next
    }
    return out
  }

  /** Content of an explicit context tag. */
  fun inner(): Der = read(content, 0).first

  fun int(): BigInteger = if (content.isEmpty()) BigInteger.ZERO else BigInteger(content)

  fun bool(): Boolean = content.isNotEmpty() && content[0] != 0.toByte()

  companion object {
    fun parse(b: ByteArray): Der = read(b, 0).first

    fun read(b: ByteArray, start: Int): Pair<Der, Int> {
      var i = start
      val first = b[i++].toInt() and 0xff
      val cls = first shr 6
      val cons = (first and 0x20) != 0
      var tag = first and 0x1f
      if (tag == 0x1f) {
        tag = 0
        do {
          val x = b[i++].toInt() and 0xff
          tag = (tag shl 7) or (x and 0x7f)
        } while ((x and 0x80) != 0)
      }
      var len = b[i++].toInt() and 0xff
      if (len >= 0x80) {
        val n = len and 0x7f
        len = 0
        repeat(n) { len = (len shl 8) or (b[i++].toInt() and 0xff) }
      }
      val content = b.copyOfRange(i, i + len)
      return Der(cls, cons, tag, content) to (i + len)
    }
  }
}
