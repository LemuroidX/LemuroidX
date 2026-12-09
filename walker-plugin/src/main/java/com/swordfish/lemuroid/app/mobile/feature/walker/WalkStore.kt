package com.swordfish.lemuroid.app.mobile.feature.walker

import android.content.Context
import io.github.lemuroid.plugins.GameLink
import java.io.File

internal class WalkStore(context: Context, link: GameLink) {
    private val files = WalkFiles(
        object : Battery {
            override val name = link.saveName
            override fun load() = link.readSave()
            override fun install(expected: ByteArray?, data: ByteArray) = link.replaceSave(expected, data)
            override fun reserve(expected: ByteArray) = link.reserve(expected)
            override fun release() = link.release()
        },
        File(context.noBackupFilesDir, "walker"),
    )

    fun <T> edit(action: WalkFiles.() -> T): T = synchronized(lock) { files.action() }

    fun current() = edit { current() }

    companion object { private val lock = Any() }
}
