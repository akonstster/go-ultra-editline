package app.goultra.transfer.ui

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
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
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import app.goultra.transfer.camera.FrameFit
import app.goultra.transfer.camera.VideoLayer
import app.goultra.transfer.camera.VideoLayers
import app.goultra.transfer.camera.VideoMask
import app.goultra.transfer.camera.VideoZone
import app.goultra.transfer.camera.placement
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.min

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
        val duration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else Long.MAX_VALUE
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
        extractor.seekTo(atUs.coerceAtMost((duration - 1).coerceAtLeast(0)), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME))).also {
            codec = it
            it.configure(format, surface, null, 0)
            it.start()
        }
    }

    fun frameAt(targetUs: Long): Boolean {
        val decoder = requireNotNull(codec)
        var renderIndex = -1
        val deadline = SystemClock.elapsedRealtime() + 5_000
        while (!outputEnded) {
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
                val index = decoder.dequeueOutputBuffer(info, 1_000)
                if (index < 0) {
                    check(SystemClock.elapsedRealtime() <= deadline) { "Video layer decoder timeout" }
                    continue
                }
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
            check(frames.tryAcquire(3, TimeUnit.SECONDS)) { "Video layer surface timeout" }
            image.updateTexImage()
            image.getTransformMatrix(matrix)
            hasFrame = true
        }
        return hasFrame
    }

    override fun close() {
        try {
            codec?.release()
        } finally {
            extractor.release()
            surface.release()
            image.release()
            thread.quitSafely()
            GlUtil.deleteTexture(texture)
        }
    }
}

@OptIn(UnstableApi::class)
internal class VideoLayerEffect(
    private val movie: LayerMovie,
    private val layer: VideoLayer,
    private val controls: VideoLayers,
    private val zone: VideoZone,
    private val colour: List<ColorStep> = emptyList(),
    private val colourMaxSide: Int,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        object : BaseGlShaderProgram(useHdr, 1) {
            private val program = GlProgram(LAYER_VERTEX, LAYER_FRAGMENT).apply {
                setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
                setFloatsUniform("uZone", floatArrayOf(zone.left, zone.top, zone.right, zone.bottom))
                for (i in 0..1) {
                    val plane = zone.planes.getOrNull(i)
                    setFloatsUniform("uPlane$i", floatArrayOf(plane?.x ?: 0f, plane?.y ?: 0f, plane?.limit ?: 1f))
                }
                setFloatsUniform("uMask", floatArrayOf(controls.x, controls.y, controls.width / 2f, controls.height / 2f))
                setIntUniform("uShape", if (controls.layout == null) controls.mask.ordinal else -1)
                setFloatUniform("uFeather", controls.feather)
                setFloatUniform("uOpacity", if (controls.layout == null) controls.opacity else 1f)
                setIntUniform("uInvert", if (controls.invert && controls.layout == null) 1 else 0)
                setIntUniform("uBlend", if (controls.layout == null) controls.blend.ordinal else 0)
            }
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
                val startUs = layer.fromMs * 1_000L
                val source = decoder ?: LayerDecoder().also { decoder = it; it.start(movie, startUs) }
                val ready = source.frameAt(startUs + (presentationTimeUs - firstTime).coerceAtLeast(0L))
                check(ready) { "Video layer produced no frame" }
                val toFrame = layerViewport(controls, zone, aspect)
                val placement = layer.framing.placement(source.aspect,
                    aspect * (toFrame.right - toFrame.left) / (toFrame.bottom - toFrame.top),
                    FrameFit.FILL, cover = true)
                val graded = if (colour.isEmpty()) null else {
                    val pass = colourPass ?: LayerColourPass(source, colour, colourMaxSide, useHdr).also { colourPass = it }
                    pass.draw(source, startUs + (presentationTimeUs - firstTime).coerceAtLeast(0L))
                }
                program.use()
                program.setSamplerTexIdUniform("uBase", inputTexId, 0)
                program.setSamplerTexIdUniform("uLayer", source.texture, 1)
                program.setSamplerTexIdUniform("uGraded", graded ?: inputTexId, 2)
                program.setIntUniform("uUseGrade", if (graded != null) 1 else 0)
                program.setFloatsUniform("uTransform", source.matrix)
                program.setFloatUniform("uAspect", aspect)
                program.setIntUniform("uRotation", source.rotation / 90)
                program.setFloatsUniform("uViewport", floatArrayOf(toFrame.left, toFrame.top, toFrame.right, toFrame.bottom))
                program.setFloatsUniform("uPlacement", floatArrayOf(placement.width, placement.height, placement.x, placement.y))
                program.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            }

            override fun release() {
                try { super.release() } finally {
                    try { decoder?.close() } finally {
                        try { colourPass?.close() } finally { program.delete() }
                    }
                }
            }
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

internal fun layerViewport(controls: VideoLayers, zone: VideoZone, aspect: Float): VideoZone {
    if (controls.layout != null) return zone
    if (controls.invert || controls.mask in listOf(VideoMask.HORIZONTAL, VideoMask.VERTICAL, VideoMask.DIAGONAL)) return zone
    var halfX = controls.width / 2f
    var halfY = controls.height / 2f
    if (controls.mask == VideoMask.CIRCLE) {
        halfX = min(halfX, halfY / aspect)
        halfY = halfX * aspect
    }
    return VideoZone(controls.x - halfX, controls.y - halfY, controls.x + halfX, controls.y + halfY)
}

private const val LAYER_VERTEX = """#version 100
attribute vec4 aFramePosition;
varying vec2 vUV;
void main() { gl_Position = aFramePosition; vUV = aFramePosition.xy * 0.5 + 0.5; }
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
uniform vec4 uZone, uViewport, uPlacement, uMask;
uniform vec3 uPlane0, uPlane1;
uniform float uFeather, uOpacity, uAspect;
uniform int uShape, uInvert, uBlend, uRotation, uUseGrade;
varying vec2 vUV;
$ROTATE_SOURCE
float maskDistance(vec2 p) {
  vec2 q = p - uMask.xy;
  vec2 a = max(uMask.zw, vec2(0.001));
  if (uShape == 5) return q.y;
  if (uShape == 6) return q.x * uAspect;
  if (uShape == 7) return (q.x - q.y) * 0.707;
  if (uShape == 0) return length(vec2(q.x * uAspect, q.y)) - min(a.x * uAspect, a.y);
  vec2 n = q / a;
  if (uShape == 1) return (length(n) - 1.0) * min(a.x, a.y);
  if (uShape == 4) return (abs(n.x) + abs(n.y) - 1.0) * min(a.x, a.y);
  if (uShape == 8) {
    vec2 h = vec2(n.x, -n.y + 0.15);
    float r = dot(h, h) - 0.74;
    return (r * r * r - h.x * h.x * h.y * h.y * h.y) * min(a.x, a.y);
  }
  if (uShape == 9) {
    float angle = atan(n.x, -n.y);
    float stepAngle = 0.62831853;
    float spoke = floor(angle / stepAngle);
    float f = angle / stepAngle - spoke;
    float a0 = mix(1.0, 0.48, mod(spoke, 2.0));
    float a1 = 1.48 - a0;
    float radius = a0 * a1 * sin(stepAngle) /
      max(0.001, a1 * sin((1.0 - f) * stepAngle) + a0 * sin(f * stepAngle));
    return (length(n) - radius) * min(a.x, a.y);
  }
  float radius = uShape == 3 ? min(a.x, a.y) * 0.32 : 0.0;
  vec2 d = abs(q) - a + radius;
  return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0) - radius;
}
void main() {
  vec4 base = texture2D(uBase, vUV);
  vec2 p = vec2(vUV.x, 1.0 - vUV.y);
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
    gl_FragColor = base; return;
  }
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
