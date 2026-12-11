package app.goultra.transfer.ui

import androidx.compose.material.icons.filled.Title

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.goultra.transfer.camera.MusicGrid
import app.goultra.transfer.camera.TempoAnchor
import app.goultra.transfer.camera.withTempoAnchors
import app.goultra.transfer.camera.Project
import app.goultra.transfer.camera.ProjectAudioClip
import app.goultra.transfer.camera.ProjectVideoOverlay
import app.goultra.transfer.camera.MulticamGroup
import kotlin.math.roundToInt

/** Which sheet stands open under the project (none, the sound's, the tempo's, the montage's). */
private enum class Sheet { NONE, SOUND, TEMPO, MONTAGE, HISTORY }

/**
 * Project tools and audio analysis status. The timeline displays the tracks and edits their drop markers.
 */
@Composable
internal fun ProjectMusicLane(
    vm: CameraController, p: Project, audio: ProjectAudioClip?, clockMs: Long, choosingAudio: Boolean,
    selectedOverlayId: String?,
    groupId: String?,
    onChooseAudio: (Boolean) -> Unit, onOpenDrops: () -> Unit, onOpenMulticam: () -> Unit,
    onVoiceover: () -> Unit,
    onOpenCaptions: () -> Unit,
    onOpenVideo: () -> Unit,
    onTempoAnchor: (String, Long) -> Unit,
    onTempoPreviewOpen: (Boolean) -> Unit,
) {
    val music = audio?.source
    val tracks = p.audioClips.map { it.source }.distinctBy { it.uri }
    LaunchedEffect(tracks.map { it.uri }) { tracks.forEach(vm::analyseMusic) }
    val peaks = remember(music?.uri, vm.musicVersion) { music?.let { vm.musicPeaks(it.uri) } }
    val failed = music != null && music.uri in vm.musicFailed
    // The wave is written before the grid and drops are saved: the lane must not stop saying «analysing» at the wave.
    val analysing = music != null && music.uri in vm.musicAnalysing
    var sheet by remember { mutableStateOf(Sheet.NONE) }
    var sheetAudioId by remember { mutableStateOf<String?>(null) }
    var sheetOverlayId by remember { mutableStateOf<String?>(null) }
    val sheetAudio = p.audioClips.firstOrNull { it.id == sheetAudioId }
    val sheetOverlay = p.videoOverlays.firstOrNull { it.id == sheetOverlayId }

    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 1.dp)) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
                if (music != null) TrackState(peaks, failed, analysing)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Tool(tr("Видео", "Video"), Icons.Filled.Videocam, onClick = onOpenVideo)
                    Tool(tr("Звук", "Sound"), Icons.Filled.VolumeUp) {
                        sheetAudioId = audio?.id
                        sheetOverlayId = selectedOverlayId
                        sheet = Sheet.SOUND
                    }
                    if (groupId == null) Tool(tr("Дубляж", "Voiceover"), Icons.Filled.Mic, onClick = onVoiceover)
                    Tool(tr("Текст", "Text"), androidx.compose.material.icons.Icons.Filled.Title, onClick = onOpenCaptions)
                    Tool(tr("Темп", "Tempo"), Icons.Filled.Speed, enabled = audio != null) {
                        sheetAudioId = audio?.id
                        sheet = Sheet.TEMPO
                    }
                    Tool(tr("Дропы", "Drops"), Icons.Filled.Diamond, enabled = audio != null, onClick = onOpenDrops)
                    Tool(tr("Автомонтаж", "Auto montage"), Icons.Filled.ContentCut) { sheet = Sheet.MONTAGE }
                    Tool(tr("История", "History"), Icons.Filled.History) { sheet = Sheet.HISTORY }
                    Tool(tr("Мультикам", "Multicam"), Icons.Filled.Videocam, onClick = onOpenMulticam)
                }
            }
        }
    }
    when (sheet) {
        Sheet.SOUND -> SoundSheet(vm, p, sheetAudio.takeIf { sheetOverlay == null }, sheetOverlay,
            onPick = if (groupId == null) ({ onChooseAudio(true) }) else null, onDismiss = { sheet = Sheet.NONE })
        Sheet.TEMPO -> sheetAudio?.let {
            TempoSheet(vm, it, it.sourceAt(clockMs), it.contains(clockMs), onTempoAnchor, onTempoPreviewOpen, onDismiss = { sheet = Sheet.NONE })
        }
        Sheet.MONTAGE -> MontageSheet(vm, p, groupId, onDismiss = { sheet = Sheet.NONE })
        Sheet.HISTORY -> HistorySheet(vm, p.id, onDismiss = { sheet = Sheet.NONE })
        Sheet.NONE -> Unit
    }
    if (choosingAudio) {
        ProjectAudioPicker(vm, p, onDismiss = { onChooseAudio(false) })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistorySheet(vm: CameraController, projectId: String, onDismiss: () -> Unit) {
    val undo = vm.projectHistoryActions(projectId, redo = false)
    val redo = vm.projectHistoryActions(projectId, redo = true)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            Text(tr("История", "History"), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HistoryButton(Modifier.weight(1f), tr("Отменить", "Undo"), undo.firstOrNull()) {
                    vm.restoreProjectEdit(redo = false)
                }
                HistoryButton(Modifier.weight(1f), tr("Повторить", "Redo"), redo.firstOrNull()) {
                    vm.restoreProjectEdit(redo = true)
                }
            }
            if (undo.isEmpty() && redo.isEmpty()) {
                Text(tr("История пока пуста", "No edits yet"))
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                    if (undo.isNotEmpty()) {
                        item { HistoryHeading(tr("Применено", "Applied")) }
                        itemsIndexed(undo) { index, action -> HistoryActionRow(action, index == 0) }
                    }
                    if (redo.isNotEmpty()) {
                        item { HistoryHeading(tr("Отменено", "Undone")) }
                        itemsIndexed(redo) { index, action -> HistoryActionRow(action, index == 0) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryButton(modifier: Modifier, label: String, next: Phrase?, onClick: () -> Unit) {
    Column(modifier) {
        FilledTonalButton(onClick, enabled = next != null) { Text(label) }
        if (next != null) {
            Text(next.text, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun HistoryHeading(title: String) {
    Text(title, Modifier.padding(top = 10.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge)
}

@Composable
private fun HistoryActionRow(action: Phrase, next: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (next) colors.secondaryContainer else colors.surface,
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(action.text, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodyMedium)
    }
}

/** A toolbox button: a fixed, readable card. It never takes an equal share of the row, so its label can scroll. */
@Composable
private fun Tool(name: String, icon: ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.height(40.dp),
        shape = RoundedCornerShape(5.dp),
        contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Icon(icon, null, Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1)

    }
}
/** All the sound there is: the track (picked, replaced, taken off) and the two levels under it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SoundSheet(vm: CameraController, project: Project, audio: ProjectAudioClip?, overlay: ProjectVideoOverlay?,
                       onPick: (() -> Unit)?, onDismiss: () -> Unit) {
    val music = audio?.source
    var deleting by remember { mutableStateOf<ProjectAudioClip?>(null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            Text(tr("Звук", "Sound"), style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    overlay?.source?.file ?: music?.name?.ifEmpty { tr("Трек", "The track") } ?: tr("Трека нет", "No track"),
                    Modifier.weight(1f).padding(end = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (onPick != null) TextButton(onPick) {
                    Icon(Icons.Filled.Add, tr("Добавить файлы", "Add files"))
                }
                if (audio != null && !MulticamGroup.isMaster(audio.id)) {
                    IconButton({ deleting = audio }) { Icon(Icons.Filled.Close, tr("Убрать трек", "Remove the track")) }
                }
            }
            if (overlay != null) {
                Level(tr("Выбранный клип", "Selected clip"), overlay.volume, overlay.id) { level ->
                    vm.setOverlayAudio(overlay.id, volume = level)
                }
            } else if (audio != null) {
                Level(tr("Выбранный клип", "Selected clip"), audio.volume, audio.id) { level ->
                    vm.updateAudioClip(audio.id, Phrase("Изменена громкость аудиоклипа", "Changed audio clip volume")) {
                        it.copy(volume = level)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            MusicSound(vm, project)
        }
    }
    deleting?.let { clip ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(tr("Убрать кусок из проекта?", "Remove the clip from the project?")) },
            text = { Text(clip.source.name) },
            confirmButton = {
                TextButton({ vm.removeProjectMusic(clip.id); deleting = null }) { Text(tr("Убрать", "Remove")) }
            },
            dismissButton = { TextButton({ deleting = null }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}

/** All the rhythm there is: the grid by hand, the tap, the metronome that sounds it, and the drop. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TempoSheet(vm: CameraController, clip: ProjectAudioClip, sourceClockMs: Long, cursorInClip: Boolean,
                       onAnchor: (String, Long) -> Unit, onPreviewOpen: (Boolean) -> Unit, onDismiss: () -> Unit) {
    val music = clip.source
    val bpm = remember(music.beats) { MusicGrid.bpm(music.beats) }
    val range = remember(music.beats) { MusicGrid.tempoRange(music.beats) }
    val moving = remember(music.beats) { MusicGrid.isVariable(music.beats) }
    val rigidBpm = remember(music.beats) { MusicGrid.rigidBpm(music.beats) }
    val currentBpm = rigidBpm ?: MusicGrid.bpmAt(music.beats, sourceClockMs)
    var fixedTempo by remember(music.uri) { mutableStateOf<Pair<Long, String>?>(null) }
    var changeTempo by remember(music.uri) { mutableStateOf<Pair<Long, String>?>(null) }
    var manageAnchors by remember(music.uri) { mutableStateOf(false) }
    val canAnchor = cursorInClip && sourceClockMs in 0 until music.lengthMs
    val analysing = music.uri in vm.musicAnalysing
    val suggestion = if (currentBpm > 0) "%.2f".format(currentBpm) else ""
    fun addAnchor(at: Long, bpm: Double?) {
        vm.editProjectAudioSource(clip.id, Phrase("Добавлена опора темпа", "Added tempo anchor")) {
            it.withTempoAnchors(it.tempoAnchors.filterNot { old -> old.atMs == at } + TempoAnchor(at, bpm))
        }
        onAnchor(clip.id, at)
        onDismiss()
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Темп", "Tempo"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                // A tenth of a beat a minute matters: 120.4 is not 120, and a grid a half BPM off walks away in a minute.
                Text(
                    if (currentBpm > 0.0) "%.1f BPM".format(currentBpm) else "—",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                )
            }
            Text(music.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (moving && range != null) {
                Text(
                    String.format(tr("переменный %.1f–%.1f", "variable %.1f–%.1f"), range.first, range.second),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (music.tempoAnchors.isEmpty()) GridRow(vm, clip, bpm, moving) {
                fixedTempo = sourceClockMs to if (currentBpm > 0.0) "%.1f".format(currentBpm) else ""
            }
            TextButton({ addAnchor(sourceClockMs, null) }, enabled = canAnchor) {
                Text(tr("Первая доля здесь", "Downbeat here"))
            }
            TextButton({ changeTempo = sourceClockMs to suggestion }, enabled = canAnchor) {
                Text(tr("Смена темпа здесь", "Tempo change here"))
            }
            if (music.tempoAnchors.isNotEmpty()) TextButton({ manageAnchors = true }) {
                Text(tr("Ручные точки · %s", "Manual anchors · %s").format(music.tempoAnchors.size))
            }
            Row {
                TextButton({ vm.reanalyseProjectTempo(clip.id, false); onDismiss() }, enabled = !analysing) {
                    Text(tr("Быстрый анализ", "Quick analysis"))
                }
                TextButton({ vm.reanalyseProjectTempo(clip.id, true); onDismiss() }, enabled = !analysing) {
                    Text(tr("Углублённый", "Deep analysis"))
                }
            }
            if (music.deepTempo) Text(tr("Текущая сетка: углублённый анализ", "Current grid: deep analysis"),
                style = MaterialTheme.typography.bodySmall)
            // The analysis says how sure it is; a low certainty is shown where the grid is corrected, not buried in a log.
            if (music.gridVersion >= app.goultra.transfer.camera.BeatGrid.ANALYSIS_VERSION &&
                music.beats.isNotEmpty() && music.gridConfidence < 0.20
            ) {
                Text(
                    tr(
                        "Бит найден неуверенно — проверьте сетку в «Темпе»",
                        "The beat was found unsure — check the grid in Tempo",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(tr("Метроном", "Metronome"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(AppPrefs.metronome, { AppPrefs.chooseMetronome(it) })
            }
        }
    }
    if (manageAnchors) {
        AlertDialog(
            onDismissRequest = { manageAnchors = false },
            title = { Text(tr("Ручные точки темпа", "Manual tempo anchors")) },
            text = {
                Column {
                    Text(tr("Время в исходнике", "Source time"), style = MaterialTheme.typography.labelMedium)
                    if (music.tempoAnchors.isEmpty()) Text(tr("Точек нет", "No anchors"))
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        itemsIndexed(music.tempoAnchors, key = { _, anchor -> anchor.atMs }) { _, anchor ->
                            val detail = anchor.bpm?.let { "%.2f BPM".format(it) } ?: tr("Первая доля", "Downbeat")
                            val time = anchorTime(anchor.atMs)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(time, style = MaterialTheme.typography.bodyMedium)
                                    Text(detail, style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton({ vm.deleteTempoAnchor(clip.id, anchor.atMs) }) {
                                    Icon(Icons.Filled.Delete, tr("Удалить точку %s", "Delete anchor at %s").format(time))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ manageAnchors = false }) { Text(tr("Готово", "Done")) } },
        )
    }
    changeTempo?.let { (at, bpm) ->
        TempoAnchorBpmDialog(bpm, clip, at, onPreviewOpen, onDismiss = { changeTempo = null }) { value ->
            changeTempo = null
            addAnchor(at, value)
        }
    }
    fixedTempo?.let { (anchor, suggestion) ->
        var entered by remember { mutableStateOf(suggestion) }
        val value = entered.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 20.0..400.0 }
        AlertDialog(
            onDismissRequest = { fixedTempo = null },
            title = { Text(tr("Сделать темп постоянным", "Make tempo constant")) },
            text = {
                OutlinedTextField(
                    value = entered,
                    onValueChange = { entered = it },
                    label = { Text("BPM") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton({
                    val wanted = value ?: return@TextButton
                    vm.editMusicGrid(clip.id) { beats, length -> MusicGrid.constantAt(beats, length, wanted, anchor) }
                    fixedTempo = null
                }, enabled = value != null) { Text(tr("Применить", "Apply")) }
            },
            dismissButton = { TextButton({ fixedTempo = null }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}

@Composable
private fun TempoAnchorBpmDialog(initial: String, clip: ProjectAudioClip, at: Long, onPreviewOpen: (Boolean) -> Unit,
                                 onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    var entered by remember(initial) { mutableStateOf(initial) }
    var taps by remember { mutableStateOf(emptyList<Long>()) }
    val bpm = entered.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 20.0..400.0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Темп с этой точки", "Tempo from this point")) },
        text = {
            Column {
                OutlinedTextField(entered, { entered = it }, label = { Text("BPM") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                TapTempoPlayback(clip, at, onPreviewOpen)
                TextButton({
                    val now = android.os.SystemClock.elapsedRealtime()
                    taps = if (now - (taps.lastOrNull() ?: 0L) > 2_000L) listOf(now) else (taps + now).takeLast(8)
                    if (taps.size >= 3) {
                        val value = 60_000.0 * (taps.size - 1) / (taps.last() - taps.first()).coerceAtLeast(1L)
                        if (value in 20.0..400.0) entered = "%.2f".format(value)
                    }
                }) { Text(tr("Настучать темп", "Tap tempo")) }
            }
        },
        confirmButton = { TextButton({ bpm?.let(onSave) }, enabled = bpm != null) { Text(tr("Применить", "Apply")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Отмена", "Cancel")) } },
    )
}

@Composable
private fun TapTempoPlayback(clip: ProjectAudioClip, at: Long, onOpen: (Boolean) -> Unit) {
    val context = LocalContext.current
    val start = at.coerceIn(clip.fromMs, (clip.sourceEndMs - 1).coerceAtLeast(clip.fromMs))
    val player = remember(context, clip.source.uri, start, clip.sourceEndMs) {
        ExoPlayer.Builder(context).build()
    }
    var running by remember(player) { mutableStateOf(false) }
    KeepScreenAwake(player)
    DisposableEffect(player) {
        onOpen(true)
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    player.pause()
                    player.seekTo(0)
                    running = false
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                running = false
            }
        }
        player.addListener(listener)
        onDispose {
            player.release()
            onOpen(false)
        }
    }
    TextButton({
        if (running) {
            player.pause()
            player.seekTo(0)
        } else {
            if (player.mediaItemCount == 0) {
                val bounds = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(start).setEndPositionMs(clip.sourceEndMs.coerceAtLeast(start + 1)).build()
                player.setMediaItem(MediaItem.Builder().setUri(clip.source.uri).setClippingConfiguration(bounds).build())
            }
            player.seekTo(0)
            player.prepare()
            player.play()
        }
        running = !running
    }) { Text(if (running) tr("Стоп", "Stop") else tr("Воспроизвести отсюда", "Play from here")) }
}

@Composable
internal fun TempoAnchorControls(anchor: TempoAnchor, clip: ProjectAudioClip, onPreviewOpen: (Boolean) -> Unit,
                                 onMove: (Long) -> Unit,
                                 onBpm: (Double) -> Unit, onDelete: () -> Unit) {
    val projectMs = clip.projectAt(anchor.atMs)
    var editing by remember(anchor.atMs) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            Text(anchorTime(projectMs), style = MaterialTheme.typography.labelMedium)
            TextButton({ onMove(-10) }) { Text("−10") }
            TextButton({ onMove(-1) }) { Text("−1") }
            TextButton({ onMove(1) }) { Text("+1") }
            TextButton({ onMove(10) }) { Text("+10") }
            if (anchor.bpm != null) {
                TextButton({ editing = true }) { Text("%.2f BPM".format(anchor.bpm)) }
            } else Text(tr("Первая доля", "Downbeat"), style = MaterialTheme.typography.labelMedium)
        }
        IconButton(onDelete) { Icon(Icons.Filled.Delete, tr("Удалить точку темпа", "Delete tempo anchor")) }
    }
    if (editing) TempoAnchorBpmDialog("%.2f".format(anchor.bpm), clip, anchor.atMs, onPreviewOpen, onDismiss = { editing = false }) {
        onBpm(it)
        editing = false
    }
}
private fun anchorTime(ms: Long): String = "%d:%02d.%03d".format(ms / 60_000, ms / 1000 % 60, ms % 1000)

/**
 * The grid by hand (P3, plan §1): a tap tempo against what the analysis found, a beat a minute slower or faster, the
 * pace halved or doubled, and the whole grid shifted a few ms. Two rows, the tempo over the shape, so nothing crowds.
 */
@Composable
private fun GridRow(vm: CameraController, clip: ProjectAudioClip, bpm: Double, moving: Boolean, onFixedTempo: () -> Unit) {
    val music = clip.source
    // A tempo that moves cannot be nudged as one number — stretching the whole grid about its first beat would only put
    // the error somewhere else. The shift stays (the grid may sit early or late as a whole), the rest is off.
    // Taps: a few quick ones give the beat; two seconds of silence start them over.
    var taps by remember(music.uri) { mutableStateOf(emptyList<Long>()) }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                {
                    val now = System.currentTimeMillis()
                    val next = if (now - (taps.lastOrNull() ?: 0L) > 2_000L) listOf(now) else taps + now
                    taps = next
                    vm.editMusicGrid(clip.id) { b, len -> MusicGrid.fromTap(b.firstOrNull() ?: 0L, next, len) }
                },
                enabled = !moving,
            ) { Text(tr("Тап", "Tap")) }
            IconButton(
                { vm.editMusicGrid(clip.id) { b, len -> MusicGrid.stretched(b, bpm / (bpm - 0.1).coerceAtLeast(0.1), len) } },
                enabled = !moving && bpm > 0.2,
            ) { Icon(Icons.Filled.Remove, null) }
            IconButton(
                { vm.editMusicGrid(clip.id) { b, len -> MusicGrid.stretched(b, bpm / (bpm + 0.1), len) } },
                enabled = !moving && bpm > 0.0,
            ) { Icon(Icons.Filled.Add, null) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ vm.editMusicGrid(clip.id) { b, len -> MusicGrid.stretched(b, 0.5, len) } }, enabled = !moving) { Text("×2") }
            TextButton({ vm.editMusicGrid(clip.id) { b, len -> MusicGrid.stretched(b, 2.0, len) } }, enabled = !moving) { Text("÷2") }
            IconButton({ vm.editMusicGrid(clip.id) { b, _ -> MusicGrid.shifted(b, -5L) } }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null)
            }
            IconButton({ vm.editMusicGrid(clip.id) { b, _ -> MusicGrid.shifted(b, 5L) } }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
        }
        if (music.lengthMs > 0L) {
            TextButton(onFixedTempo) {
                Text(tr("Сделать темп постоянным", "Make tempo constant"))
            }
        }
    }
}

/**
 * How the track stands: its wave and its grid are on the timeline now, under the picture — here only whether it is
 * being read, or not readable at all.
 */
@Composable
private fun TrackState(peaks: FloatArray?, failed: Boolean, analysing: Boolean) {
    if (!analysing && (peaks != null && peaks.isNotEmpty())) return
    val text = when {
        failed -> tr("Трек не читается", "The track could not be read")
        analysing || peaks == null || peaks.isEmpty() -> tr("Анализируем трек…", "Analysing the track…")
        else -> null
    } ?: return
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (analysing) {
            CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp)
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Two levels, one under the other: the music's, and the video's own sound under it (0 — music only, 100 — recorded).
 * Both belong to the project, not to the picked file: removing the track and picking another leaves them as they were.
 */
@Composable
private fun MusicSound(vm: CameraController, project: Project) {
    Level(tr("Все аудиоклипы", "All audio clips"), project.musicVolume, "music") { v -> vm.setProjectMusicVolume(v) }
    Level(tr("Звук из видео", "Video source audio"), project.videoVolume, "video") { v -> vm.setProjectVideoVolume(v) }
    Level(tr("Метроном", "Metronome"), project.clickVolume, "click") { v -> vm.setProjectClickVolume(v) }
}

/** One level: its name, a slider over the rest of the row, and its percent. Kept when the finger lets go. */
@Composable
internal fun Level(name: String, value: Double, key: String, onPreview: (Double) -> Unit = {},
                   enabled: Boolean = true, onSet: (Double) -> Unit) {
    var level by remember(key, value) { mutableStateOf(if (value <= 0.0) 0f else
        ((20 * kotlin.math.log10(value) + 60) / 60).toFloat().coerceIn(0.001f, 1f)) }
    fun gain(position: Float): Double = if (position == 0f) 0.0 else Math.pow(10.0, (position - 1.0) * 3)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(36.dp)) {
        Text(
            name,
            Modifier.width(122.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Slider(
            value = level,
            onValueChange = { level = it; onPreview(gain(it)) },
            onValueChangeFinished = { onSet(gain(level)) },
            enabled = enabled,
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Text(
            if (level == 0f) "−∞ dB" else "${((level - 1) * 60).roundToInt()} dB",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
