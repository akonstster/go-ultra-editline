package app.goultra.transfer.camera

import kotlin.math.ceil
import kotlin.math.roundToLong
import org.json.JSONObject

/** Source time of a marked downbeat. A BPM also starts a new tempo section. */
data class TempoAnchor(val atMs: Long, val bpm: Double? = null) {
    fun toJson() = JSONObject().put("at", atMs).apply { bpm?.let { put("bpm", it) } }
}

internal fun anchoredBeats(base: List<Long>, lengthMs: Long, anchors: List<TempoAnchor>): List<Long> {
    if (anchors.isEmpty()) return base
    val result = mutableListOf<Long>()
    var sectionBpm: Double? = null
    for ((i, anchor) in anchors.withIndex()) {
        sectionBpm = anchor.bpm ?: sectionBpm
        val from = if (i == 0 && anchor.bpm == null) 0L else anchor.atMs
        val until = anchors.getOrNull(i + 1)?.atMs ?: lengthMs
        if (i == 0 && from > 0) result += base.takeWhile { it < from - 80 }
        val local = MusicGrid.bpmAt(base, anchor.atMs)
        val bpm = sectionBpm ?: local.takeIf { it in 20.0..400.0 } ?: 120.0
        val period = 60_000.0 / bpm
        var index = ceil((from - anchor.atMs) / period).toLong()
        while (true) {
            val beat = anchor.atMs + (index++ * period).roundToLong()
            if (beat >= until) break
            if (beat >= from && (beat == anchor.atMs || i == anchors.lastIndex || until - beat >= 80)) result += beat
        }
    }
    return result.distinct().sorted()
}

internal fun ProjectMusic.withTempoAnchors(anchors: List<TempoAnchor>): ProjectMusic {
    val base = tempoBase ?: beats
    val valid = anchors.filter { it.atMs in 0 until lengthMs }.distinctBy { it.atMs }.sortedBy { it.atMs }
    return copy(tempoAnchors = valid, tempoBase = base.takeIf { valid.isNotEmpty() },
        beats = anchoredBeats(base, lengthMs, valid))
}
