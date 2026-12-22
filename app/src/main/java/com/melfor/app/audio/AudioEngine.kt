package com.melfor.app.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.melfor.app.ToolException
import java.io.BufferedOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Аудиоданные в памяти: по массиву float на канал, значения в диапазоне −1..1. */
class AudioData(val channels: Array<FloatArray>, val sampleRate: Int) {
    val channelCount: Int get() = channels.size
    val frames: Int get() = channels[0].size
    val durationSec: Double get() = frames.toDouble() / sampleRate
}

private class FloatBuf(cap: Int) {
    var a = FloatArray(cap)
    var n = 0
    fun add(v: Float) {
        if (n == a.size) a = a.copyOf(n * 2)
        a[n++] = v
    }
    fun toArray(): FloatArray = a.copyOf(n)
}

object AudioEngine {

    // ───────────────────────── декодирование ─────────────────────────

    fun decode(ctx: Context, file: File): AudioData {
        if (file.name.lowercase().endsWith(".wav")) {
            try {
                readWav(file)?.let { return it }
            } catch (_: Exception) {
            }
        }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) throw ToolException("В файле нет аудиодорожки.")
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()
            val builders = arrayOf(FloatBuf(1 shl 16), FloatBuf(1 shl 16))
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var chCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
            var inputDone = false
            var outputDone = false
            val info = MediaCodec.BufferInfo()
            var guard = 0
            try {
                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10000)
                        if (inIdx >= 0) {
                            val buf = codec.getInputBuffer(inIdx)!!
                            val size = extractor.readSampleData(buf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime.coerceAtLeast(0), 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outIdx = codec.dequeueOutputBuffer(info, 10000)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val of = codec.outputFormat
                            if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) chCount = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                            if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) pcmEncoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        outIdx >= 0 -> {
                            if (info.size > 0) {
                                val buf = codec.getOutputBuffer(outIdx)!!
                                buf.order(ByteOrder.LITTLE_ENDIAN)
                                buf.position(info.offset)
                                buf.limit(info.offset + info.size)
                                val bytesPer = if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
                                val frames = info.size / (bytesPer * chCount)
                                if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                                    val fb = buf.asFloatBuffer()
                                    for (i in 0 until frames) for (c in 0 until chCount) builders[c].add(fb.get())
                                } else {
                                    for (i in 0 until frames) for (c in 0 until chCount) builders[c].add(buf.short / 32768f)
                                }
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                        }
                    }
                    if (++guard > 8_000_000) break
                }
            } finally {
                try {
                    codec.stop()
                } catch (_: Exception) {
                }
                codec.release()
            }
            if (builders[0].n == 0) throw ToolException("Не удалось декодировать аудио из «${file.name}».")
            val ch = if (chCount == 2 && builders[1].n > 0) 2 else 1
            return AudioData(Array(ch) { builders[it].toArray() }, sampleRate.coerceAtLeast(8000))
        } catch (e: ToolException) {
            throw e
        } catch (e: Exception) {
            throw ToolException("Не удалось прочитать аудио «${file.name}»: ${e.message ?: "формат не поддерживается"}")
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    // ───────────────────────── WAV ─────────────────────────

    private fun readWav(file: File): AudioData? {
        RandomAccessFile(file, "r").use { raf ->
            val bytes = ByteArray(min(raf.length(), 64L * 1024 * 1024).toInt().coerceAtLeast(12))
            // читаем только заголовки чанков, данные — отдельно
            raf.seek(0)
            val head = ByteArray(12)
            raf.readFully(head)
            if (String(head, 0, 4, Charsets.US_ASCII) != "RIFF" || String(head, 8, 4, Charsets.US_ASCII) != "WAVE") return null
            var fmtFormat = 1
            var ch = 2
            var sr = 44100
            var bits = 16
            var dataOffset = -1L
            var dataSize = 0L
            val b8 = ByteArray(8)
            while (raf.filePointer + 8 <= raf.length()) {
                raf.readFully(b8)
                val id = String(b8, 0, 4, Charsets.US_ASCII)
                val size = leInt(b8, 4).toLong() and 0xffffffffL
                val next = raf.filePointer + size + (size and 1L)
                when (id) {
                    "fmt " -> {
                        val f = ByteArray(min(size, 64L).toInt())
                        raf.readFully(f)
                        fmtFormat = leShort(f, 0).toInt() and 0xffff
                        ch = (leShort(f, 2).toInt() and 0xffff).coerceIn(1, 2)
                        sr = leInt(f, 4)
                        bits = leShort(f, 14).toInt() and 0xffff
                    }
                    "data" -> {
                        dataOffset = raf.filePointer
                        dataSize = min(size, raf.length() - dataOffset)
                        break
                    }
                }
                if (next <= raf.filePointer - 8 || next > raf.length()) break
                raf.seek(next)
            }
            if (dataOffset < 0 || dataSize <= 0) return null
            val bytesPer = bits / 8
            if (bytesPer <= 0 || (fmtFormat != 1 && fmtFormat != 3)) return null
            if (fmtFormat == 1 && bits !in listOf(8, 16, 24, 32)) return null
            if (fmtFormat == 3 && bits != 32) return null
            val frameBytes = bytesPer * ch
            val frames = (dataSize / frameBytes).toInt()
            val raw = ByteArray((frames * frameBytes).coerceAtMost(Int.MAX_VALUE - 8))
            raf.seek(dataOffset)
            raf.readFully(raw, 0, min(raw.size, (frames * frameBytes)))
            val out = Array(ch) { FloatArray(frames) }
            var p = 0
            for (i in 0 until frames) {
                for (c in 0 until ch) {
                    val v: Float = when {
                        fmtFormat == 3 -> leInt(raw, p).toFloat() / 2147483648f
                        bits == 16 -> leShort(raw, p).toFloat() / 32768f
                        bits == 24 -> {
                            val v24 = (raw[p].toInt() and 0xff) or ((raw[p + 1].toInt() and 0xff) shl 8) or (raw[p + 2].toInt() shl 16)
                            v24.toFloat() / 8388608f
                        }
                        bits == 32 -> leInt(raw, p).toFloat() / 2147483648f
                        bits == 8 -> ((raw[p].toInt() and 0xff) - 128) / 128f
                        else -> 0f
                    }
                    out[c][i] = v
                    p += bytesPer
                }
            }
            return AudioData(out, sr)
        }
    }

    private fun leShort(b: ByteArray, o: Int): Short = ((b[o].toInt() and 0xff) or (b[o + 1].toInt() shl 8)).toShort()
    private fun leInt(b: ByteArray, o: Int): Int = (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) or ((b[o + 2].toInt() and 0xff) shl 16) or (b[o + 3].toInt() shl 24)

    fun writeWav(file: File, data: AudioData) {
        file.parentFile?.mkdirs()
        val ch = data.channelCount
        val frames = data.frames
        val dataBytes = frames * ch * 2
        BufferedOutputStream(file.outputStream(), 1 shl 16).use { out ->
            fun s(v: Int) {
                out.write(v and 0xff)
                out.write((v shr 8) and 0xff)
            }
            fun i(v: Int) {
                s(v and 0xffff)
                s((v ushr 16) and 0xffff)
            }
            out.write("RIFF".toByteArray(Charsets.US_ASCII)); i(36 + dataBytes); out.write("WAVE".toByteArray(Charsets.US_ASCII))
            out.write("fmt ".toByteArray(Charsets.US_ASCII)); i(16); s(1); s(ch); i(data.sampleRate); i(data.sampleRate * ch * 2); s(ch * 2); s(16)
            out.write("data".toByteArray(Charsets.US_ASCII)); i(dataBytes)
            val buf = ByteArray(8192)
            var bp = 0
            for (fr in 0 until frames) {
                for (c in 0 until ch) {
                    val v = (data.channels[c][fr].coerceIn(-1f, 1f) * 32767f).roundToInt()
                    buf[bp++] = (v and 0xff).toByte()
                    buf[bp++] = ((v shr 8) and 0xff).toByte()
                }
                if (bp >= buf.size - 8) {
                    out.write(buf, 0, bp); bp = 0
                }
            }
            if (bp > 0) out.write(buf, 0, bp)
        }
    }

    // ───────────────────────── M4A (AAC) ─────────────────────────

    fun writeM4a(file: File, data: AudioData, bitRate: Int) {
        val channels = data.channelCount.coerceIn(1, 2)
        val sr = data.sampleRate
        if (sr !in 8000..96000) throw ToolException("Частота $sr Гц не поддерживается AAC-кодировщиком.")
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        try {
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sr, channels)
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, bitRate.coerceIn(32000, 320000))
            fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384 * channels)
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            file.parentFile?.mkdirs()
            muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var muxerStarted = false
            var trackIndex = -1
            val total = data.frames
            var pos = 0
            var inputDone = false
            var outputDone = false
            val chunk = 4096
            var guard = 0
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        buf.clear()
                        val n = min(chunk, total - pos)
                        if (n <= 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, (pos * 1_000_000L) / sr, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            buf.order(ByteOrder.LITTLE_ENDIAN)
                            val sb = buf.asShortBuffer()
                            for (i in 0 until n) for (c in 0 until channels) {
                                sb.put((data.channels[c][pos + i].coerceIn(-1f, 1f) * 32767f).roundToInt().toShort())
                            }
                            codec.queueInputBuffer(inIdx, 0, n * channels * 2, (pos * 1_000_000L) / sr, 0)
                            pos += n
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (!muxerStarted) {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                } else if (outIdx >= 0) {
                    val buf = codec.getOutputBuffer(outIdx)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0) {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        muxer.writeSampleData(trackIndex, buf, info)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
                if (++guard > 4_000_000) break
            }
            if (!muxerStarted) throw ToolException("AAC-кодировщик не вернул данные.")
        } catch (e: ToolException) {
            throw e
        } catch (e: Exception) {
            throw ToolException("Не удалось сохранить M4A: ${e.message ?: "ошибка кодировщика"}")
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            try {
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                muxer?.stop()
            } catch (_: Exception) {
            }
            try {
                muxer?.release()
            } catch (_: Exception) {
            }
        }
    }

    /** Сохраняет аудио в выбранный формат (m4a/wav). */
    fun encode(data: AudioData, format: String, bitrateKbps: Int, out: File) {
        if (format.lowercase() == "wav") writeWav(out, data) else writeM4a(out, data, bitrateKbps * 1000)
    }

    // ───────────────────────── базовые операции ─────────────────────────

    fun slice(data: AudioData, startSec: Double, endSec: Double): AudioData {
        val sr = data.sampleRate
        val a = (startSec * sr).roundToInt().coerceIn(0, data.frames)
        val b = (endSec * sr).roundToInt().coerceIn(a, data.frames)
        if (b - a < 1) throw ToolException("Выбранный фрагмент слишком короткий.")
        return AudioData(Array(data.channelCount) { data.channels[it].copyOfRange(a, b) }, sr)
    }

    fun removeRange(data: AudioData, startSec: Double, endSec: Double): AudioData {
        val sr = data.sampleRate
        val a = (startSec * sr).roundToInt().coerceIn(0, data.frames)
        val b = (endSec * sr).roundToInt().coerceIn(a, data.frames)
        if (b - a < 1) throw ToolException("Выбранный фрагмент слишком короткий.")
        val out = Array(data.channelCount) { c ->
            val src = data.channels[c]
            FloatArray(src.size - (b - a)).also { dst ->
                System.arraycopy(src, 0, dst, 0, a)
                System.arraycopy(src, b, dst, a, src.size - b)
            }
        }
        if (out[0].isEmpty()) throw ToolException("Нельзя вырезать весь трек целиком.")
        return AudioData(out, sr)
    }

    fun gain(data: AudioData, factor: Double): AudioData =
        AudioData(Array(data.channelCount) { c -> FloatArray(data.frames) { i -> (data.channels[c][i] * factor).toFloat() } }, data.sampleRate)

    fun fade(data: AudioData, fadeInSec: Double, fadeOutSec: Double): AudioData {
        val sr = data.sampleRate
        val n = data.frames
        val fi = (fadeInSec * sr).roundToInt().coerceIn(0, n / 2)
        val fo = (fadeOutSec * sr).roundToInt().coerceIn(0, n / 2)
        if (fi <= 0 && fo <= 0) return data
        val out = Array(data.channelCount) { data.channels[it].copyOf() }
        for (c in out.indices) {
            val a = out[c]
            for (i in 0 until fi) a[i] *= (i.toFloat() / fi)
            for (i in 0 until fo) a[n - 1 - i] *= (i.toFloat() / fo)
        }
        return AudioData(out, sr)
    }

    fun reverse(data: AudioData): AudioData =
        AudioData(Array(data.channelCount) { c ->
            val src = data.channels[c]
            FloatArray(src.size) { i -> src[src.size - 1 - i] }
        }, data.sampleRate)

    fun toMono(data: AudioData): AudioData {
        if (data.channelCount == 1) return data
        val n = data.frames
        val m = FloatArray(n) { i -> (data.channels[0][i] + data.channels[1][i]) * 0.5f }
        return AudioData(arrayOf(m), data.sampleRate)
    }

    /** Линейный ресемплинг: factor > 1 — короче и выше по тону. */
    fun resample(data: AudioData, factor: Double): AudioData {
        if (abs(factor - 1.0) < 1e-6) return data
        val srcLen = data.frames
        val outLen = max(1, (srcLen / factor).roundToInt())
        val out = Array(data.channelCount) { c ->
            val src = data.channels[c]
            FloatArray(outLen) { i ->
                val x = i * factor
                val i0 = floor(x).toInt().coerceIn(0, srcLen - 1)
                val i1 = (i0 + 1).coerceAtMost(srcLen - 1)
                val f = (x - i0).toFloat()
                src[i0] * (1 - f) + src[i1] * f
            }
        }
        return AudioData(out, data.sampleRate)
    }

    // ───────────────────────── WSOLA (замена темпа без изменения тона) ─────────────────────────

    fun timeStretch(data: AudioData, tempo: Double): AudioData {
        if (tempo <= 0.0) throw ToolException("Темп должен быть больше нуля.")
        if (abs(tempo - 1.0) < 0.002) return data
        val sr = data.sampleRate
        val nCh = data.channelCount
        val inFrames = data.frames
        if (inFrames < 4096) return data
        val frame = (sr * 0.046).roundToInt().let { if (it % 2 == 0) it else it + 1 }.coerceIn(1024, 4096)
        val hs = frame / 2
        val target = max(hs, (inFrames / tempo).roundToInt())
        val win = FloatArray(frame) { (0.5 - 0.5 * cos(2.0 * PI * it / (frame - 1))).toFloat() }
        val guide = FloatArray(inFrames) { i -> var s = 0f; for (c in 0 until nCh) s += data.channels[c][i]; s / nCh }
        val tol = (sr * 0.010).roundToInt().coerceIn(32, hs)
        val out = Array(nCh) { FloatArray(target + frame) }
        var prevPos = -1
        var syn = 0
        var guard = 0
        while (syn < target && syn + 0 < out[0].size - hs) {
            val ideal = (syn * tempo).roundToInt()
            if (ideal + frame > inFrames) break
            var bestDelta = 0
            if (prevPos >= 0) {
                val natStart = prevPos + hs
                var best = -Double.MAX_VALUE
                val step = 2
                for (d in -tol..tol) {
                    val cand = ideal + d
                    if (cand < 0 || cand + hs > inFrames) continue
                    var corr = 0.0
                    var e1 = 0.0
                    var e2 = 0.0
                    var j = 0
                    while (j < hs) {
                        val a = guide[natStart + j].toDouble()
                        val b = guide[cand + j].toDouble()
                        corr += a * b
                        e1 += a * a
                        e2 += b * b
                        j += step
                    }
                    val score = if (e1 > 1e-9 && e2 > 1e-9) corr / sqrt(e1 * e2) else 0.0
                    if (score > best + 1e-9) {
                        best = score
                        bestDelta = d
                    }
                }
            }
            val pos = (ideal + bestDelta).coerceIn(0, inFrames - frame)
            for (c in 0 until nCh) {
                val src = data.channels[c]
                val dst = out[c]
                for (i in 0 until frame) dst[syn + i] += src[pos + i] * win[i]
            }
            prevPos = pos
            syn += hs
            if (++guard > 2_000_000) break
        }
        val finalLen = min(target, syn + hs).coerceAtLeast(1)
        val res = Array(nCh) { c -> out[c].copyOf(finalLen) }
        return AudioData(res, sr)
    }

    fun speedChange(data: AudioData, speed: Double): AudioData {
        if (speed <= 0.1 || speed > 8) throw ToolException("Скорость должна быть в диапазоне 0.25–4×.")
        return timeStretch(data, speed)
    }

    fun pitchShift(data: AudioData, semitones: Double): AudioData {
        if (abs(semitones) < 0.01) return data
        val f = 2.0.pow(semitones / 12.0)
        val shorter = resample(data, f)
        return timeStretch(shorter, 1.0 / f)
    }

    // ───────────────────────── эквалайзер ─────────────────────────

    private val EQ_FREQS = intArrayOf(60, 170, 350, 1000, 3500, 10000)
    private val EQ_Q = 1.1

    fun equalize(data: AudioData, gains: DoubleArray): AudioData {
        val sr = data.sampleRate.toDouble()
        val out = Array(data.channelCount) { data.channels[it].copyOf() }
        for (b in 0 until 6) {
            val dB = gains.getOrElse(b) { 0.0 }
            if (abs(dB) < 0.05) continue
            val a0 = 1 + sin(2 * PI * EQ_FREQS[b] / sr) / (2 * EQ_Q) / 1.0 // placeholder, пересчитывается ниже
            val w0 = 2 * PI * EQ_FREQS[b] / sr
            val alpha = sin(w0) / (2 * EQ_Q)
            val A = 10.0.pow(dB / 40.0)
            val b0 = 1 + alpha * A
            val b1 = -2 * cos(w0)
            val b2 = 1 - alpha * A
            val a0d = 1 + alpha / A
            val a1 = -2 * cos(w0)
            val a2 = 1 - alpha / A
            val B0 = (b0 / a0d).toFloat()
            val B1 = (b1 / a0d).toFloat()
            val B2 = (b2 / a0d).toFloat()
            val A1 = (a1 / a0d).toFloat()
            val A2 = (a2 / a0d).toFloat()
            for (c in out.indices) {
                val x = out[c]
                var z1 = 0f
                var z2 = 0f
                for (i in x.indices) {
                    val v = x[i]
                    val y = B0 * v + z1
                    z1 = B1 * v - A1 * y + z2
                    z2 = B2 * v - A2 * y
                    x[i] = y
                }
            }
        }
        return AudioData(out, data.sampleRate)
    }

    // ───────────────────────── склейка ─────────────────────────

    fun join(files: List<AudioData>, crossfadeSec: Double): AudioData {
        if (files.isEmpty()) throw ToolException("Добавьте хотя бы один аудиофайл.")
        if (files.size == 1) return files[0]
        val sr = files[0].sampleRate
        val normalized = files.map { if (it.sampleRate == sr) it else resample(it, it.sampleRate.toDouble() / sr) }
        val minDur = normalized.minOf { it.durationSec }
        val xf = crossfadeSec.coerceIn(0.0, minDur * 0.45)
        val maxCh = normalized.maxOf { it.channelCount }
        val xfF = (xf * sr).roundToInt()
        val totalFrames = normalized.sumOf { it.frames } - xfF * (normalized.size - 1)
        val out = Array(maxCh) { FloatArray(totalFrames) }
        var end = 0
        for ((idx, clip) in normalized.withIndex()) {
            val startOut = if (idx == 0) 0 else end - xfF
            for (c in 0 until maxCh) {
                val src = clip.channels[min(c, clip.channelCount - 1)]
                if (idx == 0) {
                    System.arraycopy(src, 0, out[c], 0, clip.frames)
                } else {
                    val overlap = min(xfF, clip.frames)
                    for (i in 0 until overlap) {
                        val t = i.toFloat() / max(1, xfF)
                        out[c][startOut + i] = out[c][startOut + i] * (1 - t) + src[i] * t
                    }
                    if (clip.frames > overlap) {
                        System.arraycopy(src, overlap, out[c], startOut + overlap, clip.frames - overlap)
                    }
                }
            }
            end = startOut + clip.frames
        }
        return AudioData(out, sr)
    }

    /** Удаляет тишину в начале и конце. */
    fun trimSilence(data: AudioData, threshold: Float = 0.008f): AudioData {
        val n = data.frames
        if (n == 0) return data
        fun loud(i: Int): Boolean {
            for (c in 0 until data.channelCount) if (abs(data.channels[c][i]) > threshold) return true
            return false
        }
        var a = 0
        while (a < n && !loud(a)) a++
        var b = n - 1
        while (b > a && !loud(b)) b--
        if (a >= b) return data
        val pad = (data.sampleRate * 0.03).toInt()
        a = (a - pad).coerceAtLeast(0)
        b = (b + pad).coerceAtMost(n - 1)
        return AudioData(Array(data.channelCount) { data.channels[it].copyOfRange(a, b + 1) }, data.sampleRate)
    }
}
