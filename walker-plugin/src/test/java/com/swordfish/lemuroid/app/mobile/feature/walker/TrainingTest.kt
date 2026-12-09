package com.swordfish.lemuroid.app.mobile.feature.walker

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TrainingTest {
    @get:Rule val folder = TemporaryFolder()

    private val rom by lazy {
        val path = System.getenv("WALKER_BLUE_ROM")
        assumeNotNull(path)
        File(checkNotNull(path)).inputStream().use { BlueCartridge(it) }
    }
    private val at = 0x30D6

    private fun sample(
        species: Int = 177,
        level: Int = 14,
        moves: List<Int> = listOf(33, 39, 145, 57),
        change: (ByteArray) -> Unit = {},
    ): ByteArray {
        val data = ByteArray(32768)
        data[0x2F2C] = 1
        data[0x2F2E] = -1
        data[0x30C0] = 1
        data[0x30C1] = species.toByte()
        data[0x30C2] = -1
        val entry = rom.rules(species)
        entry.rawName.copyInto(data, 0x3446)
        data[0x3450] = 0x50
        data[at] = species.toByte()
        data[at + 2] = 31
        data[at + 3] = level.toByte()
        data[at + 5] = entry.type1.toByte()
        data[at + 6] = entry.type2.toByte()
        val exp = growth(species).at(level)
        repeat(3) { data[at + 14 + it] = (exp shr (16 - 8 * it)).toByte() }
        moves.forEachIndexed { index, move ->
            data[at + 8 + index] = move.toByte()
            data[at + 29 + index] = 0xC5.toByte()
        }
        change(data)
        data[0x3523] = data.slice(0x2598..0x3522).sumOf { it.toInt() }.inv().toByte()
        return data
    }

    private fun ByteArray.u(index: Int) = this[index].toInt() and 255

    @Test fun checksAllRulesAgainstBlue() {
        val curves = listOf(Growth.MEDIUM_FAST, null, null, Growth.MEDIUM_SLOW, Growth.FAST, Growth.SLOW)
        val valid = (1..190).filter { runCatching { growth(it) }.isSuccess }
        assertEquals((1..151).toSet(), valid.map { rom.rules(it).dex }.toSet())
        valid.forEach {
            val form = rom.rules(it)
            assertEquals(form.name, curves[form.growthId], growth(it))
            assertFalse(form.name.contains('?'))
            form.evolution?.let { evo -> assertEquals(growth(it), growth(evo.species)) }
            for ((lv, move) in form.attacks) {
                assertTrue(lv in 1..100)
                assertTrue(rom.move(move).pp in 1..40)
            }
        }
        assertEquals(5, (1..165).count { rom.move(it).hm })
        assertTrue((1..165).all { '?' !in rom.move(it).name })
    }

    @Test fun manyLevelsMoveThenEvolutionThenRemainder() {
        val data = sample()
        val save = Gen1Save(data)
        val steps = 1600
        val first = save.review(0, steps, rom, emptyList())
        assertNull(first.updated)
        val learn = first.question as Decision.Replace
        assertEquals("WATER GUN", learn.incoming.name)
        assertEquals(15, learn.level)
        assertTrue(learn.known[3].hm)
        assertThrows(IllegalArgumentException::class.java) { save.review(0, steps, rom, listOf(3)) }
        val evolution = save.review(0, steps, rom, listOf(0)).question as Decision.Evolve
        assertEquals(16, evolution.level)
        val review = save.review(0, steps, rom, listOf(0, 1))
        val result = checkNotNull(review.updated)
        assertArrayEquals(sample(), data)
        assertEquals(listOf(36, 18, 23, 17, 19), review.startStats)
        assertEquals(listOf(47, 26, 32, 24, 27), review.levels.last().stats)
        assertEquals(listOf(15, 16, 17), review.levels.map { it.level })
        val final = Gen1Save(result)
        assertEquals(586, final.companions.single().remaining)
        assertEquals("WARTORTLE", final.companions.single().name)
        assertEquals(179, final.species(0))
        assertEquals(42, result.u(at + 2))
        assertEquals(55, result.u(at + 8))
        assertEquals(25, result.u(at + 29))
        assertEquals(0xC5, result.u(at + 30))
        assertEquals(128, result.u(0x25A3))
        assertEquals(128, result.u(0x25B6))
    }

    @Test fun noMoveOverwritesOrFaintRevivalWhenDeclining() {
        val original = sample { it[at + 2] = 0 }
        val save = Gen1Save(original)
        val result = checkNotNull(save.review(0, 1900, rom, listOf(-1, -1)).updated)
        assertEquals(177, Gen1Save(result).species(0))
        val allowed = setOf(at + 3, at + 14, at + 15, at + 16, 0x3523)
        assertTrue(original.indices.all { original[it] == result[it] || it in allowed })
        val later = save.review(0, 1900, rom, listOf(-1, 0)).question as Decision.Evolve
        assertEquals(17, later.level)
    }

    @Test fun emptySlotAndTwoEvolutionsKeepCustomNameAndUpdateTypesAndDex() {
        val data =
            sample(123, 6, listOf(33, 81)) {
                it[0x3446] = 0x80.toByte()
                it[0x3447] = 0x50
            }
        val review = Gen1Save(data).review(0, 12 * 12 * 12 - 216, rom, listOf(1, 1))
        val result = checkNotNull(review.updated)
        assertEquals("A", Gen1Save(result).companions.single().name)
        assertEquals(125, Gen1Save(result).species(0))
        assertEquals(93, result.u(at + 10))
        assertEquals(rom.move(93).pp, result.u(at + 31))
        assertEquals(rom.rules(125).type2, result.u(at + 6))
        assertEquals(12, result.u(0x25A4))
        assertEquals(12, result.u(0x25B7))
    }

    @Test fun postEvolutionMoveLearnedOnSameLevelAndNoDuplicate() {
        val data = sample(124, 11, listOf(33))
        val review = Gen1Save(data).review(0, 397, rom, listOf(1))
        assertEquals(93, checkNotNull(review.updated).u(at + 9))
        val known = sample(moves = listOf(55, 33, 39, 57))
        val result = checkNotNull(Gen1Save(known).review(0, 424, rom, emptyList()).updated)
        assertEquals(0xC5, result.u(at + 29))
    }

    @Test fun statExperienceDVsAndLevelCap() {
        val data =
            sample(84, 99, listOf(33)) {
                for (i in 17..28) it[at + i] = -1
            }
        val preview = Gen1Save(data).review(0, Int.MAX_VALUE, rom, emptyList())
        assertEquals(100, preview.progress.level)
        assertEquals(29701, preview.progress.earned)
        assertEquals(listOf(273, 208, 158, 278, 198), preview.levels.last().stats)
        assertArrayEquals(
            data.copyOfRange(at + 17, at + 29),
            checkNotNull(preview.updated).copyOfRange(at + 17, at + 29),
        )
    }

    @Test fun everySpeciesCanTrainToTheCapWithDifferentMoveAndEvolutionChoices() {
        for (id in 1..190) {
            val curve = runCatching { growth(id) }.getOrNull() ?: continue
            val save = Gen1Save(sample(id, 5, listOf(33, 39, 145, 57)))
            for (accept in listOf(false, true)) {
                val answers = mutableListOf<Int>()
                while (true) {
                    val pending = save.review(0, Int.MAX_VALUE, rom, answers)
                    when (pending.question) {
                        is Decision.Replace -> answers.add(if (accept) 0 else -1)
                        is Decision.Evolve -> answers.add(if (accept) 1 else -1)
                        null -> {
                            val final = Gen1Save(checkNotNull(pending.updated))
                            assertEquals(100, final.companions.single().level)
                            assertEquals(curve.at(100) - curve.at(5), pending.progress.earned)
                            assertEquals(95, pending.levels.size)
                            if (!accept) assertEquals(id, final.species(0))
                            break
                        }
                    }
                    assertTrue(answers.size < 100)
                }
            }
        }
    }

    @Test fun unresolvedChoicesAndConcurrentEditsNeverTouchTheSave() {
        val data = sample()
        val battery = folder.newFile("Blue.srm").apply { writeBytes(data) }
        val store = WalkFiles(battery, folder.root) {}
        val walk = store.start(data, 0)
        assertThrows(IllegalStateException::class.java) { store.finish(walk, 1600, rom, listOf(0)) }
        assertArrayEquals(data, battery.readBytes())
        battery.writeBytes(sample(level = 15))
        assertThrows(IllegalStateException::class.java) { store.finish(walk, 1600, rom, listOf(0, 1)) }
        battery.writeBytes(data)
        store.finish(walk, 1600, rom, listOf(0, 1))
        assertEquals(17, Gen1Save(battery.readBytes()).companions.single().level)
        assertArrayEquals(data, store.beforeWalk.readBytes())
        assertNull(store.current())
    }
}
