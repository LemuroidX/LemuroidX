package com.swordfish.lemuroid.app.mobile.feature.walker

// Keep import away from unrelated Game Boy saves. A custom library name can opt in a renamed ROM.
internal fun isGen1Title(title: String): Boolean {
    val normalized = title.lowercase().replace('é', 'e').replace(Regex("[^a-z0-9]+"), " ").trim()
    return Regex("""^pokemon (red|blue|yellow)( |$)""").containsMatchIn(normalized) ||
        Regex("""^(red|blue|yellow)( gb| gbc)?$""").matches(normalized)
}

/**
 * The international Red/Blue/Yellow battery format. Only the active PC box is
 * authoritative until the player switches boxes. Party stats live elsewhere.
 */
internal class Gen1Save(private val data: ByteArray) {
    data class BoxEntry(val slot: Int, val name: String, val level: Int, val remaining: Int)

    val box: Int
    val companions: List<BoxEntry>

    init {
        require(data.size == SIZE) { "Choose a 32 KB in-game save (.sav or .srm)." }
        require(data[CHECKSUM] == checksum(data)) { "The Gen 1 save checksum is invalid. No changes made." }
        box = (byte(0x284C) and 0x7F) + 1
        val party = byte(0x2F2C)
        val count = byte(BOX)
        require(
            box in 1..12 && party in 1..6 && byte(0x2F2D + party) == 255 &&
                count in 0..20 && byte(BOX + 1 + count) == 255,
        ) { "Expected a Western Red, Blue or Yellow in-game save." }
        companions =
            List(count) { slot ->
                val offset = record(slot)
                val species = byte(offset)
                require(species == byte(BOX + 1 + slot)) { "Inconsistent PC box. No changes made." }
                val level = byte(offset + 3)
                val exp = experience(offset)
                val curve = growth(species)
                require(level in 1..100 && exp >= curve.at(level) && (level == 100 || exp < curve.at(level + 1))) {
                    "Check the level and XP in PC slot ${slot + 1}. No changes made."
                }
                val remaining = if (level == 100) 0 else curve.at(level + 1) - exp
                BoxEntry(slot, nickname(slot), level, remaining)
            }
    }

    fun species(slot: Int): Int {
        require(slot in companions.indices)
        return byte(record(slot))
    }

    fun progress(
        slot: Int,
        steps: Int,
    ): Progress {
        require(steps >= 0)
        val curve = growth(species(slot))
        val exp = experience(record(slot))
        val earned = steps.coerceAtMost((curve.at(100) - exp).coerceAtLeast(0))
        val total = exp + earned
        var level = companions[slot].level
        while (level < 100 && total >= curve.at(level + 1)) level++
        val next = if (level == 100) 0 else curve.at(level + 1) - total
        val span = if (level == 100) 0 else curve.at(level + 1) - curve.at(level)
        return Progress(earned, level, next, span)
    }

    fun review(
        slot: Int,
        steps: Int,
        rom: BlueCartridge?,
        answers: List<Int>,
    ): Review {
        val progress = progress(slot, steps)
        val mon = companions[slot]
        val offset = record(slot)
        val result = data.copyOf()
        val total = experience(offset) + progress.earned
        for (i in 0..2) result[offset + 14 + i] = (total ushr (16 - i * 8)).toByte()
        val training = Training(result, slot, offset, mon, progress, answers)
        if (progress.level != mon.level) {
            training.advance(
                requireNotNull(rom) {
                    "Open your original English Blue .gb to process level-ups. Your steps are saved."
                },
            )
        }
        if (training.question == null) {
            require(training.consumed == answers.size)
            result[CHECKSUM] = checksum(result)
        }
        return training.report()
    }

    private fun byte(i: Int) = data[i].toInt() and 255

    private fun record(slot: Int) = BOX + 22 + slot * 33

    private fun experience(offset: Int) = (byte(offset + 14) shl 16) + (byte(offset + 15) shl 8) + byte(offset + 16)

    private fun nickname(slot: Int): String =
        buildString {
            for (i in 0 until 10) {
                val code = byte(BOX + 22 + 20 * (33 + 11) + slot * 11 + i)
                if (code == 0x50) break
                append(
                    when (code) {
                        in 0x80..0x99 -> 'A' + (code - 0x80)
                        in 0xA0..0xB9 -> 'a' + (code - 0xA0)
                        in 0xF6..0xFF -> '0' + (code - 0xF6)
                        0x7F -> ' '
                        0xBA -> 'é'
                        0xE0 -> '’'
                        0xE3 -> '-'
                        0xE6 -> '?'
                        0xE7 -> '!'
                        0xE8, 0xF2 -> '.'
                        0xEF -> '♂'
                        0xF5 -> '♀'
                        else -> '·'
                    },
                )
            }
        }.ifBlank { "Slot ${slot + 1}" }

    companion object {
        const val SIZE = 0x8000
        private const val BOX = 0x30C0
        private const val CHECKSUM = 0x3523

        private fun checksum(data: ByteArray): Byte {
            var sum = 0
            for (i in 0x2598 until CHECKSUM) sum += data[i].toInt()
            return sum.inv().toByte()
        }
    }
}

internal enum class Growth {
    FAST,
    MEDIUM_FAST,
    MEDIUM_SLOW,
    SLOW,
    ;

    fun at(level: Int): Int {
        if (level == 1) return 0
        val cube = level * level * level
        return when (this) {
            FAST -> 4 * cube / 5
            MEDIUM_FAST -> cube
            MEDIUM_SLOW -> 6 * cube / 5 - 15 * level * level + 100 * level - 140
            SLOW -> 5 * cube / 4
        }
    }
}

// Keys are internal Gen 1 species numbers, not Pokédex numbers. Reject unused IDs.
internal fun growth(id: Int): Growth =
    when (id) {
        4, 40, 100, 101, 142 -> Growth.FAST
        1, 10, 12, 18, 19, 20, 22, 23, 24, 27, 29, 33, 60, 66, 73, 74, 75, 88, 89,
        131, 132, 133, 139, 152, 155, 171,
        -> Growth.SLOW
        3, 7, 9, 14, 15, 16, 21, 25, 28, 36, 38, 39, 41, 49, 71, 106, 110, 111, 126,
        147, 148, 149, 150, 151, 153, 154, 167, 168, 169, 176, 177, 178, 179, 180, 185,
        186, 187, 188, 189, 190,
        -> Growth.MEDIUM_SLOW
        2, 5, 6, 8, 11, 13, 17, 26, 30, 34, 35, 37, 42, 43, 44, 45, 46, 47, 48, 51,
        53, 54, 55, 57, 58, 59, 64, 65, 70, 72, 76, 77, 78, 82, 83, 84, 85, 90, 91,
        92, 93, 96, 97, 98, 99, 102, 103, 104, 105, 107, 108, 109, 112, 113, 114, 116,
        117, 118, 119, 120, 123, 124, 125, 128, 129, 130, 136, 138, 141, 143, 144, 145,
        157, 158, 163, 164, 165, 166, 170, 173,
        -> Growth.MEDIUM_FAST
        else -> throw IllegalArgumentException("Unsupported species in the current PC box.")
    }
