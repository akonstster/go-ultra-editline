package app.goultra.transfer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.goultra.transfer.camera.ProjectClip
import app.goultra.transfer.camera.ClipFraming
import app.goultra.transfer.camera.FrameAspect
import app.goultra.transfer.camera.FrameFit
import app.goultra.transfer.camera.ProjectFrame
import app.goultra.transfer.camera.ProjectSolid
import app.goultra.transfer.camera.RenderQuality
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
internal fun ProjectFrameDialog(frame: ProjectFrame, colour: Int, watermark: Boolean, save: (ProjectFrame, Int, Boolean) -> Unit, close: () -> Unit) {
    var settings by remember { mutableStateOf(frame) }
    var exportMark by remember(watermark) { mutableStateOf(watermark) }
    var value by remember(colour) { mutableIntStateOf(colour) }
    val (width, height) = settings.copy(sourceWidth = frame.sourceWidth, sourceHeight = frame.sourceHeight).size()
    AlertDialog(
        onDismissRequest = close,
        title = { Text(tr("Настройки проекта", "Project settings")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${width} × ${height}", style = MaterialTheme.typography.titleMedium)
                FrameOption(tr("Пропорции кадра", "Aspect ratio"), settings.aspect, FrameAspect.entries, {
                    when (it) {
                        FrameAspect.SOURCE -> tr("Как снято", "As shot")
                        FrameAspect.WIDE -> "16:9"
                        FrameAspect.PORTRAIT -> "9:16"
                        FrameAspect.SQUARE -> "1:1"
                        FrameAspect.CLASSIC -> "4:3"
                        FrameAspect.VERTICAL -> "3:4"
                    }
                }) { settings = settings.copy(aspect = it) }
                FrameOption(tr("Разрешение", "Resolution"), settings.lines, listOf(0, 480, 720, 1080, 1440, 2160), {
                    if (it == 0) tr("Как снято", "As shot") else "$it px"
                }) { settings = settings.copy(lines = it) }
                FrameOption(tr("Качество вывода", "Output quality"), settings.quality, RenderQuality.entries, {
                    when (it) {
                        RenderQuality.SOURCE -> tr("По исходнику", "Based on source")
                        RenderQuality.COMPACT -> tr("Низкое", "Low")
                        RenderQuality.STANDARD -> tr("Стандартное", "Standard")
                        RenderQuality.HIGH -> tr("Высокое", "High")
                    }
                }) { settings = settings.copy(quality = it) }
                FrameOption(tr("Размещение клипов", "Clip fitting"), settings.fit, FrameFit.entries, { frameFitLabel(it) }) {
                    settings = settings.copy(fit = it)
                }
                Text(tr("Фон проекта", "Project background"), Modifier.padding(top = 8.dp))
                ProjectColourPicker(value) { value = it }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Водяной знак при экспорте", "Watermark on export"), Modifier.weight(1f))
                    androidx.compose.material3.Switch(exportMark, { exportMark = it })
                }
            }
        },
        confirmButton = { TextButton({ save(settings, value, exportMark) }) { Text(tr("Сохранить", "Save")) } },
        dismissButton = { TextButton(close) { Text(tr("Отмена", "Cancel")) } },
    )
}

@Composable
private fun frameFitLabel(fit: FrameFit): String = when (fit) {
    FrameFit.FIT -> tr("Вписать целиком", "Fit entire image")
    FrameFit.FILL -> tr("Заполнить кадр", "Fill frame")
}

@Composable
private fun <T> FrameOption(title: String, current: T, options: List<T>, label: @Composable (T) -> String, choose: (T) -> Unit) {
    var opened by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Box {
            TextButton({ opened = true }) { Text(label(current)) }
            DropdownMenu(expanded = opened, onDismissRequest = { opened = false }) {
                for (option in options) DropdownMenuItem(text = { Text(label(option)) }, onClick = {
                    opened = false
                    choose(option)
                })
            }
        }
    }
}

@Composable
internal fun ClipFramingControls(value: ClipFraming, defaultFit: FrameFit, set: (ClipFraming) -> Unit,
                                 save: () -> Unit, close: () -> Unit, crop: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        FrameOption(tr("Кадрирование", "Framing"), value.fit, listOf(null, FrameFit.FIT, FrameFit.FILL), {
            if (it == null) tr("Как в проекте", "Use project settings") else frameFitLabel(it)
        }) { set(value.copy(fit = it)) }
        if (crop != null) TextButton(crop) { Text(tr("Кроп", "Crop")) }
        if ((value.fit ?: defaultFit) == FrameFit.FILL) {
            Text(tr("Перетащите изображение в кадре", "Drag the picture to reframe"), style = MaterialTheme.typography.bodySmall)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(close) { Text(tr("Отмена", "Cancel")) }
            TextButton({ set(value.copy(x = 0f, y = 0f)) }, enabled = value.x != 0f || value.y != 0f) {
                Text(tr("Сбросить", "Reset"))
            }
            TextButton(save) { Text(tr("Готово", "Done")) }
        }
    }
}

@Composable
internal fun SolidClipDialog(clip: ProjectClip?, background: Int, save: (Int, Long) -> Unit, close: () -> Unit) {
    var value by remember(clip) { mutableIntStateOf(clip?.let { ProjectSolid.colour(it.file) } ?: background) }
    var duration by remember(clip) { mutableStateOf(((clip?.durationMs ?: 3_000L) / 1000.0).toString()) }
    val durationMs = duration.replace(',', '.').toDoubleOrNull()
        ?.takeIf { it.isFinite() && it >= 0.034 && it <= Int.MAX_VALUE }?.let { (it * 1000).roundToLong() }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(tr("Однотонный клип", "Solid clip")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ProjectColourPicker(value) { value = it }
                OutlinedTextField(duration, { duration = it }, Modifier.fillMaxWidth(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    label = { Text(tr("Длительность, с", "Duration, s")) })
            }
        },
        confirmButton = {
            TextButton({ durationMs?.let { save(value, it) } }, enabled = durationMs != null) {
                Text(if (clip == null) tr("Добавить", "Add") else tr("Сохранить", "Save"))
            }
        },
        dismissButton = { TextButton(close) { Text(tr("Отмена", "Cancel")) } },
    )
}

@Composable
private fun ProjectColourPicker(colour: Int, setColour: (Int) -> Unit) {
    val swatches = listOf(0x000000, 0xFFFFFF, 0xE94D59, 0xF5C45B, 0x4C8BEC, 0x21806C)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().height(46.dp).clip(MaterialTheme.shapes.small).background(Color(colour))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (rgb in swatches) {
                val argb = rgb or 0xff000000.toInt()
                Box(Modifier.size(37.dp).clip(CircleShape).background(Color(argb))
                    .border(if (argb == colour) 2.dp else 1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable(role = Role.Button) { setColour(argb) }
                    .semantics { contentDescription = "#%06X".format(rgb) })
            }
        }
        for ((channel, shift) in listOf("R" to 16, "G" to 8, "B" to 0)) {
            val component = (colour ushr shift) and 255
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(channel)
                Slider(component.toFloat(), { setColour((colour and (255 shl shift).inv()) or (it.roundToInt() shl shift)) },
                    Modifier.weight(1f), valueRange = 0f..255f)
                Text(component.toString())
            }
        }
    }
}
