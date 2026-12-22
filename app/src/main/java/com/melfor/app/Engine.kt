package com.melfor.app

import android.content.Context
import com.melfor.app.audio.AudioTools
import com.melfor.app.tools.ArchiveTools
import com.melfor.app.tools.ImageTools
import com.melfor.app.tools.PdfTools
import java.io.File

/** Единая точка входа для фоновой обработки файлов. Вызывать в IO-потоке. */
object Engine {
    fun run(ctx: Context, toolId: String, inputs: List<InputFile>, opts: Map<String, String>, outDir: File): List<OutputFile> {
        return when {
            toolId.startsWith("audio.") -> AudioTools.run(toolId, ctx, inputs, opts, outDir)
            toolId == "convert.image" -> ImageTools.convert(ctx, inputs, opts, outDir)
            toolId == "convert.archive" -> ArchiveTools.convert(ctx, inputs, opts, outDir)
            toolId == "convert.extract" -> ArchiveTools.extract(ctx, inputs, opts, outDir)
            toolId.startsWith("pdf.") -> PdfTools.run(ctx, toolId, inputs, opts, outDir)
            else -> throw ToolException("Этот инструмент пока недоступен на телефоне.")
        }
    }
}
