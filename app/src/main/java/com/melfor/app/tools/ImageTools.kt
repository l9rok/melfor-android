package com.melfor.app.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import com.melfor.app.InputFile
import com.melfor.app.OutputFile
import com.melfor.app.ToolException
import com.melfor.app.Util
import java.io.File

object ImageTools {

    fun decode(file: File): Bitmap {
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
            ?: throw ToolException("Не удалось открыть изображение «${file.name}»: файл повреждён или формат не поддерживается.")
    }

    fun convert(ctx: Context, inputs: List<InputFile>, opts: Map<String, String>, outDir: File): List<OutputFile> {
        if (inputs.isEmpty()) throw ToolException("Выберите изображения.")
        val format = (opts["format"] ?: "jpg").lowercase()
        val quality = ((opts["quality"] ?: "90").toDoubleOrNull() ?: 90.0).coerceIn(1.0, 100.0).toInt()
        val width = ((opts["width"] ?: "0").toDoubleOrNull() ?: 0.0).toInt().coerceAtLeast(0)
        val outs = ArrayList<OutputFile>()
        for (input in inputs) {
            var bmp = decode(input.file)
            if (width > 0 && bmp.width != width) {
                val h = (bmp.height.toDouble() * width / bmp.width).toInt().coerceAtLeast(1)
                val scaled = Bitmap.createScaledBitmap(bmp, width, h, true)
                if (scaled != bmp) bmp.recycle()
                bmp = scaled
            }
            val out = Util.uniqueFile(outDir, Util.stem(input.name) + "." + format)
            out.outputStream().use { stream ->
                val ok = when (format) {
                    "jpg", "jpeg" -> {
                        val src = if (bmp.hasAlpha()) {
                            val bg = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
                            val canvas = Canvas(bg)
                            canvas.drawColor(Color.WHITE)
                            canvas.drawBitmap(bmp, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                            bg
                        } else bmp
                        val res = src.compress(Bitmap.CompressFormat.JPEG, quality, stream)
                        if (src != bmp && src != null) src.recycle()
                        res
                    }
                    "png" -> bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    "webp" -> {
                        if (Build.VERSION.SDK_INT >= 30) bmp.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, stream)
                        else @Suppress("DEPRECATION") bmp.compress(Bitmap.CompressFormat.WEBP, quality, stream)
                    }
                    else -> throw ToolException("Формат «$format» не поддерживается на телефоне (доступны JPG, PNG, WebP).")
                }
                if (!ok) throw ToolException("Не удалось сохранить «${out.name}».")
            }
            bmp.recycle()
            outs.add(OutputFile(out, out.name))
        }
        return outs
    }
}
