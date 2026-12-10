package com.example.voicebook.domain

import org.junit.Assert.*
import org.junit.Test

class ChineseVoiceFrontendTest {
    @Test fun longestDictionaryWordPreservesPolyphonicPronunciation() {
        val f = ChineseVoiceFrontend.load("sil 0\neos 1\n#0 3\nzh 4\nch 5\nong4 6\nong2 7\nq 8\ning4 9".reader(),
            "重 zh ong4 #0\n庆 q ing4 #0\n重庆 ch ong2 #0 q ing4 #0".reader())
        assertArrayEquals(longArrayOf(0,5,7,3,8,9,3,0,1), f.encode("重庆。"))
    }
    @Test fun normalizesYearMoneyPhoneAndFullWidthNumbers() {
        assertEquals("二零二六年十月十九日，一百零一元，百分之十二点五，零一零一二三四五六七八。",
            ChineseVoiceFrontend.normalizeNumbers("2026年10月19日，１０１元，12.5%，01012345678。"))
        assertEquals("一万零一、一千一百一十、一百一十、一万零一十", ChineseVoiceFrontend.normalizeNumbers("10001、1110、110、10010"))
    }
    @Test fun sentenceUnitsPreserveAllCharactersAndUnicodeBoundaries() {
        val text = "第一句。" + "你好🙂".repeat(50) + "！结束。"
        val units = ChineseVoiceFrontend.units(text, 11)
        assertEquals(text, units.joinToString("") { it.text })
        assertTrue(units.all { it.text.length <= 11 && !it.text.last().isHighSurrogate() })
        assertEquals("第一句。", units.first().text)
        units.forEach { assertEquals(it.text, text.substring(it.start, it.start + it.text.length)) }
    }
    @Test fun builtinVoiceIdsCannotCollideWithSystemVoiceNames() {
        assertEquals(99, ChineseVoiceFrontend.speakerId(ChineseVoiceFrontend.voiceId(99)))
        assertNull(ChineseVoiceFrontend.speakerId("zh-cn-x-local"))
        assertNull(ChineseVoiceFrontend.speakerId("builtin:aishell3:174"))
    }
    @Test(expected = IllegalArgumentException::class) fun unknownChineseCharacterIsNotSilentlyDropped() {
        ChineseVoiceFrontend.load("sil 0\neos 1\n#0 3".reader(), "".reader()).encode("龘")
    }
}
