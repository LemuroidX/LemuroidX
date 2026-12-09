package com.swordfish.lemuroid.app.mobile.feature.walker

import java.io.DataInputStream
import java.io.InputStream
import java.security.MessageDigest

/** Original, uncompressed-in-memory front view from the selected English Blue cartridge. */
internal data class Portrait(val size: Int, val shades: ByteArray)

internal class BlueCartridge(input: InputStream) {
    private val rom = ByteArray(1024 * 1024)

    init {
        DataInputStream(input).readFully(rom)
        require(String(rom, 0x134, 12, Charsets.US_ASCII) == "POKEMON BLUE")
        val sha = MessageDigest.getInstance("SHA-1").digest(rom).joinToString("") { "%02x".format(it) }
        require(input.read() == -1 && sha == "d7037c83e1ae5b39bde3c30787637ba1d4c48ce2")
    }

    private fun byte(index: Int) = rom[index].toInt() and 255

    // Offsets from the English Blue symbol map. Only the exact supported build
    // can supply rules for a save edit. Never store game tables in the APK.
    internal fun rules(id: Int): Species {
        require(id in 1..190)
        val dex = byte(0x41024 + id - 1)
        require(dex in 1..151)
        val base = if (dex == 151) 0x425B else 0x383DE + 28 * (dex - 1)
        require(byte(base) == dex)
        val name = 0x1C21E + 10 * (id - 1)
        val pointer = 0x3B05C + 2 * (id - 1)
        val address = byte(pointer) + 256 * byte(pointer + 1)
        require(address in 0x4000..0x7FFF)
        var cursor = 0x34000 + address
        var evolution: Evolution? = null
        while (byte(cursor) != 0) {
            when (byte(cursor)) {
                1 -> {
                    evolution = Evolution(byte(cursor + 1), byte(cursor + 2))
                    cursor += 3
                }
                2 -> cursor += 4 // Item
                3 -> cursor += 3 // Trade
                else -> error("Invalid evolution table.")
            }
        }
        cursor++
        val attacks = mutableMapOf<Int, Int>()
        while (byte(cursor) != 0) {
            attacks.putIfAbsent(byte(cursor), byte(cursor + 1))
            cursor += 2
        }
        return Species(
            id,
            dex,
            rom.copyOfRange(name, name + 10),
            List(5) { byte(base + 1 + it) },
            byte(base + 6),
            byte(base + 7),
            byte(base + 19),
            evolution,
            attacks,
        )
    }

    private val moves by lazy {
        var offset = 0xB0000
        val hms = List(5) { byte(0x3052 + it) }
        List(165) { i ->
            val start = offset
            while (byte(offset) != 0x50) offset++
            val text = cartridgeText(rom.copyOfRange(start, offset++))
            Move(i + 1, text, byte(0x38000 + 6 * i + 5), i + 1 in hms)
        }
    }

    fun move(id: Int) = moves[id - 1]

    fun read(species: Int): Portrait {
        require(species in 1..190)
        val number = byte(0x41024 + species - 1)
        require(number in 1..151)
        val stats = if (number == 151) 0x425B else 0x383DE + 28 * (number - 1)
        require(byte(stats) == number)
        val bank =
            when {
                number == 151 -> 1
                species < 0x1F -> 9
                species < 0x4A -> 10
                species < 0x74 -> 11
                species < 0x99 -> 12
                else -> 13
            }
        val address = byte(stats + 11) + 256 * byte(stats + 12)
        require(address in 0x4000..0x7FFF)
        val start = bank * 0x4000 + (address and 0x3FFF)
        val size = (byte(start) and 15) * 8
        require(size in 40..56 && byte(start) == byte(stats + 10) && size == (byte(start) shr 4) * 8)
        val reader = PlaneReader(rom, start + 1, size)
        val shift = reader.bits(1)
        val first = reader.plane()
        val mode = if (reader.bits(1) == 0) 0 else reader.bits(1) + 1
        val second = reader.plane()
        // Horizontal prefix XOR restores each differential plane. Some records
        // then express plane two as a difference from the first plane.
        val pixels = ByteArray(size * size)
        for (y in 0 until size) {
            var a = 0
            var b = 0
            for (x in 0 until size) {
                val i = y * size + x
                a = a xor first[i].toInt()
                b = if (mode == 1) second[i].toInt() else b xor second[i].toInt()
                val other = if (mode == 0) b else b xor a
                pixels[i] = ((a shl shift) or (other shl (1 - shift))).toByte()
            }
        }
        return Portrait(size, pixels)
    }

    private class PlaneReader(private val data: ByteArray, offset: Int, private val width: Int) {
        private var cursor = offset * 8
        private val limit = ((offset / 0x4000) + 1) * 0x4000 * 8

        fun bits(count: Int): Int {
            require(cursor + count <= limit)
            var value = 0
            repeat(count) {
                val bit = (data[cursor / 8].toInt() ushr (7 - cursor % 8)) and 1
                value = value * 2 + bit
                cursor++
            }
            return value
        }

        fun plane(): ByteArray {
            val pixels = ByteArray(width * width)
            val pairs = pixels.size / 2
            var index = 0
            var literals = bits(1) != 0
            while (index < pairs) {
                if (literals) {
                    val pair = bits(2)
                    if (pair == 0) {
                        literals = false
                        continue
                    }
                    // The stream proceeds down a two-pixel strip before moving right.
                    val i = (index % width) * width + (index / width) * 2
                    pixels[i] = (pair shr 1).toByte()
                    pixels[i + 1] = (pair and 1).toByte()
                    index++
                } else {
                    var length = 1
                    while (bits(1) == 1) require(++length <= 11)
                    index += (1 shl length) - 1 + bits(length)
                    require(index <= pairs)
                    literals = true
                }
            }
            return pixels
        }
    }
}
