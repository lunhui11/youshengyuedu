package com.example.voicebook

import android.content.Intent
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voicebook.tts.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@RunWith(AndroidJUnit4::class)
class StreamingPlaybackTest {
    @Before fun keepVisible() {
        val inst=InstrumentationRegistry.getInstrumentation()
        inst.targetContext.startActivity(Intent(inst.targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        inst.waitForIdleSync()
    }

    @Test fun readySentenceStartsBeforeRemainingSynthesis() {
        val allowSecond=CountDownLatch(1);val secondEntered=CountDownLatch(1)
        val started=CountDownLatch(1);val done=CountDownLatch(1)
        val starts=AtomicInteger();val completions=AtomicInteger()
        val ranges=Collections.synchronizedList(mutableListOf<Int>())
        val errors=Collections.synchronizedList(mutableListOf<String>())
        val model=object:LocalVoiceModel {
            override val sampleRate=24000
            override val speakerCount=1
            override fun synthesize(text:String,speaker:Int,speed:Float):VoiceAudio {
                if("第二段" in text) { secondEntered.countDown();check(allowSecond.await(8,TimeUnit.SECONDS)) }
                return VoiceAudio(FloatArray(24000),listOf(AudioBoundary(0,0)))
            }
            override fun close() {}
        }
        val player=BuiltinVoicePlayer(model,object:BuiltinVoicePlayer.Listener {
            override fun started(id:String) { starts.incrementAndGet();started.countDown() }
            override fun range(id:String,character:Int) { ranges.add(character) }
            override fun done(id:String) { completions.incrementAndGet();done.countDown() }
            override fun error(id:String,message:String) { errors.add(message) }
        })
        try {
            assertTrue(player.enqueue("chunk","第一段。第二段。第三段。",0,1f,1f,true))
            assertTrue(secondEntered.await(3,TimeUnit.SECONDS))
            assertTrue("first sentence is blocked by later synthesis",started.await(2,TimeUnit.SECONDS))
            assertEquals(0,completions.get())
            allowSecond.countDown()
            assertTrue(done.await(8,TimeUnit.SECONDS))
            assertEquals(1,starts.get());assertEquals(1,completions.get())
            assertEquals(listOf(0,4,8),ranges.toList());assertTrue(errors.isEmpty())
        } finally { allowSecond.countDown();player.close() }
    }

    @Test fun stopRejectsLateOldAudioAndCallbacks() {
        val entered=CountDownLatch(1);val release=CountDownLatch(1);val done=CountDownLatch(1)
        val ids=Collections.synchronizedList(mutableListOf<String>())
        val errors=Collections.synchronizedList(mutableListOf<String>())
        val model=object:LocalVoiceModel {
            override val sampleRate=24000
            override val speakerCount=1
            @Synchronized override fun synthesize(text:String,speaker:Int,speed:Float):VoiceAudio {
                if("旧" in text) { entered.countDown();check(release.await(8,TimeUnit.SECONDS)) }
                return VoiceAudio(FloatArray(12000),listOf(AudioBoundary(0,0)))
            }
            override fun close() {}
        }
        val player=BuiltinVoicePlayer(model,object:BuiltinVoicePlayer.Listener {
            override fun started(id:String) { ids.add(id) }
            override fun range(id:String,character:Int) { ids.add(id) }
            override fun done(id:String) { ids.add(id);done.countDown() }
            override fun error(id:String,message:String) { errors.add(id) }
        })
        try {
            assertTrue(player.enqueue("old","旧内容。",0,1f,1f,true))
            assertTrue(entered.await(3,TimeUnit.SECONDS))
            player.stop()
            assertTrue(player.enqueue("new","新内容。",0,1f,1f,true))
            release.countDown()
            assertTrue(done.await(5,TimeUnit.SECONDS))
            assertTrue(ids.isNotEmpty());assertTrue(ids.all { it=="new" });assertTrue(errors.isEmpty())
        } finally { release.countDown();player.close() }
    }

    @Test fun nativeFirstAudioDoesNotWaitForWholeLongChunk() {
        val lease=VoiceModelPool.acquire(InstrumentationRegistry.getInstrumentation().targetContext)
        val generated=AtomicInteger();val firstGenerated=AtomicInteger(-1)
        val starts=AtomicInteger();val firstMs=AtomicLong(-1);val lastGenMs=AtomicLong(-1)
        val done=CountDownLatch(1);val ranges=Collections.synchronizedList(mutableListOf<Int>())
        val errors=Collections.synchronizedList(mutableListOf<String>())
        val text="夜色渐深，窗外的风轻轻翻动书页。新的故事开始了。".repeat(3)
        val start=System.nanoTime()
        val model=object:LocalVoiceModel {
            override val sampleRate=lease.model.sampleRate
            override val speakerCount=lease.model.speakerCount
            override fun synthesize(text:String,speaker:Int,speed:Float):VoiceAudio =
                lease.model.synthesize(text,speaker,speed).also {
                    generated.addAndGet(text.length);lastGenMs.set((System.nanoTime()-start)/1000000)
                }
            override fun close() {}
        }
        BuiltinVoicePlayer(model,object:BuiltinVoicePlayer.Listener {
            override fun started(id:String) {
                starts.incrementAndGet();firstGenerated.set(generated.get());firstMs.set((System.nanoTime()-start)/1000000)
            }
            override fun range(id:String,character:Int) { ranges.add(character) }
            override fun done(id:String) { done.countDown() }
            override fun error(id:String,message:String) { errors.add(message) }
        },lease::close).use { player ->
            assertTrue(player.enqueue("long",text,0,1.5f,1f,true))
            assertTrue(done.await(50,TimeUnit.SECONDS));assertTrue(errors.isEmpty())
            Log.i("VoicebookStreamPerf","first_ms=${firstMs.get()} last_gen_ms=${lastGenMs.get()} generated_at_start=${firstGenerated.get()} total_chars=${text.length}")
            assertEquals(1,starts.get());assertEquals(text.length,generated.get())
            assertTrue("waited for whole chunk",firstGenerated.get() in 1 until text.length)
            assertTrue(ranges.isNotEmpty());assertTrue(ranges.all { it in text.indices })
            assertEquals(ranges.sorted(),ranges.toList())
        }
    }
}
