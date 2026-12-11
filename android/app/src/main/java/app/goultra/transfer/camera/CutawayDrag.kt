package app.goultra.transfer.camera

import kotlin.math.abs

internal enum class CutawayHandle { BODY, START, END }

internal class CutawayDrag(
    private val clip: MulticamCutaway,
    private val handle: CutawayHandle,
    private val limits: List<LongRange>,
    private val joints: List<Long>,
) {
    fun at(delta: Long, snapMs: Long): MulticamCutaway {
        val anchor = if (handle == CutawayHandle.END) clip.endMs else clip.atMs
        val desired = anchor + delta
        val position = limits.asSequence().map { desired.coerceIn(it) }.minBy { abs(it - desired) }
        val allowed = limits.first { position in it }
        val snaps = if (handle == CutawayHandle.BODY) joints.asSequence().flatMap { sequenceOf(it, it - clip.lengthMs) }
            else joints.asSequence()
        val snapped = snaps.filter { it in allowed && abs(it - position) <= snapMs }
            .minByOrNull { abs(it - position) } ?: position
        return when (handle) {
            CutawayHandle.BODY -> clip.copy(atMs = snapped)
            CutawayHandle.START -> clip.copy(atMs = snapped, fromMs = clip.fromMs + snapped - clip.atMs,
                lengthMs = clip.endMs - snapped)
            CutawayHandle.END -> clip.copy(lengthMs = snapped - clip.atMs)
        }
    }
}

internal fun Multicam.cutawayDrag(clip: MulticamCutaway, handle: CutawayHandle, from: Long, until: Long,
                                 montageJoints: List<Long>): CutawayDrag? {
    if (clip !in cutaways) return null
    val others = cutaways.filterNot { it == clip }.sortedBy { it.atMs }
    val joints = montageJoints + others.flatMap { listOf(it.atMs, it.endMs) } + listOf(from, until)
    val limits = if (handle == CutawayHandle.BODY) {
        var next = from
        buildList {
            for (other in others) {
                val last = minOf(until, other.atMs) - clip.lengthMs
                if (next <= last) add(next..last)
                next = maxOf(next, other.endMs)
            }
            if (next <= until - clip.lengthMs) add(next..(until - clip.lengthMs))
        }
    } else {
        val take = takes.filter {
            it.cutaway && it.file == clip.file && clip.fromMs >= it.sourceFromMs &&
                clip.fromMs + clip.lengthMs <= it.sourceFromMs + it.lengthMs
        }.maxByOrNull { it.lengthMs } ?: return null
        val previous = others.lastOrNull { it.endMs <= clip.atMs }?.endMs ?: from
        val next = others.firstOrNull { it.atMs >= clip.endMs }?.atMs ?: until
        val range = if (handle == CutawayHandle.START) {
            maxOf(from, previous, clip.atMs - (clip.fromMs - take.sourceFromMs))..(clip.endMs - 100L)
        } else {
            (clip.atMs + 100L)..minOf(until, next, clip.atMs + take.sourceFromMs + take.lengthMs - clip.fromMs)
        }
        listOf(range).filterNot { it.isEmpty() }
    }
    return limits.takeIf { it.isNotEmpty() }?.let { CutawayDrag(clip, handle, it, joints) }
}
