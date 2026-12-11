package app.goultra.transfer.ui

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import app.goultra.transfer.camera.FrameFit
import app.goultra.transfer.camera.VideoLayer
import app.goultra.transfer.camera.VideoLayers
import app.goultra.transfer.camera.panelMotion
import app.goultra.transfer.camera.VideoMask
import app.goultra.transfer.camera.VideoZone
import app.goultra.transfer.camera.placement
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal class LayerMovie(val open: MediaExtractor.() -> Unit)

/** Decodes the upper track in presentation order. The main video provides the output clock. */
@OptIn(UnstableApi::class)
private class LayerDecoder : AutoCloseable {
    val texture = GlUtil.createExternalTexture()
    val matrix = FloatArray(16)
    private val frames = Semaphore(0)
    private val thread = HandlerThread("VideoLayerFrame").apply { start() }
    private val image = SurfaceTexture(texture).apply {
        setOnFrameAvailableListener({ frames.release() }, Handler(thread.looper))
    }
    private val surface = Surface(image)
    private val extractor = MediaExtractor()
    private var codec: MediaCodec? = null
    private val info = MediaCodec.BufferInfo()
    private var pendingIndex = -1
    private var pendingTime = 0L
    private var pendingEnd = false
    private var inputEnded = false
    private var outputEnded = false
    private var hasFrame = false
    private var durationUs = Long.MAX_VALUE
    var aspect = 1f
        private set
    var rotation = 0
        private set
    var width = 1
        private set
    var height = 1
        private set

    fun start(movie: LayerMovie, atUs: Long) {
        movie.open(extractor)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
        } ?: error("Video layer has no video track")
        val format = extractor.getTrackFormat(track)
        durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else Long.MAX_VALUE
        val width = format.getInteger(MediaFormat.KEY_WIDTH)
        val height = format.getInteger(MediaFormat.KEY_HEIGHT)
        rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
        val upright = rotation == 90 || rotation == 270
        this.width = if (upright) height else width
        this.height = if (upright) width else height
        aspect = if (rotation == 90 || rotation == 270) height.toFloat() / width else width.toFloat() / height
        format.setInteger(MediaFormat.KEY_ROTATION, 0)
        image.setDefaultBufferSize(width, height)
        extractor.selectTrack(track)
        seekExtractor(atUs)
        MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME))).also {
            codec = it
            it.configure(format, surface, null, 0)
            it.start()
        }
    }

    private fun seekExtractor(atUs: Long) {
        extractor.seekTo(atUs.coerceIn(0L, (durationUs - 1).coerceAtLeast(0)), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    }

    fun seek(atUs: Long) {
        requireNotNull(codec).flush()
        seekExtractor(atUs)
        pendingIndex = -1
        pendingEnd = false
        inputEnded = false
        outputEnded = false
        hasFrame = false
    }

    fun submitFrame(targetUs: Long, budgetMs: Long): Boolean {
        val decoder = requireNotNull(codec)
        var renderIndex = -1
        val deadline = SystemClock.elapsedRealtime() + budgetMs
        while (!outputEnded) {
            if (SystemClock.elapsedRealtime() >= deadline) break
            if (!inputEnded) {
                val index = decoder.dequeueInputBuffer(0)
                if (index >= 0) {
                    val buffer = requireNotNull(decoder.getInputBuffer(index)).apply { clear() }
                    val bytes = extractor.readSampleData(buffer, 0)
                    if (bytes < 0) {
                        decoder.queueInputBuffer(index, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputEnded = true
                    } else {
                        decoder.queueInputBuffer(index, 0, bytes, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            if (pendingIndex < 0) {
                val index = decoder.dequeueOutputBuffer(info, 1_000L)
                if (index < 0) continue
                pendingEnd = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                if (info.size == 0) {
                    decoder.releaseOutputBuffer(index, false)
                    outputEnded = pendingEnd
                    continue
                }
                pendingIndex = index
                pendingTime = info.presentationTimeUs
            }
            if (pendingTime > targetUs && (hasFrame || renderIndex >= 0)) break
            if (renderIndex >= 0) decoder.releaseOutputBuffer(renderIndex, false)
            renderIndex = pendingIndex
            pendingIndex = -1
            outputEnded = pendingEnd
            if (pendingTime >= targetUs) break
        }
        if (renderIndex >= 0) {
            decoder.releaseOutputBuffer(renderIndex, true)
            hasFrame = true
        }
        return renderIndex >= 0
    }

    fun receiveFrame(waitMs: Long = 0L): Boolean {
        val available = if (waitMs == 0L) frames.tryAcquire() else frames.tryAcquire(waitMs, TimeUnit.MILLISECONDS)
        if (!available) return false
        image.updateTexImage()
        image.getTransformMatrix(matrix)
        return true
    }

    fun frameAt(targetUs: Long): Boolean {
        if (submitFrame(targetUs, 5_000L)) check(receiveFrame(3_000L)) { "Video layer surface timeout" }
        return hasFrame
    }

    fun closeMedia() {
        try {
            codec?.release()
        } finally {
            extractor.release()
            surface.release()
            image.release()
            thread.quitSafely()
        }
    }

    fun closeTexture() = GlUtil.deleteTexture(texture)

    override fun close() {
        try { closeMedia() } finally { closeTexture() }
    }
}

@OptIn(UnstableApi::class)
private class LayerPainter : AutoCloseable {
    private val program = GlProgram(LAYER_VERTEX, LAYER_FRAGMENT).apply {
        setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
    }

    fun draw(input: Int, source: LayerDecoder, graded: Int?, layer: VideoLayer, controls: VideoLayers,
             zone: VideoZone, aspect: Float, slot: Int, elapsedMs: Long) {
        val motion = controls.panelMotion(elapsedMs, slot)
        val geometry = motion.boundary?.let { controls.zones(it)[slot] } ?: zone
        val viewport = layerViewport(controls, geometry)
        val crop = layer.framing.crop
        val transitionBackground = controls.transitionBackground
        val placement = layer.framing.placement(crop?.aspect(source.aspect) ?: source.aspect,
            aspect * (viewport.right - viewport.left).coerceAtLeast(0.0001f) /
                (viewport.bottom - viewport.top).coerceAtLeast(0.0001f), FrameFit.FILL, cover = transitionBackground == null)
        val mask = controls.layout == null && transitionBackground == null
        program.use()
        program.setSamplerTexIdUniform("uBase", input, 0)
        program.setSamplerTexIdUniform("uLayer", source.texture, 1)
        program.setSamplerTexIdUniform("uGraded", graded ?: input, 2)
        program.setIntUniform("uUseGrade", if (graded != null) 1 else 0)
        program.setFloatsUniform("uTransform", source.matrix)
        program.setIntUniform("uRotation", source.rotation / 90)
        program.setFloatUniform("uAspect", aspect)
        program.setFloatsUniform("uZone", floatArrayOf(geometry.left, geometry.top, geometry.right, geometry.bottom))
        for (i in 0..1) {
            val plane = geometry.planes.getOrNull(i)
            program.setFloatsUniform("uPlane$i", floatArrayOf(plane?.x ?: 0f, plane?.y ?: 0f, plane?.limit ?: 1f))
        }
        program.setFloatsUniform("uMask", floatArrayOf(controls.x, controls.y, controls.width / 2f, controls.height / 2f))
        val fill = transitionBackground ?: 0
        program.setIntUniform("uFillBars", if (transitionBackground == null) 0 else 1)
        program.setFloatsUniform("uBarColour", floatArrayOf(((fill ushr 16) and 255) / 255f,
            ((fill ushr 8) and 255) / 255f, (fill and 255) / 255f))
        program.setIntUniform("uShape", if (mask) controls.mask.ordinal else -1)
        program.setFloatUniform("uFeather", controls.feather)
        program.setIntUniform("uOvalTurned", if (controls.ovalTurned) 1 else 0)
        val collapsed = motion.boundary == 0f && slot > 0 || geometry.left >= geometry.right || geometry.top >= geometry.bottom
        program.setFloatUniform("uOpacity", if (collapsed) 0f else motion.opacity * (if (mask) controls.opacity else 1f))
        program.setFloatUniform("uPanelWidth", motion.width)
        program.setIntUniform("uInvert", if (mask && controls.invert) 1 else 0)
        program.setIntUniform("uBlend", if (mask) controls.blend.ordinal else 0)
        program.setFloatsUniform("uViewport", floatArrayOf(viewport.left, viewport.top, viewport.right, viewport.bottom))
        program.setFloatsUniform("uPlacement", floatArrayOf(placement.width, placement.height, placement.x, placement.y))
        program.setFloatsUniform("uCrop", floatArrayOf(crop?.left ?: 0f, crop?.top ?: 0f, crop?.width ?: 1f, crop?.height ?: 1f))
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    override fun close() = program.delete()
}

@OptIn(UnstableApi::class)
internal class VideoLayerEffect(
    private val movie: LayerMovie,
    private val layer: VideoLayer,
    private val controls: VideoLayers,
    private val zone: VideoZone,
    private val colour: List<ColorStep> = emptyList(),
    private val colourMaxSide: Int,
    private val slot: Int = 0,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        object : BaseGlShaderProgram(useHdr, 1) {
            private val painter = LayerPainter()
            private var decoder: LayerDecoder? = null
            private var colourPass: LayerColourPass? = null
            private var firstTime = Long.MIN_VALUE
            private var aspect = 1f

            override fun configure(inputWidth: Int, inputHeight: Int): Size {
                aspect = inputWidth.toFloat() / inputHeight
                return Size(inputWidth, inputHeight)
            }

            override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
                if (firstTime == Long.MIN_VALUE) firstTime = presentationTimeUs
                val target = layer.fromMs * 1_000L + (presentationTimeUs - firstTime).coerceAtLeast(0L)
                val source = decoder ?: LayerDecoder().also { decoder = it; it.start(movie, target) }
                check(source.frameAt(target)) { "Video layer produced no frame" }
                val graded = if (colour.isEmpty()) null else {
                    val pass = colourPass ?: LayerColourPass(source, colour, colourMaxSide, useHdr).also { colourPass = it }
                    pass.draw(source, target)
                }
                painter.draw(inputTexId, source, graded, layer, controls, zone, aspect, slot,
                    (presentationTimeUs - firstTime).coerceAtLeast(0L) / 1000L)
            }

            override fun release() {
                try { super.release() } finally {
                    try { decoder?.close() } finally {
                        try { colourPass?.close() } finally { painter.close() }
                    }
                }
            }
        }
}

internal data class LiveLayerPicture(val layer: VideoLayer, val style: VideoLayers, val zone: VideoZone,
                                     val movie: LayerMovie, val colour: List<ColorStep>, val slot: Int = 0)

internal data class LiveLayerWindow(val startUs: Long, val pictures: List<LiveLayerPicture?>)

/** A secondary decoder never opens a file or waits for a new frame on the GL thread. */
@OptIn(UnstableApi::class)
private class LiveLayerInput(private val movie: LayerMovie, private val colour: List<ColorStep>,
                             private val maxSide: Int, private val useHdr: Boolean) : AutoCloseable {
    val decoder = LayerDecoder()
    private val worker = HandlerThread("LiveLayerDecode").apply { start() }
    private val handler = Handler(worker.looper)
    private val running = AtomicBoolean(false)
    private val waitingForImage = AtomicBoolean(false)
    @Volatile private var closed = false
    @Volatile private var error: Exception? = null
    private var lastTarget: Long? = null
    private var pass: LayerColourPass? = null
    private var hasImage = false
    private var graded: Int? = null

    fun showAt(target: Long): Boolean {
        error?.let { throw VideoFrameProcessingException.from(it) }
        if (decoder.receiveFrame()) {
            waitingForImage.set(false)
            hasImage = true
            if (colour.isNotEmpty()) {
                val current = pass ?: LayerColourPass(decoder, colour, maxSide, useHdr).also { pass = it }
                graded = current.draw(decoder, target)
            }
        }
        if (!waitingForImage.get() && running.compareAndSet(false, true)) handler.post {
            try {
                if (!closed) {
                    val last = lastTarget
                    if (last == null) decoder.start(movie, target)
                    else if (target + 10_000L < last || target - last > 650_000L) decoder.seek(target)
                    lastTarget = target
                    waitingForImage.set(true)
                    if (!decoder.submitFrame(target, 80L)) waitingForImage.set(false)
                }
            } catch (failure: Exception) {
                error = failure
            } finally {
                running.set(false)
            }
        }
        return hasImage
    }

    fun gradedTexture(): Int? = graded

    /** Without a GL context: the textures die with their context, the codec and threads must not. */
    fun closeMedia() {
        closed = true
        handler.post {
            try { runCatching(decoder::closeMedia) } finally { worker.quitSafely() }
        }
    }

    override fun close() {
        try { pass?.close() } finally {
            try { decoder.closeTexture() } finally { closeMedia() }
        }
    }
}

/**
 * One composition-wide pass keeps the same synchronized angle open across cuts of the base track.
 *
 * The frame processor rebuilds its whole shader chain whenever the next base item has other effects (another file's
 * colour, another canvas) — on every multicam cut. The upper decoders are therefore parked in the effect, not owned
 * by the shader program: the rebuilt program adopts them in the same GL context instead of reopening each codec and
 * decoding from a key frame again (that cost ~600 ms without new frames at every cut).
 */
@OptIn(UnstableApi::class)
internal class LiveCompositionLayers(private val windows: List<LiveLayerWindow>,
                                     private val trace: (String) -> Unit = {}) : GlEffect {
    private val starts = windows.map { it.startUs }.toLongArray()
    private val lock = Any()
    private var parked: MutableMap<Int, Pair<LayerMovie, LiveLayerInput>>? = null
    private var parkedContext: EGLContext? = null
    private var disposed = false
    /** Shader chain rebuilds that kept the open decoders. */
    val adopted = java.util.concurrent.atomic.AtomicInteger()

    private fun adopt(): MutableMap<Int, Pair<LayerMovie, LiveLayerInput>> {
        val current = EGL14.eglGetCurrentContext()
        val (inputs, context) = synchronized(lock) { (parked to parkedContext).also { parked = null; parkedContext = null } }
        if (inputs == null) return mutableMapOf()
        if (context == current) {
            adopted.incrementAndGet()
            return inputs
        }
        inputs.values.forEach { it.second.closeMedia() }
        return mutableMapOf()
    }

    private fun park(inputs: MutableMap<Int, Pair<LayerMovie, LiveLayerInput>>) {
        if (inputs.isEmpty()) return
        val context = EGL14.eglGetCurrentContext()
        var gone = false
        val replaced = synchronized(lock) {
            if (disposed) { gone = true; null } else parked.also { parked = inputs; parkedContext = context }
        }
        if (gone) inputs.values.forEach { it.second.close() }
        replaced?.values?.forEach { it.second.close() }
    }

    /** The player is gone: stop the codecs nobody adopted. */
    fun dispose() {
        val left = synchronized(lock) {
            disposed = true
            parked.also { parked = null; parkedContext = null }
        }
        left?.values?.forEach { it.second.closeMedia() }
    }

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        object : BaseGlShaderProgram(useHdr, 1) {
            private val painter = LayerPainter()
            private val copy = GlProgram(LAYER_VERTEX, COPY_FRAGMENT).apply {
                setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
            }
            private val inputs = adopt()
            private var buffers: LayerTargets? = null
            private var width = 1
            private var height = 1

            override fun configure(inputWidth: Int, inputHeight: Int): Size {
                width = inputWidth
                height = inputHeight
                return Size(width, height)
            }

            private var lastDrawAt = 0L
            private var lastDrawUs = Long.MIN_VALUE
            init { trace("слои: цепочка эффектов пересобрана") }

            override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
                val began = SystemClock.elapsedRealtime()
                if (lastDrawAt != 0L && began - lastDrawAt > 150L)
                    trace("слои: вход стоял ${began - lastDrawAt} мс, кадр ${lastDrawUs / 1000}→${presentationTimeUs / 1000} мс")
                lastDrawAt = began
                lastDrawUs = presentationTimeUs
                drawLayers(inputTexId, presentationTimeUs)
                val spent = SystemClock.elapsedRealtime() - began
                if (spent > 40L) trace("слои: кадр ${presentationTimeUs / 1000} мс рисовался $spent мс")
            }

            private fun drawLayers(inputTexId: Int, presentationTimeUs: Long) {
                val found = starts.binarySearch(presentationTimeUs)
                val index = if (found >= 0) found else -found - 2
                val window = windows.getOrNull(index)
                val pictures = window?.pictures.orEmpty()
                val elapsedMs = if (index >= 0) (presentationTimeUs - starts[index]).coerceAtLeast(0L) / 1000L else 0L
                val expired = inputs.keys.filter { slot -> pictures.getOrNull(slot)?.movie !== inputs[slot]?.first }
                expired.forEach { inputs.remove(it)?.second?.close() }
                val ready = pictures.mapIndexedNotNull { slot, picture ->
                    if (picture == null) return@mapIndexedNotNull null
                    val input = inputs.getOrPut(slot) {
                        picture.movie to LiveLayerInput(picture.movie, picture.colour, maxOf(width, height), useHdr)
                    }.second
                    val target = picture.layer.fromMs * 1_000L + (presentationTimeUs - starts[index]).coerceAtLeast(0L)
                    if (input.showAt(target)) picture to input else null
                }
                val aspect = width.toFloat() / height
                if (ready.isEmpty()) {
                    copy.use()
                    copy.setSamplerTexIdUniform("uPicture", inputTexId, 0)
                    copy.bindAttributesAndUniforms()
                    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                    return
                }
                if (ready.size == 1) {
                    val (picture, input) = ready.single()
                    painter.draw(inputTexId, input.decoder, input.gradedTexture(), picture.layer, picture.style, picture.zone, aspect, picture.slot, elapsedMs)
                    return
                }
                val targets = buffers ?: LayerTargets(width, height, useHdr).also { buffers = it }
                targets.draw(inputTexId, ready.size) { texture, pass ->
                    val (picture, input) = ready[pass]
                    painter.draw(texture, input.decoder, input.gradedTexture(), picture.layer, picture.style, picture.zone, aspect, picture.slot, elapsedMs)
                }
            }

            override fun release() {
                try { super.release() } finally {
                    park(inputs)
                    buffers?.close()
                    copy.delete()
                    painter.close()
                }
            }
        }
}

@OptIn(UnstableApi::class)
private class LayerTargets(width: Int, height: Int, hdr: Boolean) : AutoCloseable {
    private val framebuffer = IntArray(1)
    private val textures = IntArray(2) { GlUtil.createTexture(width, height, hdr) }
    private val targets = try {
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, framebuffer, 0)
        IntArray(2) { GlUtil.createFboForTexture(textures[it]) }
    } finally {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer[0])
    }

    fun draw(input: Int, count: Int, drawLayer: (Int, Int) -> Unit) {
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, framebuffer, 0)
        var texture = input
        try {
            for (pass in 0 until count) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, if (pass == count - 1) framebuffer[0] else targets[pass % 2])
                drawLayer(texture, pass)
                texture = textures[pass % 2]
            }
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer[0])
        }
    }

    override fun close() {
        GLES20.glDeleteFramebuffers(targets.size, targets, 0)
        GLES20.glDeleteTextures(textures.size, textures, 0)
    }
}

/** Run the same colour steps as the base video before blending this source into its zone. */
@OptIn(UnstableApi::class)
private class LayerColourPass(source: LayerDecoder, private val steps: List<ColorStep>, maxSide: Int, highPrecision: Boolean) :
    AutoCloseable {
    private val scale = minOf(1f, maxSide.coerceAtLeast(1).toFloat() / maxOf(source.width, source.height))
    private val width = (source.width * scale).toInt().coerceAtLeast(1)
    private val height = (source.height * scale).toInt().coerceAtLeast(1)
    private val input = program(EXTERNAL_COPY)
    private val programs = steps.map { program(it.fragment) }
    private val resources = IntArray(steps.size) { steps[it].create() }
    private val textures = IntArray(2) { GlUtil.createTexture(width, height, highPrecision) }
    private val framebuffer = IntArray(1)
    private val viewport = IntArray(4)
    private val targets = try {
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, framebuffer, 0)
        IntArray(2) { GlUtil.createFboForTexture(textures[it]) }
    } finally {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer[0])
    }

    fun draw(source: LayerDecoder, timeUs: Long): Int {
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, framebuffer, 0)
        GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, viewport, 0)
        try {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[0])
            GLES20.glViewport(0, 0, width, height)
            input.use()
            input.setSamplerTexIdUniform("uExternal", source.texture, 0)
            input.setFloatsUniform("uTransform", source.matrix)
            input.setIntUniform("uRotation", source.rotation / 90)
            draw(input)
            var current = 0
            for ((index, step) in steps.withIndex()) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targets[1 - current])
                val effect = programs[index]
                effect.use()
                effect.setSamplerTexIdUniform("uTexSampler", textures[current], 0)
                step.bind(effect, resources[index], width, height, timeUs)
                draw(effect)
                current = 1 - current
            }
            return textures[current]
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer[0])
            GLES20.glViewport(viewport[0], viewport[1], viewport[2], viewport[3])
        }
    }

    override fun close() {
        steps.forEachIndexed { index, step -> step.destroy(resources[index]) }
        programs.forEach { it.delete() }
        input.delete()
        GLES20.glDeleteFramebuffers(targets.size, targets, 0)
        GLES20.glDeleteTextures(textures.size, textures, 0)
    }

    private fun program(fragment: String) = GlProgram(STEP_VERTEX, fragment).apply {
        setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
    }

    private fun draw(program: GlProgram) {
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }
}

internal fun layerViewport(controls: VideoLayers, zone: VideoZone): VideoZone {
    if (controls.layout != null) return zone
    if (controls.invert || controls.mask in listOf(VideoMask.HORIZONTAL, VideoMask.VERTICAL, VideoMask.DIAGONAL)) return zone
    val halfX = controls.width / 2f
    val halfY = controls.height / 2f
    return VideoZone(controls.x - halfX, controls.y - halfY, controls.x + halfX, controls.y + halfY)
}

private const val LAYER_VERTEX = """#version 100
attribute vec4 aFramePosition;
varying vec2 vUV;
void main() { gl_Position = aFramePosition; vUV = aFramePosition.xy * 0.5 + 0.5; }
"""

private const val COPY_FRAGMENT = """#version 100
precision mediump float;
uniform sampler2D uPicture;
varying vec2 vUV;
void main() { gl_FragColor = texture2D(uPicture, vUV); }
"""

private const val STEP_VERTEX = """#version 100
attribute vec4 aFramePosition;
varying vec2 vTexSamplingCoord;
void main() { gl_Position = aFramePosition; vTexSamplingCoord = aFramePosition.xy * 0.5 + 0.5; }
"""

private const val ROTATE_SOURCE = """
vec2 rotateSource(vec2 uv, int rotation) {
  if (rotation == 1) return vec2(uv.y, 1.0 - uv.x);
  if (rotation == 2) return 1.0 - uv;
  if (rotation == 3) return vec2(1.0 - uv.y, uv.x);
  return uv;
}
"""

private const val EXTERNAL_COPY = """#version 100
#extension GL_OES_EGL_image_external : require
precision highp float;
uniform samplerExternalOES uExternal;
uniform mat4 uTransform;
uniform int uRotation;
varying vec2 vTexSamplingCoord;
$ROTATE_SOURCE
void main() {
  vec2 uv = rotateSource(vec2(vTexSamplingCoord.x, 1.0 - vTexSamplingCoord.y), uRotation);
  gl_FragColor = texture2D(uExternal, (uTransform * vec4(uv.x, 1.0 - uv.y, 0.0, 1.0)).xy);
}
"""

private const val LAYER_FRAGMENT = """#version 100
#extension GL_OES_EGL_image_external : require
precision highp float;
uniform sampler2D uBase;
uniform samplerExternalOES uLayer;
uniform sampler2D uGraded;
uniform mat4 uTransform;
uniform vec4 uZone, uViewport, uPlacement, uMask, uCrop;
uniform vec3 uPlane0, uPlane1;
uniform float uFeather, uOpacity, uAspect;
uniform float uPanelWidth;
uniform int uShape, uInvert, uBlend, uRotation, uUseGrade, uOvalTurned, uFillBars;
uniform vec3 uBarColour;
varying vec2 vUV;
$ROTATE_SOURCE
$MASK_DISTANCE_GLSL
void main() {
  vec4 base = texture2D(uBase, vUV);
  vec2 p = vec2(vUV.x, 1.0 - vUV.y);
  if (uOpacity <= 0.0 || uPanelWidth <= 0.001) {
    gl_FragColor = base; return;
  }
  float center = (uZone.x + uZone.z) * 0.5;
  p.x = center + (p.x - center) / uPanelWidth;
  if (any(lessThan(p, uZone.xy)) || any(greaterThan(p, uZone.zw)) ||
      dot(p, uPlane0.xy) > uPlane0.z || dot(p, uPlane1.xy) > uPlane1.z) {
    gl_FragColor = base; return;
  }
  float alpha = uOpacity;
  if (uShape >= 0) {
    float d = maskDistance(p);
    if (uInvert == 1) d = -d;
    alpha *= uFeather > 0.0 ? 1.0 - smoothstep(-uFeather, uFeather, d) : step(d, 0.0);
  }
  vec2 uv = ((p - uViewport.xy) / (uViewport.zw - uViewport.xy) - 0.5 - uPlacement.zw) / uPlacement.xy + 0.5;
  if (uShape >= 0 && uFeather > 0.0) {
    // Extend only touching edges into the feather. Preserve empty space from Fit or manual framing.
    vec2 imageMin = uPlacement.zw - 0.5 * uPlacement.xy;
    vec2 imageMax = uPlacement.zw + 0.5 * uPlacement.xy;
    uv = mix(uv, max(uv, 0.0), step(imageMin, vec2(-0.49999)));
    uv = mix(uv, min(uv, 1.0), step(vec2(0.49999), imageMax));
  }
  if (alpha <= 0.0 || any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) {
    gl_FragColor = uFillBars == 1 ? vec4(mix(base.rgb, uBarColour, alpha), 1.0) : base;
    return;
  }
  uv = uCrop.xy + uv * uCrop.zw;
  vec3 layer;
  if (uUseGrade == 1) {
    layer = texture2D(uGraded, vec2(uv.x, 1.0 - uv.y)).rgb;
  } else {
    uv = rotateSource(uv, uRotation);
    layer = texture2D(uLayer, (uTransform * vec4(uv.x, 1.0 - uv.y, 0.0, 1.0)).xy).rgb;
  }
  if (uBlend == 1) layer *= base.rgb;
  if (uBlend == 2) layer = 1.0 - (1.0 - layer) * (1.0 - base.rgb);
  if (uBlend == 3) layer = mix(2.0 * base.rgb * layer, 1.0 - 2.0 * (1.0 - base.rgb) * (1.0 - layer), step(0.5, base.rgb));
  gl_FragColor = vec4(mix(base.rgb, layer, alpha), 1.0);
}
"""
