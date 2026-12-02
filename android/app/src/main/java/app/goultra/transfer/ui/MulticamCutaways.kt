package app.goultra.transfer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.goultra.transfer.camera.MulticamCutaway
import app.goultra.transfer.camera.MulticamGroup
import app.goultra.transfer.camera.MulticamTake
import app.goultra.transfer.camera.CameraFile
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun MulticamCutawaySheet(
    vm: CameraController,
    group: MulticamGroup,
    atMs: Long,
    canPlace: Boolean,
    editing: MulticamCutaway?,
    onAdd: () -> Unit,
    onClose: () -> Unit,
) {
    val sources = remember(group.montage.takes) {
        group.montage.takes.filter { it.cutaway }.distinctBy { it.file }.sortedBy { it.file.lowercase() }
    }
    var fileName by remember(editing) { mutableStateOf(editing?.file) }
    var query by remember { mutableStateOf("") }
    val matching = remember(sources, query) {
        val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        sources.filter { take -> words.all { take.file.contains(it, ignoreCase = true) } }
    }
    val take = sources.firstOrNull { it.file == fileName }
    PickerSheet(onDismiss = onClose) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (editing != null) tr("Правка перебивки", "Edit cutaway") else tr("Библиотека перебивок", "Cutaway library"),
                    Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (editing == null && take != null) TextButton({ fileName = null }) { Text(tr("Назад", "Back")) }
                else if (editing == null) TextButton(onAdd) { Text(tr("Добавить файлы", "Add files")) }
            }
            if (take != null) {
                CutawaySource(vm, group.id, take, atMs, canPlace, editing, onClose)
            } else if (sources.isEmpty()) {
                Text(tr("Добавьте видео для перебивок.", "Add videos for cutaways."))
            } else {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                    label = { Text(tr("Поиск по названию", "Search by name")) }, singleLine = true)
                if (matching.isEmpty()) Text(tr("Ничего не найдено", "No results"), Modifier.padding(vertical = 12.dp))
                LazyColumn(Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.53f).dp)) {
                    items(matching, key = { it.id }) { source ->
                        Row(Modifier.fillMaxWidth().clickable { fileName = source.file }.padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            val file = vm.previewFile(source.file) ?: vm.offlineFile(source.file)
                            MulticamPickerThumbnail(vm, file, loadMissingTiles = true)
                            Column(Modifier.weight(1f)) {
                                Text(source.file, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (source.lengthMs > 0) Text(cutawayTime(source.lengthMs), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun CutawaySource(vm: CameraController, groupId: String, take: MulticamTake, atMs: Long,
                          canPlace: Boolean, editing: MulticamCutaway?, onClose: () -> Unit) {
    val start = take.sourceFromMs
    val end = start + take.lengthMs
    var range by remember(take.id, editing) {
        mutableStateOf(editing?.let { it.fromMs until (it.fromMs + it.lengthMs) } ?: (start until minOf(start + 3_000L, end)))
    }
    var preview by remember(take.id) { mutableStateOf<LongRange?>(null) }
    var frameAt by remember(take.id, editing) { mutableStateOf(range.first) }
    var viewport by remember(take.id, start, end) { mutableStateOf(CutawayViewport.full(start, end)) }
    var confirmDelete by remember(editing) { mutableStateOf(false) }
    var menu by remember(take.id) { mutableStateOf(false) }
    var confirmSync by remember(take.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var scan by remember(take.id) { mutableStateOf<Job?>(null) }
    var progress by remember(take.id) { mutableStateOf(0f) }
    var notice by remember(take.id) { mutableStateOf<Phrase?>(null) }
    val file = vm.previewFile(take.file)
    val duration = range.last - range.first + 1L
    val valid = duration >= 100L && range.first >= start && range.last < end
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val playing = preview
        if (playing != null && file != null) PickerPlayback(vm, file, playing) { preview = null }
        else CutawayStill(vm, file ?: vm.offlineFile(take.file), frameAt)
        Text(take.file, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        IconButton({ preview = if (preview == null) range else null }, enabled = file != null && valid && scan == null) {
            Icon(if (preview == null) Icons.Filled.PlayArrow else Icons.Filled.Stop,
                if (preview == null) tr("Воспроизвести", "Play") else tr("Стоп", "Stop"))
        }
        if (editing == null) Box {
            IconButton({ menu = true; preview = null }) { Icon(Icons.Filled.MoreVert, tr("Ещё", "More")) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(tr("Вернуть в синхронизацию", "Return to sync")) }, onClick = {
                    menu = false
                    confirmSync = true
                })
            }
        }
    }
    if (end > start) {
        val low = range.first.coerceIn(start, end)
        val high = (range.last + 1L).coerceIn(low, end)
        Text("${cutawayTime(low, precise = true)} – ${cutawayTime(high, precise = true)} · ${cutawayTime(duration.coerceAtLeast(0L), precise = true)}")
        CutawayTrimBar(start, end, low until high, viewport, onViewport = { viewport = it }) { next, frame ->
            preview = null
            frameAt = frame
            range = next
        }
    }
    if (editing == null) {
        if (scan != null) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            TextButton({ scan?.cancel(); scan = null }) { Text(tr("Отмена", "Cancel")) }
        } else {
            TextButton({
                preview = null
                notice = null
                progress = 0f
                scan = scope.launch {
                    val count = vm.findMulticamScenes(groupId, take) { fraction -> progress = fraction }
                    notice = when (count) {
                        null -> Phrase("Не удалось прочитать видео", "Could not read the video")
                        0 -> Phrase("Смены планов не найдены", "No shot changes found")
                        else -> null
                    }
                    scan = null
                }
            }, enabled = file != null) { Text(tr("Найти планы", "Detect shots")) }
        }
        notice?.let { Text(tr(it.ru, it.en), style = MaterialTheme.typography.bodySmall) }
        if (take.sceneCutsMs.isNotEmpty()) {
            LazyColumn(Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.20f).dp)) {
                items(take.sceneRanges(), key = { it.first }) { scene ->
                    Row(Modifier.fillMaxWidth().clickable {
                        range = scene
                        frameAt = scene.first
                        preview = null
                        if (viewport.fraction(scene.first) !in 0f..1f) {
                            viewport = viewport.pan(0.5f - viewport.fraction(scene.first), start, end)
                        }
                    }
                        .padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        CutawayStill(vm, file ?: vm.offlineFile(take.file), scene.first)
                        Text("${if (range == scene) "✓  " else ""}${cutawayTime(scene.first)} – ${cutawayTime(scene.last + 1L)}")
                    }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        if (editing != null) TextButton({ confirmDelete = true }) { Text(tr("Удалить", "Delete")) }
        FilledTonalButton({
            val saved = if (editing == null) vm.placeMulticamCutaway(take.id, atMs, range.takeIf { valid })
                else vm.trimMulticamCutaway(editing, range)
            if (saved) onClose()
        }, enabled = if (editing != null) valid else canPlace && (valid || end == start)) {
            Text(if (editing == null) tr("Вставить перебивку", "Insert cutaway") else tr("Сохранить", "Save"))
        }
    }
    if (confirmDelete && editing != null) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(tr("Удалить вставку перебивки?", "Remove cutaway insert?")) },
        confirmButton = { TextButton({ vm.deleteMulticamCutaway(editing); onClose() }) { Text(tr("Удалить", "Delete")) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text(tr("Отмена", "Cancel")) } },
    )
    if (confirmSync) AlertDialog(
        onDismissRequest = { confirmSync = false },
        title = { Text(tr("Вернуть в синхронизацию", "Return to sync")) },
        text = { Text(tr("Вставки из этого файла будут удалены из монтажа.",
            "Inserts from this file will be removed from the montage.")) },
        confirmButton = { TextButton({ vm.reopenMulticamCutaway(take.id); onClose() }) { Text(tr("Применить", "Apply")) } },
        dismissButton = { TextButton({ confirmSync = false }) { Text(tr("Отмена", "Cancel")) } },
    )
}

@Composable
private fun CutawayStill(vm: CameraController, file: CameraFile, atMs: Long) {
    val wanted by rememberUpdatedState(atMs)
    val picture by produceState<ImageBitmap?>(null, file, vm.conn) {
        snapshotFlow { wanted }.collect { at ->
            vm.timelineFrame(file, at.coerceAtLeast(0L), exact = true)?.let { value = it }
        }
    }
    Box(Modifier.size(82.dp, 46.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
        val frame = picture
        if (frame == null) MulticamPickerThumbnail(vm, file, loadMissingTiles = true)
        else Image(frame, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

internal fun cutawayTime(ms: Long, precise: Boolean = false): String =
    formatDuration((ms / 1_000L).toInt()) + "." +
        if (precise) (ms % 1_000L).toString().padStart(3, '0') else (ms % 1_000L / 100L).toString()
