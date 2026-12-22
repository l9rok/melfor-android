package com.melfor.app

import androidx.annotation.DrawableRes

/** Соответствие инструментов и разделов векторным иконкам из res/drawable. */
object Icons {
    @DrawableRes
    fun tool(id: String): Int = when (id) {
        "video.tts" -> R.drawable.ic_speech
        "video.webcam" -> R.drawable.ic_webcam
        "audio.editor" -> R.drawable.ic_studio
        "audio.trim" -> R.drawable.ic_scissors
        "audio.volume" -> R.drawable.ic_volume
        "audio.speed" -> R.drawable.ic_gauge
        "audio.pitch" -> R.drawable.ic_pitch
        "audio.eq" -> R.drawable.ic_sliders
        "audio.reverse" -> R.drawable.ic_rewind
        "audio.record" -> R.drawable.ic_mic
        "audio.join" -> R.drawable.ic_join
        "audio.convert" -> R.drawable.ic_wave
        "convert.image" -> R.drawable.ic_image
        "convert.archive" -> R.drawable.ic_archive
        "convert.extract" -> R.drawable.ic_extract
        "pdf.merge" -> R.drawable.ic_merge
        "pdf.split" -> R.drawable.ic_split
        "pdf.compress" -> R.drawable.ic_compress
        "pdf.protect" -> R.drawable.ic_lock
        "pdf.unlock" -> R.drawable.ic_unlock
        "pdf.rotate" -> R.drawable.ic_rotate
        "pdf.page_numbers" -> R.drawable.ic_hash
        "pdf.to_word" -> R.drawable.ic_doc
        "pdf.to_excel" -> R.drawable.ic_sheet
        "pdf.to_jpg", "pdf.to_png" -> R.drawable.ic_image
        "pdf.to_html" -> R.drawable.ic_code
        "pdf.doc_to_pdf", "pdf.jpg_to_pdf", "pdf.xls_to_pdf", "pdf.ppt_to_pdf", "pdf.png_to_pdf" -> R.drawable.ic_pdf
        else -> R.drawable.ic_doc
    }

    @DrawableRes
    fun cat(cat: Cat): Int = when (cat) {
        Cat.VIDEO -> R.drawable.ic_cat_video
        Cat.AUDIO -> R.drawable.ic_wave
        Cat.PDF -> R.drawable.ic_pdf
        Cat.CONVERTERS -> R.drawable.ic_cat_converters
    }
}
