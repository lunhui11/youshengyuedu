package com.example.voicebook.domain

import org.junit.Assert.*
import org.junit.Test

class SpeechAudioEdgesTest {
    @Test fun trimsOnlyEdgesAndKeepsInternalPausesAndQuietTail() {
        val source=FloatArray(3000)
        for(i in 500..800) source[i]=.05f
        for(i in 1200..1400) source[i]=.02f
        for(i in 1401..1430) source[i]=.0004f
        val result=trimSpeechEdges(source,1000)
        assertEquals(1061,result.size)
        assertEquals(.05f,result[100]); assertEquals(0f,result[450])
        assertEquals(.0004f,result[960]);assertEquals(0f,result.last())
    }
    @Test fun silenceAndShortAudioAreBoundedAndSafe() {
        assertEquals(60,trimSpeechEdges(FloatArray(1000),1000).size)
        assertArrayEquals(floatArrayOf(.1f,.2f),trimSpeechEdges(floatArrayOf(.1f,.2f),1000),0f)
        assertEquals(0,trimSpeechEdges(floatArrayOf(),24000).size)
    }
}
