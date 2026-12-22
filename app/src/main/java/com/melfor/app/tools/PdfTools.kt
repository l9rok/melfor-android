package com.melfor.app.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Xml
import com.melfor.app.InputFile
import com.melfor.app.OutputFile
import com.melfor.app.ToolException
import com.melfor.app.Util
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** PDF-инструменты на PdfBox-Android: 17 операций без интернета. */
object PdfTools {

    private const val A4W = 595.28f
    private const val A4H = 841.89f

    // ───────────────────────── маршрутизация ─────────────────────────

    fun run(ctx: Context, toolId: String, inputs: List<InputFile>, opts: Map<String, String>, outDir: File): List<OutputFile> {
        val input = inputs.firstOrNull() ?: throw ToolException("Выберите файл.")
        return when (toolId) {
            "pdf.merge" -> merge(inputs, outDir)
            "pdf.split" -> split(input, opts, outDir)
            "pdf.compress" -> compress(input, outDir)
            "pdf.protect" -> protect(input, opts, outDir)
            "pdf.unlock" -> unlock(input, opts, outDir)
            "pdf.rotate" -> rotate(input, opts, outDir)
            "pdf.page_numbers" -> pageNumbers(ctx, input, opts, outDir)
            "pdf.to_jpg" -> toImages(input, opts, outDir, "jpg")
            "pdf.to_png" -> toImages(input, opts, outDir, "png")
            "pdf.to_html" -> toHtml(input, outDir)
            "pdf.to_word" -> toWord(input, outDir)
            "pdf.to_excel" -> toExcel(input, outDir)
            "pdf.doc_to_pdf" -> docxToPdf(ctx, input, outDir)
            "pdf.xls_to_pdf" -> xlsxToPdf(ctx, input, outDir)
            "pdf.ppt_to_pdf" -> pptxToPdf(ctx, input, outDir)
            "pdf.jpg_to_pdf" -> imagesToPdf(ctx, inputs, opts, outDir, "jpg")
            "pdf.png_to_pdf" -> imagesToPdf(ctx, inputs, opts, outDir, "png")
            else -> throw ToolException("PDF-инструмент «$toolId» недоступен.")
        }
    }

    // ───────────────────────── базовые PDF-операции ─────────────────────────

    private fun load(file: File, password: String? = null): PDDocument = try {
        if (password.isNullOrEmpty()) PDDocument.load(file) else PDDocument.load(file, password)
    } catch (e: Exception) {
        val msg = e.message ?: ""
        if (msg.contains("password", true) || msg.contains("encrypt", true)) throw ToolException("Файл защищён паролем. Введите пароль.")
        throw ToolException("Не удалось открыть PDF «${file.name}»: ${msg.ifEmpty { "файл повреждён" }}")
    }

    private fun merge(inputs: List<InputFile>, outDir: File): List<OutputFile> {
        if (inputs.isEmpty()) throw ToolException("Добавьте PDF-файлы.")
        val out = PDDocument()
        try {
            for (inp in inputs) {
                val src = try {
                    PDDocument.load(inp.file)
                } catch (e: Exception) {
                    if ((e.message ?: "").contains("password", true)) throw ToolException("Файл «${inp.name}» защищён паролем — сначала снимите защиту.")
                    throw ToolException("Не удалось открыть «${inp.name}»: ${e.message ?: "файл повреждён"}")
                } catch (e2: Throwable) {
                    throw ToolException("Не удалось открыть «${inp.name}».")
                }
                src.use { s ->
                    for (i in 0 until s.numberOfPages) out.importPage(s.getPage(i))
                }
            }
            val f = Util.uniqueFile(outDir, Util.stem(inputs[0].name) + "_merged.pdf")
            out.save(f)
            return listOf(OutputFile(f, f.name))
        } finally {
            out.close()
        }
    }

    private fun split(input: InputFile, opts: Map<String, String>, outDir: File): List<OutputFile> {
        val mode = opts["mode"] ?: "single"
        val doc = load(input.file)
        doc.use { src ->
            val total = src.numberOfPages
            val pages = Util.parsePages(opts["pages"], total)
            if (mode == "separate") {
                val files = ArrayList<Pair<String, ByteArray>>()
                for (p in pages) {
                    PDDocument().use { dst ->
                        dst.importPage(src.getPage(p - 1))
                        val bos = ByteArrayOutputStream()
                        dst.save(bos)
                        files.add("${Util.stem(input.name)}_page_${p}.pdf" to bos.toByteArray())
                    }
                }
                val zip = Util.uniqueFile(outDir, Util.stem(input.name) + "_split.zip")
                writeZip(zip, files)
                return listOf(OutputFile(zip, zip.name))
            } else {
                PDDocument().use { dst ->
                    for (p in pages) dst.importPage(src.getPage(p - 1))
                    val f = Util.uniqueFile(outDir, Util.stem(input.name) + "_split.pdf")
                    dst.save(f)
                    return listOf(OutputFile(f, f.name))
                }
            }
        }
    }

    private fun compress(input: InputFile, outDir: File): List<OutputFile> {
        val before = input.file.length()
        val doc = load(input.file)
        val f = Util.uniqueFile(outDir, Util.stem(input.name) + "_compressed.pdf")
        doc.use { d ->
            d.save(f)
        }
        if (f.length() >= before) {
            // сжатие не помогло — возвращаем исходный файл
            f.delete()
            val copy = Util.uniqueFile(outDir, Util.stem(input.name) + "_compressed.pdf")
            input.file.copyTo(copy, overwrite = true)
            return listOf(OutputFile(copy, copy.name))
        }
        return listOf(OutputFile(f, f.name))
    }

    private fun protect(input: InputFile, opts: Map<String, String>, outDir: File): List<OutputFile> {
        val password = opts["password"]?.trim().orEmpty()
        if (password.isEmpty()) throw ToolException("Введите пароль.")
        val doc = load(input.file)
        doc.use { d ->
            val ap = AccessPermission()
            val policy = StandardProtectionPolicy(password, password, ap)
            policy.encryptionKeyLength = 128
            d.protect(policy)
            val f = Util.uniqueFile(outDir, Util.stem(input.name) + "_protected.pdf")
            d.save(f)
            return listOf(OutputFile(f, f.name))
        }
    }

    private fun unlock(input: InputFile, opts: Map<String, String>, outDir: File): List<OutputFile> {
        val password = opts["password"]?.trim().orEmpty()
        val doc = try {
            if (password.isEmpty()) PDDocument.load(input.file) else PDDocument.load(input.file, password)
        } catch (e: Exception) {
            val m = (e.message ?: "").lowercase()
            if (m.contains("password") || m.contains("decrypt") || m.contains("encrypt")) {
                throw ToolException(if (password.isEmpty()) "Файл защищён паролем. Введите пароль." else "Неверный пароль.")
            }
            throw ToolException("Не удалось открыть PDF: ${e.message ?: "файл повреждён"}")
        }
        doc.use { d ->
            val wasEncrypted = d.isEncrypted
            d.isAllSecurityToBeRemoved = true
            val f = Util.uniqueFile(outDir, Util.stem(input.name) + "_unlocked.pdf")
            d.save(f)
            return listOf(OutputFile(f, f.name))
        }
    }

    private fun rotate(input: InputFile, opts: Map<String, String>, outDir: File): List<OutputFile> {
        val angle = (opts["angle"] ?: "90").toIntOrNull() ?: 90
        val doc = load(input.file)
        doc.use { d ->
            val pages = Util.parsePages(opts["pages"], d.numberOfPages)
            for (p in pages) {
                val page = d.getPage(p - 1)
                page.rotation = ((page.rotation + angle) % 360 + 360) % 360
            }
            val f = Util.uniqueFile(outDir, Util.stem(input.name) + "_rotated.pdf")
            d.save(f)
            return listOf(OutputFile(f, f.name))
        }
    }

    private fun pageNumbers(ctx: Context, input: InputFile, opts: Map<String, String>, outDir: File): List<OutputFile> {
        val doc = load(input.file)
        doc.use { d ->
            val font = loadFont(ctx, d)
            val total = d.numberOfPages
            val start = (opts["start"] ?: "1").toIntOrNull() ?: 1
            val skipFirst = (opts["skip_first"] ?: "true").toBoolean()
            val format = opts["format"] ?: "n"
            val pos = opts["position"] ?: "bottom-center"
            val lastNo = start + total - 1
            for (i in 0 until total) {
                if (skipFirst && i == 0) continue
                val page = d.getPage(i)
                val w = page.mediaBox.width
                val h = page.mediaBox.height
                val no = start + i
                val label = when (format) {
                    "page_n" -> "Страница $no"
                    "page_n_of_m" -> "Страница $no из $lastNo"
                    else -> "$no"
                }
                val size = 10f
                val tw = font.getStringWidth(label) / 1000f * size
                val margin = 22f
                val x = when {
                    pos.endsWith("left") -> margin
                    pos.endsWith("right") -> w - margin - tw
                    else -> (w - tw) / 2f
                }
                val y = if (pos.startsWith("top")) h - margin - size else margin
                PDPageContentStream(d, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.beginText()
                    cs.setFont(font, size)
                    cs.newLineAtOffset(x, y)
                    cs.showText(label)
                    cs.endText()
                }
            }
            val f = Util.uniqueFile(outDir, Util.stem(input.name) + "_numbered.pdf")
            d.save(f)
            return listOf(OutputFile(f, f.name))
        }
    }

    private fun toImages(input: InputFile, opts: Map<String, String>, outDir: File, fmt: String): List<OutputFile> {
        val dpi = (opts["dpi"] ?: "150").toIntOrNull()?.coerceIn(72, 300) ?: 150
        val pfd = ParcelFileDescriptor.open(input.file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try {
            PdfRenderer(pfd)
        } catch (e: Exception) {
            pfd.close()
            throw ToolException("Не удалось открыть PDF для отрисовки: ${e.message ?: "файл повреждён или защищён паролем"}")
        }
        val pages = ArrayList<Pair<String, ByteArray>>()
        try {
            val n = renderer.pageCount
            val scale = dpi / 72f
            for (i in 0 until n) {
                val page = renderer.openPage(i)
                val w = max(1, ceil(page.width * scale).toInt())
                val h = max(1, ceil(page.height * scale).toInt())
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()
                val bos = ByteArrayOutputStream()
                val compress = if (fmt == "png") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                bmp.compress(compress, if (fmt == "png") 100 else 88, bos)
                bmp.recycle()
                pages.add("${Util.stem(input.name)}_page_${i + 1}.$fmt" to bos.toByteArray())
            }
        } finally {
            renderer.close()
            pfd.close()
        }
        if (pages.isEmpty()) throw ToolException("В PDF нет страниц.")
        if (pages.size == 1) {
            val out = Util.uniqueFile(outDir, pages[0].first)
            out.writeBytes(pages[0].second)
            return listOf(OutputFile(out, out.name))
        }
        val zip = Util.uniqueFile(outDir, Util.stem(input.name) + "_${fmt}.zip")
        writeZip(zip, pages)
        return listOf(OutputFile(zip, zip.name))
    }

    private fun extractPagesText(file: File, password: String? = null): List<String> {
        val doc = load(file, password)
        doc.use { d ->
            val out = ArrayList<String>()
            val stripper = PDFTextStripper()
            for (i in 1..d.numberOfPages) {
                stripper.startPage = i
                stripper.endPage = i
                out.add(stripper.getText(d).trimEnd('\n', '\r', ' '))
            }
            return out
        }
    }

    private fun toHtml(input: InputFile, outDir: File): List<OutputFile> {
        val pages = extractPagesText(input.file)
        val sb = StringBuilder()
        sb.append("<!DOCTYPE html>\n<html lang=\"ru\"><head><meta charset=\"utf-8\"><title>").append(escapeHtml(Util.stem(input.name)))
            .append("</title><style>body{font-family:Arial,Helvetica,sans-serif;background:#f3f4f6;margin:0;padding:24px;color:#111}")
            .append(".page{background:#fff;max-width:820px;margin:0 auto 18px;padding:28px 32px;box-shadow:0 1px 4px rgba(0,0,0,.15);white-space:pre-wrap;line-height:1.5}")
            .append("</style></head><body>\n")
        pages.forEachIndexed { i, text ->
            sb.append("<section class=\"page\" data-page=\"").append(i + 1).append("\">").append(escapeHtml(text)).append("</section>\n")
        }
        sb.append("</body></html>\n")
        val out = Util.uniqueFile(outDir, Util.stem(input.name) + ".html")
        out.writeText(sb.toString(), Charsets.UTF_8)
        return listOf(OutputFile(out, out.name))
    }

    private fun toWord(input: InputFile, outDir: File): List<OutputFile> {
        val pages = extractPagesText(input.file)
        val xml = StringBuilder()
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        xml.append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>")
        pages.forEachIndexed { pi, text ->
            val lines = text.split('\n')
            for (line in lines) {
                xml.append("<w:p><w:r><w:t xml:space=\"preserve\">").append(escapeXml(line)).append("</w:t></w:r></w:p>")
            }
            if (pi < pages.size - 1) xml.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
        }
        xml.append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"850\" w:bottom=\"1134\" w:left=\"1701\"/></w:sectPr></w:body></w:document>")
        val out = Util.uniqueFile(outDir, Util.stem(input.name) + ".docx")
        writeZip(out, listOf(
            "[Content_Types].xml" to CONTENT_TYPES_DOCX.toByteArray(Charsets.UTF_8),
            "_rels/.rels" to RELS_ROOT.toByteArray(Charsets.UTF_8),
            "word/document.xml" to xml.toString().toByteArray(Charsets.UTF_8)
        ))
        return listOf(OutputFile(out, out.name))
    }

    private fun toExcel(input: InputFile, outDir: File): List<OutputFile> {
        val pages = extractPagesText(input.file)
        val lines = pages.flatMap { it.split('\n') }.map { it.trimEnd() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) throw ToolException("В PDF не найден текстовый слой (возможно, это скан).")
        val rows = lines.map { listOf(it) }
        val out = Util.uniqueFile(outDir, Util.stem(input.name) + ".xlsx")
        writeSimpleXlsx(out, rows)
        return listOf(OutputFile(out, out.name))
    }

    // ───────────────────────── DOCX / XLSX / PPTX → PDF ─────────────────────────

    private fun docxToPdf(ctx: Context, input: InputFile, outDir: File): List<OutputFile> {
        val zip = readZip(input.file)
        val docXml = zip["word/document.xml"] ?: throw ToolException("Файл не похож на документ Word (.docx).")
        val paragraphs = parseDocxParagraphs(docXml)
        val out = Util.uniqueFile(outDir, Util.stem(input.name) + ".pdf")
        val w = PdfWriter(ctx, out)
        try {
            for (p in paragraphs) {
                val t = p.trim()
                if (t.isEmpty()) {
                    w.gap(8f)
                } else {
                    // короткая строка без точки в конце и не длинная — похоже на заголовок
                    val heading = t.length <= 80 && !t.endsWith(".") && !t.endsWith(",") && t.split(' ').size <= 9
                    w.paragraph(t, if (heading) 15f else 10.5f, if (heading) 10f else 5f, heading)
                }
            }
            w.finish()
        } catch (e: Exception) {
            w.abort()
            throw ToolException("Не удалось собрать PDF: ${e.message ?: "ошибка"}.")
        }
        return listOf(OutputFile(out, out.name))
    }

    private fun xlsxToPdf(ctx: Context, input: InputFile, outDir: File): List<OutputFile> {
        val zip = readZip(input.file)
        val rows = parseXlsxRows(zip)
        if (rows.isEmpty()) throw ToolException("В таблице нет данных.")
        val out = Util.uniqueFile(outDir, Util.stem(input.name) + ".pdf")
        val cols = rows.maxOf { it.size }.coerceAtLeast(1)
        val landscape = cols > 4
        val w = PdfWriter(ctx, out, if (landscape) A4H else A4W, if (landscape) A4W else A4H, 36f)
        try {
            w.table(rows, cols)
            w.finish()
        } catch (e: Exception) {
            w.abort()
            throw ToolException("Не удалось собрать PDF: ${e.message ?: "ошибка"}.")
        }
        return listOf(OutputFile(out, out.name))
    }

    private fun pptxToPdf(ctx: Context, input: InputFile, outDir: File): List<OutputFile> {
        val zip = readZip(input.file)
        val slideNames = zip.keys.filter { Regex("^ppt/slides/slide\\d+\\.xml$").matches(it) }
            .sortedBy { Regex("slide(\\d+)\\.xml").find(it)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }
        if (slideNames.isEmpty()) throw ToolException("Файл не похож на презентацию PowerPoint (.pptx).")
        val out = Util.uniqueFile(outDir, Util.stem(input.name) + ".pdf")
        val w = PdfWriter(ctx, out, A4H, A4W, 44f)
        try {
            slideNames.forEachIndexed { idx, name ->
                if (idx > 0) w.newPage()
                val paras = parsePptxText(zip[name] ?: ByteArray(0))
                var first = true
                for (p in paras) {
                    val t = p.trim()
                    if (t.isEmpty()) continue
                    w.paragraph(t, if (first) 24f else 14f, if (first) 16f else 7f, first)
                    first = false
                }
                if (first) w.paragraph("(пустой слайд)", 12f, 6f, false)
            }
            w.finish()
        } catch (e: Exception) {
            w.abort()
            throw ToolException("Не удалось собрать PDF: ${e.message ?: "ошибка"}.")
        }
        return listOf(OutputFile(out, out.name))
    }

    // ───────────────────────── изображения → PDF ─────────────────────────

    private fun imagesToPdf(ctx: Context, inputs: List<InputFile>, opts: Map<String, String>, outDir: File, fmt: String): List<OutputFile> {
        if (inputs.isEmpty()) throw ToolException("Выберите изображения.")
        val sizeKey = opts["size"] ?: "a4"
        val orient = opts["orientation"] ?: "auto"
        val margin = when (opts["margin"] ?: "medium") {
            "none" -> 0f; "narrow" -> 18f; "wide" -> 72f; else -> 36f
        }
        val doc = PDDocument()
        try {
            for (inp in inputs) {
                val bytes = inp.file.readBytes()
                val bmp = ImageTools.decode(inp.file)
                val imgW = bmp.width
                val imgH = bmp.height
                if (sizeKey == "original") {
                    val k = min(1f, 2400f / max(imgW, imgH))
                    val pw = imgW * k * 0.75f
                    val ph = imgH * k * 0.75f
                    val page = PDPage(PDRectangle(pw, ph))
                    doc.addPage(page)
                    val img = imageObject(doc, bytes, bmp, fmt == "jpg")
                    PDPageContentStream(doc, page).use { cs -> cs.drawImage(img, 0f, 0f, pw, ph) }
                } else {
                    var pw = when (sizeKey) { "a5" -> 419.53f; "letter" -> 612f; else -> A4W }
                    var ph = when (sizeKey) { "a5" -> 595.28f; "letter" -> 792f; else -> A4H }
                    val landscape = when (orient) {
                        "landscape" -> true
                        "portrait" -> false
                        else -> imgW > imgH
                    }
                    if (landscape) {
                        val t = pw; pw = ph; ph = t
                    }
                    val page = PDPage(PDRectangle(pw, ph))
                    doc.addPage(page)
                    val availW = pw - 2 * margin
                    val availH = ph - 2 * margin
                    val k = min(availW / imgW, availH / imgH)
                    val dw = imgW * k
                    val dh = imgH * k
                    val x = (pw - dw) / 2f
                    val y = (ph - dh) / 2f
                    val img = imageObject(doc, bytes, bmp, fmt == "jpg")
                    PDPageContentStream(doc, page).use { cs -> cs.drawImage(img, x, y, dw, dh) }
                }
                bmp.recycle()
            }
            val out = Util.uniqueFile(outDir, Util.stem(inputs[0].name) + ".pdf")
            doc.save(out)
            return listOf(OutputFile(out, out.name))
        } finally {
            doc.close()
        }
    }

    private fun imageObject(doc: PDDocument, bytes: ByteArray, bmp: Bitmap, preferJpeg: Boolean): PDImageXObject {
        return try {
            if (preferJpeg) JPEGFactory.createFromStream(doc, ByteArrayInputStream(bytes))
            else LosslessFactory.createFromImage(doc, bmp)
        } catch (e: Exception) {
            if (preferJpeg) LosslessFactory.createFromImage(doc, bmp) else JPEGFactory.createFromByteArray(doc, compressJpeg(bmp))
        }
    }

    private fun compressJpeg(bmp: Bitmap): ByteArray {
        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 90, bos)
        return bos.toByteArray()
    }

    // ───────────────────────── шрифт и запись текста ─────────────────────────

    private fun loadFont(ctx: Context, doc: PDDocument): PDType0Font {
        return try {
            ctx.assets.open("fonts/DejaVuSans.ttf").use { PDType0Font.load(doc, it) }
        } catch (e: Exception) {
            throw ToolException("Не найден шрифт для PDF: ${e.message}")
        }
    }

    private class PdfWriter(
        private val ctx: Context,
        private val outFile: File,
        private val pageW: Float = A4W,
        private val pageH: Float = A4H,
        private val margin: Float = 50f
    ) {
        private val doc = PDDocument()
        private val font = PdfTools.loadFont(ctx, doc)
        private var cs: PDPageContentStream? = null
        private var y: Float = 0f
        private val cache = HashMap<Int, Boolean>()
        private val lineH = { size: Float -> size * 1.42f }

        init {
            newPage()
        }

        fun newPage() {
            try {
                cs?.close()
            } catch (_: Exception) {
            }
            val page = PDPage(PDRectangle(pageW, pageH))
            doc.addPage(page)
            cs = PDPageContentStream(doc, page)
            y = pageH - margin
        }

        private fun canEncode(cp: Int): Boolean = cache.getOrPut(cp) {
            try {
                font.getStringWidth(String(Character.toChars(cp)))
                true
            } catch (e: Exception) {
                false
            }
        }

        private fun safe(text: String): String {
            val sb = StringBuilder()
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                if (cp == 9) sb.append("    ")
                else if (cp >= 32 || cp == 10) {
                    if (cp == 10 || canEncode(cp)) sb.appendCodePoint(cp) else sb.append('?')
                }
                i += Character.charCount(cp)
            }
            return sb.toString()
        }

        private fun textWidth(text: String, size: Float): Float = try {
            font.getStringWidth(text) / 1000f * size
        } catch (e: Exception) {
            font.getStringWidth(safe(text)) / 1000f * size
        }

        private fun wrap(text: String, size: Float, maxWidth: Float): List<String> {
            if (maxWidth <= 10f) return listOf(text)
            val lines = ArrayList<String>()
            for (rawLine in text.split('\n')) {
                if (rawLine.isEmpty()) {
                    lines.add("")
                    continue
                }
                val words = ArrayList<String>()
                // разбиваем очень длинные слова
                for (w in rawLine.split(' ')) {
                    if (textWidth(w, size) <= maxWidth) {
                        words.add(w)
                    } else {
                        var chunk = StringBuilder()
                        for (ch in w) {
                            if (chunk.isNotEmpty() && textWidth(chunk.toString() + ch, size) > maxWidth) {
                                words.add(chunk.toString()); chunk = StringBuilder()
                            }
                            chunk.append(ch)
                        }
                        if (chunk.isNotEmpty()) words.add(chunk.toString())
                    }
                }
                var cur = StringBuilder()
                for (w in words) {
                    val cand = if (cur.isEmpty()) w else "$cur $w"
                    if (textWidth(cand, size) <= maxWidth) {
                        cur = StringBuilder(cand)
                    } else {
                        if (cur.isNotEmpty()) lines.add(cur.toString())
                        cur = StringBuilder(w)
                    }
                }
                if (cur.isNotEmpty()) lines.add(cur.toString())
            }
            return lines
        }

        private fun ensure(need: Float) {
            if (y - need < margin) newPage()
        }

        private fun drawLine(text: String, size: Float, bold: Boolean) {
            val stream = cs ?: return
            stream.beginText()
            stream.setFont(font, size)
            stream.newLineAtOffset(margin, y)
            stream.showText(safe(text))
            stream.endText()
        }

        fun gap(v: Float) {
            y -= v
        }

        fun paragraph(text: String, size: Float, gapAfter: Float, bold: Boolean = false) {
            val lh = lineH(size)
            for (line in wrap(text, size, pageW - 2 * margin)) {
                if (line.isNotEmpty()) {
                    ensure(lh)
                    drawLine(line, size, bold)
                }
                y -= lh
            }
            y -= gapAfter
        }

        fun table(rows: List<List<String>>, cols: Int) {
            val usable = pageW - 2 * margin
            val colW = usable / cols
            val fontSize = (min(9f, 220f / cols + 3f)).coerceAtLeast(5.5f)
            val lead = fontSize * 1.28f
            for (row in rows) {
                val cells = ArrayList<List<String>>()
                var maxLines = 1
                for (c in 0 until cols) {
                    val text = row.getOrNull(c) ?: ""
                    val lines = wrap(text, fontSize, colW - 6f)
                    cells.add(lines)
                    maxLines = max(maxLines, lines.size)
                }
                val rowH = maxLines * lead + 6f
                if (y - rowH < margin) newPage()
                val top = y
                val stream = cs ?: return
                stream.setLineWidth(0.5f)
                for (c in 0 until cols) {
                    val x = margin + c * colW
                    stream.addRect(x, top - rowH, colW, rowH)
                    stream.stroke()
                    var ty = top - lead - 2f
                    for (line in cells[c]) {
                        stream.beginText()
                        stream.setFont(font, fontSize)
                        stream.newLineAtOffset(x + 3f, ty)
                        stream.showText(safe(line))
                        stream.endText()
                        ty -= lead
                    }
                }
                y = top - rowH
            }
        }

        fun finish() {
            try {
                cs?.close()
            } catch (_: Exception) {
            }
            cs = null
            doc.save(outFile)
            doc.close()
        }

        fun abort() {
            try {
                cs?.close()
            } catch (_: Exception) {
            }
            try {
                doc.close()
            } catch (_: Exception) {
            }
            outFile.delete()
        }
    }

    // ───────────────────────── OOXML-помощники ─────────────────────────

    private val CONTENT_TYPES_DOCX = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
        "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
        "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
        "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
        "</Types>"

    private val RELS_ROOT = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
        "</Relationships>"

    private fun escapeXml(s: String): String = buildString(s.length + 16) {
        for (ch in s) when (ch) {
            '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;"); '"' -> append("&quot;")
            else -> if (ch == '\t' || ch.code >= 32) append(ch)
        }
    }

    private fun escapeHtml(s: String): String = buildString(s.length + 16) {
        for (ch in s) when (ch) {
            '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;"); '"' -> append("&quot;")
            else -> append(ch)
        }
    }

    private fun readZip(file: File): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        try {
            ZipInputStream(FileInputStream(file)).use { zin ->
                while (true) {
                    val e = zin.nextEntry ?: break
                    if (!e.isDirectory) map[e.name] = zin.readBytes()
                }
            }
        } catch (e: Exception) {
            throw ToolException("Не удалось прочитать файл «${file.name}»: ${e.message ?: "повреждён"}")
        }
        if (map.isEmpty()) throw ToolException("Файл «${file.name}» пуст или повреждён.")
        return map
    }

    private fun writeZip(file: File, entries: List<Pair<String, ByteArray>>) {
        file.outputStream().use { fos ->
            ZipOutputStream(fos).use { zos ->
                for ((name, data) in entries) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(data)
                    zos.closeEntry()
                }
            }
        }
    }

    private fun writeSimpleXlsx(file: File, rows: List<List<String>>) {
        val sheet = StringBuilder()
        sheet.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
        sheet.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
        rows.forEachIndexed { r, row ->
            sheet.append("<row r=\"").append(r + 1).append("\">")
            row.forEachIndexed { c, value ->
                val ref = columnName(c) + (r + 1)
                sheet.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                    .append(escapeXml(value)).append("</t></is></c>")
            }
            sheet.append("</row>")
        }
        sheet.append("</sheetData></worksheet>")
        val contentTypes = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
            "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" +
            "</Types>"
        val rels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
            "</Relationships>"
        val workbook = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
            "<sheets><sheet name=\"Лист1\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>"
        val wbRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
            "</Relationships>"
        writeZip(file, listOf(
            "[Content_Types].xml" to contentTypes.toByteArray(Charsets.UTF_8),
            "_rels/.rels" to rels.toByteArray(Charsets.UTF_8),
            "xl/workbook.xml" to workbook.toByteArray(Charsets.UTF_8),
            "xl/_rels/workbook.xml.rels" to wbRels.toByteArray(Charsets.UTF_8),
            "xl/worksheets/sheet1.xml" to sheet.toString().toByteArray(Charsets.UTF_8)
        ))
    }

    private fun columnName(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.insert(0, ('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private fun localName(n: String?): String = (n ?: "").substringAfter(':')

    private fun parseDocxParagraphs(xml: ByteArray): List<String> {
        val out = ArrayList<String>()
        val p = Xml.newPullParser()
        p.setInput(ByteArrayInputStream(xml), "UTF-8")
        val sb = StringBuilder()
        var inT = false
        var depthP = 0
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (localName(p.name)) {
                    "p" -> {
                        if (depthP == 0) sb.setLength(0)
                        depthP++
                    }
                    "t" -> inT = true
                    "br" -> sb.append('\n')
                    "tab" -> sb.append('\t')
                }
                XmlPullParser.TEXT -> if (inT && depthP > 0) sb.append(p.text ?: "")
                XmlPullParser.END_TAG -> when (localName(p.name)) {
                    "t" -> inT = false
                    "p" -> {
                        depthP--
                        if (depthP == 0) { out.add(sb.toString()); sb.setLength(0) }
                    }
                }
            }
            ev = p.next()
        }
        return out
    }

    private fun parsePptxText(xml: ByteArray): List<String> {
        val out = ArrayList<String>()
        val p = Xml.newPullParser()
        p.setInput(ByteArrayInputStream(xml), "UTF-8")
        val sb = StringBuilder()
        var inT = false
        var depthP = 0
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (localName(p.name)) {
                    "p" -> { if (depthP == 0) sb.setLength(0); depthP++ }
                    "t" -> inT = true
                    "br" -> sb.append('\n')
                }
                XmlPullParser.TEXT -> if (inT) sb.append(p.text ?: "")
                XmlPullParser.END_TAG -> when (localName(p.name)) {
                    "t" -> inT = false
                    "p" -> { depthP--; if (depthP == 0) { out.add(sb.toString()); sb.setLength(0) } }
                }
            }
            ev = p.next()
        }
        return out
    }

    private fun parseXlsxRows(zip: Map<String, ByteArray>): List<List<String>> {
        val shared = ArrayList<String>()
        zip["xl/sharedStrings.xml"]?.let { bytes ->
            val p = Xml.newPullParser()
            p.setInput(ByteArrayInputStream(bytes), "UTF-8")
            val sb = StringBuilder()
            var inSi = 0
            var inT = false
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> when (localName(p.name)) {
                        "si" -> { inSi++; sb.setLength(0) }
                        "t" -> inT = true
                    }
                    XmlPullParser.TEXT -> if (inT) sb.append(p.text ?: "")
                    XmlPullParser.END_TAG -> when (localName(p.name)) {
                        "t" -> inT = false
                        "si" -> { if (inSi > 0) { shared.add(sb.toString()); sb.setLength(0) }; inSi = max(0, inSi - 1) }
                    }
                }
                ev = p.next()
            }
        }
        val sheetName = "xl/worksheets/sheet1.xml".takeIf { zip.containsKey(it) }
            ?: zip.keys.filter { Regex("^xl/worksheets/sheet\\d+\\.xml$").matches(it) }.minByOrNull { it.length }
            ?: throw ToolException("В книге Excel не найден лист.")
        val rows = ArrayList<List<String>>()
        val p = Xml.newPullParser()
        p.setInput(ByteArrayInputStream(zip[sheetName]!!), "UTF-8")
        var curRow: ArrayList<String>? = null
        var cellCol = 0
        var cellType = ""
        var cellVal = StringBuilder()
        var inV = false
        var inT = false
        var inIs = false
        var ev = p.eventType
        fun endCell() {
            val row = curRow ?: return
            while (row.size <= cellCol) row.add("")
            row[cellCol] = cellVal.toString().trimEnd()
            cellVal = StringBuilder()
        }
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (localName(p.name)) {
                    "row" -> curRow = ArrayList()
                    "c" -> {
                        val ref = p.getAttributeValue(null, "r") ?: ""
                        var idx = 0
                        var k = 0
                        while (k < ref.length && ref[k].isLetter()) {
                            idx = idx * 26 + (ref[k].uppercaseChar() - 'A' + 1); k++
                        }
                        cellCol = max(0, idx - 1)
                        cellType = p.getAttributeValue(null, "t") ?: ""
                        cellVal = StringBuilder()
                    }
                    "v" -> inV = true
                    "is" -> inIs = true
                    "t" -> inT = true
                }
                XmlPullParser.TEXT -> {
                    if (inV || (inT && inIs)) cellVal.append(p.text ?: "")
                }
                XmlPullParser.END_TAG -> when (localName(p.name)) {
                    "v" -> { inV = false; if (cellType == "s") { cellVal.toString().trim().toIntOrNull()?.let { idx -> cellVal = StringBuilder(shared.getOrNull(idx) ?: "") } } }
                    "t" -> inT = false
                    "is" -> inIs = false
                    "c" -> endCell()
                    "row" -> { curRow?.let { rows.add(it) }; curRow = null }
                }
            }
            ev = p.next()
        }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    // ───────────────────────── форматирование даты (для колонтитулов не используется, но оставлено для расширений) ─────────────────────────

    @Suppress("unused")
    private fun today(): String = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())
}
