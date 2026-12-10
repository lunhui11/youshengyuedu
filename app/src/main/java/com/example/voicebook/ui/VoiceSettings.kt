package com.example.voicebook.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.voicebook.domain.*
import com.example.voicebook.tts.VoicePreviewController
import java.util.Locale

fun loadVoiceOptions(context: Context): VoiceOptions {
    val p = context.getSharedPreferences("tts", Context.MODE_PRIVATE)
    return VoiceOptions(p.getString("engine", ChineseVoiceFrontend.ENGINE).let { if (it == ChineseVoiceFrontend.SYSTEM) null else it },
        p.getInt("builtin_speaker", 0), p.getString("default_voice", null), p.getFloat("rate", 1f), p.getFloat("pitch", 1f), p.getBoolean("smooth", true)).safe()
}
fun saveVoiceOptions(context: Context, options: VoiceOptions) {
    val o = options.safe()
    context.getSharedPreferences("tts", Context.MODE_PRIVATE).edit()
        .putString("engine", o.engine ?: ChineseVoiceFrontend.SYSTEM).putInt("builtin_speaker", o.speaker)
        .putString("default_voice", o.systemVoice).putFloat("rate", o.rate).putFloat("pitch", o.pitch).putBoolean("smooth", o.smooth).apply()
}
@Composable fun VoiceMark(modifier: Modifier = Modifier) {
    val gold = MaterialTheme.colorScheme.primary
    Canvas(modifier.size(30.dp)) { listOf(.22f,.50f,.84f,.60f,1f,.48f,.24f).forEachIndexed { i,h ->
        val x=size.width*(i+1)/8; drawLine(gold,Offset(x,size.height*(1-h)/2),Offset(x,size.height*(1+h)/2),2.dp.toPx(),androidx.compose.ui.graphics.StrokeCap.Round)
    } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun VoiceSettingsScreen(initial: VoiceOptions, dismiss: () -> Unit, apply: (VoiceOptions) -> Unit, roleName: String? = null) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf(initial.safe()) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<String?>(null) }
    var engineMenu by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var licenses by remember { mutableStateOf(false) }
    var voiceNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var engineStatus by remember { mutableStateOf("") }
    val tagPrefs = remember { context.getSharedPreferences("voice_tags", Context.MODE_PRIVATE) }
    var tagRefresh by remember { mutableIntStateOf(0) }
    val catalog = remember { VoiceCatalog.kokoro() }
    fun description(voice: String?) = ChineseVoiceFrontend.speakerId(voice)?.let(catalog::getOrNull)
    val preview = remember { VoicePreviewController(context) }
    val status by preview.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(preview,lifecycle) {
        val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_STOP) preview.stop() }
        lifecycle.addObserver(observer); onDispose { lifecycle.removeObserver(observer); preview.close() }
    }
    val engines=remember { runCatching { context.packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE),PackageManager.MATCH_ALL)
        .map { it.loadLabel(context.packageManager).toString() to it.serviceInfo.packageName }.distinctBy { it.second } }.getOrDefault(emptyList()) }
    DisposableEffect(draft.engine) {
        preview.stop(); voiceNames=emptyList(); engineStatus="正在连接引擎…"
        if(draft.engine==ChineseVoiceFrontend.ENGINE) {
            voiceNames=List(ChineseVoiceFrontend.SPEAKERS,ChineseVoiceFrontend::voiceId); engineStatus="Kokoro · 100 个中文音色 · 24 kHz · 完全离线"; onDispose { }
        } else {
            var checker:TextToSpeech?=null; var disposed=false
            runCatching { checker=TextToSpeech(context,{ code -> Handler(Looper.getMainLooper()).post {
                if(!disposed) runCatching {
                    if(code==TextToSpeech.SUCCESS) {
                        checker?.language=Locale.SIMPLIFIED_CHINESE
                        voiceNames=checker?.voices?.filter { it.locale.language=="zh" }?.map { it.name }?.sorted().orEmpty()
                        engineStatus=if(voiceNames.isEmpty()) "可试听引擎默认声音" else "${voiceNames.size} 个中文音色"
                    } else engineStatus="连接失败，请选择其他引擎"
                }.onFailure { engineStatus="列表读取失败，可尝试默认声音" }
            } },draft.engine) }.onFailure { engineStatus="无法连接，请换个引擎" }
            onDispose { disposed=true; runCatching { checker?.shutdown() } }
        }
    }
    val filtered=remember(voiceNames,query,filter) { filterVoiceNames(voiceNames,query).filter { filter==null || description(it)?.gender==filter } }
    val selected=draft.voice
    fun close() { preview.stop(); dismiss() }
    BackHandler { close() }
    Dialog({ close() },properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter) {
                Scaffold(Modifier.widthIn(max=640.dp).fillMaxSize(),
                    topBar={ CenterAlignedTopAppBar(title={ Text(if(roleName==null) "声音设置" else "$roleName · 音色",style=MaterialTheme.typography.titleMedium) },
                        navigationIcon={ IconButton({ close() }) { GlyphIcon(Glyph.BACK,"返回") } },
                        actions={ IconButton({ advanced=true }) { GlyphIcon(Glyph.SETTINGS,"更多朗读设置") } }) },
                    bottomBar={ Surface(color=MaterialTheme.colorScheme.background) {
                        Column(Modifier.navigationBarsPadding().padding(horizontal=24.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Text(if(status.playing) "正在试听" else if(status.loading) "正在准备声音…" else "统一试听片段",Modifier.weight(1f),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton({ advanced=true },contentPadding=PaddingValues(horizontal=12.dp)) { Text("${"%.2f".format(draft.rate)}×") }
                            }
                            Text(VoicePreviewController.SAMPLE,style=MaterialTheme.typography.bodyMedium)
                            if(status.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(status.message,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=2)
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                                OutlinedIconButton({ preview.preview(draft,selected) },Modifier.size(48.dp)) { GlyphIcon(if(status.id==(selected?:"system-default")&&(status.loading||status.playing)) Glyph.STOP else Glyph.PLAY,"试听当前声音") }
                                Button({ preview.stop(); apply(draft.safe()) },Modifier.weight(1f).heightIn(min=48.dp)) { Text(if(roleName==null) "使用这个声音" else "应用到此角色"); Spacer(Modifier.width(8.dp)); GlyphIcon(Glyph.CHECK,null,Modifier.size(18.dp)) }
                            }
                            TextButton({ details=true },contentPadding=PaddingValues(0.dp)) { Text("音色资料与个人听感标签",style=MaterialTheme.typography.labelSmall) }
                        }
                    } }) { padding ->
                    Column(Modifier.padding(padding).padding(horizontal=24.dp)) {
                        Text("找到故事的声音。",style=MaterialTheme.typography.headlineSmall,modifier=Modifier.padding(top=14.dp,bottom=10.dp))
                        Text("当前选择 ${selected?.let(ChineseVoiceFrontend::voiceLabel)?:"引擎默认声音"}${description(selected)?.let { " · ${it.genderLabel}" }?:""}",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                        Row(Modifier.fillMaxWidth().padding(top=10.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            TextButton({ if(roleName==null) { draft=draft.changingEngine(ChineseVoiceFrontend.ENGINE); filter=null } }) { Text("内置音色",color=if(draft.engine==ChineseVoiceFrontend.ENGINE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                            Box {
                                TextButton({ if(roleName==null) engineMenu=true }) { Text("系统引擎",color=if(draft.engine!=ChineseVoiceFrontend.ENGINE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                                DropdownMenu(engineMenu,{ engineMenu=false }) {
                                    DropdownMenuItem({ Text("系统默认") },{ draft=draft.changingEngine(null); filter=null; engineMenu=false })
                                    engines.forEach { (label,pkg) -> DropdownMenuItem({ Text(label) },{ draft=draft.changingEngine(pkg); filter=null; engineMenu=false }) }
                                }
                            }
                        }
                        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                        Text(engineStatus,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(vertical=8.dp))
                        OutlinedTextField(query,{ query=it },Modifier.fillMaxWidth(),singleLine=true,placeholder={ Text("搜索音色名称或编号") },
                            leadingIcon={ GlyphIcon(Glyph.SEARCH,null) },shape=RoundedCornerShape(12.dp))
                        if(draft.engine==ChineseVoiceFrontend.ENGINE) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            listOf(null to "全部 100","female" to "女声 55","male" to "男声 45").forEach { (gender,label) ->
                                FilterChip(filter==gender,{ filter=gender },label={ Text(label) },shape=RoundedCornerShape(22.dp))
                            }
                        } else Spacer(Modifier.height(12.dp))
                        LazyColumn(Modifier.weight(1f)) {
                            if(filtered.isEmpty()) item { Text(if(query.isBlank()) "可试听下方的默认声音" else "没有匹配的音色",Modifier.padding(vertical=20.dp),color=MaterialTheme.colorScheme.onSurfaceVariant) }
                            items(filtered,key={it}) { voice ->
                                val chosen=voice==selected
                                val listening=status.id==voice&&(status.loading||status.playing)
                                val number=ChineseVoiceFrontend.speakerId(voice)?.plus(1)
                                val tag=remember(voice,tagRefresh) { tagPrefs.getString(voice,"").orEmpty() }
                                Row(Modifier.fillMaxWidth().background(if(chosen) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.background,RoundedCornerShape(12.dp)).padding(horizontal=8.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Row(Modifier.weight(1f).clickable { preview.stop(); draft=draft.selecting(voice) }.heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                        if(number!=null) Text("%02d".format(number),Modifier.widthIn(min=28.dp),style=MaterialTheme.typography.titleLarge,color=if(chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                        Column(Modifier.weight(1f)) {
                                            Text(ChineseVoiceFrontend.voiceLabel(voice),style=MaterialTheme.typography.bodyMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                                            Text(if(listening) "试听中" else listOfNotNull(description(voice)?.genderLabel,if(chosen) "已选择" else null,tag.takeIf { it.isNotBlank() }?.let { "个人：$it" }).joinToString(" · "),style=MaterialTheme.typography.labelSmall,color=if(chosen||listening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        if(chosen) GlyphIcon(Glyph.CHECK,null,Modifier.size(16.dp))
                                    }
                                    IconButton({ preview.preview(draft,voice) }) { GlyphIcon(if(listening) Glyph.STOP else Glyph.PLAY,"${if(listening) "停止" else "试听"}${ChineseVoiceFrontend.voiceLabel(voice)}") }
                                }
                                if(!chosen) HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.65f))
                            }
                        }
                    }
                }
            }
        }
    }
    if(advanced) AlertDialog({ advanced=false },confirmButton={ TextButton({ advanced=false }) { Text("完成") } },title={ Text("朗读偏好") },text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("倍速 ${"%.2f".format(draft.rate)}×")
            Row(Modifier.horizontalScroll(rememberScrollState())) { listOf(.75f,1f,1.25f,1.5f,2f).forEach { speed -> TextButton({ preview.stop(); draft=draft.copy(rate=speed) }) { Text("${speed}×") } } }
            Slider(draft.rate,{ preview.stop(); draft=draft.copy(rate=it) },valueRange=.5f..2.5f)
            Text("音调 ${"%.1f".format(draft.pitch)}"); Slider(draft.pitch,{ preview.stop(); draft=draft.copy(pitch=it) },valueRange=.5f..2f)
            Row(verticalAlignment=Alignment.CenterVertically) { Text("流畅连续朗读",Modifier.weight(1f)); Switch(draft.smooth,{draft=draft.copy(smooth=it)}) }
            Text("关闭流畅模式后，可在角色页为不同人物分配音色。",style=MaterialTheme.typography.bodySmall)
            TextButton({ licenses=true }) { Text("模型与开源许可") }
        }
    })
    if(details) {
        val info=description(selected)
        var tag by remember(selected) { mutableStateOf(selected?.let { tagPrefs.getString(it,"") }.orEmpty()) }
        AlertDialog({ details=false },title={ Text("音色资料") },confirmButton={ TextButton({ selected?.let { tagPrefs.edit().putString(it,tag.trim().take(30)).apply(); tagRefresh++ }; details=false }) { Text("保存个人标签") } },text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(info?.let { "${it.speaker}\n${it.genderLabel} · 年龄与口音未标注\n来源：Kokoro v1.1-zh 模型元数据" }?:"系统引擎未提供可核实的年龄、性别与风格资料。")
                Text("以上为原始说话人资料，不是合成听感保证。御姐、少女、少年、青叔等属于个人听感，不是官方分类。",style=MaterialTheme.typography.bodySmall)
                OutlinedTextField(tag,{tag=it.take(30)},label={Text("个人听感标签（可留空）")},singleLine=true)
                Text("内置 Kokoro 模型为 24 kHz 中文声音；试听与应用声音互相独立。",style=MaterialTheme.typography.bodySmall)
            }
        })
    }
    if(licenses) AlertDialog({ licenses=false },confirmButton={TextButton({licenses=false}){Text("关闭")}},title={Text("开源许可")},text={
        val text=remember { context.assets.open("licenses/THIRD_PARTY_NOTICES.txt").bufferedReader().use { it.readText() } }
        Text(text,Modifier.verticalScroll(rememberScrollState()),style=MaterialTheme.typography.bodySmall)
    })
}
