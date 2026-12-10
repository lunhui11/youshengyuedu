package com.example.voicebook.domain

import com.example.voicebook.tts.KokoroVoiceModel
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs

class KokoroModelTest {
    private val directory=File("src/main/assets/voices/kokoro")
    @Test fun sentenceEdgesDoNotStackLongSilence() {
        KokoroVoiceModel.openFiles(directory).use { model ->
            val audio=model.synthesize("夜幕降临。",0,1f).samples
            val last=audio.indexOfLast { abs(it)>.0008f }
            println("Kokoro trailing padding ms: ${(audio.size-last-1)*1000/model.sampleRate}")
            assertTrue("trailing padding must be <= 180 ms",audio.size-last-1<=model.sampleRate*180/1000)
        }
    }
    @Test fun chineseCatalogHasVerifiedGenderAndNoInventedStyle() {
        val voices=VoiceCatalog.kokoro()
        assertEquals(100,voices.size); assertEquals(55,voices.count { it.gender=="female" }); assertEquals(45,voices.count { it.gender=="male" })
        assertEquals("zf_001",voices[0].speaker); assertEquals("zm_100",voices.last().speaker)
        assertTrue(voices.all { it.ageGroup==null && it.accent==null })
    }
    @Test fun migrationDoesNotReuseUnrelatedSpeakerOrAlterRate() {
        val migrated=VoiceOptions(engine="builtin:aishell3",speaker=173,rate=1.25f,pitch=1.8f).safe()
        assertEquals(ChineseVoiceFrontend.ENGINE,migrated.engine);assertEquals(0,migrated.speaker)
        assertEquals(1.25f,migrated.rate);assertEquals(1f,migrated.pitch)
    }
    @Test fun spacesNeverInsertPausesAndNumbersAreSpoken() {
        val f=KokoroFrontend.load(File(directory,"tokens.txt").reader(),File(directory,"lexicon-zh.txt").reader())
        assertArrayEquals(f.encode("今天开始阅读。"),f.encode("今天 开始\n阅　读。"))
        assertArrayEquals(f.encode("二零二六年十月"),f.encode("2026年10月"))
        assertEquals(0L,f.encode("你好。").first());assertEquals(0L,f.encode("你好。").last())
    }
    @Test(expected=IllegalArgumentException::class) fun unknownSyllableIsReportedNotSilentlyOmitted() {
        KokoroFrontend.load(File(directory,"tokens.txt").reader(),File(directory,"lexicon-zh.txt").reader()).encode("呣")
    }
    @Test fun actualModelProducesChineseVoicesAndSpeed() {
        KokoroVoiceModel.openFiles(directory).use { model ->
            assertEquals(24000,model.sampleRate);assertEquals(100,model.speakerCount)
            val normal=model.synthesize("夜幕降临，她轻轻翻开书页。",0,1f)
            val fast=model.synthesize("夜幕降临，她轻轻翻开书页。",0,2f)
            val male=model.synthesize("新的故事开始了。",99,1f)
            for(audio in listOf(normal,fast,male)) {
                assertTrue(audio.samples.size>12000);assertTrue(audio.samples.all { it.isFinite() });assertTrue(audio.samples.any { abs(it)>.001f })
                assertEquals(0,audio.boundaries.first().character)
            }
            assertTrue(fast.samples.size<normal.samples.size*.8)
        }
    }
}
