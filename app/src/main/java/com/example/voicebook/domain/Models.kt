package com.example.voicebook.domain

enum class Gender { MALE, FEMALE, UNKNOWN }
enum class SegmentType { NARRATION, DIALOGUE }

data class TextSegment(val index: Int, val text: String, val type: SegmentType, val speaker: String? = null, val confidence: Float = 0f, val evidence: String = "")
data class CharacterProfile(val name: String, val gender: Gender, val confidence: Float, val evidence: List<String>, val voiceName: String? = null, val manual: Boolean = false, val detectedName: String = name)
data class AnalysisResult(val segments: List<TextSegment>, val characters: List<CharacterProfile>)
data class Book(val id: Long, val title: String, val uri: String, val encoding: String, val size: Long, val position: Int = 0)

interface NovelAnalyzer { fun analyze(text: String, overrides: Map<String, CharacterProfile> = emptyMap()): AnalysisResult }

interface LocalModelAnalyzer : NovelAnalyzer {
    val modelName: String
    /** Future adapters (MediaPipe/LiteRT/ONNX) implement this interface without changing UI/storage. */
}
