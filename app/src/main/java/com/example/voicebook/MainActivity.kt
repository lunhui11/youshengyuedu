package com.example.voicebook

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.voicebook.domain.ExternalTextDocument
import com.example.voicebook.tts.ReaderService
import com.example.voicebook.ui.VoiceBookRoot
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

class MainActivity : ComponentActivity() {
    private val libraryGeneration=MutableStateFlow(0)
    private var opening:Job?=null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val generation by libraryGeneration.collectAsStateWithLifecycle()
            key(generation) { VoiceBookRoot((application as VoiceBookApp).repository) }
        }
        receiveFile(intent)
    }
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent); setIntent(intent); receiveFile(intent)
    }
    private fun receiveFile(incoming:Intent?) {
        if(incoming?.action !in setOf(Intent.ACTION_VIEW,Intent.ACTION_SEND)) return
        val uri=runCatching {
            if(incoming?.action==Intent.ACTION_VIEW) incoming.data else {
                @Suppress("DEPRECATION")
                val stream=if(Build.VERSION.SDK_INT>=33) incoming?.getParcelableExtra(Intent.EXTRA_STREAM,Uri::class.java)
                    else incoming?.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                stream ?: incoming?.clipData?.takeIf { it.itemCount>0 }?.getItemAt(0)?.uri
            }
        }.getOrNull()
        if(uri==null) { showMessage("请分享 TXT 文件附件，或在声阅中使用“导入 TXT”"); return }
        opening?.cancel()
        opening=lifecycleScope.launch {
            try {
                val metadata=withContext(Dispatchers.IO) {
                    require(uri.scheme in setOf("content","file")) { "只支持本地 TXT 文件，不会打开网络链接" }
                    val name=if(uri.scheme=="file") File(uri.path.orEmpty()).name else runCatching {
                        contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { c -> if(c.moveToFirst()) c.getString(0) else null }
                    }.getOrNull()
                    val mime=incoming?.type ?: runCatching { contentResolver.getType(uri) }.getOrNull()
                    require(ExternalTextDocument.supports(uri.scheme,name,mime)) { "暂只支持 TXT 小说，请选择 .txt 文件" }
                    name
                }
                showMessage("正在打开 ${metadata?:"TXT 小说"}…")
                if(uri.scheme=="content" && incoming!=null && incoming.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION!=0) {
                    runCatching { contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
                val book=(application as VoiceBookApp).repository.import(uri).getOrThrow()
                ensureActive()
                if(ReaderService.playback.value.playing || ReaderService.playback.value.loading)
                    startService(Intent(this@MainActivity,ReaderService::class.java).setAction(ReaderService.ACTION_PAUSE))
                getSharedPreferences("reader",MODE_PRIVATE).edit().putLong("last_book",book.id).apply()
                // Recreate only the book UI after the copied text is ready. Existing book rows retain progress.
                libraryGeneration.value++
                setIntent(Intent(this@MainActivity,MainActivity::class.java).setAction(Intent.ACTION_MAIN))
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) {
                showMessage(if(e is SecurityException) "未获得文件读取权限，请重新分享文件，或在声阅内导入" else e.message?:"无法打开 TXT，请在声阅内重新导入")
            }
        }
    }
    private fun showMessage(message:String) { Toast.makeText(this,message,Toast.LENGTH_LONG).show() }
}
