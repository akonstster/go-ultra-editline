package app.goultra.transfer.camera

import org.json.JSONObject
import kotlin.math.roundToInt

enum class FrameFit { FIT, FILL }

enum class FrameAspect(val ratio: Float?) {
    SOURCE(null), WIDE(16f / 9f), PORTRAIT(9f / 16f), SQUARE(1f), CLASSIC(4f / 3f), VERTICAL(3f / 4f),
}

enum class RenderQuality(val bitsPerPixel: Float?) {
    SOURCE(null), COMPACT(3f), STANDARD(6f), HIGH(12f),
}

data class ClipFraming(val fit: FrameFit? = null, val x: Float = 0f, val y: Float = 0f) {
    internal fun toJson(): JSONObject = JSONObject().apply {
        fit?.let { put("fit", it.name) }
        put("x", x.toDouble())
        put("y", y.toDouble())
    }

    internal companion object {
        fun decode(json: JSONObject?) = ClipFraming(
            FrameFit.entries.firstOrNull { it.name == json?.optString("fit") },
            json?.optDouble("x", 0.0)?.takeIf { it.isFinite() }?.toFloat()?.coerceIn(-1f, 1f) ?: 0f,
            json?.optDouble("y", 0.0)?.takeIf { it.isFinite() }?.toFloat()?.coerceIn(-1f, 1f) ?: 0f,
        )
    }
}

data class ProjectFrame(
    val sourceWidth: Int = 0,
    val sourceHeight: Int = 0,
    val sourceBitrate: Int = 0,
    val sourceFile: String? = null,
    val aspect: FrameAspect = FrameAspect.SOURCE,
    val lines: Int = 0,
    val quality: RenderQuality = RenderQuality.SOURCE,
    val fit: FrameFit = FrameFit.FIT,
) {
    val hasSource: Boolean get() = sourceWidth > 0 && sourceHeight > 0
    internal val changed: Boolean get() = aspect != FrameAspect.SOURCE || lines > 0 ||
        quality != RenderQuality.SOURCE || fit != FrameFit.FIT

    internal fun size(): Pair<Int, Int> {
        val w = if (hasSource) sourceWidth else 1920
        val h = if (hasSource) sourceHeight else 1080
        fun even(px: Float): Int = (px / 2f).roundToInt().coerceAtLeast(1) * 2
        if (lines == 0 && aspect == FrameAspect.SOURCE) return even(w.toFloat()) to even(h.toFloat())
        val short = (lines.takeIf { it > 0 } ?: minOf(w, h)).toFloat()
        val ratio = aspect.ratio ?: w.toFloat() / h
        return if (ratio >= 1f) even(short * ratio) to even(short) else even(short) to even(short / ratio)
    }

    internal fun bitrate(): Int {
        val (w, h) = size()
        val rate = quality.bitsPerPixel ?: run {
            if (!hasSource || sourceBitrate == 0) return 0
            sourceBitrate.toFloat() / sourceWidth / sourceHeight
        }
        return (w.toDouble() * h * rate).coerceIn(400_000.0, 200_000_000.0).roundToInt()
    }

    internal fun toJson(): JSONObject = JSONObject().apply {
        put("w", sourceWidth)
        put("h", sourceHeight)
        put("rate", sourceBitrate)
        sourceFile?.let { put("file", it) }
        put("aspect", aspect.name)
        put("lines", lines)
        put("quality", quality.name)
        put("fit", fit.name)
    }

    internal companion object {
        fun decode(json: JSONObject?) = ProjectFrame(
            sourceWidth = json?.optInt("w")?.coerceIn(0, 16384) ?: 0,
            sourceHeight = json?.optInt("h")?.coerceIn(0, 16384) ?: 0,
            sourceBitrate = json?.optInt("rate")?.coerceAtLeast(0) ?: 0,
            sourceFile = json?.optString("file")?.takeIf { it.isNotBlank() },
            aspect = FrameAspect.entries.firstOrNull { it.name == json?.optString("aspect") } ?: FrameAspect.SOURCE,
            lines = json?.optInt("lines")?.coerceIn(0, 2160) ?: 0,
            quality = RenderQuality.entries.firstOrNull { it.name == json?.optString("quality") } ?: RenderQuality.SOURCE,
            fit = FrameFit.entries.firstOrNull { it.name == json?.optString("fit") } ?: FrameFit.FIT,
        )
    }
}

/** Source size and centre in units of the output frame. Positive Y moves the image down. */
internal data class FramePlacement(val width: Float, val height: Float, val x: Float, val y: Float) {
    val roomX: Float get() = (width - 1f).coerceAtLeast(0f) / 2f
    val roomY: Float get() = (height - 1f).coerceAtLeast(0f) / 2f
}

internal fun framePlacement(sourceAspect: Float, canvasAspect: Float, fit: FrameFit, x: Float, y: Float): FramePlacement {
    val ratio = sourceAspect / canvasAspect
    if (fit == FrameFit.FIT) return FramePlacement(minOf(1f, ratio), minOf(1f, 1f / ratio), 0f, 0f)
    if (ratio >= 1f) {
        return FramePlacement(ratio, 1f, if (ratio == 1f) 0f else x * (ratio - 1f) / 2f, 0f)
    }
    val height = 1f / ratio
    return FramePlacement(1f, height, 0f, y * (height - 1f) / 2f)
}
