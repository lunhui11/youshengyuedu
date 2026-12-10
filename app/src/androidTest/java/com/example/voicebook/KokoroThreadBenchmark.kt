package com.example.voicebook

import android.content.Intent
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voicebook.tts.KokoroVoiceModel
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Explicit diagnostic only: fixed text, sequential sessions, never uses the private library. */
@RunWith(AndroidJUnit4::class)
class KokoroThreadBenchmark {
    @Test fun compareNativeRates() {
        val inst=InstrumentationRegistry.getInstrumentation()
        val context=inst.targetContext
        context.startActivity(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        inst.waitForIdleSync()
        for(threads in listOf(4,8)) {
            KokoroVoiceModel.open(context,threads).use { model ->
                model.synthesize("新的故事开始了。",0,1f)
                for(rate in listOf(1f,1.5f,2f)) for(round in 0..1) {
                    val start=System.nanoTime()
                    val audio=model.synthesize("夜色渐深，窗外的风轻轻翻动书页。新的故事开始了。",0,rate)
                    val elapsed=(System.nanoTime()-start)/1000000
                    val duration=audio.samples.size*1000L/model.sampleRate
                    assertTrue(duration>1000)
                    Log.i("VoicebookThreadBench","threads=$threads rate=$rate round=$round gen_ms=$elapsed pcm_ms=$duration")
                }
            }
        }
    }
    @Test fun compareThreadCounts() {
        val inst=InstrumentationRegistry.getInstrumentation()
        val context=inst.targetContext
        context.startActivity(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        inst.waitForIdleSync()
        for(threads in listOf(4,2,1,6)) {
            KokoroVoiceModel.open(context,threads).use { model ->
                model.synthesize("新的故事开始了。",0,1f)
                for(round in 0..1) {
                    val start=System.nanoTime()
                    val audio=model.synthesize("夜色渐深，窗外的风轻轻翻动书页。新的故事开始了。",0,1f)
                    val elapsed=(System.nanoTime()-start)/1000000
                    val duration=audio.samples.size*1000L/model.sampleRate
                    assertTrue(duration>1000)
                    Log.i("VoicebookThreadBench","threads=$threads round=$round gen_ms=$elapsed pcm_ms=$duration")
                }
            }
        }
    }
}
