package app.goultra.transfer.camera

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal data class AudioRenderClip(val id: String, val uri: String, val start: Long, val from: Long,
                                    val end: Long, val gain: Double, val crossfades: Map<String, Boolean>, val voiceover: Boolean)

internal fun audioRenderClips(clips: List<ProjectAudioClip>): List<AudioRenderClip> {
    val transitions = AudioLane(clips).intersections.filter { it.crossfade }.groupBy { it.left.id }
    return clips.map { clip ->
        val fades = transitions[clip.id].orEmpty().associate { it.right.id to true }
        AudioRenderClip(clip.id, clip.source.uri, clip.startMs, clip.fromMs, clip.sourceEndMs, clip.volume, fades, clip.voiceover)
    }
}

internal fun audioClipsOverlap(a: ProjectAudioClip, b: ProjectAudioClip): Boolean =
    a.startMs < b.endMs && b.startMs < a.endMs

internal data class AudioOverlap(val left: ProjectAudioClip, val right: ProjectAudioClip, val primary: Boolean = true,
                                 val blocked: Boolean = false) {
    val start = right.startMs
    val end = minOf(left.endMs, right.endMs)
    val manualCrossfade = left.crossfades[right.id] ?: right.crossfades[left.id]
    private val sameRow = left.lane?.let { a -> right.lane?.let { b -> a == b } }
    val crossfade = !blocked && when (sameRow) {
        false -> false
        true -> manualCrossfade != false
        null -> manualCrossfade ?: (primary && !left.voiceover && !right.voiceover && end - start <= 5_000L)
    }
    val returns = right.endMs < left.endMs

    fun angle(atMs: Double): Double {
        val progress = ((atMs - start) / (end - start)).coerceIn(0.0, 1.0)
        return PI / 2 * if (returns) 1.0 - kotlin.math.abs(2 * progress - 1) else progress
    }
}

/** The same envelopes determine the audible mix and which track owns the beat during a transition. */
internal class AudioLane(clips: List<ProjectAudioClip>) {
    val clips = clips.filter { it.durationMs > 0L }.sortedBy { it.startMs }
    private val preceding = this.clips.mapIndexed { index, right ->
        (index - 1 downTo 0).firstOrNull { this.clips[it].endMs > right.startMs }
    }
    private val requested = this.clips.mapIndexed { index, left ->
        (index + 1 until this.clips.size).takeWhile { this.clips[it].startMs < left.endMs }.map { rightIndex ->
            Transition(index, rightIndex, AudioOverlap(left, this.clips[rightIndex], preceding[rightIndex] == index))
        }
    }.flatten()
    private val components = this.clips.indices.map { mutableListOf(it) }
    private val componentOf = this.clips.indices.toList().toIntArray()
    private val accepted = buildSet {
        val byTime = requested.filter { it.overlap.crossfade }
            .sortedWith(compareBy<Transition> { it.overlap.manualCrossfade != true }.thenBy { it.overlap.start })
        for (transition in byTime) {
            val left = componentOf[transition.left]
            val right = componentOf[transition.right]
            if (left == right) continue
            // A shared row can have a chain of joins, but every additional overlap must stay on another row.
            val conflict = components[left].any { a -> components[right].any { b ->
                (a != transition.left || b != transition.right) &&
                    audioClipsOverlap(this@AudioLane.clips[a], this@AudioLane.clips[b])
            } }
            if (conflict) continue
            for (member in components[right]) componentOf[member] = left
            components[left].addAll(components[right])
            components[right].clear()
            add(transition)
        }
    }
    val crossfadeGroups = components.filter { it.isNotEmpty() }.map { group -> group.map { this.clips[it] } }
    val intersections = requested.map {
        if (it.overlap.crossfade && it !in accepted) it.overlap.copy(blocked = true) else it.overlap
    }
    private val overlaps = requested.filter { it in accepted }.groupBy { it.left }.let { byIndex ->
        List(this.clips.size) { byIndex[it].orEmpty() }
    }
    private val fadesAtStart = this.clips.map { clip -> intersections.none {
        it.crossfade && it.right.id == clip.id
    } }
    private val fadesAtEnd = this.clips.map { clip -> intersections.none {
        it.crossfade && it.end == clip.endMs && (it.left.id == clip.id || it.right.id == clip.id)
    } }
    private val regionForClip = buildList {
        var region: Region? = null
        for (clip in this@AudioLane.clips) {
            val current = region?.takeIf { clip.startMs < it.end } ?: Region(clip.startMs, clip.endMs).also { region = it }
            current.end = maxOf(current.end, clip.endMs)
            add(current)
        }
    }

    private data class Transition(val left: Int, val right: Int, val overlap: AudioOverlap)
    private data class Region(val start: Long, var end: Long)

    fun gains(atMs: Double, active: IntArray, out: FloatArray, levels: FloatArray? = null) {
        for (index in active) out[index] = 1f
        if (active.size > 1) for (index in active) {
            for (transition in overlaps[index]) {
                val overlap = transition.overlap
                if (atMs < overlap.start) break
                if (atMs >= overlap.end) continue
                val angle = overlap.angle(atMs)
                out[transition.left] *= cos(angle).toFloat()
                out[transition.right] *= sin(angle).toFloat()
            }
        }
        for (index in active) {
            val region = regionForClip[index]
            val fade = minOf(60.0, (region.end - region.start) / 2.0)
            val clip = clips[index]
            val edge = minOf(atMs - if (fadesAtStart[index]) clip.startMs else region.start,
                (if (fadesAtEnd[index]) clip.endMs else region.end) - atMs)
            val volume = levels?.get(index)?.toDouble() ?: clip.volume
            out[index] = (out[index] * (edge / fade).coerceIn(0.0, 1.0) * volume).toFloat()
        }
    }

    fun active(atMs: Double): IntArray =
        clips.indices.filter { atMs >= clips[it].startMs && atMs < clips[it].endMs }.toIntArray()

    private fun owner(atMs: Long, out: FloatArray): Int? {
        val active = active(atMs.toDouble())
        gains(atMs.toDouble(), active, out)
        return active.asIterable().filter { !clips[it].voiceover && clips[it].volume > 0.0 }.maxByOrNull { out[it] }
    }

    fun clipAt(atMs: Long): ProjectAudioClip? {
        val active = active(atMs.toDouble())
        if (active.isEmpty()) return clips.lastOrNull { it.endMs == atMs }
        val levels = FloatArray(clips.size)
        gains(atMs.toDouble(), active, levels)
        return clips[active.maxBy { levels[it] }]
    }

    fun marks(sourceMarks: (ProjectMusic) -> List<Long>): List<Long> {
        val gains = FloatArray(clips.size)
        return clips.flatMapIndexed { index, clip ->
            sourceMarks(clip.source).map(clip::projectAt).filter { clip.contains(it) && owner(it, gains) == index }
        }.distinct().sorted()
    }

    fun energy(peaks: (String) -> FloatArray?): List<Float> {
        val sourcePeaks = clips.map { peaks(it.source.uri) }
        val gains = FloatArray(clips.size)
        val end = clips.maxOfOrNull { it.endMs } ?: 0L
        return (0L until end step 1_000L).map { start ->
            var sum = 0.0
            for (time in start until minOf(start + 1_000L, end) step TrackAudio.BUCKET_MS.toLong()) {
                val active = active(time.toDouble())
                gains(time.toDouble(), active, gains)
                sum += active.sumOf { index ->
                    val sample = sourcePeaks[index]?.getOrNull((clips[index].sourceAt(time) / TrackAudio.BUCKET_MS).toInt()) ?: 0f
                    (sample * gains[index]).let { (it * it).toDouble() }
                }
            }
            sqrt(sum / (1_000.0 / TrackAudio.BUCKET_MS)).toFloat()
        }
    }
}
