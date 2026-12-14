package io.github.artcraftandroid.tooncraft.canvas

/**
 * The pointers whose landing came to the canvas's view. While one of them is down, the system's
 * events reach the view whole (Compose hands a view inside it each event as the system gave it),
 * those of the pointers that landed beside it (on a bar) among them; once the last of them lifts,
 * nothing more comes: the lifts of those others never reach the view, and the canvas is told it
 * hears no more of them.
 */
internal class LandedHere {
    private val here = HashSet<Int>()

    /** Pointer [id] lands on the view; [first]: it is the first pointer down (a touch begins). */
    fun landed(id: Int, first: Boolean) {
        if (first) here.clear()
        here += id
    }

    /**
     * Pointer [id] lifts (or is called off), [down] every pointer of its event, it among them: the
     * others the view hears no more of (some, once the last pointer that landed on it is up).
     */
    fun lifted(id: Int, down: List<Int>): List<Int> {
        here -= id
        return if (here.isEmpty()) down.filter { it != id } else emptyList()
    }

    /** The system called every pointer off. */
    fun cancelled() = here.clear()
}
