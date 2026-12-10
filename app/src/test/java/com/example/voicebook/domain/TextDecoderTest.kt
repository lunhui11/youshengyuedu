package com.example.voicebook.domain

import org.junit.Assert.*
import org.junit.Test
import java.nio.charset.Charset

class TextDecoderTest {
    @Test fun utf8WithoutBom() { val d=TextDecoder.decode("你好，世界".toByteArray());assertEquals("UTF-8",d.charset);assertEquals("你好，世界",d.text) }
    @Test fun utf16Bom() { val body="中文".toByteArray(Charsets.UTF_16LE);val d=TextDecoder.decode(byteArrayOf(0xFF.toByte(),0xFE.toByte())+body);assertEquals("UTF-16LE",d.charset);assertEquals("中文",d.text) }
    @Test fun gb18030() { val d=TextDecoder.decode("林黛玉说道".toByteArray(Charset.forName("GB18030")));assertEquals("GB18030",d.charset);assertEquals("林黛玉说道",d.text) }
}
