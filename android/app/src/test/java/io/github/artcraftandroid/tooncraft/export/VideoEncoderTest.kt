package io.github.artcraftandroid.tooncraft.export

import io.github.artcraftandroid.tooncraft.core.EncoderAsk
import io.github.artcraftandroid.tooncraft.core.EncoderTry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class VideoEncoderTest {
    private fun tries(vararg names: String) = names.flatMap { n ->
        listOf(EncoderAsk.HIGH_PROFILE, EncoderAsk.PLAIN, EncoderAsk.BARE).map { EncoderTry(n, it, 9_953_280u) }
    }

    @Test
    fun theEncodersAreTriedInTurnUntilOneStartsAndWhyEachBeforeItDidntIsKept() {
        // the first encoder refuses every way of asking (as on the tester's device, where the
        // system picked none for 1920x1080), the second takes the plain profile
        val asked = mutableListOf<Pair<String, EncoderAsk>>()
        val started = firstThatStarts(tries("c2.vendor.avc.encoder", "c2.android.avc.encoder")) { t ->
            asked += t.name to t.ask
            if (t.name == "c2.vendor.avc.encoder" || t.ask == EncoderAsk.HIGH_PROFILE) throw IllegalStateException("configure failed")
            "codec ${t.name}"
        }
        assertEquals("codec c2.android.avc.encoder", started.value?.second)
        assertEquals(EncoderAsk.PLAIN, started.value?.first?.ask)
        assertEquals(5, asked.size)
        assertEquals(4, started.refused.size)
        assertEquals("c2.vendor.avc.encoder (HIGH_PROFILE): configure failed", started.refused.first())
    }

    @Test
    fun anEncoderThatStartsThenFailsAtItsFirstFrameGivesWayToTheNext() {
        // the system's encoder starts for 1920x1080, then throws an IllegalStateException with no
        // message at its first frame; the next encoder makes the movie
        val released = mutableListOf<String>()
        val refused = mutableListOf<String>()
        val made = encodeOnFirstThatWorks(
            tries("c2.vendor.avc.encoder", "c2.android.avc.encoder"),
            refused,
            start = { t -> t.name },
            encode = { _, name -> if (name == "c2.vendor.avc.encoder") throw IllegalStateException() },
            release = { released += it },
            reached = { false },
        )
        assertEquals("c2.android.avc.encoder", made?.name)
        assertEquals(EncoderAsk.HIGH_PROFILE, made?.ask)
        // (each lesser way of asking the first is tried before the next encoder, all let go of)
        assertEquals(listOf("c2.vendor.avc.encoder", "c2.vendor.avc.encoder", "c2.vendor.avc.encoder", "c2.android.avc.encoder"), released)
        assertEquals(3, refused.size)
        assertEquals("c2.vendor.avc.encoder (HIGH_PROFILE) started, then failed at the first frame: IllegalStateException", refused.first())
    }

    @Test
    fun anEncoderThatFailsAfterThePicturesReachedTheMovieEndsItPlainly() {
        val released = mutableListOf<String>()
        val failed = runCatching {
            encodeOnFirstThatWorks(tries("a", "b"), mutableListOf(), start = { t -> t.name }, encode = { _, _ -> throw IllegalStateException() }, release = { released += it }, reached = { true })
        }.exceptionOrNull()
        assertEquals(ENCODER_FAILED_PARTWAY, failed?.message)
        assertEquals(listOf("a"), released)
    }

    @Test
    fun everyEncoderFailingAtItsFirstFrameGivesNone() {
        val refused = mutableListOf<String>()
        val made = encodeOnFirstThatWorks(tries("a"), refused, start = { t -> t.ask }, encode = { _, _ -> throw IllegalStateException() }, release = {}, reached = { false })
        assertNull(made)
        assertEquals(3, refused.size)
    }

    @Test
    fun noEncoderStartingGivesNoneAndEveryReason() {
        val started = firstThatStarts(tries("a", "b")) { throw RuntimeException("refused") }
        assertNull(started.value)
        assertEquals(6, started.refused.size)
        assertEquals(firstThatStarts(emptyList<EncoderTry>()) { 1 }.refused, emptyList<String>())
    }

    @Test
    fun rowsGoInByTheirStrideTheLastCutToWhatThePlaneHolds() {
        // 3 rows of 4 bytes into rows 6 apart, the plane ending 2 bytes into the last row: the rest of it left out
        val src = ByteArray(12) { (it + 1).toByte() }
        val plane = ByteBuffer.allocate(6 * 2 + 2)
        copyRows(plane, 6, src, 0, 4, 3)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 0, 0, 5, 6, 7, 8, 0, 0, 9, 10), plane.array())
        // back to back: all at once, from an offset
        val whole = ByteBuffer.allocate(8)
        copyRows(whole, 4, src, 4, 4, 2)
        assertArrayEquals(byteArrayOf(5, 6, 7, 8, 9, 10, 11, 12), whole.array())
    }

    @Test
    fun anInterleavedPictureIsFoundByItsPlanesSharingMemoryAndLeftAsItWas() {
        val memory = ByteArray(16) { it.toByte() }
        val all = ByteBuffer.wrap(memory)
        val u = all.duplicate().apply { position(0) }.slice()
        val v = all.duplicate().apply { position(1) }.slice()
        assertTrue(interleavedFromFirst(u, v))
        assertArrayEquals(ByteArray(16) { it.toByte() }, memory)
        // Cr first (NV21), or planes of their own: not
        assertFalse(interleavedFromFirst(v, u))
        assertFalse(interleavedFromFirst(ByteBuffer.allocate(8), ByteBuffer.allocate(8)))
        assertArrayEquals(ByteArray(16) { it.toByte() }, memory)
        assertFalse(interleavedFromFirst(ByteBuffer.allocate(1), ByteBuffer.allocate(1)))
    }

    /**
     * A tester's movie came out green two frames in three: frames copied into encoder pictures that hold nothing are
     * lost. A picture is taken only when every plane reaches its last pixel.
     */
    @Test
    fun aPictureIsTakenOnlyWhenEachPlaneHoldsAWholeFrame() {
        // 4 x 2, NV12-like: luma rows 8 apart, the colour planes interleaved (2 apart)
        assertTrue(pictureHolds(intArrayOf(12, 4, 4), intArrayOf(8, 8, 8), intArrayOf(1, 2, 2), 4, 2))
        // I420: half the rows, one byte a pixel
        assertTrue(pictureHolds(intArrayOf(8, 2, 2), intArrayOf(4, 2, 2), intArrayOf(1, 1, 1), 4, 2))
        // a plane that holds nothing, or stops short of its last pixel: not
        assertFalse(pictureHolds(intArrayOf(0, 0, 0), intArrayOf(8, 8, 8), intArrayOf(1, 2, 2), 4, 2))
        assertFalse(pictureHolds(intArrayOf(11, 4, 4), intArrayOf(8, 8, 8), intArrayOf(1, 2, 2), 4, 2))
        assertFalse(pictureHolds(intArrayOf(12, 4, 2), intArrayOf(8, 8, 8), intArrayOf(1, 2, 2), 4, 2))
        // no strides said, too few planes, no frame: not
        assertFalse(pictureHolds(intArrayOf(12, 4, 4), intArrayOf(0, 8, 8), intArrayOf(1, 2, 2), 4, 2))
        assertFalse(pictureHolds(intArrayOf(12, 4), intArrayOf(8, 8), intArrayOf(1, 2), 4, 2))
        assertFalse(pictureHolds(intArrayOf(12, 4, 4), intArrayOf(8, 8, 8), intArrayOf(1, 2, 2), 0, 2))
    }

    /** An encoder's buffer as its input format lays it out: planar I420 or interleaved NV12, its stride and rows. */
    @Test
    fun aBufferIsLaidOutAsTheEncodersInputFormatSays() {
        // planar formats; the semi-planar ones and the flexible one (or none said) interleaved
        assertFalse(bufferLayout(19, null, null, 4, 2).semiPlanar)
        assertFalse(bufferLayout(20, null, null, 4, 2).semiPlanar)
        for (f in listOf(21, 39, 0x7F420888, 0x7FA30C04, null)) assertTrue("$f", bufferLayout(f, null, null, 4, 2).semiPlanar)
        // its stride and rows where it says them, at least the frame's
        assertEquals(BufferLayout(16, 4, true), bufferLayout(21, 16, 4, 4, 2))
        assertEquals(BufferLayout(4, 2, true), bufferLayout(21, 2, 1, 4, 2))
        // NV12 4 x 2 into rows 6 apart, 3 rows to the colour: luma, then Cb Cr pairs at row 3
        val nv12 = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)
        val semi = ByteBuffer.allocate(6 * 3 + 6)
        assertEquals(22, fillBuffer(semi, nv12, 4, 2, BufferLayout(6, 3, true)))
        assertArrayEquals(
            byteArrayOf(1, 2, 3, 4, 0, 0, 5, 6, 7, 8, 0, 0, 0, 0, 0, 0, 0, 0, 9, 10, 11, 12, 0, 0),
            semi.array(),
        )
        // I420 4 x 2 into rows 6 apart, 2 rows to the colour: Cb rows 3 apart after the luma, Cr after Cb's
        val i420 = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)
        val planar = ByteBuffer.allocate(6 * 2 + 3 + 3)
        assertEquals(17, fillBuffer(planar, i420, 4, 2, BufferLayout(6, 2, false)))
        assertArrayEquals(
            byteArrayOf(1, 2, 3, 4, 0, 0, 5, 6, 7, 8, 0, 0, 9, 10, 0, 11, 12, 0),
            planar.array(),
        )
        // a buffer too small: cut to it, nothing thrown
        val small = ByteBuffer.allocate(5)
        assertEquals(5, fillBuffer(small, nv12, 4, 2, BufferLayout(4, 2, true)))
    }
}
