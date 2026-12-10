package com.example.voicebook.domain

import java.io.Reader

/** AISHELL3's phoneme dictionary frontend; no network or external phonemizer. */
class ChineseVoiceFrontend private constructor(
    private val tokens: Map<String, Long>, private val lexicon: Map<String, LongArray>
) {
    data class UnitText(val text: String, val start: Int)
    private val maxWord = (lexicon.keys.maxOfOrNull { it.length } ?: 1).coerceAtMost(32)

    fun encode(text: String): LongArray {
        val normalized = normalizeNumbers(text)
        val result = mutableListOf(tokens.getValue("sil"))
        var cursor = 0
        var spoken = false
        while (cursor < normalized.length) {
            val character = normalized[cursor]
            if (character.isWhitespace() || character in "“”\"‘’「」『』（）()[]【】") { cursor++; continue }
            if (character in "，、,：:；;。.!！?？…—-") {
                if (result.lastOrNull() != tokens["#0"]) result += tokens.getValue("#0")
                cursor++; continue
            }
            var found = false
            for (length in minOf(maxWord, normalized.length - cursor) downTo 1) {
                val phones = lexicon[normalized.substring(cursor, cursor + length)] ?: continue
                phones.forEach { result += it }; cursor += length; found = true; spoken = true; break
            }
            if (!found) {
                // Latin words are spelled with Chinese letter names instead of disappearing.
                val spelling = letterNames[character.uppercaseChar()]
                if (spelling != null) spelling.forEach { c -> lexicon[c.toString()]?.forEach { result += it }; spoken = true }
                else if (Character.isIdeographic(normalized.codePointAt(cursor)))
                    throw IllegalArgumentException("内置词典暂不支持“${String(Character.toChars(normalized.codePointAt(cursor)))}”，请改用系统引擎或 MultiTTS")
                cursor += if (character.isHighSurrogate() && cursor + 1 < normalized.length && normalized[cursor + 1].isLowSurrogate()) 2 else 1
            }
        }
        if (!spoken) return LongArray(0)
        result += tokens.getValue("sil"); result += tokens.getValue("eos")
        return result.toLongArray()
    }

    companion object {
        const val ENGINE = "builtin:kokoro"
        const val SYSTEM = "system:default"
        const val SPEAKERS = 100
        fun voiceId(speaker: Int) = "$ENGINE:${speaker.coerceIn(0, SPEAKERS - 1)}"
        fun speakerId(voice: String?): Int? = voice?.takeIf { it.startsWith("$ENGINE:") }
            ?.substringAfterLast(':')?.toIntOrNull()?.takeIf { it in 0 until SPEAKERS }
        fun voiceLabel(voice: String) = speakerId(voice)?.let { "中文音色 ${it + 1} · ${VoiceCatalog.kokoroNames[it]}" } ?: voice

        fun load(tokenReader: Reader, lexiconReader: Reader): ChineseVoiceFrontend {
            val whitespace = Regex("\\s+")
            val tokens = tokenReader.buffered().useLines { lines -> lines.filter { it.isNotBlank() }.associate {
                val parts = it.trim().split(whitespace); parts[0] to parts[1].toLong()
            } }
            val lexicon = lexiconReader.buffered().useLines { lines -> lines.filter { it.isNotBlank() }.associate {
                val parts = it.trim().split(whitespace)
                parts[0] to parts.drop(1).map { token -> tokens.getValue(token) }.toLongArray()
            } }
            require(listOf("sil", "eos", "#0").all(tokens::containsKey))
            return ChineseVoiceFrontend(tokens, lexicon)
        }

        /** Small sentence units permit actual audio-boundary tracking and bounded PCM memory. */
        fun units(text: String, maxLength: Int = 48): List<UnitText> = buildList {
            require(maxLength >= 2)
            var start = 0
            while (start < text.length) {
                var end = minOf(text.length, start + maxLength)
                if (end < text.length && text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end--
                val sentenceEnd = (start until end).firstOrNull { text[it] in "。！？.!?；;" }
                if (sentenceEnd != null) end = sentenceEnd + 1
                add(UnitText(text.substring(start, end), start)); start = end
            }
        }

        private val digits = "零一二三四五六七八九"
        private val letterNames = mapOf('A' to "诶", 'B' to "比", 'C' to "西", 'D' to "迪", 'E' to "伊", 'F' to "艾弗", 'G' to "吉",
            'H' to "艾尺", 'I' to "艾", 'J' to "杰", 'K' to "开", 'L' to "艾勒", 'M' to "艾姆", 'N' to "恩", 'O' to "欧",
            'P' to "皮", 'Q' to "丘", 'R' to "阿尔", 'S' to "艾斯", 'T' to "提", 'U' to "优", 'V' to "维", 'W' to "达布溜", 'X' to "艾克斯", 'Y' to "歪", 'Z' to "贼德")

        fun normalizeNumbers(text: String): String {
            var result = text.map { if (it in '０'..'９') '0' + (it - '０') else it }.joinToString("")
            result = Regex("(\\d{2,4})年").replace(result) { m -> m.groupValues[1].map { digits[it - '0'] }.joinToString("") + "年" }
            result = Regex("(\\d+(?:\\.\\d+)?)%").replace(result) { "百分之" + number(it.groupValues[1]) }
            return Regex("\\d+(?:\\.\\d+)?").replace(result) { number(it.value) }
        }
        private fun number(value: String): String {
            if ('.' in value) return number(value.substringBefore('.')) + "点" + value.substringAfter('.').map { digits[it - '0'] }.joinToString("")
            if (value.length >= 7 || (value.length > 1 && value[0] == '0')) return value.map { digits[it - '0'] }.joinToString("")
            val n = value.toLongOrNull() ?: return value
            if (n == 0L) return "零"
            fun group(n: Long): String {
                if (n < 10) return digits[n.toInt()].toString()
                if (n < 100) return (if (n / 10 == 1L) "" else digits[(n / 10).toInt()].toString()) + "十" + if (n % 10 > 0) digits[(n % 10).toInt()].toString() else ""
                val unit = if (n >= 1000) 1000 else 100
                return digits[(n / unit).toInt()].toString() + (if (unit == 1000) "千" else "百") +
                    (if (n % unit == 0L) "" else (if (n % unit < unit / 10) "零" else "") + group(n % unit).let { if (n % unit in 10..19) "一$it" else it })
            }
            return if (n < 10000) group(n) else group(n / 10000) + "万" +
                if (n % 10000 == 0L) "" else (if (n % 10000 < 1000) "零" else "") + group(n % 10000).let { if (n % 10000 in 10..19) "一$it" else it }
        }
    }
}
