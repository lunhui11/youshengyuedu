package com.example.voicebook

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voicebook.tts.KokoroVoiceModel
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import com.example.voicebook.tts.BuiltinVoicePlayer
import com.example.voicebook.tts.LocalVoiceModel
import com.example.voicebook.tts.VoiceAudio
import com.example.voicebook.tts.AudioBoundary
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import android.util.Log
import com.example.voicebook.tts.VoiceModelPool
import org.junit.Before
import android.content.Intent

/** Real ARM inference, not a JVM stand-in. Fixed public text; never opens the user's books. */
@RunWith(AndroidJUnit4::class)
class KokoroDeviceTest {
    @Test fun sustainedNativeRatePlaybackKeepsOrderAndDoesNotRunDry() {
        val lease=VoiceModelPool.acquire(InstrumentationRegistry.getInstrumentation().targetContext)
        val count=10;val done=CountDownLatch(count)
        val errors=Collections.synchronizedList(mutableListOf<String>())
        val completed=Collections.synchronizedList(mutableListOf<Int>())
        val underruns=Collections.synchronizedList(mutableListOf<Int>())
        val text="夜色渐深，窗外的风轻轻翻动书页。新的故事开始了。"
        lateinit var player:BuiltinVoicePlayer
        fun enqueue(index:Int) {
            if(!player.enqueue("$index",text,listOf(0,23,83)[index%3],1.5f,1f,index==0)) errors.add("queue rejected $index")
        }
        player=BuiltinVoicePlayer(lease.model,object:BuiltinVoicePlayer.Listener {
            override fun started(id:String) {}
            override fun range(id:String,character:Int) {
                if(character !in text.indices) errors.add("invalid character offset")
            }
            override fun done(id:String) {
                val index=id.toInt()
                completed.add(index);underruns.add(player.underrunCount())
                if(index+3<count) enqueue(index+3)
                done.countDown()
            }
            override fun error(id:String,message:String) { errors.add(message) }
        },lease::close)
        player.use {
            for(i in 0..2) enqueue(i)
            assertTrue(done.await(80,TimeUnit.SECONDS))
            assertTrue(errors.toString(),errors.isEmpty())
            org.junit.Assert.assertEquals((0 until count).toList(),completed.toList())
            // Ignore initial buffer fill and final natural queue exhaustion.
            val delta=underruns[count-2]-underruns[0]
            Log.i("VoicebookPerf","sustained_chunks=$count sustained_middle_underruns=$delta")
            org.junit.Assert.assertEquals(0,delta)
        }
    }
    @Test fun initialRateUsesNativeSynthesisAndStillAllowsLiveChanges() {
        val observed=Collections.synchronizedList(mutableListOf<Float>())
        val generated=CountDownLatch(1);val done=CountDownLatch(3)
        val completed=Collections.synchronizedList(mutableListOf<String>())
        val errors=Collections.synchronizedList(mutableListOf<String>())
        val model=object:LocalVoiceModel {
            override val sampleRate=24000
            override val speakerCount=1
            override fun synthesize(text:String,speaker:Int,speed:Float):VoiceAudio {
                observed.add(speed);generated.countDown()
                return VoiceAudio(FloatArray(24000),listOf(AudioBoundary(0,0)))
            }
            override fun close() {}
        }
        BuiltinVoicePlayer(model,object:BuiltinVoicePlayer.Listener {
            override fun started(id:String) {}
            override fun range(id:String,character:Int) {}
            override fun done(id:String) { completed.add(id);done.countDown() }
            override fun error(id:String,message:String) { errors.add(message) }
        }).use { player ->
            for(i in 0..2) assertTrue(player.enqueue("$i","固定测试",0,1.5f,1f,i==0))
            assertTrue(generated.await(3,TimeUnit.SECONDS))
            org.junit.Assert.assertEquals(1.5f,observed.first())
            assertTrue(player.updateRate(.5f,1f))
            Thread.sleep(150)
            assertTrue(player.updateRate(2.5f,1f))
            assertTrue(done.await(8,TimeUnit.SECONDS))
            org.junit.Assert.assertEquals(listOf("0","1","2"),completed.toList())
            assertTrue(observed.all { it==1.5f });assertTrue(errors.isEmpty())
        }
    }
    @Before fun keepTargetVisible() {
        val inst=InstrumentationRegistry.getInstrumentation()
        inst.targetContext.startActivity(Intent(inst.targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        inst.waitForIdleSync()
    }
    @Test fun warmModelLeaseAvoidsReinitialization() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val start=System.nanoTime()
        val first=VoiceModelPool.acquire(context)
        val model=first.model
        first.close()
        val middle=System.nanoTime()
        VoiceModelPool.acquire(context).use { next -> org.junit.Assert.assertSame(model,next.model) }
        val end=System.nanoTime()
        Log.i("VoicebookPerf","model_first_ms=${(middle-start)/1000000} model_warm_ms=${(end-middle)/1000000}")
        VoiceModelPool.releaseIdle()
    }
    @Test fun actualConsecutiveSpeechDoesNotUnderrunBetweenChunks() {
        // Exercise the same shared session as the foreground reader, not a duplicate test model.
        val lease=VoiceModelPool.acquire(InstrumentationRegistry.getInstrumentation().targetContext)
        val model=object:LocalVoiceModel {
            override val sampleRate=lease.model.sampleRate
            override val speakerCount=lease.model.speakerCount
            override fun synthesize(text:String,speaker:Int,speed:Float):VoiceAudio {
                val start=System.nanoTime()
                return lease.model.synthesize(text,speaker,speed).also {
                    Log.i("VoicebookPerf","chunk_gen_ms=${(System.nanoTime()-start)/1000000} pcm_ms=${it.samples.size*1000L/sampleRate}")
                }
            }
            override fun close() {}
        }
        val done=CountDownLatch(3);val failed=Collections.synchronizedList(mutableListOf<String>())
        val first=AtomicInteger(-1);val second=AtomicInteger(-1)
        lateinit var player:BuiltinVoicePlayer
        player=BuiltinVoicePlayer(model,object:BuiltinVoicePlayer.Listener {
            override fun started(id:String) {}
            override fun range(id:String,character:Int) {}
            override fun done(id:String) {
                Log.i("VoicebookPerf","chunk_done=$id underruns=${player.underrunCount()}")
                if(id=="0") first.set(player.underrunCount())
                if(id=="1") second.set(player.underrunCount())
                done.countDown()
            }
            override fun error(id:String,message:String) { failed.add(message) }
        },lease::close)
        player.use {
            for(i in 0..2) assertTrue(player.enqueue("$i","夜色渐深，窗外的风轻轻翻动书页。新的故事开始了。",0,1.5f,1f,i==0))
            assertTrue(done.await(40,TimeUnit.SECONDS));assertTrue(failed.isEmpty())
            val delta=second.get()-first.get()
            Log.i("VoicebookPerf","middle_chunk_underruns=$delta")
            org.junit.Assert.assertEquals(0,delta)
        }
    }
    @Test fun liveRateKeepsQueuedAudioAndCompletionOrder() {
        val done=CountDownLatch(3)
        val completed=Collections.synchronizedList(mutableListOf<String>())
        val failed=Collections.synchronizedList(mutableListOf<String>())
        val model=object:LocalVoiceModel {
            override val sampleRate=24000
            override val speakerCount=1
            override fun synthesize(text:String,speaker:Int,speed:Float):VoiceAudio {
                org.junit.Assert.assertEquals(1f,speed)
                return VoiceAudio(FloatArray(24000),listOf(AudioBoundary(0,0)))
            }
            override fun close() {}
        }
        BuiltinVoicePlayer(model,object:BuiltinVoicePlayer.Listener {
            override fun started(id:String) {}
            override fun range(id:String,character:Int) {}
            override fun done(id:String) { completed.add(id);done.countDown() }
            override fun error(id:String,message:String) { failed.add(message) }
        }).use { player ->
            for(i in 0..2) assertTrue(player.enqueue("$i","固定测试",0,1f,1f,i==0))
            Thread.sleep(300)
            assertTrue(player.updateRate(1.5f,1f))
            assertTrue(done.await(12,TimeUnit.SECONDS))
            org.junit.Assert.assertEquals(listOf("0","1","2"),completed.toList())
            assertTrue(failed.isEmpty())
        }
    }
    @Test fun fixedChineseSpeechSurvivesNativeInference() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        KokoroVoiceModel.open(context).use { model ->
            for(speaker in listOf(0,1,55)) {
                val audio=model.synthesize("你好，新的故事开始了。",speaker,1f)
                assertTrue(audio.samples.size>12000)
                assertTrue(audio.samples.all { it.isFinite() })
                assertTrue(audio.samples.any { abs(it)>.001f })
            }
        }
    }
}
