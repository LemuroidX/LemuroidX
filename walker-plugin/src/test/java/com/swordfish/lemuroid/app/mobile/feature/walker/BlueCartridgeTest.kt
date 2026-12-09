package com.swordfish.lemuroid.app.mobile.feature.walker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeNotNull
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class BlueCartridgeTest {
    @Test fun refusesOtherCartridges() {
        assertThrows(IllegalArgumentException::class.java) { BlueCartridge(ByteArray(1048576).inputStream()) }
    }

    @Test fun readPersonalCartridge() {
        val path = System.getenv("WALKER_BLUE_ROM")
        assumeNotNull(path)
        val reader = File(checkNotNull(path)).inputStream().use { BlueCartridge(it) }
        val hash = MessageDigest.getInstance("SHA-256")
        var count = 0
        for (species in 1..190) {
            if (runCatching { growth(species) }.isFailure) continue
            val sprite = reader.read(species)
            assertEquals(sprite.size * sprite.size, sprite.shades.size)
            assertEquals(setOf<Byte>(0, 1, 2, 3), sprite.shades.toSet())
            hash.update(sprite.shades)
            count++
        }
        assertEquals(151, count)
        assertEquals(
            "6c937416ed48f2512319e9bac492bbd1b175aacd916eea9017648df2576bdb03",
            hash.digest().joinToString("") { "%02x".format(it) },
        )
    }
}
