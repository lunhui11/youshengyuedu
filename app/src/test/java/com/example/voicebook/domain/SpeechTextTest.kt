package com.example.voicebook.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechTextTest {
    @Test fun removesSpacesTabsAndLineBreaks() {
        assertEquals("你好，世界。", SpeechText.normalize("你 好，\t世\r\n界。"))
    }

    @Test fun keepsPunctuationForNaturalProsody() {
        assertEquals("你好！再见。", SpeechText.normalize("你好！ 再见。"))
    }
}
