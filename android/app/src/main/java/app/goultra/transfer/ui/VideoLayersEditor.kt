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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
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
import app.goultra.transfer.camera.placement
import app.goultra.transfer.camera.snapToEdges
import app.goultra.transfer.camera.transform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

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
    var picking by remember { mutableStateOf(false) }
    var blendMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val current = draft.extra.getOrNull(active - 1)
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
    val zoneHasSound = split && !fullFrame && if (active == 0) {
        picture?.let { vm.previewFile(it.first)?.kind } == MediaKind.VIDEO
    } else current != null
    val zoneMuted = if (active == 0) draft.baseMuted ?: (group != null) else current?.muted ?: true
    val resolved = remember(draft.extra, group, master, offset, overlayOffset, layoutOrigin) {
        if (overlayOffset != null) draft.shifted(overlayOffset).extra
        else if (group == null || master == null) draft.shifted(offset).extra
        else {
            val start = layoutOrigin ?: master.fromMs
            draft.forMulticam(group.montage, start, (master.fromMs + offset - start).coerceAtLeast(0L)).extra
        }
    }
    fun visibleSource(index: Int) = resolved.getOrNull(index)?.takeIf {
        it.delayMs == 0L && (it.sourceEndMs == null || it.fromMs < it.sourceEndMs)
    }?.let { it.file to it.fromMs }
    val image1 by sourceFrame(vm, visibleSource(0), exact = true)
    val image2 by sourceFrame(vm, visibleSource(1), exact = true)
    val image3 by sourceFrame(vm, visibleSource(2), exact = true)
    val pictures = listOf(base, image1, image2, image3)

    fun replace(layer: VideoLayer?) {
        if (active !in 1..3) return
        draft = draft.copy(extra = List(maxOf(active, draft.extra.size)) { i -> if (i == active - 1) layer else draft.extra.getOrNull(i) })
    }
    fun reframe(next: ClipFraming) {
        if (active == 0) draft = draft.copy(baseFraming = next)
        else current?.let { replace(it.copy(framing = next)) }
    }
    fun adjustFrame(change: (ClipFraming, Float, VideoZone) -> ClipFraming) {
        val framing = if (active == 0) draft.baseFraming else current?.framing
        val bitmap = pictures.getOrNull(active)
        if (framing == null || bitmap == null) return
        val zone = if (split) draft.zones()[active] else layerViewport(draft, draft.zones().first(), aspect)
        reframe(change(framing, bitmap.width.toFloat() / bitmap.height, zone))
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
                if (zone > 0 && draft.extra.getOrNull(zone - 1) == null) picking = true
            }
        }
    })
    if (picking) {
        val angles = group?.montage?.takes.orEmpty().filter { it.startMs != null && !it.needsReview && !it.cutaway }
            .distinctBy { it.camera }
        LayerSourcePicker(vm, angles.map { it.camera to it.file }, onClose = { picking = false }, onPick = { file, angle ->
            val slot = active - 1
            val media = vm.previewFile(file)
            val layer = VideoLayer(file, camera = angle, sourceEndMs = media?.durationSec?.times(1_000L)
                ?.takeIf { split && angle == null && it > 0 })
            replace(layer)
            picking = false
            if (split && angle == null) scope.launch {
                val length = vm.layoutSourceLength(file) ?: return@launch
                val assigned = draft.extra.getOrNull(slot)?.takeIf { it.file == file && it.camera == null } ?: return@launch
                draft = draft.copy(extra = draft.extra.mapIndexed { i, item ->
                    if (i == slot) assigned.copy(sourceEndMs = length) else item
                })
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
                            val framing = if (index == 0) draft.baseFraming else draft.extra.getOrNull(index - 1)?.framing
                            val path = zone.path(size.width, size.height)
                            drawMovie(pictures[index], zone, framing ?: ClipFraming(FrameFit.FILL), cover = true)
                            drawPath(path, if (index == active) Color(0xFFFFCF51) else Color.White.copy(alpha = 0.7f), style = Stroke(1.5.dp.toPx()))
                        }
                    } else {
                        val zone = draft.zones().first()
                        drawMovie(base, zone, clip.framing.copy(fit = clip.framing.fit ?: frame.fit))
                        if (!fullFrame) drawMaskedMovie(image1, mask, draft, aspect, zone)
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
                        val icon = maskImage(VideoLayers(mask = shape, width = 0.78f, height = 0.78f, feather = 0f), 1f, 48)
                        val colour = MaterialTheme.colorScheme.onSecondaryContainer
                        CompositionTile(draft.mask == shape, shape.label(), { draft = draft.copy(mask = shape) }) {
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
                    val sourceName = if (active == 0) picture?.first else current?.let { source ->
                        source.camera?.let { tr("Камера %s", "Camera %s").format(it) } ?: source.file
                    }
                    Text(sourceName.orEmpty(), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium)
                    if (active > 0 && overlayOffset == null) {
                        TextButton({ picking = true }) { Text(tr("Выбрать видео", "Choose video")) }
                        if (current != null) TextButton({ replace(null) }) { Text(tr("Убрать", "Remove")) }
                    }
                    if (overlayMuted != null && onToggleOverlaySound != null) {
                        CompositionSound(overlayMuted, tr("Включить звук наложения", "Unmute overlay"),
                            tr("Выключить звук наложения", "Mute overlay"), onToggleOverlaySound)
                    }
                    if (zoneHasSound) {
                        CompositionSound(zoneMuted, tr("Включить звук зоны", "Unmute zone"), tr("Выключить звук зоны", "Mute zone")) {
                            if (active == 0) draft = draft.copy(baseMuted = !zoneMuted)
                            else current?.let { replace(it.copy(muted = !zoneMuted)) }
                        }
                    }
                }
            }
            if (zoneHasSound) {
                val volume = if (active == 0) draft.baseVolume else current?.volume ?: 1.0
                Level(tr("Громкость зоны", "Zone volume"), volume, "zone:$active", enabled = !zoneMuted) {
                    if (active == 0) draft = draft.copy(baseVolume = it)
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
private fun sourceFrame(vm: CameraController, source: Pair<String, Long>?, exact: Boolean = false) =
    key(source, if (AppPrefs.projectPreviewColour) source?.let { vm.lookKeys[it.first] } else null) {
    produceState<ImageBitmap?>(null) {
        value = source?.let { (name, at) ->
            val file = vm.previewFile(name) ?: return@let null
            val look = vm.lookKeys[name].takeIf { AppPrefs.projectPreviewColour }
            vm.layerStill(file, at.coerceIn(0L,
                (file.durationSec?.times(1000L)?.minus(1) ?: Long.MAX_VALUE).coerceAtLeast(0L)), look, exact)
        }
    }
}

@Composable
internal fun VideoCompositionStill(vm: CameraController, clip: ProjectClip, offset: Long, frame: ProjectFrame,
                                   background: Int, modifier: Modifier) {
    val (width, height) = frame.size()
    val aspect = width.toFloat() / height
    val backdrop by sourceFrame(vm, clip.file.takeUnless { it == app.goultra.transfer.camera.Multicam.GAP_FILE }
        ?.let { it to (clip.fromMs + offset) })
    val styles = clip.compositingLayers().map { it.shifted(offset) }
    val samples = styles.mapIndexed { index, style ->
        key(index) {
            val pictures = style.extra.take(style.extraSlots).mapIndexed { slot, layer ->
                key(slot) { sourceFrame(vm, layer?.let { it.file to it.fromMs }).value }
            }
            val mask = if (style.layout == null) maskImage(style, aspect) else null
            Triple(style, pictures, mask)
        }
    }
    Canvas(modifier.background(Color(background))) {
        val full = VideoZone(0f, 0f, 1f, 1f)
        val split = samples.firstOrNull()?.takeIf { it.first.layout != null }
        if (split == null) drawMovie(backdrop, full, clip.framing.copy(fit = clip.framing.fit ?: frame.fit))
        else {
            val (style, extras) = split
            style.zones().forEachIndexed { index, zone ->
                if (index == 0) drawMovie(backdrop, zone, style.baseFraming, cover = true)
                else drawMovie(extras.getOrNull(index - 1), zone, style.extra.getOrNull(index - 1)?.framing ?: ClipFraming(FrameFit.FILL), cover = true)
            }
        }
        samples.forEach { (style, extras, mask) ->
            if (style.layout == null) drawMaskedMovie(extras.firstOrNull(), mask, style, aspect, full)
        }
    }
}

private fun DrawScope.drawMaskedMovie(image: ImageBitmap?, mask: ImageBitmap?, style: VideoLayers, aspect: Float, zone: VideoZone) {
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
        val viewport = layerViewport(style, zone, aspect)
        val framing = style.extra.firstOrNull()?.framing ?: ClipFraming(FrameFit.FILL)
        if (style.feather > 0) drawMaskPicture(image, viewport, framing) else drawMovie(image, viewport, framing, cover = true)
        drawImage(mask, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), blendMode = BlendMode.DstIn)
    } finally {
        drawIntoCanvas { it.restore() }
    }
}

private fun DrawScope.drawMaskPicture(bitmap: ImageBitmap, viewport: VideoZone, framing: ClipFraming) {
    val w = size.width * (viewport.right - viewport.left)
    val h = size.height * (viewport.bottom - viewport.top)
    val placement = framing.placement(bitmap.width.toFloat() / bitmap.height, w / h, FrameFit.FILL, cover = true)
    val imageWidth = w * placement.width
    val imageHeight = h * placement.height
    val x = viewport.left * size.width + w * ((1f - placement.width) / 2f + placement.x)
    val y = viewport.top * size.height + h * ((1f - placement.height) / 2f + placement.y)
    val left = if (placement.x - placement.width / 2 <= -0.49999f) 0f else x
    val top = if (placement.y - placement.height / 2 <= -0.49999f) 0f else y
    val right = if (placement.x + placement.width / 2 >= 0.49999f) size.width else x + imageWidth
    val bottom = if (placement.y + placement.height / 2 >= 0.49999f) size.height else y + imageHeight
    val matrix = android.graphics.Matrix().apply {
        setScale(imageWidth / bitmap.width, imageHeight / bitmap.height)
        postTranslate(x, y)
    }
    val bitmapShader = android.graphics.BitmapShader(bitmap.asAndroidBitmap(), android.graphics.Shader.TileMode.CLAMP,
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

private fun DrawScope.drawMovie(bitmap: ImageBitmap?, zone: VideoZone, framing: ClipFraming, cover: Boolean = false) {
    bitmap ?: return
    val w = size.width * (zone.right - zone.left)
    val h = size.height * (zone.bottom - zone.top)
    val placement = framing.placement(bitmap.width.toFloat() / bitmap.height, w / h, FrameFit.FILL, cover)
    val x = zone.left * size.width + w * ((1f - placement.width) / 2f + placement.x)
    val y = zone.top * size.height + h * ((1f - placement.height) / 2f + placement.y)
    clipPath(zone.path(size.width, size.height)) {
        drawImage(bitmap, dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
            dstSize = IntSize((w * placement.width).roundToInt().coerceAtLeast(1), (h * placement.height).roundToInt().coerceAtLeast(1)))
    }
}

@Composable
private fun maskImage(layers: VideoLayers, aspect: Float, side: Int = 192): ImageBitmap? {
    val shape = layers.mask
    val x = layers.x
    val y = layers.y
    val w = layers.width / 2
    val h = layers.height / 2
    val feather = layers.feather
    val invert = layers.invert
    val image by produceState<ImageBitmap?>(null, listOf(shape, x, y, w, h, feather, invert, aspect)) {
        value = withContext(Dispatchers.Default) {
            val pixels = IntArray(side * side) { i ->
                val qx = (i % side + 0.5f) / side - x
                val qy = (i / side + 0.5f) / side - y
                val nx = qx / w
                val ny = qy / h
                val r = min(w, h)
                val d = when (shape) {
                    VideoMask.HORIZONTAL -> qy
                    VideoMask.VERTICAL -> qx * aspect
                    VideoMask.DIAGONAL -> (qx - qy) * 0.707f
                    VideoMask.CIRCLE -> hypot(qx * aspect, qy) - min(w * aspect, h)
                    VideoMask.OVAL -> (hypot(nx, ny) - 1) * r
                    VideoMask.DIAMOND -> (abs(nx) + abs(ny) - 1) * r
                    VideoMask.HEART -> {
                        val hy = -ny + 0.15f
                        val edge = nx * nx + hy * hy - 0.74f
                        (edge * edge * edge - nx * nx * hy * hy * hy) * r
                    }
                    VideoMask.STAR -> {
                        val step = 0.62831853f
                        val angle = atan2(nx, -ny) / step
                        val spoke = floor(angle)
                        val f = angle - spoke
                        val a0 = if (spoke.toInt() and 1 == 0) 1f else 0.48f
                        val a1 = 1.48f - a0
                        val radius = a0 * a1 * sin(step) / (a1 * sin((1 - f) * step) + a0 * sin(f * step)).coerceAtLeast(0.001f)
                        (hypot(nx, ny) - radius) * r
                    }
                    else -> {
                        val corner = if (shape == VideoMask.ROUNDED) r * 0.32f else 0f
                        val dx = abs(qx) - w + corner
                        val dy = abs(qy) - h + corner
                        hypot(dx.coerceAtLeast(0f), dy.coerceAtLeast(0f)) + min(maxOf(dx, dy), 0f) - corner
                    }
                } * if (invert) -1 else 1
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
