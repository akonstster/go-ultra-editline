package app.goultra.transfer.camera

import org.json.JSONObject
import kotlin.math.roundToInt

/** Rectangle in the upright source image, independent of proxies and the project canvas. */
data class SourceCrop(val left: Float, val top: Float, val width: Float, val height: Float,
                      val preset: FrameAspect = FrameAspect.SOURCE) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
    internal val isFull: Boolean get() = width >= 0.99999f && height >= 0.99999f
    internal fun aspect(source: Float): Float = source * width / height
    internal fun pixels(w: Int, h: Int) = (w * width).roundToInt().coerceAtLeast(1) to
        (h * height).roundToInt().coerceAtLeast(1)

    internal fun toJson() = JSONObject().put("x", left.toDouble()).put("y", top.toDouble())
        .put("w", width.toDouble()).put("h", height.toDouble()).put("preset", preset.name)

    companion object {
        internal fun decode(json: JSONObject?): SourceCrop? {
            json ?: return null
            val w = json.optDouble("w").toFloat().takeIf { it in 0.01f..1f } ?: return null
            val h = json.optDouble("h").toFloat().takeIf { it in 0.01f..1f } ?: return null
            val x = json.optDouble("x").toFloat().takeIf { it.isFinite() } ?: return null
            val y = json.optDouble("y").toFloat().takeIf { it.isFinite() } ?: return null
            val preset = FrameAspect.entries.firstOrNull { it.name == json.optString("preset") } ?: FrameAspect.SOURCE
            return SourceCrop(x.coerceIn(0f, 1f - w), y.coerceIn(0f, 1f - h), w, h, preset)
        }
    }
}

data class ShotCrop(val file: String, val fromMs: Long, val untilMs: Long, val crop: SourceCrop) {
    fun overlap(file: String, from: Long, until: Long): Long =
        if (file != this.file) 0 else (minOf(until, untilMs) - maxOf(from, fromMs)).coerceAtLeast(0)

    fun toJson() = JSONObject().put("file", file).put("from", fromMs).put("until", untilMs).put("crop", crop.toJson())

    companion object {
        fun decode(json: JSONObject): ShotCrop? {
            val crop = SourceCrop.decode(json.optJSONObject("crop")) ?: return null
            val file = json.optString("file").takeIf { it.isNotBlank() } ?: return null
            val from = json.optLong("from")
            return ShotCrop(file, from, json.optLong("until").takeIf { it > from } ?: return null, crop)
        }
    }
}

internal fun List<ShotCrop>.cropFor(file: String, from: Long, until: Long): ShotCrop? =
    maxByOrNull { it.overlap(file, from, until) }?.takeIf { it.overlap(file, from, until) > 0 }

internal fun List<ShotCrop>.replaceShotCrop(shot: Multicam.Shot, crop: SourceCrop?): List<ShotCrop> =
    flatMap { saved ->
        if (saved.overlap(shot.file, shot.start, shot.end) == 0L) listOf(saved)
        else buildList {
            if (saved.fromMs < shot.start) add(saved.copy(untilMs = shot.start))
            if (saved.untilMs > shot.end) add(saved.copy(fromMs = shot.end))
        }
    } + listOfNotNull(crop?.let { ShotCrop(shot.file, shot.start, shot.end, it) })

internal fun cropFromPlacement(sourceAspect: Float, preset: FrameAspect, framing: ClipFraming): SourceCrop {
    val placed = framing.placement(sourceAspect, preset.ratio ?: sourceAspect, FrameFit.FILL, cover = true)
    val w = (1f / placed.width).coerceIn(0.01f, 1f)
    val h = (1f / placed.height).coerceIn(0.01f, 1f)
    return SourceCrop((0.5f - placed.x / placed.width - w / 2f).coerceIn(0f, 1f - w),
        (0.5f - placed.y / placed.height - h / 2f).coerceIn(0f, 1f - h), w, h, preset)
}

internal fun SourceCrop.toPlacement(sourceAspect: Float): ClipFraming {
    val aspect = preset.ratio ?: sourceAspect
    val fill = framePlacement(sourceAspect, aspect, FrameFit.FILL, 0f, 0f)
    val scale = (1f / width / fill.width).coerceIn(1f, 8f)
    val w = fill.width * scale
    val h = fill.height * scale
    return ClipFraming(FrameFit.FILL,
        ((0.5f - left - width / 2f) * w / maxOf(0.5f, (w - 1f) / 2f)).coerceIn(-1f, 1f),
        ((0.5f - top - height / 2f) * h / maxOf(0.5f, (h - 1f) / 2f)).coerceIn(-1f, 1f),
        scale, manual = true)
}
