package app.goultra.transfer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.goultra.transfer.camera.ProjectVideoOverlay
import app.goultra.transfer.camera.Project
import app.goultra.transfer.camera.ProjectClip
import app.goultra.transfer.camera.VideoLayer
import app.goultra.transfer.camera.VideoLayout
import kotlin.math.floor
import kotlin.math.abs
import kotlin.math.roundToLong

internal sealed interface VideoDragDraft {
    data class Overlay(val clip: ProjectVideoOverlay, val previewMs: Long? = null) : VideoDragDraft
    data class Zone(val source: TimelineSplitSource, val layer: VideoLayer) : VideoDragDraft
}

internal enum class OverlayDragEdge { MOVE, START, END }

internal fun snapOverlay(clip: ProjectVideoOverlay, cuts: List<Long>, toleranceMs: Long,
                         edge: OverlayDragEdge): Pair<ProjectVideoOverlay, Long>? {
    if (toleranceMs <= 0L) return null
    val edges = when (edge) {
        OverlayDragEdge.MOVE -> listOf(clip.startMs, clip.endMs)
        OverlayDragEdge.START -> listOf(clip.startMs)
        OverlayDragEdge.END -> listOf(clip.endMs)
    }
    return edges.flatMap { at ->
        val index = cuts.binarySearch(at)
        val candidates = if (index >= 0) listOf(cuts[index]) else listOfNotNull(cuts.getOrNull(-index - 2), cuts.getOrNull(-index - 1))
        candidates.mapNotNull { cut ->
            val delta = cut - at
            if (abs(delta) > toleranceMs) return@mapNotNull null
            val adjusted = when (edge) {
                OverlayDragEdge.MOVE -> clip.copy(startMs = (clip.startMs + delta).coerceAtLeast(0L))
                OverlayDragEdge.START -> clip.trimStart(delta)
                OverlayDragEdge.END -> clip.trimEnd(delta)
            }
            val shifted = if (at == clip.startMs) adjusted.startMs else adjusted.endMs
            if (shifted == cut) Triple(adjusted, cut, abs(delta)) else null
        }
    }.minByOrNull { it.third }?.let { it.first to it.second }
}

internal fun videoOverlayRows(clips: List<ProjectVideoOverlay>): List<List<ProjectVideoOverlay>> {
    val rows = mutableListOf<MutableList<ProjectVideoOverlay>>()
    for (clip in clips.sortedBy { it.startMs }) {
        val row = rows.firstOrNull { it.last().endMs <= clip.startMs }
        if (row == null) rows.add(mutableListOf(clip)) else row.add(clip)
    }
    return rows
}

@Composable
internal fun VideoOverlayLane(vm: CameraController, rows: List<List<ProjectVideoOverlay>>, modifier: Modifier, rowHeight: Dp,
                             selected: String?, geometry: () -> TimelineGeometry, scroll: () -> Float, clock: () -> Long,
                             cuts: List<Long>, onDragFocus: (ProjectVideoOverlay) -> Unit, onDraft: (VideoDragDraft?) -> Unit,
                             onSelect: (ProjectVideoOverlay, Long) -> Unit, onEdit: (ProjectVideoOverlay) -> Unit,
                             onCommit: (ProjectVideoOverlay, ProjectVideoOverlay) -> Unit,
                             onTrimActive: (Boolean) -> Unit, onTrimPan: (Float, ProjectVideoOverlay) -> Unit) {
    if (rows.isEmpty()) return
    val palette = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val select by rememberUpdatedState(onSelect)
    val edit by rememberUpdatedState(onEdit)
    val commit by rememberUpdatedState(onCommit)
    val currentGeometry by rememberUpdatedState(geometry)
    val currentScroll by rememberUpdatedState(scroll)
    val pan by rememberUpdatedState(onTrimPan)
    val trimActive by rememberUpdatedState(onTrimActive)
    val focus by rememberUpdatedState(onDragFocus)
    val drawDraft by rememberUpdatedState(onDraft)
    val currentCuts by rememberUpdatedState(cuts)
    var pending by remember { mutableStateOf<ProjectVideoOverlay?>(null) }
    var snapAt by remember { mutableStateOf<Long?>(null) }
    var trim by remember { mutableStateOf<OverlayTrim?>(null) }
    val snapPx = with(density) { 7.dp.toPx() }
    fun updatePending(raw: ProjectVideoOverlay, edge: OverlayDragEdge) {
        val tolerance = (snapPx / currentGeometry().pxPerMs.coerceAtLeast(0.0001f)).roundToLong().coerceAtMost(180L)
        val snapped = snapOverlay(raw, currentCuts, tolerance, edge)
        val next = snapped?.first ?: raw
        pending = next
        snapAt = snapped?.second
        val at = when (edge) {
            OverlayDragEdge.START -> next.startMs
            OverlayDragEdge.END -> next.endMs - 1
            OverlayDragEdge.MOVE -> null
        }
        drawDraft(VideoDragDraft.Overlay(next, at))
    }
    fun finishGesture() {
        pending = null
        snapAt = null
        trim = null
        drawDraft(null)
        trimActive(false)
    }
    fun applyTrim(drag: OverlayTrim) {
        val delta = ((drag.distance + currentScroll() - drag.initialScroll) / drag.scale).roundToLong()
        if (drag.start) updatePending(drag.clip.trimStart(delta), OverlayDragEdge.START)
        else updatePending(drag.clip.trimEnd(delta), OverlayDragEdge.END)
    }
    val edge = with(density) { 30.dp.toPx() }
    val speed = with(density) { 420.dp.toPx() }
    LaunchedEffect(trim?.clip?.id) {
        if (trim == null) return@LaunchedEffect
        var previous = 0L
        while (true) withFrameNanos { frame ->
            val seconds = if (previous == 0L) 0f else ((frame - previous) / 1e9f).coerceIn(0f, 0.05f)
            previous = frame
            val drag = trim ?: return@withFrameNanos
            val width = currentGeometry().widthPx
            val margin = minOf(edge, width / 3)
            if (margin <= 0f) return@withFrameNanos
            val pointer = drag.anchor + drag.distance
            val pressure = when {
                pointer < margin -> (pointer - margin) / margin
                pointer > width - margin -> (pointer - width + margin) / margin
                else -> 0f
            }.coerceIn(-1f, 1f)
            if (pressure != 0f) {
                pan(pressure * speed * seconds, drag.clip)
                applyTrim(drag)
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth().background(palette.surfaceVariant)) {
        val viewWidth = with(density) { maxWidth.toPx() }
        val g = geometry()
        val visible = scroll()
        Column {
            rows.forEach { clips ->
                Box(Modifier.fillMaxWidth().height(rowHeight)) {
                    clips.forEach { clip ->
                        androidx.compose.runtime.key(clip.id) {
                            val shown = pending?.takeIf { it.id == clip.id } ?: clip
                            val source by rememberUpdatedState(clip)
                            val rawLeft = g.rawX(shown.startMs, visible)
                            val rawRight = g.rawX(shown.endMs, visible)
                            val dragging = pending?.id == clip.id
                            val left = if (dragging) rawLeft.coerceIn(0f, (viewWidth - 1f).coerceAtLeast(0f)) else rawLeft.coerceAtLeast(0f)
                            val right = if (dragging) rawRight.coerceAtMost(viewWidth).coerceAtLeast(left + 1f) else rawRight.coerceAtMost(viewWidth)
                            if (left < right) {
                                val active = selected == clip.id
                                val shape = RoundedCornerShape(6.dp)
                                val width = with(density) { (right - left).toDp() }
                                Box(Modifier.offset(x = with(density) { left.toDp() })
                                    .width(width).height(rowHeight).padding(vertical = 2.dp)
                                    .clip(shape).background(if (active) palette.primaryContainer else palette.tertiaryContainer)
                                    .border(if (active) 2.dp else 1.dp, if (active) palette.primary else palette.tertiary, shape)
                                    .semantics {
                                        onClick {
                                            if (active) edit(clip) else select(clip, clip.startMs)
                                            true
                                        }
                                    }
                                    .pointerInput(clip.id, active) {
                                        detectTapGestures { point ->
                                            val geometry = currentGeometry()
                                            val viewport = geometry.rawX(source.startMs, currentScroll()).coerceAtLeast(0f)
                                            val at = geometry.rawMsAt(viewport + point.x, currentScroll())
                                                .coerceIn(source.startMs, source.endMs - 1L)
                                            select(source, at)
                                            if (active) edit(source)
                                        }
                                    }
                                    .pointerInput(clip.id) {
                                        var drag = 0f
                                        var scale = 1f
                                        var original: ProjectVideoOverlay? = null
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                drag = 0f
                                                original = source
                                                scale = currentGeometry().pxPerMs.coerceAtLeast(0.0001f)
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                focus(source)
                                                pending = source
                                                drawDraft(VideoDragDraft.Overlay(source))
                                                trimActive(true)
                                            },
                                            onDrag = { change, distance ->
                                                change.consume()
                                                drag += distance.x
                                                original?.let {
                                                    val start = (it.startMs + (drag / scale).roundToLong()).coerceAtLeast(0L)
                                                    updatePending(it.copy(startMs = start), OverlayDragEdge.MOVE)
                                                }
                                            },
                                            onDragEnd = { original?.let { before -> pending?.let { commit(before, it) } }; finishGesture() },
                                            onDragCancel = { finishGesture() },
                                        )
                                    }, contentAlignment = Alignment.CenterStart) {
                                    LayerThumbnails(vm, shown.source.file, shown.source.fromMs, shown.sourceLengthMs,
                                        g, rawLeft, left, right, Modifier.matchParentSize())
                                    Box(Modifier.matchParentSize().background(Color(0x70000000)))
                                    Row(Modifier.padding(start = if (active) minOf(20.dp, width / 3) else 2.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        val soundLabel = if (clip.muted) tr("Включить звук наложения", "Unmute overlay")
                                            else tr("Выключить звук наложения", "Mute overlay")
                                        Box(Modifier.width(minOf(36.dp, if (active) width / 3 else width)).fillMaxHeight()
                                            .clickable(onClickLabel = soundLabel) { vm.setOverlayAudio(clip.id, toggle = true) },
                                            contentAlignment = Alignment.Center) {
                                            Icon(if (clip.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                                soundLabel, Modifier.size(18.dp), tint = Color.White)
                                        }
                                        Text(clip.source.file.substringBeforeLast('.'), Modifier.padding(end = if (active) 20.dp else 6.dp),
                                            style = MaterialTheme.typography.labelSmall, color = Color.White,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (active) for (start in listOf(true, false)) {
                                        if (!dragging && (start && rawLeft < 0f || !start && rawRight > viewWidth)) continue
                                        val label = if (start) tr("Начало наложения", "Overlay start") else tr("Конец наложения", "Overlay end")
                                        Box(Modifier.align(if (start) Alignment.CenterStart else Alignment.CenterEnd)
                                            .width(minOf(24.dp, width / 2)).height(rowHeight)
                                            .semantics { contentDescription = label }
                                            .pointerInput(clip.id, start) {
                                                detectHorizontalDragGestures(
                                                    onDragStart = {
                                                        val original = source
                                                        val geometry = currentGeometry()
                                                        val initial = currentScroll()
                                                        trim = OverlayTrim(original, start,
                                                            geometry.rawX(if (start) original.startMs else original.endMs, initial),
                                                            initial, geometry.pxPerMs.coerceAtLeast(0.0001f))
                                                        pending = original
                                                        drawDraft(VideoDragDraft.Overlay(original,
                                                            if (start) original.startMs else original.endMs - 1))
                                                        trimActive(true)
                                                    },
                                                    onHorizontalDrag = { change, dx ->
                                                        change.consume()
                                                        trim?.let {
                                                            val next = it.copy(distance = it.distance + dx)
                                                            trim = next
                                                            applyTrim(next)
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        trim?.let { before -> pending?.let {
                                                            commit(before.clip, it)
                                                            select(it, if (before.start) it.startMs else it.endMs - 1)
                                                        } }
                                                        finishGesture()
                                                    },
                                                    onDragCancel = { finishGesture() },
                                                )
                                            }, contentAlignment = if (start) Alignment.CenterStart else Alignment.CenterEnd) {
                                            Box(Modifier.padding(horizontal = 3.dp).width(3.dp).height(16.dp)
                                                .background(palette.primary, RoundedCornerShape(2.dp)))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Canvas(Modifier.matchParentSize()) {
            snapAt?.let { cut ->
                val x = currentGeometry().rawX(cut, currentScroll())
                if (x in 0f..size.width) drawLine(palette.tertiary, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
            }
            val x = currentGeometry().rawX(clock(), currentScroll())
            if (x in 0f..size.width) drawLine(palette.primary, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        }
    }
}

private data class OverlayTrim(val clip: ProjectVideoOverlay, val start: Boolean, val anchor: Float,
                               val initialScroll: Float, val scale: Float, val distance: Float = 0f)

@Composable
private fun LayerThumbnails(vm: CameraController, fileName: String, fromMs: Long, sourceEndMs: Long?, geometry: TimelineGeometry,
                            rawLeft: Float, left: Float, right: Float, modifier: Modifier) {
    val file = vm.previewFile(fileName) ?: return
    val density = LocalDensity.current
    val scale = geometry.pxPerMs
    if (scale <= 0f) return
    val tileWidth = with(density) { 50.dp.toPx() }
    val target = (tileWidth / scale).roundToLong().coerceAtLeast(50L)
    val step = generateSequence(50L) { it * 2 }.first { it >= target }
    val period = step * scale
    val origin = rawLeft - fromMs * scale
    val first = floor((left - origin) / period).toLong().coerceAtLeast(0L)
    val last = floor((right - origin) / period).toLong().coerceAtLeast(first)
    val images = (first..last).map { index ->
        // The key stays on the source's frame grid when the clip moves or its left edge changes.
        val at = (index * step).coerceIn(fromMs, (sourceEndMs?.minus(1) ?: Long.MAX_VALUE).coerceAtLeast(fromMs))
        val image by produceState<ImageBitmap?>(vm.cachedTileImage(file), file, at) { value = vm.timelineFrame(file, at) ?: value }
        image
    }
    Canvas(modifier) {
        images.forEachIndexed { index, image ->
            if (image != null) frame(image, origin + (first + index) * period - left, 0f, period, size.height)
        }
    }
}

internal data class TimelineSplitSource(val index: Int, val parent: ProjectClip, val startMs: Long, val zone: Int, val layer: VideoLayer)

internal fun timelineSplitSources(project: Project): List<List<TimelineSplitSource>> {
    val starts = startsOf(project.clips)
    return project.clips.flatMapIndexed { index, clip ->
        val layout = clip.videoLayers?.takeIf { it.layout != null && it.layout != VideoLayout.FULL }
        if (layout == null || project.groupForCard(clip.file) != null) emptyList()
        else layout.pictureLayers().map { (slot, layer) ->
            TimelineSplitSource(index, clip, starts[index], slot, layer)
        }
    }.groupBy { it.zone }.toSortedMap().values.toList()
}

@Composable
internal fun SplitVideoLane(vm: CameraController, rows: List<List<TimelineSplitSource>>, modifier: Modifier, rowHeight: Dp,
                            geometry: () -> TimelineGeometry, scroll: () -> Float, clock: () -> Long,
                            onEdit: (TimelineSplitSource, Long) -> Unit, onDraft: (VideoDragDraft?) -> Unit) {
    if (rows.isEmpty()) return
    val palette = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val edit by rememberUpdatedState(onEdit)
    val drawDraft by rememberUpdatedState(onDraft)
    val geom by rememberUpdatedState(geometry)
    val shownScroll by rememberUpdatedState(scroll)
    BoxWithConstraints(modifier.fillMaxWidth().background(palette.surfaceVariant)) {
        val width = with(density) { maxWidth.toPx() }
        val g = geometry()
        val scrolled = scroll()
        Column {
            for (row in rows) Box(Modifier.fillMaxWidth().height(rowHeight)) {
                for (item in row) androidx.compose.runtime.key(item.index, item.zone, item.layer.file) {
                    val actual by rememberUpdatedState(item)
                    var pending by remember { mutableStateOf<VideoLayer?>(null) }
                    val layer = pending ?: item.layer
                    val range = layer.rangeWithin(item.parent.durationMs)
                    val rawLeft = g.rawX(item.startMs + range.first, scrolled)
                    val rawRight = g.rawX(item.startMs + range.last + 1, scrolled)
                    val left = rawLeft.coerceIn(0f, (width - 1f).coerceAtLeast(0f))
                    val right = rawRight.coerceAtMost(width)
                    if (!range.isEmpty() && (left < right && rawLeft < width || pending != null)) {
                        val shape = RoundedCornerShape(6.dp)
                        val label = tr("Зона %s", "Zone %s").format(item.zone + 1)
                        Box(Modifier.offset(x = with(density) { left.toDp() })
                            .width(with(density) { (right - left).coerceAtLeast(1f).toDp() })
                            .height(rowHeight).padding(vertical = 2.dp)
                            .clip(shape).background(palette.secondaryContainer)
                            .border(1.dp, if (pending == null) palette.secondary else palette.primary, shape)
                            .semantics {
                                contentDescription = "$label · ${item.layer.file}"
                                onClick {
                                    edit(item, item.startMs + range.first)
                                    true
                                }
                            }
                            .pointerInput(item.index, item.zone) {
                                detectTapGestures { point ->
                                    val current = actual
                                    val visibleRange = current.layer.rangeWithin(current.parent.durationMs)
                                    val scrollNow = shownScroll()
                                    val geometryNow = geom()
                                    val start = current.startMs + visibleRange.first
                                    val viewportLeft = geometryNow.rawX(start, scrollNow).coerceAtLeast(0f)
                                    val at = geometryNow.rawMsAt(viewportLeft + point.x, scrollNow)
                                        .coerceIn(start, current.startMs + visibleRange.last)
                                    edit(current, at)
                                }
                            }
                            .pointerInput(item.index, item.zone) {
                                var distance = 0f
                                var scale = 1f
                                var original: TimelineSplitSource? = null
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        val current = actual
                                        val end = vm.previewFile(current.layer.file)?.durationSec?.times(1_000L)
                                            ?.takeIf { it > current.layer.fromMs }
                                        original = current.copy(layer = current.layer.copy(sourceEndMs = current.layer.sourceEndMs ?: end))
                                        distance = 0f
                                        scale = geom().pxPerMs.coerceAtLeast(0.0001f)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        drawDraft(VideoDragDraft.Zone(current, current.layer))
                                    },
                                    onDrag = { change, delta ->
                                        change.consume()
                                        distance += delta.x
                                        original?.let {
                                            val next = it.layer.alignBy((distance / scale).roundToLong(), it.parent.durationMs)
                                            pending = next
                                            drawDraft(VideoDragDraft.Zone(it, next))
                                        }
                                    },
                                    onDragEnd = {
                                        val before = original
                                        val after = pending
                                        if (before != null && after != null) {
                                            val layout = requireNotNull(before.parent.videoLayers)
                                            vm.setVideoLayers(before.index, before.parent,
                                                layout.withZoneLayer(before.zone, after))
                                        }
                                        pending = null
                                        drawDraft(null)
                                    },
                                    onDragCancel = { pending = null; drawDraft(null) },
                                )
                            }, contentAlignment = Alignment.CenterStart) {
                            LayerThumbnails(vm, layer.file, layer.fromMs, layer.sourceEndMs,
                                g, rawLeft, left, right, Modifier.matchParentSize())
                            Box(Modifier.matchParentSize().background(Color(0x70000000)))
                            Text("$label · ${layer.file.substringBeforeLast('.')}", Modifier.padding(horizontal = 6.dp),
                                style = MaterialTheme.typography.labelSmall, color = Color.White,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        Canvas(Modifier.matchParentSize()) {
            val x = geom().rawX(clock(), shownScroll())
            if (x in 0f..size.width) drawLine(palette.primary, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
        }
    }
}
