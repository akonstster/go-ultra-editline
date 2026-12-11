package app.goultra.transfer.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.goultra.transfer.camera.Multicam
import app.goultra.transfer.camera.MulticamGroup
import app.goultra.transfer.camera.Project
import app.goultra.transfer.camera.ProjectClip

internal data class TimelineVideoInfo(val fromMs: Long, val untilMs: Long, val camera: Int? = null,
                                      val cutaway: Boolean = false, val empty: Boolean = false,
                                      val split: Boolean = false, val overlay: Boolean = false,
                                      val planStart: Boolean = true, val groupFile: String? = null)

internal fun timelineVideoInfo(project: Project, rendered: List<ProjectClip>, openGroup: MulticamGroup?): List<TimelineVideoInfo> {
    val starts = startsOf(project.clips)
    val planStarts = project.multicamGroups.associate { group ->
        group.id to project.masterFor(group)?.let { master ->
            group.montage.shots(master.fromMs, master.sourceEndMs).map { it.start }.toSet()
        }.orEmpty()
    }
    var at = 0L
    return rendered.map { clip ->
        val from = at
        at += clip.durationMs
        val index = if (openGroup != null) -1 else starts.binarySearch(from).let { if (it >= 0) it else -it - 2 }
        val parent = project.clips.getOrNull(index)?.takeIf { from < starts[index] + it.durationMs }
        val group = openGroup ?: parent?.let { project.groupForCard(it.file) }
        val origin = if (openGroup != null || group == null) 0L else starts[index]
        val source = group?.let(project::masterFor)?.let { it.fromMs + from - origin }
        val cutaway = source != null && group?.montage?.cutaways.orEmpty().any { it.file == clip.file && source in it.atMs until it.endMs }
        val camera = if (source != null && !cutaway) group?.montage?.takes.orEmpty().firstOrNull {
            it.file == clip.file && it.available(source)
        }?.camera else null
        TimelineVideoInfo(from, at, camera, cutaway, group != null && clip.file == Multicam.GAP_FILE,
            clip.videoLayers?.layout != null, clip.overlayStack.any { it.transitionBackground == null } || clip.videoLayers?.layout == null && clip.videoLayers != null,
            group == null || source != null && source in planStarts[group.id].orEmpty(), group?.file)
    }
}

internal fun timelinePlanLabels(info: List<TimelineVideoInfo>): List<TimelineVideoInfo> = buildList<TimelineVideoInfo> {
    for (segment in info) {
        val last = lastOrNull()
        if (!segment.planStart && last != null && last.untilMs == segment.fromMs) {
            this[lastIndex] = last.copy(untilMs = segment.untilMs)
        } else add(segment)
    }
}

internal fun DrawScope.drawTimelineVideoInfo(info: List<TimelineVideoInfo>, plans: List<TimelineVideoInfo>, upscale: List<Float>, height: Float,
                                             xAt: (Long) -> Float, text: TextMeasurer, style: TextStyle,
                                             plate: Color, ink: Color, labels: List<String>) {
    val visibleStart = plans.partitionPoint { xAt(it.untilMs) <= 0f }
    for (index in visibleStart until plans.size) {
        val item = plans[index]
        val x = xAt(item.fromMs)
        if (x >= size.width) break
        val end = xAt(item.untilMs)
        if (end <= 0f || end <= x) continue
        val left = x.coerceAtLeast(0f)
        val span = end.coerceAtMost(size.width) - left
        val label = when {
            item.empty -> labels[0]
            item.cutaway -> labels[1]
            item.camera != null -> (if (span > 54.dp.toPx()) labels[2] else labels[3]).format(item.camera)
            else -> null
        }
        if (label != null) {
            val strip = minOf(height, 14.dp.toPx())
            drawRect(plate, Offset(left, height - strip), Size(span, strip))
            if (x >= 0f) drawLine(ink.copy(alpha = 0.4f), Offset(x, 0f), Offset(x, height), 1.dp.toPx())
            val width = (span - 4.dp.toPx()).toInt()
            if (width > 8.dp.toPx()) {
                val measured = text.measure(label, style, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    constraints = Constraints(maxWidth = width))
                drawText(measured, topLeft = Offset(left + 2.dp.toPx(), height - strip))
            }
        }
    }
    val first = info.partitionPoint { xAt(it.untilMs) <= 0f }
    for (index in first until info.size) {
        val item = info[index]
        val x = xAt(item.fromMs)
        if (x >= size.width) break
        val left = x.coerceAtLeast(0f)
        val span = xAt(item.untilMs).coerceAtMost(size.width) - left
        if (span <= 0f) continue
        val icon = 8.dp.toPx()
        val pad = 2.dp.toPx()
        var bx = left + pad
        val top = pad
        fun available() = bx + icon + pad <= left + span
        fun badge() = drawRect(plate, Offset(bx - pad / 2, top - pad / 2), Size(icon + pad, icon + pad))
        if ((upscale.getOrNull(index) ?: 1f) > 1.01f && available()) {
            badge()
            val triangle = Path().apply {
                moveTo(bx + icon / 2, top)
                lineTo(bx + icon, top + icon)
                lineTo(bx, top + icon)
                close()
            }
            drawPath(triangle, Color(0xFFFFC45B))
            drawLine(Color.Black, Offset(bx + icon / 2, top + icon * 0.35f), Offset(bx + icon / 2, top + icon * 0.66f), 1.dp.toPx())
            drawCircle(Color.Black, icon * 0.055f, Offset(bx + icon / 2, top + icon * 0.81f))
            bx += icon + pad
        }
        if (item.split && available()) {
            badge()
            drawRect(ink, Offset(bx, top), Size(icon, icon), style = Stroke(1.dp.toPx()))
            drawLine(ink, Offset(bx + icon / 2, top), Offset(bx + icon / 2, top + icon), 1.dp.toPx())
            bx += icon + pad
        }
        if (item.overlay && available()) {
            badge()
            drawRect(ink, Offset(bx, top), Size(icon * 0.7f, icon * 0.7f), style = Stroke(1.dp.toPx()))
            drawRect(ink, Offset(bx + icon * 0.3f, top + icon * 0.3f), Size(icon * 0.7f, icon * 0.7f), style = Stroke(1.dp.toPx()))
        }
    }
}

private inline fun <T> List<T>.partitionPoint(before: (T) -> Boolean): Int {
    var from = 0
    var until = size
    while (from < until) {
        val middle = (from + until) / 2
        if (before(this[middle])) from = middle + 1 else until = middle
    }
    return from
}
