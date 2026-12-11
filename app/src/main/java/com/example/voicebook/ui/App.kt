package com.example.voicebook.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.DocumentsContract
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.voicebook.data.LibraryRepository
import com.example.voicebook.domain.*
import com.example.voicebook.tts.ReaderService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable fun VoiceBookRoot(repo: LibraryRepository) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("reader", Context.MODE_PRIVATE) }
    var selectedId by remember { mutableStateOf(prefs.getLong("last_book", -1L).takeIf { it >= 0 }) }
    var refresh by remember { mutableIntStateOf(0) }
    var shelfSettings by remember { mutableStateOf(false) }
    val books by produceState<List<Book>?>(null, refresh) { value = withContext(Dispatchers.IO) { repo.books() } }
    VoiceBookTheme {
        val selected = books?.firstOrNull { it.id == selectedId }
        if (books == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        else if (selected == null) Shelf(repo, books.orEmpty(), { refresh++ }, { shelfSettings = true }) {
            selectedId = it.id; prefs.edit().putLong("last_book", it.id).apply()
        } else key(selected.id) { Reader(repo, selected) { selectedId = null; refresh++ } }
        if (shelfSettings) VoiceSettingsScreen(loadVoiceOptions(context), { shelfSettings = false }, {
            saveVoiceOptions(context, it); shelfSettings = false
        })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun Shelf(repo: LibraryRepository, books: List<Book>, imported: () -> Unit, settings: () -> Unit, open: (Book) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var importMenu by remember { mutableStateOf(false) }
    val lastId = context.getSharedPreferences("reader", Context.MODE_PRIVATE).getLong("last_book", -1)
    val featured = books.firstOrNull { it.id == lastId } ?: books.firstOrNull()
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let {
        runCatching { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        scope.launch { busy = true; repo.import(it).onSuccess { imported() }.onFailure { e -> message = e.message }; busy = false }
    } }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree -> tree?.let {
        runCatching { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        scope.launch {
            busy = true
            val outcome = withContext(Dispatchers.IO) { runCatching {
                var count = 0; var failed = 0
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
                    while (c.moveToNext()) if (c.getString(2) != DocumentsContract.Document.MIME_TYPE_DIR && c.getString(1).endsWith(".txt", true)) {
                        repo.import(DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)))
                            .onSuccess { count++ }.onFailure { failed++ }
                    }
                }
                "已导入 $count 本，失败 $failed 本（当前文件夹）"
            } }
            message = outcome.getOrElse { "无法扫描该文件夹，请重新选择" }
            imported(); busy = false
        }
    } }
    Scaffold(topBar = { TopAppBar(title = { Text("声阅", style = MaterialTheme.typography.headlineMedium) }, actions = {
        IconButton(settings) { GlyphIcon(Glyph.SOUND,"声音设置") }
        Box {
            IconButton({importMenu=true}, enabled=!busy) { GlyphIcon(Glyph.PLUS,"导入小说") }
            DropdownMenu(importMenu,{importMenu=false}) {
                DropdownMenuItem({Text("导入 TXT")},{importMenu=false;file.launch(arrayOf("text/plain","text/*"))})
                DropdownMenuItem({Text("扫描文件夹")},{importMenu=false;folder.launch(null)})
            }
        }
    }) }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize(),contentAlignment=Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max=680.dp).fillMaxSize(),contentPadding=PaddingValues(horizontal=24.dp,vertical=16.dp)) {
                item {
                    Text("书在这里，故事继续。",style=MaterialTheme.typography.headlineSmall)
                    Text("每一次打开，都接着上次的地方。",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=8.dp,bottom=28.dp))
                    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    message?.let { Text(it,style=MaterialTheme.typography.bodySmall) }
                }
                if(featured!=null) item {
                    Row(Modifier.fillMaxWidth().padding(bottom=28.dp),horizontalArrangement=Arrangement.spacedBy(20.dp),verticalAlignment=Alignment.CenterVertically) {
                        BookCover(featured,true)
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                            Text(featured.title,style=MaterialTheme.typography.titleLarge,maxLines=3,overflow=TextOverflow.Ellipsis)
                            Text("第 ${featured.position+1} 段 · 上次的阅读位置",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            Button({open(featured)},Modifier.fillMaxWidth().heightIn(min=48.dp)) { GlyphIcon(Glyph.PLAY,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text("继续阅读") }
                        }
                    }
                    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().padding(top=24.dp,bottom=10.dp)) { Text("我的藏书",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium);Text("${books.size} 本 · 本机存储",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if(books.isEmpty()) item {
                    Text("还没有藏书",style=MaterialTheme.typography.titleLarge)
                    Text("导入一本 TXT 小说，就能开始阅读与听书。",Modifier.padding(vertical=16.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Button({file.launch(arrayOf("text/plain","text/*"))},enabled=!busy) { Text("导入 TXT") }
                }
                items(books,key={it.id}) { book ->
                    Row(Modifier.fillMaxWidth().clickable {open(book)}.padding(vertical=16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                        BookCover(book,false)
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Text(book.title,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                            Text("${book.encoding} · 第 ${book.position+1} 段",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        GlyphIcon(Glyph.CHEVRON,null,Modifier.size(20.dp))
                    }
                    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
                }
                item { Text("小说和阅读记录，都留在你的设备上。",Modifier.fillMaxWidth().padding(vertical=24.dp),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable private fun BookCover(book: Book, large: Boolean) {
    val colors=listOf(Color(0xFF303A34),Color(0xFFBDAE8E),Color(0xFF343844))
    val index=(book.id%3).toInt()
    Column(Modifier.size(if(large) 104.dp else 58.dp,if(large) 152.dp else 84.dp).background(colors[index],RoundedCornerShape(3.dp)).padding(if(large) 14.dp else 8.dp),verticalArrangement=Arrangement.SpaceBetween) {
        Text(book.title.take(if(large) 12 else 8).chunked(if(large) 3 else 2).joinToString("\n"),style=if(large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelSmall,color=if(index==1) Color(0xFF272B24) else Color(0xFFE7E8D5),maxLines=4,overflow=TextOverflow.Ellipsis)
        if(large) Text("本地藏书",style=MaterialTheme.typography.labelSmall,color=if(index==1) Color(0xFF272B24) else Color(0xFFE7E8D5))
    }
}

@Composable private fun Reader(repo: LibraryRepository, book: Book, back: () -> Unit) {
    val result by produceState<AnalysisResult?>(null, book.id) {
        value = withContext(Dispatchers.IO) { repo.analysis(book.id) }
    }
    if (result == null) {
        BackHandler(onBack = back)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(); Text("正在整理小说…")
        } }
    } else ReaderContent(repo, book, result!!, back)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun ReaderContent(repo: LibraryRepository, book: Book, initial: AnalysisResult, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val readingPrefs = remember { context.getSharedPreferences("reader", Context.MODE_PRIVATE) }
    var result by remember { mutableStateOf(initial) }
    val playback by ReaderService.playback.collectAsStateWithLifecycle()
    val active = playback.bookId == book.id
    val playing = active && playback.playing
    var selectedIndex by remember { mutableIntStateOf(book.position.coerceIn(0, (result.segments.size - 1).coerceAtLeast(0))) }
    var seekIndex by remember { mutableStateOf<Int?>(null) }
    var follow by remember { mutableStateOf(true) }
    var settings by remember { mutableStateOf(false) }
    var contents by remember { mutableStateOf(false) }
    var textSettings by remember { mutableStateOf(false) }
    var speedSettings by remember { mutableStateOf(false) }
    var fontSize by remember { mutableFloatStateOf(readingPrefs.getFloat("font_size",18f).coerceIn(14f,30f)) }
    var lineSpacing by remember {
        mutableFloatStateOf(readingPrefs.getFloat("line_spacing", 1.75f).coerceIn(1.4f, 2.2f))
    }
    var palette by remember {
        mutableStateOf(ReadingPalette.entries.firstOrNull { it.name == readingPrefs.getString("palette", null) }
            ?: ReadingPalette.PAPER)
    }
    var menuVisible by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val chapters = remember(result.segments) { readerChapters(result.segments) }
    val chapterIndices = remember(chapters) { chapters.mapTo(hashSetOf()) { it.index } }
    var options by remember { mutableStateOf(loadVoiceOptions(context)) }
    val rate = options.rate
    val pitch = options.pitch
    val smooth = options.smooth
    val engine = options.engine
    val builtinSpeaker = options.speaker
    LaunchedEffect(engine) {
        if(engine==ChineseVoiceFrontend.ENGINE) com.example.voicebook.tts.VoiceModelPool.prewarm(context)
    }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    BackHandler {
        if (tab != 0) tab = 0 else back()
    }

    fun play() {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        val intent = Intent(context, ReaderService::class.java).putExtra(ReaderService.EXTRA_BOOK_ID, book.id)
            .putExtra(ReaderService.EXTRA_RATE, rate).putExtra(ReaderService.EXTRA_PITCH, pitch)
            .putExtra(ReaderService.EXTRA_ENGINE, engine).putExtra(ReaderService.EXTRA_SMOOTH, smooth)
            .putExtra(ReaderService.EXTRA_SPEAKER, builtinSpeaker)
            .putExtra(ReaderService.EXTRA_VOICE, options.systemVoice)
        seekIndex?.let { intent.putExtra(ReaderService.EXTRA_INDEX, it) }
        ContextCompat.startForegroundService(context, intent)
        seekIndex = null; follow = true
    }
    fun applyRate(value: Float) {
        options=options.copy(rate=value.coerceIn(.5f,2.5f))
        saveVoiceOptions(context,options)
        if(active) context.startService(Intent(context,ReaderService::class.java).setAction(ReaderService.ACTION_RATE)
            .putExtra(ReaderService.EXTRA_BOOK_ID,book.id).putExtra(ReaderService.EXTRA_RATE,options.rate))
    }
    fun move(delta: Int) {
        if (active) context.startService(Intent(context, ReaderService::class.java)
            .setAction(if (delta > 0) ReaderService.ACTION_NEXT else ReaderService.ACTION_PREVIOUS))
        else { seekIndex = (selectedIndex + delta).coerceIn(0, (result.segments.size - 1).coerceAtLeast(0)); play() }
        follow = true
    }
    fun openSettings() {
        if (active && (playing || playback.loading)) context.startService(Intent(context, ReaderService::class.java).setAction(ReaderService.ACTION_PAUSE))
        settings = true
    }
    fun selectParagraph(index: Int) {
        val tap = paragraphTap(index,result.segments.size,playing || active && playback.loading) ?: return
        selectedIndex=tap.index;seekIndex=tap.index;follow=false
        if(tap.continuePlaying) play()
        else if(active) context.startService(Intent(context,ReaderService::class.java).setAction(ReaderService.ACTION_SEEK).putExtra(ReaderService.EXTRA_INDEX,tap.index))
        else scope.launch(Dispatchers.IO) {
            repo.savePosition(book.id,tap.index)
            readingPrefs.edit().putInt("offset_segment_${book.id}",tap.index).putInt("offset_${book.id}",0).apply()
        }
    }

    // Playback position has one writer. Programmatic scrolling must never save a competing cursor.
    LaunchedEffect(active, playback.position.segment, follow) {
        if (active && seekIndex == null && result.segments.isNotEmpty()) {
            selectedIndex = playback.position.segment.coerceIn(0, result.segments.lastIndex)
            if (follow && seekIndex == null) list.animateScrollToItem(selectedIndex)
        }
    }
    LaunchedEffect(list) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) follow = false } }
    LaunchedEffect(list, active) {
        snapshotFlow { list.firstVisibleItemIndex to list.isScrollInProgress }.distinctUntilChanged().collect { (visible, scrolling) ->
            if (!active && !scrolling && seekIndex == null) { selectedIndex = visible; withContext(Dispatchers.IO) { repo.savePosition(book.id, visible) } }
        }
    }
    Scaffold(
        topBar = {
            if (tab != 0 || menuVisible) {
                CenterAlignedTopAppBar(
                    title = { Text(book.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium) },
                    navigationIcon = {
                        IconButton({ if (tab == 0) back() else tab = 0 }) {
                            GlyphIcon(Glyph.BACK, if (tab == 0) "书架" else "返回阅读")
                        }
                    },
                    actions = {
                        if (tab == 0) {
                            IconButton({ tab = 1 }) { GlyphIcon(Glyph.PEOPLE, "角色音色") }
                            IconButton({ menuVisible = false }) { GlyphIcon(Glyph.CLOSE, "收起阅读菜单") }
                        }
                    }
                )
            }
        }
    ) { padding ->
        Box(
            Modifier.padding(padding).fillMaxSize()
                .background(if (tab == 0) palette.paper else MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                if (tab == 0) {
                    if (result.segments.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text("没有可阅读的正文", color = palette.muted)
                        }
                    } else LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        state = list,
                        contentPadding = PaddingValues(top = 18.dp, bottom = 18.dp)
                    ) {
                        items(result.segments, key = { it.index }) { segment ->
                            val isHeading = segment.index in chapterIndices
                            val highlighted = segment.index == selectedIndex &&
                                (playing || seekIndex != null || active && playback.loading)
                            Text(
                                segment.text,
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 24.dp)
                                    .semantics { if (isHeading) heading() }
                                    .background(if (highlighted) palette.highlight else Color.Transparent, RoundedCornerShape(8.dp))
                                    .combinedClickable(
                                        onClickLabel = if (menuVisible) "隐藏阅读菜单" else "显示阅读菜单",
                                        onLongClickLabel = "选择此段朗读",
                                        onLongClick = {
                                            selectParagraph(segment.index)
                                            menuVisible = true
                                        },
                                        onClick = { menuVisible = !menuVisible }
                                    )
                                    .padding(horizontal = 7.dp, vertical = if (isHeading) 16.dp else 5.dp),
                                fontSize = (if (isHeading) fontSize + 3f else fontSize).sp,
                                lineHeight = (fontSize * lineSpacing).sp,
                                fontFamily = FontFamily.Serif,
                                fontWeight = if (isHeading) FontWeight.SemiBold else FontWeight.Normal,
                                color = palette.ink
                            )
                        }
                    }

                    if (playback.loading && active) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (!menuVisible) {
                        val percent = if (result.segments.isEmpty()) 0 else
                            ((list.firstVisibleItemIndex + 1L) * 100 / result.segments.size).toInt().coerceIn(0, 100)
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 21.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(book.title, Modifier.weight(1f).padding(start = 10.dp), color = palette.muted,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                            TextButton(
                                { menuVisible = true },
                                modifier = Modifier.semantics { contentDescription = "阅读进度 $percent%，打开阅读菜单" },
                                colors = ButtonDefaults.textButtonColors(contentColor = palette.muted)
                            ) { Text("$percent%", style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                    if (menuVisible) {
                        Surface(color=MaterialTheme.colorScheme.surfaceContainer) {
                            Column(Modifier.fillMaxWidth().padding(horizontal=22.dp,vertical=12.dp)) {
                                if(active&&playback.message.isNotBlank()) Text(playback.message,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.labelSmall)
                                LinearProgressIndicator(progress={if(result.segments.isEmpty())0f else(selectedIndex+1f)/result.segments.size},modifier=Modifier.fillMaxWidth().height(3.dp),trackColor=MaterialTheme.colorScheme.outlineVariant)
                                Row(Modifier.fillMaxWidth().padding(top=6.dp),verticalAlignment=Alignment.CenterVertically) {
                                    TextButton({openSettings()},Modifier.weight(1f),contentPadding=PaddingValues(0.dp)) { GlyphIcon(Glyph.SOUND,null,Modifier.size(16.dp));Spacer(Modifier.width(8.dp));Text(if(engine==ChineseVoiceFrontend.ENGINE) "中文音色 ${builtinSpeaker+1}" else "系统声音",style=MaterialTheme.typography.labelMedium);Spacer(Modifier.width(6.dp));GlyphIcon(Glyph.CHEVRON,null,Modifier.size(14.dp)) }
                                    TextButton({speedSettings=!speedSettings},Modifier.heightIn(min=48.dp)) {Text("倍速 ${"%.2f".format(rate)}×")}
                                }
                                if(speedSettings) Column(Modifier.fillMaxWidth()) {
                                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                        TextButton({applyRate(rate-.05f)},enabled=rate>.5f) {Text("减速")}
                                        Slider(rate,{options=options.copy(rate=it)},Modifier.weight(1f).semantics { contentDescription="朗读倍速" },valueRange=.5f..2.5f,
                                            onValueChangeFinished={applyRate(options.rate)})
                                        TextButton({applyRate(rate+.05f)},enabled=rate<2.5f) {Text("加速")}
                                    }
                                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                                        listOf(.75f,1f,1.25f,1.5f,2f).forEach { value ->
                                            TextButton({applyRate(value)},Modifier.heightIn(min=48.dp)) {Text("${value}×")}
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                                    IconButton({contents=true}){GlyphIcon(Glyph.LIST,"目录")}
                                    IconButton({move(-1)},enabled=result.segments.isNotEmpty()){GlyphIcon(Glyph.PREVIOUS,"上一段")}
                                    FilledIconButton({if(playing&&seekIndex==null)context.startService(Intent(context,ReaderService::class.java).setAction(ReaderService.ACTION_PAUSE))else play()},Modifier.size(56.dp),enabled=result.segments.isNotEmpty(),shape=RoundedCornerShape(28.dp)){GlyphIcon(if(playing&&seekIndex==null)Glyph.PAUSE else Glyph.PLAY,if(playing&&seekIndex==null)"暂停" else "播放")}
                                    IconButton({move(1)},enabled=result.segments.isNotEmpty()){GlyphIcon(Glyph.NEXT,"下一段")}
                                    IconButton({textSettings=true}){GlyphIcon(Glyph.TEXT,"阅读设置")}
                                }
                                if (active && !follow) {
                                    TextButton(
                                        { follow = true; seekIndex = null },
                                        Modifier.align(Alignment.CenterHorizontally)
                                    ) { Text("回到朗读处") }
                                } else if (seekIndex != null) {
                                    Text("已定位第 ${seekIndex!! + 1} 段", Modifier.align(Alignment.CenterHorizontally),
                                        style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                } else CharacterManager(book.id, result.characters, options, repo, {
                    if (active && (playing || playback.loading)) context.startService(Intent(context, ReaderService::class.java).setAction(ReaderService.ACTION_PAUSE))
                }) {
                    scope.launch { result = withContext(Dispatchers.IO) { initial.copy(characters = repo.analysis(book.id).characters) } }
                }
            }
        }
    }
    if (settings) VoiceSettingsScreen(options, { settings = false }, {
        options = it; saveVoiceOptions(context, it); settings = false
    })
    if (contents) {
        val hasPreface = chapters.firstOrNull()?.index?.let { it > 0 } == true
        val entries = when {
            chapters.isEmpty() -> result.segments
            hasPreface -> listOf(result.segments.first()) + chapters
            else -> chapters
        }
        AlertDialog(
            onDismissRequest = { contents = false },
            title = { Text(if (chapters.isEmpty()) "段落导航" else "章节目录") },
            confirmButton = { TextButton({ contents = false }) { Text("关闭") } },
            text = {
                val currentEntry = entries.indexOfLast { it.index <= list.firstVisibleItemIndex }
                LazyColumn(
                    Modifier.heightIn(max = 420.dp),
                    state = rememberLazyListState(initialFirstVisibleItemIndex = currentEntry.coerceAtLeast(0))
                ) {
                    items(entries, key = { it.index }) { entry ->
                        TextButton({
                            contents = false
                            menuVisible = false
                            follow = false
                            if (!active) seekIndex = null
                            scope.launch { list.scrollToItem(entry.index) }
                        }) {
                            val label = when {
                                chapters.isEmpty() -> "${entry.index + 1}. ${entry.text.take(36)}"
                                hasPreface && entry.index == 0 -> "正文开头"
                                else -> entry.text
                            }
                            Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        )
    }
    if (textSettings) {
        AlertDialog(
            onDismissRequest = { textSettings = false },
            title = { Text("阅读设置") },
            confirmButton = { TextButton({ textSettings = false }) { Text("完成") } },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("纸面")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ReadingPalette.entries.forEach { choice ->
                            FilterChip(
                                selected = palette == choice,
                                onClick = {
                                    palette = choice
                                    readingPrefs.edit().putString("palette", choice.name).apply()
                                },
                                label = { Text(choice.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = choice.paper,
                                    labelColor = choice.ink,
                                    selectedContainerColor = choice.highlight,
                                    selectedLabelColor = choice.ink
                                )
                            )
                        }
                    }
                    Text("字号 ${fontSize.toInt()}")
                    Slider(
                        fontSize, { fontSize = it },
                        modifier = Modifier.semantics { contentDescription = "正文大小" },
                        valueRange = 14f..30f,
                        onValueChangeFinished = { readingPrefs.edit().putFloat("font_size", fontSize).apply() }
                    )
                    Text("行距 ${"%.2f".format(lineSpacing)}")
                    Slider(
                        lineSpacing, { lineSpacing = it },
                        modifier = Modifier.semantics { contentDescription = "正文行距" },
                        valueRange = 1.4f..2.2f,
                        onValueChangeFinished = { readingPrefs.edit().putFloat("line_spacing", lineSpacing).apply() }
                    )
                }
            }
        )
    }
}

@Composable private fun CharacterManager(bookId: Long, profiles: List<CharacterProfile>, options: VoiceOptions, repo: LibraryRepository, beforePreview: () -> Unit, changed: () -> Unit) {
    val scope = rememberCoroutineScope()
    fun save(profile: CharacterProfile) { scope.launch { withContext(Dispatchers.IO) { repo.saveProfile(bookId, profile) }; changed() } }
    LazyColumn { if (profiles.isEmpty()) item { Text("未识别到有明确说话提示的角色。", Modifier.padding(16.dp)) }
        items(profiles, key = { it.detectedName }) { p ->
            var name by remember(p) { mutableStateOf(p.name) }
            var gender by remember(p) { mutableStateOf(p.gender) }
            var voicePicker by remember { mutableStateOf(false) }
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Column(Modifier.padding(12.dp)) {
                OutlinedTextField(name, { name = it.take(12) }, label = { Text("角色名") }, singleLine = true)
                Text(p.evidence.joinToString("；"), style = MaterialTheme.typography.bodySmall)
                Row { Gender.entries.forEach { g -> FilterChip(gender == g, { gender = g }, label = { Text(when (g) { Gender.MALE -> "男"; Gender.FEMALE -> "女"; else -> "未知" }) }) } }
                Row { Button({ save(p.copy(name = name.ifBlank { p.detectedName }, gender = gender, manual = true, confidence = 1f)) }) { Text("保存") }
                    TextButton({ beforePreview(); voicePicker = true }) { Text(p.voiceName?.let { ChineseVoiceFrontend.voiceLabel(it) } ?: "选择音色") }
                }
            } }
            if (voicePicker) VoiceSettingsScreen(
                initial = p.voiceName?.let { options.selecting(it) } ?: options,
                dismiss = { voicePicker = false }, roleName = p.name,
                apply = { chosen ->
                    save(p.copy(name = name.ifBlank { p.detectedName }, gender = gender, voiceName = chosen.voice, manual = true, confidence = 1f))
                    voicePicker = false
                })
        }
    }
}
