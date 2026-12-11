package com.example.voicebook.domain

import org.junit.Assert.*
import org.junit.Test

class RuleBasedAnalyzerTest {
    private val analyzer=RuleBasedAnalyzer()
    @Test fun narrationTrimsWhitespaceAndPreservesBoundariesAndIndices() {
        val result = analyzer.analyze("  雨停了！？\r\n\n　天亮了  “走吧。”\t 林黛玉说道。\n　尾声  ")
        assertEquals(listOf("雨停了！", "？", "天亮了", "走吧。", "林黛玉说道。", "尾声"), result.segments.map { it.text })
        assertEquals(result.segments.indices.toList(), result.segments.map { it.index })
        assertEquals(SegmentType.DIALOGUE, result.segments[3].type)
        assertEquals("林黛玉", result.segments[3].speaker)
    }
    @Test fun genderContextDoesNotCrossParagraphs() {
        val p=analyzer.analyze("她是姐姐。\n\n“你好。”张明说道。").characters.single()
        assertEquals(Gender.UNKNOWN,p.gender)
    }
    @Test(timeout=5000) fun longSingleParagraphIsNotQuadraticInContextLookup() {
        val text="“你好。”张明说道。他轻轻翻开书页。".repeat(4000)
        val result=analyzer.analyze(text)
        assertEquals(4000,result.segments.count { it.type==SegmentType.DIALOGUE })
    }
    @Test fun splitsNarrationAndDialogueAndSpeaker() { val r=analyzer.analyze("雨停了。“走吧。”林黛玉说道。天亮了。");assertTrue(r.segments.any{it.type==SegmentType.NARRATION});val d=r.segments.first{it.type==SegmentType.DIALOGUE};assertEquals("林黛玉",d.speaker);assertTrue(d.confidence>.8f) }
    @Test fun unknownWhenNoReliableGenderEvidence() { val p=analyzer.analyze("“你好。”张明说道。").characters.single();assertEquals(Gender.UNKNOWN,p.gender);assertEquals(0f,p.confidence) }
    @Test fun genderUsesNearbyEvidenceButIsConservative() { val p=analyzer.analyze("王雪是她的姐姐。“回来吧。”王雪说道。").characters.single();assertEquals(Gender.FEMALE,p.gender);assertTrue(p.confidence<1f);assertTrue(p.evidence.any{it.contains("女")}) }
    @Test fun manualOverrideWins() { val manual=CharacterProfile("张明",Gender.MALE,1f,listOf("用户设置"),"voice-x",true);val p=analyzer.analyze("“你好。”张明说道。",mapOf("张明" to manual)).characters.single();assertEquals(manual,p) }
    @Test fun renamedCharacterStillOverridesDetectedName() { val manual=CharacterProfile("老张",Gender.MALE,1f,listOf("用户改名"),manual=true,detectedName="张明");val p=analyzer.analyze("“你好。”张明说道。",mapOf("张明" to manual)).characters.single();assertEquals("老张",p.name);assertEquals("张明",p.detectedName) }
    @Test fun dialogueWithoutCueRemainsUnknownSpeaker() { val d=analyzer.analyze("夜里传来一句：“别动。”").segments.first{it.type==SegmentType.DIALOGUE};assertNull(d.speaker);assertTrue(d.confidence<.5f) }
}
