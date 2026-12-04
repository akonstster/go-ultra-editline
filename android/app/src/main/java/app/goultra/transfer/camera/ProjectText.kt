package app.goultra.transfer.camera

import org.json.JSONObject
import kotlin.math.pow

enum class CaptionFont(val asset: String? = null, val defaultWeight: Int = 400) {
    SANS, BOLD(defaultWeight = 700), SERIF, MONO,
    MANROPE("manrope", 700), RUBIK("rubik", 600), OSWALD("oswald", 600), PLAYFAIR("playfairdisplay", 600),
}

data class CaptionStyle(
    val font: CaptionFont = CaptionFont.BOLD,
    val color: Int = -1,
    val background: Int = 0xD9000000.toInt(),
    val x: Float = 0.5f,
    val y: Float = 0.84f,
    val weight: Int? = null,
    val scale: Float = 1f,
    val outline: Float = 0f,
) {
    val fontWeight get() = weight ?: font.defaultWeight

    fun withTextColor(value: Int): CaptionStyle {
        val next = copy(color = value)
        if (background ushr 24 == 0 || captionContrast(value, background) >= 4.5) return next
        val contrasting = captionContrastColor(value)
        return next.copy(background = (background and 0xff000000.toInt()) or (contrasting and 0xffffff))
    }

    fun withBackground(value: Int): CaptionStyle =
        copy(background = value, color = if (value ushr 24 != 0 && captionContrast(color, value) < 4.5)
            captionContrastColor(value) else color)

    fun toJson() = JSONObject().put("font", font.name).put("color", color).put("background", background)
        .put("x", x.toDouble()).put("y", y.toDouble()).put("weight", weight ?: 0)
        .put("scale", scale.toDouble()).put("outline", outline.toDouble())

    companion object {
        internal const val MIN_SCALE = 0.5f
        internal const val MAX_SCALE = 2.25f

        fun from(o: JSONObject?) = if (o == null) CaptionStyle() else CaptionStyle(
            runCatching { CaptionFont.valueOf(o.optString("font")) }.getOrDefault(CaptionFont.BOLD),
            o.optInt("color", -1), o.optInt("background", 0xD9000000.toInt()),
            o.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f),
            o.optDouble("y", 0.84).toFloat().coerceIn(0f, 1f),
            o.optInt("weight").takeIf { it in 100..900 },
            o.optDouble("scale", 1.0).toFloat().coerceIn(MIN_SCALE, MAX_SCALE),
            o.optDouble("outline", 0.0).toFloat().coerceIn(0f, 0.15f),
        )
    }
}

internal enum class CaptionPreset(val style: CaptionStyle) {
    ORIGINAL(CaptionStyle()),
    NETFLIX(CaptionStyle(font = CaptionFont.MANROPE, weight = 600, background = 0x8c000000.toInt(), scale = 0.87f)),
    YOUTUBE(CaptionStyle(font = CaptionFont.SANS, weight = 500, background = 0, scale = 0.94f)),
    BOLD_YELLOW(CaptionStyle(font = CaptionFont.RUBIK, weight = 800, color = 0xffffd400.toInt(),
        background = 0, outline = 0.09f)),
    OUTLINED(CaptionStyle(font = CaptionFont.MANROPE, weight = 500, background = 0, scale = 0.88f, outline = 0.07f)),
    TIKTOK(CaptionStyle(font = CaptionFont.OSWALD, weight = 700, background = 0, y = 0.5f, scale = 1.28f, outline = 0.12f)),
}

internal enum class TitlePreset(val style: CaptionStyle) {
    OPENING(CaptionStyle(CaptionFont.PLAYFAIR, background = 0, y = 0.46f, weight = 700, scale = 1.95f, outline = 0.05f)),
    NAMEPLATE(CaptionStyle(CaptionFont.MANROPE, background = 0xe8203142.toInt(), x = 0.28f, y = 0.75f,
        weight = 700, scale = 1.22f)),
    CHAPTER(CaptionStyle(CaptionFont.OSWALD, color = 0xffffdf69.toInt(), background = 0xdc151920.toInt(),
        y = 0.27f, weight = 650, scale = 1.62f)),
}

enum class TextCueKind { CAPTION, TITLE }

internal fun captionContrast(a: Int, b: Int): Double {
    fun luminance(value: Int): Double {
        fun channel(shift: Int): Double {
            val v = ((value ushr shift) and 255) / 255.0
            return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
    val l1 = luminance(a) + 0.05
    val l2 = luminance(b) + 0.05
    return maxOf(l1, l2) / minOf(l1, l2)
}

internal fun captionContrastColor(color: Int): Int {
    val black = 0xff000000.toInt()
    return if (captionContrast(color, black) >= captionContrast(color, -1)) black else -1
}

data class ProjectTextCue(
    val id: String,
    val text: String,
    val fromMs: Long,
    val untilMs: Long,
    val style: CaptionStyle = CaptionStyle(),
    val groupId: String? = null,
    val sourceId: String? = null,
    val generated: Boolean = false,
    val edited: Boolean = false,
    val parentSourceId: String? = sourceId,
    val kind: TextCueKind = TextCueKind.CAPTION,
) {
    fun toJson() = JSONObject().put("id", id).put("text", text).put("from", fromMs).put("until", untilMs)
        .put("style", style.toJson()).put("group", groupId).put("source", sourceId)
        .put("generated", generated).put("edited", edited).put("parentSource", parentSourceId).put("kind", kind.name)

    companion object {
        fun from(o: JSONObject): ProjectTextCue? {
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
            val text = o.optString("text").takeIf { it.isNotBlank() } ?: return null
            val from = o.optLong("from", -1)
            val until = o.optLong("until", -1)
            if (from < 0 || until <= from) return null
            val source = o.optString("source").takeIf { it.isNotBlank() }
            return ProjectTextCue(id, text, from, until, CaptionStyle.from(o.optJSONObject("style")),
                o.optString("group").takeIf { it.isNotBlank() }, source,
                o.optBoolean("generated"), o.optBoolean("edited"),
                o.optString("parentSource").takeIf { it.isNotBlank() } ?: source,
                if (o.optString("kind") == TextCueKind.TITLE.name) TextCueKind.TITLE else TextCueKind.CAPTION)
        }
    }
}

internal data class CaptionSource(
    val id: String,
    val name: String,
    val uri: String?,
    val fromMs: Long,
    val untilMs: Long,
    val atMs: Long,
    val kind: Kind,
    val groupId: String? = null,
    val audible: Boolean = true,
) {
    enum class Kind(val priority: Int) { DUB(0), MASTER(1), VIDEO(2), AUDIO(3), ANGLE(4) }
    val endMs get() = atMs + untilMs - fromMs
    fun sourceAt(at: Long) = fromMs + at - atMs
    fun projectAt(at: Long) = atMs + at - fromMs
}

internal fun Project.captionSources(): List<CaptionSource> = buildList {
    val groupByMaster = multicamGroups.associateBy { it.masterId }
    for (audio in audioClips) {
        val group = groupByMaster[audio.id]
        val kind = when {
            audio.voiceover -> CaptionSource.Kind.DUB
            group != null -> CaptionSource.Kind.MASTER
            else -> CaptionSource.Kind.AUDIO
        }
        add(CaptionSource("audio:${audio.id}", audio.source.name, audio.source.uri, audio.fromMs, audio.sourceEndMs,
            audio.startMs, kind, group?.id, audio.volume > 0 && musicVolume > 0))
    }
    var at = 0L
    for (clip in clips) {
        if (clip.role != ProjectClip.Role.STILL && !MulticamGroup.isCard(clip.file) && clip.captionId != null) {
            add(CaptionSource("video:${clip.captionId}", clip.file, null, clip.fromMs, clip.toMs, at, CaptionSource.Kind.VIDEO,
                audible = videoVolume > 0 && !clip.muteSource))
        }
        at += clip.durationMs
    }
    for (group in multicamGroups) {
        val master = masterFor(group) ?: continue
        for (take in group.montage.takes) {
            if (take.cutaway || take.needsReview) continue
            val start = take.startMs ?: continue
            val first = maxOf(start, master.fromMs)
            val end = minOf(start + take.lengthMs, master.sourceEndMs)
            if (end <= first) continue
            add(CaptionSource("angle:${group.id}:${take.id}", take.file, null, take.sourceFromMs + first - start,
                take.sourceFromMs + end - start, master.startMs + first - master.fromMs, CaptionSource.Kind.ANGLE, group.id))
        }
    }
}

internal data class CaptionSpan(val source: CaptionSource, val fromMs: Long, val untilMs: Long)

internal fun captionSpeechPlan(sources: List<CaptionSource>, selected: String?): List<CaptionSpan> {
    val available = sources.filter { it.untilMs > it.fromMs }
    if (selected != null) return available.filter { it.id == selected }
        .map { CaptionSpan(it, it.fromMs, it.untilMs) }
    val input = available.filter { it.audible && it.kind != CaptionSource.Kind.ANGLE }
    val edges = input.flatMap { listOf(it.atMs, it.endMs) }.distinct().sorted()
    return buildList {
        for ((start, end) in edges.zipWithNext()) {
            val source = input.filter { it.atMs <= start && it.endMs >= end }.minByOrNull { it.kind.priority } ?: continue
            val last = lastOrNull()
            val span = CaptionSpan(source, source.sourceAt(start), source.sourceAt(end))
            if (last?.source == source && last.untilMs == span.fromMs) set(lastIndex, last.copy(untilMs = span.untilMs))
            else add(span)
        }
    }
}

internal data class PositionedText(val cue: ProjectTextCue, val fromMs: Long, val untilMs: Long)

internal enum class CaptionEdge { START, END, BOTH }

internal fun PositionedText.snapCaption(
    edge: CaptionEdge, neighbors: List<PositionedText>, toleranceMs: Long, limitMs: Long,
    minLength: Long = minOf(untilMs - fromMs, 100L),
): PositionedText {
    return neighbors.asSequence().flatMap { neighbor ->
        sequenceOf(
            (neighbor.untilMs - fromMs).takeIf { edge != CaptionEdge.END },
            (neighbor.fromMs - untilMs).takeIf { edge != CaptionEdge.START },
        ).filterNotNull()
    }.filter { it in -toleranceMs..toleranceMs }
        .map { shift ->
            val from = if (edge == CaptionEdge.END) fromMs else fromMs + shift
            val until = if (edge == CaptionEdge.START) untilMs else untilMs + shift
            shift to copy(fromMs = from, untilMs = until)
        }.filter { (_, item) -> item.fromMs >= 0L && item.untilMs <= limitMs && item.untilMs - item.fromMs >= minLength }
        .minWithOrNull(compareBy<Pair<Long, PositionedText>> { (_, item) ->
            neighbors.count { it.fromMs < item.untilMs && it.untilMs > item.fromMs }
        }.thenBy { kotlin.math.abs(it.first) })?.second ?: this
}

internal fun CaptionStyle.withAppearanceFrom(style: CaptionStyle): CaptionStyle = style.copy(x = x, y = y)

internal data class CaptionRow(val item: PositionedText, val row: Int, val overlaps: Boolean)

internal fun captionRows(captions: List<PositionedText>): List<CaptionRow> {
    val ordered = captions.sortedWith(compareBy(PositionedText::fromMs, PositionedText::untilMs))
    val rowEnds = mutableListOf<Long>()
    var previousEnd = Long.MIN_VALUE
    return ordered.mapIndexed { index, item ->
        val free = rowEnds.indexOfFirst { it <= item.fromMs }
        val row = if (free >= 0) free else rowEnds.size
        if (row == rowEnds.size) rowEnds.add(item.untilMs) else rowEnds[row] = item.untilMs
        val overlaps = previousEnd > item.fromMs || ordered.getOrNull(index + 1)?.let { it.fromMs < item.untilMs } == true
        previousEnd = maxOf(previousEnd, item.untilMs)
        CaptionRow(item, row, overlaps)
    }
}

internal fun ProjectTextCue.inCaptionScope(groupId: String?): Boolean = groupId == null || this.groupId == groupId

internal fun Project.repositionCaption(cue: ProjectTextCue, timelineGroup: String?, from: Long, until: Long): ProjectTextCue? {
    val scope = cue.groupId?.let(::group)?.let(::masterFor)
    val origin = timelineGroup?.let(::group)?.let(::masterFor)?.startMs ?: 0L
    val absoluteStart = maxOf(origin + from, scope?.startMs ?: 0L)
    val absoluteEnd = minOf(origin + until, scope?.endMs ?: Long.MAX_VALUE)
    if (absoluteEnd <= absoluteStart) return null
    val parent = cue.parentSourceId ?: cue.sourceId
    val anchor = parent?.let { id ->
        captionSources().firstOrNull { it.id == id && absoluteStart >= it.atMs && absoluteEnd <= it.endMs }
    }
    val groupStart = scope?.startMs ?: 0L
    return cue.copy(fromMs = anchor?.sourceAt(absoluteStart) ?: absoluteStart - groupStart,
        untilMs = anchor?.sourceAt(absoluteEnd) ?: absoluteEnd - groupStart,
        sourceId = anchor?.id, parentSourceId = parent, edited = true)
}

internal fun ProjectTextCue.replacedByRecognition(groupId: String?, full: Boolean, sourceIds: Set<String>): Boolean =
    kind == TextCueKind.CAPTION && generated && inCaptionScope(groupId) && (full || parentSourceId in sourceIds)

internal fun Project.positionedText(groupId: String? = null): List<PositionedText> {
    if (textCues.isEmpty()) return emptyList()
    val sources = captionSources().groupBy { it.id }
    val masters = multicamGroups.mapNotNull { group -> masterFor(group)?.let { group.id to it } }.toMap()
    val origin = masters[groupId]?.startMs ?: 0L
    return textCues.flatMap { cue ->
        if (!cue.inCaptionScope(groupId)) return@flatMap emptyList()
        val master = cue.groupId?.let { masters[it] ?: return@flatMap emptyList() }
        val groupStart = master?.startMs ?: 0L
        val anchors = cue.sourceId?.let { sources[it].orEmpty() } ?: listOf(null)
        anchors.mapNotNull { source ->
            val from = if (source == null) groupStart + cue.fromMs else source.projectAt(maxOf(cue.fromMs, source.fromMs))
            val until = if (source == null) groupStart + cue.untilMs else source.projectAt(minOf(cue.untilMs, source.untilMs))
            val end = minOf(until, master?.endMs ?: Long.MAX_VALUE)
            if (end > from) PositionedText(cue, from - origin, end - origin) else null
        }
    }.sortedBy { it.fromMs }
}
