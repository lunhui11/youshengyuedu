package com.example.voicebook.domain

class RuleBasedAnalyzer : NovelAnalyzer {
    private val quote = Regex("[“\"]([^”\"]+)[”\"]")
    private val cueAfter = Regex("^(?:，|,)?\\s*([\\p{L}]{1,8}?)(低声说|笑道|说道|说|问|喊|答|叫|道)")
    private val cueBefore = Regex("([\\p{L}]{1,8}?)(低声说|笑道|说道|说|问|喊|答|叫|道)[：:]?\\s*$")
    private val invalid = setOf("他", "她", "我", "你", "有人", "大家", "男人", "女人")
    private val maleHints = setOf("先生", "哥哥", "父亲", "爸爸", "丈夫", "王子", "少爷", "叔叔", "爷爷", "他")
    private val femaleHints = setOf("女士", "姐姐", "母亲", "妈妈", "妻子", "公主", "小姐", "阿姨", "奶奶", "她")

    override fun analyze(text: String, overrides: Map<String, CharacterProfile>): AnalysisResult {
        val pieces = mutableListOf<TextSegment>()
        val evidence = linkedMapOf<String, MutableSet<String>>()
        var cursor = 0
        quote.findAll(text).forEach { m ->
            addNarration(pieces, text, cursor, m.range.first)
            val before = text.substring(maxOf(0, m.range.first - 30), m.range.first)
            val after = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 32))
            val afterCue = cueAfter.find(after)
            val raw = afterCue?.groups?.get(1)?.value ?: cueBefore.find(before)?.groups?.get(1)?.value
            val speaker = raw?.trim()?.takeIf { it !in invalid && it.length <= 8 }
            val ev = when { speaker == null -> "未找到可靠的说话提示"; afterCue != null -> "对白后出现“${speaker}说/问…”"; else -> "对白前出现“${speaker}说/问…”" }
            if (speaker != null) evidence.getOrPut(speaker) { linkedSetOf() }.add(ev)
            pieces += TextSegment(pieces.size, m.groupValues[1], SegmentType.DIALOGUE, speaker, if (speaker == null) .25f else .86f, ev)
            cursor = m.range.last + 1
        }
        addNarration(pieces, text, cursor, text.length)
        val profiles = evidence.map { (name, evs) ->
            overrides[name] ?: inferProfile(name, text, evs)
        } + overrides.filterKeys { it !in evidence }.values
        return AnalysisResult(pieces, profiles.distinctBy { it.name })
    }

    private fun addNarration(out: MutableList<TextSegment>, text: String, start: Int, end: Int) {
        var first = -1
        var last = -1
        for (index in start until end) {
            val char = text[index]
            if (!char.isWhitespace()) {
                if (first == -1) first = index
                last = index
            }
            if (index == end - 1 || char in "。！？!?\n") {
                if (first != -1) {
                    out += TextSegment(out.size, text.substring(first, last + 1), SegmentType.NARRATION, "旁白", 1f, "引号外文本")
                    first = -1
                }
            }
        }
    }

    private fun inferProfile(name: String, text: String, evs: Collection<String>): CharacterProfile {
        // Literal names do not need a backtracking regex over the whole novel.
        // Keep bounded, non-overlapping, same-line context windows and stream the counts.
        var cursor=0; var male=0; var female=0
        while(cursor<text.length) {
            val index=text.indexOf(name,cursor)
            if(index<0) break
            var start=maxOf(cursor,index-12)
            var end=minOf(text.length,index+name.length+12)
            for(i in start until index) if(text[i]=='\n' || text[i]=='\r') start=i+1
            for(i in index+name.length until end) if(text[i]=='\n' || text[i]=='\r') { end=i;break }
            val context=text.substring(start,end)
            male+=maleHints.count(context::contains);female+=femaleHints.count(context::contains)
            cursor=maxOf(index+name.length,end)
        }
        val total = male + female
        val gender = when { total == 0 || male == female -> Gender.UNKNOWN; male > female -> Gender.MALE; else -> Gender.FEMALE }
        val confidence = if (gender == Gender.UNKNOWN) 0f else (0.55f + .1f * kotlin.math.abs(male - female)).coerceAtMost(.9f)
        val genderEv = if (gender == Gender.UNKNOWN) "无充分性别线索" else "姓名附近称谓/代词：男$male，女$female"
        return CharacterProfile(name, gender, confidence, (evs + genderEv).distinct())
    }
}
