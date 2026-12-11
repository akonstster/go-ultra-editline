package app.goultra.transfer.camera

import kotlin.math.PI
import kotlin.math.cos
import org.json.JSONObject

enum class VideoTransitionMode { CUT, FADE, WIPE, STEPS, FLIP, NEXT_SHOT }
enum class SplitBackground { PROJECT, ORIGINAL }

data class VideoTransition(val mode: VideoTransitionMode = VideoTransitionMode.CUT, val durationMs: Long = 350L) {
    internal fun encode() = JSONObject().put("mode", mode.name).put("ms", durationMs)

    internal companion object {
        fun decode(json: JSONObject?): VideoTransition {
            val mode = VideoTransitionMode.entries.firstOrNull { it.name == json?.optString("mode") } ?: VideoTransitionMode.CUT
            return VideoTransition(mode, (json?.optLong("ms", 350L) ?: 350L).coerceIn(100L, 3_000L))
        }
    }
}

/** Resolve an exit against the next actual plan, using its source frames before the cut. */
internal fun splitExitTransitions(clips: List<ProjectClip>, frame: ProjectFrame, background: Int): List<ProjectVideoOverlay> {
    var boundary = 0L
    return clips.zipWithNext().mapNotNull { (current, next) ->
        boundary += current.durationMs
        val style = current.videoLayers ?: return@mapNotNull null
        if (style.layout == null || style.exit.mode != VideoTransitionMode.NEXT_SHOT || style.exit.durationMs <= 0L ||
            style.motionOffsetMs + current.durationMs != style.motionDurationMs ||
            !next.montagePlanStart || next.role == ProjectClip.Role.STILL || next.videoLayers != null ||
            ProjectBranding.isGenerated(next.file) || MulticamGroup.isCard(next.file)) return@mapNotNull null
        val entrance = style.entrance.durationMs.takeUnless { style.entrance.mode == VideoTransitionMode.CUT } ?: 0L
        val proportional = (style.motionDurationMs * style.exit.durationMs / (entrance + style.exit.durationMs))
        val duration = minOf(style.exit.durationMs, proportional, next.fromMs, boundary)
        if (duration < 50L) return@mapNotNull null
        val source = VideoLayer(next.file, next.fromMs - duration, next.framing.copy(fit = next.framing.fit ?: frame.fit))
        val fade = VideoLayers(extra = listOf(source), x = 0.5f, y = 0.5f, width = 1f, height = 1f, feather = 0f,
            entrance = VideoTransition(VideoTransitionMode.FADE, duration), transitionBackground = background)
        ProjectVideoOverlay("next-shot:$boundary", boundary - duration, next.fromMs, next.fromMs, fade, muted = true)
    }
}

internal data class PanelMotion(
    val opacity: Float = 1f,
    val width: Float = 1f,
    val boundary: Float? = null,
    val keepBackdrop: Boolean = false,
) {
    companion object { val FULL = PanelMotion() }
}

internal fun VideoLayers.panelMotion(localMs: Long, slot: Int): PanelMotion {
    if (motionDurationMs <= 0L || !hasMotion) return PanelMotion.FULL
    val inMs = entrance.durationMs.takeUnless { entrance.mode == VideoTransitionMode.CUT } ?: 0L
    val outMs = exit.durationMs.takeUnless { exit.mode == VideoTransitionMode.CUT } ?: 0L
    val scale = minOf(1f, motionDurationMs.toFloat() / (inMs + outMs).coerceAtLeast(1L))
    val durationIn = inMs * scale
    val durationOut = outMs * scale
    val time = (motionOffsetMs + localMs).coerceIn(0L, motionDurationMs)
    val (mode, raw) = when {
        time < durationIn -> entrance.mode to time / durationIn
        motionDurationMs - time < durationOut -> exit.mode to (motionDurationMs - time) / durationOut
        else -> return PanelMotion.FULL
    }
    val smooth = raw * raw * (3f - 2f * raw)
    fun stagger(): Float {
        val count = layout?.slots ?: 1
        val perPanel = 0.64f
        val delay = (slot.coerceAtMost(count - 1) * (1f - perPanel) / (count - 1).coerceAtLeast(1))
        return ((raw - delay) / perPanel).coerceIn(0f, 1f)
    }
    return when (mode) {
        VideoTransitionMode.CUT, VideoTransitionMode.NEXT_SHOT -> PanelMotion.FULL
        VideoTransitionMode.FADE -> PanelMotion(opacity = smooth, keepBackdrop = true)
        VideoTransitionMode.WIPE -> PanelMotion(boundary = smooth,
            opacity = if (slot == 0 && splitFirstZone != null && splitBackground == SplitBackground.ORIGINAL) smooth else 1f)
        VideoTransitionMode.STEPS -> PanelMotion(opacity = if (raw >= (slot + 1f) / (layout?.slots ?: 1)) 1f else 0f,
            keepBackdrop = true)
        VideoTransitionMode.FLIP -> PanelMotion(width = (1.0 - cos(stagger() * PI / 2.0)).toFloat(), keepBackdrop = true)
    }
}
