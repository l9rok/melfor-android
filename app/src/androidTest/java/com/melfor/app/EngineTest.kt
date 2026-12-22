package com.melfor.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.melfor.app.audio.AudioData
import com.melfor.app.audio.AudioEngine
import com.melfor.app.audio.AudioTools
import com.melfor.app.tools.ArchiveTools
import com.melfor.app.tools.ImageTools
import com.melfor.app.tools.PdfTools
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class EngineTest {

    private lateinit var ctx: Context

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(ctx)
    }

    private fun workDir(name: String): File =
        File(ctx.cacheDir, "unit_$name").apply { deleteRecursively(); mkdirs() }

    private fun sine(sec: Double, freq: Double = 440.0, sr: Int = 44100, channels: Int = 2): AudioData {
        val n = (sec * sr).toInt()
        return AudioData(Array(channels) { c -> FloatArray(n) { i -> (0.4 * sin(2 * PI * freq * i / sr + c * 0.3)).toFloat() } }, sr)
    }

    private fun input(f: File) = InputFile(f, f.name)

    // ───────────── аудио ─────────────

    @Test
    fun audioWavM4aAndDecode() {
        val dir = workDir("audio")
        val wav = File(dir, "tone.wav")
        AudioEngine.writeWav(wav, sine(2.0))
        val dec = AudioEngine.decode(ctx, wav)
        assertEquals(2.0, dec.durationSec, 0.05)
        assertEquals(2, dec.channelCount)
        assertEquals(44100, dec.sampleRate)

        val m4a = File(dir, "tone.m4a")
        AudioEngine.writeM4a(m4a, sine(2.0), 128000)
        assertTrue("m4a size=" + m4a.length(), m4a.length() > 4000)
        val dec2 = AudioEngine.decode(ctx, m4a)
        assertEquals(2.0, dec2.durationSec, 0.35)
        assertTrue(dec2.frames > 0)
    }

    @Test
    fun audioToolsWork() {
        val dir = workDir("audio_tools")
        val wav = File(dir, "voice.wav")
        AudioEngine.writeWav(wav, sine(4.0))
        val out = File(dir, "out").apply { mkdirs() }
        val base = mapOf("format" to "wav")

        val trim = AudioTools.run("audio.trim", ctx, listOf(input(wav)), base + mapOf("start" to "0:01", "end" to "0:03", "fade_in" to "0.3", "fade_out" to "0.5"), out)
        assertEquals(1, trim.size)
        assertEquals(2.0, AudioEngine.decode(ctx, trim[0].file).durationSec, 0.08)

        val vol = AudioTools.run("audio.volume", ctx, listOf(input(wav)), base + mapOf("volume" to "150"), out)
        val dv = AudioEngine.decode(ctx, vol[0].file)
        assertTrue(abs(dv.channels[0][1000]) > abs(sine(4.0).channels[0][1000]) * 1.2)

        val fast = AudioTools.run("audio.speed", ctx, listOf(input(wav)), base + mapOf("speed" to "2"), out)
        assertEquals(2.0, AudioEngine.decode(ctx, fast[0].file).durationSec, 0.25)

        val slow = AudioTools.run("audio.speed", ctx, listOf(input(wav)), base + mapOf("speed" to "0.5"), out)
        assertEquals(8.0, AudioEngine.decode(ctx, slow[0].file).durationSec, 0.6)

        val pitch = AudioTools.run("audio.pitch", ctx, listOf(input(wav)), base + mapOf("semitones" to "4"), out)
        assertEquals(4.0, AudioEngine.decode(ctx, pitch[0].file).durationSec, 0.4)

        val eq = AudioTools.run("audio.eq", ctx, listOf(input(wav)), base + mapOf("preset" to "bass"), out)
        assertEquals(4.0, AudioEngine.decode(ctx, eq[0].file).durationSec, 0.1)

        val rev = AudioTools.run("audio.reverse", ctx, listOf(input(wav)), base, out)
        assertEquals(4.0, AudioEngine.decode(ctx, rev[0].file).durationSec, 0.1)

        val join = AudioTools.run("audio.join", ctx, listOf(input(wav), input(wav)), base + mapOf("crossfade" to "0.5"), out)
        assertEquals(7.5, AudioEngine.decode(ctx, join[0].file).durationSec, 0.15)

        val m4aOut = AudioTools.run("audio.convert", ctx, listOf(input(wav)), mapOf("format" to "m4a", "bitrate" to "128", "channels" to "mono"), out)
        assertTrue(m4aOut[0].name.endsWith(".m4a"))
        assertEquals(4.0, AudioEngine.decode(ctx, m4aOut[0].file).durationSec, 0.35)

        val rec = AudioTools.finishRecording(sine(2.0, channels = 1), mapOf("format" to "wav", "trim_silence" to "false"), out, "rec")
        assertTrue(rec.file.length() > 1000)
    }

    // ───────────── изображения ─────────────

    @Test
    fun imageConvert() {
        val dir = workDir("image")
        val src = File(dir, "pic.png")
        val bmp = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(200, 90, 40))
        src.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val out = File(dir, "out").apply { mkdirs() }
        val res = ImageTools.convert(ctx, listOf(input(src)), mapOf("format" to "jpg", "quality" to "85", "width" to "60"), out)
        assertEquals(1, res.size)
        val dec = ImageTools.decode(res[0].file)
        assertEquals(60, dec.width)
        assertEquals(40, dec.height)
        val webp = ImageTools.convert(ctx, listOf(input(src)), mapOf("format" to "webp", "quality" to "80", "width" to "0"), out)
        assertTrue(webp[0].file.length() > 50)
    }

    // ───────────── архивы ─────────────

    @Test
    fun archiveConvertAndExtract() {
        val dir = workDir("archive")
        val zip = File(dir, "a.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("hello.txt")); z.write("hello melfor".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("sub/readme.md")); z.write("# test".toByteArray()); z.closeEntry()
        }
        val out = File(dir, "out").apply { mkdirs() }
        val tarGz = ArchiveTools.convert(ctx, listOf(input(zip)), mapOf("format" to "tar.gz"), out)
        assertTrue(tarGz[0].name.endsWith(".tar.gz"))
        val entries = ArchiveTools.readArchive(tarGz[0].file)
        assertEquals(2, entries.size)
        assertTrue(entries.any { it.name == "hello.txt" && String(it.data) == "hello melfor" })
        val extracted = ArchiveTools.extract(ctx, listOf(input(tarGz[0].file)), emptyMap(), out)
        ZipInputStream(extracted[0].file.inputStream()).use { zin ->
            val names = ArrayList<String>()
            while (true) { val e = zin.nextEntry ?: break; if (!e.isDirectory) names.add(e.name) }
            assertEquals(2, names.size)
        }
        val back = ArchiveTools.convert(ctx, listOf(input(tarGz[0].file)), mapOf("format" to "zip"), out)
        assertTrue(back[0].name.endsWith(".zip"))
    }

    // ───────────── PDF ─────────────

    private fun makePdf(file: File, pages: Int, text: String = "Melfor test page") {
        val doc = PDDocument()
        for (i in 0 until pages) {
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 14f)
                cs.newLineAtOffset(50f, 780f)
                cs.showText("$text ${i + 1}")
                cs.endText()
            }
        }
        doc.save(file)
        doc.close()
    }

    private fun pdfPages(file: File, password: String? = null): Int {
        val d = if (password == null) PDDocument.load(file) else PDDocument.load(file, password)
        d.use { return it.numberOfPages }
    }

    private fun pdfText(file: File, password: String? = null): String {
        val d = if (password == null) PDDocument.load(file) else PDDocument.load(file, password)
        d.use { return PDFTextStripper().getText(it) }
    }

    private fun zipCount(file: File): Int {
        var n = 0
        ZipInputStream(file.inputStream()).use { z ->
            while (true) { val e = z.nextEntry ?: break; if (!e.isDirectory) n++ }
        }
        return n
    }

    private fun readZipEntries(file: File): Map<String, ByteArray> {
        val map = LinkedHashMap<String, ByteArray>()
        ZipInputStream(file.inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (!e.isDirectory) map[e.name] = z.readBytes()
            }
        }
        return map
    }

    private fun docxFile(file: File, text: String) {
        ZipOutputStream(file.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("[Content_Types].xml"))
            z.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>".toByteArray())
            z.putNextEntry(ZipEntry("word/document.xml"))
            z.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?><w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body><w:p><w:r><w:t>Привет, это документ Melfor.</w:t></w:r></w:p><w:p><w:r><w:t>Второй абзац текста.</w:t></w:r></w:p></w:body></w:document>").toByteArray(Charsets.UTF_8))
            z.closeEntry()
        }
    }

    private fun xlsxFile(file: File) {
        ZipOutputStream(file.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            z.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?><sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" count=\"4\" uniqueCount=\"4\"><si><t>Имя</t></si><si><t>Сумма</t></si><si><t>Яблоки</t></si><si><t>42</t></si></sst>".toByteArray(Charsets.UTF_8))
            z.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            z.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData><row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c></row><row r=\"2\"><c r=\"A2\" t=\"s\"><v>2</v></c><c r=\"B2\" t=\"s\"><v>3</v></c></row></sheetData></worksheet>".toByteArray(Charsets.UTF_8))
            z.closeEntry()
        }
    }

    private fun pptxFile(file: File) {
        ZipOutputStream(file.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("ppt/slides/slide1.xml"))
            z.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?><p:sld xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\"><p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>Слайд Melfor</a:t></a:r></a:p><a:p><a:r><a:t>Первый пункт</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld></p:sld>".toByteArray(Charsets.UTF_8))
            z.closeEntry()
        }
    }

    @Test
    fun pdfCoreOperations() {
        val dir = workDir("pdf_core")
        val out = File(dir, "out").apply { mkdirs() }
        val p1 = File(dir, "one.pdf").also { makePdf(it, 2, "First doc") }
        val p2 = File(dir, "two.pdf").also { makePdf(it, 3, "Second doc") }

        val merged = PdfTools.run(ctx, "pdf.merge", listOf(input(p1), input(p2)), emptyMap(), out)
        assertEquals(5, pdfPages(merged[0].file))
        assertTrue(pdfText(merged[0].file).contains("Second doc 3"))

        val single = PdfTools.run(ctx, "pdf.split", listOf(input(p2)), mapOf("mode" to "single", "pages" to "1-2"), out)
        assertEquals(2, pdfPages(single[0].file))
        val sep = PdfTools.run(ctx, "pdf.split", listOf(input(p2)), mapOf("mode" to "separate", "pages" to ""), out)
        assertTrue(sep[0].name.endsWith(".zip"))
        assertEquals(3, zipCount(sep[0].file))

        val rot = PdfTools.run(ctx, "pdf.rotate", listOf(input(p1)), mapOf("pages" to "1", "angle" to "90"), out)
        PDDocument.load(rot[0].file).use { d -> assertEquals(90, d.getPage(0).rotation); assertEquals(0, d.getPage(1).rotation) }

        val num = PdfTools.run(ctx, "pdf.page_numbers", listOf(input(p1)), mapOf("position" to "bottom-center", "skip_first" to "true", "start" to "1", "format" to "page_n_of_m"), out)
        assertTrue(pdfText(num[0].file).contains("1"))

        val comp = PdfTools.run(ctx, "pdf.compress", listOf(input(p1)), emptyMap(), out)
        assertEquals(2, pdfPages(comp[0].file))

        val prot = PdfTools.run(ctx, "pdf.protect", listOf(input(p1)), mapOf("password" to "melfor123"), out)
        var failed = false
        try { PDDocument.load(prot[0].file).close() } catch (e: Exception) { failed = true }
        assertTrue("PDF должен требовать пароль", failed)
        assertEquals(2, pdfPages(prot[0].file, "melfor123"))
        val unl = PdfTools.run(ctx, "pdf.unlock", listOf(input(prot[0].file)), mapOf("password" to "melfor123"), out)
        assertEquals(2, pdfPages(unl[0].file))
    }

    @Test
    fun pdfConvertOperations() {
        val dir = workDir("pdf_conv")
        val out = File(dir, "out").apply { mkdirs() }
        val pdf = File(dir, "doc.pdf").also { makePdf(it, 2, "Melfor page") }

        val jpg = PdfTools.run(ctx, "pdf.to_jpg", listOf(input(pdf)), mapOf("dpi" to "96"), out)
        assertTrue(jpg[0].name.endsWith(".zip"))
        assertEquals(2, zipCount(jpg[0].file))
        val png = PdfTools.run(ctx, "pdf.to_png", listOf(input(pdf)), mapOf("dpi" to "96"), out)
        assertEquals(2, zipCount(png[0].file))

        val html = PdfTools.run(ctx, "pdf.to_html", listOf(input(pdf)), emptyMap(), out)
        assertTrue(html[0].file.readText().contains("Melfor page 1"))
        val word = PdfTools.run(ctx, "pdf.to_word", listOf(input(pdf)), emptyMap(), out)
        val wordEntries = readZipEntries(word[0].file)
        val wordDoc = wordEntries["word/document.xml"]
        assertNotNull("word/document.xml", wordDoc)
        val wordXml = String(wordDoc!!, Charsets.UTF_8)
        assertTrue(wordXml.contains("Melfor page 2"))
        val excel = PdfTools.run(ctx, "pdf.to_excel", listOf(input(pdf)), emptyMap(), out)
        val sheetEntry = readZipEntries(excel[0].file)["xl/worksheets/sheet1.xml"]
        assertNotNull("sheet1.xml", sheetEntry)
        val sheet = String(sheetEntry!!, Charsets.UTF_8)
        assertTrue(sheet.contains("Melfor page 1"))

        // JPG → PDF
        val img = File(dir, "pic.jpg")
        val bmp = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(40, 120, 220))
        img.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val fromJpg = PdfTools.run(ctx, "pdf.jpg_to_pdf", listOf(input(img), input(img)), mapOf("size" to "a4", "orientation" to "auto", "margin" to "medium"), out)
        assertEquals(2, pdfPages(fromJpg[0].file))

        // DOCX → PDF
        val docx = File(dir, "doc.docx").also { docxFile(it, "") }
        val fromDocx = PdfTools.run(ctx, "pdf.doc_to_pdf", listOf(input(docx)), emptyMap(), out)
        assertTrue(pdfPages(fromDocx[0].file) >= 1)
        val t = pdfText(fromDocx[0].file)
        assertTrue("docx text: $t", t.contains("Привет"))
        assertTrue(t.contains("Второй абзац"))

        // XLSX → PDF
        val xlsx = File(dir, "sheet.xlsx").also { xlsxFile(it) }
        val fromXlsx = PdfTools.run(ctx, "pdf.xls_to_pdf", listOf(input(xlsx)), emptyMap(), out)
        assertTrue(pdfPages(fromXlsx[0].file) >= 1)
        assertTrue(pdfText(fromXlsx[0].file).let { it.contains("Яблоки") || it.contains("42") })

        // PPTX → PDF
        val pptx = File(dir, "slides.pptx").also { pptxFile(it) }
        val fromPptx = PdfTools.run(ctx, "pdf.ppt_to_pdf", listOf(input(pptx)), emptyMap(), out)
        assertTrue(pdfPages(fromPptx[0].file) >= 1)
        assertTrue(pdfText(fromPptx[0].file).contains("Слайд Melfor"))
    }
}
