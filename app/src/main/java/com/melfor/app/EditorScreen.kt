package com.melfor.app

import android.content.Context
import android.media.MediaPlayer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melfor.app.audio.AudioData
import com.melfor.app.audio.AudioEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private val WaveColor = Color(0xFF34E5B4)

private class Peaks(val min: FloatArray, val max: FloatArray)

private fun computePeaks(data: AudioData, buckets: Int = 1600): Peaks {
    val n = buckets.coerceAtMost(max(1, data.frames))
    val mins = FloatArray(n) { 0f }
    val maxs = FloatArray(n) { 0f }
    val frames = data.frames
    if (frames == 0) return Peaks(mins, maxs)
    val per = frames.toDouble() / n
    for (b in 0 until n) {
        val a = (b * per).toInt().coerceIn(0, frames - 1)
        val e = ((b + 1) * per).toInt().coerceIn(a + 1, frames)
        var lo = 0f
        var hi = 0f
        val step = max(1, (e - a) / 120)
        for (i in a until e step step) {
            for (c in 0 until data.channelCount) {
                val v = data.channels[c][i]
                if (v < lo) lo = v
                if (v > hi) hi = v
            }
        }
        mins[b] = lo
        maxs[b] = hi
    }
    return Peaks(mins, maxs)
}

@Composable
fun WaveformView(data: AudioData, selStart: Double?, selEnd: Double?, onSelect: (Double, Double) -> Unit, modifier: Modifier = Modifier) {
    val peaks = remember(data) { computePeaks(data) }
    val dur = data.durationSec.coerceAtLeast(0.001)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(180.dp)
            .background(Color(0xFF0C1420), RoundedCornerShape(14.dp))
            .border(1.dp, LineC, RoundedCornerShape(14.dp))
            .pointerInput(data) {
                var anchor = 0f
                detectDragGestures(
                    onDragStart = { off ->
                        anchor = (off.x / size.width).coerceIn(0f, 1f)
                        onSelect((anchor * dur).toDouble(), (anchor * dur).toDouble())
                    },
                    onDrag = { change, _ ->
                        val t = (change.position.x / size.width).coerceIn(0f, 1f)
                        onSelect((min(anchor, t) * dur).toDouble(), (max(anchor, t) * dur).toDouble())
                    }
                )
            }
    ) {
        val w = size.width
        val h = size.height
        val mid = h / 2f
        // центральная линия
        drawLine(Color(0xFF1C2A3A), Offset(0f, mid), Offset(w, mid), strokeWidth = 1f)
        val x0 = if (selStart != null && selEnd != null) (selStart / dur).toFloat() * w else null
        val x1 = if (selStart != null && selEnd != null) (selEnd / dur).toFloat() * w else null
        if (x0 != null && x1 != null) {
            drawRect(Color(0x2E5B8CFF), topLeft = Offset(x0.coerceIn(0f, w), 0f), size = Size((x1 - x0).coerceIn(0f, w), h))
        }
        val n = peaks.min.size
        val cols = w.toInt().coerceAtLeast(1)
        for (x in 0 until cols) {
            val b = ((x.toFloat() / cols) * n).toInt().coerceIn(0, n - 1)
            val lo = peaks.min[b]
            val hi = peaks.max[b]
            val inside = x0 == null || x1 == null || (x >= x0 && x <= x1)
            val color = if (inside) WaveColor else WaveColor.copy(alpha = 0.28f)
            val top = mid - hi.coerceIn(-1f, 1f) * (h / 2f - 6f)
            val bottom = mid - lo.coerceIn(-1f, 1f) * (h / 2f - 6f)
            drawLine(color, Offset(x.toFloat(), top), Offset(x.toFloat(), max(bottom, top + 0.8f)), strokeWidth = 1.15f)
        }
        if (x0 != null && x1 != null) {
            for (xh in listOf(x0.coerceIn(0f, w), x1.coerceIn(0f, w))) {
                drawLine(AccentC, Offset(xh, 0f), Offset(xh, h), strokeWidth = 2.2f)
                drawCircle(PanelC, radius = 9f, center = Offset(xh, mid))
                drawCircle(AccentC, radius = 9f, center = Offset(xh, mid), style = Stroke(width = 2.4f))
                drawLine(AccentC.copy(alpha = 0.9f), Offset(xh - 3.5f, mid), Offset(xh + 3.5f, mid), strokeWidth = 1.6f, cap = StrokeCap.Round)
            }
        }
    }
}

private fun stopPlayer(p: MediaPlayer?) {
    try {
        p?.stop()
    } catch (_: Exception) {
    }
    try {
        p?.release()
    } catch (_: Exception) {
    }
}

@Composable
fun AudioEditorScreen(tool: Tool, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<AudioData?>(null) }
    var sourceName by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var selStart by remember { mutableStateOf<Double?>(null) }
    var selEnd by remember { mutableStateOf<Double?>(null) }
    val undo = remember { mutableStateListOf<Pair<AudioData, String>>() }
    var format by remember { mutableStateOf("m4a") }
    var bitrate by remember { mutableStateOf("192") }
    var busy by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<OutputFile>>(emptyList()) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    val save = rememberSaver { notice = it }

    fun stopPlayback() {
        stopPlayer(player)
        player = null
        playing = false
    }

    DisposableEffect(Unit) {
        onDispose { stopPlayer(player) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val uri = uris.firstOrNull() ?: return@rememberLauncherForActivityResult
        loading = true
        error = null
        notice = null
        results = emptyList()
        stopPlayback()
        scope.launch {
            try {
                val pair = withContext(Dispatchers.IO) {
                    val dir = File(ctx.cacheDir, "inputs/editor").apply { mkdirs() }
                    val inp = Util.copyUriToCache(ctx, uri, dir)
                    val d = AudioEngine.decode(ctx, inp.file)
                    d to inp.name
                }
                data = pair.first
                sourceName = pair.second
                undo.clear()
                selStart = null
                selEnd = null
            } catch (e: Exception) {
                error = e.message ?: "Не удалось открыть аудиофайл."
            } finally {
                loading = false
            }
        }
    }

    fun pushUndo(label: String) {
        val d = data ?: return
        undo.add(d to label)
        if (undo.size > 10) undo.removeAt(0)
    }

    fun replace(newData: AudioData, label: String, keepSelection: Boolean = false) {
        pushUndo(label)
        data = newData
        results = emptyList()
        notice = null
        error = null
        if (!keepSelection) {
            selStart = null
            selEnd = null
        }
        stopPlayback()
    }

    fun selectionRange(): Pair<Double, Double>? {
        val d = data ?: return null
        val a = selStart
        val b = selEnd
        if (a == null || b == null || abs(b - a) < 0.03) return null
        return a.coerceIn(0.0, d.durationSec) to b.coerceIn(a.coerceIn(0.0, d.durationSec), d.durationSec)
    }

    fun togglePlay() {
        val d = data ?: return
        if (playing) {
            stopPlayback()
            return
        }
        stopPlayback()
        scope.launch {
            try {
                val f = withContext(Dispatchers.IO) {
                    val pf = File(ctx.cacheDir, "editor_preview.wav")
                    AudioEngine.writeWav(pf, d)
                    pf
                }
                val mp = MediaPlayer()
                mp.setDataSource(f.absolutePath)
                mp.prepare()
                mp.setOnCompletionListener {
                    playing = false
                    stopPlayer(player)
                    player = null
                }
                mp.start()
                player = mp
                playing = true
            } catch (e: Exception) {
                error = "Не удалось воспроизвести: ${e.message}"
            }
        }
    }

    BackHandler {
        stopPlayback()
        onBack()
    }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding()) {
        // верхняя панель
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 14.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BackButton {
                stopPlayback()
                onBack()
            }
            Spacer(Modifier.width(2.dp))
            Icon(painterResource(R.drawable.ic_studio), null, tint = AccentC, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Аудиоредактор", color = TextC, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (undo.isNotEmpty()) {
                Text(
                    "Отменить", color = AccentC, fontSize = 13.5.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clipClickable {
                        if (undo.isNotEmpty()) {
                            val prev = undo.removeAt(undo.size - 1)
                            stopPlayback()
                            data = prev.first
                            selStart = null
                            selEnd = null
                            results = emptyList()
                            notice = "Отменено: ${prev.second}"
                            error = null
                        }
                    }.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
            if (data != null) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    painterResource(R.drawable.ic_close), "Закрыть файл", tint = MutedC,
                    modifier = Modifier.size(20.dp).clipClickable {
                        stopPlayback()
                        data = null
                        undo.clear()
                        results = emptyList()
                        selStart = null
                        selEnd = null
                        notice = null
                        error = null
                    }.padding(4.dp)
                )
            }
        }

        if (data == null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(top = 10.dp, bottom = 28.dp)) {
                Text("Аудиоредактор", color = TextC, fontSize = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
                Spacer(Modifier.height(8.dp))
                Text(tool.tagline, color = MutedC, fontSize = 14.5.sp)
                Spacer(Modifier.height(4.dp))
                Text(tool.about, color = MutedC.copy(alpha = 0.82f), fontSize = 12.5.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(18.dp))
                CardBox {
                    Row(
                        Modifier.fillMaxWidth().background(Bg, RoundedCornerShape(12.dp)).border(1.dp, LineC, RoundedCornerShape(12.dp))
                            .clipClickable { picker.launch(arrayOf("audio/*", "video/*")) }.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(painterResource(R.drawable.ic_upload), null, tint = AccentC, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(if (loading) "Открываем…" else "Выберите аудио или видео", color = TextC, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("MP3, WAV, M4A, OGG, FLAC, MP4 и другие форматы", color = MutedC, fontSize = 12.5.sp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("В редакторе: волна, выделение перетаскиванием, «Обрезать» и «Вырезать», громкость, плавные края, реверс, отмена шагов, экспорт в M4A или WAV.", color = MutedC, fontSize = 12.5.sp, lineHeight = 18.sp)
                }
                StatusText(error, error = true)
            }
        } else {
            val d = data!!
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 20.dp)) {
                // информация о треке + воспроизведение
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(sourceName, color = TextC, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${Util.fmtClock(d.durationSec)} · ${if (d.channelCount == 2) "стерео" else "моно"} · ${d.sampleRate} Гц",
                            color = MutedC, fontSize = 12.sp
                        )
                    }
                    SecondaryButton(if (playing) "Стоп" else "Слушать") { togglePlay() }
                }
                Spacer(Modifier.height(12.dp))

                // волна
                WaveformView(d, selStart, selEnd, onSelect = { a, b -> selStart = a; selEnd = b })
                Spacer(Modifier.height(6.dp))
                val range = selectionRange()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (range != null) "Выделено: ${Util.fmtClock(range.first)} – ${Util.fmtClock(range.second)} (${Util.fmtShort(range.second - range.first)})"
                        else "Проведите пальцем по волне, чтобы выделить фрагмент",
                        color = if (range != null) AccentC else MutedC, fontSize = 12.5.sp, modifier = Modifier.weight(1f)
                    )
                    if (d.durationSec > 0.2) {
                        Text("Ручной ввод", color = MutedC, fontSize = 12.sp, modifier = Modifier.clipClickable {
                            selStart = 0.0
                            selEnd = d.durationSec
                        }.padding(6.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))

                // кнопки выделения
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton("Обрезать", modifier = Modifier.weight(1f), enabled = range != null) {
                        val r = selectionRange()
                        if (r != null) {
                            try {
                                replace(AudioEngine.slice(d, r.first, r.second), "Обрезать")
                                notice = "Оставлен фрагмент ${Util.fmtClock(r.first)} – ${Util.fmtClock(r.second)}"
                            } catch (e: Exception) {
                                error = e.message
                            }
                        }
                    }
                    SecondaryButton("Вырезать", modifier = Modifier.weight(1f), enabled = range != null) {
                        val r = selectionRange()
                        if (r != null) {
                            try {
                                replace(AudioEngine.removeRange(d, r.first, r.second), "Вырезать")
                                notice = "Вырезан фрагмент ${Util.fmtClock(r.first)} – ${Util.fmtClock(r.second)}"
                            } catch (e: Exception) {
                                error = e.message
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Выделить всё") { selStart = 0.0; selEnd = d.durationSec }
                    SecondaryButton("Снять выделение") { selStart = null; selEnd = null }
                }

                StatusText(error, error = true)

                Spacer(Modifier.height(14.dp))
                CardBox {
                    SectionLabel("Эффекты для всего трека")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton("Громче", modifier = Modifier.weight(1f)) {
                            try {
                                replace(AudioEngine.gain(d, 1.15), "Громче")
                                notice = "Громкость +15%"
                            } catch (e: Exception) {
                                error = e.message
                            }
                        }
                        SecondaryButton("Тише", modifier = Modifier.weight(1f)) {
                            try {
                                replace(AudioEngine.gain(d, 0.85), "Тише")
                                notice = "Громкость −15%"
                            } catch (e: Exception) {
                                error = e.message
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton("Плавные края", modifier = Modifier.weight(1f)) {
                            try {
                                replace(AudioEngine.fade(d, 0.6, 0.9), "Плавные края")
                                notice = "Добавлены плавное начало и затухание"
                            } catch (e: Exception) {
                                error = e.message
                            }
                        }
                        SecondaryButton("Реверс", modifier = Modifier.weight(1f)) {
                            try {
                                replace(AudioEngine.reverse(d), "Реверс")
                                notice = "Трек развёрнут"
                            } catch (e: Exception) {
                                error = e.message
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Подсказка: «Плавные края» добавляют 0,6 с нарастания и 0,9 с затухания; шаги можно отменять кнопкой «Отменить» сверху.", color = MutedC, fontSize = 12.sp, lineHeight = 17.sp)
                }

                Spacer(Modifier.height(12.dp))
                CardBox {
                    SectionLabel("Экспорт")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("m4a" to "M4A (AAC)", "wav" to "WAV").forEach { (v, label) ->
                            val on = format == v
                            Box(
                                Modifier.background(if (on) AccentC.copy(alpha = 0.18f) else Bg, RoundedCornerShape(10.dp))
                                    .border(1.dp, if (on) AccentC else LineC, RoundedCornerShape(10.dp))
                                    .clipClickable { format = v }.padding(horizontal = 16.dp, vertical = 9.dp)
                            ) { Text(label, color = if (on) AccentC else SoftC, fontSize = 13.5.sp, fontWeight = FontWeight.Medium) }
                        }
                    }
                    if (format == "m4a") {
                        Spacer(Modifier.height(10.dp))
                        Text("Битрейт", color = SoftC, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("128", "192", "256", "320").forEach { v ->
                                val on = bitrate == v
                                Box(
                                    Modifier.background(if (on) AccentC.copy(alpha = 0.18f) else Bg, RoundedCornerShape(10.dp))
                                        .border(1.dp, if (on) AccentC else LineC, RoundedCornerShape(10.dp))
                                        .clipClickable { bitrate = v }.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) { Text("$v кбит/с", color = if (on) AccentC else SoftC, fontSize = 12.5.sp) }
                            }
                        }
                    }
                }

                ResultCard(results, notice, onSave = save, onShare = { shareFile(ctx, it) })
            }

            // нижняя панель сохранения
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (busy) Text("Сохранение…", color = MutedC, fontSize = 13.sp)
                    else Text("Итог: ${Util.fmtClock(d.durationSec)} · ${if (d.channelCount == 2) "стерео" else "моно"}", color = MutedC, fontSize = 12.5.sp)
                }
                Spacer(Modifier.width(12.dp))
                PrimaryButton("Сохранить", busy = busy, enabled = data != null) {
                    val src = data ?: return@PrimaryButton
                    busy = true
                    error = null
                    results = emptyList()
                    stopPlayback()
                    val fmt = format
                    val br = bitrate
                    val base = Util.stem(sourceName.ifEmpty { "audio" }) + "_edit"
                    scope.launch {
                        try {
                            val out = withContext(Dispatchers.IO) {
                                val outDir = File(ctx.cacheDir, "outputs/editor_${System.currentTimeMillis()}").apply { mkdirs() }
                                val f = Util.uniqueFile(outDir, "$base.$fmt")
                                AudioEngine.encode(src, fmt, br.toIntOrNull() ?: 192, f)
                                listOf(OutputFile(f, f.name))
                            }
                            results = out
                        } catch (e: Exception) {
                            error = e.message ?: "Не удалось сохранить файл."
                        } finally {
                            busy = false
                        }
                    }
                }
            }
        }
    }
}
