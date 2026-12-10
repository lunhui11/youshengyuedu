package com.example.voicebook.domain

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ReaderV5Test {
    @Test fun bundledVoiceMetadataMatchesEveryModelSpeaker() {
        val base=File("src/main/assets/voices/aishell3")
        val voices=VoiceCatalog.load(File(base,"speakers.txt").reader(),File(base,"spk-info.txt").reader())
        assertEquals(174,voices.size)
        assertEquals(138,voices.count { it.gender=="female" })
        assertEquals(36,voices.count { it.gender=="male" })
        assertEquals("SSB0038",voices[7].speaker)
        assertEquals("女声",voices[7].genderLabel)
        assertEquals("男声",voices[10].genderLabel)
        assertEquals((1..174).toList(),voices.map { it.number })
    }
    @Test fun missingMetadataIsUnknownNotInventedGender() {
        val voice=VoiceCatalog.load("SSB-missing\n".reader(),"# empty".reader()).single()
        assertNull(voice.gender);assertEquals("未标注",voice.genderLabel)
    }
    @Test fun tappingWhilePlayingRequestsImmediateContinuation() {
        assertEquals(ParagraphTap(3,true),paragraphTap(3,10,true))
    }
    @Test fun tappingWhilePausedDoesNotAutoplayAndBoundsAreSafe() {
        assertEquals(ParagraphTap(9,false),paragraphTap(999,10,false))
        assertEquals(ParagraphTap(0,false),paragraphTap(-1,10,false))
        assertNull(paragraphTap(0,0,true))
    }
    @Test fun seekClearsBufferedSpeechAndRejectsPreviousCallbacks() {
        val queue=SpeechQueue(listOf("甲段故事。","乙段故事。","丙段故事。","丁段故事。"),limit=6)
        val old=queue.fill(3)
        queue.started(old.first().id)
        queue.reset(SpeechPosition(3))
        val next=queue.fill(3)
        old.forEach { assertNull(queue.started(it.id));assertNull(queue.range(it.id,3));assertFalse(queue.completed(it.id)) }
        assertEquals(3,queue.position.segment)
        assertEquals(SpeechPosition(3),queue.started(next.first().id))
        assertTrue(next.first().text.startsWith("丁"))
    }
}
