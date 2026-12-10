package com.example.voicebook.tts

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.example.voicebook.domain.ChineseVoiceFrontend
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.security.MessageDigest

data class AudioBoundary(val frame: Int, val character: Int)
data class VoiceAudio(val samples: FloatArray, val boundaries: List<AudioBoundary>)

/** Direct VITS ONNX inference; model resources never leave the device. */
class AishellVoiceModel private constructor(
    private val env: OrtEnvironment, private val session: OrtSession,
    private val frontend: ChineseVoiceFrontend
) : LocalVoiceModel {
    override val sampleRate = session.metadata.customMetadata["sample_rate"]?.toIntOrNull() ?: 8000
    override val speakerCount = session.metadata.customMetadata["n_speakers"]?.toIntOrNull() ?: 174

    @Synchronized override fun synthesize(text: String, speaker: Int, speed: Float): VoiceAudio {
        val pieces = mutableListOf<FloatArray>()
        val boundaries = mutableListOf<AudioBoundary>()
        var frames = 0
        for (unit in ChineseVoiceFrontend.units(text)) {
            val tokens = frontend.encode(unit.text)
            if (tokens.isEmpty()) continue
            val inputs = linkedMapOf(
                "tokens" to OnnxTensor.createTensor(env, LongBuffer.wrap(tokens), longArrayOf(1, tokens.size.toLong())),
                "tokens_lens" to OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(tokens.size.toLong())), longArrayOf(1)),
                "speaker" to OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(speaker.coerceIn(0, speakerCount - 1).toLong())), longArrayOf(1)),
                "noise_scale" to OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(.667f)), longArrayOf(1)),
                "alpha" to OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(1f / speed.coerceIn(.5f, 2.5f))), longArrayOf(1)),
                "noise_scale_dur" to OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(.8f)), longArrayOf(1))
            )
            try {
                session.run(inputs).use { outputs ->
                    val buffer = (outputs[0] as OnnxTensor).floatBuffer
                    val audio = FloatArray(buffer.remaining()).also(buffer::get)
                    require(audio.all { it.isFinite() }) { "内置声音生成异常，请重试" }
                    boundaries += AudioBoundary(frames, unit.start)
                    frames += audio.size; pieces += audio
                }
            } finally { inputs.values.forEach { it.close() } }
        }
        require(frames <= sampleRate * 180) { "单段音频过长，请降低文本长度" }
        val joined = FloatArray(frames)
        var offset = 0
        pieces.forEach { it.copyInto(joined, offset); offset += it.size }
        return VoiceAudio(joined, boundaries)
    }
    @Synchronized override fun close() { session.close() }

    companion object {
        // Pin the exact downloaded model, not a remotely changing filename.
        const val MODEL_SIZE = 30482262L
        fun openFiles(model: File, tokens: java.io.Reader, lexicon: java.io.Reader): AishellVoiceModel {
            val frontend = ChineseVoiceFrontend.load(tokens, lexicon)
            val env = OrtEnvironment.getEnvironment()
            val session = OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(minOf(4, Runtime.getRuntime().availableProcessors()))
                options.setInterOpNumThreads(1)
                env.createSession(model.absolutePath, options)
            }
            return AishellVoiceModel(env, session, frontend)
        }
        fun open(context: Context): AishellVoiceModel {
            val manifest = context.assets.open("voices/aishell3/model.sha256").bufferedReader().use { it.readText().trim().substringBefore(' ') }
            val directory = File(context.noBackupFilesDir, "voices/aishell3").apply { mkdirs() }
            val model = File(directory, "model.onnx")
            fun valid(file: File): Boolean {
                if (!file.isFile || file.length() != MODEL_SIZE) return false
                val digest = MessageDigest.getInstance("SHA-256")
                file.inputStream().use { input -> val buffer = ByteArray(65536); while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
                return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == manifest
            }
            if (!valid(model)) {
                val partial = File(directory, "model.onnx.partial")
                context.assets.open("voices/aishell3/model.onnx").use { input -> partial.outputStream().use { input.copyTo(it) } }
                check(valid(partial)) { "内置声音文件校验失败，请重新安装应用" }
                check(partial.renameTo(model)) { "无法保存内置声音文件，请检查存储空间" }
            }
            return openFiles(model,
                context.assets.open("voices/aishell3/tokens.txt").reader(Charsets.UTF_8),
                context.assets.open("voices/aishell3/lexicon.txt").reader(Charsets.UTF_8))
        }
    }
}
