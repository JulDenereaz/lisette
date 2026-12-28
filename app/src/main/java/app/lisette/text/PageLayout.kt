package app.lisette.text

import app.lisette.ocr.OcrLine
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** How a row relates to the one before it. */
enum class RowStart {
    /** The previous row simply ran out of space. */
    CONTINUES,

    /** Deliberate line break: address, list, title. */
    NEW_LINE,

    NEW_PARAGRAPH,
}

/** One printed row, in reading order. */
data class TextRow(val text: String, val start: RowStart)

/**
 * Turns the lines found in a [width] x [height] window into rows in reading order. Drops lines cut
 * by the window's edge and copes with a slight tilt, columns, and rows recognised in pieces.
 */
fun layOutRows(lines: List<OcrLine>, width: Int, height: Int): List<TextRow> {
    val whole = lines.filter { it.corners.size == 4 && it.text.isNotBlank() && !isCut(it, width, height) }
    val angle = tilt(whole)
    return inColumns(whole.map { straighten(it, angle) }, width).flatMap(::rowsOfColumn)
}

/** A line with the page's tilt removed. */
private class Box(val text: String, val left: Float, val right: Float, val middle: Float, val height: Float)

private fun isCut(line: OcrLine, width: Int, height: Int): Boolean {
    val margin = maxOf(2f, line.height * 0.06f)
    val xs = line.corners.map { it.x }
    val ys = line.corners.map { it.y }
    if (ys.min() <= margin || ys.max() >= height - margin) return true
    // A longer line running off the side is still worth reading; a scrap of the next column is not.
    val touchesSide = xs.min() <= margin || xs.max() >= width - margin
    return touchesSide && xs.max() - xs.min() < width * 0.12f
}

private fun tilt(lines: List<OcrLine>): Double {
    val angles = lines
        .map { it.corners[1].x - it.corners[0].x to it.corners[1].y - it.corners[0].y }
        .zip(lines) { (dx, dy), line -> Triple(dx, dy, line) }
        .filter { (dx, dy, line) -> hypot(dx.toFloat(), dy.toFloat()) > 3 * line.height }
        .map { (dx, dy, _) -> atan2(dy.toDouble(), dx.toDouble()) }
        .sorted()
    return if (angles.isEmpty()) 0.0 else angles[angles.size / 2]
}

private fun straighten(line: OcrLine, angle: Double): Box {
    val c = cos(-angle)
    val s = sin(-angle)
    val xs = line.corners.map { (it.x * c - it.y * s).toFloat() }
    val ys = line.corners.map { (it.x * s + it.y * c).toFloat() }
    // Corners run clockwise from top-left, so 0-3 and 1-2 are the left and right sides.
    val height = (abs(ys[3] - ys[0]) + abs(ys[2] - ys[1])) / 2
    return Box(line.text.trim(), xs.min(), xs.max(), ys.average().toFloat(), maxOf(height, 1f))
}

/** Splits side-by-side columns, including below a title that spans them. */
private fun inColumns(boxes: List<Box>, width: Int): List<List<Box>> {
    val rows = groupRows(boxes)
    for (titleRows in 0..rows.size - MIN_COLUMN_ROWS) {
        val below = rows.drop(titleRows).flatten()
        val gutter = findGutter(below, width) ?: continue
        val (left, right) = below.partition { it.right <= gutter }
        val title = rows.take(titleRows).flatten()
        return listOf(title).filter { it.isNotEmpty() } + inColumns(left, width) + inColumns(right, width)
    }
    return if (boxes.isEmpty()) emptyList() else listOf(boxes)
}

/** Only between two blocks of running text: a table's label and price must stay on one row. */
private fun findGutter(boxes: List<Box>, width: Int): Float? {
    fun isColumn(side: List<Box>) =
        groupRows(side).size >= MIN_COLUMN_ROWS && side.map { it.right - it.left }.median() >= width * 0.2f

    val sorted = boxes.sortedBy { it.left }
    var right = Float.NEGATIVE_INFINITY
    for (i in 0 until sorted.size - 1) {
        right = maxOf(right, sorted[i].right)
        if (sorted[i + 1].left - right < sorted[i].height * 0.7f) continue
        if (isColumn(sorted.take(i + 1)) && isColumn(sorted.drop(i + 1))) return right
    }
    return null
}

private fun groupRows(boxes: List<Box>): List<List<Box>> {
    val rows = mutableListOf<MutableList<Box>>()
    for (box in boxes.sortedBy { it.middle }) {
        val row = rows.lastOrNull()?.takeIf { row ->
            row.all { other ->
                abs(other.middle - box.middle) < 0.5f * minOf(other.height, box.height) &&
                    minOf(other.right, box.right) - maxOf(other.left, box.left) < 0.5f * box.height
            }
        }
        if (row != null) row += box else rows += mutableListOf(box)
    }
    return rows.map { row -> row.sortedBy { it.left } }
}

private fun rowsOfColumn(boxes: List<Box>): List<TextRow> {
    val rows = groupRows(boxes).map { row ->
        Box(
            text = row.joinToString(" ") { it.text },
            left = row.first().left,
            right = row.maxOf { it.right },
            middle = row.map { it.middle }.average().toFloat(),
            height = row.map { it.height }.median(),
        )
    }
    val pitches = rows.zipWithNext { a, b -> b.middle - a.middle }
    val maxPitch = if (pitches.size >= 3) 1.4f * pitches.median() else 2.2f * rows.map { it.height }.median()
    val columnRight = rows.maxOf { it.right }
    val starts = rows.mapIndexed { i, row ->
        val previous = rows.getOrNull(i - 1)
        val start = when {
            previous == null || row.middle - previous.middle > maxPitch -> RowStart.NEW_PARAGRAPH
            maxOf(row.height, previous.height) > 1.4f * minOf(row.height, previous.height) -> RowStart.NEW_PARAGRAPH
            endsWithHyphen(previous.text) -> RowStart.CONTINUES
            BULLET.containsMatchIn(row.text) || hadRoomFor(previous, row, columnRight) -> RowStart.NEW_LINE
            else -> RowStart.CONTINUES
        }
        start
    }
    return rows.indices.map { i ->
        val inList = starts[i] == RowStart.CONTINUES && !endsWithHyphen(rows[i - 1].text) &&
            !rows[i].text.first().isLowerCase() && isMostlyDeliberate(starts, i)
        TextRow(rows[i].text, if (inList) RowStart.NEW_LINE else starts[i])
    }
}

/**
 * Whether at least half the line breaks in the paragraph around row [i] are deliberate. The longest
 * row of an address or list leaves no room to judge by, so it follows its neighbours.
 */
private fun isMostlyDeliberate(starts: List<RowStart>, i: Int): Boolean {
    val before = starts.subList(0, i).takeLastWhile { it != RowStart.NEW_PARAGRAPH }
    val after = starts.drop(i).takeWhile { it != RowStart.NEW_PARAGRAPH }
    val breaks = before + after
    return breaks.count { it == RowStart.NEW_LINE } * 2 >= breaks.size
}

/** If the next row's first word would have fitted, the line break was deliberate. */
private fun hadRoomFor(previous: Box, next: Box, columnRight: Float): Boolean {
    val letterWidth = (previous.right - previous.left) / previous.text.length
    val firstWord = next.text.substringBefore(' ').length + 1
    return previous.right + firstWord * letterWidth * 1.3f < columnRight
}

private fun List<Float>.median(): Float = if (isEmpty()) 0f else sorted()[size / 2]

private val BULLET = Regex("""^([•●▪*–—-] |\d{1,2}[.)] )""")
private const val MIN_COLUMN_ROWS = 3
