package com.melfor.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.melfor.app.audio.AudioData
import com.melfor.app.audio.AudioEngine
import com.melfor.app.audio.AudioTools
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ───────────────────────── тема и цвета ─────────────────────────

val Bg = Color(0xFF131316)
val PanelC = Color(0xFF18191D)
val Panel2C = Color(0xFF202227)
val LineC = Color(0xFF282A31)
val TextC = Color(0xFFEEF0F4)
val MutedC = Color(0xFF939AA7)
val SoftC = Color(0xFFC7CCD6)
val AccentC = Color(0xFF5B8CFF)
val GoodC = Color(0xFF5BD3A0)
val BadC = Color(0xFFFF9184)

@Composable
fun MelforTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AccentC, onPrimary = Color.White, background = Bg, onBackground = TextC,
            surface = PanelC, onSurface = TextC, surfaceVariant = Panel2C, onSurfaceVariant = MutedC,
            outline = LineC, error = BadC
        ),
        content = content
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        setContent {
            MelforTheme {
                Surface(color = Bg, modifier = Modifier.fillMaxSize()) {
                    App()
                }
            }
        }
    }
}

// ───────────────────────── общие helpers ─────────────────────────

fun mimeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "mp3" -> "audio/mpeg"
    "wav" -> "audio/wav"
    "m4a" -> "audio/mp4"
    "ogg" -> "audio/ogg"
    "pdf" -> "application/pdf"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "zip" -> "application/zip"
    "tar" -> "application/x-tar"
    "gz" -> "application/gzip"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "html" -> "text/html"
    "txt" -> "text/plain"
    else -> "application/octet-stream"
}

fun isAudioName(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in listOf("mp3", "wav", "m4a", "aac", "ogg", "opus", "flac", "amr")

fun isVideoName(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in listOf("mp4", "mkv", "mov", "webm", "3gp", "avi", "m4v")

fun shareFile(ctx: Context, out: OutputFile) {
    try {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", out.file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeFor(out.name)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(intent, "Поделиться файлом"))
    } catch (e: Exception) {
        // ignore
    }
}

// ───────────────────────── корень приложения ─────────────────────────

@Composable
fun App() {
    var route by remember { mutableStateOf<String?>(null) }
    val id = route
    if (id == null) {
        HomeScreen(onOpen = { route = it })
    } else {
        val tool = Catalog.byId(id)
        BackHandler { route = null }
        if (tool == null) {
            Column(Modifier.fillMaxSize().padding(24.dp)) {
                Text("Инструмент не найден", color = TextC, fontSize = 20.sp)
                TextButton(onClick = { route = null }) { Text("← На главную", color = AccentC) }
            }
        } else {
            ToolHost(tool, onBack = { route = null })
        }
    }
}

@Composable
fun ToolHost(tool: Tool, onBack: () -> Unit) {
    when (tool.special) {
        Special.EDITOR -> AudioEditorScreen(tool, onBack)
        Special.RECORDER -> RecorderScreen(tool, onBack)
        Special.CAMERA -> CameraScreen(tool, onBack)
        Special.TTS -> TtsScreen(tool, onBack)
        else -> GenericToolScreen(tool, onBack)
    }
}

// ───────────────────────── главная ─────────────────────────

@Composable
fun HomeScreen(onOpen: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase().replace('ё', 'е')
    fun matches(t: Tool): Boolean = q.isEmpty() ||
        (t.name + " " + t.tagline + " " + t.about).lowercase().replace('ё', 'е').contains(q)

    val sections = Catalog.homeOrder.mapIndexed { idx, ids ->
        Cat.values()[idx] to ids.mapNotNull { Catalog.byId(it) }.filter { matches(it) }
    }.filter { it.second.isNotEmpty() }
    val totalFound = sections.sumOf { it.second.size }

    LazyColumn(Modifier.fillMaxSize().background(Bg), contentPadding = PaddingValues(bottom = 36.dp)) {
        item { HomeHeader(query) { query = it } }
        if (sections.isEmpty()) {
            item {
                Text(
                    "Ничего не найдено. Попробуйте другое слово.",
                    color = MutedC, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp)
                )
            }
        }
        sections.forEach { (cat, tools) ->
            item(key = "h_${cat.id}") {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 8.dp)) {
                    Text(cat.section, color = TextC, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
            val rows = tools.chunked(2)
            items(rows.size, key = { "${cat.id}_$it" }) { ri ->
                val row = rows[ri]
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    row.forEach { t ->
                        ToolCell(t, Modifier.weight(1f), onOpen)
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 26.dp)) {
                HorizontalDivider(color = LineC)
                Spacer(Modifier.height(14.dp))
                val note = if (q.isNotEmpty()) "Найдено: $totalFound из ${Catalog.tools.size}" else
                    "Melfor для Android · ${Catalog.tools.size} инструментов работают без интернета"
                Text(note, color = MutedC, fontSize = 12.5.sp, lineHeight = 18.sp)
                Text(
                    "Полная версия для Windows (52 инструмента, включая монтаж видео) — Melfor.exe",
                    color = MutedC.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun HomeHeader(query: String, onQuery: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_logo), null, tint = TextC, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(9.dp))
            Text("Melfor", color = TextC, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp)
        }
        Spacer(Modifier.height(22.dp))
        Text("Инструменты для аудио и PDF на телефоне", color = TextC, fontSize = 27.sp, fontWeight = FontWeight.Bold, lineHeight = 31.sp, letterSpacing = (-0.5).sp)
        Spacer(Modifier.height(8.dp))
        Text("Обрезка и конвертация аудио, PDF, изображения и архивы. Файлы обрабатываются прямо на устройстве.", color = MutedC, fontSize = 14.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier.fillMaxWidth().background(PanelC, RoundedCornerShape(12.dp)).border(1.dp, LineC, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(painterResource(R.drawable.ic_search), null, tint = MutedC, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text("Поиск: PDF, громкость, конвертер…", color = MutedC, fontSize = 14.sp)
                BasicTextField(
                    value = query, onValueChange = onQuery, singleLine = true,
                    textStyle = TextStyle(color = TextC, fontSize = 14.sp),
                    cursorBrush = SolidColor(AccentC), modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    painterResource(R.drawable.ic_close), "Очистить", tint = MutedC,
                    modifier = Modifier.size(18.dp).clickable { onQuery("") }
                )
            }
        }
    }
}

@Composable
private fun ToolCell(t: Tool, modifier: Modifier = Modifier, onOpen: (String) -> Unit) {
    Row(
        modifier.clipClickable { onOpen(t.id) }.padding(vertical = 8.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(Icons.tool(t.id)), null, tint = Color(0xFF9AA1AE), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(t.name, color = SoftC, fontSize = 13.5.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

fun Modifier.clipClickable(onClick: () -> Unit): Modifier =
    this.then(Modifier.background(Color.Transparent, RoundedCornerShape(9.dp)).then(Modifier.clickable(onClick = onClick)))

// ───────────────────────── каркас экрана инструмента ─────────────────────────

@Composable
fun BackButton(onBack: () -> Unit) {
    Row(
        Modifier.padding(8.dp).clipClickable(onBack).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(R.drawable.ic_back), "Назад", tint = TextC, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun ToolScaffold(tool: Tool, onBack: () -> Unit, bottomBar: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.width(2.dp))
            Text(tool.cat.section, color = MutedC, fontSize = 12.5.sp)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Icon(painterResource(Icons.tool(tool.id)), null, tint = AccentC, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text(tool.name, color = TextC, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp, letterSpacing = (-0.4).sp)
            }
            Spacer(Modifier.height(8.dp))
            Text(tool.tagline, color = MutedC, fontSize = 14.5.sp, lineHeight = 20.sp)
            Spacer(Modifier.height(4.dp))
            Text(tool.about, color = MutedC.copy(alpha = 0.82f), fontSize = 12.5.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(16.dp))
            content()
            Spacer(Modifier.height(20.dp))
        }
        if (bottomBar != null) {
            HorizontalDivider(color = LineC)
            Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp)) { bottomBar() }
        }
    }
}

@Composable
fun CardBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().background(PanelC, RoundedCornerShape(16.dp)).border(1.dp, LineC, RoundedCornerShape(16.dp)).padding(16.dp),
        content = content
    )
}

@Composable
fun SectionLabel(text: String) {
    Text(text.uppercase(), color = MutedC, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    Spacer(Modifier.height(10.dp))
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled && !busy, modifier = modifier, shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = TextC, contentColor = Bg, disabledContainerColor = Panel2C, disabledContentColor = MutedC),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), color = Bg, strokeWidth = 2.dp)
            Spacer(Modifier.width(9.dp))
        }
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, enabled = enabled, modifier = modifier, shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, LineC),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = SoftC),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun StatusText(text: String?, error: Boolean = false) {
    if (!text.isNullOrEmpty()) {
        Text(text, color = if (error) BadC else MutedC, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

// ───────────────────────── результат ─────────────────────────

@Composable
fun ResultCard(results: List<OutputFile>, notice: String?, onSave: (OutputFile) -> Unit, onShare: (OutputFile) -> Unit) {
    if (results.isEmpty()) {
        if (!notice.isNullOrEmpty()) StatusText(notice)
        return
    }
    Spacer(Modifier.height(14.dp))
    Column(
        Modifier.fillMaxWidth().background(Color(0xFF15231D), RoundedCornerShape(16.dp)).border(1.dp, Color(0xFF234A3A), RoundedCornerShape(16.dp)).padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_check), null, tint = GoodC, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Готово", color = GoodC, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        if (!notice.isNullOrEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(notice, color = MutedC, fontSize = 12.5.sp, lineHeight = 17.sp)
        }
        results.forEach { out ->
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().background(PanelC, RoundedCornerShape(12.dp)).border(1.dp, LineC, RoundedCornerShape(12.dp)).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(out.name, color = TextC, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(8.dp))
                    Text(Util.fmtSize(out.file.length()), color = MutedC, fontSize = 12.sp)
                }
                if (isAudioName(out.name)) {
                    Spacer(Modifier.height(6.dp))
                    AudioPlayButton(out.file)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Сохранить", modifier = Modifier.weight(1f)) { onSave(out) }
                    SecondaryButton("Поделиться", modifier = Modifier.weight(1f)) { onShare(out) }
                }
            }
        }
    }
}

@Composable
fun AudioPlayButton(file: File) {
    var playing by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(file) {
        onDispose {
            try {
                player?.stop()
            } catch (_: Exception) {
            }
            player?.release()
            player = null
        }
    }
    Row(
        Modifier.clipClickable {
            if (playing) {
                try {
                    player?.stop()
                } catch (_: Exception) {
                }
                player?.release()
                player = null
                playing = false
            } else {
                try {
                    val mp = MediaPlayer()
                    mp.setDataSource(file.absolutePath)
                    mp.prepare()
                    mp.setOnCompletionListener { playing = false }
                    mp.start()
                    player = mp
                    playing = true
                } catch (_: Exception) {
                    playing = false
                }
            }
        }.padding(vertical = 4.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(if (playing) R.drawable.ic_stop_s else R.drawable.ic_play_s), null, tint = AccentC, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (playing) "Остановить" else "Прослушать", color = AccentC, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

// ───────────────────────── выбор файлов и сохранение ─────────────────────────

@Composable
fun rememberFilePicker(
    tool: Tool,
    inputs: MutableList<InputFile>,
    onError: (String?) -> Unit
): () -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val chosen = if (tool.input == InputKind.MULTI) uris else listOf(uris.first())
        scope.launch {
            try {
                val copied = withContext(Dispatchers.IO) {
                    val dir = File(ctx.cacheDir, "inputs/${tool.id}").apply { mkdirs() }
                    chosen.map { Util.copyUriToCache(ctx, it, dir) }
                }
                onError(null)
                if (tool.input == InputKind.MULTI) {
                    val updated = chosen.mapIndexed { i, _ -> copied[i] }
                    inputs.addAll(updated)
                } else {
                    inputs.clear()
                    inputs.addAll(copied)
                }
            } catch (e: Exception) {
                onError(e.message ?: "Не удалось открыть файл.")
            }
        }
    }
    return { launcher.launch(tool.mime.toTypedArray()) }
}

@Composable
fun rememberSaver(onDone: (String) -> Unit): (OutputFile) -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<OutputFile?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val out = pending
        pending = null
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && uri != null && out != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        ctx.contentResolver.openOutputStream(uri)?.use { os -> out.file.inputStream().use { it.copyTo(os, 1 shl 16) } }
                            ?: throw IllegalStateException("Нет доступа к файлу")
                    }
                    onDone("Сохранено: ${out.name}")
                } catch (e: Exception) {
                    onDone("Не удалось сохранить: ${e.message}")
                }
            }
        }
    }
    return { out ->
        pending = out
        try {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = mimeFor(out.name)
                putExtra(Intent.EXTRA_TITLE, out.name)
            }
            launcher.launch(intent)
        } catch (e: Exception) {
            pending = null
            onDone("Не удалось открыть диалог сохранения: ${e.message}")
        }
    }
}

// ───────────────────────── универсальный экран инструмента ─────────────────────────

@Composable
fun GenericToolScreen(tool: Tool, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val inputs = remember { mutableStateListOf<InputFile>() }
    val opts = remember { mutableStateMapOf<String, String>().apply { tool.options.forEach { put(it.key, it.def) } } }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<OutputFile>>(emptyList()) }
    var copying by remember { mutableStateOf(false) }

    val pick = rememberFilePicker(tool, inputs, { msg -> error = msg })
    val save = rememberSaver { notice = it }

    ToolScaffold(tool, onBack, bottomBar = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                StatusText(error, error = true)
                if (error == null && busy) Text("Обработка…", color = MutedC, fontSize = 13.sp)
                if (error == null && !busy && copying) Text("Загрузка файла…", color = MutedC, fontSize = 13.sp)
            }
            Spacer(Modifier.width(12.dp))
            PrimaryButton("Обработать", enabled = inputs.isNotEmpty(), busy = busy) {
                if (busy) return@PrimaryButton
                busy = true
                error = null
                notice = null
                results = emptyList()
                val snapshotInputs = inputs.toList()
                val snapshotOpts = opts.toMap()
                scope.launch {
                    try {
                        val out = withContext(Dispatchers.IO) {
                            val outDir = File(ctx.cacheDir, "outputs/${tool.id}_${System.currentTimeMillis()}").apply { mkdirs() }
                            Engine.run(ctx, tool.id, snapshotInputs, snapshotOpts, outDir)
                        }
                        results = out
                    } catch (e: ToolException) {
                        error = e.message ?: "Не удалось обработать файл."
                    } catch (e: Exception) {
                        error = "Не удалось обработать файл: ${e.message ?: "ошибка"}"
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }) {
        CardBox {
            SectionLabel(if (tool.input == InputKind.MULTI) "Файлы" else "Файл")
            if (inputs.isEmpty()) {
                Row(
                    Modifier.fillMaxWidth().background(Bg, RoundedCornerShape(12.dp)).border(1.dp, LineC, RoundedCornerShape(12.dp)).clipClickable { pick() }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(painterResource(R.drawable.ic_upload), null, tint = MutedC, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(tool.inputLabel, color = TextC, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (tool.input == InputKind.MULTI) "Нажмите, чтобы выбрать файлы (можно несколько)" else "Нажмите, чтобы выбрать файл",
                            color = MutedC, fontSize = 12.5.sp
                        )
                    }
                }
            } else {
                inputs.forEachIndexed { idx, inp ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(inp.name, color = TextC, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Util.fmtSize(inp.file.length()), color = MutedC, fontSize = 12.sp)
                        }
                        Icon(
                            painterResource(R.drawable.ic_close), "Убрать", tint = MutedC,
                            modifier = Modifier.size(20.dp).clipClickable {
                                inputs.removeAt(idx)
                                results = emptyList()
                                notice = null
                            }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                SecondaryButton(if (tool.input == InputKind.MULTI) "+ Добавить файлы" else "Выбрать другой файл") { pick() }
            }
        }

        if (tool.options.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            CardBox {
                SectionLabel("Настройки")
                tool.options.forEach { opt ->
                    OptionField(opt, opts[opt.key] ?: opt.def) { opts[opt.key] = it }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        ResultCard(results, notice, onSave = save, onShare = { shareFile(ctx, it) })
    }
}

@Composable
fun OptionField(opt: Opt, value: String, onChange: (String) -> Unit) {
    when (opt.type) {
        OptType.CHECKBOX -> {
            val checked = value == "true" || value == "1"
            Row(
                Modifier.fillMaxWidth().clipClickable { onChange(if (checked) "false" else "true") }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = checked, onCheckedChange = { onChange(if (it) "true" else "false") },
                    colors = CheckboxDefaults.colors(checkedColor = AccentC, uncheckedColor = MutedC, checkmarkColor = Color.White)
                )
                Text(opt.label, color = SoftC, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
            if (opt.help != null) Text(opt.help, color = MutedC, fontSize = 11.5.sp, lineHeight = 16.sp, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
        }
        OptType.SELECT -> {
            var expanded by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth()) {
                Text(opt.label, color = SoftC, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Box {
                    Row(
                        Modifier.fillMaxWidth().background(Bg, RoundedCornerShape(10.dp)).border(1.dp, LineC, RoundedCornerShape(10.dp))
                            .clipClickable { expanded = true }.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(opt.choices.firstOrNull { it.first == value }?.second ?: value, color = TextC, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("▾", color = MutedC, fontSize = 14.sp)
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, containerColor = PanelC) {
                        opt.choices.forEach { (v, label) ->
                            DropdownMenuItem(
                                text = { Text(label, color = if (v == value) AccentC else TextC, fontSize = 14.sp, fontWeight = if (v == value) FontWeight.SemiBold else FontWeight.Normal) },
                                onClick = { onChange(v); expanded = false }
                            )
                        }
                    }
                }
                if (opt.help != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(opt.help, color = MutedC, fontSize = 11.5.sp, lineHeight = 16.sp)
                }
            }
        }
        else -> {
            val numeric = opt.type == OptType.NUMBER
            OutlinedTextField(
                value = value, onValueChange = onChange, label = { Text(opt.label, fontSize = 13.sp) },
                placeholder = { if (opt.placeholder != null) Text(opt.placeholder, color = MutedC.copy(alpha = 0.6f), fontSize = 14.sp) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text),
                textStyle = TextStyle(color = TextC, fontSize = 15.sp),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentC, unfocusedBorderColor = LineC, focusedLabelColor = AccentC,
                    unfocusedLabelColor = MutedC, cursorColor = AccentC, focusedContainerColor = Bg, unfocusedContainerColor = Bg
                )
            )
            if (opt.help != null) {
                Spacer(Modifier.height(4.dp))
                Text(opt.help, color = MutedC, fontSize = 11.5.sp, lineHeight = 16.sp)
            }
        }
    }
}

// ───────────────────────── запись звука ─────────────────────────

@Composable
fun RecorderScreen(tool: Tool, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val opts = remember { mutableStateMapOf<String, String>().apply { tool.options.forEach { put(it.key, it.def) } } }
    var recording by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableStateOf(0L) }
    var recorded by remember { mutableStateOf<AudioData?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<OutputFile>>(emptyList()) }
    val chunks = remember { mutableListOf<ShortArray>() }
    var recordRef by remember { mutableStateOf<AudioRecord?>(null) }
    var recThreadByUser by remember { mutableStateOf(false) }
    val save = rememberSaver { notice = it }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) error = "Нужно разрешение на микрофон. Разрешите его в настройках приложения."
    }

    fun stopRecording() {
        recording = false
        recThreadByUser = false
        try {
            recordRef?.let {
                if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop()
            }
        } catch (_: Exception) {
        }
    }

    fun startRecording() {
        error = null
        results = emptyList()
        recorded = null
        notice = null
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        try {
            val rate = 44100
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val bufSize = maxOf(minBuf, 8192)
            val rec = AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.MIC)
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
                )
                .setBufferSizeInBytes(bufSize * 2)
                .build()
            chunks.clear()
            recordRef = rec
            rec.startRecording()
            recording = true
            elapsedMs = 0L
            val startedAt = System.currentTimeMillis()
            scope.launch(Dispatchers.IO) {
                val buf = ShortArray(4096)
                try {
                    while (recording && !Thread.currentThread().isInterrupted) {
                        val n = rec.read(buf, 0, buf.size)
                        if (n > 0) chunks.add(buf.copyOf(n))
                    }
                } catch (_: Exception) {
                } finally {
                    try {
                        if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) rec.stop()
                    } catch (_: Exception) {
                    }
                    rec.release()
                    recordRef = null
                }
            }
            scope.launch {
                while (recording) {
                    kotlinx.coroutines.delay(100)
                    if (recording) elapsedMs = System.currentTimeMillis() - startedAt
                }
                // запись остановлена — собираем PCM
                val total = chunks.sumOf { it.size }
                if (total < 1000) {
                    error = "Запись слишком короткая. Попробуйте ещё раз."
                } else {
                    val all = FloatArray(total)
                    var p = 0
                    for (c in chunks) {
                        for (s in c) all[p++] = s / 32768f
                    }
                    recorded = AudioData(arrayOf(all), 44100)
                }
            }
        } catch (e: Exception) {
            recording = false
            error = "Не удалось начать запись: ${e.message ?: "микрофон недоступен"}"
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            recording = false
            try {
                recordRef?.stop()
            } catch (_: Exception) {
            }
            try {
                recordRef?.release()
            } catch (_: Exception) {
            }
        }
    }

    ToolScaffold(tool, onBack, bottomBar = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { StatusText(error, error = true) }
            Spacer(Modifier.width(10.dp))
            if (recording) {
                PrimaryButton("Остановить запись") { stopRecording() }
            } else {
                PrimaryButton("Начать запись", enabled = !busy) { startRecording() }
            }
        }
    }) {
        CardBox {
            SectionLabel("Микрофон")
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(92.dp).background(if (recording) Color(0xFF2B1715) else Panel2C, RoundedCornerShape(50))
                        .border(1.dp, if (recording) BadC.copy(alpha = 0.6f) else LineC, RoundedCornerShape(50)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(R.drawable.ic_mic), null, tint = if (recording) BadC else AccentC, modifier = Modifier.size(40.dp))
                }
                Spacer(Modifier.height(14.dp))
                val mm = (elapsedMs / 1000) / 60
                val ss = (elapsedMs / 1000) % 60
                val cs = (elapsedMs % 1000) / 10
                Text(String.format("%02d:%02d,%02d", mm, ss, cs), color = TextC, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        recording -> "Идёт запись… говорите"
                        recorded != null -> "Запись готова: ${Util.fmtShort(recorded!!.durationSec)}"
                        else -> "Нажмите «Начать запись»"
                    },
                    color = MutedC, fontSize = 13.sp
                )
            }
        }

        if (recorded != null) {
            Spacer(Modifier.height(12.dp))
            CardBox {
                SectionLabel("Настройки сохранения")
                tool.options.forEach { opt ->
                    OptionField(opt, opts[opt.key] ?: opt.def) { opts[opt.key] = it }
                    Spacer(Modifier.height(10.dp))
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { StatusText(error, error = true); if (busy) Text("Сохранение…", color = MutedC, fontSize = 13.sp) }
                    Spacer(Modifier.width(10.dp))
                    PrimaryButton("Сохранить запись", busy = busy, enabled = recorded != null) {
                        val data = recorded ?: return@PrimaryButton
                        busy = true
                        error = null
                        results = emptyList()
                        val snapshot = opts.toMap()
                        scope.launch {
                            try {
                                val out = withContext(Dispatchers.IO) {
                                    val outDir = File(ctx.cacheDir, "outputs/record_${System.currentTimeMillis()}").apply { mkdirs() }
                                    listOf(AudioTools.finishRecording(data, snapshot, outDir, "recording_${System.currentTimeMillis() / 1000}"))
                                }
                                results = out
                            } catch (e: Exception) {
                                error = e.message ?: "Не удалось сохранить запись."
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            }
        }
        ResultCard(results, notice, onSave = save, onShare = { shareFile(ctx, it) })
    }
}

// ───────────────────────── запись видео (камера) ─────────────────────────

@Composable
fun CameraScreen(tool: Tool, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var results by remember { mutableStateOf<List<OutputFile>>(emptyList()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var outFile by remember { mutableStateOf<File?>(null) }
    val save = rememberSaver { notice = it }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { ok ->
        val f = outFile
        if (ok && f != null && f.exists() && f.length() > 0) {
            error = null
            results = listOf(OutputFile(f, "video_${System.currentTimeMillis() / 1000}.mp4"))
        } else {
            if (f != null) f.delete()
            if (!ok) error = "Запись отменена."
        }
    }

    ToolScaffold(tool, onBack, bottomBar = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                StatusText(error, error = true)
                notice?.let { Text(it, color = GoodC, fontSize = 13.sp) }
            }
            Spacer(Modifier.width(10.dp))
            PrimaryButton("Открыть камеру") {
                try {
                    val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
                    val f = File(dir, "capture_${System.currentTimeMillis()}.mp4")
                    if (f.exists()) f.delete()
                    outFile = f
                    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                    launcher.launch(uri)
                } catch (e: Exception) {
                    error = "Камера недоступна: ${e.message ?: "нет приложения камеры"}"
                }
            }
        }
    }) {
        CardBox {
            SectionLabel("Камера")
            Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(92.dp).background(Panel2C, RoundedCornerShape(50)).border(1.dp, LineC, RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_webcam), null, tint = AccentC, modifier = Modifier.size(40.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text("Съёмка на камеру телефона", color = TextC, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Откроется системная камера. Запишите видео и вернитесь в Melfor — ролик появится здесь, его можно сохранить или отправить.",
                    color = MutedC, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center
                )
            }
        }
        ResultCard(results, notice, onSave = save, onShare = { shareFile(ctx, it) })
    }
}

// ───────────────────────── синтез речи (системный TTS) ─────────────────────────

@Composable
fun TtsScreen(tool: Tool, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ready by remember { mutableStateOf(false) }
    var voices by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) } // id to "Name (язык)"
    var voice by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf(1.0f) }
    var format by remember { mutableStateOf("wav") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<OutputFile>>(emptyList()) }
    var pendingUtterance by remember { mutableStateOf<String?>(null) }
    val save = rememberSaver { notice = it }

    DisposableEffect(Unit) {
        val engine = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val t = tts
                if (t != null) {
                    val list = try {
                        t.voices.orEmpty().filter { it.locale.language in listOf("ru", "en") }
                            .map { it.name to "${it.name} (${it.locale.displayLanguage})" }
                            .sortedBy { it.second }
                    } catch (e: Exception) {
                        emptyList()
                    }
                    voices = list
                    val def = list.firstOrNull { it.first.contains("ru", true) } ?: list.firstOrNull()
                    if (def != null) voice = def.first
                    ready = true
                }
            } else {
                error = "Системный синтез речи недоступен на устройстве. Установите Google TTS или другой движок в настройках Android."
            }
        }
        tts = engine
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {}
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {}
        })
        onDispose {
            try {
                engine.stop()
            } catch (_: Exception) {
            }
            engine.shutdown()
            tts = null
        }
    }

    fun generate() {
        val t = tts
        val v = voice
        if (t == null || !ready) {
            error = "Движок речи ещё не готов."
            return
        }
        if (text.isBlank()) {
            error = "Введите текст для озвучивания."
            return
        }
        busy = true
        error = null
        notice = null
        results = emptyList()
        val dir = File(ctx.cacheDir, "outputs/tts_${System.currentTimeMillis()}").apply { mkdirs() }
        val wav = File(dir, "speech_raw.wav")
        val id = "melfor_${System.currentTimeMillis()}"
        val listener = object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                scope.launch(Dispatchers.Main) {
                    busy = false
                    error = "Не удалось синтезировать речь."
                }
            }
            override fun onDone(utteranceId: String?) {
                if (utteranceId != id) return
                scope.launch {
                    try {
                        val out = withContext(Dispatchers.IO) {
                            val target = if (format == "m4a") {
                                val data = AudioEngine.decode(ctx, wav)
                                val o = File(dir, "speech.m4a")
                                AudioEngine.writeM4a(o, data, 192000)
                                wav.delete()
                                o
                            } else {
                                File(dir, "speech.wav").also { wav.renameTo(it) }
                            }
                            listOf(OutputFile(target, target.name))
                        }
                        results = out
                    } catch (e: Exception) {
                        error = "Не удалось сохранить озвучку: ${e.message}"
                    } finally {
                        busy = false
                    }
                }
            }
        }
        t.setOnUtteranceProgressListener(listener)
        try {
            if (v.isNotEmpty()) t.voice = t.voices.firstOrNull { it.name == v } ?: t.defaultVoice
            t.setSpeechRate(rate.coerceIn(0.5f, 2f))
            val res = t.synthesizeToFile(text, Bundle(), wav, id)
            if (res != TextToSpeech.SUCCESS) {
                busy = false
                error = "Синтез не запустился (код $res)."
            }
        } catch (e: Exception) {
            busy = false
            error = "Ошибка синтеза: ${e.message}"
        }
    }

    // при смене параметров возвращаем стандартный listener
    LaunchedEffect(Unit) {
        pendingUtterance = null
    }

    ToolScaffold(tool, onBack, bottomBar = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (error != null) StatusText(error, error = true) else if (busy) Text("Синтез речи…", color = MutedC, fontSize = 13.sp)
            }
            Spacer(Modifier.width(10.dp))
            PrimaryButton("Озвучить", enabled = ready && text.isNotBlank(), busy = busy) { generate() }
        }
    }) {
        CardBox {
            SectionLabel("Текст")
            OutlinedTextField(
                value = text, onValueChange = { if (it.length <= 4000) text = it },
                placeholder = { Text("Введите текст для озвучивания…", color = MutedC.copy(alpha = 0.6f)) },
                modifier = Modifier.fillMaxWidth().height(160.dp), textStyle = TextStyle(color = TextC, fontSize = 15.sp, lineHeight = 21.sp),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AccentC, unfocusedBorderColor = LineC, cursorColor = AccentC,
                    focusedContainerColor = Bg, unfocusedContainerColor = Bg
                )
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${text.length} / 4000", color = MutedC, fontSize = 12.sp)
                Text(if (ready) "Голоса: ${voices.size}" else if (error != null) "Движок недоступен" else "Загрузка голосов…", color = MutedC, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        CardBox {
            SectionLabel("Голос и формат")
            if (voices.isNotEmpty()) {
                var expanded by remember { mutableStateOf(false) }
                Text("Голос", color = SoftC, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Box {
                    Row(
                        Modifier.fillMaxWidth().background(Bg, RoundedCornerShape(10.dp)).border(1.dp, LineC, RoundedCornerShape(10.dp))
                            .clipClickable { expanded = true }.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(voices.firstOrNull { it.first == voice }?.second ?: "Системный голос", color = TextC, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("▾", color = MutedC, fontSize = 14.sp)
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, containerColor = PanelC) {
                        voices.forEach { (v, label) ->
                            DropdownMenuItem(
                                text = { Text(label, color = if (v == voice) AccentC else TextC, fontSize = 14.sp) },
                                onClick = { voice = v; expanded = false }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            Text("Скорость речи: ${String.format("%.2f", rate)}×", color = SoftC, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Slider(
                value = rate, onValueChange = { rate = it }, valueRange = 0.5f..2f, steps = 14,
                colors = SliderDefaults.colors(thumbColor = AccentC, activeTrackColor = AccentC, inactiveTrackColor = Panel2C)
            )
            Text("Формат", color = SoftC, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("wav" to "WAV", "m4a" to "M4A (AAC)").forEach { (v, label) ->
                    val on = format == v
                    Box(
                        Modifier.background(if (on) AccentC.copy(alpha = 0.18f) else Bg, RoundedCornerShape(10.dp))
                            .border(1.dp, if (on) AccentC else LineC, RoundedCornerShape(10.dp))
                            .clipClickable { format = v }.padding(horizontal = 16.dp, vertical = 9.dp)
                    ) { Text(label, color = if (on) AccentC else SoftC, fontSize = 13.5.sp, fontWeight = FontWeight.Medium) }
                }
            }
        }
        ResultCard(results, notice, onSave = save, onShare = { shareFile(ctx, it) })
    }
}
