package io.github.artcraftandroid.tooncraft.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A tester's timeline dragged sideways: frame 1, scrolled past the frames grid's left edge, showed its
 * tab and number over the layer column beside the grid. The grid's canvas draws its cells cut to its
 * own area, but drew its ruler and the markers over it uncut. Now everything the ruler shows is drawn
 * within the grid (its canvas's bounds), as the desktop's painter clips it. (The tests run in the
 * app's module folder.)
 */
class TimelineRulerTest {
    private val ui = File("src/main/java/io/github/artcraftandroid/tooncraft/ui")
    private val timeline = File(ui, "Timeline.kt").readText()

    /** The body of the function whose head [head] begins, to its closing brace at the line's start. */
    private fun body(text: String, head: String): String {
        val from = text.indexOf(head)
        assertTrue("$head is found", from >= 0)
        val to = text.indexOf("\n}\n", from)
        return text.substring(from, to)
    }

    /** Every call of [name] in the interface's files (its definition left out), with what stands just before it. */
    private fun callsOf(name: String): List<String> = ui.walk().filter { it.isFile && it.extension == "kt" }.flatMap { file ->
        val text = file.readText()
        Regex("""(withinGrid(?:\([^{]*\))? \{ )?\b$name\(""").findAll(text)
            .filter { !text.substring(maxOf(0, it.range.first - 20), it.range.first + 1).contains("DrawScope.") }
            .map { it.groupValues[1] }
            .toList()
    }.toList()

    @Test
    fun theRulerAndItsMarkersAreDrawnWithinTheGridNeverOverTheLayerColumn() {
        // the clip: the grid's canvas, from its left edge (the layer column's right), the markers'
        // strip from a pin's reach before it (VIEW_SHIFT, as the desktop's strip)
        assertTrue(
            "withinGrid clips to the canvas's bounds",
            Regex("""fun DrawScope\.withinGrid\(past: Float = 0f, draw: DrawScope\.\(\) -> Unit\) = clipRect\(-past, 0f, size\.width, size\.height""")
                .containsMatchIn(timeline),
        )
        // the ruler's band, ticks, numbers and the current frame's tab are drawn by drawRuler alone
        val ruler = body(timeline, "private fun DrawScope.drawRuler(")
        for (part in listOf("loopBand(", "rulerMarks(", "drawRoundRect(rgb(t.accent1), topLeft = Offset(tab.x * u, numbers)")) {
            assertEquals("$part once in the timeline", 1, Regex(Regex.escape(part)).findAll(timeline).count())
            assertTrue("$part in drawRuler", ruler.contains(part))
        }
        // and drawRuler and the markers' strip only ever within the grid
        for ((name, within) in listOf("drawRuler" to "withinGrid { ", "drawMarkerStrip" to "withinGrid(markerStripSizes().viewShift * density) { ")) {
            val calls = callsOf(name)
            assertEquals("$name called once", 1, calls.size)
            assertEquals("$name called within the grid", within, calls[0])
        }
    }
}
