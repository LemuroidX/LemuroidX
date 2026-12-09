package com.swordfish.lemuroid.app.mobile.feature.walker

import android.content.Context
import com.swordfish.lemuroid.app.shared.game.GameProcessLock
import com.swordfish.lemuroid.lib.library.CoreID
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.saves.SavesManager
import com.swordfish.lemuroid.lib.saves.StatesManager
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import java.io.File

internal class WalkStore(private val context: Context, game: Game) {
    private val directories = DirectoriesManager(context)
    private val saveName = SavesManager.getSaveRAMFileName(game)
    private val files =
        WalkFiles(
            File(directories.getSavesDirectory(), saveName),
            File(context.noBackupFilesDir, "walker"),
        ) { StatesManager(directories).retireAutoSave(game, CoreID.GAMBATTE) }

    fun <T> edit(action: WalkFiles.() -> T): T = GameProcessLock.whileClosed(context) { files.action() }

    fun current() = files.current()

    companion object {
        fun reserved(
            context: Context,
            game: Game,
        ): Boolean {
            if (!File(context.noBackupFilesDir, "walker/$WALK_FILE").exists()) return false
            val store = WalkStore(context, game)
            return runCatching { store.current()?.file == store.saveName }.getOrDefault(true)
        }
    }
}
