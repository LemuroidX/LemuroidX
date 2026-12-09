package com.swordfish.lemuroid.app.mobile.feature.plugins

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.core.content.FileProvider
import io.github.lemuroid.plugins.GameLink
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.TimeUnit

internal fun ByteArray.digest() = MessageDigest.getInstance("SHA-256").digest(this)
private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
internal fun ByteArray.hexDigest() = digest().hex()
internal fun InputStream.gameDigest(): String {
    val sha = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    while (true) {
        val n = read(buffer)
        if (n == -1) return sha.digest().hex()
        sha.update(buffer, 0, n)
    }
}

internal fun InputStream.limited(max: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(32768)
    while (true) {
        val count = read(buf)
        if (count < 0) return out.toByteArray()
        require(out.size() + count <= max) { "File exceeds the size limit." }
        out.write(buf, 0, count)
    }
}

@Suppress("DEPRECATION")
private val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

@Suppress("DEPRECATION")
internal fun PackageInfo.fingerprint(): String? {
    val certs = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
    return certs?.singleOrNull()?.toByteArray()?.hexDigest()
}

@Suppress("DEPRECATION")
internal fun PackageInfo.buildNumber() = if (Build.VERSION.SDK_INT >= 28) longVersionCode.toInt() else versionCode
internal fun PackageManager.pluginInfo(pkg: String) = try {
    getPackageInfo(pkg, flags)
} catch (_: PackageManager.NameNotFoundException) { null }

private val shaPattern = Regex("[0-9a-f]{64}")
private val packagePattern = Regex("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+")
private fun JSONArray.strings() = List(length()) { getString(it) }
private val client = OkHttpClient.Builder().followSslRedirects(false).callTimeout(60, TimeUnit.SECONDS).build()

private fun fetch(url: String, maxBytes: Int): ByteArray {
    require(url.startsWith("https://")) { "Use an HTTPS link." }
    val request = Request.Builder().url(url).header("Cache-Control", "no-cache").build()
    return client.newCall(request).execute().use {
        check(it.isSuccessful && it.request.url.isHttps) { "Download failed (HTTP " + it.code + ")." }
        checkNotNull(it.body).byteStream().limited(maxBytes)
    }
}

internal data class Plugin(
    val source: String,
    val pkg: String,
    val name: String,
    val description: String,
    val version: String,
    val code: Int,
    val signer: String,
    val url: String,
    val checksum: String,
    val permissions: List<String>,
    val hashes: List<String>,
    val saveSize: Int,
) {
    init {
        require(packagePattern.matches(pkg) && pkg != GameLink.HOST && code > 0)
        require(name.length in 1..60 && description.length <= 350 && version.length in 1..24)
        require(shaPattern.matches(signer) && shaPattern.matches(checksum) && url.startsWith("https://"))
        require(hashes.all(shaPattern::matches))
        require(permissions.all { it in setOf("rom.read", "save.read", "save.write", "steps") })
        require(permissions.none { it.startsWith("save.") } || (hashes.isNotEmpty() && saveSize in 1..262144))
        require("save.write" !in permissions || "save.read" in permissions)
    }
    val identity get() = listOf(source, pkg, code, checksum, signer, permissions, saveSize).joinToString("|")
    fun matches(digest: String) = hashes.isEmpty() || digest in hashes

    /** Null means absent. A negative result is a signing conflict. */
    fun installed(c: Context): Int? {
        val info = c.packageManager.pluginInfo(pkg) ?: return null
        return if (info.fingerprint() == signer) info.buildNumber() else -1
    }

    fun installer(c: Context): Intent {
        val dir = File(c.cacheDir, "plugin-apks").apply { mkdirs() }
        val apk = File(dir, "$checksum.apk")
        if (!apk.isFile || apk.inputStream().use { it.gameDigest() } != checksum) {
            val bytes = fetch(url, 64 * 1024 * 1024)
            check(bytes.hexDigest() == checksum) { "Download checksum mismatch." }
            apk.replaceVerified(bytes)
        }
        val archive = c.packageManager.getPackageArchiveInfo(apk.absolutePath, flags)
        check(archive != null && archive.packageName == pkg && archive.buildNumber() == code &&
            archive.fingerprint() == signer) { "APK identity check failed." }
        val uri = FileProvider.getUriForFile(c, c.packageName + ".installer", apk)
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

internal data class Source(val url: String, val pin: String)
internal data class Index(val source: Source, val revision: Long, val plugins: List<Plugin>)
internal data class CatalogResult(val plugins: List<Plugin>, val warning: String?)

internal object Catalog {
    val primary = Source(
        "https://raw.githubusercontent.com/JohnVonDrashek/LemuroidX-Plugins/main/catalog.json",
        "b2cb1be1a42a19ef6c9a1c3e0ab96454129b507f4079b16244ed97a37241c391",
    )
    private fun prefs(c: Context) = c.getSharedPreferences("plugin-sources", Context.MODE_PRIVATE)
    fun sources(c: Context) = listOf(primary) + prefs(c).all.map { Source(it.key, it.value.toString()) }
    private fun cache(c: Context, source: Source) =
        File(c.noBackupFilesDir, "plugin-index/" + source.url.toByteArray().hexDigest())

    fun parse(source: Source, bytes: ByteArray): Index {
        val envelope = JSONObject(String(bytes, Charsets.UTF_8))
        fun decode(key: String) = Base64.decode(envelope.getString(key), Base64.DEFAULT)
        val der = decode("key")
        val pin = der.hexDigest()
        check(source.pin.isEmpty() || pin == source.pin) { "Catalog signing key changed." }
        val payload = decode("payload")
        val verifier = Signature.getInstance("SHA256withRSA")
        verifier.initVerify(KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der)))
        verifier.update(payload)
        check(verifier.verify(decode("signature"))) { "Catalog signature invalid." }
        val json = JSONObject(String(payload, Charsets.UTF_8))
        require(json.getInt("schema") == 1)
        val entries = json.getJSONArray("plugins")
        require(entries.length() <= 500)
        val plugins = (0 until entries.length()).mapNotNull { i ->
            val item = entries.getJSONObject(i)
            if (item.getInt("api") != GameLink.VERSION) return@mapNotNull null
            Plugin(
                source.url, item.getString("package"), item.getString("name"), item.getString("description"),
                item.getString("version"), item.getInt("code"), item.getString("signer"),
                item.getString("apk"), item.getString("sha256"), item.getJSONArray("permissions").strings(),
                item.getJSONArray("roms").strings(), item.optInt("saveSize"),
            )
        }
        return Index(Source(source.url, pin), json.getLong("revision"), plugins)
    }

    fun preview(url: String) = parse(Source(url, ""), fetch(url, 1024 * 1024))
    fun add(c: Context, source: Source) {
        require(source.url != primary.url && source.pin.isNotBlank() && sources(c).none { it.url == source.url })
        prefs(c).edit().putString(source.url, source.pin).apply()
    }

    fun remove(c: Context, source: Source) {
        require(source != primary)
        PluginAccess.revokeAll(c, "source", source.url)
        prefs(c).edit().remove(source.url).apply()
        cache(c, source).delete()
    }

    fun read(c: Context, refresh: Boolean): CatalogResult {
        val plugins = mutableListOf<Plugin>()
        var offline = false
        for (source in sources(c)) {
            val file = cache(c, source)
            var current = runCatching { parse(source, file.readBytes()) }.getOrNull()
            if (source == primary) {
                val bundled = parse(source, c.assets.open("plugins/catalog.json").use { it.readBytes() })
                if ((current?.revision ?: -1L) < bundled.revision) current = bundled
            }
            if (refresh || current == null) {
                runCatching {
                    val bytes = fetch(source.url, 1024 * 1024)
                    val next = parse(source, bytes)
                    check(next.revision >= (current?.revision ?: 0L)) { "Outdated catalog." }
                    file.replaceVerified(bytes)
                    current = next
                }.onFailure { offline = true }
            }
            current?.let { plugins.addAll(it.plugins) }
        }
        return CatalogResult(plugins.distinctBy { it.pkg }, if (offline) "Refresh failed. Showing verified local listings." else null)
    }
}
