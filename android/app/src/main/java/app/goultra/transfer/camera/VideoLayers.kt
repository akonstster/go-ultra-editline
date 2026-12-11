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

    fun zones(x: Float, y: Float, progress: Float = 1f): List<VideoZone> {
        fun rect(l: Float, t: Float, r: Float, b: Float) = VideoZone(l, t, r, b)
        fun columns(split: List<Float>) = split.zipWithNext { l, r -> rect(l, 0f, r, 1f) }
        fun rows(split: List<Float>) = split.zipWithNext { t, b -> rect(0f, t, 1f, b) }
        val full = rect(0f, 0f, 1f, 1f)
        fun boundary(target: Float, edge: Float = 1f) = if (progress == 1f) target else edge + (target - edge) * progress
        val targetFirstX = (x - 1f / 6f).coerceIn(0.1f, 0.6f)
        val targetFirstY = (y - 1f / 6f).coerceIn(0.1f, 0.6f)
        val firstX = boundary(targetFirstX)
        val secondX = boundary((x + 1f / 6f).coerceIn(targetFirstX + 0.1f, 0.9f))
        val firstY = boundary(targetFirstY)
        val secondY = boundary((y + 1f / 6f).coerceIn(targetFirstY + 0.1f, 0.9f))
        val splitX = boundary(x)
        val splitY = boundary(y)
        val down = VideoPlane(1f, -1f, boundary(x - y))
        val up = VideoPlane(1f, 1f, boundary(x + y, 2f))
        return when (this) {
            FULL -> listOf(full)
            COLUMNS, WIDE_COLUMN -> columns(listOf(0f, splitX, 1f))
            ROWS, WIDE_ROW -> rows(listOf(0f, splitY, 1f))
            THREE_COLUMNS -> columns(listOf(0f, firstX, secondX, 1f))
            THREE_ROWS -> rows(listOf(0f, firstY, secondY, 1f))
            LARGE_LEFT -> listOf(rect(0f, 0f, splitX, 1f), rect(splitX, 0f, 1f, splitY), rect(splitX, splitY, 1f, 1f))
            GRID -> listOf(rect(0f, 0f, splitX, splitY), rect(splitX, 0f, 1f, splitY), rect(0f, splitY, splitX, 1f), rect(splitX, splitY, 1f, 1f))
            FOUR_LEFT -> listOf(rect(0f, 0f, splitX, 1f), rect(splitX, 0f, 1f, firstY), rect(splitX, firstY, 1f, secondY), rect(splitX, secondY, 1f, 1f))
            DIAGONAL_DOWN -> listOf(full.copy(planes = listOf(down)), full.copy(planes = listOf(-down)))
            DIAGONAL_UP -> listOf(full.copy(planes = listOf(up)), full.copy(planes = listOf(-up)))
            LARGE_TOP -> listOf(rect(0f, 0f, 1f, splitY), rect(0f, splitY, splitX, 1f), rect(splitX, splitY, 1f, 1f))
            DIAGONAL_BANDS -> {
                val a = down.copy(limit = boundary(x - y - 0.27f))
                val b = down.copy(limit = boundary(x - y + 0.27f))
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
    val entrance: VideoTransition = VideoTransition(),
    val exit: VideoTransition = VideoTransition(),
    internal val motionOffsetMs: Long = 0L,
    internal val motionDurationMs: Long = 0L,
    val firstZone: VideoLayer? = null,
    val splitBackground: SplitBackground = SplitBackground.PROJECT,
    internal val transitionBackground: Int? = null,
) {
    internal val hasPanelMotion: Boolean get() = entrance.mode != VideoTransitionMode.CUT ||
        exit.mode != VideoTransitionMode.CUT && exit.mode != VideoTransitionMode.NEXT_SHOT
    internal val hasMotion: Boolean get() = hasPanelMotion || exit.mode == VideoTransitionMode.NEXT_SHOT
    internal fun withMotion(duration: Long, offset: Long = 0L): VideoLayers =
        if (hasMotion) copy(motionDurationMs = duration, motionOffsetMs = offset) else this

    val extraSlots: Int get() = (layout?.slots ?: 2) - 1
    fun zones(progress: Float = 1f): List<VideoZone> = (layout ?: VideoLayout.FULL)
        .zones(x.coerceIn(0.15f, 0.85f), y.coerceIn(0.15f, 0.85f), progress)
    internal val splitFirstZone: VideoLayer? get() = firstZone?.takeIf { layout != null && layout != VideoLayout.FULL }

    internal fun zoneLayer(zone: Int): VideoLayer? = if (zone == 0) splitFirstZone else extra.getOrNull(zone - 1)
    internal fun withZoneLayer(zone: Int, layer: VideoLayer?): VideoLayers = if (zone == 0) copy(firstZone = layer)
        else copy(extra = List(maxOf(zone, extra.size)) { if (it == zone - 1) layer else extra.getOrNull(it) })

    internal fun mapLayers(transform: (VideoLayer) -> VideoLayer?): VideoLayers =
        copy(extra = extra.map { it?.let(transform) }, firstZone = firstZone?.let(transform))

    internal fun pictureLayers(): List<Pair<Int, VideoLayer>> =
        listOfNotNull(splitFirstZone?.let { 0 to it }) + extra.take(extraSlots).mapIndexedNotNull { i, layer ->
            layer?.let { (if (layout == null) 0 else i + 1) to it }
        }

    fun visibleLayers(): List<VideoLayer> = pictureLayers().map { it.second }
    internal fun pictureOnly(): VideoLayers = copy(
        baseMuted = null, baseVolume = 1.0,
        extra = extra.map { it?.copy(muted = true, volume = 1.0) },
        firstZone = firstZone?.copy(muted = true, volume = 1.0),
    )
    fun shifted(delta: Long): VideoLayers = mapLayers { if (it.camera == null) it.shifted(delta) else it }
        .copy(motionOffsetMs = if (motionDurationMs > 0) motionOffsetMs + delta else 0L)

    fun forMulticam(montage: Multicam, origin: Long, offset: Long): VideoLayers {
        val at = origin + offset
        val shifted = shifted(offset)
        return shifted.mapLayers { layer ->
            val angle = layer.camera
            if (angle == null) layer else montage.takes.filter { it.camera == angle && it.available(at) }
                .maxByOrNull { it.endMs ?: 0L }?.let {
                    layer.copy(file = it.file, fromMs = it.sourceFromMs + at - requireNotNull(it.startMs),
                        camera = null, sourceEndMs = it.sourceFromMs + it.lengthMs)
                }
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        layout?.let { put("layout", it.name) }
        firstZone?.let { put("firstZone", it.toJson()) }
        if (layout != null && layout != VideoLayout.FULL || splitBackground != SplitBackground.PROJECT)
            put("splitBackground", splitBackground.name)
        transitionBackground?.let { put("transitionBackground", it) }
        put("extra", JSONArray().apply { for (layer in extra) put(layer?.toJson() ?: JSONObject.NULL) })
        put("x", x.toDouble()).put("y", y.toDouble()).put("w", width.toDouble()).put("h", height.toDouble())
        put("mask", mask.name).put("edge", feather.toDouble()).put("opacity", opacity.toDouble()).put("invert", invert)
        put("blend", blend.name).put("base", baseFraming.toJson())
        baseMuted?.let { put("baseMuted", it) }
        if (baseVolume != 1.0) put("baseVolume", baseVolume)
        if (ovalTurned) put("ovalTurned", true)
        if (entrance != VideoTransition()) put("entrance", entrance.encode())
        if (exit != VideoTransition()) put("exit", exit.encode())
    }

    companion object {
        fun from(o: JSONObject): VideoLayers {
            fun value(key: String, default: Double, min: Float = 0f, max: Float = 1f) =
                o.optDouble(key, default).takeIf(Double::isFinite)?.toFloat()?.coerceIn(min, max) ?: default.toFloat()
            val extra = o.optJSONArray("extra")
            val layout = VideoLayout.entries.firstOrNull { it.name == o.optString("layout") }
            val savedBackground = SplitBackground.entries.firstOrNull { it.name == o.optString("splitBackground") }
            return VideoLayers(
                layout,
                (0 until minOf(extra?.length() ?: 0, 3)).map { extra?.optJSONObject(it)?.let(VideoLayer::from) },
                value("x", 0.5), value("y", 0.5), value("w", 0.55, 0.08f, 2f), value("h", 0.55, 0.08f, 2f),
                VideoMask.entries.firstOrNull { it.name == o.optString("mask") } ?: VideoMask.ROUNDED,
                value("edge", 0.04), value("opacity", 1.0), o.optBoolean("invert"),
                VideoBlend.entries.firstOrNull { it.name == o.optString("blend") } ?: VideoBlend.NORMAL,
                ClipFraming.decode(o.optJSONObject("base")),
                o.optBoolean("baseMuted").takeIf { o.has("baseMuted") },
                o.optDouble("baseVolume", 1.0).takeIf(Double::isFinite)?.coerceIn(0.0, 1.0) ?: 1.0,
                o.optBoolean("ovalTurned"),
                VideoTransition.decode(o.optJSONObject("entrance")),
                VideoTransition.decode(o.optJSONObject("exit")),
                firstZone = o.optJSONObject("firstZone")?.let(VideoLayer::from),
                splitBackground = savedBackground ?: if (layout != null && layout != VideoLayout.FULL)
                    SplitBackground.ORIGINAL else SplitBackground.PROJECT,
            )
        }
    }
}

/** A zone contributes picture and sound only while its source covers this part of the parent clip. */
internal fun splitAtLayerEdges(clip: ProjectClip): List<ProjectClip> {
    val layers = clip.videoLayers ?: return listOf(clip)
    if (layers.layout == null || layers.layout == VideoLayout.FULL) return listOf(clip)
    val ranges = layers.visibleLayers().map { it.rangeWithin(clip.durationMs) }
    val edges = (listOf(0L, clip.durationMs) + ranges.filterNot(LongRange::isEmpty)
        .flatMap { listOf(it.first, it.last + 1) }).distinct().sorted()
    return edges.zipWithNext().map { (start, end) ->
        val from = if (clip.role == ProjectClip.Role.STILL) 0L else clip.fromMs + start
        clip.copy(fromMs = from, toMs = from + end - start, videoLayers = layers.mapLayers { layer ->
            layer.takeIf { start in it.rangeWithin(clip.durationMs) }
        }.shifted(start))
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
            layout.pictureLayers().forEach { (zone, layer) ->
                // Slot zero remains the original shot, even when zone one shows another source.
                add(if (zone == 0) -1 else zone, layer.file, layer.fromMs, if (layer.muted) 0.0 else layer.volume)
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

internal data class ShotLayoutEdit(val range: LongRange, val layers: VideoLayers?)

internal fun ProjectClip.activeLayoutSections(): List<VideoLayoutSection> =
    if (videoLayers?.layout != null && videoLayers.layout != VideoLayout.FULL) videoLayoutSections
    else videoLayoutSections.filterNot { it.layers.layout == VideoLayout.FULL }

internal fun ProjectClip.withVideoLayers(layers: VideoLayers?, section: LongRange?): ProjectClip {
    val updated = if (section == null) copy(videoLayers = layers?.takeUnless { it.layout == VideoLayout.FULL })
    else {
        val style = if (layers?.layout == VideoLayout.FULL) VideoLayers(layout = VideoLayout.FULL) else layers
        copy(videoLayoutSections = activeLayoutSections().replaceSection(section.first, section.last + 1, style))
    }
    return updated.copy(videoLayoutSections = updated.activeLayoutSections())
}

internal fun ProjectClip.layoutForShot(shot: Multicam.Shot, at: Long, masterFrom: Long): ShotLayoutEdit {
    val sections = activeLayoutSections()
    val section = sections.lastOrNull { at in it.fromMs until it.untilMs }
    val start = if (section != null) maxOf(shot.start, section.fromMs) else {
        maxOf(shot.start, sections.filter { it.untilMs <= at }.maxOfOrNull { it.untilMs } ?: shot.start)
    }
    val end = if (section != null) minOf(shot.end, section.untilMs) else {
        minOf(shot.end, sections.filter { it.fromMs > at }.minOfOrNull { it.fromMs } ?: shot.end)
    }
    val layers = section?.layers ?: videoLayers?.takeIf { it.layout != null }
    val layoutOrigin = section?.fromMs ?: masterFrom
    return ShotLayoutEdit(start until end, layers?.shifted(start - layoutOrigin))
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
                        .map { it.layers.shifted(from - it.startMs).withMotion(it.durationMs, from - it.startMs) }))
            }
        }
    }
}
