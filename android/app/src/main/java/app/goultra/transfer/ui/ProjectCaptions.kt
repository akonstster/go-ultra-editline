package app.goultra.transfer.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.goultra.transfer.camera.CaptionFont
import app.goultra.transfer.camera.CaptionEdge
import app.goultra.transfer.camera.CaptionPreset
import app.goultra.transfer.camera.CaptionSource
import app.goultra.transfer.camera.CaptionStyle
import app.goultra.transfer.camera.LocalWhisper
import app.goultra.transfer.camera.CameraFile
import app.goultra.transfer.camera.captionContrastColor
import app.goultra.transfer.camera.captionRows
import app.goultra.transfer.camera.PositionedText
import app.goultra.transfer.camera.Project
import app.goultra.transfer.camera.ProjectTextCue
import app.goultra.transfer.camera.TextCueKind
import app.goultra.transfer.camera.TitlePreset
import app.goultra.transfer.camera.captionSources
import app.goultra.transfer.camera.captionSpeechPlan
import app.goultra.transfer.camera.replacedByRecognition
import app.goultra.transfer.camera.snapCaption
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
internal fun CaptionPicture(cues: List<PositionedText>, at: () -> Long, draft: ProjectTextCue?,
                            onMove: ((ProjectTextCue) -> Unit)?, onDraftMove: (ProjectTextCue) -> Unit,
                            aspect: Float, modifier: Modifier) {
    val assets = LocalContext.current.assets
    val painter = remember(assets) { CaptionPainter(assets) }
    val moved by rememberUpdatedState(onMove)
    val draftMoved by rememberUpdatedState(onDraftMove)
    val activeAt by rememberUpdatedState(newValue = {
        val time = at()
        listOfNotNull(draft) + cues.filter { time in it.fromMs until it.untilMs && it.cue.id != draft?.id }.map { it.cue }
    })
    var carried by remember { mutableStateOf<ProjectTextCue?>(null) }
    Canvas(modifier.then(if (onMove == null) Modifier else Modifier.pointerInput(draft?.id, aspect) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val width = minOf(size.width.toFloat(), size.height * aspect).coerceAtLeast(1f)
            val height = width / aspect
            val cue = painter.hit(width, height, activeAt(), down.position.x - (size.width - width) / 2f,
                down.position.y - (size.height - height) / 2f, 10.dp.toPx())
                ?: return@awaitEachGesture
            if (draft != null && cue.id != draft.id) return@awaitEachGesture
            var y = cue.style.y
            fun move(distance: Float) {
                y = (y + distance / height).coerceIn(0f, 1f)
                carried = cue.copy(style = cue.style.copy(y = y))
            }
            try {
                val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
                    change.consume()
                    move(overSlop)
                } ?: return@awaitEachGesture
                val ended = verticalDrag(drag.id) { change ->
                    move(change.position.y - change.previousPosition.y)
                    change.consume()
                }
                if (ended && y != cue.style.y) carried?.let {
                    if (draft == null) moved?.invoke(it) else draftMoved(it)
                }
            } finally {
                carried = null
            }
        }
    })) {
        val active = activeAt().map { cue -> carried?.takeIf { it.id == cue.id } ?: cue }
        val width = minOf(size.width, size.height * aspect)
        val height = width / aspect
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            canvas.save()
            canvas.translate((size.width - width) / 2f, (size.height - height) / 2f)
            painter.draw(canvas, width, height, active)
            canvas.restore()
        }
    }
}

@Composable
internal fun CaptionTools(onAdd: () -> Unit, onAddTitle: () -> Unit, onAutomatic: () -> Unit, onSelected: (() -> Unit)?,
                          selectedKind: TextCueKind?, inGroup: Boolean, onEdit: (() -> Unit)?, onClear: (() -> Unit)?,
                          onClose: () -> Unit) {
    var confirmClear by remember { mutableStateOf(false) }
    PickerSheet(onDismiss = onClose) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(tr("Текст", "Text"), style = MaterialTheme.typography.titleLarge)
            TextButton(onAdd) { Text(tr("+ Субтитр", "+ Subtitle")) }
            TextButton(onAddTitle) { Text("+ " + tr("Заголовок", "Title")) }
            TextButton(onAutomatic) { Text(tr("Автосубтитры", "Auto captions")) }
            if (onSelected != null) TextButton(onSelected) { Text(tr("Авто по выделенному", "Auto from selection")) }
            if (onEdit != null) TextButton(onEdit) {
                Text(if (selectedKind == TextCueKind.TITLE) tr("Править заголовок", "Edit title") else tr("Править субтитр", "Edit subtitle"))
            }
            if (onClear != null) TextButton({ confirmClear = true }) { Text(tr("Удалить все субтитры", "Delete all subtitles")) }
        }
    }
    if (confirmClear && onClear != null) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text(tr("Удалить все субтитры?", "Delete all captions?")) },
        text = {
            Text(if (inGroup) tr("Будут удалены ручные и автоматические субтитры этой группы.",
                "This removes manual and automatic subtitles in this group.")
            else tr("Будут удалены ручные и автоматические субтитры всего проекта, включая группы мультикама.",
                "This removes manual and automatic subtitles throughout the project, including multicam groups."))
        },
        confirmButton = { TextButton(onClear) { Text(tr("Удалить", "Delete")) } },
        dismissButton = { TextButton({ confirmClear = false }) { Text(tr("Отмена", "Cancel")) } },
    )
}

@Composable
internal fun CaptionEditor(cue: ProjectTextCue, onUpdate: (ProjectTextCue) -> Unit,
                           styleTargetCount: Int, onSave: (Boolean, Boolean) -> Unit, onDelete: (() -> Unit)?,
                           onClose: () -> Unit, modifier: Modifier = Modifier) {
    var applyAll by remember(cue.id) { mutableStateOf(false) }
    var applyHeight by remember(cue.id) { mutableStateOf(false) }
    var deleting by remember(cue.id) { mutableStateOf(false) }
    var colors by remember(cue.id) { mutableStateOf<Boolean?>(null) }
    val title = cue.kind == TextCueKind.TITLE
    var presets by remember(cue.id) { mutableStateOf(title) }
    val style = cue.style
    val assets = LocalContext.current.assets
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
        .padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            OutlinedTextField(cue.text, { onUpdate(cue.copy(text = it.take(240))) }, Modifier.fillMaxWidth(),
                label = { Text(if (title) tr("Заголовок", "Title") else tr("Текст", "Text")) }, minLines = 1, maxLines = 2)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Размер", "Size"))
                Slider(style.scale, { onUpdate(cue.copy(style = style.copy(scale = it))) },
                    Modifier.weight(1f), valueRange = CaptionStyle.MIN_SCALE..CaptionStyle.MAX_SCALE)
                Text("${(style.scale * 100).roundToInt()}%")
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val fonts = listOf(CaptionFont.MANROPE, CaptionFont.RUBIK, CaptionFont.OSWALD, CaptionFont.PLAYFAIR,
                    CaptionFont.SANS, CaptionFont.SERIF, CaptionFont.MONO)
                (if (style.font == CaptionFont.BOLD) listOf(CaptionFont.BOLD) + fonts else fonts).forEach { font ->
                    val label = when (font) {
                        CaptionFont.MANROPE -> "Manrope"
                        CaptionFont.RUBIK -> "Rubik"
                        CaptionFont.OSWALD -> "Oswald"
                        CaptionFont.PLAYFAIR -> "Playfair"
                        CaptionFont.SANS -> tr("Системный", "System")
                        CaptionFont.BOLD -> tr("Системный", "System")
                        CaptionFont.SERIF -> tr("С засечками", "Serif")
                        CaptionFont.MONO -> tr("Моно", "Mono")
                    }
                    val sampleStyle = style.copy(font = font, weight = null)
                    val family = remember(assets, font) { FontFamily(captionTypeface(assets, sampleStyle)) }
                    FilterChip(style.font == font, { onUpdate(cue.copy(style = sampleStyle)) }, label = {
                        Column(Modifier.padding(vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Аа", fontFamily = family, fontSize = 21.sp)
                            Text(label, style = MaterialTheme.typography.labelSmall)
                        }
                    })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(style.fontWeight >= 650, { onUpdate(cue.copy(style = style.copy(weight = if (style.fontWeight >= 650) 400 else 700))) },
                    label = { Text(tr("Жирный", "Bold")) })
                TextButton({ presets = !presets; colors = null }) { Text(tr("Стиль", "Style")) }
                TextButton({ colors = if (colors == true) null else true; presets = false }) {
                    CaptionColorLabel(style.color, tr("Цвет текста", "Text color"))
                }
                TextButton({ colors = if (colors == false) null else false; presets = false }) {
                    CaptionColorLabel(style.background, tr("Фон", "Background"))
                }
            }
            if (presets) {
                if (title) TitlePresetPicker(style) { onUpdate(cue.copy(style = it.style)) }
                else CaptionPresetPicker(CaptionPreset.entries.firstOrNull { it.style.copy(x = style.x, y = style.y) == style }) {
                    onUpdate(cue.copy(style = it.style.copy(x = style.x, y = style.y)))
                }
            }
            colors?.let { textColor ->
                val palette = if (textColor) captionPalette else listOf(0, 0xd9000000.toInt()) + captionPalette
                Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    palette.chunked(8).forEach { row ->
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            row.forEach { value ->
                                val label = if (value == 0) tr("Без фона", "No background")
                                    else "#%06X".format(value and 0xffffff)
                                val selected = value == if (textColor) style.color else style.background
                                Box(Modifier.size(36.dp).clickable(role = Role.Button) {
                                    val changed = if (textColor) style.withTextColor(value) else style.withBackground(value)
                                    onUpdate(cue.copy(style = changed))
                                }.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(30.dp).background(Color(value), CircleShape)
                                        .border(if (selected) 2.dp else 1.dp,
                                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape),
                                        contentAlignment = Alignment.Center) {
                                        if (value == 0) Text("∅")
                                        else if (selected) Text("✓", color = Color(captionContrastColor(value)))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (styleTargetCount > 1) Row(Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(applyAll, { applyAll = !applyAll },
                    label = {
                        val label = if (cue.kind == TextCueKind.TITLE) tr("Стиль всех заголовков", "Style all titles")
                            else tr("Стиль всех субтитров", "Style all subtitles")
                        Text("$label ($styleTargetCount)")
                    })
                if (!title) FilterChip(applyHeight, { applyHeight = !applyHeight },
                    label = { Text(tr("Одна высота для всех субтитров", "Same height for all subtitles")) })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (onDelete != null) TextButton({ deleting = true }) { Text(tr("Удалить", "Delete")) }
            TextButton(onClose) { Text(tr("Отмена", "Cancel")) }
            FilledTonalButton({ onSave(applyAll, applyHeight) }, enabled = cue.text.isNotBlank()) { Text(tr("Сохранить", "Save")) }
        }
    }
    if (deleting && onDelete != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(if (cue.kind == TextCueKind.TITLE) tr("Удалить заголовок?", "Delete title?")
            else tr("Удалить субтитр?", "Delete subtitle?")) },
        confirmButton = { TextButton(onDelete) { Text(tr("Удалить", "Delete")) } },
        dismissButton = { TextButton({ deleting = false }) { Text(tr("Отмена", "Cancel")) } },
    )
}

private val captionPalette = listOf(
    0xffffff, 0x101217, 0xffdf69, 0xffa45f, 0xfe7a88, 0xffb5dc, 0xdcafff, 0xbab9ff,
    0x93d4ff, 0x8befea, 0x9eeebf, 0xcee888, 0x7b37bd, 0x16478e, 0x00614d, 0x952f47,
).map { it or 0xff000000.toInt() }

private fun CaptionPreset.label(): String = when (this) {
    CaptionPreset.ORIGINAL -> tr("Обычный", "Classic")
    CaptionPreset.NETFLIX -> "Netflix"
    CaptionPreset.YOUTUBE -> "YouTube"
    CaptionPreset.BOLD_YELLOW -> "Bold Yellow"
    CaptionPreset.OUTLINED -> "Outlined"
    CaptionPreset.TIKTOK -> "TikTok"
}

@Composable
private fun TitlePresetPicker(style: CaptionStyle, choose: (TitlePreset) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TitlePreset.entries.forEach { preset ->
            val label = when (preset) {
                TitlePreset.OPENING -> tr("Заставка", "Opening title")
                TitlePreset.NAMEPLATE -> tr("Имя", "Nameplate")
                TitlePreset.CHAPTER -> tr("Глава", "Chapter")
            }
            FilterChip(style == preset.style, { choose(preset) }, label = { Text(label) })
        }
    }
}

@Composable
private fun CaptionPresetPicker(selected: CaptionPreset?, choose: (CaptionPreset) -> Unit) {
    val assets = LocalContext.current.assets
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CaptionPreset.entries.forEach { preset ->
            val family = remember(assets, preset) { FontFamily(captionTypeface(assets, preset.style)) }
            val style = preset.style
            FilterChip(selected == preset, { choose(preset) }, label = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.padding(top = 4.dp)
                        .background(Color(if (style.background == 0) 0xff303440.toInt() else style.background), MaterialTheme.shapes.extraSmall)
                        .padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        Text("Аа", color = Color(style.color), fontFamily = family, fontSize = (18 * style.scale).sp)
                    }
                    Text(preset.label(), style = MaterialTheme.typography.labelSmall)
                }
            })
        }
    }
}

@Composable
private fun CaptionColorLabel(color: Int, label: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(16.dp).background(Color(color), CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
        Text(label)
    }
}

internal sealed interface CaptionSelection {
    data class Source(val id: String) : CaptionSelection
    data class Video(val index: Int) : CaptionSelection
}

internal data class CaptionProgress(val source: String, val doneMs: Long, val totalMs: Long, val reading: Boolean)

@Composable
internal fun AutoCaptionsSheet(vm: CameraController, project: Project, groupId: String?,
                               selection: CaptionSelection?, onClose: () -> Unit) {
    val draft = remember(project.clips, project.audioClips, project.multicamGroups) {
        project.copy(clips = project.clips.map { if (it.captionId != null) it else it.copy(captionId = UUID.randomUUID().toString()) })
    }
    val group = draft.group(groupId)?.let(draft::masterFor)
    val origin = group?.startMs ?: 0L
    val sources = remember(draft, groupId) { draft.captionSources().filter { groupId == null || it.groupId == groupId } }
    val selectedId = when (selection) {
        is CaptionSelection.Source -> selection.id
        is CaptionSelection.Video -> draft.clips.getOrNull(selection.index)?.captionId?.let { "video:$it" }
        null -> null
    }
    var selected by remember(selectedId) { mutableStateOf(selectedId) }
    var language by remember { mutableStateOf("auto") }
    var choosing by remember { mutableStateOf(false) }
    var audition by remember { mutableStateOf<CaptionSource?>(null) }
    var languages by remember { mutableStateOf(false) }
    var models by remember { mutableStateOf(false) }
    var presets by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var report by remember { mutableStateOf<String?>(null) }
    var modelProgress by remember { mutableFloatStateOf(0f) }
    var work by remember { mutableStateOf<CaptionProgress?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var cancelling by remember { mutableStateOf(false) }
    var confirmReplace by remember { mutableStateOf(false) }
    val coroutine = rememberCoroutineScope()
    LaunchedEffect(vm.inBackground) { if (vm.inBackground) audition = null }
    val plan = remember(sources, selected) { captionSpeechPlan(sources, selected) }
    val choices = sources.filter { it.uri != null || it.id == selectedId }
        .distinctBy { it.id }.sortedBy { it.atMs }
    val auto = tr("Речь проекта (авто)", "Project speech (auto)")
    val unavailable = tr("Не удалось распознать звук", "Could not recognise audio")
    val completed = tr("Добавлено реплик: %s", "Captions added: %s")
    val none = tr("Речь не найдена", "No speech found")
    fun sourceLabel(source: CaptionSource): String =
        "${source.name} · ${cutawayTime((source.atMs - origin).coerceAtLeast(0L))}"
    fun languageLabel(code: String): String =
        if (code == "auto") "Auto" else Locale.forLanguageTag(code).getDisplayLanguage(Locale.getDefault())
    fun modelLabel(model: LocalWhisper.Model): String = when (model) {
        LocalWhisper.Model.BASE -> "Base · " + tr("Быстрее", "Faster") + " · 60 MB"
        LocalWhisper.Model.SMALL -> "Small · " + tr("Точнее", "More accurate") + " · 190 MB"
    }
    fun cancelRecognition() {
        cancelling = true
        job?.cancel()
        report = null
    }
    fun startRecognition() {
        audition = null
        choosing = false
        presets = false
        report = null
        modelProgress = 0f
        work = null
        cancelling = false
        val model = AppPrefs.whisperModel
        val style = AppPrefs.captionPreset.style
        val replaceAll = selected == null
        downloading = false
        job = coroutine.launch {
            try {
                val count = vm.recogniseCaptions(draft, plan, language, groupId, model, style, replaceAll,
                    onModel = {
                        work = null
                        downloading = true
                        modelProgress = it
                    }, onWork = { work = it; downloading = false },
                    onText = { report = it })
                if (count > 0) {
                    vm.message = completed.format(count)
                    onClose()
                } else report = none
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.log("Whisper: ${e.stackTraceToString().lineSequence().take(14).joinToString("\n")}")
                report = unavailable
            } catch (e: LinkageError) {
                vm.log("Whisper: ${e.stackTraceToString().lineSequence().take(8).joinToString("\n")}")
                report = unavailable
            } finally {
                job = null
            }
        }
    }
    PickerSheet(onDismiss = { if (job != null) cancelRecognition() else onClose() }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text(tr("Автосубтитры", "Auto captions"), style = MaterialTheme.typography.titleLarge)
            if (job == null) {
                TextButton({ choosing = !choosing; audition = null }) {
                    Text(sources.firstOrNull { it.id == selected }?.let(::sourceLabel) ?: auto,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (choosing) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected == null, { selected = null; audition = null; choosing = false })
                        Text(auto, Modifier.clickable { selected = null; audition = null; choosing = false })
                    }
                    choices.forEach { source ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected == source.id, { selected = source.id; audition = null; choosing = false })
                            Text(sourceLabel(source), Modifier.weight(1f).clickable {
                                selected = source.id
                                audition = null
                                choosing = false
                            }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val file = source.uri?.let { uri ->
                                CameraFile(source.name, null, null, null, null, null, null, localUri = uri, isAudio = true)
                            } ?: vm.previewFile(source.name)
                            if (audition == source && file != null) {
                                PickerPlayback(vm, file, source.fromMs until source.untilMs, onFocusLost = { audition = null },
                                    onFinished = { audition = null })
                            }
                            IconButton({ audition = source.takeUnless { it == audition } }, enabled = file != null) {
                                Icon(if (audition == source) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                    if (audition == source) tr("Стоп", "Stop") else tr("Играть", "Play"))
                            }
                        }
                    }
                }
                if (selected == null && plan.isNotEmpty()) Text(plan.map { it.source.name }.distinct().joinToString(" · "),
                    maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                Box {
                    TextButton({ languages = true }) {
                        Text(tr("Язык речи", "Speech language") + " · " + languageLabel(language))
                    }
                    DropdownMenu(expanded = languages, onDismissRequest = { languages = false }) {
                        listOf("auto", "ru", "en", "uk", "be", "de", "fr", "it", "es", "pt", "tr", "pl", "ja", "zh", "ko", "ar", "hi").forEach { code ->
                            DropdownMenuItem(text = { Text(languageLabel(code)) }, onClick = { language = code; languages = false })
                        }
                    }
                }
                Box {
                    TextButton({ models = true }) {
                        Text("Whisper · " + modelLabel(AppPrefs.whisperModel))
                    }
                    DropdownMenu(expanded = models, onDismissRequest = { models = false }) {
                        LocalWhisper.Model.entries.forEach { model ->
                            DropdownMenuItem(text = { Text(modelLabel(model)) }, onClick = {
                                AppPrefs.chooseWhisperModel(model)
                                models = false
                            })
                        }
                    }
                }
                TextButton({ presets = !presets }) {
                    Text(tr("Стиль субтитров", "Caption style") + " · " + AppPrefs.captionPreset.label())
                }
                if (presets) CaptionPresetPicker(AppPrefs.captionPreset, AppPrefs::chooseCaptionPreset)
            }
            if (job != null) {
                CaptionWorkStatus(work, modelProgress, downloading, cancelling, ::cancelRecognition)
            } else {
                FilledTonalButton({
                    val ids = plan.map { it.source.id }.toSet()
                    if (project.textCues.any { it.edited && it.replacedByRecognition(groupId, selected == null, ids) }) {
                        confirmReplace = true
                    } else startRecognition()
                }, enabled = plan.isNotEmpty()) {
                    Text(if (vm.whisperReady(AppPrefs.whisperModel)) tr("Распознать речь", "Recognise speech")
                    else tr("Скачать модель и распознать", "Download model and recognise"))
                }
            }
            if (report != null) Text(report.orEmpty(), style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirmReplace) AlertDialog(
        onDismissRequest = { confirmReplace = false },
        title = { Text(tr("Заменить исправленные автосубтитры?", "Replace edited auto captions?")) },
        confirmButton = { TextButton({ confirmReplace = false; startRecognition() }) { Text(tr("Заменить", "Replace")) } },
        dismissButton = { TextButton({ confirmReplace = false }) { Text(tr("Отмена", "Cancel")) } },
    )
}

@Composable
private fun CaptionWorkStatus(work: CaptionProgress?, modelProgress: Float, downloading: Boolean,
                              cancelling: Boolean, onCancel: () -> Unit) {
    val loading = downloading && work == null
    val target = if (loading) modelProgress else work?.let { it.doneMs.toFloat() / it.totalMs } ?: 0f
    val stage = when {
        cancelling -> tr("Отменяем…", "Cancelling…")
        loading -> tr("Загрузка модели Whisper", "Downloading Whisper model")
        work == null -> tr("Подготовка Whisper", "Preparing Whisper")
        work.reading -> tr("Читаем аудио", "Reading audio")
        else -> tr("Распознаём речь", "Recognising speech")
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(stage, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (work != null || loading) Text("${(target.coerceIn(0f, 1f) * 100).roundToInt()}%")
        }
        work?.let {
            val processed = formatDuration((it.doneMs / 1000).toInt())
            val total = formatDuration((it.totalMs / 1000).toInt())
            Text("${it.source} · $processed / $total", style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        key(loading) {
            val smooth by animateFloatAsState(target.coerceIn(0f, 1f), tween(400), label = "Caption progress")
            LinearProgressIndicator(progress = { smooth }, modifier = Modifier.fillMaxWidth())
        }
        FilledTonalButton(onCancel, enabled = !cancelling, modifier = Modifier.align(Alignment.End)) {
            Text(tr("Отмена", "Cancel"))
        }
    }
}

@Composable
internal fun CaptionLane(cues: List<PositionedText>, selected: String?, verticalZoom: Float, geometry: () -> TimelineGeometry,
                         scroll: () -> Float, onTap: (PositionedText?, Long) -> Unit,
                         onMove: (PositionedText, Long, Long) -> Unit, modifier: Modifier = Modifier) {
    val layout by rememberUpdatedState(geometry)
    val scrollNow by rememberUpdatedState(scroll)
    val tapAt by rememberUpdatedState(onTap)
    val move by rememberUpdatedState(onMove)
    val active = MaterialTheme.colorScheme.primary
    val normal = MaterialTheme.colorScheme.secondaryContainer
    val titleColor = MaterialTheme.colorScheme.primaryContainer
    val normalBorder = MaterialTheme.colorScheme.onSurfaceVariant
    val conflict = MaterialTheme.colorScheme.tertiaryContainer
    val conflictBorder = MaterialTheme.colorScheme.tertiary
    val background = MaterialTheme.colorScheme.surfaceVariant
    val titleBorder = if (background.luminance() < 0.4f) Color(0xFFFFC45B) else Color(0xFF865400)
    val label = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSecondaryContainer)
    val titleLabel = label.copy(color = MaterialTheme.colorScheme.onPrimaryContainer)
    val conflictLabel = label.copy(color = MaterialTheme.colorScheme.onTertiaryContainer)
    val measurer = rememberTextMeasurer()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val rows = remember(cues) { captionRows(cues) }
    val rowHeight = 43.dp * verticalZoom
    var pending by remember { mutableStateOf<Pair<PositionedText, PositionedText>?>(null) }
    var grabbed by remember { mutableStateOf<PositionedText?>(null) }
    val displayed = pending?.let { (before, after) -> captionRows(cues.map { if (it == before) after else it }) } ?: rows
    val rowCount = (displayed.maxOfOrNull { it.row } ?: 0) + 1
    Canvas(modifier.fillMaxWidth().height(rowHeight * rowCount).pointerInput(rows, selected, rowHeight) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val g = layout()
            val position = scrollNow()
            val at = g.msAt(down.position.x, position)
            val track = (down.position.y / rowHeight.toPx()).toInt()
            val hits = rows.filter { it.row == track }.map { it.item }
            val hit = hits.firstOrNull { at in it.fromMs until it.untilMs }
            val opened = hit?.takeIf { it.cue.id == selected }
            val edge = opened?.let {
                val left = abs(g.rawX(it.fromMs, position) - down.position.x)
                val right = abs(g.rawX(it.untilMs, position) - down.position.x)
                when { minOf(left, right) > 14.dp.toPx() -> 0; left <= right -> -1; else -> 1 }
            } ?: 0
            val cue = if (edge != 0) opened else hit
            if (edge == 0) {
                val tap = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                        if (change.isConsumed || event.changes.count { it.pressed } > 1 ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull false
                        if (!change.pressed) { change.consume(); return@withTimeoutOrNull true }
                    }
                    @Suppress("UNREACHABLE_CODE")
                    false
                }
                if (tap == true) tapAt(cue, at)
                if (tap != null) return@awaitEachGesture
            }
            if (cue == null) return@awaitEachGesture
            if (edge == 0) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                tick(context)
                grabbed = cue
                down.consume()
            }
            val neighbors = rows.filter { it.item.cue.id != cue.cue.id }.sortedBy { it.row != track }.map { it.item }
            val snapEdge = when (edge) {
                -1 -> CaptionEdge.START
                1 -> CaptionEdge.END
                else -> CaptionEdge.BOTH
            }
            val tolerance = (8.dp.toPx() / g.pxPerMs.coerceAtLeast(0.0001f)).roundToLong().coerceAtMost(200L)
            val duration = cue.untilMs - cue.fromMs
            val minLength = minOf(duration, maxOf(100L, ceil(32.dp.toPx() / g.pxPerMs.coerceAtLeast(0.0001f)).toLong()))
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed || event.changes.count { it.pressed } > 1) break
                    if (!change.pressed) {
                        pending?.second?.let { move(cue, it.fromMs, it.untilMs) } ?: tapAt(cue, at)
                        change.consume()
                        break
                    }
                    val dx = change.position.x - down.position.x
                    if (pending == null && abs(dx) < viewConfiguration.touchSlop) continue
                    val delta = (dx / g.pxPerMs.coerceAtLeast(0.0001f)).roundToLong()
                    val last = g.msAt(Float.MAX_VALUE, position)
                    val moved = when (edge) {
                        -1 -> cue.copy(fromMs = (cue.fromMs + delta).coerceIn(0, cue.untilMs - minLength))
                        1 -> cue.copy(untilMs = (cue.untilMs + delta).coerceIn(cue.fromMs + minLength, maxOf(last, cue.untilMs)))
                        else -> {
                            val start = (cue.fromMs + delta).coerceIn(0, (maxOf(last, cue.untilMs) - duration).coerceAtLeast(0))
                            cue.copy(fromMs = start, untilMs = start + duration)
                        }
                    }
                    pending = cue to moved.snapCaption(snapEdge, neighbors, tolerance, maxOf(last, cue.untilMs), minLength)
                    change.consume()
                }
            } finally {
                pending = null
                grabbed = null
            }
        }
    }) {
        val g = layout()
        val position = scrollNow()
        drawRect(background)
        val height = rowHeight.toPx()
        for ((cue, row, overlaps) in displayed.sortedBy { it.item.cue.id == selected }) {
            val top = row * height + 2.dp.toPx()
            val blockHeight = height - 4.dp.toPx()
            val x = g.rawX(cue.fromMs, position).coerceIn(0f, size.width)
            val right = g.rawX(cue.untilMs, position).coerceIn(0f, size.width)
            if (right <= x) continue
            val held = grabbed?.cue?.id
            val opacity = if (held == null || held == cue.cue.id) 1f else 0.35f
            val chosen = cue.cue.id == (held ?: selected) || pending?.second == cue
            val gutter = minOf(1.dp.toPx(), (right - x) * 0.08f)
            val left = x + gutter
            val width = right - left - gutter
            val title = cue.cue.kind == TextCueKind.TITLE
            val fill = when {
                overlaps -> conflict
                title -> titleColor
                else -> normal
            }
            drawRect(fill, Offset(left, top), Size(width, blockHeight), alpha = opacity)
            val stroke = minOf(width / 2f, if (chosen) 3.dp.toPx() else 2.dp.toPx())
            drawRect(
                color = when {
                    title -> titleBorder
                    chosen -> active
                    overlaps -> conflictBorder
                    else -> normalBorder
                },
                topLeft = Offset(left + stroke / 2f, top + stroke / 2f),
                size = Size(width - stroke, blockHeight - stroke),
                style = Stroke(stroke),
                alpha = opacity,
            )
            if (chosen) {
                drawRect(active, Offset(x, top), Size(minOf(4.dp.toPx(), right - x), blockHeight))
                val tail = minOf(4.dp.toPx(), right - x)
                drawRect(active, Offset(right - tail, top), Size(tail, blockHeight))
            }
            val w = (right - x - 12.dp.toPx()).toInt()
            if (w > 0) {
                val ink = when {
                    overlaps -> conflictLabel
                    title -> titleLabel
                    else -> label
                }
                val text = measurer.measure(cue.cue.text, ink, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, constraints = Constraints(maxWidth = w))
                drawText(text, topLeft = Offset(x + 6.dp.toPx(), top + (blockHeight - text.size.height) / 2), alpha = opacity)
            }
        }
    }
}
