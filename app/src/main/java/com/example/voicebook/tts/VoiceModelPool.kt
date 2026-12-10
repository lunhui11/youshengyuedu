package com.example.voicebook.tts

import android.content.Context
import java.io.Closeable
import kotlinx.coroutines.*

/** Reader and audition share one native session; all acquire/release calls run off the UI thread. */
object VoiceModelPool {
    private var instance: LocalVoiceModel? = null
    private var references = 0
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private var idleClose:Job?=null
    @Synchronized fun acquire(context: Context): Lease {
        idleClose?.cancel();idleClose=null
        val model = instance ?: KokoroVoiceModel.open(context.applicationContext).also { instance = it }
        references++
        return Lease(model)
    }
    class Lease internal constructor(val model: LocalVoiceModel) : Closeable {
        private var released = false
        override fun close() = synchronized(VoiceModelPool) {
            if (!released) {
                released = true
                references--
                if (references == 0) {
                    idleClose=scope.launch { delay(90_000);clearIdle() }
                }
            }
        }
    }
    fun prewarm(context:Context) { scope.launch { runCatching { acquire(context.applicationContext).use { } } } }
    fun releaseIdle() { scope.launch { clearIdle() } }
    private fun clearIdle() {
        val old=synchronized(this) {
            if(references!=0) return
            idleClose?.cancel();idleClose=null
            val model=instance;instance=null;model
        }
        old?.close()
    }
}
