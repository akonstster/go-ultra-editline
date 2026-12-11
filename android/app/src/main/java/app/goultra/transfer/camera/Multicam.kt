package app.goultra.transfer.camera

import org.json.JSONArray
import org.json.JSONObject

data class MulticamSpan(val fromMs: Long, val toMs: Long, val offsetMs: Long, val alternatives: List<Long> = emptyList()) {
    val timelineStart: Long get() = fromMs + offsetMs
    val timelineEnd: Long get() = toMs + offsetMs

    fun overlaps(other: MulticamSpan): Boolean =
        timelineStart < other.timelineEnd && other.timelineStart < timelineEnd
}

data class MulticamTake(
    val file: String,
    val camera: Int,
    val lengthMs: Long,
    val startMs: Long? = null,
    val needsReview: Boolean = false,
    val sourceFromMs: Long = 0L,
    val proposedSpans: List<MulticamSpan> = emptyList(),
    val driftMs: Long? = null,
    val replacesPlacement: Boolean = false,
    val cutaway: Boolean = false,
    val sceneCutsMs: List<Long> = emptyList(),
) {
    val id: String get() = when {
        replacesPlacement -> "review:$file"
        sourceFromMs == 0L -> file
        else -> "$file@$sourceFromMs"
    }
    val endMs: Long? get() = startMs?.plus(lengthMs)
    val previewStartMs: Long get() = startMs ?: 0L
    fun available(at: Long): Boolean = !cutaway && !needsReview && startMs != null && at >= startMs && at - startMs < lengthMs

    fun confirmedSpans(): List<MulticamSpan> = proposedSpans.filter { span ->
        span.alternatives.isEmpty() && proposedSpans.none { it != span && it.alternatives.isEmpty() && it.overlaps(span) }
    }

    fun sceneRanges(): List<LongRange> = (listOf(0L) + sceneCutsMs + lengthMs).zipWithNext { from, until ->
        (sourceFromMs + from) until (sourceFromMs + until)
    }
}

data class MulticamCutaway(val file: String, val atMs: Long, val fromMs: Long, val lengthMs: Long, val manual: Boolean = false) {
    val endMs: Long get() = atMs + lengthMs
}

enum class CutawayMode { ACCENTS, FILL_GAPS, MANUAL }
enum class CameraRole { AUTO, PRIMARY, BACKUP, ACCENT }
enum class ShotSize { UNSPECIFIED, WIDE, MEDIUM, CLOSE }
data class CameraPlan(val role: CameraRole = CameraRole.AUTO, val size: ShotSize = ShotSize.UNSPECIFIED)

/** Switches use reference time. Each take maps its own source range onto that timeline. */
data class Multicam(
    val referenceFile: String,
    val referenceLengthMs: Long,
    val takes: List<MulticamTake>,
    val switches: Map<Long, Int> = emptyMap(),
    val manualCuts: Set<Long> = emptySet(),
    val cutaways: List<MulticamCutaway> = emptyList(),
    val lockedShots: List<LongRange> = emptyList(),
    val splitCuts: Set<Long> = emptySet(),
) {
    val cameras: List<Int> get() = takes.map { it.camera }.distinct().sorted()
    val durationMs: Long get() = maxOf(referenceLengthMs, takes.filterNot { it.needsReview }.mapNotNull { it.endMs }.maxOrNull() ?: 0)
    val layoutMs: Long get() = maxOf(durationMs, takes.maxOfOrNull { it.previewStartMs + it.lengthMs } ?: 0L)

    fun audition(file: String, fromMs: Long = 0L, untilMs: Long = layoutMs): List<ProjectClip> {
        val selected = takes.firstOrNull { it.id == file } ?: return clips()
        val sameCamera = takes.filter { it.camera == selected.camera && it.id != selected.id && it.startMs != null && !it.needsReview }
        val tentative = selected.previewStartMs
        val start = if ((selected.needsReview || selected.startMs == null) &&
            (tentative >= untilMs || tentative + selected.lengthMs <= fromMs)) fromMs else tentative
        val audible = selected.copy(startMs = start, needsReview = false)
        return copy(referenceFile = selected.file, referenceLengthMs = layoutMs,
            takes = listOf(audible) + sameCamera, switches = emptyMap(), manualCuts = emptySet(),
            cutaways = emptyList(), lockedShots = emptyList(), splitCuts = emptySet())
            .clips(auditionFile = selected.id, fromMs = fromMs, untilMs = untilMs)
    }

    fun acceptPartialAlignment(id: String, selected: List<MulticamSpan>? = null): Multicam? {
        val take = takes.firstOrNull { it.id == id && it.needsReview } ?: return null
        val spans = (selected ?: take.confirmedSpans()).sortedBy { it.fromMs }
        if (spans.isEmpty() || spans.any { it.fromMs < 0 || it.toMs > take.lengthMs || it.toMs - it.fromMs < 100L } ||
            spans.zipWithNext().any { (a, b) -> a.toMs > b.fromMs } ||
            spans.sortedBy { it.timelineStart }.zipWithNext().any { (a, b) -> a.overlaps(b) }) return null
        val parts = spans.map { span ->
            take.copy(sourceFromMs = take.sourceFromMs + span.fromMs, lengthMs = span.toMs - span.fromMs,
                startMs = span.timelineStart, needsReview = false, proposedSpans = emptyList(), driftMs = null,
                replacesPlacement = false)
        }
        return replaceReview(take, parts)
    }

    fun keepWholeTake(id: String): Multicam? {
        val take = takes.firstOrNull { it.id == id && it.needsReview && it.startMs != null } ?: return null
        return replaceReview(take, listOf(take.copy(needsReview = false, proposedSpans = emptyList(),
            driftMs = null, replacesPlacement = false)))
    }

    fun keepCutaway(id: String): Multicam? {
        val take = takes.firstOrNull { it.id == id && !it.cutaway && it.lengthMs >= 500L && it.file != referenceFile }
            ?: return null
        return replaceReview(take, listOf(take.copy(startMs = null, needsReview = false, proposedSpans = emptyList(),
            driftMs = null, replacesPlacement = false, cutaway = true)))
    }

    fun reopenCutaway(id: String): Multicam? {
        val take = takes.firstOrNull { it.id == id && it.cutaway } ?: return null
        return copy(takes = takes.map {
            if (it.id == id) take.copy(startMs = null, needsReview = true, cutaway = false) else it
        }, cutaways = cutaways.filterNot { it.file == take.file })
    }

    fun placeCutaway(id: String, atMs: Long, untilMs: Long, source: LongRange? = null): Multicam? {
        val take = takes.firstOrNull { it.id == id && it.cutaway } ?: return null
        if (cutaways.any { it.manual && atMs in it.atMs until it.endMs }) return null
        val end = minOf(untilMs, cutaways.filter { it.manual && it.atMs > atMs }.minOfOrNull { it.atMs } ?: untilMs)
        val from = source?.first ?: take.sourceFromMs
        val sourceEnd = take.sourceFromMs + take.lengthMs
        if (from !in take.sourceFromMs until sourceEnd) return null
        val length = minOf(source?.let { it.last - it.first + 1L } ?: 3_000L, sourceEnd - from, end - atMs)
        if (length < 100L) return null
        return withCutaway(null, MulticamCutaway(take.file, atMs, from, length, manual = true))
    }

    internal fun placeCutaway(id: String, groupMs: Long, master: ProjectAudioClip, source: LongRange? = null): Multicam? =
        if (groupMs in 0L until master.durationMs) placeCutaway(id, master.fromMs + groupMs, master.sourceEndMs, source) else null

    fun moveCutaway(cut: MulticamCutaway, atMs: Long, fromMs: Long, untilMs: Long): Multicam? {
        if (cut !in cutaways || untilMs - fromMs < cut.lengthMs) return null
        val moved = cut.copy(atMs = atMs.coerceIn(fromMs, untilMs - cut.lengthMs), manual = true)
        return withCutaway(cut, moved)
    }

    internal fun applyCutawayDrag(cut: MulticamCutaway, edited: MulticamCutaway, from: Long, until: Long): Multicam? {
        if (cut !in cutaways || edited.file != cut.file || edited.lengthMs < 100L ||
            edited.atMs < from || edited.endMs > until ||
            cutaways.any { it != cut && it.atMs < edited.endMs && it.endMs > edited.atMs } ||
            takes.none { it.cutaway && it.file == edited.file && edited.fromMs >= it.sourceFromMs &&
                edited.fromMs + edited.lengthMs <= it.sourceFromMs + it.lengthMs }) return null
        return withCutaway(cut, edited.copy(manual = true))
    }

    fun trimCutaway(cut: MulticamCutaway, source: LongRange, fromMs: Long, untilMs: Long): Multicam? {
        val length = source.last - source.first + 1L
        if (cut !in cutaways || length < 100L || cut.atMs < fromMs || cut.atMs + length > untilMs ||
            takes.none { it.cutaway && it.file == cut.file && source.first >= it.sourceFromMs &&
                source.last < it.sourceFromMs + it.lengthMs }) return null
        return withCutaway(cut, cut.copy(fromMs = source.first, lengthMs = length, manual = true))
    }

    private fun withCutaway(previous: MulticamCutaway?, placed: MulticamCutaway): Multicam? {
        val others = cutaways.filterNot { it == previous }
        if (others.any { it.manual && it.atMs < placed.endMs && it.endMs > placed.atMs }) return null
        val remaining = others.flatMap { cut ->
            if (cut.endMs <= placed.atMs || cut.atMs >= placed.endMs) listOf(cut)
            else buildList {
                if (placed.atMs - cut.atMs >= 100L) add(cut.copy(lengthMs = placed.atMs - cut.atMs))
                if (cut.endMs - placed.endMs >= 100L) add(cut.copy(atMs = placed.endMs,
                    fromMs = cut.fromMs + placed.endMs - cut.atMs, lengthMs = cut.endMs - placed.endMs))
            }
        }
        return copy(cutaways = (remaining + placed).sortedBy { it.atMs })
    }

    fun withMembers(members: List<MulticamTake>): Multicam {
        if (members.isEmpty()) return copy(takes = emptyList(), switches = emptyMap(), manualCuts = emptySet(),
            cutaways = emptyList(), lockedShots = emptyList(), splitCuts = emptySet())
        val requested = members.associateBy { it.file }
        val kept = takes.filter { it.file in requested }.map { old ->
            val next = requested.getValue(old.file)
            when {
                next.cutaway != old.cutaway -> next
                old.cutaway -> old.copy(camera = next.camera, lengthMs = maxOf(old.lengthMs, next.lengthMs))
                else -> old.copy(camera = next.camera)
            }
        }.distinctBy { it.id }
        val added = members.filter { next -> kept.none { it.file == next.file } }
        val nextTakes = kept + added
        val keptCuts = switches.mapNotNull { (at, angle) ->
            val old = takes.firstOrNull { it.camera == angle && it.available(at) }
            val next = nextTakes.firstOrNull { it.file == old?.file && it.available(at) }
                ?: nextTakes.firstOrNull { it.camera == angle && it.available(at) }
            next?.let { at to it.camera }
        }.toMap()
        return copy(takes = nextTakes, switches = keptCuts, manualCuts = manualCuts.intersect(keptCuts.keys),
            cutaways = cutaways.filter { cut -> requested[cut.file]?.cutaway == true },
            lockedShots = retainedLocks(keptCuts))
    }

    fun withNewAlignment(reference: String, lengthMs: Long, aligned: List<MulticamTake>,
                         cameras: Map<String, Int>, reset: Boolean): Multicam {
        if (reset || referenceFile != reference) return Multicam(reference, lengthMs, aligned)
        val retainedAngles = takes.filter { cameras[it.file] == it.camera }.map { it.camera }.toSet()
        val retainedSwitches = switches.filterValues { it in retainedAngles }
        val placements = aligned.flatMap { take ->
            val prior = takes.filter {
                it.file == take.file && it.camera == take.camera && !it.needsReview && it.startMs != null
            }
            if (retainedSwitches.isEmpty() || prior.isEmpty()) return@flatMap listOf(take)
            val former = prior.singleOrNull()
            if (former != null && !take.needsReview && take.startMs != null && former.sourceFromMs == 0L &&
                former.lengthMs == take.lengthMs && kotlin.math.abs(checkNotNull(former.startMs) - take.startMs) <= 40L) {
                return@flatMap prior
            }
            val proposal = if (!take.needsReview && take.startMs != null) {
                listOf(MulticamSpan(0L, take.lengthMs, take.startMs))
            } else take.proposedSpans
            prior + take.copy(needsReview = true, proposedSpans = proposal, replacesPlacement = true)
        }
        val inserts = cutaways.filter { item -> placements.any { it.cutaway && it.file == item.file } }
        return Multicam(reference, lengthMs, placements, retainedSwitches, manualCuts.intersect(retainedSwitches.keys),
            inserts, retainedLocks(retainedSwitches), splitCuts)
    }

    private fun retainedLocks(kept: Map<Long, Int>): List<LongRange> =
        lockedShots.filter { range -> range.first in kept && switches.keys.none { it in range && it !in kept } }

    private fun replaceReview(take: MulticamTake, parts: List<MulticamTake>): Multicam =
        copy(takes = takes.flatMap {
            when {
                it.id == take.id -> parts
                take.replacesPlacement && it.file == take.file -> emptyList()
                else -> listOf(it)
            }
        })

    fun alignWholeTake(id: String, startMs: Long): Multicam? {
        val take = takes.firstOrNull { it.id == id && !it.cutaway } ?: return null
        return replaceReview(take, listOf(take.copy(startMs = startMs, needsReview = false,
            proposedSpans = emptyList(), driftMs = null, replacesPlacement = false)))
    }

    fun lostCoverage(next: Multicam, from: Long, until: Long): List<Shot> =
        shots(from, until).filter { shot ->
            val camera = shot.camera ?: return@filter false
            if (cutaways.any { it.file == shot.file && it.atMs <= shot.start && it.endMs >= shot.end } &&
                next.cutaways.any { it.file == shot.file && it.atMs <= shot.start && it.endMs >= shot.end }) return@filter false
            var end = shot.start
            for (take in next.takes.filter { it.camera == camera && !it.needsReview && it.startMs != null }
                .sortedBy { it.startMs }) {
                if (checkNotNull(take.startMs) <= end) end = maxOf(end, checkNotNull(take.endMs))
            }
            end < shot.end
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("reference", referenceFile)
        put("length", referenceLengthMs)
        put("takes", JSONArray().apply {
            takes.forEach { take ->
                put(JSONObject().apply {
                    put("file", take.file)
                    put("camera", take.camera)
                    put("length", take.lengthMs)
                    take.startMs?.let { put("start", it) }
                    if (take.needsReview) put("review", true)
                    if (take.sourceFromMs != 0L) put("sourceFrom", take.sourceFromMs)
                    take.driftMs?.let { put("drift", it) }
                    if (take.replacesPlacement) put("replace", true)
                    if (take.cutaway) put("cutaway", true)
                    if (take.sceneCutsMs.isNotEmpty()) put("sceneCuts", JSONArray(take.sceneCutsMs))
                    if (take.proposedSpans.isNotEmpty()) put("partial", JSONArray().apply {
                        take.proposedSpans.forEach { span ->
                            put(JSONObject().put("from", span.fromMs).put("to", span.toMs).put("offset", span.offsetMs).apply {
                                if (span.alternatives.isNotEmpty()) put("alternatives", JSONArray(span.alternatives))
                            })
                        }
                    })
                })
            }
        })
        put("switches", JSONArray().apply {
            switches.toSortedMap().forEach { (at, camera) ->
                put(JSONObject().put("at", at).put("camera", camera).put("manual", at in manualCuts))
            }
        })
        if (splitCuts.isNotEmpty()) put("splitCuts", JSONArray().apply { splitCuts.sorted().forEach { put(it) } })
        if (lockedShots.isNotEmpty()) put("lockedShots", JSONArray().apply {
            lockedShots.forEach { range -> put(JSONObject().put("from", range.first).put("until", range.last + 1L)) }
        })
        if (cutaways.isNotEmpty()) put("cutaways", JSONArray().apply {
            cutaways.forEach { cut ->
                put(JSONObject().put("file", cut.file).put("at", cut.atMs).put("from", cut.fromMs).put("length", cut.lengthMs).apply {
                    if (cut.manual) put("manual", true)
                })
            }
        })
    }

    fun clips(automatic: Boolean = false, auditionFile: String? = null, fromMs: Long = 0L,
              untilMs: Long = durationMs, preserveBoundaries: Boolean = false): List<ProjectClip> {
        val usable = takes.filter { !it.cutaway && !it.needsReview && it.startMs != null && it.lengthMs > 0 }
        val inserts = cutaways.filter { it.atMs < untilMs && it.endMs > fromMs }
        val lockedEdges = lockedShots.flatMap { listOf(it.first, it.last + 1L) }.toSet()
        val boundaries = (listOf(fromMs, untilMs) + switches.keys + manualCuts + splitCuts + lockedEdges +
            usable.flatMap { listOfNotNull(it.startMs, it.endMs) } + inserts.flatMap { listOf(it.atMs, it.endMs) })
            .filter { it in fromMs..untilMs }.distinct().sorted()
        val changes = switches.toSortedMap()
        var requested = changes.entries.lastOrNull { it.key <= fromMs }?.value
        var current: MulticamTake? = null
        var previousInsert: MulticamCutaway? = null
        val out = mutableListOf<ProjectClip>()
        for ((start, stop) in boundaries.zipWithNext()) {
            changes[start]?.let { requested = it }
            val available = usable.filter { it.available(start) }
            current = available.firstOrNull { it.id == auditionFile }
                ?: available.firstOrNull { it.camera == requested && it == current }
                ?: available.filter { it.camera == requested }.maxByOrNull { it.endMs ?: 0L }
                ?: current?.takeIf { it in available }
                ?: available.firstOrNull { it.file == referenceFile }
                ?: available.minByOrNull { it.camera }
            val source = current
            val from = source?.startMs?.let { source.sourceFromMs + start - it } ?: 0L
            val insert = inserts.firstOrNull { start >= it.atMs && start < it.endMs }
            val clip = when {
                insert != null -> {
                    val input = insert.fromMs + start - insert.atMs
                    ProjectClip(insert.file, input, input + stop - start, auto = true, muteSource = true)
                }
                source == null -> ProjectClip(GAP_FILE, 0L, stop - start, auto = automatic, role = ProjectClip.Role.STILL)
                else -> ProjectClip(source.file, from, from + stop - start, auto = automatic)
            }
            val last = out.lastOrNull()
            val sameGap = last?.file == GAP_FILE && clip.file == GAP_FILE
            val merge = !preserveBoundaries && start !in splitCuts &&
                (insert != null || start !in lockedEdges && start !in manualCuts)
            if ((sameGap || merge) && previousInsert == insert && last != null &&
                last.file == clip.file && last.muteSource == clip.muteSource &&
                (last.toMs == clip.fromMs || sameGap)) {
                out[out.lastIndex] = last.copy(toMs = last.toMs + clip.durationMs)
            } else {
                out += clip
            }
            previousInsert = insert
        }
        return out
    }

    data class Shot(val start: Long, val end: Long, val file: String, val camera: Int?)

    fun shots(from: Long, until: Long, preserveBoundaries: Boolean = false): List<Shot> {
        var start = from
        return clips(fromMs = from, untilMs = until, preserveBoundaries = preserveBoundaries).map { clip ->
            Shot(start, start + clip.durationMs, clip.file, takes.firstOrNull { it.file == clip.file }?.camera)
                .also { start = it.end }
        }
    }

    private fun MulticamTake.covers(from: Long, until: Long): Boolean =
        until > from && available(from) && (endMs ?: 0L) >= until

    fun anglesFor(from: Long, until: Long): List<Int> =
        takes.filter { it.covers(from, until) }.map { it.camera }.distinct().sorted()

    internal fun splitShot(shot: Shot, at: Long): Multicam? {
        if (shot.file == GAP_FILE || at - shot.start < 100L || shot.end - at < 100L || at in splitCuts) return null
        return copy(splitCuts = splitCuts + at)
    }

    /** Join only when removing the boundary gives the same continuous source on both sides. */
    internal fun joinShots(left: Shot, right: Shot, from: Long, until: Long): Multicam? {
        val edge = right.start
        if (left.end != edge || left.file != right.file || left.file == GAP_FILE || left.camera != right.camera)
            return null
        val touching = lockedShots.filter { it.first == edge || it.last + 1 == edge }
        val mergedLock = touching.takeIf { it.isNotEmpty() }?.let { ranges ->
            minOf(left.start, ranges.minOf { it.first })..maxOf(right.end - 1, ranges.maxOf { it.last })
        }
        val wanted = copy(switches = switches - edge, manualCuts = manualCuts - edge, splitCuts = splitCuts - edge,
            lockedShots = (lockedShots - touching.toSet() + listOfNotNull(mergedLock)).sortedBy { it.first })
        if (wanted == this) return null
        var position = from
        val joined = wanted.clips(fromMs = from, untilMs = until).firstOrNull { clip ->
            val start = position
            position += clip.durationMs
            clip.file == left.file && start <= left.start && position >= right.end
        } ?: return null
        val joinedStart = position - joined.durationMs
        position = from
        val unchanged = clips(fromMs = from, untilMs = until).all { clip ->
            val start = position
            position += clip.durationMs
            if (start >= right.end || position <= left.start) true
            else clip.file == joined.file && clip.fromMs - start == joined.fromMs - joinedStart
        }
        return wanted.takeIf { unchanged }
    }

    fun replaceShot(from: Long, until: Long, camera: Int): Multicam? {
        if (camera !in anglesFor(from, until)) return null
        return rewrite(from, until, mapOf(from to camera))
    }

    fun roll(left: Shot, right: Shot, at: Long): Multicam? {
        if (left.end != right.start || at - left.start < 100L || right.end - at < 100L) return null
        if (right.start in splitCuts && left.file == right.file && left.camera == right.camera) {
            val joined = joinShots(left, right, left.start, right.end) ?: return null
            return joined.copy(splitCuts = joined.splitCuts + at)
        }
        val before = cutaways.firstOrNull { it.endMs == left.end && it.atMs <= left.start && it.file == left.file }
        val after = cutaways.firstOrNull { it.atMs == right.start && it.endMs >= right.end && it.file == right.file }
        if (before != null || after != null) return rollCutaways(left, right, at, before, after)
        val a = left.camera ?: return null
        val b = right.camera ?: return null
        if (a == b) return null
        if (takes.none { it.file == left.file && it.covers(left.start, at) } ||
            takes.none { it.file == right.file && it.covers(at, right.end) }) return null
        return rewrite(left.start, right.end, mapOf(left.start to a, at to b))
    }

    fun isCutBoundary(left: Shot, right: Shot): Boolean =
        right.start in splitCuts || left.camera != null && right.camera != null && left.camera != right.camera ||
            cutaways.any { it.endMs == left.end && it.file == left.file || it.atMs == right.start && it.file == right.file }

    private fun rollCutaways(left: Shot, right: Shot, at: Long,
                             before: MulticamCutaway?, after: MulticamCutaway?): Multicam? {
        val delta = at - right.start
        if (delta == 0L) return this
        val next = listOfNotNull(
            before?.copy(lengthMs = before.lengthMs + delta, manual = true),
            after?.copy(atMs = at, fromMs = after.fromMs + delta, lengthMs = after.lengthMs - delta, manual = true),
        )
        if (next.any { cut -> cut.lengthMs < 100L || takes.none {
            it.cutaway && it.file == cut.file && cut.fromMs >= it.sourceFromMs &&
                cut.fromMs + cut.lengthMs <= it.sourceFromMs + it.lengthMs
        } }) return null
        val remaining = cutaways.filterNot { it == before || it == after }
        if (next.any { cut -> remaining.any { it.atMs < cut.endMs && cut.atMs < it.endMs } }) return null
        var angles = this
        val expanding = when {
            delta > 0L && before == null -> left
            delta < 0L && after == null -> right
            else -> null
        }
        val camera = expanding?.camera
        if (expanding != null && camera != null) {
            val from = minOf(expanding.start, at)
            val until = maxOf(expanding.end, at)
            if (takes.none { it.file == expanding.file && it.covers(from, until) }) return null
            angles = copy(cutaways = emptyList()).rewrite(from, until, mapOf(from to camera))
        }
        return angles.copy(cutaways = (remaining + next).sortedBy { it.atMs })
    }

    private fun rewrite(from: Long, until: Long, edits: Map<Long, Int>): Multicam {
        val restore = copy(cutaways = emptyList()).shots(0L, durationMs).firstOrNull { until in it.start until it.end }?.camera
            ?: switches.filterKeys { it <= until }.maxByOrNull { it.key }?.value
        val remaining = switches.filterKeys { it !in from until until }
        val boundary = if (until !in remaining && restore != null && until < durationMs) mapOf(until to restore)
            else emptyMap()
        val preserved = lockedShots.flatMap { range ->
            if (range.last < from || range.first >= until) listOf(range)
            else listOf(range.first until from, until until (range.last + 1L)).filterNot { it.isEmpty() }
        }
        return copy(switches = remaining + edits + boundary,
            manualCuts = manualCuts.filterNot { it in from until until }.toSet() + edits.keys,
            splitCuts = splitCuts.filterNot { it > from && it < until }.toSet(),
            lockedShots = (preserved + listOf(from until until)).sortedBy { it.first },
            cutaways = cutaways.flatMap { cut ->
                if (cut.atMs >= until || cut.endMs <= from) listOf(cut)
                else listOfNotNull(
                    cut.copy(lengthMs = from - cut.atMs).takeIf { it.lengthMs > 0 },
                    cut.copy(atMs = until, fromMs = cut.fromMs + until - cut.atMs, lengthMs = cut.endMs - until)
                        .takeIf { it.lengthMs > 0 },
                )
            })
    }

    private fun free(from: Long, until: Long, occupied: List<LongRange>): List<LongRange> = buildList {
        var cursor = from
        for (range in occupied.sortedBy { it.first }) {
            if (range.first >= until) break
            if (range.last < cursor) continue
            if (range.first > cursor) add(cursor until range.first)
            cursor = maxOf(cursor, range.last + 1)
        }
        if (cursor < until) add(cursor until until)
    }

    fun unfilledVideoMs(from: Long, until: Long, manualOnly: Boolean): Long =
        free(from, until, cameraCoverage() + cutaways.filter { !manualOnly || it.manual }.map { it.atMs until it.endMs })
            .sumOf { it.last - it.first + 1 }

    private fun cameraCoverage(): List<LongRange> = takes.mapNotNull { take ->
        val start = take.startMs ?: return@mapNotNull null
        if (take.cutaway || take.needsReview || take.lengthMs <= 0L) null else start until (start + take.lengthMs)
    }

    private fun planCutaways(slots: List<Montage.Slot>, mode: CutawayMode, drops: Set<Long>,
                             manualRanges: List<LongRange>, manualInserts: List<MulticamCutaway>,
                             periodicAccents: Boolean): List<MulticamCutaway> {
        val pool = takes.filter { it.cutaway && it.lengthMs >= 500L }
        if (pool.isEmpty() || mode == CutawayMode.MANUAL) return manualInserts
        val scenes = pool.map(MulticamTake::sceneRanges)
        val coverage = cameraCoverage()
        val protected = manualRanges + manualInserts.map { it.atMs until it.endMs }
        val inserts = manualInserts.toMutableList()
        var nextCutaway = 0
        var previous: MulticamCutaway? = null
        fun insert(at: Long, until: Long, minimum: Long): Long {
            if (until - at < minimum) return at
            val last = previous
            val choice = pool.indices.asSequence().map { (it + nextCutaway) % pool.size }.mapNotNull { index ->
                val item = pool[index]
                val used = inserts.filter { it.file == item.file }.map { it.fromMs until it.fromMs + it.lengthMs }
                scenes[index].asSequence().filterNot { scene ->
                    last != null && last.endMs == at && last.file == item.file && scene.first <= last.fromMs
                }.flatMap { scene -> free(scene.first, scene.last + 1, used).asSequence() }
                    .firstOrNull { it.last - it.first + 1 >= minimum }?.let { index to it }
            }.firstOrNull() ?: return at
            val (index, range) = choice
            val length = minOf(3_000L, range.last - range.first + 1, until - at)
            val cutaway = MulticamCutaway(pool[index].file, at, range.first, length)
            inserts += cutaway
            previous = cutaway
            nextCutaway = (index + 1) % pool.size
            return cutaway.endMs
        }
        val from = slots.first().startMs
        val until = slots.last().endMs
        if (mode == CutawayMode.FILL_GAPS) {
            for (gap in free(from, until, coverage + protected)) {
                var at = gap.first
                while (at <= gap.last) {
                    val next = insert(at, gap.last + 1, minimum = 500L)
                    if (next == at) break
                    at = next
                }
            }
        } else {
            val firstCamera = coverage.filter { it.last >= from && it.first < until }
                .minOfOrNull { maxOf(from, it.first) } ?: return manualInserts
            val openingEnd = slots.first { it.endMs > firstCamera }.endMs
            val blocked = protected + free(from, until, coverage)
            val candidates = slots.mapIndexedNotNull { index, slot ->
                val at = slot.startMs
                if (at < maxOf(openingEnd, firstCamera + 1_000L) ||
                    (at !in drops && (!periodicAccents || index % 3 != 1))) return@mapIndexedNotNull null
                val available = free(at, slot.endMs, blocked).firstOrNull() ?: return@mapIndexedNotNull null
                available.takeIf { it.first == at && it.last - at + 1 >= 1_000L }
            }.sortedWith(compareBy<LongRange> { it.first !in drops }.thenBy { it.first })
            val accents = mutableListOf<LongRange>()
            for (candidate in candidates) {
                if (accents.none { kotlin.math.abs(it.first - candidate.first) < 5_000L }) accents += candidate
            }
            for (accent in accents.sortedBy { it.first }) insert(accent.first, accent.last + 1, minimum = 1_000L)
        }
        return inserts.sortedBy { it.atMs }
    }

    fun autoSwitch(slots: List<Montage.Slot>, alternateOften: Boolean = true,
                   cutawayMode: CutawayMode = CutawayMode.ACCENTS, drops: Set<Long> = emptySet(),
                   cameraPlans: Map<Int, CameraPlan> = emptyMap()): Multicam {
        if (slots.isEmpty()) return this
        val usable = takes.filter { !it.cutaway && !it.needsReview && it.startMs != null && it.lengthMs > 0 }
        val plans = cameraPlans.filter { (camera, plan) -> plan != CameraPlan() && usable.any { it.camera == camera } }
        val coverageEdges = java.util.TreeSet<Long>()
        if (plans.isNotEmpty()) usable.forEach { take -> coverageEdges.addAll(listOfNotNull(take.startMs, take.endMs)) }
        val accents = if (plans.values.any { it.role == CameraRole.ACCENT }) java.util.TreeSet(drops)
            else java.util.TreeSet<Long>()
        // Old projects only saved switch points, including generated returns. Keep these points and resume at the next slot.
        val legacyRanges = manualCuts.filterNot { at -> lockedShots.any { at in it } }.mapNotNull { at ->
            slots.firstOrNull { at >= it.startMs && at < it.endMs }?.let { at until it.endMs }
        }
        val manualRanges = lockedShots + legacyRanges
        val manualSwitches = java.util.TreeMap(switches.filterKeys { at ->
            at in manualCuts || lockedShots.any { at in it }
        })
        val manualEdges = java.util.TreeSet(manualSwitches.keys).apply {
            lockedShots.forEach { range -> add(range.first); add(range.last + 1L) }
        }
        val manualInserts = cutaways.filter { it.manual }
        val protected = manualRanges + manualInserts.map { it.atMs until it.endMs }
        val syncedAccents = mutableListOf<LongRange>()
        var previous: Int? = null
        val choices = buildMap {
            for ((index, slot) in slots.withIndex()) {
                val windows = accents.subSet(slot.startMs, true, slot.endMs, false).map { drop ->
                    drop until minOf(slot.endMs, drop + 2_500L)
                }
                val edges = java.util.TreeSet<Long>().apply {
                    add(slot.startMs)
                    add(slot.endMs)
                    addAll(manualEdges.subSet(slot.startMs, false, slot.endMs, false))
                    addAll(coverageEdges.subSet(slot.startMs, false, slot.endMs, false))
                    windows.forEach { add(it.first); add(it.last + 1L) }
                }
                for ((at, end) in edges.zipWithNext()) {
                    if (manualRanges.any { at in it }) {
                        previous = manualSwitches.floorEntry(at)?.value ?: previous
                        continue
                    }
                    val active = usable.filter { it.available(at) }
                    val full = active.filter { (it.endMs ?: 0L) >= end }.ifEmpty { active }
                    val accent = windows.any { at in it }
                    val next = if (plans.isEmpty()) {
                        val retained = if (!alternateOften && index % 2 == 1) full.firstOrNull { it.camera == previous } else null
                        retained ?: full.firstOrNull { it.camera != previous && it.file == referenceFile }
                            ?: full.filter { it.camera != previous }.maxByOrNull { it.endMs ?: 0L }
                            ?: full.firstOrNull()
                    } else preferredTake(full, plans, previous, index, at == slot.startMs, accent, alternateOften)
                    if (next != null) {
                        if (accent && plans[next.camera]?.role == CameraRole.ACCENT) syncedAccents += at until end
                        previous = next.camera
                        put(at, next.camera)
                    }
                }
            }
        }
        val inserts = planCutaways(slots, cutawayMode, drops, manualRanges + syncedAccents, manualInserts,
            periodicAccents = plans.values.none { it.role == CameraRole.PRIMARY })
        val result = copy(switches = choices + manualSwitches, cutaways = inserts)
        if (plans.isNotEmpty()) return result
        val from = slots.firstOrNull()?.startMs ?: return result
        val until = slots.last().endMs
        val only = result.shots(from, until).singleOrNull() ?: return result
        if (only.camera == null || protected.any { it.first < until && it.last >= from } ||
            result.cutaways.any { it.atMs < until && it.endMs > from }) return result
        // A sparse beat grid can make one slot out of the entire group. If another camera overlaps it,
        // pick a useful point inside that overlap even when there is no music boundary there.
        val change = takes.asSequence().filter { it.camera != only.camera && !it.cutaway && !it.needsReview }
            .mapNotNull { take ->
                val start = maxOf(only.start + 500L, take.startMs ?: return@mapNotNull null)
                val end = minOf(only.end, take.endMs ?: return@mapNotNull null)
                if (end - start < 500L) return@mapNotNull null
                val at = (only.start + (only.end - only.start) / 2L).coerceIn(start, end - 500L)
                take.camera to (at until end)
            }.maxByOrNull { (_, range) -> range.last - range.first } ?: return result
        val (camera, range) = change
        val restore = if (range.last + 1 < until) mapOf(range.last + 1 to only.camera) else emptyMap()
        return result.copy(switches = result.switches.filterKeys { it !in range } + (range.first to camera) + restore)
    }

    private fun preferredTake(available: List<MulticamTake>, plans: Map<Int, CameraPlan>, previous: Int?,
                              slot: Int, atSlotStart: Boolean, accent: Boolean, alternateOften: Boolean): MulticamTake? {
        fun role(take: MulticamTake) = plans[take.camera]?.role ?: CameraRole.AUTO
        fun size(take: MulticamTake) = plans[take.camera]?.size ?: ShotSize.UNSPECIFIED
        val primary = available.filter { role(it) == CameraRole.PRIMARY }
        val regular = available.filter { role(it) == CameraRole.AUTO }
        val accents = available.filter { role(it) == CameraRole.ACCENT }
        val backups = available.filter { role(it) == CameraRole.BACKUP }
        val candidates = when {
            accent && accents.isNotEmpty() -> accents
            primary.isNotEmpty() -> primary
            regular.isNotEmpty() -> regular
            backups.isNotEmpty() -> backups
            else -> available
        }
        val sustaining = !accent && (primary.isNotEmpty() || regular.isEmpty() || !atSlotStart ||
            !alternateOften && slot % 2 == 1)
        if (sustaining) candidates.firstOrNull { it.camera == previous }?.let { return it }
        val previousSize = plans[previous]?.size ?: ShotSize.UNSPECIFIED
        fun rank(take: MulticamTake): Int = when {
            accent -> when (size(take)) {
                ShotSize.CLOSE -> 0
                ShotSize.MEDIUM -> 1
                ShotSize.WIDE -> 2
                ShotSize.UNSPECIFIED -> 3
            }
            previous == null -> if (size(take) == ShotSize.WIDE) 0 else 1
            previousSize == ShotSize.UNSPECIFIED || size(take) == ShotSize.UNSPECIFIED -> 1
            size(take) != previousSize -> 0
            else -> 2
        }
        return candidates.minWithOrNull(compareBy<MulticamTake> { rank(it) }
            .thenBy { !sustaining && it.camera == previous }
            .thenByDescending { it.endMs ?: 0L }
            .thenBy { it.camera })
    }

    companion object {
        const val GAP_FILE = "__multicam_gap.jpg"
        const val MASTER_ID = "multicam-master"
        const val GROUP_FILE = "__multicam_group"

        fun from(o: JSONObject): Multicam? {
            val reference = o.optString("reference").takeIf { it.isNotBlank() } ?: return null
            val length = o.optLong("length").takeIf { it > 0L } ?: return null
            val takes = o.optJSONArray("takes") ?: return null
            val clips = (0 until takes.length()).mapNotNull { i ->
                val obj = takes.optJSONObject(i) ?: return@mapNotNull null
                val file = obj.optString("file").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val camera = obj.optInt("camera").takeIf { it > 0 } ?: return@mapNotNull null
                val lengthMs = obj.optLong("length").coerceAtLeast(0L)
                val partial = obj.optJSONArray("partial")
                val scenes = obj.optJSONArray("sceneCuts")
                val spans = (0 until (partial?.length() ?: 0)).mapNotNull spanAt@{ index ->
                    val span = partial?.optJSONObject(index) ?: return@spanAt null
                    val from = span.optLong("from", -1)
                    val to = span.optLong("to", -1)
                    val alternatives = span.optJSONArray("alternatives")
                    if (from < 0 || to <= from || to > lengthMs) null else MulticamSpan(from, to, span.optLong("offset"),
                        (0 until (alternatives?.length() ?: 0)).map { alternatives!!.getLong(it) })
                }
                MulticamTake(file, camera, lengthMs, obj.optLong("start").takeIf { obj.has("start") }, obj.optBoolean("review"),
                    obj.optLong("sourceFrom"), spans, obj.optLong("drift").takeIf { obj.has("drift") }, obj.optBoolean("replace"),
                    obj.optBoolean("cutaway"), (0 until (scenes?.length() ?: 0))
                        .mapNotNull { scenes?.optLong(it)?.takeIf { at -> at in 1 until lengthMs } }.distinct().sorted())
            }
            val changes = o.optJSONArray("switches")
            val manual = mutableSetOf<Long>()
            val switches = (0 until (changes?.length() ?: 0)).mapNotNull { i ->
                val obj = changes?.optJSONObject(i) ?: return@mapNotNull null
                val at = obj.optLong("at", -1L)
                val camera = obj.optInt("camera")
                if (at >= 0 && camera > 0) {
                    if (obj.optBoolean("manual")) manual += at
                    at to camera
                } else null
            }.toMap()
            val inserts = o.optJSONArray("cutaways")
            val cutaways = (0 until (inserts?.length() ?: 0)).mapNotNull { i ->
                val item = inserts?.optJSONObject(i) ?: return@mapNotNull null
                val file = item.optString("file")
                val at = item.optLong("at", -1L)
                val from = item.optLong("from", -1L)
                val duration = item.optLong("length")
                if (at < 0 || from < 0 || duration <= 0 ||
                    clips.none { it.cutaway && it.file == file && from >= it.sourceFromMs &&
                        from - it.sourceFromMs <= it.lengthMs - duration }) null
                else MulticamCutaway(file, at, from, duration, item.optBoolean("manual"))
            }
            val savedLocks = o.optJSONArray("lockedShots")
            val lockedShots = (0 until (savedLocks?.length() ?: 0)).mapNotNull { i ->
                val item = savedLocks?.optJSONObject(i) ?: return@mapNotNull null
                val from = item.optLong("from", -1L)
                val until = item.optLong("until", -1L)
                if (from >= 0L && until > from && from in switches) from until until else null
            }.sortedBy { it.first }
            val storedSplits = o.optJSONArray("splitCuts")
            val splitCuts = (0 until (storedSplits?.length() ?: 0)).mapNotNull { i ->
                storedSplits?.optLong(i, -1L)?.takeIf { it > 0L }
            }.toSet()
            return Multicam(reference, length, clips, switches, manual, cutaways, lockedShots, splitCuts)
        }
    }
}
