package com.example.voicebook.domain

/** Draft settings are separate from playback; audition never commits a voice or a book cursor. */
data class VoiceOptions(
    val engine: String? = ChineseVoiceFrontend.ENGINE,
    val speaker: Int = 0,
    val systemVoice: String? = null,
    val rate: Float = 1f,
    val pitch: Float = 1f,
    val smooth: Boolean = true
) {
    fun safe() = copy(engine = if(engine == "builtin:aishell3") ChineseVoiceFrontend.ENGINE else engine,
        speaker = if(engine == "builtin:aishell3") 0 else speaker.coerceIn(0, ChineseVoiceFrontend.SPEAKERS - 1),
        rate = if (rate.isFinite()) rate.coerceIn(.5f, 2.5f) else 1f,
        pitch = if(engine == "builtin:aishell3") 1f else if (pitch.isFinite()) pitch.coerceIn(.5f, 2f) else 1f)
    val voice: String? get() = if (engine == ChineseVoiceFrontend.ENGINE) ChineseVoiceFrontend.voiceId(speaker) else systemVoice
    fun selecting(voice: String) = if (engine == ChineseVoiceFrontend.ENGINE)
        copy(speaker = ChineseVoiceFrontend.speakerId(voice) ?: speaker) else copy(systemVoice = voice)
    fun changingEngine(value: String?) = copy(engine = value, systemVoice = null)
}

fun filterVoiceNames(voices: List<String>, query: String): List<String> {
    val text = query.trim()
    return if (text.isEmpty()) voices else voices.filter {
        ChineseVoiceFrontend.voiceLabel(it).contains(text, ignoreCase = true) || it.contains(text, ignoreCase = true)
    }
}
