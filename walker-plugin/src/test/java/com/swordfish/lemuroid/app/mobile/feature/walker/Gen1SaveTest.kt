package com.swordfish.lemuroid.app.mobile.feature.walker

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Gen1SaveTest {
    @get:Rule val folder = TemporaryFolder()

    private fun fixture(
        level: Int = 10,
        xp: Int = 1000,
        species: Int = 84,
        count: Int = 1,
    ): ByteArray {
        val data = ByteArray(32768)
        data[0x284C] = 0x82.toByte()
        data[0x2F2C] = 1
        data[0x2F2D] = 84
        data[0x2F2E] = -1
        data[0x30C0] = count.toByte()
        data[0x30C1 + count] = -1
        repeat(count) { slot ->
            val start = 0x30D6 + slot * 33
            data[0x30C1 + slot] = species.toByte()
            data[start] = species.toByte()
            data[start + 3] = level.toByte()
            data[start + 14] = (xp / 65536).toByte()
            data[start + 15] = (xp / 256).toByte()
            data[start + 16] = xp.toByte()
            byteArrayOf(0x81.toByte(), 0x94.toByte(), 0x83.toByte(), 0x50).copyInto(data, 0x3446 + slot * 11)
        }
        data[0x3523] = (255 - data.slice(0x2598..0x3522).sumOf { it.toInt() and 255 }).toByte()
        return data
    }

    @Test fun titleFilterKeepsImportAwayFromOtherGames() {
        listOf("Pokémon Blue", "Pokemon - Red Version (USA)", "Blue.gb", "Pokemon Yellow Version").forEach {
            assertEquals(true, isGen1Title(it))
        }
        listOf("Pokémon Crystal", "Pokemon Pinball", "Mr. Nuts", "Pokemon FireRed").forEach {
            assertFalse(isGen1Title(it))
        }
    }

    @Test fun readsLastSlotAndBoxFlag() {
        val parsed = Gen1Save(fixture(count = 20))
        assertEquals(3, parsed.box)
        assertEquals(Gen1Save.BoxEntry(19, "BUD", 10, 331), parsed.companions.last())
        assertEquals(0, Gen1Save(fixture(count = 0)).companions.size)
    }

    @Test fun partialWalkOnlyEditsExperienceAndChecksum() {
        val source = fixture(count = 20)
        val updated = checkNotNull(Gen1Save(source).review(19, 124, null, emptyList()).updated)
        val allowed = setOf(0x3523, 0x30D6 + 19 * 33 + 15, 0x30D6 + 19 * 33 + 16)
        assertEquals(allowed, source.indices.filter { source[it] != updated[it] }.toSet())
        assertEquals(207, Gen1Save(updated).companions.last().remaining)
        assertArrayEquals(fixture(count = 20), source)
    }

    @Test fun excessStepsCarryAcrossEveryLevel() {
        val save = Gen1Save(fixture(xp = 1330))
        assertEquals(11, save.progress(0, 1).level)
        assertEquals(12, save.progress(0, 400).level)
        assertEquals(467, save.progress(0, 400).next)
        assertEquals(100, save.progress(0, Int.MAX_VALUE).level)
        assertEquals(998670, save.progress(0, Int.MAX_VALUE).earned)
        assertArrayEquals(fixture(xp = 1330), save.review(0, 0, null, emptyList()).updated)
        assertThrows(IllegalArgumentException::class.java) { save.progress(0, -1) }
        assertThrows(IllegalArgumentException::class.java) { save.review(0, 1, null, emptyList()) }
    }

    @Test fun allGrowthRatesAndSpeciesCount() {
        assertEquals(151, (0..255).count { runCatching { growth(it) }.isSuccess })
        val curves = mapOf(4 to 800000, 84 to 1000000, 153 to 1059860, 1 to 1250000)
        for ((id, cap) in curves) {
            assertEquals(cap, growth(id).at(100))
            val at99 = Gen1Save(fixture(99, cap - 1, id))
            val max = fixture(100, cap, id)
            assertEquals(1, at99.progress(0, 1000).earned)
            assertArrayEquals(max, Gen1Save(max).review(0, 999, null, emptyList()).updated)
        }
        assertEquals(44, Gen1Save(fixture(5, 135, 153)).companions.single().remaining)
    }

    @Test fun rejectsCorruptionTruncationUnknownSpeciesAndImpossibleLevels() {
        for (bad in listOf(
            fixture().copyOf(900),
            fixture().apply {
                this[0x2611] = 5
            },
            fixture(species = 31),
            fixture(1, 2000),
        )) {
            assertThrows(IllegalArgumentException::class.java) { Gen1Save(bad) }
        }
    }

    @Test fun counterIgnoresInitialDeviceStepsRepeatsAndResets() {
        val sensor = StepCounter(5)
        listOf(8000, 8001, 8001, 8012, 0, 3).forEach(sensor::update)
        assertEquals(20, sensor.steps)
        val resumed = StepCounter(sensor.steps)
        resumed.update(999)
        resumed.update(1001)
        assertEquals(22, resumed.steps)
        val sameBoot = StepCounter(resumed.steps, 1001)
        sameBoot.update(31001)
        assertEquals(30022, sameBoot.steps)
        sameBoot.update(31001)
        assertEquals(30022, sameBoot.steps)
        sameBoot.update(10)
        sameBoot.update(12)
        assertEquals(30024, sameBoot.steps)
    }

    @Test fun cancelAndProcessRestartAreSafe() {
        val sram = folder.newFile("blue.srm").apply { writeBytes(fixture()) }
        val state = File(folder.root, "walker")
        val store = WalkFiles(sram, state) { error("No save expected") }
        val session = store.start(fixture(), 0)
        assertArrayEquals(fixture(), sram.readBytes())
        val recovered = WalkFiles(sram, state) {}
        assertEquals(session, recovered.current())
        assertThrows(IllegalStateException::class.java) { recovered.start(fixture(), 0) }
        recovered.cancel(session)
        assertNull(store.current())
        assertArrayEquals(fixture(), sram.readBytes())
    }

    @Test fun returnsOnceAndPreservesBackup() {
        val sram = folder.newFile("blue.srm").apply { writeBytes(fixture()) }
        var archived = false
        val store = WalkFiles(sram, folder.root) { archived = true }
        val session = store.start(fixture(), 0)
        assertFalse(archived)
        store.finish(session, 200, null, emptyList())
        assertEquals(true, archived)
        assertArrayEquals(fixture(10, 1200), sram.readBytes())
        assertArrayEquals(fixture(), store.beforeWalk.readBytes())
        assertThrows(IllegalStateException::class.java) { store.finish(session, 200, null, emptyList()) }
    }

    @Test fun refusesConcurrentChangesAndBadImports() {
        val sram = folder.newFile("blue.srm").apply { writeBytes(fixture()) }
        val store = WalkFiles(sram, folder.root) {}
        val session = store.start(fixture(), 0)
        val changed = fixture(xp = 1010)
        sram.writeBytes(changed)
        assertThrows(IllegalStateException::class.java) { store.finish(session, 100, null, emptyList()) }
        assertArrayEquals(changed, sram.readBytes())
        store.cancel(session)
        assertThrows(IllegalArgumentException::class.java) { store.importSave(changed, ByteArray(30)) }
        assertThrows(IllegalStateException::class.java) { store.importSave(fixture(), fixture()) }
        store.importSave(changed, fixture())
        assertArrayEquals(changed, store.beforeImport.readBytes())
        assertArrayEquals(fixture(), sram.readBytes())
    }

    @Test fun restartingAfterACompletedRenameCannotGrantDoubleXP() {
        val sram = folder.newFile("blue.srm").apply { writeBytes(fixture()) }
        val store = WalkFiles(sram, folder.root) { error("Already written") }
        val session = store.start(fixture(), 0)
        sram.writeBytes(fixture(xp = 1100))
        store.finish(session, 100, null, emptyList())
        assertNull(store.current())
        assertArrayEquals(fixture(xp = 1100), sram.readBytes())
    }

    @Test fun failedResumeArchiveDoesNotChangeSave() {
        val sram = folder.newFile("blue.srm").apply { writeBytes(fixture()) }
        val store = WalkFiles(sram, folder.root) { error("Disk unavailable") }
        val session = store.start(fixture(), 0)
        assertThrows(IllegalStateException::class.java) { store.finish(session, 11, null, emptyList()) }
        assertArrayEquals(fixture(), sram.readBytes())
        assertEquals(session, store.current())
    }
}
