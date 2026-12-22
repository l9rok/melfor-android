package com.melfor.app.tools

import android.content.Context
import com.melfor.app.InputFile
import com.melfor.app.OutputFile
import com.melfor.app.ToolException
import com.melfor.app.Util
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Простые архивы для телефона: ZIP, TAR, TAR.GZ (чтение и запись). */
object ArchiveTools {

    data class Entry(val name: String, val data: ByteArray)

    private const val MAX_TOTAL = 512L * 1024 * 1024

    private fun kindOf(name: String): String {
        val n = name.lowercase()
        return when {
            n.endsWith(".tar.gz") || n.endsWith(".tgz") -> "tar.gz"
            n.endsWith(".tar") -> "tar"
            n.endsWith(".zip") -> "zip"
            n.endsWith(".gz") -> "gz"
            else -> throw ToolException("Архив «$name» не поддерживается: доступны ZIP, TAR, TAR.GZ.")
        }
    }

    private fun readZip(file: File, password: String?): List<Entry> {
        val entries = ArrayList<Entry>()
        ZipInputStream(FileInputStream(file)).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                if (e.isDirectory) continue
                val data = zin.readBytes()
                if (password != null && e.method == ZipEntry.DEFLATED && data.isEmpty()) throw ToolException("Архив защищён паролем. ZIP с паролем на телефоне не поддерживается.")
                entries.add(Entry(safeEntryName(e.name), data))
            }
        }
        if (entries.isEmpty()) throw ToolException("Архив «${file.name}» пуст или повреждён.")
        return entries
    }

    private fun readTar(input: java.io.InputStream): List<Entry> {
        val entries = ArrayList<Entry>()
        val header = ByteArray(512)
        var total = 0L
        fun readFully(buf: ByteArray, len: Int): Boolean {
            var off = 0
            while (off < len) {
                val r = input.read(buf, off, len - off)
                if (r < 0) return false
                off += r
            }
            return true
        }
        while (readFully(header, 512)) {
            if (header.all { it.toInt() == 0 }) break
            val name = String(header, 0, 100, Charsets.UTF_8).substringBefore('\u0000')
            val prefix = String(header, 345, 155, Charsets.UTF_8).substringBefore('\u0000')
            val full = if (prefix.isNotEmpty()) "$prefix/$name" else name
            val sizeStr = String(header, 124, 12, Charsets.US_ASCII).trim { it <= ' ' || it == '\u0000' }
            val size = sizeStr.toLongOrNull(8) ?: 0L
            val type = header[156].toInt().toChar()
            val padded = ((size + 511) / 512) * 512
            if (type != '0' && type != '\u0000') {
                skipFully(input, padded)
                continue
            }
            if (size < 0 || size > MAX_TOTAL || total + size > MAX_TOTAL) throw ToolException("Архив слишком большой для обработки на телефоне.")
            val data = ByteArray(size.toInt())
            if (!readFully(data, size.toInt())) break
            skipFully(input, padded - size)
            total += size
            entries.add(Entry(safeEntryName(full), data))
        }
        if (entries.isEmpty()) throw ToolException("Архив пуст или повреждён.")
        return entries
    }

    private fun skipFully(input: java.io.InputStream, n: Long) {
        var left = n
        val buf = ByteArray(8192)
        while (left > 0) {
            val r = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (r < 0) break
            left -= r
        }
    }

    private fun safeEntryName(name: String): String {
        val parts = name.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." && it != ".." }
        val clean = parts.joinToString("/").replace(Regex("[<>:\"|?*]"), "_")
        return clean.ifEmpty { "file" }
    }

    fun readArchive(file: File, password: String? = null): List<Entry> {
        return when (kindOf(file.name)) {
            "zip" -> readZip(file, password)
            "tar" -> FileInputStream(file).use { readTar(it) }
            "tar.gz" -> GZIPInputStream(FileInputStream(file)).use { readTar(it) }
            "gz" -> {
                val name = file.name.removeSuffix(".gz").ifEmpty { "file" }
                GZIPInputStream(FileInputStream(file)).use { inp -> listOf(Entry(safeEntryName(name), inp.readBytes())) }
            }
            else -> throw ToolException("Формат архива не поддерживается.")
        }
    }

    private fun writeZip(entries: List<Entry>, out: File) {
        out.outputStream().use { fos ->
            ZipOutputStream(fos).use { zos ->
                for (e in entries) {
                    zos.putNextEntry(ZipEntry(e.name))
                    zos.write(e.data)
                    zos.closeEntry()
                }
            }
        }
    }

    private fun writeTarStream(entries: List<Entry>, out: java.io.OutputStream) {
        val buf = ByteArray(512)
        val now = System.currentTimeMillis() / 1000
        for (e in entries) {
            buf.fill(0)
            val name = e.name.toByteArray(Charsets.UTF_8)
            if (name.size > 100) throw ToolException("Слишком длинное имя файла в архиве: ${e.name}")
            System.arraycopy(name, 0, buf, 0, name.size)
            fun octal(offset: Int, len: Int, value: Long) {
                val s = java.lang.Long.toOctalString(value).padStart(len - 1, '0').take(len - 1)
                val b = s.toByteArray(Charsets.US_ASCII)
                System.arraycopy(b, 0, buf, offset, b.size)
            }
            octal(100, 8, 420)
            octal(108, 8, 0)
            octal(116, 8, 0)
            octal(124, 12, e.data.size.toLong())
            octal(136, 12, now)
            buf[156] = '0'.code.toByte()
            System.arraycopy("ustar".toByteArray(Charsets.US_ASCII), 0, buf, 257, 5)
            buf[263] = '0'.code.toByte(); buf[264] = '0'.code.toByte()
            var sum = 0
            for (b in buf) sum += b.toInt() and 0xff
            val chk = java.lang.Long.toOctalString(sum.toLong()).padStart(6, '0')
            val cb = chk.toByteArray(Charsets.US_ASCII)
            System.arraycopy(cb, 0, buf, 148, 6)
            buf[154] = 0; buf[155] = ' '.code.toByte()
            out.write(buf)
            out.write(e.data)
            val pad = (512 - e.data.size % 512) % 512
            if (pad > 0) out.write(ByteArray(pad))
        }
        out.write(ByteArray(1024))
    }

    fun convert(ctx: Context, inputs: List<InputFile>, opts: Map<String, String>, outDir: File): List<OutputFile> {
        if (inputs.isEmpty()) throw ToolException("Выберите архивы.")
        val target = (opts["format"] ?: "zip").lowercase()
        val outs = ArrayList<OutputFile>()
        for (input in inputs) {
            val entries = readArchive(input.file)
            val out = Util.uniqueFile(outDir, Util.stem(input.name) + "_converted.$target")
            out.outputStream().use { fos ->
                when (target) {
                    "zip" -> writeZip(entries, out)
                    "tar" -> fos.use { writeTarStream(entries, it) }
                    "tar.gz" -> GZIPOutputStream(fos).use { gz -> writeTarStream(entries, gz) }
                    else -> throw ToolException("Формат «$target» не поддерживается (доступны ZIP, TAR, TAR.GZ).")
                }
            }
            outs.add(OutputFile(out, out.name))
        }
        return outs
    }

    fun extract(ctx: Context, inputs: List<InputFile>, opts: Map<String, String>, outDir: File): List<OutputFile> {
        if (inputs.isEmpty()) throw ToolException("Выберите архивы.")
        val password = opts["password"]?.takeIf { it.isNotBlank() }
        val outs = ArrayList<OutputFile>()
        for (input in inputs) {
            val entries = readArchive(input.file, password)
            val total = entries.sumOf { it.data.size.toLong() }
            val out = Util.uniqueFile(outDir, Util.stem(input.name) + "_extracted.zip")
            writeZip(entries, out)
            outs.add(OutputFile(out, out.name))
        }
        return outs
    }
}
