package com.example.voicebook.domain

import java.io.Reader

data class VoiceDescription(val number: Int, val speaker: String, val gender: String?, val ageGroup: String?, val accent: String?) {
    val genderLabel get() = when (gender) { "female" -> "女声"; "male" -> "男声"; else -> "未标注" }
    val ageLabel get() = when (ageGroup) { "A" -> "14 岁以下"; "B" -> "14–25 岁"; "C" -> "26–40 岁"; "D" -> "41 岁以上"; else -> "未标注" }
    val accentLabel get() = when (accent) { "north" -> "北方"; "south" -> "南方"; "others" -> "其他"; else -> "未标注" }
}

object VoiceCatalog {
    // Pinned model metadata order, excluding the first 3 English speakers.
    val kokoroNames = ("zf_001,zf_002,zf_003,zf_004,zf_005,zf_006,zf_007,zf_008,zf_017,zf_018,zf_019,zf_021,zf_022,zf_023,zf_024,zf_026,zf_027,zf_028,zf_032,zf_036,zf_038,zf_039,zf_040,zf_042,zf_043,zf_044,zf_046,zf_047,zf_048,zf_049,zf_051,zf_059,zf_060,zf_067,zf_070,zf_071,zf_072,zf_073,zf_074,zf_075,zf_076,zf_077,zf_078,zf_079,zf_083,zf_084,zf_085,zf_086,zf_087,zf_088,zf_090,zf_092,zf_093,zf_094,zf_099," +
        "zm_009,zm_010,zm_011,zm_012,zm_013,zm_014,zm_015,zm_016,zm_020,zm_025,zm_029,zm_030,zm_031,zm_033,zm_034,zm_035,zm_037,zm_041,zm_045,zm_050,zm_052,zm_053,zm_054,zm_055,zm_056,zm_057,zm_058,zm_061,zm_062,zm_063,zm_064,zm_065,zm_066,zm_068,zm_069,zm_080,zm_081,zm_082,zm_089,zm_091,zm_095,zm_096,zm_097,zm_098,zm_100").split(',')
    fun kokoro() = kokoroNames.mapIndexed { i,name -> VoiceDescription(i+1,name,if(name.startsWith("zf")) "female" else "male",null,null) }
    fun load(speakers: Reader, metadata: Reader): List<VoiceDescription> {
        val source = metadata.buffered().useLines { lines -> lines.filter { it.startsWith("SSB") }.associate {
            val fields = it.trim().split(Regex("\\s+")); fields[0] to fields
        } }
        return speakers.buffered().useLines { lines -> lines.filter { it.isNotBlank() }.mapIndexed { index, name ->
            val id = name.trim(); val fields = source[id]
            VoiceDescription(index + 1, id, fields?.getOrNull(2), fields?.getOrNull(1), fields?.getOrNull(3))
        }.toList() }
    }
}

data class ParagraphTap(val index: Int, val continuePlaying: Boolean)
fun paragraphTap(index: Int, segmentCount: Int, playing: Boolean): ParagraphTap? =
    if (segmentCount == 0) null else ParagraphTap(index.coerceIn(0, segmentCount - 1), playing)
