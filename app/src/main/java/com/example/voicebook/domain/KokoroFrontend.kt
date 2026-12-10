package com.example.voicebook.domain

import java.io.Reader

/** Chinese-only dictionary path: no Python, espeak, network or GPL phonemizer. */
class KokoroFrontend private constructor(private val tokens: Map<String, Long>, private val lexicon: Map<String, LongArray>) {
    private val maxWord = lexicon.keys.maxOf { it.length }.coerceAtMost(32)
    fun encode(text: String): LongArray {
        val normalized = ChineseVoiceFrontend.normalizeNumbers(text).filterNot { it.isWhitespace() }
        val result = mutableListOf(0L)
        var cursor = 0
        var spoken = false
        while (cursor < normalized.length) {
            val c = normalized[cursor]
            val punctuation = when(c) { '，','、' -> ","; '。' -> "."; '！' -> "!"; '？' -> "?"; '；' -> ";"; '：' -> ":"; '…' -> "…"; else -> null }
            if (punctuation != null || c in ",.!?;:") {
                tokens[punctuation ?: c.toString()]?.let { if(result.lastOrNull()!=it) result+=it }; cursor++; continue
            }
            if (c in "“”\"‘’「」『』（）()[]【】—-") { cursor++; continue }
            var found = false
            for (length in minOf(maxWord, normalized.length-cursor) downTo 1) {
                val phones = lexicon[normalized.substring(cursor,cursor+length)] ?: continue
                result.addAll(phones.toList()); cursor+=length; spoken=true; found=true; break
            }
            if (!found) {
                val letter = "ABCDEFGHIJKLMNOPQRSTUVWXYZ".indexOf(c.uppercaseChar())
                if (letter >= 0) {
                    for (ch in letterNames[letter]) lexicon[ch.toString()]?.let { result.addAll(it.toList()); spoken=true }
                } else if (Character.isIdeographic(normalized.codePointAt(cursor))) {
                    throw IllegalArgumentException("内置词典暂不支持“${String(Character.toChars(normalized.codePointAt(cursor)))}”，请改用系统引擎或 MultiTTS")
                }
                cursor += Character.charCount(normalized.codePointAt(cursor))
            }
        }
        if (!spoken) return longArrayOf()
        result+=0L
        require(result.size-2 < 510) { "单句过长，请缩短后重试" }
        return result.toLongArray()
    }
    companion object {
        private val letterNames = listOf("诶","比","西","迪","伊","艾弗","吉","艾尺","艾","杰","开","艾勒","艾姆","恩","欧","皮","丘","阿尔","艾斯","提","优","维","达布溜","艾克斯","歪","贼德")
        fun load(tokenReader: Reader, lexiconReader: Reader): KokoroFrontend {
            val whitespace=Regex("\\s+")
            val tokens=tokenReader.buffered().useLines { lines -> lines.filter { it.isNotBlank() }.associate { line ->
                val parts=line.trim().split(whitespace)
                (if(parts.size==1) " " else parts[0]) to parts.last().toLong()
            } }
            val lexicon=lexiconReader.buffered().useLines { lines -> lines.filter { it.isNotBlank() }.mapNotNull { line ->
                val parts=line.trim().split(whitespace)
                // Upstream contains explicit OOV markers (❓). Do not silently drop a syllable:
                // omit such phrases so lookup falls back to shorter known entries, or reports OOV.
                if(parts.size<2 || parts.drop(1).any { it !in tokens }) null
                else parts[0] to parts.drop(1).map { tokens.getValue(it) }.toLongArray()
            }.toMap() }
            require(lexicon.isNotEmpty())
            return KokoroFrontend(tokens,lexicon)
        }
    }
}
