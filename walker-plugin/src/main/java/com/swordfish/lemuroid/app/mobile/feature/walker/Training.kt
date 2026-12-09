package com.swordfish.lemuroid.app.mobile.feature.walker

import kotlin.math.ceil
import kotlin.math.sqrt

internal data class Progress(val earned: Int, val level: Int, val next: Int, val span: Int)

internal data class Move(val id: Int, val name: String, val pp: Int, val hm: Boolean)

internal data class Evolution(val level: Int, val species: Int)

internal class Species(
    val id: Int,
    val dex: Int,
    val rawName: ByteArray,
    val base: List<Int>,
    val type1: Int,
    val type2: Int,
    val growthId: Int,
    val evolution: Evolution?,
    val attacks: Map<Int, Int>,
) {
    val name = cartridgeText(rawName)
}

internal fun cartridgeText(bytes: ByteArray) =
    buildString {
        for (b in bytes) {
            when (val code = b.toInt() and 255) {
                0x50 -> break
                in 0x80..0x99 -> append('A' + (code - 0x80))
                0x7F -> append(' ')
                0xE0 -> append('’')
                0xE3 -> append('-')
                0xE8 -> append('.')
                0xEF -> append('♂')
                0xF5 -> append('♀')
                else -> append('?')
            }
        }
    }

internal sealed interface Decision {
    val level: Int
    val species: String

    data class Replace(
        override val level: Int,
        override val species: String,
        val incoming: Move,
        val known: List<Move>,
    ) : Decision

    data class Evolve(
        override val level: Int,
        override val species: String,
        val into: String,
    ) : Decision
}

internal data class LevelChange(val level: Int, val stats: List<Int>, val events: List<String>)

internal data class Review(
    val progress: Progress,
    val startStats: List<Int>,
    val levels: List<LevelChange>,
    val question: Decision?,
    val updated: ByteArray?,
)

/**
 * A dry run over a scratch copy. Replay the chosen answers from the immutable
 * pre-walk record each time, so Undo also undoes changes to later learnsets.
 * No battery-save bytes can be committed with an outstanding question.
 */
internal class Training(
    private val data: ByteArray,
    private val slot: Int,
    private val offset: Int,
    private val mon: Gen1Save.BoxEntry,
    private val progress: Progress,
    private val answers: List<Int>,
) {
    private var startStats = emptyList<Int>()
    private val levels = mutableListOf<LevelChange>()
    private val nickname = 0x3446 + slot * 11
    private var events = mutableListOf<String>()
    var consumed = 0
        private set
    var question: Decision? = null
        private set

    private fun byte(at: Int) = data[offset + at].toInt() and 255

    private fun word(at: Int) = byte(at) * 256 + byte(at + 1)

    private fun set(
        at: Int,
        value: Int,
    ) {
        data[offset + at] = value.toByte()
    }

    private fun stats(
        form: Species,
        level: Int,
    ): List<Int> {
        val dvs = intArrayOf(0, byte(27) shr 4, byte(27) and 15, byte(28) shr 4, byte(28) and 15)
        for (i in 1..4) dvs[0] = dvs[0] * 2 + (dvs[i] and 1)
        return List(5) { i ->
            val bonus = ceil(sqrt(word(17 + 2 * i).toDouble())).toInt().coerceAtMost(255) / 4
            val scaled = (2 * (form.base[i] + dvs[i]) + bonus) * level / 100
            (scaled + if (i == 0) level + 10 else 5).coerceAtMost(999)
        }
    }

    private fun answer(prompt: Decision): Int? {
        if (consumed < answers.size) return answers[consumed++]
        question = prompt
        return null
    }

    private fun learn(
        rom: BlueCartridge,
        form: Species,
        level: Int,
    ): Boolean {
        val id = form.attacks[level] ?: return true
        val known = List(4) { byte(8 + it) }
        if (id in known) return true
        val move = rom.move(id)
        var index = known.indexOf(0)
        if (index < 0) {
            val options = known.map(rom::move)
            index = answer(Decision.Replace(level, form.name, move, options)) ?: return false
            if (index == -1) {
                events.add("Skipped ${move.name}")
                return true
            }
            require(index in 0..3 && !options[index].hm) { "An HM move cannot be replaced." }
            events.add("${options[index].name} → ${move.name}")
        } else {
            events.add("Learned ${move.name}")
        }
        set(8 + index, id)
        set(29 + index, move.pp) // Fresh PP, dropping the forgotten move's PP Ups.
        return true
    }

    private fun evolve(
        old: Species,
        next: Species,
    ) {
        check(growth(old.id) == growth(next.id))
        set(0, next.id)
        data[0x30C1 + slot] = next.id.toByte()
        set(5, next.type1)
        set(6, next.type2)
        val name = data.copyOfRange(nickname, nickname + 10)
        if (name.takeWhile { it != 0x50.toByte() } == old.rawName.takeWhile { it != 0x50.toByte() }) {
            next.rawName.copyInto(data, nickname)
            data[nickname + 10] = 0x50
        }
        for (base in listOf(0x25A3, 0x25B6)) {
            val index = next.dex - 1
            val at = base + index / 8
            data[at] = (data[at].toInt() or (1 shl (index % 8))).toByte()
        }
        events.add("${old.name} → ${next.name}")
    }

    fun advance(rom: BlueCartridge) {
        var form = rom.rules(byte(0))
        startStats = stats(form, mon.level)
        var defer = false
        for (level in mon.level + 1..progress.level) {
            events = mutableListOf()
            if (!learn(rom, form, level)) return
            val evo = form.evolution
            if (!defer && evo != null && level >= evo.level) {
                val next = rom.rules(evo.species)
                when (answer(Decision.Evolve(level, form.name, next.name)) ?: return) {
                    1 -> {
                        evolve(form, next)
                        form = next
                        if (!learn(rom, form, level)) return
                    }
                    0 -> events.add("Kept ${form.name}")
                    -1 -> {
                        events.add("Deferred evolution for this walk")
                        defer = true
                    }
                    else -> error("Invalid evolution decision.")
                }
            }
            levels.add(LevelChange(level, stats(form, level), events))
        }
        val hp = word(1)
        if (hp > 0) {
            val newMax = levels.last().stats[0]
            val current = (hp + newMax - startStats[0]).coerceIn(1, newMax)
            set(1, current shr 8)
            set(2, current)
        }
        set(3, progress.level)
    }

    fun report() = Review(progress, startStats, levels, question, data.takeIf { question == null })
}
