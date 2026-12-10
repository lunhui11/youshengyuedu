package com.example.voicebook.domain

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class SpeechQueueTest {
    @Test fun wholeBookHasNoRepeatedOrMissingCharactersAcrossRefills() {
        val texts = List(200) { "第${it}段 " + "内容🙂".repeat(Random(it).nextInt(1, 50)) }
        val queue = SpeechQueue(texts, limit = 41)
        val plans = ArrayDeque(queue.fill())
        val spoken = StringBuilder()
        while (plans.isNotEmpty()) {
            val plan = plans.removeFirst()
            assertTrue(plan.text.length <= 41)
            assertFalse(plan.text.last().isHighSurrogate())
            queue.started(plan.id)
            spoken.append(plan.text)
            assertTrue(queue.completed(plan.id))
            plans.addAll(queue.fill())
        }
        assertTrue(queue.isFinished)
        assertEquals(texts.joinToString("") { SpeechText.normalize(it) }, spoken.toString())
    }

    @Test fun duplicateAndOutOfOrderCallbacksCannotMoveProgressBack() {
        val q = SpeechQueue(listOf("AAAA", "BBBB", "CCCC", "DDDD"), 4)
        val plans = q.fill()
        assertNull(q.started(plans[1].id))
        assertFalse(q.completed(plans[1].id))
        assertTrue(q.completed(plans[0].id))
        q.range(plans[1].id, 3)
        val position = q.position
        assertFalse(q.completed(plans[0].id))
        assertNull(q.range(plans[0].id, 0))
        assertEquals(position, q.position)
    }

    @Test fun seekAndPauseInvalidateAllOldTasksAndResumeAtReportedCharacter() {
        val q = SpeechQueue(listOf("ABCDEFGHIJKL", "MNOP"), 4)
        val old = q.fill()
        q.range(old.first().id, 2)
        q.reset()
        assertEquals("CDEF", q.fill().first().text)
        assertFalse(q.completed(old.first().id))
        q.reset(SpeechPosition(1))
        assertEquals("MNOP", q.fill().first().text)
        q.reset(SpeechPosition(0))
        assertEquals("ABCD", q.fill().first().text)
    }

    @Test fun rangeMapsAcrossParagraphsAndIgnoresRegressiveRanges() {
        val q = SpeechQueue(listOf("一 二", "三四", "五六"), 5)
        val plan = q.fill().first()
        assertEquals(SpeechPosition(1, 1), q.range(plan.id, 3))
        assertEquals(SpeechPosition(1, 1), q.range(plan.id, 0))
    }

    @Test fun emptyAndWhitespaceOnlyBooksFinishWithoutRecursion() {
        val q = SpeechQueue(List(10000) { " \n\t" })
        assertTrue(q.fill().isEmpty())
        assertTrue(q.isFinished)
    }

    @Test fun longRoleSegmentIsSplitWithoutDroppingItsTail() {
        val q = SpeechQueue(listOf("123456789", "下一段"), 4, separateSegments = true)
        val plans = ArrayDeque(q.fill(1))
        val spoken = StringBuilder()
        while (plans.isNotEmpty()) {
            val p = plans.removeFirst(); spoken.append(p.text)
            assertTrue(q.completed(p.id)); plans.addAll(q.fill(1))
        }
        assertEquals("123456789下一段", spoken.toString())
    }
}
