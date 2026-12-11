package app.goultra.transfer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goultra.transfer.camera.Project
import app.goultra.transfer.camera.ProjectClip
import app.goultra.transfer.camera.ProjectAudioClip
import app.goultra.transfer.camera.ProjectVideoOverlay
import app.goultra.transfer.camera.AudioLane
import app.goultra.transfer.camera.AudioOverlap
import app.goultra.transfer.camera.audioClipsOverlap
import app.goultra.transfer.camera.Multicam
import app.goultra.transfer.camera.MulticamGroup
import app.goultra.transfer.camera.MulticamCutaway
import app.goultra.transfer.camera.PositionedText
import app.goultra.transfer.camera.MulticamTake
import app.goultra.transfer.camera.TrackAudio
import app.goultra.transfer.camera.withTempoAnchors
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal data class AudioRow(val clip: ProjectAudioClip, val row: Int)
private data class AudioTrimPan(val clip: ProjectAudioClip, val edit: AudioEdit, val downX: Float, val scroll: Float, val x: Float)

private fun overlapControl(overlap: AudioOverlap, rows: List<AudioRow>, g: TimelineGeometry,
                           scroll: Float, width: Float, rowHeight: Float, inset: Float): Offset? {
    val start = g.rawX(overlap.start, scroll)
    val end = g.rawX(overlap.end, scroll)
    if (end < 0 || start > width) return null
    val x = start + minOf(inset, (end - start) / 2f)
    val row = rows.first { it.clip.id == overlap.right.id }.row
    return Offset(x, (row + 0.55f) * rowHeight)
}

private fun overlapAt(overlaps: List<AudioOverlap>?, at: Long): AudioOverlap? =
    overlaps?.firstOrNull { at >= it.start && at < it.end }

private fun audioBandOffset(clip: ProjectAudioClip, at: Long, overlaps: List<AudioOverlap>?, rowHeight: Float): Float =
    if (overlapAt(overlaps, at)?.right?.id == clip.id) rowHeight / 2f else 0f

internal fun audioRows(clips: List<ProjectAudioClip>, lane: AudioLane = AudioLane(clips)): List<AudioRow> {
    val masters = lane.crossfadeGroups.filter { group -> group.any { MulticamGroup.isMaster(it.id) } }
    val rows = masters.flatMap { group -> group.map { AudioRow(it, 0) } }.toMutableList()
    val ordered = lane.crossfadeGroups.filterNot { it in masters }
        .sortedWith(compareBy<List<ProjectAudioClip>> { group -> group.none { it.lane != null } }
            .thenBy { group -> group.minOf { it.startMs } })
    for (group in ordered) {
        val preferred = group.sortedBy { it.startMs }.firstNotNullOfOrNull { it.lane } ?: 0
        var row = preferred
        while (rows.any { item -> item.row == row && group.any { audioClipsOverlap(it, item.clip) } }) row++
        rows += group.map { AudioRow(it, row) }
    }
    return rows.sortedBy { it.clip.startMs }
}

private fun storedAudioRows(clips: List<ProjectAudioClip>, rows: List<AudioRow>): List<ProjectAudioClip> {
    val byId = rows.associate { it.clip.id to it.row }
    return clips.map { clip -> byId[clip.id]?.let { clip.copy(lane = it) } ?: clip }
}

private fun AudioOverlap.pair(): Set<String> = setOf(left.id, right.id)

internal fun placeAudioInRow(clips: List<ProjectAudioClip>, id: String, startMs: Long, target: Int): List<ProjectAudioClip> {
    if (MulticamGroup.isMaster(id)) return clips
    val mix = AudioLane(clips)
    val current = audioRows(clips, mix)
    val moving = current.firstOrNull { it.clip.id == id } ?: return clips
    if (moving.row == target && moving.clip.startMs == startMs) return clips
    val stable = storedAudioRows(clips, current)
    val existingFades = mix.intersections.filter { it.crossfade && id !in it.pair() }.map { it.pair() }
    val otherRows = current.filterNot { it.clip.id == id }.associate { it.clip.id to it.row }
    val proposed = moving.clip.copy(startMs = startMs, crossfades = emptyMap())
    for (row in target..maxOf(target, (current.maxOfOrNull { it.row } ?: 0) + 1)) {
        if (row != target && current.any { it.row == row && it.clip.id != id && audioClipsOverlap(it.clip, proposed) }) continue
        val adjusted = stable.map { clip ->
            if (clip.id == id) proposed.copy(lane = row)
            else clip.copy(crossfades = clip.crossfades - id)
        }
        val nextMix = AudioLane(adjusted)
        val next = audioRows(adjusted, nextMix)
        val nextFades = nextMix.intersections.filter { it.crossfade }.map { it.pair() }.toSet()
        if (next.any { it.clip.id == id && it.row == row } &&
            next.none { it.clip.id != id && otherRows[it.clip.id] != it.row } &&
            nextFades.containsAll(existingFades)) return adjusted
    }
    return clips
}

internal fun separateAudioCrossfade(clips: List<ProjectAudioClip>, leftId: String, rightId: String): List<ProjectAudioClip> {
    val lane = AudioLane(clips)
    if (lane.intersections.none { it.crossfade && it.pair() == setOf(leftId, rightId) }) return clips
    val current = audioRows(clips, lane)
    val adjusted = storedAudioRows(clips, current).map { clip ->
        when (clip.id) {
            leftId -> clip.copy(crossfades = clip.crossfades + (rightId to false))
            rightId -> clip.copy(crossfades = clip.crossfades - leftId)
            else -> clip
        }
    }
    val groups = AudioLane(adjusted).crossfadeGroups
    val right = groups.first { group -> group.any { it.id == rightId } }
    val moving = if (right.any { MulticamGroup.isMaster(it.id) }) groups.first { group -> group.any { it.id == leftId } }
        else right
    val ids = moving.map { it.id }.toSet()
    val from = current.first { it.clip.id in ids }.row
    val row = generateSequence(from + 1) { it + 1 }.first { candidate ->
        current.none { item -> item.row == candidate && item.clip.id !in ids &&
            moving.any { audioClipsOverlap(it, item.clip) } }
    }
    return adjusted.map { if (it.id in ids) it.copy(lane = row) else it }
}

/**
 * The project as a film strip in time (see `memory-bank/task-timeline.md`): the pieces as wide as they last, the track
 * under them in the same scale with its grid running through both, and one line for the clock. The order is not made
 * here — the cards above do that; this is the same project looked at by its length.
 *
 * It is drawn by hand, and every place is read where it is drawn: a scrolling lane must not recompose the screen. The
 * zoom is the lane's own ([TimelineGeometry]), the scroll is a plain number the `scrollable` moves, and the two fingers
 * are watched in a gesture of our own — a pinch that took a single finger would leave nothing to scroll with.
 */
@Composable
internal fun ProjectTimeline(
    vm: CameraController,
    p: Project,
    clockMs: Long,
    playing: Boolean,
    musicClock: MusicClock,
    audioBeats: List<Long>,
    selectedDrop: MutableState<DropSelection?>,
    editorClipId: MutableState<String?>,
    showAngles: Boolean,
    audition: String?,
    shotHighlight: MulticamHighlight?,
    onShotSelected: (Long) -> Unit,
    onResult: () -> Unit,
    onInspect: (MulticamTake, Long?) -> Unit,
    onCutawayLibrary: () -> Unit,
    onEditCutaway: (MulticamCutaway, Long) -> Unit,
    onSeek: (Long, String?) -> Unit,
    verticalScroll: ScrollState,
    captions: List<PositionedText>,
    captionVideoIndex: Int?,
    onCaptionVideoSelected: (Int) -> Unit,
    selectedCaption: String?,
    onCaptionDeselect: () -> Unit,
    onCaptionTools: () -> Unit,
    onCaptionTap: (PositionedText?, Long) -> Unit,
    onMoveCaption: (PositionedText, Long, Long) -> Unit,
    selectedOverlay: String? = null,
    onOverlaySelected: (ProjectVideoOverlay, Long) -> Unit = { _, _ -> },
    onOverlayEdited: (ProjectVideoOverlay) -> Unit = {},
    onSplitSourceEdited: (TimelineSplitSource, Long) -> Unit = { _, _ -> },
    onOverlayDragFocus: (ProjectVideoOverlay) -> Unit = {},
    onVideoDraft: (VideoDragDraft?) -> Unit = {},
    onTempoPreviewOpen: (Boolean) -> Unit = {},
    videoInfo: List<TimelineVideoInfo> = emptyList(),
    renderedVideo: List<ProjectClip> = emptyList(),
    upscale: List<Float> = emptyList(),
    workRange: LongRange? = null,
) {
    val density = LocalDensity.current
    val context = LocalContext.current
    var verticalZoom by rememberSaveable(p.id) { mutableFloatStateOf(1f) }
    var zoomScrollTarget by remember(p.id) { mutableStateOf<Float?>(null) }
    val edge = with(density) { TIMELINE_EDGE.toPx() }
    val joint = with(density) { TIMELINE_JOINT.toPx() }
    val videoHeight = if (p.clips.isEmpty()) 0.dp else TIMELINE_VIDEO_H * verticalZoom
    val videoH = with(density) { videoHeight.toPx() }
    val overlayRows = remember(p.videoOverlays) { videoOverlayRows(p.videoOverlays) }
    val splitSources = remember(p.clips, p.multicamGroups, showAngles) {
        if (showAngles) emptyList() else timelineSplitSources(p)
    }
    val overlayRowHeight = 38.dp * verticalZoom
    val overlayHeight = overlayRowHeight * overlayRows.size
    val splitHeight = overlayRowHeight * splitSources.size
    val audioTop = with(density) { (videoHeight + overlayHeight + splitHeight).toPx() }
    val audioRowHeight = with(density) { (TIMELINE_MUSIC_H * verticalZoom).toPx() }
    val trimWidth = with(density) { 28.dp.toPx() }
    val snapWidth = with(density) { 6.dp.toPx() }
    val beatSpacing = with(density) { 8.dp.toPx() }
    val trimEdge = with(density) { 32.dp.toPx() }
    val trimSpeed = with(density) { 420.dp.toPx() }
    val dropHit = with(density) { 11.dp.toPx() }
    val dropHead = with(density) { 15.dp.toPx() }

    val starts = remember(p.clips) { startsOf(p.clips) }
    val videoEnd = remember(p.clips) { p.clips.sumOf { it.durationMs } }
    val totalMs = maxOf(videoEnd, p.audioEndMs, p.overlayEndMs)
    val activeAudioId = vm.selectedAudioId?.takeIf { id -> p.audioClips.any { it.id == id } }
    val lane = remember(p.audioClips) { AudioLane(p.audioClips) }
    val audio = remember(lane) { audioRows(p.audioClips, lane) }
    val audioRowCount = (audio.maxOfOrNull { it.row } ?: -1) + 1
    val overlaps = remember(lane) { lane.intersections.filter { it.crossfade } }
    val fadesByClip = remember(overlaps) {
        overlaps.filter { it.crossfade }.flatMap { listOf(it.left.id to it, it.right.id to it) }
            .groupBy({ it.first }, { it.second })
    }
    val overlapsNow by rememberUpdatedState(overlaps)
    val fadesNow by rememberUpdatedState(fadesByClip)
    val periods = remember(audio) { audio.associate { it.clip.id to typicalBeatSpacing(it.clip.source.beats) } }
    val uris = p.audioClips.map { it.source.uri }.distinct()
    val peaks = remember(uris, vm.musicVersion) { uris.associateWith(vm::musicPeaks) }

    var width by remember(p.id) { mutableFloatStateOf(0f) }
    // The zoom as a multiple of "the whole project on the width": 1 is the default, and it follows the width and the
    // project's own length without extra bookkeeping.
    var zoomMul by rememberSaveable(p.id) { mutableFloatStateOf(1f) }
    var scroll by rememberSaveable(p.id) { mutableFloatStateOf(0f) }
    var touchedAt by remember(p.id) { mutableLongStateOf(0L) }
    var zoomClock by remember(p.id) { mutableStateOf<Long?>(null) }
    var pendingAudio by remember(p.id) { mutableStateOf<ProjectAudioClip?>(null) }
    var pendingBeat by remember(p.id) { mutableStateOf<Long?>(null) }
    var pendingRow by remember(p.id) { mutableStateOf<Int?>(null) }
    val displayedRowCount = audioRowCount + if (pendingRow != null) 1 else 0
    val musicHeight = TIMELINE_MUSIC_H * (displayedRowCount * verticalZoom)
    var rowDragY by remember(p.id) { mutableFloatStateOf(0f) }
    var trimPan by remember(p.id) { mutableStateOf<AudioTrimPan?>(null) }
    var headTravelPx by remember(p.id) { mutableFloatStateOf(0f) }
    var dropSelection by selectedDrop
    var dropEditorClipId by editorClipId
    var draggedFrom by remember(p.id) { mutableStateOf<DropSelection?>(null) }
    var draggedDrop by remember(p.id) { mutableStateOf<DropSelection?>(null) }
    var draggingAngle by remember(p.id) { mutableStateOf(false) }
    var groupDrag by remember(p.id) { mutableStateOf<Float?>(null) }
    var trimmingOverlay by remember(p.id) { mutableStateOf(false) }
    var draggedGroupId by remember(p.id) { mutableStateOf<String?>(null) }

    // The gesture and draw lambdas outlive a composition: they read what stands now, never a list captured once.
    val startsNow by rememberUpdatedState(starts)
    val totalNow by rememberUpdatedState(totalMs)
    val audioNow by rememberUpdatedState(audio)
    val rowCountNow by rememberUpdatedState(audioRowCount)
    val rowHeightNow by rememberUpdatedState(audioRowHeight)
    val audioTopNow by rememberUpdatedState(audioTop)
    val periodsNow by rememberUpdatedState(periods)
    val selectedNow by rememberUpdatedState(activeAudioId)
    val seekNow by rememberUpdatedState(onSeek)
    val deselectCaption by rememberUpdatedState(onCaptionDeselect)
    val selectCaptionVideo by rememberUpdatedState(onCaptionVideoSelected)
    val resultNow by rememberUpdatedState(onResult)
    val selectShotNow by rememberUpdatedState(onShotSelected)
    val auditionNow by rememberUpdatedState(audition)
    val playingNow by rememberUpdatedState(playing)
    val clockNow by rememberUpdatedState(clockMs)
    var drawMusicMs by remember(p.id) { mutableStateOf<Long?>(null) }

    fun zoomNow(): Float = (fitZoom(totalNow, width, edge) * zoomMul).coerceIn(0f, TIMELINE_MAX_PX_PER_MS)
    fun geomNow(): TimelineGeometry = TimelineGeometry(startsNow, totalNow, zoomNow(), edge, width)
    fun visibleScroll(): Float = scroll - headTravelPx
    fun rowAt(y: Float): Int = (y / rowHeightNow).toInt()
        .coerceIn(0, rowCountNow)
    fun jumpDrop(clip: ProjectAudioClip, at: Long, tempo: Boolean = false) {
        dropEditorClipId = clip.id
        dropSelection = DropSelection(clip.id, at, tempo)
        seekNow(clip.projectAt(at), clip.id)
    }
    fun moveDrop(clip: ProjectAudioClip, from: Long, wanted: Long, tempo: Boolean = false): Boolean {
        if (clip.durationMs <= 0L) return false
        val at = wanted.coerceIn(clip.fromMs, clip.sourceEndMs - 1)
        val action = if (tempo) Phrase("Перемещена опора темпа", "Moved tempo anchor") else Phrase("Перемещён дроп", "Moved drop")
        if (at != from && !vm.editProjectAudioSource(clip.id, action) { music ->
                if (!tempo) music.movedDrop(from, at)
                else if (music.tempoAnchors.any { it.atMs == at }) music
                else music.withTempoAnchors(music.tempoAnchors.map { if (it.atMs == from) it.copy(atMs = at) else it })
            }) return false
        jumpDrop(clip, at, tempo)
        return true
    }
    val scrollState = rememberScrollableState { delta ->
        if (zoomClock != null || pendingAudio != null || draggedDrop != null || groupDrag != null || trimmingOverlay) return@rememberScrollableState 0f
        // As the card strip has it: the page moves against the finger, and what is reported back is what was used.
        val old = scroll
        scroll = (scroll - delta).coerceIn(0f, geomNow().maxScroll)
        touchedAt = System.currentTimeMillis()
        old - scroll
    }
    // A zoom, a shorter project or another screen width may leave the lane scrolled past its end.
    LaunchedEffect(zoomMul, width, totalMs, trimmingOverlay) {
        if (!trimmingOverlay) scroll = scroll.coerceIn(0f, geomNow().maxScroll)
    }
    LaunchedEffect(pendingRow != null, verticalScroll) {
        if (pendingRow == null) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now ->
            val seconds = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
            last = now
            if (pendingRow == null) return@withFrameNanos
            val viewport = verticalScroll.viewportSize.toFloat()
            val edgeSize = minOf(trimEdge, viewport / 3f)
            if (edgeSize <= 0f) return@withFrameNanos
            val pressure = when {
                rowDragY < edgeSize -> (rowDragY - edgeSize) / edgeSize
                rowDragY > viewport - edgeSize -> (rowDragY - viewport + edgeSize) / edgeSize
                else -> 0f
            }.coerceIn(-1f, 1f)
            if (pressure != 0f) {
                verticalScroll.dispatchRawDelta(pressure * trimSpeed * seconds)
                pendingRow = rowAt(rowDragY + verticalScroll.value - audioTopNow)
            }
        }
    }
    LaunchedEffect(trimPan?.clip?.id) {
        if (trimPan == null) return@LaunchedEffect
        var previousFrame = 0L
        while (true) {
            withFrameNanos { frame ->
                val seconds = if (previousFrame == 0L) 0f else ((frame - previousFrame) / 1e9f).coerceIn(0f, 0.05f)
                previousFrame = frame
                val pan = trimPan ?: return@withFrameNanos
                val g = geomNow()
                if (g.pxPerMs <= 0f || zoomClock != null) return@withFrameNanos
                val edgeSize = minOf(trimEdge, width / 3f)
                if (edgeSize <= 0f) return@withFrameNanos
                val push = when {
                    pan.x > width - edgeSize -> (pan.x - (width - edgeSize)) / edgeSize
                    pan.x < edgeSize -> (pan.x - edgeSize) / edgeSize
                    else -> 0f
                }.coerceIn(-1f, 1f)
                if (pan.edit == AudioEdit.START) {
                    val speed = minOf(trimSpeed, g.pxPerMs * 12_000f)
                    val travel = (headTravelPx - push * speed * seconds)
                        .coerceIn(0f, pan.scroll + pan.clip.fromMs * g.pxPerMs)
                    if (travel != headTravelPx) {
                        headTravelPx = travel
                        val delta = ((pan.x - pan.downX - travel) / g.pxPerMs).roundToLong()
                        pendingAudio = previewMulticamHead(pan.clip, delta)
                    }
                    return@withFrameNanos
                }
                if (push == 0f) return@withFrameNanos
                val next = (scroll + push * trimSpeed * seconds).coerceIn(0f, endTrimScrollLimit(g, pan.clip))
                if (next != scroll) {
                    scroll = next
                    val delta = ((pan.x - pan.downX + next - pan.scroll) / g.pxPerMs).roundToLong()
                    pendingAudio = editAudio(pan.clip, AudioEdit.END, delta)
                    touchedAt = System.currentTimeMillis()
                }
            }
        }
    }
    LaunchedEffect(clockMs, playing) {
        if (!playing && width > 0f && zoomClock == null && pendingAudio == null && draggedDrop == null && !trimmingOverlay) {
            val geometry = geomNow()
            if (geometry.x(clockMs, scroll) !in 0f..width) {
                scroll = geometry.scrollToKeep(clockMs, width * TIMELINE_FOLLOW_SHARE)
            }
        }
    }

    val pictures = remember(p.clips, starts, renderedVideo, videoInfo, showAngles) {
        val ordinary = p.clips.mapIndexedNotNull { i, clip ->
            if (MulticamGroup.isCard(clip.file)) null
            else TimelinePicture(clip, starts[i], !showAngles || videoInfo.getOrNull(i)?.planStart == true)
        }
        if (showAngles) ordinary else (ordinary + renderedVideo.zip(videoInfo).mapNotNull { (clip, info) ->
            info.groupFile?.let { TimelinePicture(clip, info.fromMs, info.planStart) }
        }).sortedBy { it.startMs }
    }
    val frames = remember(p.id) { mutableStateMapOf<String, ImageBitmap>() }
    val offline = remember(p.id) { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(p.id, pictures, vm.conn) {
        snapshotFlow {
            val g = geomNow()
            val x = visibleScroll()
            val margin = g.widthPx / 2f
            if (g.widthPx <= 0f) emptyList() else pictures.filter { picture ->
                picture.clip.file != Multicam.GAP_FILE && picture.clip.durationMs * g.pxPerMs >= 2f &&
                    g.rawX(picture.startMs, x) < g.widthPx + margin && g.rawX(picture.endMs, x) > -margin
            }.map { it.clip }.distinctBy(::frameKey)
        }.collectLatest { visible ->
            val keys = visible.mapTo(mutableSetOf(), ::frameKey)
            frames.keys.toList().filterNot { it in keys }.forEach { frames.remove(it) }
            for (c in visible) {
                val file = vm.projectFile(c.file)
                offline[c.file] = file == null
                val key = frameKey(c)
                if (frames.containsKey(key)) continue
                val source = file ?: vm.offlineFile(c.file)
                val image = if (c.role == ProjectClip.Role.STILL) vm.thumbnail(source)
                    else vm.timelineFrame(source, c.fromMs, keep = true)
                if (image != null) frames[key] = image
            }
        }
    }

    // Scroll and cursor must use the same sample. Following a coarse tick while animating the line between ticks
    // makes the line advance across the lane and then snap back every tick, especially at high zoom.
    LaunchedEffect(playing, musicClock) {
        drawMusicMs = null
        if (!playing) return@LaunchedEffect
        var cursor: MusicClock.Cursor? = null
        while (true) {
            withFrameNanos {
                val sample = musicClock.cursorAt(android.os.SystemClock.elapsedRealtime())
                cursor = sample?.after(cursor)
                drawMusicMs = cursor?.positionMs
                if (width > 0f && zoomClock == null && pendingAudio == null && draggedDrop == null && !draggingAngle &&
                    System.currentTimeMillis() - touchedAt >= TIMELINE_FOLLOW_PAUSE_MS) {
                    val target = geomNow().scrollToKeep(drawMusicMs ?: clockNow, width * TIMELINE_FOLLOW_SHARE)
                    val distance = target - scroll
                    scroll = if (abs(distance) <= 2f) target else scroll + distance * 0.30f
                }
            }
        }
    }
    LaunchedEffect(verticalZoom) {
        val target = zoomScrollTarget ?: return@LaunchedEffect
        withFrameNanos { verticalScroll.dispatchRawDelta(target - verticalScroll.value) }
        zoomScrollTarget = null
    }
    // A pinch locks to its dominant axis. In time it follows the playhead, in height it follows the fingers.
    val pinch = Modifier.pointerInput(p.id, p.clips) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var axis: Orientation? = null
            var initialSpan: Offset? = null
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } >= 2 && zoomClock == null) zoomClock = drawMusicMs ?: clockNow
                    val anchorMs = zoomClock ?: continue
                    event.changes.forEach { it.consume() }
                    val fingers = event.changes.filter { it.pressed && it.previousPressed }
                    if (fingers.size != 2) continue
                    val (first, second) = fingers
                    val span = Offset(abs(first.position.x - second.position.x), abs(first.position.y - second.position.y))
                    val initial = initialSpan ?: span.also { initialSpan = it }
                    if (axis == null) {
                        val change = span - initial
                        if (maxOf(abs(change.x), abs(change.y)) < 5.dp.toPx()) continue
                        axis = if (abs(change.y) > abs(change.x)) Orientation.Vertical else Orientation.Horizontal
                    }
                    if (axis == Orientation.Vertical) {
                        val previous = abs(first.previousPosition.y - second.previousPosition.y)
                        if (previous < 12.dp.toPx()) continue
                        val next = (verticalZoom * span.y / previous).coerceIn(0.65f, 3f)
                        if (next == verticalZoom) continue
                        val anchor = event.calculateCentroid().y - verticalScroll.value
                        zoomScrollTarget = verticalZoomScroll(zoomScrollTarget ?: verticalScroll.value.toFloat(), anchor, next / verticalZoom)
                        verticalZoom = next
                        continue
                    }
                    val zoomChange = event.calculateZoom()
                    val fitNow = fitZoom(totalNow, width, edge)
                    if (zoomChange == 1f || fitNow <= 0f || fitNow >= TIMELINE_MAX_PX_PER_MS) continue
                    val geometry = geomNow()
                    val x = geometry.x(anchorMs, scroll)
                    val anchorX = if (x in 0f..width) x else event.calculateCentroid().x
                    if (!zoomChange.isFinite() || zoomChange <= 0f || !anchorX.isFinite()) continue
                    val wanted = (zoomNow() * zoomChange).coerceIn(fitNow, TIMELINE_MAX_PX_PER_MS)
                    val (_, at) = geometry.zoomedAbout(wanted, anchorX, scroll)
                    zoomMul = (wanted / fitNow).coerceAtLeast(1f)
                    scroll = at
                } while (event.changes.any { it.pressed })
            } finally {
                if (zoomClock != null) touchedAt = System.currentTimeMillis()
                zoomClock = null
            }
        }
    }

    Column(Modifier.then(pinch)) {
    Box(
        Modifier.fillMaxWidth().height(videoHeight + overlayHeight + splitHeight + musicHeight)
            .clipToBounds()
            .onSizeChanged { width = it.width.toFloat() }
            .scrollable(scrollState, Orientation.Horizontal),
    ) {
        Lane(
            clips = p.clips,
            starts = starts,
            pictures = pictures,
            frames = frames,
            offline = offline,
            audio = audio,
            overlaps = overlaps,
            fadesByClip = fadesByClip,
            activeAudioId = activeAudioId,
            lockMasterAudio = !showAngles,
            multicamNames = p.multicamGroups.associate { it.file to it.name },
            videoInfo = videoInfo, upscale = upscale, workRange = workRange, showAngles = showAngles,
            pendingAudio = { pendingAudio },
            pendingBeat = { pendingBeat },
            pendingRow = { pendingRow },
            dropSelection = { draggedDrop ?: dropSelection },
            draggedFrom = { draggedFrom },
            audioBeats = audioBeats,
            periods = periods,
            peaks = peaks,
            clockMs = zoomClock ?: clockMs,
            playhead = { zoomClock ?: drawMusicMs ?: clockMs },
            shotHighlight = shotHighlight,
            selectedVideo = captionVideoIndex,
            videoH = videoH,
            musicTop = audioTop,
            rowHeight = audioRowHeight,
            musicH = audioRowHeight * displayedRowCount,
            joint = joint,
            geometry = ::geomNow,
            scroll = ::visibleScroll,
        )
        val overlayCuts = remember(p.clips) { (startsOf(p.clips) + p.clips.sumOf { it.durationMs }).distinct() }
        VideoOverlayLane(vm, overlayRows, Modifier.offset(y = videoHeight), overlayRowHeight, selectedOverlay,
            ::geomNow, ::visibleScroll, { zoomClock ?: drawMusicMs ?: clockMs },
            overlayCuts, onOverlayDragFocus, onVideoDraft,
            onOverlaySelected, onOverlayEdited, vm::saveVideoOverlay,
            onTrimActive = { trimmingOverlay = it; touchedAt = System.currentTimeMillis() },
            onTrimPan = { delta, overlay ->
                if (trimmingOverlay && zoomClock == null) {
                    scroll = (scroll + delta).coerceIn(0f, overlayTrimScrollLimit(geomNow(), overlay))
                    touchedAt = System.currentTimeMillis()
                }
            })
        SplitVideoLane(vm, splitSources, Modifier.offset(y = videoHeight + overlayHeight), overlayRowHeight,
            ::geomNow, ::visibleScroll, { zoomClock ?: drawMusicMs ?: clockMs }, onSplitSourceEdited, onVideoDraft)
        // Tap either lane to move the playhead. In the audio lane a tap also selects the clip under the finger.
        if (p.clips.isNotEmpty()) Box(
            Modifier.fillMaxWidth().height(videoHeight).align(Alignment.TopCenter)
                .pointerInput(p.id, p.clips) {
                    detectTapGestures { at ->
                        dropSelection = null
                        dropEditorClipId = null
                        resultNow()
                        val time = geomNow().msAt(at.x, scroll)
                        selectCaptionVideo(geomNow().pieceAt(time))
                        selectShotNow(time)
                        if (auditionNow == null || !playingNow) seekNow(time, null)
                    }
                }
                .then(if (showAngles || p.multicamGroups.isEmpty()) Modifier else Modifier.pointerInput(p.clips, p.audioClips) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { at ->
                            val time = geomNow().msAt(at.x, scroll)
                            draggedGroupId = p.multicamGroups.firstOrNull { p.masterFor(it)?.contains(time) == true }?.id
                            if (draggedGroupId != null) groupDrag = at.x
                        },
                        onDragEnd = {
                            val id = draggedGroupId
                            if (id != null && zoomClock == null) groupDrag?.let { vm.moveMulticamTo(id, geomNow().msAt(it, scroll)) }
                            groupDrag = null
                            draggedGroupId = null
                        },
                        onDragCancel = { groupDrag = null; draggedGroupId = null },
                        onDrag = { change, delta ->
                            if (zoomClock == null && groupDrag != null) {
                                change.consume()
                                groupDrag = groupDrag?.plus(delta.x)
                            }
                        },
                    )
                }),
        )
        if (groupDrag != null) {
            val ink = MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxWidth().height(videoHeight)) {
                val x = checkNotNull(groupDrag).coerceIn(0f, size.width)
                drawLine(ink, Offset(x, 0f), Offset(x, size.height), 3.dp.toPx())
            }
        }
        if (audio.isNotEmpty()) {
            val haptic = LocalHapticFeedback.current
            Box(
                Modifier.fillMaxWidth().height(musicHeight).align(Alignment.BottomCenter)
                    .pointerInput(p.id, audioRowHeight, audioTop) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val geometry = geomNow()
                            val overlap = overlapsNow.mapNotNull { item ->
                                val control = overlapControl(item, audioNow, geometry, scroll, size.width.toFloat(), audioRowHeight, 11.dp.toPx())
                                control?.let { item to (it - down.position).getDistance() }
                            }.minByOrNull { it.second }?.takeIf { it.second <= 18.dp.toPx() }?.first
                            if (overlap != null) {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (change.isConsumed || event.changes.count { it.pressed } > 1 ||
                                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                                    if (!change.pressed) {
                                        change.consume()
                                        deselectCaption()
                                        vm.removeAudioCrossfade(overlap)
                                        break
                                    }
                                }
                                return@awaitEachGesture
                            }
                            val row = (down.position.y / audioRowHeight).toInt().coerceIn(0, maxOf(0, rowCountNow - 1))
                            val at = geometry.msAt(down.position.x, scroll)
                            val withinRow = down.position.y - row * audioRowHeight
                            val candidates = audioNow.filter { item ->
                                item.row == row && down.position.x in
                                    geometry.x(item.clip.startMs, scroll)..geometry.x(item.clip.endMs, scroll)
                            }
                            val fade = candidates.firstNotNullOfOrNull { overlapAt(fadesNow[it.clip.id], at) }
                            val clip = if (fade == null) candidates.lastOrNull()?.clip
                                else if (withinRow < audioRowHeight / 2f) fade.left else fade.right
                            val bandY = withinRow - if (clip == null) 0f else audioBandOffset(clip, at, fadesNow[clip.id], audioRowHeight)
                            if (clip != null && bandY in 0f..dropHead) {
                                val rhythm = clip.visibleDrops().map { DropSelection(clip.id, it) } +
                                    clip.visibleTempoAnchors().map { DropSelection(clip.id, it.atMs, true) }
                                fun distance(marker: DropSelection) =
                                    abs(geometry.rawX(clip.projectAt(marker.sourceMs), scroll) - down.position.x)
                                val original = rhythm.minWithOrNull(compareBy<DropSelection> { distance(it) }
                                    .thenBy { if (it == dropSelection || it.tempo) 0 else 1 })
                                    ?.takeIf { distance(it) <= dropHit }
                                if (original != null) {
                                    val mark = original.sourceMs
                                    if (dropEditorClipId != clip.id || dropSelection != original) {
                                        while (true) {
                                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                            if (change.isConsumed || zoomClock != null ||
                                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                                            ) break
                                            if (!change.pressed) {
                                                change.consume()
                                                jumpDrop(clip, mark, original.tempo)
                                                break
                                            }
                                        }
                                        return@awaitEachGesture
                                    }
                                    down.consume()
                                    draggedFrom = original
                                    draggedDrop = original
                                    try {
                                        while (true) {
                                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                            if (change.isConsumed || zoomClock != null) break
                                            if (!change.pressed) {
                                                change.consume()
                                                val at = draggedDrop?.sourceMs ?: mark
                                                if (!moveDrop(clip, mark, at, original.tempo)) jumpDrop(clip, mark, original.tempo)
                                                break
                                            }
                                            change.consume()
                                            val dx = change.position.x - down.position.x
                                            if (draggedDrop == original && abs(dx) < viewConfiguration.touchSlop) continue
                                            val delta = (dx / geometry.pxPerMs.coerceAtLeast(0.0001f)).roundToLong()
                                            draggedDrop = original.copy(sourceMs = (mark + delta).coerceIn(clip.fromMs, clip.sourceEndMs - 1))
                                            touchedAt = System.currentTimeMillis()
                                        }
                                    } finally {
                                        draggedFrom = null
                                        draggedDrop = null
                                    }
                                    return@awaitEachGesture
                                }
                            }
                            dropSelection = null
                            dropEditorClipId = null
                            val left = clip?.let { geometry.x(it.startMs, scroll) } ?: 0f
                            val right = clip?.let { geometry.x(it.endMs, scroll) } ?: 0f
                            val handle = minOf(trimWidth, (right - left) / 3f)
                            val linkedAudio = clip?.id?.let(MulticamGroup::isMaster) == true
                            val lockedAudio = linkedAudio && !showAngles
                            val edit = when {
                                lockedAudio -> AudioEdit.MOVE
                                clip == null || clip.id != selectedNow -> AudioEdit.MOVE
                                down.position.x - left <= handle -> AudioEdit.START
                                right - down.position.x <= handle -> AudioEdit.END
                                else -> AudioEdit.MOVE
                            }
                            if (edit == AudioEdit.MOVE) {
                                val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                    while (true) {
                                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                            ?: return@withTimeoutOrNull false
                                        if (change.isConsumed || zoomClock != null ||
                                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                                        ) return@withTimeoutOrNull false
                                        if (!change.pressed) {
                                            change.consume()
                                            return@withTimeoutOrNull true
                                        }
                                    }
                                    @Suppress("UNREACHABLE_CODE")
                                    false
                                }
                                if (released != null || clip == null || zoomClock != null || linkedAudio) {
                                    if (released == true) {
                                        seekNow(geometry.msAt(down.position.x, scroll), clip?.id)
                                    }
                                    return@awaitEachGesture
                                }
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                tick(context)
                            }
                            if (clip == null) return@awaitEachGesture
                            val multicamHead = linkedAudio && edit == AudioEdit.START
                            if (edit == AudioEdit.MOVE) down.consume()
                            vm.selectAudioClip(clip.id)
                            pendingAudio = clip
                            val startScroll = scroll
                            val gripSource = clip.sourceAt(geometry.msAt(down.position.x, scroll))
                            val canSnap = edit == AudioEdit.MOVE && geometry.pxPerMs > 0f &&
                                periodsNow.getValue(clip.id) * geometry.pxPerMs >= beatSpacing
                            val snapNeighbors = if (canSnap) audioNow.map { it.clip }.filter {
                                periodsNow.getValue(it.id) * geometry.pxPerMs >= beatSpacing
                            } else emptyList()
                            val tolerance = if (canSnap) minOf(35L, (snapWidth / geometry.pxPerMs).toLong()) else 0L
                            var moved = false
                            var saved = false
                            try {
                                while (true) {
                                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                    if (change.isConsumed || zoomClock != null) break
                                    if (!change.pressed) {
                                        change.consume()
                                        val edited = pendingAudio ?: clip
                                        if (!moved) {
                                            seekNow(geometry.msAt(down.position.x, startScroll), clip.id)
                                        } else if (edit == AudioEdit.MOVE) {
                                            vm.moveProjectAudioClip(clip.id, edited.startMs, pendingRow ?: row)
                                        } else if (edited != clip) {
                                            vm.updateAudioClip(clip.id, Phrase("Изменены границы аудиоклипа", "Trimmed audio clip")) {
                                                it.copy(startMs = edited.startMs, fromMs = edited.fromMs, toMs = edited.toMs)
                                            }
                                            if (multicamHead) {
                                                val rebase = (edited.startMs - clip.startMs) * geometry.pxPerMs
                                                scroll = (visibleScroll() - rebase).coerceAtLeast(0f)
                                            }
                                            saved = true
                                        }
                                        break
                                    }
                                    val dx = change.position.x - down.position.x + scroll - startScroll
                                    val dy = change.position.y - down.position.y
                                    if (!moved && edit != AudioEdit.MOVE && abs(dy) > maxOf(abs(dx), viewConfiguration.touchSlop)) break
                                    if (!moved && edit == AudioEdit.MOVE) {
                                        if (maxOf(abs(dx), abs(dy)) < viewConfiguration.touchSlop) continue
                                        moved = true
                                    }
                                    if (edit == AudioEdit.MOVE) {
                                        rowDragY = audioTop + change.position.y - verticalScroll.value
                                        pendingRow = rowAt(change.position.y)
                                    }
                                    val slop = if (multicamHead && dx < 0f) {
                                        minOf(viewConfiguration.touchSlop, (down.position.x / 2f).coerceAtLeast(1f))
                                    } else viewConfiguration.touchSlop
                                    if (!moved && abs(dx) < slop) continue
                                    change.consume()
                                    moved = true
                                    val travel = if (edit == AudioEdit.MOVE && abs(dx) < viewConfiguration.touchSlop) 0f else dx
                                    val ms = ((travel - headTravelPx) / geometry.pxPerMs.coerceAtLeast(0.0001f)).roundToLong()
                                    val raw = if (multicamHead) previewMulticamHead(clip, ms) else editAudio(clip, edit, ms)
                                    val snap = if (canSnap && travel != 0f) {
                                        snapAudioMove(raw, snapNeighbors, gripSource, tolerance)
                                            ?.takeIf { geometry.rawX(it.timeMs, scroll) in 0f..width }
                                    } else null
                                    pendingAudio = snap?.clip ?: raw
                                    pendingBeat = snap?.timeMs
                                    if (edit == AudioEdit.END || multicamHead) {
                                        trimPan = if (edit == AudioEdit.END || dx < 0f || headTravelPx > 0) {
                                            AudioTrimPan(clip, edit, down.position.x, startScroll, change.position.x)
                                        } else null
                                    }
                                    touchedAt = System.currentTimeMillis()
                                }
                            } finally {
                                pendingAudio = null
                                pendingBeat = null
                                pendingRow = null
                                headTravelPx = 0f
                                if (trimPan != null) {
                                    trimPan = null
                                    if (!saved) scroll = scroll.coerceAtMost(geomNow().maxScroll)
                                }
                            }
                        }
                    },
            )
        }
    }
    if (captions.isNotEmpty()) {
        androidx.compose.material3.TextButton(onCaptionTools) { androidx.compose.material3.Text(tr("Текст", "Text")) }
        CaptionLane(captions, selectedCaption, verticalZoom, ::geomNow, ::visibleScroll, onCaptionTap, onMoveCaption,
            Modifier.scrollable(scrollState, Orientation.Horizontal))
    }
    val group = p.multicamGroups.singleOrNull()
    val master = group?.let(p::masterFor)
    if (showAngles && group != null && master != null) {
        MulticamRows(vm, group.montage, master, audition, ::geomNow, ::visibleScroll, { zoomClock ?: drawMusicMs ?: clockMs },
            onInspect = onInspect, onResult = onResult, onSeekResult = { seekNow(it, null) },
            onDraggingChange = { draggingAngle = it },
            onCutawayLibrary = onCutawayLibrary, onEditCutaway = onEditCutaway,
            rowScale = verticalZoom)
    }
    }
    val selection = dropSelection
    val clip = audio.firstOrNull { it.clip.id == dropEditorClipId }?.clip
    if (clip != null && selection?.tempo == true) {
        val anchor = clip.source.tempoAnchors.firstOrNull { it.atMs == selection.sourceMs }
        if (anchor == null) LaunchedEffect(selection) {
            dropSelection = null
            dropEditorClipId = null
        }
        else {
            TempoAnchorControls(anchor, clip, onTempoPreviewOpen,
                onMove = { delta -> moveDrop(clip, anchor.atMs, anchor.atMs + delta, true) },
                onBpm = { bpm ->
                    vm.editProjectAudioSource(clip.id, Phrase("Изменена опора темпа", "Edited tempo anchor")) { music ->
                        music.withTempoAnchors(music.tempoAnchors.map { if (it.atMs == anchor.atMs) it.copy(bpm = bpm) else it })
                    }
                },
                onDelete = {
                    if (vm.deleteTempoAnchor(clip.id, anchor.atMs)) {
                        dropSelection = null
                        dropEditorClipId = null
                    }
                },
            )
        }
    } else if (clip != null) {
        val selected = selection?.takeIf { it.clipId == clip.id && it.sourceMs in clip.visibleDrops() }?.sourceMs
        val cursor = clip.sourceAt(clockMs).takeIf { clip.contains(clockMs) }
        ProjectDropEditor(
            clip = clip,
            selected = selected,
            cursor = cursor,
            onJump = { at -> jumpDrop(clip, at) },
            onMove = { at -> selected?.let { moveDrop(clip, it, at) } },
            onAdd = {
                cursor?.let { at ->
                    if (vm.editProjectAudioSource(clip.id, Phrase("Добавлен дроп", "Added drop")) { it.addedDrop(at) }) {
                        jumpDrop(clip, at)
                    }
                }
            },
            onPrimary = {
                selected?.let { at ->
                    vm.editProjectAudioSource(clip.id, Phrase("Назначен главный дроп", "Set main drop")) { it.primaryDrop(at) }
                }
            },
            onDelete = {
                selected?.let { at ->
                    if (vm.editProjectAudioSource(clip.id, Phrase("Удалён дроп", "Deleted drop")) { it.removedDrop(at) }) {
                        dropSelection = null
                    }
                }
            },
            onDeleteAll = {
                if (vm.editProjectAudioSource(clip.id, Phrase("Удалены все дропы", "Deleted all drops")) { it.clearedDrops() }) {
                    dropSelection = null
                }
            },
            analysing = clip.source.uri in vm.musicAnalysing,
            onAnalyse = { mode ->
                dropSelection = null
                vm.reanalyseProjectMusic(clip.id, mode)
            },
        )
    }
}
/**
 * The two tracks in one pass: the pieces at their own lengths with their frames, the track's wave under them, the beat
 * grid over both, and the clock's line. Every place is read inside the draw lambda — the scroll, the zoom and the
 * frames as they are at that moment — so scrolling, zooming and playing never recompose the screen.
 */
@Composable
private fun Lane(
    clips: List<ProjectClip>,
    starts: List<Long>,
    pictures: List<TimelinePicture>,
    frames: Map<String, ImageBitmap>,
    offline: Map<String, Boolean>,
    audio: List<AudioRow>,
    overlaps: List<AudioOverlap>,
    fadesByClip: Map<String, List<AudioOverlap>>,
    activeAudioId: String?,
    lockMasterAudio: Boolean,
    multicamNames: Map<String, String>,
    videoInfo: List<TimelineVideoInfo>,
    upscale: List<Float>,
    workRange: LongRange?,
    pendingAudio: () -> ProjectAudioClip?,
    pendingBeat: () -> Long?,
    pendingRow: () -> Int?,
    dropSelection: () -> DropSelection?,
    draggedFrom: () -> DropSelection?,
    audioBeats: List<Long>,
    periods: Map<String, Long>,
    peaks: Map<String, FloatArray?>,
    clockMs: Long,
    playhead: () -> Long,
    shotHighlight: MulticamHighlight?,
    showAngles: Boolean,
    selectedVideo: Int?,
    videoH: Float,
    musicTop: Float,
    rowHeight: Float,
    musicH: Float,
    joint: Float,
    geometry: () -> TimelineGeometry,
    scroll: () -> Float,
) {
    val background = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val gap = MaterialTheme.colorScheme.surface
    val wave = MaterialTheme.colorScheme.primary
    val clipColors = listOf(wave, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.secondary)
    val colorIndices = remember(audio) { audio.mapIndexed { index, row -> row.clip.id to index }.toMap() }
    val labelBackground = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
    val labelStyle = MaterialTheme.typography.labelSmall.copy(
        color = MaterialTheme.colorScheme.onSurface, fontSize = 10.sp, lineHeight = 13.sp,
    )
    val text = rememberTextMeasurer()
    val multicamLabel = tr("Мультикам", "Multicam")
    val infoLabels = listOf(tr("Нет видео", "No video"), tr("Перебивка", "Cutaway"), tr("Камера %s", "Camera %s"), tr("К%s", "C%s"))
    val infoInk = MaterialTheme.colorScheme.onSurface
    val planLabels = remember(videoInfo) { timelinePlanLabels(videoInfo) }
    // The grid is red on purpose: over the frames and the wave it must be the one thing seen at a glance.
    val tick = Color(0xFFFF5252).copy(alpha = 0.90f)
    val dropMark = Color(0xFF00E5FF)
    val playheadColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)
    val placeholder = MaterialTheme.colorScheme.surfaceVariant
    val offlineDim = Color(0x66000000)
    val playingEdge = Color(0xFFFFC107)
    val thin = with(LocalDensity.current) { 2.dp.toPx() }
    val typicalBeat = remember(audioBeats) { typicalBeatSpacing(audioBeats) }

    Canvas(Modifier.fillMaxSize()) {
        val g = geometry()
        val at = scroll()
        drawRect(background, Offset(0f, 0f), Size(size.width, videoH))
        if (audio.isNotEmpty()) drawRect(background, Offset(0f, musicTop), Size(size.width, musicH))
        val playing = g.pieceAt(clockMs)
        for ((clip, start, planStart) in pictures) {
            val left = g.rawX(start, at)
            val w = clip.durationMs * g.pxPerMs
            if (left > size.width) break
            if (w <= 0f || left + w < 0f) continue
            val image = frames[frameKey(clip)]
            if (image != null) frame(image, left, 0f, w, videoH)
            else drawRect(placeholder, Offset(left, 0f), Size(w, videoH))
            if (offline[clip.file] == true) drawRect(offlineDim, Offset(left, 0f), Size(w, videoH))
            if (start > 0L && planStart) drawRect(gap, Offset(left - joint / 2f, 0f), Size(joint, videoH))
        }
        if (!showAngles) clips.forEachIndexed { index, clip ->
            val left = g.rawX(starts[index], at)
            val w = clip.durationMs * g.pxPerMs
            if (w <= 0f || left + w < 0f || left > size.width) return@forEachIndexed
            if (MulticamGroup.isCard(clip.file)) {
                val x = left.coerceAtLeast(0f) + 4.dp.toPx()
                val space = (minOf(size.width, left + w) - x - 4.dp.toPx()).toInt()
                if (space > 16.dp.toPx()) {
                    val label = text.measure(multicamNames[clip.file].orEmpty().ifBlank { multicamLabel }, labelStyle,
                        overflow = TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = space))
                    val top = ((videoH - label.size.height) / 2).coerceAtLeast(0f)
                    drawRect(labelBackground, Offset(x - 2.dp.toPx(), top),
                        Size(label.size.width + 4.dp.toPx(), label.size.height.toFloat()))
                    drawText(label, topLeft = Offset(x, top))
                }
            }
            if (index == (selectedVideo ?: playing)) {
                drawRect(playingEdge, Offset(left, 0f), Size(w, videoH), style = Stroke(width = thin))
            }
        }
        drawTimelineVideoInfo(videoInfo, planLabels, upscale, videoH, { g.rawX(it, at) }, text, labelStyle, labelBackground, infoInk, infoLabels)
        workRange?.let { range ->
            val start = g.rawX(range.first, at)
            val end = g.rawX(range.last + 1, at)
            if (end > 0f && start < size.width) {
                val left = start.coerceAtLeast(0f)
                val right = end.coerceAtMost(size.width)
                drawRect(wave, Offset(left, 0f), Size((right - left).coerceAtLeast(0f), 2.dp.toPx()))
                for (x in listOf(start, end)) if (x in 0f..size.width)
                    drawLine(wave, Offset(x, 0f), Offset(x, videoH), 1.dp.toPx())
            }
        }
        shotHighlight?.let { selected ->
            val left = g.rawX(selected.start, at)
            val right = g.rawX(selected.end, at)
            drawRect(dropMark.copy(alpha = 0.22f), Offset(left, 0f), Size(right - left, videoH))
            drawRect(dropMark, Offset(left, 0f), Size(right - left, videoH), style = Stroke(3.dp.toPx()))
            selected.cut?.let { cut ->
                val x = g.rawX(cut, at)
                drawLine(Color.Black, Offset(x, 0f), Offset(x, videoH), 8.dp.toPx())
                drawLine(dropMark, Offset(x, 0f), Offset(x, videoH), 4.dp.toPx())
                drawCircle(dropMark, 6.dp.toPx(), Offset(x, videoH / 2))
            }
        }
        val pending = pendingAudio()
        val visibleAudio = if (pending == null) audio else audio.map {
            if (it.clip.id == pending.id) it.copy(clip = pending, row = pendingRow() ?: it.row) else it
        }
        pendingRow()?.let { target ->
            drawRect(playingEdge.copy(alpha = 0.16f), Offset(0f, musicTop + target * rowHeight), Size(size.width, rowHeight))
        }
        val labelHeight = 15.dp.toPx().takeIf { rowHeight >= 30.dp.toPx() } ?: 0f
        val beatSpacing = 8.dp.toPx()
        for (item in visibleAudio) {
            val clip = item.clip
            val source = clip.source
            val left = g.rawX(clip.startMs, at)
            val right = g.rawX(clip.endMs, at)
            if (right <= 0f || left >= size.width || right <= left) continue
            val top = musicTop + item.row * rowHeight
            val active = clip.id == activeAudioId
            val bounds = Size(right - left, rowHeight)
            val clipColor = clipColors[colorIndices.getValue(clip.id) % clipColors.size]
            drawRect(clipColor.copy(alpha = if (active) 0.27f else 0.18f), Offset(left, top), bounds)
            drawRect(clipColor.copy(alpha = 0.75f), Offset(left, top), bounds, style = Stroke(thin / 2))
            val trackFrom = maxOf(clip.fromMs, clip.sourceAt(g.rawMsAt(0f, at)))
            val trackTo = minOf(clip.sourceEndMs, clip.sourceAt(g.rawMsAt(size.width, at)))
            val samples = peaks[source.uri]
            if (samples != null && trackTo > trackFrom && g.pxPerMs > 0f) {
                val count = ((trackTo - trackFrom) * g.pxPerMs / 3f).toInt().coerceAtLeast(1)
                val columns = TrackAudio.window(samples, trackFrom, trackTo, count)
                val perMs = (trackTo - trackFrom).toDouble() / count
                val fades = fadesByClip[clip.id]
                for ((index, value) in columns.withIndex()) {
                    val time = clip.projectAt((trackFrom + (index + 0.5) * perMs).roundToLong())
                    val x = g.rawX(time, at)
                    val fade = overlapAt(fades, time)
                    val incoming = fade?.right?.id == clip.id
                    val bandTop = if (incoming) top + rowHeight / 2f else top + labelHeight
                    val bandBottom = if (fade != null && !incoming) top + rowHeight / 2f else top + rowHeight
                    val waveHeight = bandBottom - bandTop
                    val middle = bandTop + waveHeight / 2f
                    val h = (value * (waveHeight / 2f - 1f)).coerceAtLeast(0.5f)
                    drawLine(clipColor, Offset(x, middle - h), Offset(x, middle + h), strokeWidth = 1.5f)
                }
            }
            for (drop in clip.visibleDrops()) {
                val original = DropSelection(clip.id, drop)
                val selected = dropSelection()
                val shown = if (original == draggedFrom()) selected?.sourceMs ?: drop else drop
                val time = clip.projectAt(shown)
                val x = g.rawX(time, at)
                if (x in 0f..size.width) {
                    val main = drop == source.activeDropMs
                    drawLine(if (main) MainDropColor else dropMark, Offset(x, top), Offset(x, top + rowHeight),
                        if (main) 4f else 2f)
                }
            }
            if (pending != null && periods.getValue(clip.id) * g.pxPerMs >= beatSpacing) {
                for (beat in source.beats) {
                    if (beat < trackFrom || beat >= trackTo) continue
                    val x = g.rawX(clip.projectAt(beat), at)
                    drawLine(tick, Offset(x, top + labelHeight), Offset(x, top + rowHeight), strokeWidth = 2f)
                }
            }
            if (active) drawRect(playingEdge, Offset(left, top), bounds, style = Stroke(thin))
            if (active && !(lockMasterAudio && MulticamGroup.isMaster(clip.id))) {
                val handle = minOf(12.dp.toPx(), bounds.width / 3f)
                val handleColor = if (active) playingEdge else clipColor.copy(alpha = 0.75f)
                drawRect(handleColor, Offset(left, top), Size(handle, rowHeight))
                drawRect(handleColor, Offset(right - handle, top), Size(handle, rowHeight))
            }
        }
        if (pending == null && typicalBeat * g.pxPerMs >= beatSpacing) {
            val beats = audioBeats
            for ((index, beat) in beats.withIndex()) {
                val x = g.rawX(beat, at)
                if (x !in 0f..size.width) continue
                val prev = beats.getOrNull(index - 1) ?: (beat - typicalBeat)
                val next = beats.getOrNull(index + 1) ?: (beat + typicalBeat)
                if (minOf(beat - prev, next - beat) * g.pxPerMs < beatSpacing) continue
                drawLine(tick.copy(alpha = tick.alpha * 0.55f), Offset(x, 0f), Offset(x, videoH), strokeWidth = 2f)
                drawLine(tick, Offset(x, musicTop), Offset(x, musicTop + musicH), strokeWidth = 2.5f)
            }
        }
        val padding = 4.dp.toPx()
        for (item in visibleAudio) {
            val clip = item.clip
            val name = clip.source.name.substringBeforeLast('.')
            if (name.isBlank()) continue
            var left = maxOf(0f, g.rawX(clip.startMs, at))
            var right = minOf(size.width, g.rawX(clip.endMs, at))
            // Adjacent headers meet halfway through the crossfade, above both waveforms.
            for (fade in fadesByClip[clip.id].orEmpty()) {
                val end = g.rawX(fade.end, at)
                val split = (g.rawX(fade.start, at) + end) / 2f
                if (fade.right.id == clip.id) {
                    left = maxOf(left, split)
                    continue
                }
                if (left < split) {
                    right = minOf(right, split)
                    break
                }
                if (left < end) left = end
            }
            val available = (right - left - 2 * padding).toInt()
            val top = musicTop + item.row * rowHeight
            if (available < 20.dp.toPx() || labelHeight == 0f) continue
            val label = text.measure(name, style = labelStyle, overflow = TextOverflow.Ellipsis, maxLines = 1,
                constraints = Constraints(maxWidth = available))
            clipRect(left, top, right, top + labelHeight) {
                drawRect(labelBackground, Offset(left, top), Size(right - left, labelHeight))
                drawText(label, topLeft = Offset(left + padding, top + ((labelHeight - label.size.height) / 2).coerceAtLeast(0f)))
            }
        }
        if (pending == null) for (overlap in overlaps) {
            val control = overlapControl(overlap, visibleAudio, g, at, size.width, rowHeight, 11.dp.toPx()) ?: continue
            val center = control + Offset(0f, musicTop)
            val left = maxOf(0f, g.rawX(overlap.start, at))
            val right = minOf(size.width, g.rawX(overlap.end, at))
            val radius = 11.dp.toPx()
            val rise = minOf(10.dp.toPx(), rowHeight * 0.20f)
            if (overlap.crossfade) {
                val outgoing = Path()
                val incoming = Path()
                for (i in 0..24) {
                    val x = left + (right - left) * i / 24f
                    val angle = overlap.angle(g.msAt(x, at).toDouble())
                    val yOut = center.y + rise * (1f - 2f * kotlin.math.cos(angle).toFloat())
                    val yIn = center.y + rise * (1f - 2f * kotlin.math.sin(angle).toFloat())
                    if (i == 0) {
                        outgoing.moveTo(x, yOut)
                        incoming.moveTo(x, yIn)
                    } else {
                        outgoing.lineTo(x, yOut)
                        incoming.lineTo(x, yIn)
                    }
                }
                drawPath(outgoing, Color(0xFFFFDA71), style = Stroke(2.dp.toPx()))
                drawPath(incoming, Color(0xFF9CFFF3), style = Stroke(2.dp.toPx()))
            }
            drawCircle(Color(0xFFFFDA71), radius, center)
            val ink = Color(0xFF263C50)
            val d = 4.dp.toPx()
            drawLine(ink, center - Offset(d, 0f), center + Offset(d, 0f), 1.5.dp.toPx())
        }
        val cursorX = g.x(playhead(), at)
        if (cursorX in -1f..(size.width + 1f)) {
            drawLine(playheadColor, Offset(cursorX, 0f), Offset(cursorX, size.height), strokeWidth = thin)
        }
        for (item in visibleAudio) {
            val clip = item.clip
            val top = musicTop + item.row * rowHeight
            val selected = dropSelection()
            for (anchor in clip.visibleTempoAnchors()) {
                val mark = DropSelection(clip.id, anchor.atMs, true)
                val shown = if (mark == draggedFrom()) selected?.sourceMs ?: anchor.atMs else anchor.atMs
                val time = clip.projectAt(shown)
                val x = g.rawX(time, at)
                if (x !in 0f..size.width) continue
                val edge = top + audioBandOffset(clip, time, fadesByClip[clip.id], rowHeight)
                val ink = Color(0xFFFFB74D)
                drawLine(ink, Offset(x, edge), Offset(x, top + rowHeight), 2.dp.toPx())
                val markHeight = minOf(rowHeight / 3, 10.dp.toPx())
                drawRect(ink, Offset(x, edge), Size((if (anchor.bpm == null) 4.dp else 8.dp).toPx(), markHeight))
                if (selected == mark.copy(sourceMs = shown)) {
                    drawCircle(Color.White, 7.dp.toPx(), Offset(x, edge + markHeight / 2), style = Stroke(1.5.dp.toPx()))
                }
            }
            val main = clip.source.activeDropMs
            val drops = clip.visibleDrops()
            for (drop in drops.filterNot { it == main } + listOfNotNull(main?.takeIf { it in drops })) {
                val shown = if (DropSelection(clip.id, drop) == draggedFrom()) selected?.sourceMs ?: drop else drop
                val x = g.rawX(clip.projectAt(shown), at)
                if (x !in 0f..size.width) continue
                val center = Offset(x, top + minOf(rowHeight / 2, 7.dp.toPx()) +
                    audioBandOffset(clip, clip.projectAt(shown), fadesByClip[clip.id], rowHeight))
                if (drop == main) {
                    val radius = 5.dp.toPx()
                    val diamond = Path().apply {
                        moveTo(center.x, center.y - radius)
                        lineTo(center.x + radius, center.y)
                        lineTo(center.x, center.y + radius)
                        lineTo(center.x - radius, center.y)
                        close()
                    }
                    drawPath(diamond, MainDropColor)
                    drawPath(diamond, Color(0xFF34154D), style = Stroke(1.dp.toPx()))
                } else {
                    drawCircle(dropMark, radius = 3.dp.toPx(), center = center)
                }
                if (selected == DropSelection(clip.id, shown)) {
                    drawCircle(Color.White, radius = 6.dp.toPx(), center = center, style = Stroke(2.dp.toPx()))
                    drawCircle(Color(0xFF22222A), radius = 6.dp.toPx(), center = center, style = Stroke(1.dp.toPx()))
                }
            }
        }
        pendingBeat()?.let { beat ->
            val x = g.rawX(beat, at)
            if (x in 0f..size.width) {
                drawLine(playingEdge, Offset(x, musicTop), Offset(x, musicTop + musicH), strokeWidth = thin)
            }
        }
    }
}

/** A piece's frame in the map: the file, the moment and what it is (a photo's picture is not a video's frame). */
private data class TimelinePicture(val clip: ProjectClip, val startMs: Long, val planStart: Boolean) {
    val endMs: Long get() = startMs + clip.durationMs
}

private fun frameKey(c: ProjectClip): String = "${c.file}@${c.fromMs}:${c.role}"

/** [image] across the rectangle at [left], cropped to fill it: the middle of the picture is what stays. */
internal fun DrawScope.frame(image: ImageBitmap, left: Float, top: Float, width: Float, height: Float) {
    if (width <= 0f || height <= 0f || image.width <= 0 || image.height <= 0) return
    val dstW = width.roundToInt().coerceAtLeast(1)
    val dstH = height.roundToInt().coerceAtLeast(1)
    val aspect = dstW.toFloat() / dstH
    var srcW = image.width
    var srcH = image.height
    var srcX = 0
    var srcY = 0
    if (srcW.toFloat() / srcH > aspect) {
        srcW = (srcH * aspect).roundToInt().coerceAtLeast(1)
        srcX = (image.width - srcW) / 2
    } else {
        srcH = (srcW / aspect).roundToInt().coerceAtLeast(1)
        srcY = (image.height - srcH) / 2
    }
    drawImage(
        image = image,
        srcOffset = IntOffset(srcX, srcY),
        srcSize = IntSize(srcW, srcH),
        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
        dstSize = IntSize(dstW, dstH),
        filterQuality = FilterQuality.Low,
    )
}
