package app.lisette.ocr

/** A point in upright photo pixels. */
data class OcrPoint(val x: Int, val y: Int)

/** One recognised line. [corners] run clockwise from the text's top-left, so they keep the tilt. */
data class OcrLine(val text: String, val corners: List<OcrPoint>, val height: Int)

/** Lines that ML Kit grouped into one block of text. */
data class OcrParagraph(val lines: List<OcrLine>)

/** Text of one photo, free of Android and ML Kit types. */
data class OcrResult(val paragraphs: List<OcrParagraph>) {
    val lines: List<OcrLine> get() = paragraphs.flatMap { it.lines }

    val medianLineHeight: Int
        get() = lines.map { it.height }.sorted().let { if (it.isEmpty()) 0 else it[it.size / 2] }
}
