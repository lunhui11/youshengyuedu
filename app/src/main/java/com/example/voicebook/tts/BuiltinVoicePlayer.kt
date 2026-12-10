package com.example.voicebook.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import android.os.Handler
import android.os.Looper
import com.example.voicebook.domain.SpeechRatePlan
import com.example.voicebook.domain.ChineseVoiceFrontend
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.io.Closeable
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

/** Bounded synthesis -> PCM queue -> continuous AudioTrack, tracked by audible sample positions. */
class BuiltinVoicePlayer(private val model: LocalVoiceModel, private val listener: Listener,
    private val releaseModel: () -> Unit = model::close) : Closeable {
    interface Listener {
        fun started(id: String)
        fun range(id: String, character: Int)
        fun done(id: String)
        fun error(id: String, message: String)
    }
    private data class Request(val id: String, val text: String, val speaker: Int)
    private data class Ready(val request: Request, val audio: VoiceAudio,
        val characterOffset: Int, val first: Boolean, val last: Boolean)
    private data class Marker(val ready: Ready, val start: Long, val end: Long, var started: Boolean = false, var boundary: Int = 0)
    private val main = Handler(Looper.getMainLooper())
    private val epoch = AtomicLong()
    private var scope: CoroutineScope? = null
    private var requests: Channel<Request>? = null
    @Volatile private var track: AudioTrack? = null
    @Volatile private var ratePlan = SpeechRatePlan.start(1f)
    fun underrunCount():Int = track?.underrunCount ?: 0

    fun enqueue(id: String, text: String, speaker: Int, speed: Float, pitch: Float, flush: Boolean): Boolean {
        if (flush || requests == null) start(speed,pitch)
        return requests?.trySend(Request(id, text, speaker))?.isSuccess == true
    }
    fun updateRate(speed: Float,pitch: Float): Boolean {
        val player=track ?: return true
        return runCatching {
            player.playbackParams=PlaybackParams().setSpeed(ratePlan.playbackSpeed(speed)).setPitch(pitch.coerceIn(.5f,2f))
        }.isSuccess
    }
    private fun start(speed: Float,pitch: Float) {
        stop()
        val synthesisPlan=SpeechRatePlan.start(speed)
        ratePlan=synthesisPlan
        val generation = epoch.get()
        val jobs = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = jobs
        val incoming = Channel<Request>(3)
        val prepared = Channel<Ready>(2)
        requests = incoming
        val markers = ConcurrentLinkedQueue<Marker>()
        val sampleRate = model.sampleRate
        val player = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate).setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT), (sampleRate / 3) * 4))
            .setTransferMode(AudioTrack.MODE_STREAM).build()
        check(player.state == AudioTrack.STATE_INITIALIZED) { "手机无法初始化内置声音播放器" }
        track = player
        check(updateRate(speed,pitch)) { "手机无法应用当前倍速，请降低速率" }
        player.play()
        fun post(action: () -> Unit) { main.post { if (epoch.get() == generation) action() } }
        jobs.launch {
            for (request in incoming) {
                try {
                    // Use exactly the model's existing sentence units, but deliver each ready PCM
                    // immediately instead of retaining a complete utterance before playback.
                    val units=ChineseVoiceFrontend.units(request.text,48)
                        .ifEmpty { listOf(ChineseVoiceFrontend.UnitText("",0)) }
                    for((index,unit) in units.withIndex()) {
                        ensureActive()
                        val audio=model.synthesize(unit.text,request.speaker,synthesisPlan.synthesisRate)
                        ensureActive()
                        prepared.send(Ready(request,audio,unit.start,index==0,index==units.lastIndex))
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { post { listener.error(request.id, e.message ?: "内置语音合成失败") }; break }
            }
        }
        jobs.launch {
            var frames = 0L
            try {
                for (ready in prepared) {
                    ensureActive()
                    val marker = Marker(ready, frames, frames + ready.audio.samples.size)
                    markers.add(marker)
                    var offset = 0
                    while (offset < ready.audio.samples.size) {
                        ensureActive()
                        val written = player.write(ready.audio.samples, offset, minOf(2048, ready.audio.samples.size - offset), AudioTrack.WRITE_BLOCKING)
                        check(written > 0) { "内置声音播放失败：$written" }
                        offset += written
                    }
                    frames = marker.end
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { markers.peek()?.let { marker -> post { listener.error(marker.ready.request.id, e.message ?: "音频播放失败") } } }
        }
        jobs.launch {
            var wraps = 0L
            var lastHead = 0L
            while (isActive) {
                val low = (runCatching { player.playbackHeadPosition }.getOrNull() ?: break).toLong() and 0xffffffffL
                if (low < lastHead) wraps += 1L shl 32
                lastHead = low
                val head = wraps + low
                while (true) {
                    val marker = markers.peek() ?: break
                    if (head < marker.start) break
                    val id = marker.ready.request.id
                    if (!marker.started) {
                        marker.started = true
                        if(marker.ready.first) post { listener.started(id) }
                    }
                    val boundaries = marker.ready.audio.boundaries
                    while (marker.boundary < boundaries.size && head >= marker.start + boundaries[marker.boundary].frame) {
                        val character = marker.ready.characterOffset + boundaries[marker.boundary++].character
                        post { listener.range(id, character) }
                    }
                    if (head < marker.end) break
                    markers.poll()
                    if(marker.ready.last) post { listener.done(id) }
                }
                delay(25)
            }
        }
    }
    fun stop() {
        epoch.incrementAndGet()
        requests?.close(); requests = null
        scope?.cancel(); scope = null
        val player = track; track = null
        if (player != null) { runCatching { player.pause() }; runCatching { player.flush() }; runCatching { player.release() } }
    }
    override fun close() {
        stop()
        // Native inference is synchronized with close, so a cancelled inference cannot use freed memory.
        CoroutineScope(Dispatchers.IO).launch { releaseModel() }
    }
}
