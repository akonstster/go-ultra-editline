package app.goultra.transfer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToLong

internal data class CutawayViewport(val start: Double, val duration: Double) {
    val end: Double get() = start + duration
    fun fraction(at: Long): Float = ((at - start) / duration).toFloat()

    fun pan(fraction: Float, sourceStart: Long, sourceEnd: Long): CutawayViewport =
        copy(start = (start - fraction * duration).coerceIn(sourceStart.toDouble(),
            (sourceEnd - duration).coerceAtLeast(sourceStart.toDouble())))

    fun zoom(scale: Float, from: Float, to: Float, sourceStart: Long, sourceEnd: Long): CutawayViewport {
        val full = (sourceEnd - sourceStart).toDouble()
        val visible = (duration / scale).coerceIn(minOf(full, 400.0), full)
        val anchored = start + from * duration - to * visible
        return CutawayViewport(anchored.coerceIn(sourceStart.toDouble(),
            (sourceEnd - visible).coerceAtLeast(sourceStart.toDouble())), visible)
    }

    companion object {
        fun full(from: Long, until: Long) = CutawayViewport(from.toDouble(), (until - from).toDouble())
    }
}

@Composable
internal fun CutawayTrimBar(
    sourceStart: Long,
    sourceEnd: Long,
    range: LongRange,
    viewport: CutawayViewport,
    onViewport: (CutawayViewport) -> Unit,
    onTrim: (LongRange, Long) -> Unit,
) {
    val rangeNow by rememberUpdatedState(range)
    val viewportNow by rememberUpdatedState(viewport)
    val changeViewport by rememberUpdatedState(onViewport)
    val trim by rememberUpdatedState(onTrim)
    val accent = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val selection = MaterialTheme.colorScheme.primaryContainer
    val pad = 22.dp
    val hit = 19.dp
    val trackY = 23.dp
    val minimum = minOf(100L, sourceEnd - sourceStart)
    val zoomed = viewport.duration < sourceEnd - sourceStart - 0.5

    fun adjust(original: LongRange, left: Boolean, atMs: Long): Pair<LongRange, Long> {
        val begin = original.first
        val end = original.last + 1
        val first = if (left) atMs.coerceIn(sourceStart, maxOf(sourceStart, end - minimum)) else begin
        val until = if (left) end else atMs.coerceIn(minOf(sourceEnd, begin + minimum), sourceEnd)
        return (first until until) to (if (left) first else until - 1).coerceIn(sourceStart, sourceEnd - 1)
    }

    Column {
        BoxWithConstraints(Modifier.fillMaxWidth().height(if (zoomed) 55.dp else 46.dp)
            .pointerInput(sourceStart, sourceEnd) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val initial = rangeNow
                    var window = viewportNow
                    val inset = pad.toPx()
                    val width = (size.width - 2 * inset).coerceAtLeast(1f)
                    fun fraction(x: Float) = (x - inset) / width
                    val x0 = down.position.x
                    val fromX = inset + width * window.fraction(initial.first)
                    val untilX = inset + width * window.fraction(initial.last + 1L)
                    val left = listOf(true to fromX, false to untilX).filter { (_, x) ->
                        abs(down.position.y - trackY.toPx()) <= 20.dp.toPx() &&
                            x in inset..(inset + width) && abs(x - x0) <= hit.toPx()
                    }.minByOrNull { (isLeft, x) ->
                        // The grips face outwards so neighbouring edges are still easy to pick at full scale.
                        abs(x0 - x + if (isLeft) 7.dp.toPx() else -7.dp.toPx())
                    }?.first
                    val edge = if (left == true) initial.first else initial.last + 1L
                    var dragging = false
                    var pinching = false
                    var previousX = x0
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } > 1) {
                            if (!pinching && dragging && left != null) {
                                trim(initial, if (left) initial.first else initial.last)
                            }
                            pinching = true
                            if (event.changes.count { it.pressed && it.previousPressed } >= 2) {
                                val scale = event.calculateZoom()
                                val before = event.calculateCentroid(useCurrent = false).x
                                val after = event.calculateCentroid().x
                                if (scale.isFinite() && scale > 0f && before.isFinite() && after.isFinite()) {
                                    window = window.zoom(scale, fraction(before), fraction(after), sourceStart, sourceEnd)
                                    changeViewport(window)
                                }
                            }
                            event.changes.forEach { it.consume() }
                        } else if (pinching) {
                            // Keep this gesture in zoom mode even when one finger lifts before the other.
                            event.changes.forEach { it.consume() }
                            if (event.changes.none { it.pressed }) break
                        } else {
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            if (!change.pressed) {
                                if (!dragging && left != null) trim(initial, if (left) initial.first else initial.last)
                                break
                            }
                            val x = change.position.x
                            if (!dragging && abs(x - x0) < viewConfiguration.touchSlop) continue
                            dragging = true
                            if (left != null) {
                                val at = edge + ((x - x0) / width * window.duration).roundToLong()
                                val (next, frame) = adjust(initial, left, at)
                                trim(next, frame)
                            } else {
                                window = window.pan((x - previousX) / width, sourceStart, sourceEnd)
                                changeViewport(window)
                            }
                            previousX = x
                            change.consume()
                        }
                    }
                }
            }) {
            Canvas(Modifier.matchParentSize()) {
                val inset = pad.toPx()
                val width = (size.width - 2 * inset).coerceAtLeast(1f)
                val y = trackY.toPx()
                fun x(at: Long) = inset + width * viewport.fraction(at)
                val left = x(range.first)
                val right = x(range.last + 1L)
                val height = 8.dp.toPx()
                drawRoundRect(track, Offset(inset, y - height / 2), Size(width, height), CornerRadius(height / 2))
                val visibleStart = left.coerceIn(inset, inset + width)
                val visibleEnd = right.coerceIn(inset, inset + width)
                if (visibleEnd > visibleStart) {
                    drawRoundRect(selection, Offset(visibleStart, y - height / 2),
                        Size(visibleEnd - visibleStart, height), CornerRadius(height / 2))
                }
                for ((position, direction) in listOf(left to -1, right to 1)) {
                    if (position !in inset..(inset + width)) continue
                    drawLine(accent, Offset(position, y - 12.dp.toPx()), Offset(position, y + 12.dp.toPx()), 3.dp.toPx())
                    drawLine(accent, Offset(position, y), Offset(position + direction * 9.dp.toPx(), y), 10.dp.toPx(),
                        cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
                if (zoomed) {
                    val overviewY = 48.dp.toPx()
                    val full = (sourceEnd - sourceStart).toDouble()
                    val overviewStart = inset + width * ((viewport.start - sourceStart) / full).toFloat()
                    val overviewEnd = inset + width * ((viewport.end - sourceStart) / full).toFloat()
                    drawLine(track, Offset(inset, overviewY), Offset(inset + width, overviewY), 4.dp.toPx())
                    drawLine(accent, Offset(overviewStart, overviewY), Offset(overviewEnd, overviewY), 4.dp.toPx(),
                        cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
            }
            for (left in listOf(true, false)) {
                val at = if (left) range.first else range.last + 1L
                val fraction = viewport.fraction(at)
                if (fraction !in 0f..1f) continue
                val x = pad + (maxWidth - pad * 2) * fraction + if (left) (-7).dp else 7.dp
                val label = if (left) tr("Начало перебивки", "Trim start") else tr("Конец перебивки", "Trim end")
                val limits = if (left) sourceStart..maxOf(sourceStart, range.last + 1L - minimum) else
                    minOf(sourceEnd, range.first + minimum)..sourceEnd
                Box(Modifier.offset(x = (x - 17.dp).coerceIn(0.dp, (maxWidth - 34.dp).coerceAtLeast(0.dp)))
                    .size(34.dp, 44.dp)
                    .semantics {
                        contentDescription = label
                        progressBarRangeInfo = ProgressBarRangeInfo(at.toFloat(), limits.first.toFloat()..limits.last.toFloat())
                        setProgress {
                            val (next, frame) = adjust(range, left, it.roundToLong())
                            onTrim(next, frame)
                            true
                        }
                    }.focusable())
            }
        }
        if (zoomed) Row(Modifier.fillMaxWidth()) {
            Text(cutawayTime(viewport.start.roundToLong(), precise = true), Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall)
            Text(cutawayTime(viewport.end.roundToLong(), precise = true), style = MaterialTheme.typography.labelSmall)
        }
    }
}
