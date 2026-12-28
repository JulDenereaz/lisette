package app.lisette.marker

import app.lisette.ocr.OcrLine
import app.lisette.ocr.OcrPoint
import app.lisette.window.WindowRect
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pictures are 400 px for 180 mm, so about 2.2 px per mm. */
class MarkerTest {
    private val width = 400
    private val height = 134
    private val green = 0xFF2FA84F.toInt()
    private val red = 0xFFC83232.toInt()

    /** Draws noisy paper with text-like dots, then what [paint] returns for each point. */
    private fun picture(paint: (Float, Float) -> Int?): PixelImage {
        val random = Random(1)
        return PixelImage(width, height, IntArray(width * height) { i ->
            val base = paint((i % width).toFloat(), (i / width).toFloat())
                ?: if (random.nextInt(6) == 0) 0xFF404044.toInt() else 0xFFE8E4DA.toInt()
            val noise = random.nextInt(-12, 13)
            fun channel(shift: Int) = ((base shr shift and 0xFF) + noise).coerceIn(0, 255) shl shift
            0xFF shl 24 or channel(16) or channel(8) or channel(0)
        })
    }

    /** An L with its outer corner at (60, 110), arms 200 x 70 px and 14 px wide. */
    private fun l(colour: Int = green, degrees: Double = 0.0, dx: Float = 0f, dy: Float = 0f) = picture { px, py ->
        val a = Math.toRadians(degrees)
        val rx = px - 60 - dx
        val ry = py - 110 - dy
        val x = rx * Math.cos(a) + ry * Math.sin(a)
        val y = ry * Math.cos(a) - rx * Math.sin(a)
        val vertical = x in 0.0..14.0 && y in -70.0..0.0
        val horizontal = x in 0.0..200.0 && y in -14.0..0.0
        if (vertical || horizontal) colour else null
    }

    /** A line in a photo six times as large. */
    private fun line(text: String, x: Int, y: Int, w: Int = 150, h: Int = 10) = OcrLine(
        text,
        listOf(OcrPoint(x * 6, y * 6), OcrPoint((x + w) * 6, y * 6), OcrPoint((x + w) * 6, (y + h) * 6), OcrPoint(x * 6, (y + h) * 6)),
        h * 6,
    )

    private fun Marker.texts(vararg lines: OcrLine) = select(lines.toList(), width * 6).map { it.text }

    @Test fun selectsTheTextInsideTheL() {
        val marker = findMarker(l(), MarkerColour.GREEN)!!
        assertEquals(
            listOf("première", "dernière"),
            marker.texts(
                line("au-dessus", 80, 20), line("première", 80, 45), line("dernière", 80, 80),
                line("en dessous", 80, 115), line("à gauche", 5, 60, w = 40),
            ),
        )
    }

    @Test fun toleratesTilt() {
        for (degrees in listOf(-12.0, -5.0, 5.0, 12.0)) {
            val marker = findMarker(l(degrees = degrees), MarkerColour.GREEN)
            assertNotNull("$degrees", marker)
            assertEquals(degrees, Math.toDegrees(marker!!.angle), 1.5)
        }
    }

    @Test fun outlineFollowsTheArms() {
        // The arms' centre lines, in the L's own axes, turned with it around its outer corner.
        val a = Math.toRadians(8.0)
        val expected = listOf(7.0 to -70.0, 7.0 to -7.0, 200.0 to -7.0).map { (x, y) ->
            60 + x * Math.cos(a) - y * Math.sin(a) to 110 + x * Math.sin(a) + y * Math.cos(a)
        }
        val outline = findMarker(l(degrees = 8.0), MarkerColour.GREEN)!!.outline
        expected.zip(outline).forEach { (e, o) ->
            assertEquals(e.first, o.first * width.toDouble(), 4.0)
            assertEquals(e.second, o.second * width.toDouble(), 4.0)
        }
    }

    /** As measured on a real page: dark blue L, bluish paper and cloth to the left, glare to the right. */
    @Test fun findsADarkMarkerInTintedSurroundings() {
        val marker = findMarker(
            picture { x, y ->
                when {
                    x in 60f..74f && y in 40f..110f || x in 60f..260f && y in 96f..110f -> 0xFF0D173D.toInt()
                    x in 260f..300f && y in 96f..110f -> 0xFF9B8EB6.toInt()
                    x < 130 -> 0xFF5A80A0.toInt()
                    else -> null
                }
            },
            MarkerColour.BLUE,
        )!!
        assertEquals(67f / width, marker.left, 0.02f)
        assertEquals(103f / width, marker.bottom, 0.02f)
    }

    @Test fun findsAVeryDarkMarker() = assertNotNull(findMarker(l(0xFF080E25.toInt()), MarkerColour.BLUE))

    @Test fun doesNotTakeInkForAMarker() {
        for (ink in listOf(0xFF141418.toInt(), 0xFF202430.toInt())) for (colour in MarkerColour.entries) {
            assertNull(findMarker(l(ink), colour))
        }
    }

    @Test fun convertsToTheWindow() {
        val aspect = width.toFloat() / height
        val window = WindowRect(0.25f, 0.2f, 0.75f, 0.9f)
        val whole = findMarker(l(degrees = 6.0), MarkerColour.GREEN)!!
        whole.outline.zip(whole.inside(window, aspect).outline).forEach { (w, i) ->
            assertEquals((w.first - 0.25f) / 0.5f, i.first, 1e-3f)
            assertEquals((w.second - 0.2f / aspect) / 0.5f, i.second, 1e-3f)
        }
    }

    @Test fun tellsColourWithoutShapeFromNothing() {
        val block = picture { x, y -> if (x in 50f..250f && y in 30f..90f) green else null }
        assertTrue(lookForMarker(block, MarkerColour.GREEN).colourSeen)
        assertNull(lookForMarker(block, MarkerColour.GREEN).marker)
        assertFalse(lookForMarker(picture { _, _ -> null }, MarkerColour.GREEN).colourSeen)
    }

    @Test fun acceptsEachColourAndOnlyThat() {
        assertNotNull(findMarker(l(red), MarkerColour.RED))
        assertNotNull(findMarker(l(0xFFC8328C.toInt()), MarkerColour.MAGENTA))
        assertNotNull(findMarker(l(0xFF2860B4.toInt()), MarkerColour.BLUE))
        assertNotNull("bright pink", findMarker(l(0xFFE6508C.toInt()), MarkerColour.MAGENTA))
        assertNull(findMarker(l(red), MarkerColour.GREEN))
        assertNull(findMarker(l(), MarkerColour.MAGENTA))
    }

    @Test fun acceptsWarmOrDimLight() {
        assertNotNull(findMarker(l(0xFF4F9A3A.toInt()), MarkerColour.GREEN))
        assertNotNull(findMarker(l(0xFF1A5C2C.toInt()), MarkerColour.GREEN))
    }

    /** Fingers hide part of the horizontal arm, or lie across it. */
    @Test fun fingersOnTheUnderlineDoNotHideTheL() {
        val skin = 0xFFD29B7D.toInt()
        for (colour in listOf(green to MarkerColour.GREEN, 0xFF2860B4.toInt() to MarkerColour.BLUE, 0xFFE6508C.toInt() to MarkerColour.MAGENTA)) {
            for (fingers in listOf(200f..260f, 140f..170f)) {
                val marker = findMarker(
                    picture { x, y ->
                        when {
                            x in fingers && y > 90 -> skin
                            x in 60f..74f && y in 40f..110f || x in 60f..260f && y in 96f..110f -> colour.first
                            else -> null
                        }
                    },
                    colour.second,
                )
                assertNotNull("${colour.second} $fingers", marker)
                assertEquals(0.17f, marker!!.left, 0.02f)
                assertEquals(0.26f, marker.bottom, 0.02f)
            }
        }
    }

    @Test fun ignoresOtherColouredShapes() {
        fun check(name: String, shape: (Float, Float) -> Boolean) =
            assertNull(name, findMarker(picture { x, y -> if (shape(x, y)) red else null }, MarkerColour.RED))
        check("nothing") { _, _ -> false }
        check("block") { x, y -> x in 50f..250f && y in 30f..90f }
        check("line") { x, y -> x in 50f..250f && y in 60f..70f }
        check("frame") { x, y ->
            x in 50f..250f && y in 20f..110f && !(x in 60f..240f && y in 30f..100f)
        }
        check("round logo") { x, y -> (x - 200) * (x - 200) + (y - 60) * (y - 60) < 1600 }
        check("L the other way up") { x, y -> x in 50f..250f && y in 20f..30f || x in 50f..60f && y in 20f..100f }
    }

    @Test fun shortArmMeansTheLineAboveIt() {
        val marker = Marker(angle = 0.0, left = 0.17f, top = 0.24f, right = 0.65f, bottom = 0.26f)
        assertEquals(listOf("juste au-dessus"), marker.texts(line("plus haut", 80, 60), line("juste au-dessus", 80, 84)))
    }

    @Test fun noticesOnlyRealMoves() {
        val start = findMarker(l(), MarkerColour.GREEN)!!
        assertFalse(findMarker(l(dx = 2f, dy = -2f), MarkerColour.GREEN)!!.hasMovedFrom(start))
        assertTrue(findMarker(l(dy = 11f), MarkerColour.GREEN)!!.hasMovedFrom(start)) // One line of text.
        assertTrue(start.hasMovedFrom(null))
    }
}
