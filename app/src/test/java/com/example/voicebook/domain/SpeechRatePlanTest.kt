package com.example.voicebook.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechRatePlanTest {
    @Test fun fastStartUsesNativeRateInsteadOfGeneratingUnusedSamples() {
        val plan=SpeechRatePlan.start(1.5f)
        assertEquals(1.5f,plan.synthesisRate,0f)
        assertEquals(1f,plan.playbackSpeed(1.5f),0f)
    }
    @Test fun liveRateChangesKeepOneTimebase() {
        val plan=SpeechRatePlan.start(1.5f)
        for(rate in listOf(.5f,1f,1.5f,2f,2.5f))
            assertEquals(rate,plan.synthesisRate*plan.playbackSpeed(rate),.00001f)
        assertEquals(1.5f,plan.synthesisRate,0f)
    }
    @Test fun slowStartAvoidsGeneratingExtraSamples() {
        val plan=SpeechRatePlan.start(.5f)
        assertEquals(1f,plan.synthesisRate,0f)
        assertEquals(.5f,plan.playbackSpeed(.5f),0f)
    }
    @Test fun ratesAreFiniteAndBounded() {
        assertEquals(1f,SpeechRatePlan.start(Float.NaN).synthesisRate,0f)
        assertEquals(1f,SpeechRatePlan.start(Float.POSITIVE_INFINITY).playbackSpeed(Float.NaN),0f)
        assertEquals(2.5f,SpeechRatePlan.start(100f).synthesisRate,0f)
        assertEquals(.5f,SpeechRatePlan.start(1f).playbackSpeed(-5f),0f)
    }
}
