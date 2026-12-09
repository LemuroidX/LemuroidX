package com.swordfish.lemuroid.app.mobile.feature.walker

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

internal const val WALK_FILE = "walk.json"

@Serializable
internal data class Walk(
    val file: String,
    val slot: Int,
    val name: String,
    val level: Int,
    val target: Int,
    val id: String = UUID.randomUUID().toString(),
)

internal interface Battery {
    val name: String
    fun load(): ByteArray?
    fun reserve(expected: ByteArray)
    fun release()
    fun install(expected: ByteArray?, data: ByteArray)
}

/** Local journal. The host serializes access to the live battery save. */
internal class WalkFiles(
    private val save: Battery,
    private val folder: File,
) {
    private val active = File(folder, WALK_FILE)
    val beforeWalk = File(folder, "${save.name}.original")
    val beforeImport = File(folder, "${save.name}.pre-import")

    fun current(): Walk? = if (active.exists()) Json.decodeFromString(Walk.serializer(), active.readText()) else null

    fun load(): ByteArray? = save.load()?.also {
        require(it.size == Gen1Save.SIZE) { "Expected a 32 KB Gen 1 battery save." }
    }

    fun start(
        expected: ByteArray,
        slot: Int,
    ): Walk {
        check(current() == null) { "Finish your other walk first." }
        check(expected.contentEquals(load())) { "The save changed. Reopen the walker." }
        val mon = Gen1Save(expected).companions[slot]
        require(mon.remaining > 0) { "Already at level 100." }
        val walk = Walk(save.name, slot, mon.name, mon.level, mon.remaining)
        replace(beforeWalk, expected)
        save.reserve(expected)
        try {
            replace(active, Json.encodeToString(walk).toByteArray())
        } catch (failure: Exception) {
            save.release()
            throw failure
        }
        return walk
    }

    fun finish(
        walk: Walk,
        steps: Int,
        rom: BlueCartridge?,
        answers: List<Int>,
    ) {
        check(walk.file == save.name && current() == walk) { "This walk has already ended." }
        val original = beforeWalk.readBytes()
        val updated =
            checkNotNull(Gen1Save(original).review(walk.slot, steps, rom, answers).updated) {
                "Finish reviewing all level-ups first."
            }
        val onDisk = load()
        // A process death after the rename but before clearing the walk must not award XP twice.
        if (!updated.contentEquals(onDisk)) {
            check(original.contentEquals(onDisk)) { "The save changed during the walk. Nothing was overwritten." }
            install(original, updated)
        }
        cancel(walk)
    }

    fun cancel(walk: Walk) {
        check(walk.file == save.name && current() == walk) { "Open the game where this walk started." }
        save.release()
        check(active.delete()) { "Could not clear this walk. Please try again." }
    }

    fun importSave(
        expected: ByteArray?,
        replacement: ByteArray,
    ) {
        check(current() == null) { "Finish your walk first." }
        Gen1Save(replacement)
        check(expected.contentEquals(load())) { "The save changed. Reopen the walker." }
        if (expected != null) replace(beforeImport, expected)
        install(expected, replacement)
    }

    private fun install(expected: ByteArray?, data: ByteArray) {
        Gen1Save(data)
        save.install(expected, data)
    }

    private fun replace(
        file: File,
        bytes: ByteArray,
    ) {
        val parent = checkNotNull(file.parentFile)
        check(parent.isDirectory || parent.mkdirs()) { "Save folder unavailable." }
        val staging = File.createTempFile("walk-", ".tmp", parent)
        try {
            FileOutputStream(staging).use {
                it.write(bytes)
                it.fd.sync()
            }
            check(staging.readBytes().contentEquals(bytes)) { "Could not verify the new save." }
            check(staging.renameTo(file)) { "Could not install the new save." }
        } finally {
            staging.delete()
        }
    }
}
