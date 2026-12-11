package app.goultra.transfer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import app.goultra.transfer.camera.CameraFile
import app.goultra.transfer.camera.MediaKind
import app.goultra.transfer.camera.Multicam
import app.goultra.transfer.camera.MulticamCutaway
import app.goultra.transfer.camera.CutawayHandle
import app.goultra.transfer.camera.cutawayDrag
import app.goultra.transfer.camera.MulticamTake
import app.goultra.transfer.camera.Project
import app.goultra.transfer.camera.ProjectAudioClip
import app.goultra.transfer.camera.TrackAudio
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.math.roundToInt
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private fun cameraLabel(camera: Int) = tr("Камера %s", "Angle %s").format(camera)

internal data class MulticamHighlight(val start: Long, val end: Long, val cut: Long?)

@Composable
internal fun MulticamGroupsDialog(vm: CameraController, project: Project, onDismiss: () -> Unit, onOpen: (String) -> Unit, onNew: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Группы мультикама", "Multicam groups")) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                items(project.multicamGroups, key = { it.id }) { group ->
                    val master = project.masterFor(group)
                    val shot = remember(group, master?.fromMs, master?.sourceEndMs) {
                        master?.let { group.montage.clips(fromMs = it.fromMs, untilMs = it.sourceEndMs) }
                            ?.firstOrNull { it.file != Multicam.GAP_FILE }
                    }
                    val file = shot?.let { vm.previewFile(it.file) ?: vm.offlineFile(it.file) }
                    val thumbnail by produceState<ImageBitmap?>(null, shot, file) {
                        value = if (shot != null && file != null) vm.timelineFrame(file, shot.fromMs, keep = true) else null
                    }
                    Row(Modifier.fillMaxWidth().clickable { onOpen(group.id) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(72.dp, 42.dp).clipToBounds()
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                            val image = thumbnail
                            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Icon(Icons.Filled.Videocam, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        val duration = master?.durationMs ?: 0L
                        Text(group.name.ifBlank { tr("Мультикам", "Multicam") } + " · " +
                            formatDuration((duration / 1_000L).toInt()), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(onNew) { Text(tr("Новая группа", "New group")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Закрыть", "Close")) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MulticamSetup(vm: CameraController, project: Project, addMedia: Boolean = false, groupId: String? = null,
                           addCutaways: Boolean = false, onAddSolid: (() -> Unit)? = null, onAddEnding: (() -> Unit)? = null, onDismiss: () -> Unit) {
    val group = project.group(groupId)
    val saved = remember(project.id, groupId) { vm.multicamPickerSelection(project, groupId) }
    val request = vm.multicamPickerRequest?.takeIf { it.projectId == project.id && groupId == null && !addMedia }
    val selected = remember(project.id, groupId, request) {
        mutableStateMapOf<String, Int>().apply {
            if (!addMedia) putAll(saved.cameras)
            var next = (values.maxOrNull() ?: 0) + 1
            if (!addMedia) for (name in request?.videos.orEmpty()) if (name !in this) put(name, next++)
        }
    }
    val videos = if (addMedia) vm.projectPickerFiles else vm.multicamVideoFiles
    val audioFiles = vm.projectAudioFiles
    val audio = remember(audioFiles) { audioFiles.map { it.name } }
    val available = remember(videos) { videos.associateBy { it.name } }
    val configuredCutaways = remember(project.id, groupId) {
        mutableStateMapOf<String, Boolean>().apply {
            group?.montage?.takes.orEmpty().filter { it.cutaway }.forEach { put(it.file, true) }
        }
    }
    val defaultName = tr("Мультикам", "Multicam") + " " +
        ((1..project.multicamGroups.size + 1).first { n -> project.multicamGroups.none { it.name.endsWith(" $n") } })
    var nameDraft by remember(project.id, groupId) { mutableStateOf(group?.name?.takeIf { it.isNotBlank() } ?: defaultName) }
    var affectedShots by remember { mutableStateOf(emptyList<Multicam.Shot>()) }
    var syncAfterConfirm by remember { mutableStateOf(false) }
    var query by remember(project.id) { mutableStateOf("") }
    var reference by remember(project.id, groupId, request) {
        mutableStateOf(request?.audio?.takeIf { it in audio } ?: saved.reference ?: selected.keys.sorted().firstOrNull())
    }
    var choosingReference by remember { mutableStateOf(false) }
    var referencePreview by remember { mutableStateOf<String?>(null) }
    var choosingAngle by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var applying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val usedAngles = selected.entries.filter { it.key !in configuredCutaways }.map { it.value }.toSet()
    val nextAngle = generateSequence(1) { it + 1 }.first { it !in usedAngles }
    val angleOptions = (usedAngles + nextAngle).sorted()
    val referenceOptions = selected.keys.filter { it !in configuredCutaways }.sorted() +
        audio.filter { it !in selected } + listOfNotNull(saved.reference?.takeIf { it !in saved.cameras && it !in audio })
    val master = reference?.takeIf { it in referenceOptions }
    val chosen = selected.keys.toSet()
    val existingAngles = remember(group?.montage?.takes, addCutaways) {
        if (addCutaways) group?.montage?.takes.orEmpty().filterNot { it.cutaway }.map { it.file }.toSet() else emptySet()
    }
    val visibleChosen = chosen - existingAngles
    var focused by remember { mutableStateOf<String?>(null) }
    val orderedChosen = remember { visibleChosen }
    val missing = remember(orderedChosen, available) { orderedChosen.filter { it !in available }.sorted() }
    val results = remember(videos, missing, query, orderedChosen, existingAngles) {
        val terms = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        (missing + videos.map { it.name }).filter { name -> name !in existingAngles && terms.all { name.contains(it, ignoreCase = true) } }
            .sortedBy { it !in orderedChosen }
    }
    val firstUnselected = remember(results, orderedChosen) { results.firstOrNull { it !in orderedChosen } }
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val listHeight = (LocalConfiguration.current.screenHeightDp - 300).coerceIn(120, 288).dp
    val firstPage = remember { results.take(6).mapNotNull { available[it] } }
    var readyTiles by remember { mutableStateOf(firstPage.all { it.kind == MediaKind.AUDIO || vm.cachedTileImage(it) != null }) }
    LaunchedEffect(firstPage) {
        if (!readyTiles) {
            coroutineScope { firstPage.filter { it.kind != MediaKind.AUDIO }.map { async { vm.tileImage(it) } }.awaitAll() }
            readyTiles = true
        }
    }
    LaunchedEffect(query) { focused = null }
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.map { it.key }.toSet() }.collect { visible ->
            if (visible.isNotEmpty() && focused?.let { it !in visible } == true) focused = null
        }
    }
    var loadMissingTiles by remember(listState) { mutableStateOf(false) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collectLatest { scrolling ->
            loadMissingTiles = false
            if (!scrolling) {
                delay(100)
                loadMissingTiles = true
            }
        }
    }
    fun close() {
        if (!addMedia) vm.closeMulticamPicker(project)
        onDismiss()
    }
    fun toggle(name: String, checked: Boolean) {
        if (applying) return
        if (checked) {
            selected[name] = nextAngle
            if (addCutaways) configuredCutaways[name] = true
            else if (reference == null) reference = name
        } else {
            selected.remove(name)
            configuredCutaways.remove(name)
            if (reference == name) reference = null
        }
    }
    fun synchronise(reset: Boolean) {
        val currentMaster = master ?: return
        vm.buildMulticam(project, selected.toMap(), currentMaster, reset = reset, groupId = groupId,
            name = nameDraft, cutaways = configuredCutaways.keys.toSet())
        close()
    }
    fun applyComposition(checkImpact: Boolean, sync: Boolean = false) {
        if (applying) return
        if (groupId != null && checkImpact) {
            if (master != group?.montage?.referenceFile) {
                confirmReset = true
                return
            }
            val impact = vm.multicamCompositionImpact(project, groupId, selected.toMap(), configuredCutaways.keys.toSet())
            if (impact.isNotEmpty()) {
                affectedShots = impact
                syncAfterConfirm = sync
                return
            }
        }
        if (groupId == null || sync || master != group?.montage?.referenceFile) synchronise(false)
        else {
            val name = nameDraft
            val cameras = selected.toMap()
            val cutaways = configuredCutaways.keys.toSet()
            focused = null
            applying = true
            scope.launch {
                try {
                    if (vm.applyMulticamMembers(groupId, name, cameras, cutaways)) close()
                    else vm.message = tr("Проект изменился во время синхронизации", "The project changed during synchronisation")
                } finally {
                    applying = false
                }
            }
        }
    }
    val ready = !applying && master != null && selected.isNotEmpty() && missing.isEmpty() && vm.multicamProgress == null
    val canApply = !applying && group != null && master != null && vm.multicamProgress == null &&
        (master == group.montage.referenceFile || ready)
    PickerSheet(onDismiss = { if (!applying) close() }) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 20.dp)) {
            Text(when {
                addCutaways -> tr("Добавить перебивки", "Add cutaways")
                addMedia -> tr("Добавить файлы", "Add files")
                else -> tr("Мультикам", "Multicam")
            }, style = MaterialTheme.typography.titleLarge)
            if (onAddSolid != null) TextButton(onAddSolid) { Text(tr("Однотонный клип", "Solid clip")) }
            if (onAddEnding != null) TextButton(onAddEnding) { Text(tr("Финал", "Ending")) }
            if (!addMedia && !addCutaways) Text(tr("Выбери записи и назначь один номер файлам с одной камеры.",
                "Select recordings and give files from the same camera the same angle."),
                style = MaterialTheme.typography.bodySmall)
            if (!addMedia && !addCutaways) OutlinedTextField(
                nameDraft, { nameDraft = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text(tr("Название группы", "Group name")) }, singleLine = true,
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; choosingAngle = null },
                label = { Text(tr("Поиск по названию", "Search by name")) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).onFocusChanged {
                    if (it.isFocused) focused = null
                },
            )
            Text(tr("%s шт.", "%s items").format(visibleChosen.size), style = MaterialTheme.typography.labelMedium)
            if (results.isEmpty()) Text(tr("Ничего не найдено", "No results"), style = MaterialTheme.typography.bodySmall)
            Column(Modifier.fillMaxWidth().height(listHeight)) {
            if (!readyTiles) LinearProgressIndicator(Modifier.fillMaxWidth())
            else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f), state = listState) {
                items(results, key = { it }) { name ->
                    if (name == results.firstOrNull() && name in orderedChosen) {
                        Text(tr("Выбранные", "Selected"),
                            style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(vertical = 5.dp))
                    }
                    if (name == firstUnselected && results.firstOrNull() in orderedChosen) {
                        HorizontalDivider(Modifier.padding(vertical = 5.dp))
                    }
                    val file = available[name]
                    val angle = selected[name]
                    Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(angle != null, onCheckedChange = { toggle(name, it) })
                        Row(Modifier.weight(1f).clickable(enabled = !applying && file != null && file.kind != MediaKind.PHOTO) {
                            focusManager.clearFocus()
                            focused = if (focused == name) null else name
                        },
                            verticalAlignment = Alignment.CenterVertically) {
                            if (focused == name && file != null && file.kind == MediaKind.VIDEO) {
                                PickerPlayback(vm, file) { focused = null }
                            } else {
                                MulticamPickerThumbnail(vm, file, loadMissingTiles)
                                if (focused == name && file?.kind == MediaKind.AUDIO) {
                                    PickerPlayback(vm, file) { focused = null }
                                }
                            }
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium)
                                val details = if (file == null) tr("Часть записей недоступна", "Some recordings are unavailable")
                                else buildList {
                                    file.created?.let { add(it.toLocalDate().toString() + " " + it.toLocalTime().toString().take(5)) }
                                    file.durationSec?.takeIf { it > 0 }?.let { add(formatDuration(it)) }
                                    if (!addCutaways && name in configuredCutaways) add(tr("Перебивка", "Cutaway"))
                                }.joinToString(" · ")
                                if (details.isNotEmpty()) Text(details, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (!addMedia && !addCutaways && angle != null) Box {
                            TextButton({ choosingAngle = name }) {
                                Text(if (name in configuredCutaways) tr("Перебивка", "Cutaway") else cameraLabel(angle))
                            }
                            if (choosingAngle == name) DropdownMenu(expanded = true, onDismissRequest = { choosingAngle = null }) {
                                angleOptions.forEach { number ->
                                    DropdownMenuItem(text = { Text(cameraLabel(number)) }, onClick = {
                                        selected[name] = number
                                        configuredCutaways.remove(name)
                                        choosingAngle = null
                                    })
                                }
                                if (name != reference) DropdownMenuItem(
                                    text = { Text(tr("Перебивка", "Cutaway")) }, onClick = {
                                        configuredCutaways[name] = true
                                        choosingAngle = null
                                    },
                                )
                            }
                        }
                    }
                }
            }
            }
            }
            HorizontalDivider()
            if (applying) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (addMedia) FilledTonalButton({
                vm.addToProject(project, videos.filter { it.name in selected })
                close()
            }, enabled = selected.isNotEmpty()) { Text(tr("В проект", "Add to project")) }
            else if (addCutaways) {
                FilledTonalButton({ applyComposition(true) }, enabled = canApply) { Text(tr("Применить", "Apply")) }
            } else {
            Box {
                TextButton({ focused = null; choosingReference = true }, enabled = !applying && referenceOptions.isNotEmpty()) {
                    Text(tr("Основной звук", "Reference sound") + " · " + master.orEmpty(),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (choosingReference) DropdownMenu(expanded = true, onDismissRequest = {
                    referencePreview = null
                    choosingReference = false
                }) {
                    val playingFile = audioFiles.firstOrNull { it.name == referencePreview }
                    if (playingFile != null) PickerPlayback(vm, playingFile) { referencePreview = null }
                    referenceOptions.forEach { name ->
                        val canPreview = name in audio
                        DropdownMenuItem(
                            text = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingIcon = if (canPreview) ({
                                val playing = name == referencePreview
                                IconButton({ referencePreview = if (playing) null else name }) {
                                    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        if (playing) tr("Пауза", "Pause") else tr("Воспроизвести", "Play"))
                                }
                            }) else null,
                            onClick = {
                                referencePreview = null
                                reference = name
                                choosingReference = false
                            },
                        )
                    }
                }
            }
            Row {
                if (group != null) FilledTonalButton({ applyComposition(true) }, enabled = canApply) {
                    Text(tr("Применить", "Apply"))
                }
                TextButton({ applyComposition(checkImpact = true, sync = true) }, enabled = ready) {
                    Text(tr("Синхронизировать", "Synchronise"))
                }
            }
            if (group != null) TextButton({ confirmReset = true }, enabled = ready) {
                Text(tr("Синхронизировать со сбросом", "Reset and synchronise"))
            }
            }
        }
    }
    if (affectedShots.isNotEmpty()) AlertDialog(
        onDismissRequest = { affectedShots = emptyList() },
        title = { Text(tr("Изменить состав группы?", "Change group members?")) },
        text = {
            val masterClip = group?.let(project::masterFor)
            val from = masterClip?.fromMs ?: 0L
            val ranges = affectedShots.take(6).joinToString(" · ") { shot ->
                val start = formatDuration(((shot.start - from).coerceAtLeast(0L) / 1_000L).toInt())
                val end = formatDuration(((shot.end - from).coerceAtLeast(0L) / 1_000L).toInt())
                "$start–$end"
            }
            Text(tr("Планы, которые потеряют ракурс: %s", "Shots losing their angle: %s").format(affectedShots.size) +
                "\n" + ranges + if (affectedShots.size > 6) " …" else "")
        },
        confirmButton = { TextButton({
            affectedShots = emptyList()
            applyComposition(checkImpact = false, sync = syncAfterConfirm)
        }) { Text(tr("Применить", "Apply")) } },
        dismissButton = { TextButton({ affectedShots = emptyList() }) { Text(tr("Отмена", "Cancel")) } },
    )
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(tr("Сбросить синхронизацию?", "Reset multicam sync?")) },
            text = { Text(tr(
                "Ракурсы пересчитаются заново. Раскладка мультикама, его склейки и отметки перебивок будут сброшены. Действие можно отменить в истории.",
                "Angles will be analysed again. Multicam placements, cuts and cutaway choices will reset. You can undo this in History.",
            )) },
            confirmButton = {
                TextButton({ confirmReset = false; synchronise(reset = true) }, enabled = ready) {
                    Text(tr("Синхронизировать со сбросом", "Reset and synchronise"))
                }
            },
            dismissButton = { TextButton({ confirmReset = false }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PickerSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setGravity(android.view.Gravity.BOTTOM) }
        var drag by remember { mutableStateOf(0f) }
        Surface(Modifier.fillMaxWidth().offset { IntOffset(0, drag.roundToInt()) },
            shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column {
                Box(Modifier.fillMaxWidth().height(36.dp).pointerInput(onDismiss) {
                    detectVerticalDragGestures(
                        onDragEnd = { if (drag > 64.dp.toPx()) onDismiss(); drag = 0f },
                        onDragCancel = { drag = 0f },
                    ) { change, delta ->
                        change.consume()
                        drag = (drag + delta).coerceAtLeast(0f)
                    }
                }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(36.dp, 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant,
                        androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
                }
                content()
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun PickerPlayback(vm: CameraController, file: CameraFile, range: LongRange? = null,
                            onFinished: (() -> Unit)? = null, onFocusLost: () -> Unit) {
    val view = LocalView.current
    val lost by rememberUpdatedState(onFocusLost)
    val finished by rememberUpdatedState(onFinished)
    val sources = remember(file, vm.conn, range) { vm.pickerPlaybackSources(file, includeSample = range == null) }
    var attempt by remember(sources) { mutableStateOf(0) }
    var sample by remember(sources) { mutableStateOf<String?>(null) }
    val canMakeSample = range == null && file.isOnPhone && file.kind == MediaKind.VIDEO
    val uri = sources.getOrNull(attempt) ?: sample?.takeIf { attempt == sources.size }
    val currentAttempt = attempt
    val next: () -> Unit = { if (attempt == currentAttempt) attempt++ }
    val failed = attempt > sources.size || attempt == sources.size && !canMakeSample
    LaunchedEffect(failed) { if (failed) finished?.invoke() }
    LaunchedEffect(attempt, sources) {
        if (attempt == sources.size && canMakeSample && sample == null) {
            val prepared = vm.preparePickerSample(file)
            if (prepared == null || prepared in sources) attempt++ else sample = prepared
        }
    }
    DisposableEffect(view) {
        val observer = view.viewTreeObserver
        val focusListener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (!hasFocus) lost()
        }
        observer.addOnWindowFocusChangeListener(focusListener)
        onDispose {
            if (observer.isAlive) observer.removeOnWindowFocusChangeListener(focusListener)
        }
    }
    if (file.kind == MediaKind.VIDEO) {
        Box(Modifier.size(82.dp, 46.dp), contentAlignment = Alignment.Center) {
            if (uri == null) {
                MulticamPickerThumbnail(vm, file, loadMissingTiles = true)
                if (failed) Icon(Icons.Filled.Warning, tr("Предпросмотр недоступен", "Preview unavailable"),
                    Modifier.size(19.dp), tint = MaterialTheme.colorScheme.error)
                else CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
            } else PickerPlayer(vm, file, uri, range, onNext = next, onFinished = { finished?.invoke() })
        }
    } else if (uri != null) PickerPlayer(vm, file, uri, range, onNext = next, onFinished = { finished?.invoke() })
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun PickerPlayer(vm: CameraController, file: CameraFile, uri: String, range: LongRange?,
                         onNext: () -> Unit, onFinished: () -> Unit) {
    val context = LocalContext.current
    val next by rememberUpdatedState(onNext)
    val finished by rememberUpdatedState(onFinished)
    var firstFrame by remember(uri) { mutableStateOf(false) }
    val player = remember(uri, vm.conn) {
        val upstream = vm.previewSource()
        val data = if (upstream == null) DefaultDataSource.Factory(context) else DefaultDataSource.Factory(context, upstream)
        val renderers = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        ExoPlayer.Builder(context, renderers).setMediaSourceFactory(DefaultMediaSourceFactory(data)).build()
    }
    KeepScreenAwake(player)
    DisposableEffect(player, uri, range) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { firstFrame = true }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    if (range != null) player.pause()
                    finished()
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                vm.log("предпросмотр выбора ${file.name}: ${error.errorCodeName} ${error.cause?.message.orEmpty()}")
                next()
            }
        }
        player.addListener(listener)
        val item = MediaItem.Builder().setUri(uri)
        if (range != null) item.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(range.first).setEndPositionMs(range.last + 1L).build())
        player.setMediaItem(item.build())
        player.prepare()
        player.playWhenReady = true
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, firstFrame) {
        if (file.kind == MediaKind.VIDEO && !firstFrame) {
            delay(7_000L)
            vm.log("предпросмотр выбора ${file.name}: нет первого кадра")
            next()
        }
    }
    if (file.kind == MediaKind.VIDEO) {
        AndroidView(
            factory = {
                (android.view.LayoutInflater.from(it).inflate(app.goultra.transfer.R.layout.picker_video_preview, null) as PlayerView)
                    .apply { isClickable = false; isFocusable = false }
            },
            update = { it.player = player },
            onRelease = { it.player = null },
            modifier = Modifier.size(82.dp, 46.dp),
        )
        if (!firstFrame) {
            MulticamPickerThumbnail(vm, file, loadMissingTiles = true)
            CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
        }
    }
}

@Composable
internal fun MulticamPickerThumbnail(vm: CameraController, file: CameraFile?, loadMissingTiles: Boolean) {
    val look = file?.let { vm.lookKeys[it.name] }
    val thumb by produceState(file?.let(vm::cachedTileImage), file, look, vm.conn, loadMissingTiles) {
        if (file != null && file.kind != MediaKind.AUDIO) {
            val cached = vm.cachedTileImage(file)
            if (cached != null) value = cached
            else if (loadMissingTiles) value = vm.tileImage(file)
        }
    }
    Box(Modifier.size(82.dp, 46.dp).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center) {
        val frame = thumb
        if (frame != null) Image(frame, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Filled.Videocam, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun MulticamProgress(progress: CameraController.MulticamProgress) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(tr("Синхронизация ракурсов · %s/%s", "Synchronising angles · %s/%s")
            .format(progress.done, progress.total), style = MaterialTheme.typography.bodySmall)
        if (progress.done == progress.total) LinearProgressIndicator(Modifier.fillMaxWidth())
        else LinearProgressIndicator({ progress.done.toFloat() / progress.total }, Modifier.fillMaxWidth())
    }
}

@Composable
internal fun MulticamControls(
    vm: CameraController,
    group: Multicam,
    master: ProjectAudioClip,
    clock: Long,
    playing: Boolean,
    expanded: Boolean,
    audition: String?,
    selectedShotAt: Long?,
    onShotSelected: (Long) -> Unit,
    onHighlight: (MulticamHighlight?) -> Unit,
    onResult: () -> Unit,
    onSeek: (Long) -> Unit,
    onExpand: () -> Unit,
    onCrop: (() -> Unit)?,
    onLayout: (() -> Unit)?,
    movingCut: Boolean,
    onMovingCut: (Boolean) -> Unit,
) {
    val shots = remember(group, master.fromMs, master.sourceEndMs) {
        group.shots(master.fromMs, master.sourceEndMs)
    }
    val at = master.sourceAt(clock).coerceAtMost(master.sourceEndMs - 1L)
    val selectedTime = selectedShotAt?.takeIf(master::contains)?.let(master::sourceAt)
    val selectedShot = shots.firstOrNull { selectedTime != null && selectedTime in it.start until it.end }
    val cursorShot = shots.firstOrNull { at in it.start until it.end }
    val shot = selectedShot ?: cursorShot
    val alternate = shot?.let { group.anglesFor(it.start, it.end).filterNot { angle -> angle == it.camera } }.orEmpty()
    val canSplit = cursorShot?.let { it.file != Multicam.GAP_FILE && at - it.start >= 100L && it.end - at >= 100L } == true
    val pairs = remember(group, shots) { shots.zipWithNext().filter { (left, right) -> group.isCutBoundary(left, right) } }
    val neighbours = remember(group, shots, shot, master.fromMs, master.sourceEndMs, vm.seenProject?.clips) {
        if (shot == null) emptyList() else shots.zipWithNext().filter { (left, right) ->
            (left == shot || right == shot) && vm.canJoinMulticamShots(left, right) &&
                group.joinShots(left, right, master.fromMs, master.sourceEndMs) != null
        }
    }
    var boundary by remember { mutableStateOf<Long?>(null) }
    var movedSelection by remember { mutableStateOf<Long?>(null) }
    var angles by remember { mutableStateOf(false) }
    var joins by remember { mutableStateOf(false) }
    val pair = pairs.firstOrNull { it.second.start == boundary }
    fun edgeOf(current: Multicam.Shot): Long? =
        pairs.asSequence().filter { it.first == current || it.second == current }.map { it.second.start }
            .minByOrNull { abs(it - (selectedTime ?: at)) }
    LaunchedEffect(selectedShotAt) {
        if (movingCut && selectedShotAt != movedSelection) boundary = selectedShot?.let(::edgeOf)
        movedSelection = null
    }
    val highlight = if (expanded) shot?.let {
        MulticamHighlight(master.projectAt(it.start), master.projectAt(it.end), pair?.second?.start?.let(master::projectAt))
    } else null
    LaunchedEffect(highlight) { onHighlight(highlight) }
    fun move(to: Long) {
        val (left, right) = pair ?: return
        if (group.roll(left, right, to) == null) return
        vm.editMulticam { it.roll(left, right, to) }
        boundary = to
        val selected = if (shot == left) left.start + (to - left.start) / 2 else to + (right.end - to) / 2
        val projectTime = master.projectAt(selected)
        if (projectTime != selectedShotAt) movedSelection = projectTime
        onShotSelected(projectTime)
        onSeek(master.projectAt(to))
    }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        MulticamToolButton({
            onExpand()
            boundary = null
            onMovingCut(false)
            if (!expanded && !master.contains(clock)) onSeek(master.startMs)
        }) {
            Text(tr("Готово", "Done"))
        }
        if (expanded) {
            if (onCrop != null) IconButton(onCrop, Modifier.size(40.dp), enabled = !playing) {
                Icon(Icons.Filled.Crop, tr("Кроп", "Crop"), Modifier.size(19.dp))
            }
            if (onLayout != null) IconButton(onLayout, Modifier.size(40.dp), enabled = !playing) {
                Icon(Icons.Filled.ViewColumn, tr("Править раскладку", "Edit layout"), Modifier.size(19.dp))
            }
            if (audition != null) MulticamToolButton(onResult) { Text(tr("К результату", "Back to result")) }
            MulticamToolButton(onClick = {
                val current = cursorShot ?: return@MulticamToolButton
                vm.editMulticam(Phrase("Разрезан план", "Split shot")) { it.splitShot(current, at) }
                onMovingCut(false)
                boundary = null
                onShotSelected(master.projectAt(at))
                onSeek(master.projectAt(at))
                onResult()
            }, enabled = !playing && canSplit) { Text(tr("Разрезать", "Split")) }
            Box {
                MulticamToolButton({ angles = true }, enabled = !playing && alternate.isNotEmpty()) {
                    Text(tr("Ракурс", "Angle"))
                }
                DropdownMenu(expanded = angles, onDismissRequest = { angles = false }) {
                    alternate.forEach { camera ->
                        DropdownMenuItem(text = { Text(cameraLabel(camera)) }, onClick = {
                            shot?.let { current -> vm.editMulticam { it.replaceShot(current.start, current.end, camera) } }
                            onResult()
                            angles = false
                        })
                    }
                }
            }
            fun join(left: Multicam.Shot, right: Multicam.Shot) {
                if (!vm.canJoinMulticamShots(left, right)) return
                vm.editMulticam(Phrase("Соединены планы", "Joined shots")) {
                    it.joinShots(left, right, master.fromMs, master.sourceEndMs)
                }
                onMovingCut(false)
                boundary = null
                onShotSelected(master.projectAt(right.start))
                onResult()
            }
            Box {
                MulticamToolButton({
                    if (neighbours.size == 1) neighbours.single().let { join(it.first, it.second) }
                    else joins = true
                }, enabled = !playing && neighbours.isNotEmpty()) { Text(tr("Соединить", "Join")) }
                DropdownMenu(joins, { joins = false }) {
                    neighbours.forEach { (left, right) ->
                        val label = if (left == shot) tr("С последующим", "With next shot") else tr("С предыдущим", "With previous shot")
                        DropdownMenuItem(text = { Text(label) }, onClick = { joins = false; join(left, right) })
                    }
                }
            }
            MulticamToolButton(onClick = {
                onMovingCut(!movingCut)
                boundary = if (!movingCut) shot?.let(::edgeOf) else null
                boundary?.let {
                    onSeek(master.projectAt(it))
                    onResult()
                }
            }, enabled = movingCut || !playing && shot?.let(::edgeOf) != null && master.contains(clock)) {
                Text(tr("Сдвиг склейки", "Move cut"))
            }

        }
        if (expanded && pair != null && !playing) {
            val fps = vm.projectFile(pair.second.file)?.fps?.takeIf { it > 0 } ?: 30
            val step = (1000.0 / fps).roundToLong()
            val current = pair.second.start
            val projectTime = master.projectAt(current)
            Text(formatDuration((projectTime / 1000L).toInt()) + "." +
                (projectTime % 1000L).toString().padStart(3, '0'), style = MaterialTheme.typography.labelMedium)
            MulticamToolButton({ move(current - step) }, enabled = group.roll(pair.first, pair.second, current - step) != null) { Text("−1") }
            MulticamToolButton({ move(current + step) }, enabled = group.roll(pair.first, pair.second, current + step) != null) { Text("+1") }
            MulticamToolButton({ move(at) }, enabled = at != current && group.roll(pair.first, pair.second, at) != null) {
                Text(tr("К курсору", "To playhead"))
            }
        }
    }
}

@Composable
private fun MulticamToolButton(onClick: () -> Unit, enabled: Boolean = true, content: @Composable () -> Unit) {
    TextButton(onClick, Modifier.height(40.dp), enabled = enabled,
        contentPadding = PaddingValues(horizontal = 7.dp)) { content() }
}

private fun syncSeconds(at: Long): String =
    String.format(Locale.ROOT, "%.3f", at / 1000.0).trimEnd('0').trimEnd('.')

private enum class ReviewAction { Sections, Whole, AtPlayhead, Cutaway }

@Composable
private fun multicamDurationSummary(placedMs: Long, fullMs: Long): String =
    tr("В монтаж попадёт %s из %s", "Will use %s of %s")
        .format(formatDuration((placedMs / 1000).toInt()), formatDuration((fullMs / 1000).toInt()))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MulticamReviewActions(vm: CameraController, group: Multicam, master: ProjectAudioClip,
                                  take: MulticamTake, clock: () -> Long, onClose: () -> Unit) {
    var manualStart by remember(take.id) { mutableStateOf(0L) }
    var confirm by remember(take.id) { mutableStateOf<ReviewAction?>(null) }
    var affected by remember(take.id) { mutableStateOf<List<Multicam.Shot>>(emptyList()) }
    val confirmed = remember(take) { take.confirmedSpans() }
    val conflicts = remember(take) {
        take.proposedSpans.any { span -> take.proposedSpans.any { it != span && it.overlaps(span) } }
    }
    val coveredMs = remember(confirmed) { confirmed.sumOf { it.toMs - it.fromMs } }
    fun save(action: ReviewAction) {
        when (action) {
            ReviewAction.Sections -> vm.resolveMulticamAlignment(take.id, keepWhole = false, spans = confirmed)
            ReviewAction.Whole -> vm.resolveMulticamAlignment(take.id, keepWhole = true)
            ReviewAction.AtPlayhead -> vm.placeMulticamTake(take.id, manualStart)
            ReviewAction.Cutaway -> vm.useMulticamCutaway(take.id)
        }
        onClose()
    }
    fun prepare(action: ReviewAction) {
        val next = when (action) {
            ReviewAction.Sections -> group.acceptPartialAlignment(take.id, confirmed)
            ReviewAction.Whole -> group.keepWholeTake(take.id)
            ReviewAction.AtPlayhead -> group.alignWholeTake(take.id, manualStart)
            ReviewAction.Cutaway -> group.keepCutaway(take.id)
        } ?: return
        val lost = group.lostCoverage(next, master.fromMs, master.sourceEndMs)
        if (lost.isEmpty()) save(action) else {
            affected = lost
            confirm = action
        }
    }
    take.driftMs?.let { drift -> Text(tr("Замечен дрейф звука (%s мс). Проверьте синхрон в начале и в конце.",
        "Audio drift detected (%s ms). Check sync at the start and end.").format(drift)) }
    if (conflicts && confirmed.isEmpty()) Text(tr("Проверьте позицию",
        "Check placement"),
        Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium)
    else if (confirmed.isNotEmpty()) Text(multicamDurationSummary(coveredMs, take.lengthMs),
        Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium)
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (confirmed.isNotEmpty()) TextButton({
            prepare(ReviewAction.Sections)
        }) {
            Text(tr("Добавить части", "Add sections") + " (${confirmed.size})")
        }
        if (take.startMs != null) TextButton({ prepare(ReviewAction.Whole) }) {
            Text(tr("Оставить целым файлом", "Keep the full file"))
        }
        TextButton({
            manualStart = master.sourceAt(clock()).coerceIn(master.fromMs, master.sourceEndMs - 1)
            prepare(ReviewAction.AtPlayhead)
        }) {
            Text(tr("Начало ракурса сюда", "Set angle start here"))
        }
        if (take.lengthMs >= 500L && take.file != group.referenceFile) TextButton({ prepare(ReviewAction.Cutaway) }) {
            Text(tr("Использовать как перебивку", "Use as cutaway"))
        }
    }
    confirm?.let { action ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(tr("Планы без прежнего ракурса (%s)", "Shots losing their angle (%s)").format(affected.size)) },
            text = {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    Text(affected.joinToString(" · ") {
                        "${syncSeconds(master.projectAt(it.start))}–${syncSeconds(master.projectAt(it.end))} s"
                    }, maxLines = 1)
                }
            },
            confirmButton = { TextButton({ save(action) }) { Text(tr("Применить", "Apply")) } },
            dismissButton = { TextButton({ confirm = null }) { Text(tr("Не сейчас", "Not now")) } },
        )
    }
}

@Composable
internal fun MulticamRows(
    vm: CameraController,
    group: Multicam,
    master: ProjectAudioClip,
    audition: String?,
    geometry: () -> TimelineGeometry,
    scroll: () -> Float,
    clock: () -> Long,
    onInspect: (MulticamTake, Long?) -> Unit,
    onResult: () -> Unit,
    onSeekResult: (Long) -> Unit,
    onDraggingChange: (Boolean) -> Unit,
    onCutawayLibrary: () -> Unit,
    onEditCutaway: (MulticamCutaway, Long) -> Unit,
    rowScale: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.error)
    val bg = MaterialTheme.colorScheme.surfaceVariant
    val line = MaterialTheme.colorScheme.onSurface
    val reviewColor = MaterialTheme.colorScheme.onTertiaryContainer
    val cutawayText = MaterialTheme.typography.labelSmall.copy(color = line)
    val labels = rememberTextMeasurer()
    val shown by rememberUpdatedState(audition)
    val inspect by rememberUpdatedState(onInspect)
    val layout by rememberUpdatedState(geometry)
    val scrollNow by rememberUpdatedState(scroll)
    val result by rememberUpdatedState(onResult)
    val seekResult by rememberUpdatedState(onSeekResult)
    val draggingChange by rememberUpdatedState(onDraggingChange)
    val editCutaway by rememberUpdatedState(onEditCutaway)
    var reviewId by remember(group.referenceFile) { mutableStateOf<String?>(null) }
    val selectedReview = group.takes.firstOrNull { it.id == reviewId && !it.cutaway && (it.needsReview || it.startMs == null) }
    val origin = master.startMs - master.fromMs
    val montageJoints = remember(group, master.fromMs, master.sourceEndMs) {
        group.copy(cutaways = emptyList()).shots(master.fromMs, master.sourceEndMs)
            .flatMap { listOf(it.start, it.end) }.distinct()
    }
    val files = remember(group.takes) { group.takes.filterNot { it.cutaway }.map { it.file }.distinct() }
    val peaks = remember(files, vm.musicVersion) { files.associateWith(vm::multicamPeaks) }

    Column(modifier) {
        val cameras = group.takes.filterNot { it.cutaway }.map { it.camera }.distinct().sorted()
        (listOf(null) + cameras).forEachIndexed { index, camera ->
            val color = if (camera == null) MaterialTheme.colorScheme.tertiary else colors[(index - 1) % colors.size]
            val takes = group.takes.filter { !it.cutaway && it.camera == camera }
            val inserts = if (camera == null) group.cutaways else emptyList()
            val placed = takes.filter { !it.needsReview && it.startMs != null }
            val pendingReviews = takes.filter { it.needsReview || it.startMs == null }
            val review = selectedReview?.takeIf { it.camera == camera }
            val previewParts = remember(review) { review?.confirmedSpans().orEmpty() }
            val audible = placed.firstOrNull { it.id == audition }
            val label = review?.file ?: audible?.file
            var pendingDrag by remember(camera, placed) { mutableStateOf<Pair<String, Long>?>(null) }
            var draggingCutaway by remember(camera, inserts) { mutableStateOf<Pair<MulticamCutaway, MulticamCutaway>?>(null) }
            fun toggle(take: MulticamTake) {
                if (reviewId == take.id) reviewId = null else {
                    reviewId = take.id
                    result()
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (camera == null) {
                    TextButton(onCutawayLibrary) {
                        Icon(Icons.Filled.Movie, null, Modifier.size(18.dp), tint = color)
                        Text(tr("Перебивки", "Cutaways"), Modifier.padding(start = 6.dp), color = color)
                    }
                } else {
                Text(cameraLabel(camera), style = MaterialTheme.typography.labelMedium)
                if (audible != null) Icon(Icons.AutoMirrored.Filled.VolumeUp, tr("Звук", "Sound"),
                    Modifier.padding(start = 4.dp).size(14.dp), tint = color)
                Text(label.orEmpty(), Modifier.weight(1f).padding(start = 6.dp),
                    style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (pendingReviews.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        pendingReviews.forEach { take ->
                            IconButton({ toggle(take) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Filled.Warning, "${tr("Проверьте позицию", "Check placement")} · ${take.file}",
                                    modifier = Modifier.size(if (review?.id == take.id) 21.dp else 17.dp), tint = reviewColor)
                            }
                        }
                    }
                }
                }
            }
            if (camera == null || placed.isNotEmpty() || pendingReviews.isNotEmpty()) Box(
                Modifier.fillMaxWidth().height(40.dp * rowScale).clipToBounds(),
            ) {
                Canvas(Modifier.matchParentSize().pointerInput(placed, pendingReviews, inserts, montageJoints, master, review?.id) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val g = layout()
                        val scrollX = scrollNow()
                        val at = g.msAt(down.position.x, scrollX)
                        if (!master.contains(at)) return@awaitEachGesture
                        val badge = pendingReviews.firstOrNull { item ->
                            placed.firstOrNull { it.file == item.file }?.startMs?.let { begin ->
                                val x = g.rawX(origin + maxOf(master.fromMs, begin), scrollX) + 7.dp.toPx()
                                abs(x - down.position.x) <= 11.dp.toPx() && down.position.y <= 16.dp.toPx()
                            } == true
                        }
                        val hits = placed.filter { it.available(at - origin) }
                        val take = hits.firstOrNull { it.id == shown } ?: hits.lastOrNull()
                        val nearestHandle = inserts.asSequence().flatMap { cut ->
                            val left = g.rawX(origin + cut.atMs, scrollX)
                            val right = g.rawX(origin + cut.endMs, scrollX)
                            val touch = minOf(18.dp.toPx(), (right - left) / 3)
                            sequenceOf(
                                Triple(cut, CutawayHandle.START, abs(down.position.x - left))
                                    .takeIf { cut.atMs >= master.fromMs && it.third <= touch },
                                Triple(cut, CutawayHandle.END, abs(down.position.x - right))
                                    .takeIf { cut.endMs <= master.sourceEndMs && it.third <= touch },
                            ).filterNotNull()
                        }.minByOrNull { it.third }
                        val insert = nearestHandle?.first ?: inserts.firstOrNull { at - origin in it.atMs until it.endMs }
                        if (badge == null && take == null && insert == null) return@awaitEachGesture
                        val handle = nearestHandle?.second ?: CutawayHandle.BODY.takeIf { insert != null }
                        val tap = if (nearestHandle != null) null else withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                                if (change.isConsumed || event.changes.count { it.pressed } > 1 ||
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
                        if (tap == true) {
                            if (badge != null) toggle(badge) else if (insert != null) {
                                reviewId = null
                                result()
                                seekResult(at)
                                editCutaway(insert, at)
                            } else if (take != null) {
                                reviewId = null
                                inspect(take, at)
                            }
                        }
                        if (tap != null || badge != null ||
                            (insert == null && (take == null || take.file == group.referenceFile))) return@awaitEachGesture
                        val cutDrag = if (insert != null && handle != null)
                            group.cutawayDrag(insert, handle, master.fromMs, master.sourceEndMs, montageJoints)
                        else null
                        if (insert != null && cutDrag == null) return@awaitEachGesture
                        val start = insert?.atMs ?: checkNotNull(take).previewStartMs
                        var offset = start
                        var dragging = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed || event.changes.count { it.pressed } > 1) break
                                if (!change.pressed) {
                                    if (dragging) {
                                        if (insert != null) {
                                            val changed = draggingCutaway?.second
                                            if (changed != null && vm.applyMulticamCutawayDrag(insert, changed)) {
                                                result()
                                                val at = if (handle == CutawayHandle.END) changed.endMs else changed.atMs
                                                seekResult((origin + at).coerceIn(master.startMs, master.endMs - 1))
                                            }
                                        } else if (take != null) {
                                            vm.placeMulticamTake(take.id, offset)
                                            inspect(take, null)
                                        }
                                    }
                                    change.consume()
                                    break
                                }
                                val dx = change.position.x - down.position.x
                                if (!dragging) {
                                    val dy = change.position.y - down.position.y
                                    val slop = if (nearestHandle != null) 3.dp.toPx() else 1f
                                    if (nearestHandle != null && abs(dy) > slop && abs(dy) > abs(dx)) break
                                    if (abs(dx) < slop) continue
                                }
                                if (!dragging) draggingChange(true)
                                dragging = true
                                change.consume()
                                val scale = g.pxPerMs.coerceAtLeast(0.0001f)
                                val delta = (dx / scale).roundToLong()
                                if (insert != null && cutDrag != null) {
                                    val snap = (8.dp.toPx() / scale).roundToLong().coerceIn(1L, 200L)
                                    draggingCutaway = insert to cutDrag.at(delta, snap)
                                } else if (take != null) {
                                    offset = (start + delta).coerceIn(master.fromMs + 1L - take.lengthMs, master.sourceEndMs - 1L)
                                    pendingDrag = take.id to offset
                                }
                            }
                        } finally {
                            pendingDrag = null
                            draggingCutaway = null
                            if (dragging) draggingChange(false)
                        }
                    }
                }) {
                    val g = layout()
                    val scrollX = scrollNow()
                    drawRect(bg)
                    for (take in placed) {
                        val start = origin + (pendingDrag?.takeIf { it.first == take.id }?.second ?: take.previewStartMs)
                        val x = g.rawX(maxOf(start, master.startMs), scrollX).coerceIn(0f, size.width)
                        val end = g.rawX(minOf(start + take.lengthMs, master.endMs), scrollX).coerceIn(0f, size.width)
                        if (end <= x) continue
                        val span = Size(end - x, size.height)
                        drawRect(color.copy(alpha = 0.22f), Offset(x, 0f), span)
                        if (shown == take.id || pendingDrag?.first == take.id) {
                            drawRect(color, Offset(x, 0f), span, style = Stroke(2.dp.toPx()))
                        }
                        val samples = peaks[take.file] ?: continue
                        val from = (g.rawMsAt(x, scrollX) - start).coerceIn(0L, take.lengthMs)
                        val to = (g.rawMsAt(end, scrollX) - start).coerceIn(from, take.lengthMs)
                        if (to <= from) continue
                        val count = ((end - x) / 3f).toInt().coerceAtLeast(1)
                        val wave = TrackAudio.window(samples, take.sourceFromMs + from, take.sourceFromMs + to, count)
                        for ((column, peak) in wave.withIndex()) {
                            val px = x + (column + 0.5f) * (end - x) / count
                            val middle = size.height / 2
                            val h = peak * middle
                            drawLine(color, Offset(px, middle - h), Offset(px, middle + h), 1.5f)
                        }
                    }
                    for (cut in inserts) {
                        val draft = draggingCutaway?.takeIf { it.first == cut }?.second ?: cut
                        val rawLeft = g.rawX(origin + draft.atMs, scrollX)
                        val rawRight = g.rawX(origin + draft.endMs, scrollX)
                        val left = g.rawX(origin + maxOf(master.fromMs, draft.atMs), scrollX).coerceIn(0f, size.width)
                        val right = g.rawX(origin + minOf(master.sourceEndMs, draft.endMs), scrollX).coerceIn(0f, size.width)
                        if (right <= left) continue
                        val bar = Size(right - left, size.height - 12.dp.toPx())
                        drawRect(color.copy(alpha = if (cut.manual || draggingCutaway?.first == cut) 0.64f else 0.37f),
                            Offset(left, 6.dp.toPx()), bar)
                        drawRect(color, Offset(left, 6.dp.toPx()), bar, style = Stroke(1.dp.toPx()))
                        val handleWidth = minOf(6.dp.toPx(), (right - left) / 3)
                        if (rawLeft >= left && handleWidth >= 1f)
                            drawRect(color, Offset(left, 6.dp.toPx()), Size(handleWidth, bar.height))
                        if (rawRight <= right && handleWidth >= 1f)
                            drawRect(color, Offset(right - handleWidth, 6.dp.toPx()), Size(handleWidth, bar.height))
                        val inset = 8.dp.toPx()
                        if (right - left >= 28.dp.toPx()) {
                            val label = labels.measure(cut.file.substringBeforeLast('.'), cutawayText,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                constraints = Constraints(maxWidth = (right - left - 2 * inset).toInt()))
                            drawText(label, topLeft = Offset(left + inset, (size.height - label.size.height) / 2f))
                        }
                    }
                    if (review != null) {
                        val dashed = Stroke(2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())))
                        for (span in previewParts) {
                            val from = maxOf(master.fromMs, span.timelineStart)
                            val until = minOf(master.sourceEndMs, span.timelineEnd)
                            val left = g.rawX(origin + from, scrollX).coerceIn(0f, size.width)
                            val right = g.rawX(origin + until, scrollX).coerceIn(0f, size.width)
                            if (right > left) drawRect(reviewColor, Offset(left, 2.dp.toPx()),
                                Size(right - left, size.height - 4.dp.toPx()), style = dashed)
                        }
                    }
                    for (item in pendingReviews) {
                        val begin = placed.firstOrNull { it.file == item.file }?.startMs ?: continue
                        val x = g.rawX(origin + maxOf(master.fromMs, begin), scrollX) + 7.dp.toPx()
                        if (x in 0f..size.width) drawCircle(reviewColor, 3.dp.toPx(), Offset(x, 7.dp.toPx()))
                    }
                    val x = g.rawX(clock(), scrollX)
                    if (x in 0f..size.width) drawLine(line, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                }
            }
            if (review != null) MulticamReviewActions(vm, group, master, review, clock) {
                reviewId = null
                onResult()
            }
        }
    }
}
