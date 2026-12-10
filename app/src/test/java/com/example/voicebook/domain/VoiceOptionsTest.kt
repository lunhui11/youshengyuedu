package com.example.voicebook.domain

import org.junit.Assert.*
import org.junit.Test

class VoiceOptionsTest {
    @Test fun selectionIsADraftAndDoesNotMutateAppliedOptions() {
        val applied = VoiceOptions(speaker = 0, rate = 1.25f)
        val draft = applied.selecting(ChineseVoiceFrontend.voiceId(99))
        assertEquals(0, applied.speaker)
        assertEquals(99, draft.speaker)
        assertEquals(1.25f, draft.rate)
    }
    @Test fun corruptAndNonFinitePreferencesAreBounded() {
        val safe = VoiceOptions(speaker = 999, rate = Float.NaN, pitch = Float.POSITIVE_INFINITY).safe()
        assertEquals(99, safe.speaker)
        assertEquals(1f, safe.rate)
        assertEquals(1f, safe.pitch)
        assertEquals(.5f, VoiceOptions(rate = -1f, pitch = -3f).safe().rate)
    }
    @Test fun switchingEngineDropsIncompatibleSystemVoice() {
        val old = VoiceOptions(engine = "system.engine", systemVoice = "old-voice", speaker = 8)
        val changed = old.changingEngine(ChineseVoiceFrontend.ENGINE)
        assertNull(changed.systemVoice)
        assertEquals(ChineseVoiceFrontend.voiceId(8), changed.voice)
        assertEquals("old-voice", old.voice)
    }
    @Test fun systemVoiceAndSystemDefaultAreDistinct() {
        val defaults = VoiceOptions(engine = null)
        assertNull(defaults.voice)
        assertEquals("voice-A", defaults.selecting("voice-A").voice)
        assertNull(defaults.selecting("voice-A").changingEngine("other").voice)
    }
    @Test fun searchCanReachEverySpeakerWithoutComposing174DropdownItems() {
        val voices = List(100, ChineseVoiceFrontend::voiceId)
        assertEquals(listOf(ChineseVoiceFrontend.voiceId(99)), filterVoiceNames(voices, "100"))
        assertEquals(100, filterVoiceNames(voices, "  ").size)
        assertTrue(filterVoiceNames(voices, "不存在").isEmpty())
        assertEquals(voices, filterVoiceNames(voices, "中文音色"))
    }
    @Test fun invalidSelectionKeepsPreviousSpeaker() {
        assertEquals(5, VoiceOptions(speaker = 5).selecting("bad:id").speaker)
        assertNull(ChineseVoiceFrontend.speakerId("builtin:aishell3:174"))
    }
}
