package com.example.voicebook.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderChaptersTest {
    @Test fun detectsTxtHeadingsAndKeepsReaderPositions() {
        val segments = RuleBasedAnalyzer().analyze(
            "封面简介\n序章：灯火\n第一章 雨夜\n“第二章 未写完”\n他轻轻合上书。\n第12回 风起\n尾声"
        ).segments

        assertEquals(listOf(1, 2, 5, 6), readerChapters(segments).map { it.index })
    }

    @Test fun proseAndEmptyBooksUseParagraphFallback() {
        val analyzer = RuleBasedAnalyzer()
        assertTrue(readerChapters(analyzer.analyze("第一章讲的是一个关于大海的故事。").segments).isEmpty())
        assertTrue(readerChapters(emptyList()).isEmpty())
    }
}
