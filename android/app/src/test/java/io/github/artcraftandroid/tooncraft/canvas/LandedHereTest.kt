package io.github.artcraftandroid.tooncraft.canvas

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The canvas's view fed the system's events as Compose hands them on: whole, those of the pointers
 * that landed beside it among them, while a pointer that landed on it is down.
 */
class LandedHereTest {
    private val here = LandedHere()

    @Test
    fun aFingerOnABarIsHeardOfNoMoreOnceTheOneOnTheCanvasLifts() {
        // finger 1 on a bar: the view first hears of the touch as finger 2 lands on it
        here.landed(2, first = false)
        assertEquals(listOf(1), here.lifted(2, listOf(1, 2)))
    }

    @Test
    fun aBarsFingerLiftingFirstIsHeardAndLeavesNothingToTell() {
        here.landed(2, first = false)
        assertEquals(emptyList<Int>(), here.lifted(1, listOf(1, 2)))
        assertEquals(emptyList<Int>(), here.lifted(2, listOf(2)))
    }

    @Test
    fun fingersThatAllLandedOnTheCanvasLeaveNothingToTell() {
        // two fingers, or a first swiped in from an edge (it landed on the view) and a second
        here.landed(1, first = true)
        here.landed(2, first = false)
        assertEquals(emptyList<Int>(), here.lifted(2, listOf(1, 2)))
        assertEquals(emptyList<Int>(), here.lifted(1, listOf(1)))
        // three, the first lifted first
        here.landed(1, first = true)
        here.landed(2, first = false)
        here.landed(3, first = false)
        assertEquals(emptyList<Int>(), here.lifted(1, listOf(1, 2, 3)))
        assertEquals(emptyList<Int>(), here.lifted(3, listOf(2, 3)))
        assertEquals(emptyList<Int>(), here.lifted(2, listOf(2)))
    }

    @Test
    fun twoOnBarsAndOneOnTheCanvas() {
        here.landed(3, first = false)
        assertEquals(listOf(1, 2), here.lifted(3, listOf(1, 2, 3)))
    }

    @Test
    fun aNewTouchStartsOverAfterLiftsThatNeverCame() {
        here.landed(1, first = true)
        here.landed(2, first = false)
        // the lifts never came; the next touch begins with a first pointer
        here.landed(5, first = true)
        assertEquals(emptyList<Int>(), here.lifted(5, listOf(5)))
        // and after the system calls a touch off
        here.landed(1, first = true)
        here.cancelled()
        here.landed(4, first = false)
        assertEquals(listOf(1), here.lifted(4, listOf(1, 4)))
    }
}
