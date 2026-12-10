package com.example.voicebook.tts

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import com.example.voicebook.domain.ChineseVoiceFrontend
import com.example.voicebook.domain.KokoroFrontend
import com.example.voicebook.domain.VoiceCatalog
import com.example.voicebook.domain.trimSpeechEdges
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.security.MessageDigest

/** Kokoro 1.1 Chinese voices, direct ORT. Style rows follow upstream [speaker,510,256]. */
class KokoroVoiceModel private constructor(private val env: OrtEnvironment, private val session: OrtSession,
    private val frontend: KokoroFrontend, private val styles: ByteBuffer) : LocalVoiceModel {
    override val sampleRate=24000
    override val speakerCount=100 // Only Chinese: upstream sids 3..102 (55 female,45 male).
    @Synchronized override fun synthesize(text: String,speaker: Int,speed: Float): VoiceAudio {
        require(speaker in 0 until speakerCount)
        val pieces=mutableListOf<FloatArray>(); val boundaries=mutableListOf<AudioBoundary>(); var frames=0
        for(unit in ChineseVoiceFrontend.units(text,48)) {
            val ids=frontend.encode(unit.text)
            if(ids.isEmpty()) continue
            val style=FloatArray(256)
            styles.duplicate().order(ByteOrder.LITTLE_ENDIAN).apply { position(((speaker+3)*510*256+(ids.size-2)*256)*4) }.asFloatBuffer().get(style)
            val inputs=linkedMapOf(
                "tokens" to OnnxTensor.createTensor(env,LongBuffer.wrap(ids),longArrayOf(1,ids.size.toLong())),
                "style" to OnnxTensor.createTensor(env,FloatBuffer.wrap(style),longArrayOf(1,256)),
                "speed" to OnnxTensor.createTensor(env,FloatBuffer.wrap(floatArrayOf(speed.coerceIn(.5f,2.5f))),longArrayOf(1)))
            try { session.run(inputs).use { outputs ->
                val buffer=(outputs[0] as OnnxTensor).floatBuffer
                val raw=FloatArray(buffer.remaining()).also(buffer::get)
                val audio=trimSpeechEdges(raw,sampleRate)
                require(audio.isNotEmpty() && audio.all { it.isFinite() }) { "内置声音生成异常" }
                require(frames.toLong()+audio.size <= sampleRate*180L) { "单段音频过长" }
                boundaries+=AudioBoundary(frames,unit.start); frames+=audio.size; pieces+=audio
            } } finally { inputs.values.forEach { it.close() } }
        }
        val joined=FloatArray(frames); var offset=0
        pieces.forEach { it.copyInto(joined,offset); offset+=it.size }
        return VoiceAudio(joined,boundaries)
    }
    @Synchronized override fun close() { session.close() }
    companion object {
        fun openFiles(directory: File, intraOpThreads: Int = minOf(4,Runtime.getRuntime().availableProcessors())): KokoroVoiceModel {
            require(intraOpThreads in 1..8)
            val frontend=KokoroFrontend.load(File(directory,"tokens.txt").reader(Charsets.UTF_8),File(directory,"lexicon-zh.txt").reader(Charsets.UTF_8))
            val styleFile=File(directory,"voices.bin")
            require(styleFile.length()==53790720L) { "音色文件损坏" }
            val styles=java.io.RandomAccessFile(styleFile,"r").use { it.channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY,0,it.length()) }
            val env=OrtEnvironment.getEnvironment()
            val session=OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(intraOpThreads); options.setInterOpNumThreads(1)
                env.createSession(File(directory,"model.onnx").absolutePath,options)
            }
            try {
                check(session.metadata.customMetadata["sample_rate"]=="24000")
                check(session.metadata.customMetadata["style_dim"]=="510,1,256")
                check(session.metadata.customMetadata["speaker_names"]?.split(',')?.drop(3)==VoiceCatalog.kokoroNames)
                check(session.inputNames.containsAll(listOf("tokens","style","speed")))
                return KokoroVoiceModel(env,session,frontend,styles)
            } catch(e:Exception) { session.close(); throw e }
        }
        fun open(context: Context, intraOpThreads: Int = minOf(4,Runtime.getRuntime().availableProcessors())): KokoroVoiceModel {
            val directory=File(context.noBackupFilesDir,"voices/kokoro-v1_1").apply { mkdirs() }
            val manifest=context.assets.open("voices/kokoro/checksums.txt").bufferedReader().use { it.readLines() }
            for(line in manifest.filter { it.isNotBlank() }) {
                val hash=line.substringBefore(' '); val name=line.substringAfter(' ').trim()
                require(name in listOf("model.onnx","voices.bin","tokens.txt","lexicon-zh.txt"))
                fun valid(file:File):Boolean {
                    if(!file.isFile) return false
                    val digest=MessageDigest.getInstance("SHA-256")
                    file.inputStream().use { input -> val buffer=ByteArray(65536); while(true) { val n=input.read(buffer); if(n<0) break; digest.update(buffer,0,n) } }
                    return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }==hash
                }
                val file=File(directory,name)
                if(!valid(file)) {
                    val partial=File(directory,"$name.partial")
                    context.assets.open("voices/kokoro/$name").use { input -> partial.outputStream().use { input.copyTo(it) } }
                    check(valid(partial)) { "声音文件校验失败，请重新安装" }
                    check(partial.renameTo(file)) { "无法保存声音文件，请检查空间" }
                }
            }
            return openFiles(directory,intraOpThreads)
        }
    }
}
