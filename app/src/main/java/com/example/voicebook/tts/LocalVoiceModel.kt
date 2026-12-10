package com.example.voicebook.tts

import java.io.Closeable

interface LocalVoiceModel : Closeable {
    val sampleRate: Int
    val speakerCount: Int
    fun synthesize(text: String, speaker: Int, speed: Float): VoiceAudio
}
