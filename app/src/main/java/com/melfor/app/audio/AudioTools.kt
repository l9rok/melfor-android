package com.melfor.app.audio

import android.content.Context
import com.melfor.app.InputFile
import com.melfor.app.OutputFile
import com.melfor.app.ToolException
import com.melfor.app.Util
import java.io.File

/** Обработчики аудио-инструментов. Все функции синхронные — вызывать в IO-потоке. */
object AudioTools {

    private val EQ_PRESETS: Map<String, DoubleArray> = mapOf(
        "bass" to doubleArrayOf(6.0, 4.0, 1.0, 0.0, -1.0, -2.0),
        "voice" to doubleArrayOf(-2.0, -1.0, 0.0, 4.0, 3.0, 1.0),
        "bright" to doubleArrayOf(-1.0, 0.0, 1.0, 3.0, 5.0, 6.0),
        "rock" to doubleArrayOf(5.0, 3.0, -1.0, 0.0, 2.0, 4.0),
        "pop" to doubleArrayOf(-1.0, 2.0, 4.0, 2.0, 1.0, -1.0),
        "jazz" to doubleArrayOf(3.0, 2.0, 0.0, 1.0, 2.0, 3.0),
        "classical" to doubleArrayOf(4.0, 2.0, 0.0, 0.0, 2.0, 4.0),
        "club" to doubleArrayOf(5.0, 3.0, 1.0, 0.0, 2.0, 3.0)
    )

    private fun str(opts: Map<String, String>, key: String, def: String = ""): String = opts[key]?.trim() ?: def
    private fun num(opts: Map<String, String>, key: String, def: Double, lo: Double? = null, hi: Double? = null): Double {
        val v = (opts[key] ?: "").replace(',', '.').toDoubleOrNull() ?: def
        var r = v
        if (lo != null) r = maxOf(lo, r)
        if (hi != null) r = minOf(hi, r)
        return r
    }

    private fun bool(opts: Map<String, String>, key: String): Boolean = (opts[key] ?: "").lowercase() in listOf("true", "1", "on", "yes")

    private fun fmt(opts: Map<String, String>): String = str(opts, "format", "m4a").lowercase().let { if (it == "wav") "wav" else "m4a" }
    private fun bitrate(opts: Map<String, String>): Int = num(opts, "bitrate", 192.0, 64.0, 320.0).toInt()

    private fun single(inputs: List<InputFile>): InputFile =
        inputs.firstOrNull() ?: throw ToolException("Выберите аудиофайл.")

    fun run(toolId: String, ctx: Context, inputs: List<InputFile>, opts: Map<String, String>, outDir: File): List<OutputFile> {
        return when (toolId) {
            "audio.trim" -> trim(ctx, single(inputs), opts, outDir)
            "audio.volume" -> volume(ctx, single(inputs), opts, outDir)
            "audio.speed" -> speed(ctx, single(inputs), opts, outDir)
            "audio.pitch" -> pitch(ctx, single(inputs), opts, outDir)
            "audio.eq" -> eq(ctx, single(inputs), opts, outDir)
            "audio.reverse" -> reverse(ctx, single(inputs), opts, outDir)
            "audio.join" -> join(ctx, inputs, opts, outDir)
            "audio.convert" -> convert(ctx, inputs, opts, outDir)
            else -> throw ToolException("Аудио-инструмент «$toolId» недоступен.")
        }
    }

    private fun save(data: AudioData, opts: Map<String, String>, outDir: File, name: String): OutputFile {
        val f = fmt(opts)
        val out = Util.uniqueFile(outDir, "$name.$f")
        AudioEngine.encode(data, f, bitrate(opts), out)
        return OutputFile(out, out.name)
    }

    private fun trim(ctx: Context, input: InputFile, opts: Map<String, String>, outDir: File): List<OutputFile> {
        val data = AudioEngine.decode(ctx, input.file)
        val dur = data.durationSec
        val start = (Util.parseTime(opts["start"], 0.0) ?: 0.0).coerceIn(0.0, dur)
        var end = Util.parseTime(opts["end"], null) ?: dur
        end = end.coerceAtMost(dur)
        if (end - start < 0.05) throw ToolException("Конец должен быть больше начала (и в пределах длительности).")
        var res = AudioEngine.slice(data, start, end)
        res = AudioEngine.fade(res, num(opts, "fade_in", 0.0, 0.0, 60.0), num(opts, "fade_out", 0.0, 0.0, 60.0))
        return listOf(save(res, opts, outDir, Util.stem(input.name) + "_trim"))
    }

    private fun volume(ctx: Context, input: InputFile, opts: Map<String, String>, outDir: File): List<OutputFile> {
        val data = AudioEngine.decode(ctx, input.file)
        val vol = num(opts, "volume", 100.0, 0.0, 500.0)
        if (vol <= 0.0) throw ToolException("Громкость должна быть больше нуля.")
        return listOf(save(AudioEngine.gain(data, vol / 100.0), opts, outDir, Util.stem(input.name) + "_volume"))
    }

    private fun speed(ctx: Context, input: InputFile, opts: Map<String, String>, outDir: File): List<OutputFile> {
        val data = AudioEngine.decode(ctx, input.file)
        val s = num(opts, "speed", 1.0, 0.25, 4.0)
        return listOf(save(AudioEngine.speedChange(data, s), opts, outDir, Util.stem(input.name) + "_speed"))
    }

    private fun pitch(ctx: Context, input: InputFile, opts: Map<String, String>, outDir: File): List<OutputFile> {
        val data = AudioEngine.decode(ctx, input.file)
        val st = num(opts, "semitones", 0.0, -12.0, 12.0)
        if (kotlin.math.abs(st) < 0.01) throw ToolException("Укажите смещение тона: например, +2 или −2 полутона.")
        return listOf(save(AudioEngine.pitchShift(data, st), opts, outDir, Util.stem(input.name) + "_pitch"))
    }

    private fun eq(ctx: Context, input: InputFile, opts: Map<String, String>, outDir: File): List<OutputFile> {
        val data = AudioEngine.decode(ctx, input.file)
        val preset = str(opts, "preset", "custom")
        val gains = if (preset != "custom" && EQ_PRESETS.containsKey(preset)) EQ_PRESETS[preset]!!
        else doubleArrayOf(
            num(opts, "b60", 0.0, -12.0, 12.0), num(opts, "b170", 0.0, -12.0, 12.0), num(opts, "b350", 0.0, -12.0, 12.0),
            num(opts, "b1000", 0.0, -12.0, 12.0), num(opts, "b3500", 0.0, -12.0, 12.0), num(opts, "b10000", 0.0, -12.0, 12.0)
        )
        return listOf(save(AudioEngine.equalize(data, gains), opts, outDir, Util.stem(input.name) + "_eq"))
    }

    private fun reverse(ctx: Context, input: InputFile, opts: Map<String, String>, outDir: File): List<OutputFile> {
        val data = AudioEngine.decode(ctx, input.file)
        return listOf(save(AudioEngine.reverse(data), opts, outDir, Util.stem(input.name) + "_reversed"))
    }

    private fun join(ctx: Context, inputs: List<InputFile>, opts: Map<String, String>, outDir: File): List<OutputFile> {
        if (inputs.isEmpty()) throw ToolException("Добавьте аудиофайлы для объединения.")
        val clips = inputs.map { AudioEngine.decode(ctx, it.file) }
        val joined = AudioEngine.join(clips, num(opts, "crossfade", 0.0, 0.0, 30.0))
        return listOf(save(joined, opts, outDir, Util.stem(inputs[0].name) + "_joined"))
    }

    private fun convert(ctx: Context, inputs: List<InputFile>, opts: Map<String, String>, outDir: File): List<OutputFile> {
        if (inputs.isEmpty()) throw ToolException("Выберите аудио- или видеофайлы.")
        val outs = ArrayList<OutputFile>()
        for (input in inputs) {
            var data = AudioEngine.decode(ctx, input.file)
            if (str(opts, "channels", "keep") == "mono") data = AudioEngine.toMono(data)
            data = AudioEngine.fade(data, num(opts, "fade_in", 0.0, 0.0, 60.0), num(opts, "fade_out", 0.0, 0.0, 60.0))
            if (bool(opts, "reverse")) data = AudioEngine.reverse(data)
            outs.add(save(data, opts, outDir, Util.stem(input.name)))
        }
        return outs
    }

    /** Финализация записи с микрофона: удаление тишины (по желанию) и сохранение. */
    fun finishRecording(raw: AudioData, opts: Map<String, String>, outDir: File, baseName: String): OutputFile {
        var data = raw
        if (bool(opts, "trim_silence")) data = AudioEngine.trimSilence(data)
        return save(data, opts, outDir, baseName)
    }
}
