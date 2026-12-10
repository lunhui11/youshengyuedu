package com.example.voicebook.domain

data class SpeechPosition(val segment: Int = 0, val offset: Int = 0) : Comparable<SpeechPosition> {
    override fun compareTo(other: SpeechPosition): Int =
        compareValuesBy(this, other, SpeechPosition::segment, SpeechPosition::offset)
}

data class SpeechSpan(val start: Int, val end: Int, val position: SpeechPosition)
data class SpeechChunk(
    val id: String, val text: String, val start: SpeechPosition, val end: SpeechPosition,
    val spans: List<SpeechSpan>
) {
    fun positionAt(character: Int): SpeechPosition {
        val span = spans.firstOrNull { character < it.end } ?: return end
        return span.position.copy(offset = span.position.offset + (character - span.start).coerceAtLeast(0))
    }
}

/** Single-owner queue: Android callbacks must be dispatched to the service's main thread. */
class SpeechQueue(
    texts: List<String>, private val limit: Int = 3980, private val separateSegments: Boolean = false
) {
    private val texts = texts.map(SpeechText::normalize)
    private val pending = ArrayDeque<SpeechChunk>()
    private var cursor = SpeechPosition()
    private var epoch = 0L
    private var serial = 0L
    var position = SpeechPosition()
        private set
    val isFinished get() = cursor.segment >= texts.size && pending.isEmpty()
    val size get() = pending.size

    init { require(limit >= 2) }

    fun reset(at: SpeechPosition = position) {
        epoch++
        pending.clear()
        position = clamp(at)
        cursor = position
    }

    fun fill(depth: Int = 3): List<SpeechChunk> = buildList {
        while (pending.size < depth && cursor.segment < texts.size) {
            val chunk = nextChunk() ?: break
            pending.addLast(chunk)
            add(chunk)
        }
    }

    fun started(id: String): SpeechPosition? =
        pending.firstOrNull()?.takeIf { it.id == id }?.let {
            position = maxOf(position, it.start)
            position
        }

    fun range(id: String, character: Int): SpeechPosition? =
        pending.firstOrNull()?.takeIf { it.id == id }?.let {
            position = maxOf(position, it.positionAt(character.coerceIn(0, it.text.length)))
            position
        }

    fun completed(id: String): Boolean {
        val chunk = pending.firstOrNull()?.takeIf { it.id == id } ?: return false
        pending.removeFirst()
        position = maxOf(position, chunk.end)
        return true
    }

    fun contains(id: String) = pending.any { it.id == id }

    private fun clamp(at: SpeechPosition): SpeechPosition {
        var segment = at.segment.coerceIn(0, texts.size)
        var offset = if (segment < texts.size) at.offset.coerceIn(0, texts[segment].length) else 0
        while (segment < texts.size && offset == texts[segment].length) { segment++; offset = 0 }
        return SpeechPosition(segment, offset)
    }

    private fun nextChunk(): SpeechChunk? {
        cursor = clamp(cursor)
        if (cursor.segment >= texts.size) return null
        val start = cursor
        val out = StringBuilder()
        val spans = mutableListOf<SpeechSpan>()
        while (cursor.segment < texts.size && out.length < limit) {
            val text = texts[cursor.segment]
            val room = limit - out.length
            var end = minOf(text.length, cursor.offset + room)
            // Do not cut an emoji/supplementary Chinese character in half.
            if (end < text.length && end > cursor.offset && text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end--
            if (end == cursor.offset) break
            val from = out.length
            out.append(text, cursor.offset, end)
            spans += SpeechSpan(from, out.length, cursor)
            cursor = clamp(if (end == text.length) SpeechPosition(cursor.segment + 1) else cursor.copy(offset = end))
            if (separateSegments) break
        }
        return SpeechChunk("$epoch-${++serial}", out.toString(), start, cursor, spans)
    }
}
