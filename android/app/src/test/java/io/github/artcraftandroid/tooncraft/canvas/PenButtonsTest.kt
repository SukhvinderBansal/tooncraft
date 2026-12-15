package io.github.artcraftandroid.tooncraft.canvas

import android.view.KeyEvent
import android.view.MotionEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PenButtonsTest {
    /** GitHub #92: a pen's side button is heard however its events show it held. */
    @Test
    fun aPensSideButtonIsHeardInEveryWayItsEventsShowIt() {
        assertTrue(penButtonsHeld(MotionEvent.BUTTON_STYLUS_PRIMARY, pen = true))
        assertTrue(penButtonsHeld(MotionEvent.BUTTON_STYLUS_SECONDARY, pen = true))
        // the S Pen's button as older Galaxy tablets give it
        assertTrue(penButtonsHeld(MotionEvent.BUTTON_SECONDARY, pen = true))
        assertTrue(penButtonsHeld(MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_PRIMARY, pen = true))
        // nothing held, or a mouse's right button: not the pen's
        assertFalse(penButtonsHeld(0, pen = true))
        assertFalse(penButtonsHeld(MotionEvent.BUTTON_SECONDARY, pen = false))
        assertFalse(penButtonsHeld(MotionEvent.BUTTON_PRIMARY, pen = true))
        // its keys: primary and secondary; its tail and other keys not
        assertTrue(isPenButtonKey(KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY))
        assertTrue(isPenButtonKey(KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY))
        assertFalse(isPenButtonKey(KeyEvent.KEYCODE_STYLUS_BUTTON_TAIL))
        assertFalse(isPenButtonKey(KeyEvent.KEYCODE_Z))
    }
}
