package com.example.voicebook

import android.app.Application
import com.example.voicebook.data.LibraryRepository

class VoiceBookApp : Application() {
    val repository by lazy { LibraryRepository(this) }
    override fun onTrimMemory(level:Int) {
        super.onTrimMemory(level)
        if(level>=TRIM_MEMORY_RUNNING_LOW) com.example.voicebook.tts.VoiceModelPool.releaseIdle()
    }
}
