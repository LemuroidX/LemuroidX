package com.swordfish.lemuroid.app.mobile.feature.plugins

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.SavesManager
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import io.github.lemuroid.plugins.GameLink
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

internal fun File.replaceVerified(bytes: ByteArray) {
    val parent = checkNotNull(parentFile)
    check(parent.isDirectory || parent.mkdirs()) { "Storage unavailable." }
    val temp = File.createTempFile("plugin-", ".tmp", parent)
    try {
        FileOutputStream(temp).use { it.write(bytes); it.fd.sync() }
        check(temp.readBytes().contentEquals(bytes) && temp.renameTo(this)) { "Could not update $name." }
    } finally {
        temp.delete()
    }
}

/** Only the emulator owns live saves. The plugin gets a copy and a conditional write operation. */
internal object PluginAccess {
    private fun root(c: Context) = File(c.noBackupFilesDir, "plugins")
    private fun lock(c: Context, name: String) = File(root(c), "locks/" + name.toByteArray().hexDigest())
    private fun grant(c: Context, token: String) = File(root(c), "links/" + UUID.fromString(token).toString())
    private fun rom(c: Context, token: String) = File(root(c), "roms/" + UUID.fromString(token).toString())
    private fun key(game: Game, pkg: String) = "game-" + game.id + "-" + pkg
    private fun prefs(c: Context) = c.getSharedPreferences("plugin-links", Context.MODE_PRIVATE)
    private fun saveName(g: Game) = SavesManager.getSaveRAMFileName(g)
    fun reserved(c: Context, game: Game) = lock(c, saveName(game)).exists()
    fun owner(c: Context, game: Game) = lock(c, saveName(game)).takeIf { it.exists() }?.readText()

    @Synchronized
    fun enabled(c: Context, g: Game, digest: String, plugin: Plugin): Boolean {
        val token = prefs(c).getString(key(g, plugin.pkg), null) ?: return false
        return runCatching {
            val link = JSONObject(grant(c, token).readText())
            link.getString("hash") == digest && link.getString("file") == g.fileName &&
                link.getString("identity") == plugin.identity
        }.getOrDefault(false)
    }

    @Synchronized
    fun disable(c: Context, g: Game, pkg: String) {
        val key = key(g, pkg)
        prefs(c).getString(key, null)?.let { token ->
            val file = grant(c, token)
            check(!file.exists() || file.delete())
            rom(c, token).delete()
            prefs(c).edit().remove(key).commit()
        }
        val reservation = lock(c, saveName(g))
        if (reservation.exists() && reservation.readText() == pkg) check(reservation.delete())
    }

    @Synchronized
    fun revokeAll(c: Context, field: String, match: String) {
        require(field == "source" || field == "package")
        for ((key, value) in prefs(c).all) {
            val token = value as String
            val link = grant(c, token)
            if (!link.exists()) continue
            val data = JSONObject(link.readText())
            if (data.getString(field) != match) continue
            check(link.delete())
            rom(c, token).delete()
            val reservation = lock(c, data.getString("save"))
            if (reservation.exists() && reservation.readText() == data.getString("package")) check(reservation.delete())
            prefs(c).edit().remove(key).commit()
        }
    }

    @Synchronized
    fun launch(c: Context, g: Game, digest: String, plugin: Plugin, approve: Boolean): Intent {
        val pm = c.packageManager
        val entry = Intent(GameLink.ACTION).setPackage(plugin.pkg)
        val component = checkNotNull(entry.resolveActivity(pm)) { "This plugin has no entry point." }
        check(component.packageName == plugin.pkg && plugin.installed(c) == plugin.code) { "Check the installed plugin version." }
        require(g.fileName == File(g.fileName).name && saveName(g) == File(saveName(g)).name)
        val key = key(g, plugin.pkg)
        if (!enabled(c, g, digest, plugin)) {
            check(approve && plugin.matches(digest)) { "Approve this plugin first." }
            val token = UUID.randomUUID().toString()
            val link = JSONObject().put("source", plugin.source).put("package", plugin.pkg).put("identity", plugin.identity)
                .put("file", g.fileName).put("save", saveName(g)).put("hash", digest)
                .put("signer", plugin.signer).put("code", plugin.code).put("size", plugin.saveSize)
                .put("access", plugin.permissions.joinToString(",")).put("key", key)
            if ("rom.read" in plugin.permissions) {
                val bytes = checkNotNull(c.contentResolver.openInputStream(Uri.parse(g.fileUri))).use { it.limited(32 * 1024 * 1024) }
                check(bytes.hexDigest() == digest) { "Game changed. Reopen Plugins." }
                rom(c, token).replaceVerified(bytes)
            }
            val old = prefs(c).getString(key, null)
            grant(c, token).replaceVerified(link.toString().toByteArray())
            check(prefs(c).edit().putString(key, token).commit())
            if (old != null) { grant(c, old).delete(); rom(c, old).delete() }
        }
        return entry.setComponent(component).putExtra("api", GameLink.VERSION)
            .putExtra("title", g.displayName()).putExtra("system", g.systemId)
            .putExtra("sha256", digest).putExtra("saveName", saveName(g))
            .putExtra("token", checkNotNull(prefs(c).getString(key, null)))
    }

    private fun authorize(c: Context, token: String, caller: String?, permission: String): JSONObject {
        val file = grant(c, token)
        check(file.isFile) { "Enable this plugin again." }
        val link = JSONObject(file.readText())
        val pkg = link.getString("package")
        val info = c.packageManager.pluginInfo(pkg)
        check(pkg == caller && info?.applicationInfo?.uid == Binder.getCallingUid() &&
            info?.fingerprint() == link.getString("signer") && info.buildNumber() == link.getInt("code") &&
            prefs(c).getString(link.getString("key"), null) == token &&
            permission in link.getString("access").split(",")) { "Plugin access denied." }
        return link
    }

    @Synchronized
    fun readRom(c: Context, token: String, caller: String?): ParcelFileDescriptor {
        authorize(c, token, caller, "rom.read")
        return ParcelFileDescriptor.open(rom(c, token), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    @Synchronized
    fun transact(c: Context, token: String, caller: String?, method: String, args: Bundle): Bundle {
        val link = authorize(c, token, caller, if (method == "read") "save.read" else "save.write")
        val name = link.getString("save")
        val owner = link.getString("package")
        val reservation = lock(c, name)
        val dirs = DirectoriesManager(c)
        return GameProcessLock.whileClosed(c) {
            val result = Bundle()
            val folder = dirs.getSavesDirectory()
            check(folder.isDirectory && folder.canRead() && folder.canWrite()) {
                "The emulator’s save folder is unavailable. Check storage and reopen the game."
            }
            val live = File(folder, name)
            check(!live.exists() || live.isFile && live.canRead()) { "Cannot read the existing save." }
            val size = link.getInt("size")
            if (method == "release") {
                if (reservation.exists() && reservation.readText() == owner) check(reservation.delete())
                return@whileClosed result
            }
            check(live.length() == 0L || live.length() == size.toLong()) { "Unexpected save size. Save unchanged." }
            val before = live.takeIf { it.length() > 0 }?.readBytes()
            if (method == "read") {
                result.putByteArray("save", before)
                return@whileClosed result
            }
            check(!reservation.exists() || reservation.readText() == owner) { "Another plugin has reserved this save." }
            check(args.getByteArray("expected").contentEquals(before?.digest())) { "Save changed. Reopen the plugin." }
            when (method) {
                "reserve" -> {
                    check(before != null)
                    reservation.replaceVerified(owner.toByteArray())
                }
                "replace" -> {
                    val data = checkNotNull(args.getByteArray("save"))
                    require(data.size == size) { "Unexpected replacement size." }
                    if (before != null) File(root(c), "backups/$name.bak").replaceVerified(before)
                    val state = link.getString("file") + ".state"
                    dirs.getStatesDirectory().listFiles()?.filter { it.isDirectory }?.forEach { core ->
                        val resume = File(core, state)
                        if (resume.exists()) check(resume.renameTo(File(core, "$state.before-plugin"))) {
                            "Could not archive the old resume point. Save unchanged."
                        }
                    }
                    live.replaceVerified(data)
                }
                else -> error("Unsupported operation.")
            }
            result
        }
    }
}

class PluginProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle = try {
        PluginAccess.transact(requireNotNull(context), requireNotNull(arg), callingPackage, method, requireNotNull(extras))
    } catch (e: Exception) {
        Bundle().apply { putString("error", e.message ?: "Plugin access denied.") }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        require(mode == "r" && uri.pathSegments.size == 1)
        return PluginAccess.readRom(requireNotNull(context), uri.pathSegments.single(), callingPackage)
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, sort: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?) = 0
}
