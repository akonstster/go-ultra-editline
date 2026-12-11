package app.goultra.transfer.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.goultra.transfer.camera.CameraFile
import app.goultra.transfer.camera.ClipFraming
import androidx.compose.ui.graphics.asImageBitmap
import app.goultra.transfer.camera.FrameFit
import app.goultra.transfer.camera.MediaKind
import app.goultra.transfer.camera.Project
import app.goultra.transfer.camera.ProjectClip
import app.goultra.transfer.camera.ProjectFrame
import app.goultra.transfer.camera.VideoBlend
import app.goultra.transfer.camera.VideoLayer
import app.goultra.transfer.camera.VideoLayers
import app.goultra.transfer.camera.VideoLayout
import app.goultra.transfer.camera.VideoMask
import app.goultra.transfer.camera.VideoZone
import app.goultra.transfer.camera.VideoTransition
import app.goultra.transfer.camera.VideoTransitionMode
import app.goultra.transfer.camera.SplitBackground
import app.goultra.transfer.camera.panelMotion
import app.goultra.transfer.camera.placement
import app.goultra.transfer.camera.snapToEdges
import app.goultra.transfer.camera.transform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
internal fun VideoLayersEditor(vm: CameraController, project: Project, clip: ProjectClip, at: Long, frame: ProjectFrame,
                              initial: VideoLayers?, layoutEditor: Boolean, overlayOffset: Long? = null,
                              layoutOrigin: Long? = null,
                              overlayMuted: Boolean? = null, onToggleOverlaySound: (() -> Unit)? = null,
                              initialZone: Int = 0,
                              onSave: (VideoLayers?) -> Unit, onClose: () -> Unit) {
    val group = project.groupForCard(clip.file)
    val master = group?.let(project::masterFor)
    val (w, h) = frame.size()
    val aspect = w.toFloat() / h
    var draft by remember { mutableStateOf(initial ?: VideoLayers(layout = VideoLayout.COLUMNS.takeIf { layoutEditor })) }
    val split = layoutEditor
    val fullFrame = draft.layout == VideoLayout.FULL
    var active by remember { mutableIntStateOf(if (split) initialZone.coerceIn(0, draft.zones().lastIndex) else 1) }
    var adjustingPicture by remember { mutableStateOf(split) }
    var pictureMoved by remember { mutableStateOf(false) }
    var cropping by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var blendMenu by remember { mutableStateOf(false) }
    var showTransitions by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val current = draft.zoneLayer(active)
    val offset = at.coerceIn(0L, (clip.durationMs - 1).coerceAtLeast(0L))
    val montagePieces = remember(clip, group, master) {
        if (group == null || master == null) listOf(clip)
        else group.montage.clips(fromMs = master.fromMs, untilMs = master.sourceEndMs)
    }
    val montageStarts = remember(montagePieces) { startsOf(montagePieces) }
    val picture = remember(montagePieces, montageStarts, offset) {
        val index = montageStarts.indexOfLast { it <= offset }
        montagePieces.getOrNull(index)?.takeIf { offset - montageStarts[index] < it.durationMs }
            ?.let { it.file to (it.fromMs + offset - montageStarts[index]) }
    }
    val base by sourceFrame(vm, picture, exact = true)
    val zoneHasSound = split && !fullFrame && when {
        current != null -> vm.previewFile(current.file)?.kind == MediaKind.VIDEO
        active == 0 -> picture?.let { vm.previewFile(it.first)?.kind } == MediaKind.VIDEO
        else -> false
    }
    val zoneMuted = current?.muted ?: if (active == 0) draft.baseMuted ?: (group != null) else true
    val resolved = remember(draft, group, master, offset, overlayOffset, layoutOrigin) {
        if (overlayOffset != null) draft.shifted(overlayOffset)
        else if (group == null || master == null) draft.shifted(offset)
        else {
            val start = layoutOrigin ?: master.fromMs
            draft.forMulticam(group.montage, start, (master.fromMs + offset - start).coerceAtLeast(0L))
        }
    }
    fun visibleSource(zone: Int) = resolved.zoneLayer(zone)?.takeIf {
        it.delayMs == 0L && (it.sourceEndMs == null || it.fromMs < it.sourceEndMs)
    }?.let { it.file to it.fromMs }
    fun withCrop(framing: ClipFraming, name: String?): ClipFraming =
        framing.copy(crop = framing.crop ?: name?.let(vm.fileCrops::get))
    fun sourceAt(zone: Int) = visibleSource(zone) ?: picture.takeIf { zone == 0 }
    fun framingAt(zone: Int) = resolved.zoneLayer(zone)?.framing ?: draft.baseFraming.takeIf { zone == 0 }
    val cropSource = sourceAt(active)
    val firstSource = visibleSource(0)
    val firstImage by sourceFrame(vm, firstSource, exact = true)
    val image1 by sourceFrame(vm, visibleSource(1), exact = true)
    val image2 by sourceFrame(vm, visibleSource(2), exact = true)
    val image3 by sourceFrame(vm, visibleSource(3), exact = true)
    val pictures = listOf(if (firstSource == null) base else firstImage, image1, image2, image3)

    fun replace(layer: VideoLayer?) { draft = draft.withZoneLayer(active, layer) }
    fun reframe(next: ClipFraming) {
        if (active == 0 && current == null) draft = draft.copy(baseFraming = next)
        else current?.let { replace(it.copy(framing = next)) }
    }
    fun adjustFrame(change: (ClipFraming, Float, VideoZone) -> ClipFraming) {
        val framing = framingAt(active).takeUnless { active == 0 && current != null && firstSource == null }
        val bitmap = pictures.getOrNull(active)
        if (framing == null || bitmap == null) return
        val zone = if (split) draft.zones()[active] else layerViewport(draft, draft.zones().first())
        val aspect = bitmap.width.toFloat() / bitmap.height
        reframe(change(framing, withCrop(framing, cropSource?.first).crop?.aspect(aspect) ?: aspect, zone))
    }
    val onTransform by rememberUpdatedState<(Offset, Offset, Float) -> Unit>({ focus, pan, scale ->
        if (fullFrame || !split && current == null) return@rememberUpdatedState
        if (adjustingPicture) {
            adjustFrame { framing, sourceAspect, zone ->
                val width = zone.right - zone.left
                val height = zone.bottom - zone.top
                pictureMoved = true
                framing.transform(sourceAspect, aspect * width / height,
                    (focus.x - zone.left) / width - 0.5f, (focus.y - zone.top) / height - 0.5f,
                    pan.x / width, pan.y / height, scale, cover = true)
            }
        } else {
            draft = if (split) draft.copy(x = (draft.x + pan.x).coerceIn(0.15f, 0.85f),
                y = (draft.y + pan.y).coerceIn(0.15f, 0.85f))
            else draft.copy(x = (draft.x + pan.x).coerceIn(0f, 1f), y = (draft.y + pan.y).coerceIn(0f, 1f),
                width = (draft.width * scale).coerceIn(0.08f, 2f), height = (draft.height * scale).coerceIn(0.08f, 2f))
        }
    })
    val onFrameRelease by rememberUpdatedState<(Offset) -> Unit>({ tolerance ->
        if (pictureMoved && adjustingPicture && !fullFrame) adjustFrame { framing, sourceAspect, zone ->
            val width = zone.right - zone.left
            val height = zone.bottom - zone.top
            framing.snapToEdges(sourceAspect, aspect * width / height, tolerance.x / width, tolerance.y / height)
        }
        pictureMoved = false
    })
    val mask = if (!split && current != null) maskImage(draft, aspect) else null
    val onZoneTap by rememberUpdatedState<(Float, Float) -> Unit>({ x, y ->
        if (split) {
            val point = app.goultra.transfer.camera.VideoPoint(x, y)
            val zone = draft.zones().indexOfFirst {
                x in it.left..it.right && y in it.top..it.bottom && it.planes.all { plane -> plane.distance(point) <= 0f }
            }
            if (zone >= 0) {
                active = zone
                adjustingPicture = true
                if (zone > 0 && draft.zoneLayer(zone) == null) picking = true
            }
        }
    })
    if (picking) {
        val angles = group?.montage?.takes.orEmpty().filter { it.startMs != null && !it.needsReview && !it.cutaway }
            .distinctBy { it.camera }
        LayerSourcePicker(vm, angles.map { it.camera to it.file }, onClose = { picking = false }, onPick = { file, angle ->
            val zone = active
            val media = vm.previewFile(file)
            val layer = VideoLayer(file, camera = angle, sourceEndMs = media?.durationSec?.times(1_000L)
                ?.takeIf { split && angle == null && it > 0 })
            replace(layer)
            picking = false
            if (split && angle == null) scope.launch {
                val length = vm.layoutSourceLength(file) ?: return@launch
                val assigned = draft.zoneLayer(zone)?.takeIf { it.file == file && it.camera == null } ?: return@launch
                draft = draft.withZoneLayer(zone, assigned.copy(sourceEndMs = length))
            }
        })
    } else PickerSheet(onDismiss = onClose) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (split) tr("Разделить кадр", "Split screen") else tr("Наложение", "Video overlay"),
                    Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (initial != null && overlayOffset == null) IconButton({ onSave(null) }) {
                    val label = when {
                        !split -> tr("Сбросить", "Reset")
                        layoutOrigin != null -> tr("Как в группе", "Use group layout")
                        else -> tr("Убрать раскладку", "Remove layout")
                    }
                    Icon(if (split && layoutOrigin == null) Icons.Filled.Delete else Icons.Filled.Refresh, label)
                }
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Canvas(Modifier.heightIn(max = 176.dp).aspectRatio(aspect).clip(RoundedCornerShape(12.dp))
                    .background(Color(project.backgroundColour))
                    .pointerInput(Unit) {
                        detectTapGestures { point -> onZoneTap(point.x / size.width, point.y / size.height) }
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { focus, pan, zoom, _ ->
                            onTransform(Offset(focus.x / size.width, focus.y / size.height),
                                Offset(pan.x / size.width, pan.y / size.height), zoom)
                        }
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Final)
                            } while (event.changes.any { it.pressed })
                            val distance = 6.dp.toPx()
                            onFrameRelease(Offset(distance / size.width, distance / size.height))
                        }
                    }) {
                    if (split && !fullFrame) {
                        draft.zones().forEachIndexed { index, zone ->
                            val framing = framingAt(index)
                            val path = zone.path(size.width, size.height)
                            val source = sourceAt(index)
                            drawMovie(pictures[index], zone, withCrop(framing ?: ClipFraming(FrameFit.FILL), source?.first), cover = true)
                            drawPath(path, if (index == active) Color(0xFFFFCF51) else Color.White.copy(alpha = 0.7f), style = Stroke(1.5.dp.toPx()))
                        }
                    } else {
                        val zone = draft.zones().first()
                        drawMovie(base, zone, withCrop(clip.framing.copy(fit = clip.framing.fit ?: frame.fit), picture?.first))
                        val masked = draft.extra.firstOrNull()
                        if (!fullFrame && masked != null) {
                            drawMaskedMovie(image1, mask, draft.copy(extra = listOf(masked.copy(
                                framing = withCrop(masked.framing, visibleSource(1)?.first)))), zone)
                        }
                    }
                }
            }
            if (split) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(VideoLayout.entries) { layout ->
                        val label = when (layout) {
                            VideoLayout.FULL -> tr("Целиком", "Full frame")
                            VideoLayout.DIAGONAL_DOWN, VideoLayout.DIAGONAL_UP, VideoLayout.DIAGONAL_BANDS, VideoLayout.DIAGONAL_GRID ->
                                tr("Диагональная раскладка, зон %s", "Diagonal layout, %s zones").format(layout.slots)
                            else -> tr("Раскладка, зон %s", "Layout, %s zones").format(layout.slots)
                        }
                        val tint = MaterialTheme.colorScheme.onSecondaryContainer
                        CompositionTile(draft.layout == layout, label, {
                            if (draft.layout != layout) draft = draft.copy(layout = layout, x = layout.initialX, y = layout.initialY)
                            active = active.coerceAtMost(layout.slots - 1)
                        }, {
                            if (layout == VideoLayout.FULL) Text(label, style = MaterialTheme.typography.labelSmall)
                            else Canvas(Modifier.size(42.dp, 24.dp)) {
                                layout.zones(layout.initialX, layout.initialY).forEach {
                                    drawPath(it.path(size.width, size.height), tint, style = Stroke(1.dp.toPx()))
                                }
                            }
                        })
                    }
                }
            } else if (current != null) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(VideoMask.entries) { shape ->
                        val turned = shape == VideoMask.OVAL && draft.ovalTurned
                        val icon = maskImage(VideoLayers(mask = shape, width = 0.78f, height = 0.78f,
                            feather = 0f, ovalTurned = turned), 1f, 48)
                        val colour = MaterialTheme.colorScheme.onSecondaryContainer
                        CompositionTile(draft.mask == shape, shape.label(), {
                            draft = if (draft.mask == VideoMask.OVAL && shape == VideoMask.OVAL)
                                draft.copy(ovalTurned = !draft.ovalTurned) else draft.copy(mask = shape)
                        }) {
                            icon?.let { Image(it, null, Modifier.size(40.dp), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(colour)) }
                        }
                    }
                }
            }
            if (!fullFrame && split) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(draft.zones().size) { zone ->
                        CompositionTab(active == zone, tr("Зона %s", "Zone %s").format(zone + 1)) {
                            active = zone
                            adjustingPicture = true
                        }
                    }
                }
            }
            if (!fullFrame && (split || current != null)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val sourceName = current?.let { source ->
                        source.camera?.let { tr("Камера %s", "Camera %s").format(it) } ?: source.file
                    } ?: tr("Исходный план", "Original shot").takeIf { active == 0 }
                    Text(sourceName.orEmpty(), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium)
                    if (overlayOffset == null) {
                        TextButton({ picking = true }) { Text(tr("Выбрать видео", "Choose video")) }
                        if (current != null) TextButton({ replace(null) }) {
                            Text(if (active == 0) tr("Вернуть план", "Restore shot") else tr("Убрать", "Remove"))
                        }
                    }
                    if (overlayMuted != null && onToggleOverlaySound != null) {
                        CompositionSound(overlayMuted, tr("Включить звук наложения", "Unmute overlay"),
                            tr("Выключить звук наложения", "Mute overlay"), onToggleOverlaySound)
                    }
                    if (zoneHasSound) {
                        CompositionSound(zoneMuted, tr("Включить звук зоны", "Unmute zone"), tr("Выключить звук зоны", "Mute zone")) {
                            if (active == 0 && current == null) draft = draft.copy(baseMuted = !zoneMuted)
                            else current?.let { replace(it.copy(muted = !zoneMuted)) }
                        }
                    }
                }
            }
            if (!fullFrame && cropSource != null && (active != 0 || current == null || firstSource != null)) {
                val cropFile = vm.previewFile(cropSource.first)
                TextButton({ cropping = true }, enabled = cropFile != null) { Text(tr("Кроп", "Crop")) }
                if (cropping && cropFile != null) {
                    val framing = framingAt(active) ?: ClipFraming()
                    val zone = if (split) draft.zones()[active] else layerViewport(draft, draft.zones().first())
                    SourceCropEditor(vm, cropFile, cropSource.second, framing.crop, vm.fileCrops[cropFile.name],
                        frame.cropDestination(framing, zone, cover = true),
                        onSave = { reframe(framing.copy(crop = it)); cropping = false }, onClose = { cropping = false })
                }
            }
            if (zoneHasSound) {
                val volume = current?.volume ?: if (active == 0) draft.baseVolume else 1.0
                Level(tr("Громкость зоны", "Zone volume"), volume, "zone:$active", enabled = !zoneMuted) {
                    if (active == 0 && current == null) draft = draft.copy(baseVolume = it)
                    else current?.let { layer -> replace(layer.copy(volume = it)) }
                }
            }
            if (!fullFrame && (split || current != null)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompositionTab(!adjustingPicture, if (split) tr("Границы зон", "Zone boundaries") else tr("Маска", "Mask")) {
                    adjustingPicture = false
                }
                CompositionTab(adjustingPicture, tr("Кадр", "Frame")) { adjustingPicture = true }
            }
            if (!adjustingPicture && !split && current != null) {
                CompositionSlider(tr("Мягкость края", "Edge softness"), draft.feather, range = 0f..0.2f) {
                    draft = draft.copy(feather = it)
                }
                CompositionSlider(tr("Непрозрачность", "Opacity"), draft.opacity) { draft = draft.copy(opacity = it) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        TextButton({ blendMenu = true }) { Text(draft.blend.label() + "  ▾") }
                        DropdownMenu(blendMenu, { blendMenu = false }) {
                            Text(tr("Режим наложения", "Blend mode"), Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium)
                            for (mode in VideoBlend.entries) DropdownMenuItem(text = { Text(mode.label()) },
                                onClick = { draft = draft.copy(blend = mode); blendMenu = false })
                        }
                    }
                    CompositionTab(draft.invert, tr("Инверсия", "Invert")) { draft = draft.copy(invert = !draft.invert) }
                }
            }
            if (!fullFrame && draft.visibleLayers().isNotEmpty()) {
                TextButton({ showTransitions = !showTransitions }) {
                    Text(tr("Появление и исчезание", "Entrance and exit") + if (showTransitions) "  ▴" else "  ▾")
                }
                if (showTransitions) {
                    if (split) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            CompositionTab(draft.splitBackground == SplitBackground.PROJECT, tr("Фон проекта", "Project background")) {
                                draft = draft.copy(splitBackground = SplitBackground.PROJECT)
                            }
                            CompositionTab(draft.splitBackground == SplitBackground.ORIGINAL, tr("Исходный план", "Original shot")) {
                                draft = draft.copy(splitBackground = SplitBackground.ORIGINAL)
                            }
                        }
                    }
                    TransitionControl(tr("Появление", "Entrance"), draft.entrance, split) { draft = draft.copy(entrance = it) }
                    TransitionControl(tr("Исчезание", "Exit"), draft.exit, split, nextShot = split) { draft = draft.copy(exit = it) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClose) { Text(tr("Отмена", "Cancel")) }
                Button({ onSave(draft) }, enabled = draft.visibleLayers().isNotEmpty() || draft.layout == VideoLayout.FULL) {
                    Text(tr("Сохранить", "Save"), maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun CompositionSound(muted: Boolean, unmute: String, mute: String, onToggle: () -> Unit) {
    IconButton(onToggle) {
        Icon(if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
            contentDescription = if (muted) unmute else mute)
    }
}

@Composable
private fun TransitionControl(label: String, transition: VideoTransition, split: Boolean, nextShot: Boolean = false,
                              onChange: (VideoTransition) -> Unit) {
    var open by remember { mutableStateOf(false) }
    fun name(mode: VideoTransitionMode) = when (mode) {
        VideoTransitionMode.CUT -> tr("Резко", "Cut")
        VideoTransitionMode.FADE -> tr("Плавно", "Fade")
        VideoTransitionMode.WIPE -> tr("Сдвиг границы", "Moving edge")
        VideoTransitionMode.STEPS -> tr("По частям", "Panels in sequence")
        VideoTransitionMode.FLIP -> tr("Разворот панелей", "Flip panels")
        VideoTransitionMode.NEXT_SHOT -> tr("В следующий план", "To next shot")
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Box {
            TextButton({ open = true }) { Text(name(transition.mode) + "  ▾") }
            DropdownMenu(open, { open = false }) {
                val modes = if (split) VideoTransitionMode.entries.filter { nextShot || it != VideoTransitionMode.NEXT_SHOT }
                else listOf(VideoTransitionMode.CUT, VideoTransitionMode.FADE)
                for (mode in modes) DropdownMenuItem(text = { Text(name(mode)) }, onClick = {
                    onChange(transition.copy(mode = mode))
                    open = false
                })
            }
        }
    }
    if (transition.mode != VideoTransitionMode.CUT) {
        val duration = transition.durationMs / 1000f
        CompositionSlider(tr("Длительность", "Duration") + " " + "%.2f".format(duration) + tr(" с", " s"),
            duration, 0.1f..3f) { onChange(transition.copy(durationMs = (it * 20).roundToInt() * 50L)) }
    }
}

@Composable
private fun CompositionSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float> = 0f..1f,
                              onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(0.42f), style = MaterialTheme.typography.bodySmall)
        Slider(value, onChange, Modifier.weight(0.58f).height(36.dp).semantics { contentDescription = label },
            valueRange = range)
    }
}

@Composable
private fun CompositionTile(selected: Boolean, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val palette = MaterialTheme.colorScheme
    Box(Modifier.size(58.dp, 48.dp).clip(shape).background(if (selected) palette.secondaryContainer else palette.surfaceVariant)
        .border(1.dp, if (selected) palette.primary else Color.Transparent, shape)
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun CompositionTab(selected: Boolean, text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val palette = MaterialTheme.colorScheme
    Text(text, Modifier.clip(shape).background(if (selected) palette.primaryContainer else Color.Transparent)
        .selectable(selected, role = Role.Tab, onClick = onClick).padding(horizontal = 9.dp, vertical = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) palette.onPrimaryContainer else palette.onSurfaceVariant)
}

@Composable
private fun sourceFrame(vm: CameraController, source: Pair<String, Long>?, exact: Boolean = false): androidx.compose.runtime.State<ImageBitmap?> {
    val look = if (AppPrefs.projectPreviewColour) source?.let { vm.lookKeys[it.first] } else null
    val request by rememberUpdatedState(source to look)
    return produceState<ImageBitmap?>(null, vm, exact) {
        // Keep the last frame visible while decoding. A fast drag only queues the latest request.
        snapshotFlow { request }.collect { (picture, grade) ->
            value = picture?.let { (name, at) ->
                val file = vm.previewFile(name) ?: return@let null
                vm.layerStill(file, at.coerceAtLeast(0L), grade, exact)
            }
        }
    }
}

@Composable
internal fun VideoCompositionStill(vm: CameraController, clip: ProjectClip, offset: Long, frame: ProjectFrame,
                                   background: Int, modifier: Modifier) {
    val (width, height) = frame.size()
    val aspect = width.toFloat() / height
    val backdrop by sourceFrame(vm, clip.file.takeUnless { it == app.goultra.transfer.camera.Multicam.GAP_FILE }
        ?.let { it to (clip.fromMs + offset) }, exact = true)
    val styles = clip.compositingLayers().map { it.shifted(offset) }
    val samples = styles.mapIndexed { index, style ->
        key(index) {
            val pictures = style.pictureLayers().associate { (slot, layer) ->
                val visible = layer.delayMs == 0L && (layer.sourceEndMs == null || layer.fromMs < layer.sourceEndMs)
                slot to key(slot) { sourceFrame(vm, (layer.file to layer.fromMs).takeIf { visible }, exact = true).value.takeIf { visible } }
            }
            val mask = if (style.layout == null && style.transitionBackground == null) maskImage(style, aspect) else null
            Triple(style, pictures, mask)
        }
    }
    val hasBase = backdrop != null || clip.role == ProjectClip.Role.STILL
    Canvas(if (hasBase) modifier.background(Color(background)) else modifier) {
        val full = VideoZone(0f, 0f, 1f, 1f)
        val split = samples.firstOrNull()?.takeIf { it.first.layout != null }
        if (split == null) drawMovie(backdrop, full, clip.framing.copy(fit = clip.framing.fit ?: frame.fit))
        else {
            val (style, extras) = split
            val baseMotion = style.panelMotion(0, 0)
            val progress = baseMotion.boundary
            val zones = style.zones(progress ?: 1f)
            if (style.splitBackground == SplitBackground.ORIGINAL && (baseMotion.keepBackdrop || style.splitFirstZone != null))
                drawMovie(backdrop, full, clip.framing.copy(fit = clip.framing.fit ?: frame.fit))
            val baseAlpha = baseMotion.opacity
            if (baseAlpha > 0f && baseMotion.width > 0.001f) {
                val zone = zones.first()
                scale(baseMotion.width, 1f, Offset(size.width * (zone.left + zone.right) / 2f,
                    size.height * (zone.top + zone.bottom) / 2f)) {
                    drawMovie(if (style.splitFirstZone == null) backdrop else extras[0], zone,
                        style.splitFirstZone?.framing ?: style.baseFraming, cover = true, alpha = baseAlpha)
                }
            }
            if (progress != 0f) zones.drop(1).forEachIndexed { index, zone ->
                val motion = style.panelMotion(0, index + 1)
                if (motion.opacity <= 0f || motion.width <= 0.001f || zone.left >= zone.right || zone.top >= zone.bottom)
                    return@forEachIndexed
                scale(motion.width, 1f, Offset(size.width * (zone.left + zone.right) / 2f,
                    size.height * (zone.top + zone.bottom) / 2f)) {
                    drawMovie(extras[index + 1], zone, style.extra.getOrNull(index)?.framing ?: ClipFraming(FrameFit.FILL),
                        cover = true, alpha = motion.opacity)
                }
            }
        }
        samples.forEach { (style, extras, mask) ->
            if (style.layout != null) return@forEach
            val opacity = style.opacity * style.panelMotion(0, 0).opacity
            val fill = style.transitionBackground
            if (fill == null) drawMaskedMovie(extras[0], mask, style.copy(opacity = opacity), full)
            else if (opacity > 0f && extras[0] != null) {
                val paint = Paint().apply { alpha = opacity }
                drawIntoCanvas { it.saveLayer(Rect(0f, 0f, size.width, size.height), paint) }
                try {
                    drawRect(Color(fill))
                    drawMovie(extras[0], full, style.extra.first()?.framing ?: ClipFraming())
                } finally {
                    drawIntoCanvas { it.restore() }
                }
            }
        }
    }
}

private fun DrawScope.drawMaskedMovie(image: ImageBitmap?, mask: ImageBitmap?, style: VideoLayers, zone: VideoZone) {
    if (image == null || mask == null) return
    val paint = Paint().apply {
        alpha = style.opacity
        blendMode = when (style.blend) {
            VideoBlend.NORMAL -> BlendMode.SrcOver
            VideoBlend.MULTIPLY -> BlendMode.Multiply
            VideoBlend.SCREEN -> BlendMode.Screen
            VideoBlend.OVERLAY -> BlendMode.Overlay
        }
    }
    drawIntoCanvas { it.saveLayer(Rect(0f, 0f, size.width, size.height), paint) }
    try {
        val viewport = layerViewport(style, zone)
        val framing = style.extra.firstOrNull()?.framing ?: ClipFraming(FrameFit.FILL)
        if (style.feather > 0) drawMaskPicture(image, viewport, framing) else drawMovie(image, viewport, framing, cover = true)
        drawImage(mask, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), blendMode = BlendMode.DstIn)
    } finally {
        drawIntoCanvas { it.restore() }
    }
}

private fun DrawScope.drawMaskPicture(bitmap: ImageBitmap, viewport: VideoZone, framing: ClipFraming) {
    val source = framing.crop?.takeUnless { it.isFull }?.let { crop ->
        val (left, top, width, height) = crop.bitmapRect(bitmap)
        android.graphics.Bitmap.createBitmap(bitmap.asAndroidBitmap(), left, top, width, height).asImageBitmap()
    } ?: bitmap
    val w = size.width * (viewport.right - viewport.left)
    val h = size.height * (viewport.bottom - viewport.top)
    val placement = framing.placement(source.width.toFloat() / source.height, w / h, FrameFit.FILL, cover = true)
    val imageWidth = w * placement.width
    val imageHeight = h * placement.height
    val x = viewport.left * size.width + w * ((1f - placement.width) / 2f + placement.x)
    val y = viewport.top * size.height + h * ((1f - placement.height) / 2f + placement.y)
    val left = if (placement.x - placement.width / 2 <= -0.49999f) 0f else x
    val top = if (placement.y - placement.height / 2 <= -0.49999f) 0f else y
    val right = if (placement.x + placement.width / 2 >= 0.49999f) size.width else x + imageWidth
    val bottom = if (placement.y + placement.height / 2 >= 0.49999f) size.height else y + imageHeight
    val matrix = android.graphics.Matrix().apply {
        setScale(imageWidth / source.width, imageHeight / source.height)
        postTranslate(x, y)
    }
    val bitmapShader = android.graphics.BitmapShader(source.asAndroidBitmap(), android.graphics.Shader.TileMode.CLAMP,
        android.graphics.Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix) }
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply { shader = bitmapShader }
    drawIntoCanvas { it.nativeCanvas.drawRect(left, top, right, bottom, paint) }
}

@Composable
internal fun LayerSourcePicker(vm: CameraController, angles: List<Pair<Int, String>>, onClose: () -> Unit,
                              onPick: (String, Int?) -> Unit) {
    var search by remember { mutableStateOf("") }
    val files = vm.listedFiles.filter { it.kind == MediaKind.VIDEO && it.name.contains(search.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onClose, title = { Text(tr("Выбрать видео", "Choose video")) },
        text = {
            Column {
                OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(tr("Поиск по названию", "Search by name")) })
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(angles) { (angle, file) ->
                        TextButton({ onPick(file, angle) }) { Text(tr("Камера %s", "Camera %s").format(angle)) }
                    }
                    items(files, key = { it.name }) { file ->
                        LayerSourceRow(vm, file) { onPick(file.name, null) }
                    }
                }
            }
        }, confirmButton = {}, dismissButton = { TextButton(onClose) { Text(tr("Отмена", "Cancel")) } },
    )
}

@Composable
private fun LayerSourceRow(vm: CameraController, file: CameraFile, onPick: () -> Unit) {
    val image by produceState(vm.cachedTileImage(file), file.name) { value = value ?: vm.thumbnail(file) }
    Row(Modifier.fillMaxWidth().clickable(onClick = onPick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp, 36.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
            image?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
        }
        Text(file.name, Modifier.padding(start = 8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private fun VideoZone.path(w: Float, h: Float) = Path().apply {
    val points = outline()
    if (points.isNotEmpty()) {
        moveTo(points.first().x * w, points.first().y * h)
        points.drop(1).forEach { lineTo(it.x * w, it.y * h) }
        close()
    }
}

private fun DrawScope.drawMovie(bitmap: ImageBitmap?, zone: VideoZone, framing: ClipFraming, cover: Boolean = false,
                                alpha: Float = 1f) {
    bitmap ?: return
    val w = size.width * (zone.right - zone.left)
    val h = size.height * (zone.bottom - zone.top)
    val crop = framing.crop
    val sourceRect = crop?.bitmapRect(bitmap)
    val sourceAspect = bitmap.width.toFloat() / bitmap.height
    val placement = framing.placement(crop?.aspect(sourceAspect) ?: sourceAspect, w / h, FrameFit.FILL, cover)
    val x = zone.left * size.width + w * ((1f - placement.width) / 2f + placement.x)
    val y = zone.top * size.height + h * ((1f - placement.height) / 2f + placement.y)
    clipPath(zone.path(size.width, size.height)) {
        drawImage(bitmap, srcOffset = IntOffset(sourceRect?.left ?: 0, sourceRect?.top ?: 0),
            srcSize = IntSize(sourceRect?.width ?: bitmap.width, sourceRect?.height ?: bitmap.height),
            dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
            dstSize = IntSize((w * placement.width).roundToInt().coerceAtLeast(1), (h * placement.height).roundToInt().coerceAtLeast(1)),
            alpha = alpha)
    }
}

@Composable
private fun maskImage(layers: VideoLayers, aspect: Float, side: Int = 192): ImageBitmap? {
    val shape = layers.mask
    val turned = layers.ovalTurned
    val x = layers.x
    val y = layers.y
    val w = layers.width / 2
    val h = layers.height / 2
    val feather = layers.feather
    val invert = layers.invert
    val image by produceState<ImageBitmap?>(null, listOf(shape, turned, x, y, w, h, feather, invert, aspect)) {
        value = withContext(Dispatchers.Default) {
            val pixels = IntArray(side * side) { i ->
                val qx = (i % side + 0.5f) / side - x
                val qy = (i / side + 0.5f) / side - y
                val d = maskDistance(shape, turned, qx, qy, w, h, aspect) * if (invert) -1 else 1
                val t = if (feather > 0) ((d + feather) / (2 * feather)).coerceIn(0f, 1f) else if (d > 0) 1f else 0f
                ((255 * (1f - t * t * (3f - 2f * t))).roundToInt() shl 24) or 0x00ffffff
            }
            Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
    return image
}

private fun VideoMask.label() = when (this) {
    VideoMask.CIRCLE -> tr("Круг", "Circle")
    VideoMask.OVAL -> tr("Овал", "Oval")
    VideoMask.RECTANGLE -> tr("Прямоугольник", "Rectangle")
    VideoMask.ROUNDED -> tr("Скруглённая", "Rounded")
    VideoMask.DIAMOND -> tr("Ромб", "Diamond")
    VideoMask.HORIZONTAL -> tr("Горизонталь", "Horizontal")
    VideoMask.VERTICAL -> tr("Вертикаль", "Vertical")
    VideoMask.DIAGONAL -> tr("Диагональ", "Diagonal")
    VideoMask.HEART -> tr("Сердце", "Heart")
    VideoMask.STAR -> tr("Звезда", "Star")
}

private fun VideoBlend.label() = when (this) {
    VideoBlend.NORMAL -> tr("Обычный", "Normal")
    VideoBlend.MULTIPLY -> tr("Умножение", "Multiply")
    VideoBlend.SCREEN -> tr("Экран", "Screen")
    VideoBlend.OVERLAY -> tr("Перекрытие", "Overlay")
}
