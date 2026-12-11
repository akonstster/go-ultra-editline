package app.goultra.transfer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.goultra.transfer.camera.*
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class CropBitmapRect(val left: Int, val top: Int, val width: Int, val height: Int)

internal fun SourceCrop.bitmapRect(image: ImageBitmap): CropBitmapRect {
    val x = (left * image.width).roundToInt().coerceIn(0, image.width - 1)
    val y = (top * image.height).roundToInt().coerceIn(0, image.height - 1)
    val r = (right * image.width).roundToInt().coerceIn(x + 1, image.width)
    val b = (bottom * image.height).roundToInt().coerceIn(y + 1, image.height)
    return CropBitmapRect(x, y, r - x, b - y)
}

internal data class CropDestination(val width: Int, val height: Int, val framing: ClipFraming = ClipFraming(),
                                    val fit: FrameFit = FrameFit.FIT, val cover: Boolean = false) {
    fun needed(cropped: Pair<Int, Int>): Pair<Int, Int> {
        val placement = framing.placement(cropped.first.toFloat() / cropped.second, width.toFloat() / height, fit, cover)
        return (width * placement.width).roundToInt() to (height * placement.height).roundToInt()
    }

    fun scale(cropped: Pair<Int, Int>): Float {
        val (w, h) = needed(cropped)
        return maxOf(w.toFloat() / cropped.first, h.toFloat() / cropped.second)
    }
}

internal fun ProjectFrame.cropDestination(framing: ClipFraming, zone: VideoZone? = null, cover: Boolean = false): CropDestination {
    val (w, h) = size()
    return CropDestination((w * (zone?.let { it.right - it.left } ?: 1f)).roundToInt().coerceAtLeast(1),
        (h * (zone?.let { it.bottom - it.top } ?: 1f)).roundToInt().coerceAtLeast(1), framing, fit, cover)
}

internal suspend fun cropUpscaleFactors(vm: CameraController, clips: List<ProjectClip>, frame: ProjectFrame): List<Float> {
    val sizes = mutableMapOf<String, Pair<Int, Int>?>()
    suspend fun scale(file: String, framing: ClipFraming, zone: VideoZone? = null, cover: Boolean = false): Float {
        val crop = framing.crop?.takeUnless { it.isFull }
        if (crop == null && framing.zoom <= 1f) return 1f
        if (!sizes.containsKey(file)) sizes[file] = vm.previewFile(file)?.let { vm.cropSourceSize(it) }
        val (w, h) = sizes[file] ?: return 1f
        return frame.cropDestination(framing, zone, cover).scale(crop?.pixels(w, h) ?: (w to h))
    }
    return clips.map { clip ->
        val styles = clip.compositingLayers()
        val split = styles.firstOrNull { it.layout != null }
        var factor = if (split == null || split.splitFirstZone != null) scale(clip.file, clip.framing)
            else scale(clip.file, split.baseFraming, split.zones().first(), cover = true)
        for (style in styles) {
            val zones = style.zones()
            for ((slot, layer) in style.pictureLayers()) {
                val zone = if (style.layout == null) layerViewport(style, zones.first()) else zones[slot]
                factor = maxOf(factor, scale(layer.file, layer.framing, zone, cover = style.transitionBackground == null))
            }
        }
        factor
    }
}

internal suspend fun cropUpscaleSummary(vm: CameraController, clips: List<ProjectClip>, frame: ProjectFrame): Pair<Int, Float>? {
    val oversized = cropUpscaleFactors(vm, clips, frame).filter { it > 1.01f }
    return oversized.maxOrNull()?.let { oversized.size to it }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SourceCropEditor(vm: CameraController, file: CameraFile, at: Long, local: SourceCrop?,
                              inherited: SourceCrop? = null, destination: CropDestination? = null,
                              onSave: (SourceCrop?) -> Unit, onClose: () -> Unit) {
    val initial = local ?: inherited
    val loaded by produceState<Pair<ImageBitmap?, Boolean>>(null to false, file, at) {
        val frame = if (file.kind == MediaKind.PHOTO) vm.photoStill(file) else vm.stillFrame(file, at)
        value = frame?.asImageBitmap() to true
    }
    val sourceSize by produceState<Pair<Int, Int>?>(null, file) { value = vm.cropSourceSize(file) }
    val bitmap = loaded.first
    val aspect = bitmap?.let { it.width.toFloat() / it.height }
    var preset by remember(file.name) { mutableStateOf(initial?.preset ?: FrameAspect.SOURCE) }
    var position by remember(file.name, aspect) { mutableStateOf(initial?.let { crop ->
        aspect?.let(crop::toPlacement)
    } ?: ClipFraming(FrameFit.FILL)) }
    val targetAspect = preset.ratio ?: aspect ?: 1f
    val oneToOneZoom = if (aspect != null && destination != null) sourceSize?.let { (w, h) ->
        val base = cropFromPlacement(aspect, preset, ClipFraming(FrameFit.FILL)).pixels(w, h)
        (1f / destination.scale(base)).takeIf { it in 1f..8f }
    } else null
    var rawZoom by remember(file.name, preset, aspect) { mutableFloatStateOf(position.zoom) }
    val crop = aspect?.let { cropFromPlacement(it, preset, position) }
    val pixels = crop?.let { current -> sourceSize?.let { current.pixels(it.first, it.second) } }
    ModalBottomSheet(onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Кроп", "Crop"), style = MaterialTheme.typography.titleLarge)
            BoxWithConstraints(Modifier.fillMaxWidth().height(246.dp).background(Color.Black), contentAlignment = Alignment.Center) {
                if (bitmap == null || aspect == null) {
                    if (loaded.second) Text(tr("Кадр недоступен", "Frame unavailable"), color = Color.White)
                    else CircularProgressIndicator(Modifier.size(24.dp))
                } else {
                    val viewport = Modifier.width(minOf(maxWidth, maxHeight * targetAspect)).aspectRatio(targetAspect)
                    Canvas(viewport.clipToBounds().pointerInput(file.name, preset, aspect, oneToOneZoom) {
                        detectTransformGestures { focus, pan, scale, _ ->
                            val current = position
                            if (scale != 1f) rawZoom = (rawZoom * scale).coerceIn(1f, 8f)
                            val snapped = oneToOneZoom?.takeIf { abs(rawZoom / it - 1f) <= 0.04f }
                            val nextZoom = if (scale == 1f) current.zoom else snapped ?: rawZoom
                            position = current.transform(aspect, targetAspect,
                                focus.x / size.width - 0.5f, focus.y / size.height - 0.5f,
                                pan.x / size.width, pan.y / size.height, nextZoom / current.zoom, cover = true)
                        }
                    }) {
                        val placement = position.placement(aspect, targetAspect, FrameFit.FILL, cover = true)
                        val w = size.width * placement.width
                        val h = size.height * placement.height
                        val x = size.width * (0.5f + placement.x) - w / 2f
                        val y = size.height * (0.5f + placement.y) - h / 2f
                        drawImage(bitmap, dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
                            dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)))
                        for (fraction in listOf(1f / 3, 2f / 3)) {
                            drawLine(Color.White.copy(alpha = 0.65f), Offset(size.width * fraction, 0f),
                                Offset(size.width * fraction, size.height), 1.dp.toPx())
                            drawLine(Color.White.copy(alpha = 0.65f), Offset(0f, size.height * fraction),
                                Offset(size.width, size.height * fraction), 1.dp.toPx())
                        }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((option, label) in listOf(FrameAspect.SOURCE to tr("Исходный", "Original"),
                    FrameAspect.WIDE to "16:9", FrameAspect.PORTRAIT to "9:16", FrameAspect.SQUARE to "1:1",
                    FrameAspect.CLASSIC to "4:3", FrameAspect.VERTICAL to "3:4")) {
                    FilterChip(preset == option, {
                        if (preset != option) {
                            preset = option
                            position = ClipFraming(FrameFit.FILL)
                        }
                    }, label = { Text(label) })
                }
            }
            if (pixels != null) {
                val scale = destination?.scale(pixels) ?: 1f
                val text = if (scale > 1.01f) {
                    val (w, h) = checkNotNull(destination).needed(pixels)
                    tr("Кроп %s×%s → %s×%s · увеличение на %s%%", "Crop %s×%s → %s×%s · upscaled by %s%%")
                        .format(pixels.first, pixels.second, w, h, ((scale - 1) * 100).roundToInt())
                } else if (oneToOneZoom != null && abs(position.zoom / oneToOneZoom - 1f) < 0.01f) {
                    "${pixels.first}×${pixels.second} · " + tr("1:1 с выводом", "1:1 at output")
                } else "${pixels.first}×${pixels.second}"
                Text(text, style = MaterialTheme.typography.bodySmall, color =
                    if (scale > 1.01f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ onSave(null) }, enabled = local != null) { Text(tr("Сбросить", "Reset")) }
                Spacer(Modifier.weight(1f))
                TextButton(onClose) { Text(tr("Отмена", "Cancel")) }
                Button({ onSave(crop?.takeUnless { it.isFull && inherited == null }) }, enabled = crop != null) { Text(tr("Сохранить", "Save")) }
            }
        }
    }
}
