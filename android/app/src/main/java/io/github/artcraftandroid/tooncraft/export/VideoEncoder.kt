package io.github.artcraftandroid.tooncraft.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.os.SystemClock
import io.github.artcraftandroid.tooncraft.core.EncoderAsk
import io.github.artcraftandroid.tooncraft.core.EncoderInfo
import io.github.artcraftandroid.tooncraft.core.EncoderTry
import io.github.artcraftandroid.tooncraft.core.ExportJobInfo
import io.github.artcraftandroid.tooncraft.core.LogLevel
import io.github.artcraftandroid.tooncraft.core.Session
import io.github.artcraftandroid.tooncraft.core.encoderFailure
import io.github.artcraftandroid.tooncraft.core.encoderTries
import io.github.artcraftandroid.tooncraft.core.exportStallSeconds
import io.github.artcraftandroid.tooncraft.core.logLine
import java.nio.ByteBuffer

/**
 * A movie's frames through the system's H.264 encoder: each frame the core draws (I420, BT.709's
 * video range) goes in, and each encoded picture that comes out goes back to the core, which puts
 * it in the movie file. Runs on the thread that calls [run].
 */
/** What came of trying the ways to start an encoder in turn: the first that started (with its try), and why each before it didn't. */
internal class Started<T>(val value: Pair<EncoderTry, T>?, val refused: List<String>)

/**
 * Copies [rows] rows of [rowLength] bytes from [src] (from [from], one after another) into [dst], each [stride]
 * bytes after the one before (the last row cut to what [dst] holds); whole when the rows are back to back.
 */
internal fun copyRows(dst: ByteBuffer, stride: Int, src: ByteArray, from: Int, rowLength: Int, rows: Int) {
    if (stride == rowLength && dst.limit() >= rowLength * rows && src.size >= from + rowLength * rows) {
        dst.position(0)
        dst.put(src, from, rowLength * rows)
        return
    }
    for (y in 0 until rows) {
        val at = y * stride
        val n = minOf(rowLength, dst.limit() - at, src.size - (from + y * rowLength))
        if (n <= 0) return
        dst.position(at)
        dst.put(src, from + y * rowLength, n)
    }
}

/**
 * Whether [v] is the same memory as [u] one byte on: the colour differences interleaved, Cb first (NV12), so the
 * frame's interleaved rows go into [u] whole. Found by writing into [u] and reading [v] (each put back after).
 */
internal fun interleavedFromFirst(u: ByteBuffer, v: ByteBuffer): Boolean {
    if (u.limit() < 2 || v.limit() < 1) return false
    val (keptU, keptV) = u.get(1) to v.get(0)
    var shared = true
    for (mark in listOf(0x5A.toByte(), 0x3C.toByte())) {
        u.put(1, mark)
        shared = shared && v.get(0) == mark
    }
    u.put(1, keptU)
    if (!shared) v.put(0, keptV)
    return shared
}

/** How an encoder's input picture lays out its colour: three planes, the differences interleaved Cb first, or another way (filled a byte at a time). */
internal enum class ChromaLayout { PLANAR, INTERLEAVED, OTHER }

/**
 * Whether an encoder's input picture holds a whole [width] × [height] frame: each plane's buffer (its [limits], with
 * its [rowStrides] and [pixelStrides]; luma, then the two colour planes at half size each way) reaches its last pixel.
 * Some encoders give a picture whose planes hold nothing (a frame copied in is lost: the movie shows a green frame).
 */
internal fun pictureHolds(limits: IntArray, rowStrides: IntArray, pixelStrides: IntArray, width: Int, height: Int): Boolean {
    if (limits.size < 3 || rowStrides.size < 3 || pixelStrides.size < 3 || width <= 0 || height <= 0) return false
    for (p in 0 until 3) {
        // (the colour planes' size as the system's pictures count it: half, rounded down)
        val (w, h) = if (p == 0) width to height else maxOf(width / 2, 1) to maxOf(height / 2, 1)
        if (rowStrides[p] <= 0 || pixelStrides[p] <= 0) return false
        val last = (h - 1).toLong() * rowStrides[p] + (w - 1).toLong() * pixelStrides[p]
        if (last >= limits[p]) return false
    }
    return true
}

/**
 * An encoder's input buffer as its input format lays a frame out: luma rows [stride] apart, [sliceHeight] rows to the
 * colour, then the colour differences interleaved Cb first ([semiPlanar], NV12) or as two planes of half the stride
 * (I420).
 */
internal data class BufferLayout(val stride: Int, val sliceHeight: Int, val semiPlanar: Boolean)

/** The colour formats an encoder's input buffer may name, as MediaCodecInfo numbers them. */
private const val COLOR_PLANAR = 19
private const val COLOR_PACKED_PLANAR = 20

/**
 * The layout of an encoder's input buffer for a [width] × [height] frame from what its input format says: its colour
 * format ([colorFormat]: planar I420, else semi-planar NV12, which the flexible format means on the encoders that take
 * buffers), its [stride] and [sliceHeight] (each the frame's own size where it says none or less).
 */
internal fun bufferLayout(colorFormat: Int?, stride: Int?, sliceHeight: Int?, width: Int, height: Int): BufferLayout =
    BufferLayout(
        stride = stride?.takeIf { it >= width } ?: width,
        sliceHeight = sliceHeight?.takeIf { it >= height } ?: height,
        semiPlanar = colorFormat != COLOR_PLANAR && colorFormat != COLOR_PACKED_PLANAR,
    )

/**
 * Copies [yuv] (a [width] × [height] frame: NV12 for a semi-planar layout, else I420) into [dst] as [layout] lays it
 * out; how many bytes it takes there (cut to what [dst] holds).
 */
internal fun fillBuffer(dst: ByteBuffer, yuv: ByteArray, width: Int, height: Int, layout: BufferLayout): Int {
    val (cw, ch) = (width + 1) / 2 to (height + 1) / 2
    val luma = layout.stride * layout.sliceHeight
    copyAt(dst, 0, layout.stride, yuv, 0, width, height)
    if (layout.semiPlanar) {
        copyAt(dst, luma, layout.stride, yuv, width * height, cw * 2, ch)
        return minOf(dst.limit(), luma + layout.stride * (ch - 1) + cw * 2)
    }
    val half = (layout.stride + 1) / 2
    val quarter = half * ((layout.sliceHeight + 1) / 2)
    copyAt(dst, luma, half, yuv, width * height, cw, ch)
    copyAt(dst, luma + quarter, half, yuv, width * height + cw * ch, cw, ch)
    return minOf(dst.limit(), luma + quarter + half * (ch - 1) + cw)
}

/** Rows of [rowLength] bytes of [src] (from [from]) into [dst] from [at], each [stride] after the one before, cut to what [dst] holds. */
private fun copyAt(dst: ByteBuffer, at: Int, stride: Int, src: ByteArray, from: Int, rowLength: Int, rows: Int) {
    for (y in 0 until rows) {
        val start = at + y * stride
        val n = minOf(rowLength, dst.limit() - start, src.size - (from + y * rowLength))
        if (n <= 0) return
        dst.position(start)
        dst.put(src, from + y * rowLength, n)
    }
}

/** Tries [tries] in order until [start] gives one (it throws for a try that doesn't start). */
internal fun <T> firstThatStarts(tries: List<EncoderTry>, start: (EncoderTry) -> T): Started<T> {
    val refused = mutableListOf<String>()
    for (t in tries) {
        try {
            return Started(t to start(t), refused)
        } catch (e: Exception) {
            refused += "${t.name} (${t.ask}): ${e.message ?: e.javaClass.simpleName}"
        }
    }
    return Started(null, refused)
}

/** What the user is told when the system's encoder failed partway through a movie (its own error often says nothing). */
internal const val ENCODER_FAILED_PARTWAY =
    "The system's movie encoder stopped partway through this movie. Try a smaller Resolution, or export it as a GIF or an image sequence."

/**
 * Encodes on the first of [tries] that starts and encodes: [start] gives an encoder (throwing for a try that doesn't
 * start), [encode] runs it to the movie's end, [release] lets go of it. An encoder that fails before anything of it
 * reached the movie ([reached] still false; some start, then fail at their first frame with no word) gives way to
 * the tries after it; one that fails after ends the export with [ENCODER_FAILED_PARTWAY]. The try that made the movie,
 * or none when none would (why each didn't added to [refused]).
 */
internal fun <T> encodeOnFirstThatWorks(
    tries: List<EncoderTry>,
    refused: MutableList<String>,
    start: (EncoderTry) -> T,
    encode: (EncoderTry, T) -> Unit,
    release: (T) -> Unit,
    reached: () -> Boolean,
): EncoderTry? {
    var from = 0
    while (from < tries.size) {
        val started = firstThatStarts(tries.subList(from, tries.size), start)
        refused += started.refused
        val (t, encoder) = started.value ?: return null
        from += started.refused.size + 1
        try {
            encode(t, encoder)
            return t
        } catch (e: Exception) {
            if (reached()) throw IllegalStateException(ENCODER_FAILED_PARTWAY, e)
            refused += "${t.name} (${t.ask}) started, then failed at the first frame: ${e.message ?: e.javaClass.simpleName}"
        } finally {
            release(encoder)
        }
    }
    return null
}

class VideoEncoder(private val s: Session, private val info: ExportJobInfo) {
    private val width = info.width.toInt()
    private val height = info.height.toInt()
    private val fps = info.fps.toInt().coerceAtLeast(1)

    /** How long the encoder may take no frame and give no picture before the export gives up (the core's bound). */
    private val stallMs = (exportStallSeconds() * 1000.0).toLong()

    /** When the encoder last took a frame or gave a picture. */
    private var lastProgress = SystemClock.uptimeMillis()

    /** The encoder's input pictures' layout, found on the first one. */
    private var layout: ChromaLayout? = null

    /** Its input buffers' layout, for pictures that don't hold a frame (found on the first such). */
    private var buffers: BufferLayout? = null

    /** The last picture the encoder gave out's time, to tell once when it gives them out of order (frames reordered). */
    private var lastOut = Long.MIN_VALUE
    private var toldReordered = false

    /** Where the time went, ms: waiting for the core's frames, copying them in, waiting for the encoder. */
    private var framesMs = 0L
    private var copyMs = 0L
    private var encoderMs = 0L

    /** Gives up on an encoder that has done nothing for [stallMs]. */
    private fun checkStalled(what: String) {
        if (SystemClock.uptimeMillis() - lastProgress > stallMs) error("the system's encoder stopped $what for ${stallMs / 1000} s")
    }

    /** Encodes every frame; [progress] after each, [cancelled] asked between them. */
    fun run(progress: (Int) -> Unit, cancelled: () -> Boolean) {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val pick = try {
            list.findEncoderForFormat(format(EncoderAsk.HIGH_PROFILE, info.bitRate))
        } catch (_: Exception) {
            null
        }
        val encoders = list.codecInfos.filter { c -> c.isEncoder && c.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } }
            .mapNotNull { describe(it) }
        val refused = mutableListOf<String>()
        var reached = false
        val made = encodeOnFirstThatWorks(
            encoderTries(encoders, pick, info.bitRate),
            refused,
            start = { t -> open(t) },
            encode = { t, codec ->
                logLine(LogLevel.INFO, "export", "movie encoder ${t.name} (${t.ask}, ${t.bitRate} b/s) for ${width}x$height" + if (pick == null) ", the system picked none" else "")
                // (each encoder finds its own input pictures' layout, and is given its own time)
                layout = null
                buffers = null
                lastOut = Long.MIN_VALUE
                toldReordered = false
                logLine(LogLevel.INFO, "export", "movie encoder's input: ${runCatching { codec.inputFormat.toString() }.getOrElse { "not said" }}")
                lastProgress = SystemClock.uptimeMillis()
                encode(codec, progress, cancelled) { reached = true }
            },
            release = { codec ->
                try {
                    codec.stop()
                } catch (_: Exception) {
                }
                codec.release()
            },
            reached = { reached || cancelled() },
        )
        if (made != null) return
        logLine(LogLevel.ERROR, "export", "no movie encoder made the ${width}x$height movie; encoders ${encoders.joinToString { "${it.name} (up to ${it.maxWidth}x${it.maxHeight}, takes the size ${it.takesSize})" }}; refused: ${refused.joinToString("; ")}")
        error(encoderFailure(width.toUInt(), height.toUInt(), encoders))
    }

    /** Encodes every frame on [codec]; [progress] after each, [cancelled] asked between them, [reached] once anything of it went to the movie. */
    private fun encode(codec: MediaCodec, progress: (Int) -> Unit, cancelled: () -> Boolean, reached: () -> Unit) {
        val began = SystemClock.uptimeMillis()
        val out = MediaCodec.BufferInfo()
        val steps = info.steps.toInt()
        for (i in 0 until steps) {
            if (cancelled()) return
            var t = SystemClock.uptimeMillis()
            var index = codec.dequeueInputBuffer(TIMEOUT)
            while (index < 0) {
                drain(codec, out, false, cancelled, reached)
                if (cancelled()) return
                checkStalled("taking frames")
                index = codec.dequeueInputBuffer(TIMEOUT)
            }
            // the encoder's picture where it holds a whole frame, else its buffer as its input format lays it out (a
            // picture that holds nothing took no frame: the movie showed green frames)
            val image = codec.getInputImage(index)?.takeIf { holds(it, index) }
            val layout = image?.let { layout ?: layoutOf(it).also { found -> layout = found } }
            val into = if (image == null) buffers ?: bufferLayoutOf(codec).also { buffers = it } else null
            encoderMs += SystemClock.uptimeMillis() - t
            t = SystemClock.uptimeMillis()
            // the frame as the picture lays it out where it can be copied in whole rows
            val interleaved = if (into != null) into.semiPlanar else layout == ChromaLayout.INTERLEAVED
            val frame = s.exportVideoFrame(i.toUInt(), interleaved) ?: error("frame $i couldn't be drawn")
            framesMs += SystemClock.uptimeMillis() - t
            t = SystemClock.uptimeMillis()
            val size = if (image != null && layout != null) {
                fill(image, frame, layout)
                width * height * 3 / 2
            } else {
                val buffer = codec.getInputBuffer(index) ?: error("the encoder gave no picture or buffer to fill")
                fillBuffer(buffer, frame, width, height, into ?: bufferLayout(null, null, null, width, height))
            }
            copyMs += SystemClock.uptimeMillis() - t
            codec.queueInputBuffer(index, 0, size, ptsUs(i), 0)
            lastProgress = SystemClock.uptimeMillis()
            t = SystemClock.uptimeMillis()
            drain(codec, out, false, cancelled, reached)
            encoderMs += SystemClock.uptimeMillis() - t
            progress(i + 1)
        }
        var index = codec.dequeueInputBuffer(TIMEOUT)
        while (index < 0) {
            drain(codec, out, false, cancelled, reached)
            if (cancelled()) return
            checkStalled("taking frames")
            index = codec.dequeueInputBuffer(TIMEOUT)
        }
        codec.queueInputBuffer(index, 0, 0, ptsUs(steps), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        lastProgress = SystemClock.uptimeMillis()
        val t = SystemClock.uptimeMillis()
        drain(codec, out, true, cancelled, reached)
        encoderMs += SystemClock.uptimeMillis() - t
        logLine(LogLevel.INFO, "export", "movie frames: $steps in ${SystemClock.uptimeMillis() - began} ms (${layout?.name?.lowercase()} input): waiting for drawn frames $framesMs ms, copying them in $copyMs ms, the encoder $encoderMs ms")
    }

    private fun ptsUs(i: Int): Long = i.toLong() * 1_000_000L / fps

    /** The input pictures told in the log so far (by their index), and whether one that holds no frame was. */
    private val picturesTold = HashSet<Int>()
    private var toldShort = false

    /** Whether the encoder's input picture [image] (input [index]) holds a whole frame; the first of each index, and the first that doesn't, told in the log. */
    private fun holds(image: android.media.Image, index: Int): Boolean {
        val planes = image.planes
        val whole = planes.size >= 3 && pictureHolds(
            IntArray(3) { planes[it].buffer.limit() },
            IntArray(3) { planes[it].rowStride },
            IntArray(3) { planes[it].pixelStride },
            width,
            height,
        )
        if (picturesTold.add(index) && picturesTold.size <= 8 || (!whole && !toldShort)) {
            val facts = planes.joinToString { "${it.buffer.limit()} bytes, rows ${it.rowStride}, pixels ${it.pixelStride}" }
            logLine(if (whole) LogLevel.INFO else LogLevel.WARNING, "export", "movie encoder's input picture $index: ${image.width}x${image.height}, format ${image.format}; planes $facts" + if (whole) "" else "; it holds no whole frame: its buffer is filled instead")
            if (!whole) toldShort = true
        }
        return whole
    }

    /** The encoder's input buffers' layout as its input format says (told in the log). */
    private fun bufferLayoutOf(codec: MediaCodec): BufferLayout {
        val f = runCatching { codec.inputFormat }.getOrNull()
        fun int(key: String) = f?.takeIf { it.containsKey(key) }?.let { runCatching { it.getInteger(key) }.getOrNull() }
        val l = bufferLayout(int(MediaFormat.KEY_COLOR_FORMAT), int(MediaFormat.KEY_STRIDE), int(MediaFormat.KEY_SLICE_HEIGHT), width, height)
        logLine(LogLevel.INFO, "export", "movie encoder's input buffers: rows ${l.stride} bytes, ${l.sliceHeight} rows to the colour, ${if (l.semiPlanar) "interleaved" else "planar"} colour")
        return l
    }

    /** The encoder [t] names, configured and started for the job as [t] asks; throws when it won't start. */
    private fun open(t: EncoderTry): MediaCodec {
        val codec = MediaCodec.createByCodecName(t.name)
        try {
            codec.configure(format(t.ask, t.bitRate), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            return codec
        } catch (e: Exception) {
            try {
                codec.release()
            } catch (_: Exception) {
            }
            throw e
        }
    }

    /** An encoder as the system describes it for this movie; none if it won't say. */
    private fun describe(c: MediaCodecInfo): EncoderInfo? = try {
        val caps = c.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val video = caps.videoCapabilities
        val rates = video?.bitrateRange
        val hardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) c.isHardwareAccelerated else !c.name.startsWith("OMX.google.") && !c.name.startsWith("c2.android.")
        EncoderInfo(
            name = c.name,
            hardware = hardware,
            takesSize = video?.isSizeSupported(width, height) == true,
            maxWidth = (video?.supportedWidths?.upper ?: 0).coerceAtLeast(0).toUInt(),
            maxHeight = (video?.supportedHeights?.upper ?: 0).coerceAtLeast(0).toUInt(),
            minBitRate = (rates?.lower ?: 0).coerceAtLeast(0).toUInt(),
            maxBitRate = (rates?.upper ?: 0).coerceAtLeast(0).toUInt(),
        )
    } catch (_: Exception) {
        null
    }

    private fun format(ask: EncoderAsk, bitRate: UInt): MediaFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        setInteger(MediaFormat.KEY_BIT_RATE, bitRate.toInt().coerceAtLeast(1))
        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        // no frames reordered whatever else is asked (a hint an encoder that doesn't know it passes over)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
        if (ask == EncoderAsk.BARE) return@apply
        setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
        setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
        if (ask == EncoderAsk.HIGH_PROFILE) setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileHigh)
    }

    /** The input picture's colour layout. */
    private fun layoutOf(image: android.media.Image): ChromaLayout {
        val (y, u, v) = Triple(image.planes[0], image.planes[1], image.planes[2])
        return when {
            u.pixelStride == 1 && v.pixelStride == 1 -> ChromaLayout.PLANAR
            y.pixelStride == 1 && u.pixelStride == 2 && v.pixelStride == 2 && u.rowStride == v.rowStride && interleavedFromFirst(u.buffer, v.buffer) -> ChromaLayout.INTERLEAVED
            else -> ChromaLayout.OTHER
        }
    }

    /** Copies the frame (NV12 for an interleaved picture, else I420) into the encoder's picture, by its planes' strides. */
    private fun fill(image: android.media.Image, yuv: ByteArray, layout: ChromaLayout) {
        val cw = (width + 1) / 2
        val ch = (height + 1) / 2
        val planes = image.planes
        if (layout == ChromaLayout.INTERLEAVED) {
            val y = planes[0]
            copyRows(y.buffer, y.rowStride, yuv, 0, width, height)
            val (u, v) = planes[1] to planes[2]
            copyRows(u.buffer, u.rowStride, yuv, width * height, cw * 2, ch)
            // Cb's plane ends at its last byte: the last Cr byte is reached through Cr's
            val last = (ch - 1) * v.rowStride + (cw - 1) * 2
            if (last >= 0 && last < v.buffer.limit()) v.buffer.put(last, yuv[width * height + cw * ch * 2 - 1])
            return
        }
        val sources = listOf(Triple(0, width, height), Triple(width * height, cw, ch), Triple(width * height + cw * ch, cw, ch))
        for ((p, src) in sources.withIndex()) {
            val (start, w, h) = src
            val plane = planes[p]
            val buffer = plane.buffer
            val row = plane.rowStride
            val pixel = plane.pixelStride
            if (pixel == 1) {
                copyRows(buffer, row, yuv, start, w, h)
                continue
            }
            for (r in 0 until h) {
                val at = r * row
                for (x in 0 until w) {
                    val i = at + x * pixel
                    if (i < buffer.limit()) buffer.put(i, yuv[start + r * w + x])
                }
            }
        }
    }

    /**
     * Hands what the encoder gave out to the core; with [end], until the end of the stream, or until the job is
     * [cancelled] or the encoder gives nothing for too long.
     */
    private fun drain(codec: MediaCodec, out: MediaCodec.BufferInfo, end: Boolean, cancelled: () -> Boolean, reached: () -> Unit) {
        while (true) {
            val index = codec.dequeueOutputBuffer(out, if (end) TIMEOUT else 0)
            if (index >= 0) lastProgress = SystemClock.uptimeMillis()
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!end || cancelled()) return
                    checkStalled("giving pictures")
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    // the parameter sets, where the encoder gives them this way
                    val format = codec.outputFormat
                    for (key in listOf("csd-0", "csd-1")) {
                        val b = format.getByteBuffer(key) ?: continue
                        val bytes = ByteArray(b.remaining())
                        b.get(bytes)
                        reached()
                        s.exportVideoConfig(bytes)
                    }
                }
                index >= 0 -> {
                    val buffer = codec.getOutputBuffer(index)
                    if (buffer != null && out.size > 0) {
                        buffer.position(out.offset)
                        buffer.limit(out.offset + out.size)
                        val bytes = ByteArray(out.size)
                        buffer.get(bytes)
                        reached()
                        if (out.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                            s.exportVideoConfig(bytes)
                        } else {
                            if (out.presentationTimeUs < lastOut && !toldReordered) {
                                toldReordered = true
                                logLine(LogLevel.INFO, "export", "the movie encoder gives its pictures out of order (frames reordered), at ${out.presentationTimeUs} us after $lastOut us")
                            }
                            lastOut = maxOf(lastOut, out.presentationTimeUs)
                            s.exportVideoSample(bytes, out.presentationTimeUs, out.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0)
                        }
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (out.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
