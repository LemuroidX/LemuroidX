package io.github.lemuroid.plugins

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Bundle
import java.security.MessageDigest

/** A revocable link to just the game the player opened. Call file operations off the UI thread. */
class GameLink private constructor(
    context: Context,
    val title: String,
    val system: String,
    val sha256: String,
    val saveName: String,
    private val token: String,
) {
    private val resolver = context.applicationContext.contentResolver
    private val uri = Uri.parse("content://$HOST.plugins/$token")

    fun openRom() = checkNotNull(resolver.openInputStream(uri))

    fun readSave(): ByteArray? = request("read").getByteArray("save")

    fun reserve(expected: ByteArray) { request("reserve", expected) }

    fun release() { request("release") }

    fun replaceSave(expected: ByteArray?, replacement: ByteArray) {
        request("replace", expected, replacement)
    }

    private fun request(method: String, expected: ByteArray? = null, data: ByteArray? = null): Bundle {
        val args = Bundle().apply {
            putByteArray("expected", expected?.let { MessageDigest.getInstance("SHA-256").digest(it) })
            putByteArray("save", data)
        }
        val reply = checkNotNull(resolver.call(uri, method, token, args)) { "Open this plugin from the game again." }
        reply.getString("error")?.let { error(it) }
        return reply
    }

    companion object {
        const val HOST = "io.github.johnvondrashek.lemuroid.walker"
        const val ACTION = "io.github.lemuroid.plugins.OPEN_GAME"
        const val VERSION = 1

        fun from(activity: Activity): GameLink? {
            val intent = activity.intent
            if (activity.callingPackage != HOST || intent.action != ACTION || intent.getIntExtra("api", 0) != VERSION) return null
            return GameLink(
                activity, intent.getStringExtra("title") ?: return null, intent.getStringExtra("system") ?: return null,
                intent.getStringExtra("sha256") ?: return null, intent.getStringExtra("saveName") ?: return null,
                intent.getStringExtra("token") ?: return null,
            )
        }
    }
}
