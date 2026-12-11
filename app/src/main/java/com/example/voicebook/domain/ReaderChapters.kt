package com.example.voicebook.domain

private val numberedChapter = Regex("""^第[〇零一二三四五六七八九十百千万两兩壹贰叁肆伍陆柒捌玖拾\d]+[章节卷回部篇集](?:.{0,48})$""")
private val namedChapter = Regex("""^(序章|楔子|引子|尾声|后记|番外)(?:[\s：:—].{0,48})?$""")

internal fun readerChapters(segments: List<TextSegment>): List<TextSegment> =
    segments.filter { segment ->
        segment.type == SegmentType.NARRATION &&
            segment.text.length <= 64 &&
            !segment.text.endsWith('。') &&
            (numberedChapter.matches(segment.text) || namedChapter.matches(segment.text))
    }
