package com.example.voicebook.domain

object SpeechText {
    /** TTS engines can interpret whitespace as pauses; Chinese novel playback skips it. */
    fun normalize(text: String): String = text.filterNot(Char::isWhitespace)
}
