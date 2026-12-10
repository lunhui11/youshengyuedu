package com.example.voicebook.domain

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

object TextDecoder {
    const val MAX_BYTES = 20L * 1024 * 1024
    data class Decoded(val text: String, val charset: String)

    fun decode(bytes: ByteArray): Decoded {
        val bom = when {
            bytes.starts(0xEF, 0xBB, 0xBF) -> Pair("UTF-8", 3)
            bytes.starts(0xFF, 0xFE) -> Pair("UTF-16LE", 2)
            bytes.starts(0xFE, 0xFF) -> Pair("UTF-16BE", 2)
            else -> null
        }
        if (bom != null) return Decoded(String(bytes, bom.second, bytes.size - bom.second, Charset.forName(bom.first)), bom.first)
        for (name in listOf("UTF-8", "GB18030", "GBK")) {
            try {
                val decoder = Charset.forName(name).newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                return Decoded(decoder.decode(ByteBuffer.wrap(bytes)).toString(), name)
            } catch (_: Exception) { }
        }
        return Decoded(String(bytes, Charset.forName("GB18030")), "GB18030")
    }

    private fun ByteArray.starts(vararg values: Int) = size >= values.size && values.indices.all { this[it].toInt() and 0xff == values[it] }
}
