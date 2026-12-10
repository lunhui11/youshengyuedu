package com.example.voicebook.domain

import com.example.voicebook.tts.AishellVoiceModel
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs

class BuiltinModelTest {
    @Test fun actualBundledModelSupportsChineseVoicesAndSpeed() {
        val directory = File("src/main/assets/voices/aishell3")
        AishellVoiceModel.openFiles(File(directory, "model.onnx"), File(directory, "tokens.txt").reader(Charsets.UTF_8),
            File(directory, "lexicon.txt").reader(Charsets.UTF_8)).use { model ->
            assertEquals(8000, model.sampleRate)
            assertEquals(174, model.speakerCount)
            val normal = model.synthesize("你好，今天开始阅读新的故事。", 0, 1f)
            val fast = model.synthesize("你好，今天开始阅读新的故事。", 0, 2f)
            val another = model.synthesize("夜幕降临。", 173, 1f)
            for (audio in listOf(normal, fast, another)) {
                assertTrue(audio.samples.size > model.sampleRate / 2)
                assertTrue(audio.samples.all { it.isFinite() })
                assertTrue(audio.samples.any { abs(it) > .001f })
                assertEquals(0, audio.boundaries.first().frame)
            }
            assertTrue("2x synthesis should shorten audio", fast.samples.size < normal.samples.size * .8)
        }
    }
}
