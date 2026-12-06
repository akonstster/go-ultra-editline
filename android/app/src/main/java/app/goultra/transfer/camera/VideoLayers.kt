package app.goultra.transfer.camera

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

enum class VideoMask { CIRCLE, OVAL, RECTANGLE, ROUNDED, DIAMOND, HORIZONTAL, VERTICAL, DIAGONAL, HEART, STAR }
enum class VideoBlend { NORMAL, MULTIPLY, SCREEN, OVERLAY }

enum class VideoLayout(val slots: Int) {
    FULL(1), COLUMNS(2), WIDE_COLUMN(2), ROWS(2), WIDE_ROW(2), THREE_COLUMNS(3), THREE_ROWS(3),
    LARGE_LEFT(3), GRID(4), FOUR_LEFT(4), DIAGONAL_DOWN(2), DIAGONAL_UP(2), LARGE_TOP(3),
    DIAGONAL_BANDS(3), DIAGONAL_GRID(4);

    fun zones(x: Float, y: Float): List<VideoZone> {
        fun rect(l: Float, t: Float, r: Float, b: Float) = VideoZone(l, t, r, b)
        fun columns(split: List<Float>) = split.zipWithNext { l, r -> rect(l, 0f, r, 1f) }
        fun rows(split: List<Float>) = split.zipWithNext { t, b -> rect(0f, t, 1f, b) }
        val full = rect(0f, 0f, 1f, 1f)
        val firstX = (x - 1f / 6f).coerceIn(0.1f, 0.6f)
        val secondX = (x + 1f / 6f).coerceIn(firstX + 0.1f, 0.9f)
        val firstY = (y - 1f / 6f).coerceIn(0.1f, 0.6f)
        val secondY = (y + 1f / 6f).coerceIn(firstY + 0.1f, 0.9f)
        val down = VideoPlane(1f, -1f, x - y)
        val up = VideoPlane(1f, 1f, x + y)
        return when (this) {
            FULL -> listOf(full)
            COLUMNS, WIDE_COLUMN -> columns(listOf(0f, x, 1f))
            ROWS, WIDE_ROW -> rows(listOf(0f, y, 1f))
            THREE_COLUMNS -> columns(listOf(0f, firstX, secondX, 1f))
            THREE_ROWS -> rows(listOf(0f, firstY, secondY, 1f))
            LARGE_LEFT -> listOf(rect(0f, 0f, x, 1f), rect(x, 0f, 1f, y), rect(x, y, 1f, 1f))
            GRID -> listOf(rect(0f, 0f, x, y), rect(x, 0f, 1f, y), rect(0f, y, x, 1f), rect(x, y, 1f, 1f))
            FOUR_LEFT -> listOf(rect(0f, 0f, x, 1f), rect(x, 0f, 1f, firstY), rect(x, firstY, 1f, secondY), rect(x, secondY, 1f, 1f))
            DIAGONAL_DOWN -> listOf(full.copy(planes = listOf(down)), full.copy(planes = listOf(-down)))
            DIAGONAL_UP -> listOf(full.copy(planes = listOf(up)), full.copy(planes = listOf(-up)))
            LARGE_TOP -> listOf(rect(0f, 0f, 1f, y), rect(0f, y, x, 1f), rect(x, y, 1f, 1f))
            DIAGONAL_BANDS -> {
                val a = down.copy(limit = down.limit - 0.27f)
                val b = down.copy(limit = down.limit + 0.27f)
                listOf(full.copy(planes = listOf(a)), full.copy(planes = listOf(-a, b)), full.copy(planes = listOf(-b)))
            }
            DIAGONAL_GRID -> listOf(full.copy(planes = listOf(down, up)), full.copy(planes = listOf(-down, up)),
                full.copy(planes = listOf(down, -up)), full.copy(planes = listOf(-down, -up)))
        }
    }

    val initialX: Float get() = if (this in listOf(WIDE_COLUMN, LARGE_LEFT, FOUR_LEFT)) 0.66f else 0.5f
    val initialY: Float get() = if (this in listOf(WIDE_ROW, LARGE_TOP)) 0.66f else 0.5f
}

data class VideoPlane(val x: Float, val y: Float, val limit: Float) {
    operator fun unaryMinus() = VideoPlane(-x, -y, -limit)
    fun distance(point: VideoPoint) = x * point.x + y * point.y - limit
}

data class VideoPoint(val x: Float, val y: Float)
data class VideoZone(val left: Float, val top: Float, val right: Float, val bottom: Float,
                              val planes: List<VideoPlane> = emptyList()) {
    fun outline(): List<VideoPoint> = planes.fold(listOf(VideoPoint(left, top), VideoPoint(right, top),
        VideoPoint(right, bottom), VideoPoint(left, bottom))) { shape, plane ->
        if (shape.isEmpty()) return@fold shape
        buildList {
            var before = shape.last()
            for (after in shape) {
                val a = plane.distance(before)
                val b = plane.distance(after)
                if ((a > 0) != (b > 0) && abs(a - b) > 1e-6f) {
                    val t = a / (a - b)
                    add(VideoPoint(before.x + (after.x - before.x) * t, before.y + (after.y - before.y) * t))
                }
                if (b <= 0f) add(after)
                before = after
            }
        }
    }
}

data class VideoLayer(val file: String, val fromMs: Long = 0L,
                      val framing: ClipFraming = ClipFraming(FrameFit.FILL), val camera: Int? = null,
                      val muted: Boolean = true, val volume: Double = 1.0,
                      val delayMs: Long = 0L, val sourceEndMs: Long? = null) {
    internal fun shifted(delta: Long): VideoLayer {
        val source = fromMs + delta - delayMs
        return copy(fromMs = source.coerceAtLeast(0L), delayMs = (-source).coerceAtLeast(0L))
    }

    internal fun rangeWithin(durationMs: Long): LongRange {
        val remaining = sourceEndMs?.let { (it - fromMs).coerceAtLeast(0L) } ?: durationMs
        return delayMs until (delayMs + minOf(remaining, (durationMs - delayMs).coerceAtLeast(0L)))
    }

    internal fun alignBy(deltaMs: Long, durationMs: Long): VideoLayer {
        val minimum = minOf(durationMs, sourceEndMs ?: durationMs, 100L)
        val latest = durationMs - minimum
        val earliest = -(sourceEndMs?.minus(minimum) ?: Long.MAX_VALUE)
        val start = (delayMs - fromMs + deltaMs).coerceIn(earliest, latest)
        return copy(fromMs = (-start).coerceAtLeast(0L), delayMs = start.coerceAtLeast(0L))
    }

    fun toJson(): JSONObject = JSONObject().put("file", file).put("from", fromMs).put("frame", framing.toJson()).also {
        camera?.let { value -> it.put("camera", value) }
        if (!muted) it.put("muted", false)
        if (volume != 1.0) it.put("volume", volume)
        if (delayMs > 0) it.put("delay", delayMs)
        sourceEndMs?.let { end -> it.put("sourceEnd", end) }
    }
    companion object {
        fun from(json: JSONObject): VideoLayer? {
            val name = json.optString("file").takeIf { it.isNotBlank() } ?: return null
            return VideoLayer(name, json.optLong("from").coerceAtLeast(0L), ClipFraming.decode(json.optJSONObject("frame")),
                json.optInt("camera", -1).takeIf { it >= 0 }, json.optBoolean("muted", true),
                json.optDouble("volume", 1.0).takeIf(Double::isFinite)?.coerceIn(0.0, 1.0) ?: 1.0,
                json.optLong("delay").coerceAtLeast(0L), json.optLong("sourceEnd").takeIf { it > 0L })
        }
    }
}

data class VideoLayers(
    val layout: VideoLayout? = null,
    val extra: List<VideoLayer?> = emptyList(),
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val width: Float = 0.55f,
    val height: Float = 0.55f,
    val mask: VideoMask = VideoMask.ROUNDED,
    val feather: Float = 0.04f,
    val opacity: Float = 1f,
    val invert: Boolean = false,
    val blend: VideoBlend = VideoBlend.NORMAL,
    val baseFraming: ClipFraming = ClipFraming(FrameFit.FILL),
    val baseMuted: Boolean? = null,
    val baseVolume: Double = 1.0,
    val ovalTurned: Boolean = false,
) {
    val extraSlots: Int get() = (layout?.slots ?: 2) - 1
    fun zones(): List<VideoZone> = (layout ?: VideoLayout.FULL).zones(x.coerceIn(0.15f, 0.85f), y.coerceIn(0.15f, 0.85f))
    fun visibleLayers(): List<VideoLayer> = extra.take(extraSlots).filterNotNull()
    internal fun pictureOnly(): VideoLayers = copy(
        baseMuted = null, baseVolume = 1.0,
        extra = extra.map { it?.copy(muted = true, volume = 1.0) },
    )
    fun shifted(delta: Long): VideoLayers = copy(extra = extra.map { layer ->
        layer?.let { if (it.camera == null) it.shifted(delta) else it }
    })

    fun forMulticam(montage: Multicam, origin: Long, offset: Long): VideoLayers {
        val at = origin + offset
        val shifted = shifted(offset)
        return shifted.copy(extra = shifted.extra.map { layer ->
            val angle = layer?.camera
            if (angle == null) layer else montage.takes.filter { it.camera == angle && it.available(at) }
                .maxByOrNull { it.endMs ?: 0L }?.let {
                    layer.copy(file = it.file, fromMs = it.sourceFromMs + at - requireNotNull(it.startMs), camera = null)
                }
        })
    }

    fun toJson(): JSONObject = JSONObject().apply {
        layout?.let { put("layout", it.name) }
        put("extra", JSONArray().apply { for (layer in extra) put(layer?.toJson() ?: JSONObject.NULL) })
        put("x", x.toDouble()).put("y", y.toDouble()).put("w", width.toDouble()).put("h", height.toDouble())
        put("mask", mask.name).put("edge", feather.toDouble()).put("opacity", opacity.toDouble()).put("invert", invert)
        put("blend", blend.name).put("base", baseFraming.toJson())
        baseMuted?.let { put("baseMuted", it) }
        if (baseVolume != 1.0) put("baseVolume", baseVolume)
        if (ovalTurned) put("ovalTurned", true)
    }

    companion object {
        fun from(o: JSONObject): VideoLayers {
            fun value(key: String, default: Double, min: Float = 0f, max: Float = 1f) =
                o.optDouble(key, default).takeIf(Double::isFinite)?.toFloat()?.coerceIn(min, max) ?: default.toFloat()
            val extra = o.optJSONArray("extra")
            return VideoLayers(
                VideoLayout.entries.firstOrNull { it.name == o.optString("layout") },
                (0 until minOf(extra?.length() ?: 0, 3)).map { extra?.optJSONObject(it)?.let(VideoLayer::from) },
                value("x", 0.5), value("y", 0.5), value("w", 0.55, 0.08f, 2f), value("h", 0.55, 0.08f, 2f),
                VideoMask.entries.firstOrNull { it.name == o.optString("mask") } ?: VideoMask.ROUNDED,
                value("edge", 0.04), value("opacity", 1.0), o.optBoolean("invert"),
                VideoBlend.entries.firstOrNull { it.name == o.optString("blend") } ?: VideoBlend.NORMAL,
                ClipFraming.decode(o.optJSONObject("base")),
                o.optBoolean("baseMuted").takeIf { o.has("baseMuted") },
                o.optDouble("baseVolume", 1.0).takeIf(Double::isFinite)?.coerceIn(0.0, 1.0) ?: 1.0,
                o.optBoolean("ovalTurned"),
            )
        }
    }
}

/** A zone contributes picture and sound only while its source covers this part of the parent clip. */
internal fun splitAtLayerEdges(clip: ProjectClip): List<ProjectClip> {
    val layers = clip.videoLayers ?: return listOf(clip)
    if (layers.layout == null || layers.layout == VideoLayout.FULL) return listOf(clip)
    val ranges = layers.extra.take(layers.extraSlots).map { it?.rangeWithin(clip.durationMs) }
    val edges = (listOf(0L, clip.durationMs) + ranges.filterNotNull().filterNot(LongRange::isEmpty)
        .flatMap { listOf(it.first, it.last + 1) }).distinct().sorted()
    return edges.zipWithNext().map { (start, end) ->
        val from = if (clip.role == ProjectClip.Role.STILL) 0L else clip.fromMs + start
        clip.copy(fromMs = from, toMs = from + end - start, videoLayers = layers.copy(extra = layers.extra
            .mapIndexed { i, layer -> layer?.takeIf { ranges.getOrNull(i)?.contains(start) == true }?.shifted(start) }))
    }
}

internal data class LayoutAudioSpan(val slot: Int, val file: String, val startMs: Long, val fromMs: Long,
                                    val durationMs: Long, val volume: Double)

internal fun layoutAudioSpans(clips: List<ProjectClip>): List<LayoutAudioSpan> {
    val spans = mutableListOf<LayoutAudioSpan>()
    val latest = mutableMapOf<Int, Int>()
    var time = 0L
    for (clip in clips) {
        fun add(slot: Int, file: String, from: Long, volume: Double) {
            val index = latest[slot]
            val last = index?.let { spans[it] }
            if (index != null && last != null && last.file == file && last.volume == volume &&
                last.startMs + last.durationMs == time && last.fromMs + last.durationMs == from) {
                spans[index] = last.copy(durationMs = last.durationMs + clip.durationMs)
            } else {
                latest[slot] = spans.size
                spans += LayoutAudioSpan(slot, file, time, from, clip.durationMs, volume)
            }
        }
        clip.videoLayers?.takeIf { it.layout != null && it.layout != VideoLayout.FULL }?.let { layout ->
            if (clip.role != ProjectClip.Role.STILL && clip.muteSource && layout.baseMuted != null) {
                add(0, clip.file, clip.fromMs, if (layout.baseMuted) 0.0 else layout.baseVolume)
            }
            layout.extra.take(layout.extraSlots).forEachIndexed { index, layer ->
                if (layer != null) add(index + 1, layer.file, layer.fromMs, if (layer.muted) 0.0 else layer.volume)
            }
        }
        time += clip.durationMs
    }
    return spans
}

data class ProjectVideoOverlay(
    val id: String,
    val startMs: Long,
    val toMs: Long,
    val sourceLengthMs: Long,
    val layers: VideoLayers,
    val volume: Double = 1.0,
    val muted: Boolean = false,
) {
    val source: VideoLayer get() = requireNotNull(layers.extra.first())
    val durationMs: Long get() = toMs - source.fromMs
    val endMs: Long get() = startMs + durationMs

    internal fun audioClip(uri: String): ProjectAudioClip = ProjectAudioClip(
        "video-overlay:$id", ProjectMusic(uri, name = source.file, lengthMs = sourceLengthMs),
        startMs = startMs, fromMs = source.fromMs, toMs = toMs, volume = if (muted) 0.0 else volume,
    )

    fun trimStart(deltaMs: Long): ProjectVideoOverlay {
        val delta = deltaMs.coerceIn(maxOf(-startMs, -source.fromMs), durationMs - minOf(durationMs, 100L))
        return copy(startMs = startMs + delta, layers = layers.shifted(delta))
    }

    fun trimEnd(deltaMs: Long): ProjectVideoOverlay =
        copy(toMs = (toMs + deltaMs).coerceIn(source.fromMs + minOf(durationMs, 100L), sourceLengthMs))

    fun toJson(): JSONObject = JSONObject().put("id", id).put("start", startMs).put("to", toMs)
        .put("length", sourceLengthMs).put("layers", layers.toJson()).put("volume", volume).put("muted", muted)

    companion object {
        fun from(json: JSONObject): ProjectVideoOverlay? {
            val id = json.optString("id").takeIf { it.isNotBlank() } ?: return null
            val layers = json.optJSONObject("layers")?.let(VideoLayers::from) ?: return null
            val source = layers.extra.firstOrNull() ?: return null
            val to = json.optLong("to")
            val length = json.optLong("length")
            if (layers.layout != null || source.camera != null || to <= source.fromMs || length < to) return null
            return ProjectVideoOverlay(id, json.optLong("start").coerceAtLeast(0L), to, length,
                layers.copy(extra = listOf(source)),
                json.optDouble("volume", 1.0).takeIf(Double::isFinite)?.coerceIn(0.0, 1.0) ?: 1.0,
                json.optBoolean("muted"))
        }
    }
}

data class VideoLayoutSection(val fromMs: Long, val untilMs: Long, val layers: VideoLayers) {
    fun toJson(): JSONObject = JSONObject().put("from", fromMs).put("until", untilMs).put("layers", layers.toJson())

    companion object {
        fun from(json: JSONObject): VideoLayoutSection? {
            val from = json.optLong("from", -1)
            val until = json.optLong("until")
            val layers = json.optJSONObject("layers")?.let(VideoLayers::from)
            return if (from >= 0L && until > from && layers?.layout != null) VideoLayoutSection(from, until, layers) else null
        }
    }
}

internal fun List<VideoLayoutSection>.replaceSection(from: Long, until: Long, layers: VideoLayers?): List<VideoLayoutSection> =
    (flatMap { item ->
        if (item.untilMs <= from || item.fromMs >= until) listOf(item)
        else buildList {
            if (item.fromMs < from) add(item.copy(untilMs = from))
            if (item.untilMs > until) add(item.copy(fromMs = until, layers = item.layers.shifted(until - item.fromMs)))
        }
    } + listOfNotNull(layers?.let { VideoLayoutSection(from, until, it) })).sortedBy { it.fromMs }

internal fun composeVideoOverlays(base: List<ProjectClip>, overlays: List<ProjectVideoOverlay>): List<ProjectClip> {
    if (overlays.isEmpty()) return base
    val videoEnd = base.sumOf { it.durationMs }
    val extra = (overlays.maxOf { it.endMs } - videoEnd).coerceAtLeast(0L)
    val input = if (extra > 0L) base + ProjectClip(Multicam.GAP_FILE, 0L, extra, role = ProjectClip.Role.STILL) else base
    var cursor = 0L
    return buildList {
        for (clip in input) {
            val start = cursor
            val end = start + clip.durationMs
            cursor = end
            val visible = overlays.filter { it.startMs < end && it.endMs > start }
            if (visible.isEmpty()) {
                add(clip)
                continue
            }
            val boundaries = (listOf(start, end) + visible.flatMap { listOf(it.startMs, it.endMs) }
                .filter { it > start && it < end }).distinct().sorted()
            boundaries.zipWithNext().forEach { (from, until) ->
                val delta = from - start
                val inputFrom = if (clip.role == ProjectClip.Role.STILL) 0L else clip.fromMs + delta
                add(clip.copy(fromMs = inputFrom, toMs = inputFrom + until - from,
                    videoLayers = clip.videoLayers?.shifted(delta),
                    overlayStack = visible.filter { it.startMs <= from && it.endMs > from }
                        .map { it.layers.shifted(from - it.startMs) }))
            }
        }
    }
}
