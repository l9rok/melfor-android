package com.melfor.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/** Ошибка, которую можно показать пользователю как есть. */
class ToolException(message: String) : Exception(message)

data class InputFile(val file: File, val name: String)

data class OutputFile(val file: File, val name: String)

object Util {
    fun parseTime(value: String?, default: Double? = null): Double? {
        val s = (value ?: "").trim().replace(",", ".")
        if (s.isEmpty()) return default
        val negative = s.startsWith("-")
        val parts = s.trimStart('+', '-').split(":")
        val nums = parts.map { it.toDoubleOrNull() ?: throw ToolException("Не удалось разобрать время «$value». Формат: м:сс или секунды.") }
        if (nums.size > 3) throw ToolException("Не удалось разобрать время «$value».")
        var sec = 0.0
        for (v in nums) sec = sec * 60 + v
        return if (negative) -sec else sec
    }

    fun parsePages(spec: String?, total: Int): List<Int> {
        val s = (spec ?: "").trim()
        if (s.isEmpty()) return (1..total).toList()
        val out = sortedSetOf<Int>()
        for (part in s.split(',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }) {
            if (part.contains('-')) {
                val (a, b0) = part.split('-', limit = 2).let { it[0].trim() to it.getOrNull(1)?.trim() }
                val start = a.toIntOrNull() ?: throw ToolException("Неверный диапазон страниц: «$part».")
                val end = if (b0.isNullOrEmpty()) total else (b0.toIntOrNull() ?: throw ToolException("Неверный диапазон страниц: «$part»."))
                val lo = minOf(start, end).coerceAtLeast(1)
                val hi = maxOf(start, end).coerceAtMost(total)
                for (n in lo..hi) out.add(n)
            } else {
                val n = part.toIntOrNull() ?: throw ToolException("Неверный номер страницы: «$part».")
                if (n in 1..total) out.add(n)
            }
        }
        if (out.isEmpty()) throw ToolException("Страницы не выбраны или вне диапазона (в документе $total стр.).")
        return out.toList()
    }

    fun fmtSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes Б"
        bytes < 1024 * 1024 -> String.format("%.1f КБ", bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> String.format("%.2f МБ", bytes / 1024.0 / 1024.0)
        else -> String.format("%.2f ГБ", bytes / 1024.0 / 1024.0 / 1024.0)
    }

    fun fmtClock(sec: Double): String {
        val s = sec.coerceAtLeast(0.0)
        val m = (s / 60).toInt()
        val r = s - m * 60
        return String.format("%d:%05.2f", m, r)
    }

    fun fmtShort(sec: Double): String {
        val s = sec.coerceAtLeast(0.0)
        if (s >= 3600) return String.format("%.1f ч", s / 3600)
        if (s >= 60) return String.format("%d:%02d", (s / 60).toInt(), (s % 60).toInt())
        return String.format("%.2f с", s).replace('.', ',')
    }

    fun safeName(name: String, fallback: String = "file"): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base.replace(Regex("[<>:\"|?*\\u0000-\\u001f]"), "_").trim().trimEnd('.', ' ')
        return cleaned.ifEmpty { fallback }.take(160)
    }

    fun stem(name: String): String = safeName(name).substringBeforeLast('.', safeName(name)).ifEmpty { "file" }

    fun copyUriToCache(ctx: Context, uri: Uri, dir: File): InputFile {
        dir.mkdirs()
        var display = "file"
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) display = c.getString(idx) ?: "file"
                }
            }
        } catch (_: Exception) {
        }
        display = safeName(display)
        val target = File(dir, "${System.nanoTime()}_$display")
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { out -> input.copyTo(out, 1 shl 16) }
        } ?: throw ToolException("Не удалось открыть файл «$display».")
        return InputFile(target, display)
    }

    fun uniqueFile(dir: File, name: String): File {
        dir.mkdirs()
        val safe = safeName(name)
        var f = File(dir, safe)
        if (!f.exists()) return f
        val stem = safe.substringBeforeLast('.', safe)
        val ext = if (safe.contains('.')) "." + safe.substringAfterLast('.') else ""
        var i = 2
        while (f.exists()) {
            f = File(dir, "$stem ($i)$ext")
            i++
        }
        return f
    }
}
