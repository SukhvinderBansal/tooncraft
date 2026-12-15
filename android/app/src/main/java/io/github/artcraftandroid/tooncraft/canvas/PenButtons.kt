package io.github.artcraftandroid.tooncraft.canvas

import android.view.KeyEvent
import android.view.MotionEvent

/*
 * A pen's side buttons as the system tells of them: in the buttons its pointer's events show held
 * (hovering or touching, its own press and release events among them), and on some pens and
 * systems as keys. Which press does what is the core's (`Session.penButtons`).
 */

/**
 * Whether a pointer event's [buttonState] shows a pen's side button held: the stylus buttons' own
 * bits, and, in a [pen]'s events, the secondary button, as which older Galaxy tablets give their
 * S Pen's button.
 */
internal fun penButtonsHeld(buttonState: Int, pen: Boolean): Boolean {
    val own = MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY
    val held = if (pen) own or MotionEvent.BUTTON_SECONDARY else own
    return buttonState and held != 0
}

/** Whether [keyCode] is a pen's side button sent as a key (Android 14 on): its primary or secondary button (not its tail, which the system keeps for notes). */
internal fun isPenButtonKey(keyCode: Int): Boolean =
    keyCode == KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY || keyCode == KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY
