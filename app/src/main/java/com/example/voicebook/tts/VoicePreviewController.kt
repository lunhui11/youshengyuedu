package com.example.voicebook.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.voicebook.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.Closeable
import java.util.Locale

data class VoicePreviewState(val id: String? = null, val loading: Boolean = false,
    val playing: Boolean = false, val message: String = "点击播放按钮，先听再选")

/** Foreground-only short auditions. Never reads or writes a book position. Main-thread owner. */
class VoicePreviewController(context: Context) : Closeable {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutableState = MutableStateFlow(VoicePreviewState())
    val state = mutableState.asStateFlow()
    private var generation = 0L
    private var closed = false
    private var prepare: Job? = null
    private var player: BuiltinVoicePlayer? = null
    private var tts: TextToSpeech? = null
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes).setOnAudioFocusChangeListener({ if (it < 0) stop() }, main).build()

    fun preview(options: VoiceOptions, voice: String?) {
        if (closed) return
        if (state.value.id == voice && (state.value.loading || state.value.playing)) { stop(); return }
        stop()
        val token = generation
        val id = voice ?: "system-default"
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            mutableState.value = VoicePreviewState(message = "音频正在被占用，请稍后试听"); return
        }
        mutableState.value = VoicePreviewState(id, loading = true, message = "正在准备声音…")
        fun update(loading: Boolean = false, playing: Boolean = false, message: String) {
            if (token != generation || closed) return
            mutableState.value = VoicePreviewState(if (loading || playing) id else null, loading, playing, message)
            if (!loading && !playing) { player?.stop(); audio.abandonAudioFocusRequest(focus) }
        }
        if (options.engine == ChineseVoiceFrontend.ENGINE) {
            prepare = scope.launch {
                var lease: VoiceModelPool.Lease? = null
                try {
                    if (player == null) {
                        withContext(Dispatchers.IO) { lease = VoiceModelPool.acquire(context) }
                        ensureActive()
                        val owned = lease!!
                        player = BuiltinVoicePlayer(owned.model, object : BuiltinVoicePlayer.Listener {
                            override fun started(id: String) = notify(id, true)
                            override fun range(id: String, character: Int) {}
                            override fun done(id: String) = notify(id, false)
                            override fun error(id: String, message: String) {
                                if (id == generation.toString()) finish(message)
                            }
                            private fun notify(id: String, playing: Boolean) {
                                if (id == generation.toString()) {
                                    if (playing) mutableState.value = mutableState.value.copy(loading = false, playing = true, message = "正在试听…")
                                    else finish("试听结束，可以选择应用")
                                }
                            }
                        }, owned::close)
                        lease = null
                    }
                    check(player!!.enqueue(token.toString(), SAMPLE, ChineseVoiceFrontend.speakerId(voice) ?: options.speaker,
                        options.rate, options.pitch, true)) { "试听队列忙，请重试" }
                } catch (e: CancellationException) {
                    withContext(NonCancellable + Dispatchers.IO) { lease?.close() }; throw e
                } catch (e: Exception) {
                    withContext(Dispatchers.IO) { lease?.close() }
                    update(message = e.message ?: "试听失败，请换个音色重试")
                }
            }
        } else {
            // A fresh engine has its own generation. Late service-connection callbacks cannot speak.
            runCatching {
                tts = TextToSpeech(context, { result -> main.post {
                    if (token != generation || closed) return@post
                    if (result != TextToSpeech.SUCCESS) { update(message = "系统引擎初始化失败，请换个引擎"); return@post }
                    runCatching {
                        val engine = tts ?: return@runCatching
                        engine.language = Locale.SIMPLIFIED_CHINESE
                        if (voice != null) {
                            val selected = engine.voices?.firstOrNull { it.name == voice }
                            check(selected != null) { "这个音色已不可用，请重新选择" }
                            check(engine.setVoice(selected) == TextToSpeech.SUCCESS) { "引擎无法使用这个音色" }
                        }
                        engine.setAudioAttributes(attributes); engine.setSpeechRate(options.rate); engine.setPitch(options.pitch)
                        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) { main.post { update(playing = true, message = "正在试听…") } }
                            override fun onDone(utteranceId: String?) { main.post { update(message = "试听结束，可以选择应用") } }
                            @Deprecated("Android callback") override fun onError(utteranceId: String?) { main.post { update(message = "引擎合成失败，请检查音源设置") } }
                        })
                        check(engine.speak(SAMPLE, TextToSpeech.QUEUE_FLUSH, null, "preview:$token") == TextToSpeech.SUCCESS) { "引擎拒绝试听，请检查音源" }
                    }.onFailure { update(message = it.message ?: "系统试听失败") }
                } }, options.engine)
            }.onFailure { update(message = it.message ?: "系统引擎无法连接") }
        }
        // No engine may leave the UI in an infinite loading state.
        scope.launch { delay(30_000); if (token == generation && (state.value.loading || state.value.playing)) stop("试听超时，已停止，请重试或切换引擎") }
    }

    private fun finish(message: String) {
        player?.stop(); audio.abandonAudioFocusRequest(focus)
        mutableState.value = VoicePreviewState(message = message)
    }
    fun stop(message: String = "试听已停止") {
        generation++; prepare?.cancel(); prepare = null
        player?.stop(); runCatching { tts?.stop() }; runCatching { tts?.shutdown() }; tts = null
        audio.abandonAudioFocusRequest(focus)
        mutableState.value = VoicePreviewState(message = message)
    }
    override fun close() {
        if (closed) return
        stop(); closed = true; player?.close(); player = null; scope.cancel()
    }
    companion object { const val SAMPLE = "夜色渐深，窗外的风轻轻翻动书页。" }
}
