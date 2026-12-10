package com.example.voicebook

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.voicebook.domain.RuleBasedAnalyzer
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Before
import android.content.Intent
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.example.voicebook.data.ReadingAnalysisCache
import java.io.File
import org.junit.Assert.*

@RunWith(AndroidJUnit4::class)
class ReadingPerformanceTest {
    @Before fun keepTargetVisible() {
        val inst=InstrumentationRegistry.getInstrumentation()
        inst.targetContext.startActivity(Intent(inst.targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        inst.waitForIdleSync()
    }
    @Test(timeout=20000) fun baselineRepeatedFullBookAnalysis() {
        val text=buildString { repeat(12000) { i ->
            append("林${('明'.code+i%32).toChar()}说：“你好，新的故事开始了。”微风吹过窗前，书页轻轻翻动。\n")
        } }
        val start=System.nanoTime()
        val first=RuleBasedAnalyzer().analyze(text,emptyMap())
        val middle=System.nanoTime()
        val second=RuleBasedAnalyzer().analyze(text,emptyMap())
        val end=System.nanoTime()
        assertTrue(first.segments==second.segments)
        Log.i("VoicebookPerf","analysis_first_ms=${(middle-start)/1000000} analysis_repeat_ms=${(end-middle)/1000000} chars=${text.length}")
    }
    @Test(timeout=20000) fun memoryAndDiskReuseAnalysisWithoutRecomputing() {
        val text=buildString { repeat(12000) { i ->
            append("林${('明'.code+i%32).toChar()}说：“你好，新的故事开始了。”微风吹过窗前，书页轻轻翻动。\n")
        } }
        val file=File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"fixed-reading-perf.json")
        file.delete()
        try {
            val cache=ReadingAnalysisCache(file);var computations=0
            val start=System.nanoTime()
            val first=cache.get(123) { computations++;RuleBasedAnalyzer().analyze(text,emptyMap()) }
            val middle=System.nanoTime()
            val second=cache.get(123) { error("must not recompute") }
            val warm=System.nanoTime()
            assertSame(first,second)
            val third=ReadingAnalysisCache(file).get(123) { error("disk cache must avoid analysis") }
            val disk=System.nanoTime()
            assertEquals(first,third);assertEquals(1,computations)
            Log.i("VoicebookPerf","cached_first_ms=${(middle-start)/1000000} memory_ms=${(warm-middle)/1000000} disk_ms=${(disk-warm)/1000000}")
        } finally { file.delete() }
    }
}
