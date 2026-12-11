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

data class ClipFraming(val fit: FrameFit? = null, val x: Float = 0f, val y: Float = 0f,
                       val zoom: Float = 1f, val manual: Boolean = false, val crop: SourceCrop? = null) {
    internal fun toJson(): JSONObject = JSONObject().apply {
        fit?.let { put("fit", it.name) }
        put("x", x.toDouble())
        put("y", y.toDouble())
        if (manual) put("manual", true)
        if (zoom != 1f) put("zoom", zoom.toDouble())
        crop?.let { put("crop", it.toJson()) }
    }

    internal companion object {
        fun decode(json: JSONObject?) = ClipFraming(
            FrameFit.entries.firstOrNull { it.name == json?.optString("fit") },
            json?.optDouble("x", 0.0)?.takeIf { it.isFinite() }?.toFloat()?.coerceIn(-1f, 1f) ?: 0f,
            json?.optDouble("y", 0.0)?.takeIf { it.isFinite() }?.toFloat()?.coerceIn(-1f, 1f) ?: 0f,
            json?.optDouble("zoom", 1.0)?.takeIf { it.isFinite() }?.toFloat()?.coerceIn(0.25f, 8f) ?: 1f,
            json?.optBoolean("manual") ?: false,
            SourceCrop.decode(json?.optJSONObject("crop")),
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

internal fun ClipFraming.placement(sourceAspect: Float, canvasAspect: Float, defaultFit: FrameFit,
                                   cover: Boolean = false): FramePlacement {
    val fit = if (cover) FrameFit.FILL else fit ?: defaultFit
    if (!manual) return framePlacement(sourceAspect, canvasAspect, fit, x, y)
    val preset = framePlacement(sourceAspect, canvasAspect, fit, 0f, 0f)
    val scale = if (cover) zoom.coerceAtLeast(1f) else zoom
    val scaled = preset.copy(width = preset.width * scale, height = preset.height * scale)
    val positioned = scaled.copy(x = x * maxOf(0.5f, scaled.roomX), y = y * maxOf(0.5f, scaled.roomY))
    return if (cover) positioned.withinEdges() else positioned
}

private fun FramePlacement.withinEdges() = copy(x = x.coerceIn(-roomX, roomX), y = y.coerceIn(-roomY, roomY))

internal fun ClipFraming.transform(sourceAspect: Float, canvasAspect: Float, focusX: Float, focusY: Float,
                                   dx: Float, dy: Float, scale: Float, cover: Boolean = false): ClipFraming {
    val before = placement(sourceAspect, canvasAspect, FrameFit.FILL, cover)
    val minimumZoom = if (cover) 1f else 0.25f
    val next = copy(manual = true, zoom = (zoom.coerceAtLeast(minimumZoom) * scale).coerceIn(minimumZoom, 8f))
    val after = next.placement(sourceAspect, canvasAspect, FrameFit.FILL, cover)
    val x = focusX + dx + (before.x - focusX) * (after.width / before.width)
    val y = focusY + dy + (before.y - focusY) * (after.height / before.height)
    val moved = after.copy(x = x, y = y)
    return next.withPosition(if (cover) moved.withinEdges() else moved)
}

internal fun ClipFraming.snapToEdges(sourceAspect: Float, canvasAspect: Float, toleranceX: Float,
                                     toleranceY: Float): ClipFraming {
    val position = placement(sourceAspect, canvasAspect, FrameFit.FILL, cover = true)
    fun snap(centre: Float, room: Float, tolerance: Float): Float = when {
        kotlin.math.abs(centre) < 0.00001f -> centre
        room - kotlin.math.abs(centre) <= tolerance -> if (centre < 0f) -room else room
        else -> centre
    }
    return copy(manual = true, zoom = zoom.coerceAtLeast(1f)).withPosition(position.copy(
        x = snap(position.x, position.roomX, toleranceX), y = snap(position.y, position.roomY, toleranceY)))
}

private fun ClipFraming.withPosition(position: FramePlacement): ClipFraming = copy(
    x = (position.x / maxOf(0.5f, position.roomX)).coerceIn(-1f, 1f),
    y = (position.y / maxOf(0.5f, position.roomY)).coerceIn(-1f, 1f))
