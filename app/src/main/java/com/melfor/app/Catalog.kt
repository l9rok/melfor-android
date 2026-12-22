package com.melfor.app

enum class Cat(val id: String, val title: String, val section: String) {
    VIDEO("video", "Видео", "Видео инструменты"),
    AUDIO("audio", "Аудио", "Аудио инструменты"),
    PDF("pdf", "PDF", "Инструменты PDF"),
    CONVERTERS("converters", "Конвертеры", "Конвертеры")
}

enum class InputKind { NONE, SINGLE, MULTI }

enum class OptType { TEXT, NUMBER, SELECT, CHECKBOX }

data class Opt(
    val key: String,
    val label: String,
    val type: OptType = OptType.TEXT,
    val def: String = "",
    val choices: List<Pair<String, String>> = emptyList(),
    val help: String? = null,
    val placeholder: String? = null
)

enum class Special { EDITOR, RECORDER, CAMERA, TTS }

data class Tool(
    val id: String,
    val cat: Cat,
    val name: String,
    val tagline: String,
    val about: String,
    val input: InputKind = InputKind.NONE,
    val inputLabel: String = "Файл",
    val mime: List<String> = listOf("*/*"),
    val options: List<Opt> = emptyList(),
    val special: Special? = null,
    val group: String = ""
)

private fun opt(key: String, label: String, type: OptType = OptType.TEXT, def: String = "", choices: List<Pair<String, String>> = emptyList(), help: String? = null, placeholder: String? = null) =
    Opt(key, label, type, def, choices, help, placeholder)

private val FMT_AUDIO = listOf("m4a" to "M4A (AAC)", "wav" to "WAV")
private val BITRATES = listOf("128" to "128 кбит/с", "192" to "192 кбит/с", "256" to "256 кбит/с", "320" to "320 кбит/с")
private val NOISE = listOf("audio/*", "video/*")

private fun audioOut() = listOf(
    opt("format", "Формат", OptType.SELECT, "m4a", FMT_AUDIO),
    opt("bitrate", "Качество", OptType.SELECT, "192", BITRATES)
)

object Catalog {

    val tools: List<Tool> = listOf(
        // ───────────── Аудио ─────────────
        Tool("audio.editor", Cat.AUDIO, "Аудиоредактор",
            "Волна, выделение, обрезка и эффекты",
            "Мини-студия: загрузите трек, выделите фрагмент на волне и обрежьте или вырежьте его. Можно менять громкость, добавлять плавные края, реверс и отменять шаги.",
            special = Special.EDITOR),
        Tool("audio.trim", Cat.AUDIO, "Обрезать аудио",
            "Оставьте нужный фрагмент и добавьте плавные края",
            "Обрезает трек по времени, умеет извлекать звук из видео, делает плавное начало и затухание.",
            InputKind.SINGLE, "Аудио или видео", NOISE, listOf(
                opt("start", "Начало", placeholder = "0:00"),
                opt("end", "Конец", placeholder = "до конца", help = "Формат м:сс или секунды. Пусто — до конца."),
                opt("fade_in", "Плавное начало, с", OptType.NUMBER, "0"),
                opt("fade_out", "Плавное затухание, с", OptType.NUMBER, "0")
            ) + audioOut()),
        Tool("audio.volume", Cat.AUDIO, "Изменить громкость", "Сделайте трек громче или тише",
            "Меняет громкость от 0 до 500%.",
            InputKind.SINGLE, "Аудиофайл", NOISE, listOf(
                opt("volume", "Громкость, %", OptType.NUMBER, "100",
                    help = "100% — как было, 200% — вдвое громче.")
            ) + audioOut()),
        Tool("audio.speed", Cat.AUDIO, "Изменить скорость", "Темп без изменения тона",
            "Ускоряет или замедляет трек (0.25–4×), сохраняя высоту голоса.",
            InputKind.SINGLE, "Аудиофайл", NOISE, listOf(
                opt("speed", "Скорость, ×", OptType.NUMBER, "1.5")
            ) + audioOut()),
        Tool("audio.pitch", Cat.AUDIO, "Высота тона", "Смените тональность, не меняя темп",
            "Сдвигает высоту звука на указанное число полутонов (от −12 до +12).",
            InputKind.SINGLE, "Аудиофайл", NOISE, listOf(
                opt("semitones", "Смещение, полутонов", OptType.NUMBER, "2",
                    help = "+2 — выше, −2 — ниже. 12 полутонов = октава.")
            ) + audioOut()),
        Tool("audio.eq", Cat.AUDIO, "Эквалайзер", "Шесть полос и пресеты",
            "Регулирует низкие, средние и высокие частоты от −12 до +12 дБ. Выберите пресет или настройте полосы вручную.",
            InputKind.SINGLE, "Аудиофайл", NOISE, listOf(
                opt("preset", "Пресет", OptType.SELECT, "custom", listOf(
                    "custom" to "Свои полосы", "bass" to "Бас", "voice" to "Голос", "bright" to "Ярче",
                    "rock" to "Рок", "pop" to "Поп", "jazz" to "Джаз", "classical" to "Классика", "club" to "Клуб")),
                opt("b60", "60 Гц, дБ", OptType.NUMBER, "0"),
                opt("b170", "170 Гц, дБ", OptType.NUMBER, "0"),
                opt("b350", "350 Гц, дБ", OptType.NUMBER, "0"),
                opt("b1000", "1 кГц, дБ", OptType.NUMBER, "0"),
                opt("b3500", "3.5 кГц, дБ", OptType.NUMBER, "0"),
                opt("b10000", "10 кГц, дБ", OptType.NUMBER, "0")
            ) + audioOut()),
        Tool("audio.reverse", Cat.AUDIO, "Реверс аудио", "Трек задом наперёд",
            "Разворачивает аудиозапись в обратном направлении.",
            InputKind.SINGLE, "Аудиофайл", NOISE, audioOut()),
        Tool("audio.record", Cat.AUDIO, "Запись звука", "Диктофон с микрофона",
            "Записывает голос с микрофона телефона, убирает тишину по краям (по желанию) и сохраняет в M4A или WAV.",
            special = Special.RECORDER, options = listOf(
                opt("trim_silence", "Удалить тишину по краям", OptType.CHECKBOX, "true")
            ) + audioOut()),
        Tool("audio.join", Cat.AUDIO, "Объединить аудио", "Склейте несколько треков с кроссфейдом",
            "Соединяет аудиофайлы в одну композицию; можно включить плавный переход между треками.",
            InputKind.MULTI, "Аудиофайлы", NOISE, listOf(
                opt("crossfade", "Кроссфейд, с", OptType.NUMBER, "0",
                    help = "0 — простая склейка; 1–3 с — плавное перетекание.")
            ) + audioOut()),
        Tool("audio.convert", Cat.CONVERTERS, "Аудио конвертер", "M4A (AAC) и WAV, звук из видео",
            "Конвертирует аудио и видео в M4A или WAV: битрейт, моно/стерео, плавные края и реверс. Подходит для пакетной обработки.",
            InputKind.MULTI, "Аудио- или видеофайлы", NOISE, listOf(
                opt("format", "Формат", OptType.SELECT, "m4a", FMT_AUDIO),
                opt("bitrate", "Битрейт", OptType.SELECT, "192", BITRATES),
                opt("channels", "Каналы", OptType.SELECT, "keep", listOf("keep" to "Как в исходном", "mono" to "Моно")),
                opt("fade_in", "Плавное начало, с", OptType.NUMBER, "0"),
                opt("fade_out", "Плавное затухание, с", OptType.NUMBER, "0"),
                opt("reverse", "Реверс", OptType.CHECKBOX, "false")
            )),

        // ───────────── Видео (мобильные) ─────────────
        Tool("video.tts", Cat.VIDEO, "Синтез речи", "Текст → озвучка голосом системы",
            "Превращает текст в речь с помощью системного движка озвучивания Android (Google TTS или другой установленный). Готовое аудио можно сохранить или отправить.",
            special = Special.TTS),
        Tool("video.webcam", Cat.VIDEO, "Запись видео", "Камера телефона: видео и фото",
            "Открывает камеру устройства и записывает видео. Готовый ролик можно сохранить в галерею или отправить в другое приложение.",
            special = Special.CAMERA),

        // ───────────── Конвертеры: изображения и архивы ─────────────
        Tool("convert.image", Cat.CONVERTERS, "Конвертер изображений", "JPG, PNG и WebP",
            "Переводит изображения между JPG, PNG и WebP: качество и ширина в пикселях. Можно обрабатывать несколько файлов сразу.",
            InputKind.MULTI, "Изображения", listOf("image/*"), listOf(
                opt("format", "Формат результата", OptType.SELECT, "jpg", listOf("jpg" to "JPG", "png" to "PNG", "webp" to "WebP")),
                opt("quality", "Качество (1–100)", OptType.NUMBER, "90"),
                opt("width", "Ширина, px (0 — исходная)", OptType.NUMBER, "0")
            )),
        Tool("convert.archive", Cat.CONVERTERS, "Конвертер архивов", "ZIP, TAR и TAR.GZ",
            "Перепаковывает архивы ZIP, TAR и TAR.GZ (в том числе .tgz) в другой формат.",
            InputKind.MULTI, "Архивы", listOf("*/*"), listOf(
                opt("format", "Формат результата", OptType.SELECT, "zip", listOf("zip" to "ZIP", "tar" to "TAR", "tar.gz" to "TAR.GZ"))
            )),
        Tool("convert.extract", Cat.CONVERTERS, "Разархиватор", "Распакуйте ZIP, TAR или TAR.GZ",
            "Распаковывает архив и складывает всё содержимое в один ZIP, который можно сохранить или отправить.",
            InputKind.MULTI, "Архивы", listOf("*/*"), listOf(
                opt("password", "Пароль (если нужен)", placeholder = "необязательно")
            )),

        // ───────────── PDF ─────────────
        Tool("pdf.merge", Cat.PDF, "Объединить", "Несколько PDF в один файл",
            "Соединяет выбранные PDF-документы в один в порядке списка.",
            InputKind.MULTI, "PDF-файлы", listOf("application/pdf")),
        Tool("pdf.split", Cat.PDF, "Разделить", "Выбранные страницы или каждый лист отдельно",
            "Извлекает выбранные страницы в один PDF или делит документ на отдельные файлы.",
            InputKind.SINGLE, "PDF-файл", listOf("application/pdf"), listOf(
                opt("mode", "Режим", OptType.SELECT, "single", listOf("single" to "Один PDF из страниц", "separate" to "Отдельные файлы")),
                opt("pages", "Страницы", placeholder = "1-3, 5", help = "Номера через запятую, диапазоны через дефис. Пусто — все страницы.")
            )),
        Tool("pdf.compress", Cat.PDF, "Сжать", "Уменьшить размер PDF",
            "Пересохраняет документ с максимальным сжатием потоков и очисткой неиспользуемых объектов. Показывает размер до и после.",
            InputKind.SINGLE, "PDF-файл", listOf("application/pdf")),
        Tool("pdf.protect", Cat.PDF, "Защитить", "Пароль и шифрование AES",
            "Устанавливает пароль на открытие PDF-файла (шифрование AES-128).",
            InputKind.SINGLE, "PDF-файл", listOf("application/pdf"), listOf(
                opt("password", "Пароль", placeholder = "обязательно")
            )),
        Tool("pdf.unlock", Cat.PDF, "Снять защиту", "Убрать пароль из PDF",
            "Снимает пароль и шифрование с защищённого документа. Понадобится пароль.",
            InputKind.SINGLE, "PDF-файл", listOf("application/pdf"), listOf(
                opt("password", "Пароль", placeholder = "если файл защищён")
            )),
        Tool("pdf.rotate", Cat.PDF, "Повернуть", "Отдельные страницы или все сразу",
            "Поворачивает выбранные страницы PDF на 90, 180 или 270 градусов.",
            InputKind.SINGLE, "PDF-файл", listOf("application/pdf"), listOf(
                opt("pages", "Страницы", placeholder = "пусто — все"),
                opt("angle", "Угол", OptType.SELECT, "90", listOf("90" to "90°", "180" to "180°", "270" to "270°"))
            )),
        Tool("pdf.page_numbers", Cat.PDF, "Номера страниц", "Пронумеровать документ",
            "Добавляет нумерацию страниц: положение, стартовый номер и формат.",
            InputKind.SINGLE, "PDF-файл", listOf("application/pdf"), listOf(
                opt("position", "Положение", OptType.SELECT, "bottom-center", listOf(
                    "top-left" to "Сверху слева", "top-center" to "Сверху по центру", "top-right" to "Сверху справа",
                    "bottom-left" to "Снизу слева", "bottom-center" to "Снизу по центру", "bottom-right" to "Снизу справа")),
                opt("skip_first", "Не нумеровать первую страницу", OptType.CHECKBOX, "true"),
                opt("start", "Начальный номер", OptType.NUMBER, "1"),
                opt("format", "Формат", OptType.SELECT, "n", listOf("n" to "1, 2, 3…", "page_n" to "Страница N", "page_n_of_m" to "Страница N из M"))
            )),
        Tool("pdf.to_jpg", Cat.PDF, "PDF в JPG", "Страницы PDF в картинках JPG",
            "Рендерит каждую страницу PDF в JPG. Если страниц несколько, результат приходит одним ZIP-архивом.",
            InputKind.SINGLE, "PDF-файл", listOf("application/pdf"), listOf(
                opt("dpi", "Качество (DPI)", OptType.SELECT, "150", listOf("96" to "96 — быстрее", "150" to "150 — стандарт", "200" to "200 — чётче"))
            )),
        Tool("pdf.to_png", Cat.PDF, "PDF в PNG", "Страницы PDF в PNG",
            "Рендерит каждую страницу PDF в PNG без потерь. Несколько страниц — одним ZIP-архивом.",
            InputKind.SINGLE, "PDF-файл", listOf("application/pdf"), listOf(
                opt("dpi", "Качество (DPI)", OptType.SELECT, "150", listOf("96" to "96 — быстрее", "150" to "150 — стандарт", "200" to "200 — чётче"))
            )),
        Tool("pdf.to_html", Cat.PDF, "PDF в HTML", "Текст PDF в веб-страницу",
            "Извлекает текст PDF и сохраняет его в виде HTML-страницы с разбивкой по страницам.",
            InputKind.SINGLE, "PDF-файл", listOf("application/pdf")),
        Tool("pdf.to_word", Cat.PDF, "PDF в Word", "Текст PDF в документ DOCX",
            "Извлекает текст из PDF и создаёт документ Word (DOCX) с разбивкой по страницам.",
            InputKind.SINGLE, "PDF-файл", listOf("application/pdf")),
        Tool("pdf.to_excel", Cat.PDF, "PDF в Excel", "Текст PDF в таблицу XLSX",
            "Извлекает строки текста из PDF и сохраняет их в таблицу Excel (XLSX), по строке на ячейку.",
            InputKind.SINGLE, "PDF-файл", listOf("application/pdf")),
        Tool("pdf.doc_to_pdf", Cat.PDF, "Word в PDF", "DOCX в PDF",
            "Преобразует документ Word (.docx) в PDF: абзацы, заголовки и текст с кириллицей.",
            InputKind.SINGLE, "Документ Word (.docx)", listOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/octet-stream")),
        Tool("pdf.xls_to_pdf", Cat.PDF, "Excel в PDF", "XLSX в PDF",
            "Преобразует таблицу Excel (.xlsx) в PDF (первый лист): строки и столбцы в виде таблицы.",
            InputKind.SINGLE, "Таблица Excel (.xlsx)", listOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream")),
        Tool("pdf.ppt_to_pdf", Cat.PDF, "PPT в PDF", "PPTX в PDF",
            "Преобразует презентацию PowerPoint (.pptx) в PDF: слайды с текстом.",
            InputKind.SINGLE, "Презентация PowerPoint (.pptx)", listOf("application/vnd.openxmlformats-officedocument.presentationml.presentation", "application/octet-stream")),
        Tool("pdf.jpg_to_pdf", Cat.PDF, "JPG в PDF", "Один PDF из JPG-изображений",
            "Собирает несколько JPG в один PDF. Можно выбрать размер страницы, ориентацию и поля.",
            InputKind.MULTI, "JPG-изображения", listOf("image/jpeg"), listOf(
                opt("size", "Размер страницы", OptType.SELECT, "a4", listOf("a4" to "A4", "a5" to "A5", "letter" to "Letter", "original" to "Как у изображения")),
                opt("orientation", "Ориентация", OptType.SELECT, "auto", listOf("auto" to "Авто", "portrait" to "Книжная", "landscape" to "Альбомная")),
                opt("margin", "Поля", OptType.SELECT, "medium", listOf("none" to "Без полей", "narrow" to "Узкие", "medium" to "Средние", "wide" to "Широкие"))
            )),
        Tool("pdf.png_to_pdf", Cat.PDF, "PNG в PDF", "Один PDF из PNG-изображений",
            "Собирает несколько PNG в один PDF. Можно выбрать размер страницы, ориентацию и поля.",
            InputKind.MULTI, "PNG-изображения", listOf("image/png"), listOf(
                opt("size", "Размер страницы", OptType.SELECT, "a4", listOf("a4" to "A4", "a5" to "A5", "letter" to "Letter", "original" to "Как у изображения")),
                opt("orientation", "Ориентация", OptType.SELECT, "auto", listOf("auto" to "Авто", "portrait" to "Книжная", "landscape" to "Альбомная")),
                opt("margin", "Поля", OptType.SELECT, "medium", listOf("none" to "Без полей", "narrow" to "Узкие", "medium" to "Средние", "wide" to "Широкие"))
            ))
    )

    private val byId = tools.associateBy { it.id }

    fun byId(id: String): Tool? = byId[id]

    /** Инструменты для главной: порядок как в списках на сайте/десктопе. */
    val homeOrder: List<List<String>> = listOf(
        listOf("video.tts", "video.webcam"),
        listOf("audio.trim", "audio.volume", "audio.speed", "audio.pitch", "audio.eq", "audio.reverse",
            "audio.record", "audio.join", "audio.editor"),
        listOf("pdf.split", "pdf.merge", "pdf.compress", "pdf.unlock", "pdf.protect", "pdf.rotate", "pdf.page_numbers",
            "pdf.to_word", "pdf.to_excel", "pdf.to_jpg", "pdf.to_png", "pdf.to_html",
            "pdf.doc_to_pdf", "pdf.jpg_to_pdf", "pdf.xls_to_pdf", "pdf.ppt_to_pdf", "pdf.png_to_pdf"),
        listOf("audio.convert", "convert.image", "convert.archive", "convert.extract")
    )

    fun toolsFor(cat: Cat): List<Tool> = tools.filter { it.cat == cat }
}
