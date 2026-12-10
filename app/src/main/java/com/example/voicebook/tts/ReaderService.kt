package com.example.voicebook.tts

import android.app.*
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.example.voicebook.MainActivity
import com.example.voicebook.VoiceBookApp
import com.example.voicebook.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class ReaderPlayback(val bookId: Long = -1, val position: SpeechPosition = SpeechPosition(),
    val playing: Boolean = false, val loading: Boolean = false, val message: String = "")

/** All mutable playback state, including engine callbacks, belongs to the main thread. */
class ReaderService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writer = SupervisorJob()
    private val writes = CoroutineScope(writer + Dispatchers.IO.limitedParallelism(1))
    private val repo get() = (application as VoiceBookApp).repository
    private val prefs by lazy { getSharedPreferences("reader", MODE_PRIVATE) }
    private var tts: TextToSpeech? = null
    private var builtin: BuiltinVoicePlayer? = null
    private var engineLoading: Job? = null
    private var builtinSpeaker = 0
    private var defaultVoice: String? = null
    private var enginePackage: String? = null
    private var engineGeneration = 0L
    private var queueGeneration = 0L
    private var ready = false
    private var bookId = -1L
    private var title = "声阅"
    private var segments = emptyList<TextSegment>()
    private var profiles = emptyList<CharacterProfile>()
    private var queue: SpeechQueue? = null
    private var rate = 1f
    private var pitch = 1f
    private var smooth = true
    private var playing = false
    private var wantsPlay = false
    private var loading: Job? = null
    private var lastSavedAt = 0L
    private lateinit var session: MediaSessionCompat
    private val audio by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus by lazy { AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes).setOnAudioFocusChangeListener({ change -> if (change < 0) pause() }, main).build() }
    private val wake by lazy { (getSystemService(POWER_SERVICE) as PowerManager)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VoiceBook:Playback").apply { setReferenceCounted(false) } }

    override fun onCreate() {
        super.onCreate()
        manager().createNotificationChannel(NotificationChannel(CHANNEL, "有声朗读", NotificationManager.IMPORTANCE_LOW))
        session = MediaSessionCompat(this, "VoiceBookReader").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = resume()
                override fun onPause() = pause()
                override fun onSkipToNext() = move(1)
                override fun onSkipToPrevious() = move(-1)
                override fun onStop() = stopReader()
            }, main)
            isActive = true
        }
    }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopReader()
            ACTION_PAUSE -> pause()
            ACTION_NEXT -> move(1)
            ACTION_PREVIOUS -> move(-1)
            ACTION_SEEK -> seekPaused(intent.getIntExtra(EXTRA_INDEX, 0))
            ACTION_RATE -> changeRate(intent)
            ACTION_PLAY -> resume()
            else -> intent?.let(::open)
        }
        return START_NOT_STICKY
    }

    private fun open(intent: Intent) {
        val requestedBook = intent.getLongExtra(EXTRA_BOOK_ID, -1)
        if (requestedBook < 0) { stopSelf(); return }
        val requestedEngine = intent.getStringExtra(EXTRA_ENGINE)
        val newRate = intent.getFloatExtra(EXTRA_RATE, rate).coerceIn(.5f, 2.5f)
        val newPitch = intent.getFloatExtra(EXTRA_PITCH, pitch).coerceIn(.5f, 2f)
        val newSmooth = intent.getBooleanExtra(EXTRA_SMOOTH, smooth)
        val newSpeaker = intent.getIntExtra(EXTRA_SPEAKER, builtinSpeaker).coerceIn(0, ChineseVoiceFrontend.SPEAKERS - 1)
        val newVoice = intent.getStringExtra(EXTRA_VOICE)
        val seek = intent.hasExtra(EXTRA_INDEX)
        val sameBook = requestedBook == bookId && queue != null
        val unchanged = requestedEngine == enginePackage && newRate == rate && newPitch == pitch && newSmooth == smooth && newSpeaker == builtinSpeaker && newVoice == defaultVoice
        if (sameBook && unchanged && !seek) { resume(); return }
        val position = if (seek) SpeechPosition(intent.getIntExtra(EXTRA_INDEX, 0)) else if (sameBook) queue!!.position else null
        cancelQueue(); loading?.cancel()
        bookId = requestedBook; rate = newRate; pitch = newPitch; smooth = newSmooth; builtinSpeaker = newSpeaker; defaultVoice = newVoice; wantsPlay = true
        startForeground(7, notification("正在准备朗读…"))
        if (sameBook) {
            queue = newQueue().apply { reset(position ?: SpeechPosition()) }
            ensureEngine(requestedEngine); resume()
        } else {
            queue = null
            mutablePlayback.value = ReaderPlayback(bookId, loading = true)
            loading = scope.launch {
                try {
                    val loaded = withContext(Dispatchers.IO) {
                        val book = repo.books().first { it.id == requestedBook }
                        book to repo.analysis(book.id)
                    }
                    title = loaded.first.title; segments = loaded.second.segments; profiles = loaded.second.characters
                    val saved = loaded.first.position
                    val offset = if (prefs.getInt("offset_segment_$bookId", -1) == saved) prefs.getInt("offset_$bookId", 0) else 0
                    queue = newQueue().apply { reset(position ?: SpeechPosition(saved, offset)) }
                    publish(); ensureEngine(requestedEngine)
                    if (wantsPlay) resume()
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { fail("无法加载小说，请返回书架重试") }
            }
        }
    }
    private fun newQueue() = SpeechQueue(segments.map { it.text },
        if (enginePackage == ChineseVoiceFrontend.ENGINE) 96 else minOf(TextToSpeech.getMaxSpeechInputLength() - 20, 3980), !smooth)

    private fun ensureEngine(requested: String?) {
        if ((tts != null || builtin != null) && requested == enginePackage && ready) return
        val generation = ++engineGeneration
        ready = false; engineLoading?.cancel(); tts?.shutdown(); tts = null; builtin?.close(); builtin = null; enginePackage = requested
        if (requested == ChineseVoiceFrontend.ENGINE) {
            // Switching backends also changes the safe synthesis chunk size, while preserving progress.
            val position = queue?.position ?: SpeechPosition()
            queue = newQueue().apply { reset(position) }
            mutablePlayback.value = ReaderPlayback(bookId, position, loading = true, message = "正在载入内置中文声音…")
            engineLoading = scope.launch {
                var lease: VoiceModelPool.Lease? = null
                try {
                    withContext(Dispatchers.IO) { lease = VoiceModelPool.acquire(this@ReaderService) }
                    if (generation != engineGeneration) { withContext(Dispatchers.IO) { lease?.close() }; return@launch }
                    val owned = lease!!
                    builtin = BuiltinVoicePlayer(owned.model, object : BuiltinVoicePlayer.Listener {
                        override fun started(id: String) { dispatchSpeech(generation, id) { onStarted(it) } }
                        override fun range(id: String, character: Int) { dispatchSpeech(generation, id) { onRange(it, character) } }
                        override fun done(id: String) { dispatchSpeech(generation, id) { onCompleted(it) } }
                        override fun error(id: String, message: String) { dispatchSpeech(generation, id) { if (queue?.contains(it) == true) fail(message) } }
                    }, owned::close)
                    lease = null; ready = true; publish()
                    if (wantsPlay) resume()
                } catch (e: CancellationException) { withContext(NonCancellable + Dispatchers.IO) { lease?.close() }; throw e }
                catch (e: Exception) { withContext(Dispatchers.IO) { lease?.close() }; fail(e.message ?: "内置声音载入失败，请检查存储空间") }
            }
            return
        }
        queue = newQueue().apply { reset(queue?.position ?: SpeechPosition()) }
        tts = TextToSpeech(this, { status -> main.post {
            if (generation != engineGeneration) return@post
            ready = status == TextToSpeech.SUCCESS
            if (ready) { tts?.language = Locale.SIMPLIFIED_CHINESE; tts?.setAudioAttributes(attributes); if (wantsPlay) resume() }
            else fail("朗读引擎初始化失败，请选择其他引擎")
        } }, requested).also { engine -> engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            private fun dispatch(id: String?, action: (String) -> Unit) {
                if (id == null) return
                main.post { dispatchSpeech(generation, id, action) }
            }
            override fun onStart(id: String?) = dispatch(id, ::onStarted)
            override fun onRangeStart(id: String?, start: Int, end: Int, frame: Int) = dispatch(id) { chunkId ->
                onRange(chunkId, start)
            }
            override fun onDone(id: String?) = dispatch(id) { chunkId ->
                onCompleted(chunkId)
            }
            @Deprecated("Android callback")
            override fun onError(id: String?) = dispatch(id) { chunkId ->
                if (queue?.contains(chunkId) == true) fail("语音合成失败，已保留进度；请重试或切换引擎")
            }
        }) }
    }

    private fun dispatchSpeech(generation: Long, id: String, action: (String) -> Unit) {
        if (generation == engineGeneration && id.startsWith("$queueGeneration:")) action(id.substringAfter(':'))
    }
    private fun onStarted(id: String) { queue?.started(id)?.let { publish(); savePosition() } }
    private fun onRange(id: String, character: Int) {
        val previous = queue?.position
        queue?.range(id, character)?.let { publish(); if (previous?.segment != it.segment || SystemClock.elapsedRealtime() - lastSavedAt > 1000) savePosition() }
    }
    private fun onCompleted(id: String) {
        if (queue?.completed(id) == true) {
            savePosition(); publish()
            if (queue?.isFinished == true) finishBook() else if (wantsPlay) enqueue()
        }
    }

    private fun resume() {
        wantsPlay = true
        if (!ready || queue == null || playing) return
        if (queue!!.isFinished) { finishBook(); return }
        startForeground(7, notification())
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { fail("音频正在被占用，请稍后重试"); return }
        playing = true; tts?.setSpeechRate(rate); tts?.setPitch(pitch); publish(); enqueue()
    }
    private fun enqueue() {
        val q = queue ?: return
        if (!wantsPlay || !ready) return
        val empty = q.size == 0
        for ((i, chunk) in q.fill(if (smooth) 3 else 1).withIndex()) {
            if (enginePackage == ChineseVoiceFrontend.ENGINE) {
                val speaker = segments.getOrNull(chunk.start.segment)?.speaker
                val mapped = if (!smooth) ChineseVoiceFrontend.speakerId(profiles.firstOrNull { it.detectedName == speaker }?.voiceName) else null
                val success = runCatching { builtin?.enqueue("$queueGeneration:${chunk.id}", chunk.text, mapped ?: builtinSpeaker, rate, pitch, empty && i == 0) == true }
                if (success.getOrDefault(false).not()) { fail(success.exceptionOrNull()?.message ?: "内置声音队列无法启动"); return }
                continue
            }
            if (!smooth || defaultVoice != null) {
                val speaker = segments.getOrNull(chunk.start.segment)?.speaker
                val name = (if (!smooth) profiles.firstOrNull { it.detectedName == speaker }?.voiceName else null) ?: defaultVoice
                val voice = tts?.voices?.firstOrNull { it.name == name } ?: tts?.defaultVoice
                if (voice != null) tts?.voice = voice
            }
            val result = tts?.speak(chunk.text, if (empty && i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
                null, "$queueGeneration:${chunk.id}")
            if (result != TextToSpeech.SUCCESS) { fail("朗读引擎拒绝文本，已保留进度"); return }
        }
        if (q.isFinished) { finishBook(); return }
        wake.acquire(10 * 60 * 1000L)
        manager().notify(7, notification())
    }
    private fun finishBook() {
        wantsPlay = false; playing = false; builtin?.stop(); publish("已读完"); releasePlayback()
        stopForeground(STOP_FOREGROUND_DETACH); manager().notify(7, notification("已读完"))
    }
    private fun changeRate(intent: Intent) {
        if(intent.getLongExtra(EXTRA_BOOK_ID,-1)!=bookId) return
        val value=intent.getFloatExtra(EXTRA_RATE,rate)
        if(!value.isFinite()) return
        rate=value.coerceIn(.5f,2.5f)
        if(enginePackage==ChineseVoiceFrontend.ENGINE) {
            if(builtin?.updateRate(rate,pitch)==false) { fail("无法应用倍速，请降低速率后重试");return }
            publish()
        } else {
            val continuing=wantsPlay
            cancelQueue();tts?.setSpeechRate(rate);publish()
            if(continuing) resume()
        }
    }
    private fun cancelQueue() { queueGeneration++; queue?.reset(); tts?.stop(); builtin?.stop(); playing = false }
    private fun pause() {
        wantsPlay = false; cancelQueue(); savePosition(); publish(); releasePlayback()
        stopForeground(STOP_FOREGROUND_DETACH); manager().notify(7, notification())
    }
    private fun move(delta: Int) {
        val q = queue ?: return
        val next = SpeechPosition((q.position.segment + delta).coerceIn(0, (segments.size - 1).coerceAtLeast(0)))
        cancelQueue(); q.reset(next); savePosition(); publish(); resume()
    }
    private fun seekPaused(index: Int) {
        val q = queue ?: return
        wantsPlay = false; cancelQueue()
        q.reset(SpeechPosition(index.coerceIn(0, (segments.size - 1).coerceAtLeast(0))))
        savePosition(); publish(); releasePlayback()
        stopForeground(STOP_FOREGROUND_DETACH); manager().notify(7, notification())
    }
    private fun fail(message: String) {
        wantsPlay = false; cancelQueue(); savePosition(); publish(message); releasePlayback()
        stopForeground(STOP_FOREGROUND_DETACH); manager().notify(7, notification(message))
    }
    private fun savePosition() {
        val position = queue?.position ?: return
        val id = bookId
        if (id < 0 || segments.isEmpty()) return
        lastSavedAt = SystemClock.elapsedRealtime()
        val safe = position.segment.coerceIn(0, segments.lastIndex)
        prefs.edit().putLong("last_book", id).putInt("offset_segment_$id", safe)
            .putInt("offset_$id", if (position.segment == safe) position.offset else 0).apply()
        writes.launch { repo.savePosition(id, safe) }
    }
    private fun publish(message: String = "") {
        mutablePlayback.value = ReaderPlayback(bookId, queue?.position ?: SpeechPosition(), playing, message = message)
        session.setMetadata(MediaMetadataCompat.Builder().putString(MediaMetadataCompat.METADATA_KEY_TITLE, title).build())
        session.setPlaybackState(PlaybackStateCompat.Builder().setActions(PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or PlaybackStateCompat.ACTION_STOP)
            .setState(if (playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, if (playing) rate else 0f, SystemClock.elapsedRealtime()).build())
    }
    private fun releasePlayback() { if (wake.isHeld) wake.release(); audio.abandonAudioFocusRequest(focus) }
    private fun stopReader() {
        wantsPlay = false; loading?.cancel(); cancelQueue(); savePosition(); releasePlayback()
        mutablePlayback.value = ReaderPlayback(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }
    private fun manager() = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
    private fun notification(message: String = ""): Notification {
        fun action(action: String, id: Int) = PendingIntent.getService(this, id, Intent(this, ReaderService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(title)
            .setContentText(message.ifBlank { if (playing) "正在朗读 · 第 ${(queue?.position?.segment ?: 0) + 1} 段" else "已暂停" })
            .setContentIntent(open).setOnlyAlertOnce(true).setOngoing(playing).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setStyle(MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .addAction(android.R.drawable.ic_media_previous, "上一段", action(ACTION_PREVIOUS, 3))
            .addAction(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "暂停" else "继续", action(if (playing) ACTION_PAUSE else ACTION_PLAY, 4))
            .addAction(android.R.drawable.ic_media_next, "下一段", action(ACTION_NEXT, 5))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止", action(ACTION_STOP, 2)).build()
    }
    override fun onDestroy() {
        engineGeneration++; queueGeneration++; savePosition(); scope.cancel(); tts?.shutdown(); builtin?.close()
        releasePlayback(); session.release(); mutablePlayback.value = ReaderPlayback(); writer.complete(); super.onDestroy()
    }
    companion object {
        private val mutablePlayback = MutableStateFlow(ReaderPlayback())
        val playback = mutablePlayback.asStateFlow()
        const val CHANNEL = "reader"
        const val ACTION_STOP = "stop"
        const val ACTION_PAUSE = "pause"
        const val ACTION_PLAY = "play"
        const val ACTION_NEXT = "next"
        const val ACTION_PREVIOUS = "previous"
        const val ACTION_SEEK = "seek_paused"
        const val ACTION_RATE = "change_rate"
        const val EXTRA_BOOK_ID = "book_id"
        const val EXTRA_INDEX = "index"
        const val EXTRA_RATE = "rate"
        const val EXTRA_PITCH = "pitch"
        const val EXTRA_ENGINE = "engine"
        const val EXTRA_SMOOTH = "smooth"
        const val EXTRA_SPEAKER = "builtin_speaker"
        const val EXTRA_VOICE = "default_voice"
    }
}
