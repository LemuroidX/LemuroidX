package com.swordfish.lemuroid.app.mobile.feature.walker

import java.io.File

internal fun WalkFiles(file: File, folder: File, retire: () -> Unit) = WalkFiles(
    object : Battery {
        override val name = file.name
        override fun load() = file.takeIf { it.length() > 0 }?.readBytes()
        override fun reserve(expected: ByteArray) { check(expected.contentEquals(load())) }
        override fun release() = Unit
        override fun install(expected: ByteArray?, data: ByteArray) {
            check(expected.contentEquals(load()))
            retire()
            file.writeBytes(data)
        }
    },
    folder,
)
