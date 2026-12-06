package app.goultra.transfer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import app.goultra.transfer.camera.CameraFile
import app.goultra.transfer.camera.ClipFraming
import app.goultra.transfer.camera.ProjectExport
import app.goultra.transfer.camera.Highlight
import app.goultra.transfer.camera.Highlights
import app.goultra.transfer.camera.Project
import app.goultra.transfer.camera.ProjectVideoOverlay
import app.goultra.transfer.camera.VideoLayers
import app.goultra.transfer.camera.VideoLayout
import kotlinx.coroutines.launch
import app.goultra.transfer.camera.AudioLane
import app.goultra.transfer.camera.MulticamGroup
import app.goultra.transfer.camera.Multicam
import app.goultra.transfer.camera.MulticamCutaway
import app.goultra.transfer.camera.ProjectTextCue
import app.goultra.transfer.camera.TextCueKind
import app.goultra.transfer.camera.TitlePreset
import app.goultra.transfer.camera.ProjectClip
import app.goultra.transfer.camera.ProjectSolid
import app.goultra.transfer.camera.captionSources
import app.goultra.transfer.camera.inCaptionScope
import app.goultra.transfer.camera.positionedText
import app.goultra.transfer.camera.TrackAudio

private data class FramingEdit(val index: Int, val clip: ProjectClip, val draft: ClipFraming = clip.framing)
private data class LayoutEdit(val index: Int, val clip: ProjectClip, val at: Long, val initial: VideoLayers?,
                              val section: LongRange? = null, val layout: Boolean = true, val zone: Int = 0)

internal fun videoDraftFrame(at: Long, base: ProjectClip?, offset: Long, overlays: List<ProjectVideoOverlay>,
                             draft: VideoDragDraft): ProjectClip {
    val selected = (draft as? VideoDragDraft.Zone)?.takeIf {
        at in it.source.startMs until (it.source.startMs + it.source.parent.durationMs)
    }
    val original = selected?.source?.parent ?: base ?: ProjectClip(Multicam.GAP_FILE, 0, 1, role = ProjectClip.Role.STILL)
    val delta = if (selected == null) offset else at - selected.source.startMs
    val layout = original.videoLayers?.let { style ->
        val changed = if (selected == null) style else style.copy(extra = style.extra.mapIndexed { index, layer ->
            if (index == selected.source.zone - 1) selected.layer else layer
        })
        val shifted = changed.shifted(delta)
        if (shifted.layout == null) shifted else shifted.copy(extra = shifted.extra.map { layer ->
            layer?.takeIf { it.delayMs == 0L && (it.sourceEndMs == null || it.fromMs < it.sourceEndMs) }
        })
    }
    val moved = (draft as? VideoDragDraft.Overlay)?.clip
    val stack = overlays.map { stored -> moved?.takeIf { it.id == stored.id } ?: stored }
        .filter { at in it.startMs until it.endMs }
        .map { it.layers.shifted(at - it.startMs) }
    val from = if (original.role == ProjectClip.Role.STILL) 0L else original.fromMs + delta
    return original.copy(fromMs = from, toMs = from + 1, videoLayers = layout, overlayStack = stack)
}


/**
 * A project's own screen: the pieces it is made of, in the order they will play (see `memory-bank/projects-plan.md`).
 * A long press lifts a card: it follows the finger, the others gather smaller so more of them are seen and part for
 * it where it would land; let go, it settles into that place. The file behind a piece is edited in the usual film
 * strip — the card's pencil opens it.
 */
@Composable
fun ProjectScreen(vm: CameraController, p: Project) {
    // The files' pieces as they stand, and the files edited on the phone apart: the project's clips follow those edits
    // (resync below). Re-read on opening and after every edit in the film strip ([CameraController.piecesVersion]).
    val loaded by produceState<Map<String, List<Highlight>>>(emptyMap(), p.id, p.clips.map { it.file }.distinct(), vm.piecesVersion) {
        val all = mutableMapOf<String, List<Highlight>>()
        if (p.usesLocalPieceEdits) {
            value = emptyMap()
            return@produceState
        }
        for (name in p.clips.map { it.file }.distinct()) {
            if (MulticamGroup.isCard(name) || ProjectSolid.colour(name) != null) continue
            val f = vm.projectFile(name) ?: continue
            val limit = f.durationSec?.let { (it + 1) * 1000L }
            val own = vm.editedPieces(f)
            all[name] = Highlights.inEffect(own, vm.highlights(f), limit, f.durationSec?.let { it * 1000L })
        }
        value = all
    }
    val stale = remember(loaded, p.clips) { p.staleClips(loaded).toSet() }
    val totalMs = maxOf(p.clips.sumOf { it.durationMs }, p.overlayEndMs)

    // Cards are told apart by their place in [Project.clips], not by equality: the same piece may be in twice.
    var play by remember(p.id) { mutableStateOf<Int?>(null) }
    var playingNow by remember(p.id) { mutableStateOf<Int?>(null) }
    val editorOpen = vm.viewing != null || vm.projectExportResult != null
    var showVariants by remember(p.id) { mutableStateOf(false) }
    var projectMenu by remember(p.id) { mutableStateOf(false) }
    var renamingProject by remember(p.id) { mutableStateOf(false) }
    val videoScope = rememberCoroutineScope()
    var compositionEdit by remember(p.id) { mutableStateOf<LayoutEdit?>(null) }
    var videoTools by remember(p.id) { mutableStateOf(false) }
    var addingOverlayAt by remember(p.id) { mutableStateOf<Long?>(null) }
    var addingOverlay by remember(p.id) { mutableStateOf(false) }
    var selectedOverlayId by remember(p.id) { mutableStateOf<String?>(null) }
    var editingOverlay by remember(p.id) { mutableStateOf<Pair<ProjectVideoOverlay, Long>?>(null) }
    var deletingOverlay by remember(p.id) { mutableStateOf<ProjectVideoOverlay?>(null) }

    var carrying by remember(p.id) { mutableStateOf(false) }
    var saving by remember(p.id) { mutableStateOf(false) }
    var choosingAudio by remember(p.id) { mutableStateOf(false) }
    var configuringMulticam by remember(p.id) { mutableStateOf(false) }
    var managingGroups by remember(p.id) { mutableStateOf(false) }
    var pickerGroup by remember(p.id) { mutableStateOf<String?>(null) }
    var addingMedia by remember(p.id) { mutableStateOf(false) }
    var projectSettings by remember(p.id) { mutableStateOf(false) }
    var framingEdit by remember(p.id) { mutableStateOf<FramingEdit?>(null) }
    var editingSolid by remember(p.id) { mutableStateOf(false) }
    var solidToEdit by remember(p.id) { mutableStateOf<ProjectClip?>(null) }
    var addingCutaways by remember(p.id) { mutableStateOf(false) }
    var voiceSettings by remember(p.id) { mutableStateOf(false) }
    val multicamPickerRequest = vm.multicamPickerRequest?.takeIf { it.projectId == p.id }
    LaunchedEffect(multicamPickerRequest) {
        if (multicamPickerRequest != null) {
            pickerGroup = null
            configuringMulticam = true
        }
    }
    val entry = p.group(vm.editingMulticamId)
    var cutawayAt by remember(p.id, entry?.id) { mutableStateOf<Long?>(null) }
    var cutawayEdit by remember(p.id, entry?.id) { mutableStateOf<MulticamCutaway?>(null) }
    val cutawaySheetOpen = cutawayAt != null && !addingCutaways
    val angleProject = remember(p, entry?.id) { entry?.let { p.multicamEditingView(it.id) } }
    val editingAngles = angleProject != null
    val viewProject = angleProject ?: p
    val origin = entry?.let(p::masterFor)?.startMs ?: 0L
    val videoDraft = remember(p.id, entry?.id) { mutableStateOf<VideoDragDraft?>(null) }
    val videoDragging by remember(videoDraft) { derivedStateOf { videoDraft.value != null } }
    val draftBase = remember(videoDragging, viewProject.clips, viewProject.multicamGroups, viewProject.audioClips) {
        if (videoDragging) viewProject.copy(videoOverlays = emptyList()).renderedClips() else emptyList()
    }
    val draftStarts = remember(draftBase) { startsOf(draftBase) }
    val captions = remember(p, entry?.id) { p.positionedText(entry?.id) }
    var captionTools by remember(p.id, entry?.id) { mutableStateOf(false) }
    var autoCaptions by remember(p.id, entry?.id) { mutableStateOf(false) }
    var speechSelection by remember(p.id, entry?.id, p.clips) { mutableStateOf<CaptionSelection?>(null) }
    var autoCaptionSelection by remember(p.id, entry?.id) { mutableStateOf<CaptionSelection?>(null) }
    var captionDraft by remember(p.id, entry?.id) { mutableStateOf<ProjectTextCue?>(null) }
    val editingState = rememberSaveableStateHolder()
    var selectedCaption by remember(p.id, entry?.id) { mutableStateOf<String?>(null) }
    val viewAudio = remember(viewProject.audioClips) { AudioLane(viewProject.audioClips) }
    val audioBeats = remember(viewAudio) { viewAudio.marks { it.beats } }
    var auditionAngle by remember(p.id) { mutableStateOf<String?>(null) }
    var selectedShotAt by remember(p.id) { mutableStateOf<Long?>(null) }
    var movingCut by remember(p.id, entry?.id) { mutableStateOf(false) }
    var shotHighlight by remember(p.id) { mutableStateOf<MulticamHighlight?>(null) }
    val takeNames = remember(entry?.montage?.takes) { entry?.montage?.takes.orEmpty().filterNot { it.cutaway }.map { it.file }.distinct() }
    LaunchedEffect(takeNames, vm.conn) { vm.loadMulticamWaves(takeNames) }
    // The film's own clock, told out by the preview and drawn by the timeline; and a jump the timeline asks for.
    var clockMs by remember(p.id) { mutableLongStateOf(0L) }
    val toolAudio = viewProject.audioClips.firstOrNull { it.id == vm.selectedAudioId }
        ?: viewAudio.clipAt((clockMs - origin).coerceAtLeast(0L))
    val musicClock = remember(p.id) { MusicClock() }
    var clockPlaying by remember(p.id) { mutableStateOf(false) }
    var seekTo by remember(p.id) { mutableStateOf<Long?>(null) }
    val hasMedia = p.clips.isNotEmpty() || p.audioClips.isNotEmpty() || p.videoOverlays.isNotEmpty()
    val (voiceover, toggleVoiceover) = rememberProjectVoiceover(vm, p.id, hasMedia && !editingAngles && auditionAngle == null)
    LaunchedEffect(seekTo, auditionAngle) {
        if (seekTo != null || auditionAngle != null) voiceover.finish()
    }
    val dropSelection = remember(p.id) { mutableStateOf<DropSelection?>(null) }
    val dropEditorClipId = remember(p.id) { mutableStateOf<String?>(null) }
    var screenOrigin by remember { mutableStateOf(Offset.Zero) }
    var timelineBounds by remember { mutableStateOf(Rect.Zero) }
    fun selectAt(ms: Long, clipId: String? = null) {
        (clipId ?: viewAudio.clipAt((ms - origin).coerceAtLeast(0L))?.id)?.let(vm::selectAudioClip)
    }
    fun editAngles(id: String?) {
        val master = p.group(id)?.let(p::masterFor)
        framingEdit = null
        voiceover.finish()
        play = null
        auditionAngle = null
        selectedShotAt = null
        shotHighlight = null
        dropSelection.value = null
        dropEditorClipId.value = null
        if (master != null) vm.selectAudioClip(master.id)
        seekTo = if (master != null) clockMs.takeIf(master::contains) ?: master.startMs else clockMs
        vm.editMulticamGroup(id)
    }
    BackHandler(enabled = p.variantOf != null) { vm.closeProject() }
    BackHandler(enabled = editingAngles) { editAngles(null) }
    // Low-resolution copies are made only while the film stands still: the encoder and the player share the phone's
    // hardware, so encoding during playback is exactly the stutter the copies are meant to remove.
    val rendered = remember(viewProject.clips, viewProject.multicamGroups, viewProject.audioClips, viewProject.videoOverlays) { viewProject.renderedClips() }
    val overlayAudio by remember(viewProject.videoOverlays, rendered) {
        derivedStateOf { vm.overlayAudioSources(viewProject, rendered) }
    }
    val firstVideo = remember(p.clips, p.multicamGroups, p.audioClips, p.videoOverlays) {
        p.renderedClips().firstOrNull { it.role != ProjectClip.Role.STILL }?.file ?: p.videoOverlays.firstOrNull()?.source?.file
    }
    val formatSource = if (p.frame.hasSource) null else firstVideo?.let(vm::previewFile)
    LaunchedEffect(p.id, formatSource, p.frame.hasSource) {
        if (formatSource != null) vm.initialiseProjectFrame(p.id, formatSource)
    }
    val frame = if (formatSource?.width != null && formatSource.height != null)
        p.frame.copy(sourceWidth = formatSource.width, sourceHeight = formatSource.height) else p.frame
    BackHandler(enabled = framingEdit != null) { framingEdit = null }
    val previewClips = remember(viewProject, rendered, auditionAngle) {
        auditionAngle?.let { viewProject.renderedClips(it) } ?: rendered
    }
    val previewLooks = if (AppPrefs.projectPreviewColour) vm.lookKeys else emptyMap()
    val videoDialog = compositionEdit != null || videoTools || addingOverlayAt != null || addingOverlay || editingOverlay != null
    var compositionFallback by remember(p.id, entry?.id) { mutableStateOf(false) }
    val fallbackRegion = if (compositionFallback && !clockPlaying) (clockMs - origin).coerceAtLeast(0L) / 8_000L else null
    LaunchedEffect(p.id, clockPlaying, editorOpen, configuringMulticam, addingMedia, cutawayAt, previewClips, origin, vm.conn, previewLooks, frame, p.backgroundColour, videoDialog, compositionFallback, fallbackRegion) {
        vm.prepareProjectProxies(viewProject.copy(clips = previewClips, frame = frame), (clockMs - origin).coerceAtLeast(0L),
            paused = !clockPlaying && !editorOpen && !configuringMulticam && !addingMedia && cutawayAt == null && !videoDialog,
            renderEffects = compositionFallback || previewClips.none { it.hasCompositing })
    }
    DisposableEffect(p.id) {
        onDispose { vm.stopProjectProxies() }
    }

    Column(
        Modifier.fillMaxSize()
            .then(if (captionDraft != null) Modifier.imePadding() else Modifier)
            .onGloballyPositioned { screenOrigin = it.positionInRoot() }
            .pointerInput(p.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    vm.touch()
                    if (!timelineBounds.contains(screenOrigin + down.position)) {
                        dropSelection.value = null
                        dropEditorClipId.value = null
                    }
                    var event = currentEvent
                    while (event.changes.any { it.pressed }) event = awaitPointerEvent(PointerEventPass.Final)
                    vm.touch()
                }
            },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, end = 16.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton({ if (editingAngles) editAngles(null) else vm.closeProject() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Назад", "Back"))
            }
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (editingAngles) (entry?.name?.takeIf { it.isNotBlank() } ?: tr("Мультикам", "Multicam")) + " · " +
                        formatDuration((viewProject.audioEndMs / 1000L).toInt())
                    else if (p.variantOf != null) vm.projectRoot(p).name
                    else tr("%s кусков", "%s clips").format(p.clips.size) + " · " +
                        tr("Всего %s", "%s total").format(formatDuration((totalMs / 1000).toInt())),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton({ vm.showProjectFiles(p) }) {
                Icon(Icons.Filled.FolderOpen, tr("Файлы проекта", "Project files"))
            }
            Box {
                IconButton({ projectMenu = true }) {
                    Icon(Icons.Filled.Edit, tr("Редактировать проект", "Edit project"))
                }
                ProjectEditMenu(projectMenu, onClose = { projectMenu = false },
                    onRename = { renamingProject = true }, onSettings = { projectSettings = true },
                    onVariants = if (!editingAngles && vm.export == null) ({ showVariants = true }) else null)
            }
            if (hasMedia) {
                // The progress itself, not the jobs: a job is still active while its last state is set, and the
                // button read that way stayed off for good after a failed save.
                IconButton({ saving = true }, enabled = vm.download == null && vm.export == null) {
                    Icon(Icons.Filled.Save, tr("Сохранить видео", "Save the video"))
                }
            }
        }
        if (showVariants) ProjectVariantsDialog(vm, p) { showVariants = false }
        if (addingOverlay) LinearProgressIndicator(Modifier.fillMaxWidth())
        compositionEdit?.let { edit ->
            VideoLayersEditor(vm, p, edit.clip, edit.at, frame, edit.initial, edit.layout, layoutOrigin = edit.section?.first,
                initialZone = edit.zone, onSave = {
                vm.setVideoLayers(edit.index, edit.clip, it, edit.section)
                compositionEdit = null
            }, onClose = { compositionEdit = null })
        }
        if (videoTools) {
            val starts = remember(p.clips) { startsOf(p.clips) }
            val index = if (editingAngles) p.clips.indexOfFirst { it.file == entry?.file } else starts.indexOfLast { it <= clockMs }
            val clip = p.clips.getOrNull(index)?.takeIf { editingAngles || clockMs < starts[index] + it.durationMs }
            val group = clip?.let { p.groupForCard(it.file) }
            val master = group?.let(p::masterFor)
            val offset = if (clip == null) 0L else (clockMs - if (editingAngles) origin else starts[index])
                .coerceIn(0L, (clip.durationMs - 1).coerceAtLeast(0))
            val at = master?.let { it.fromMs + offset }
            val currentSection = clip?.videoLayoutSections?.lastOrNull { at != null && at >= it.fromMs && at < it.untilMs }
            val shot = if (group != null && master != null && at != null) {
                group.montage.shots(master.fromMs, master.sourceEndMs).firstOrNull { at in it.start until it.end }
            } else null
            val overlay = p.videoOverlays.firstOrNull { it.id == selectedOverlayId }.takeUnless { editingAngles }
            PickerSheet(onDismiss = { videoTools = false }) {
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    Text(tr("Видео", "Video"), style = MaterialTheme.typography.titleLarge)
                    if (!editingAngles) TextButton({ addingOverlayAt = clockMs; videoTools = false }) {
                        Text(tr("Добавить наложение", "Add overlay"))
                    }
                    if (overlay != null) {
                        TextButton({ editingOverlay = overlay to clockMs; videoTools = false }) { Text(tr("Править наложение", "Edit overlay")) }
                        TextButton({ deletingOverlay = overlay; videoTools = false }) { Text(tr("Удалить наложение", "Delete overlay")) }
                    }
                    if (clip != null && group == null) {
                        TextButton({
                            compositionEdit = LayoutEdit(index, clip, offset, clip.videoLayers?.takeIf { it.layout != null })
                            videoTools = false
                        }) { Text(if (clip.videoLayers?.layout != null) tr("Править раскладку", "Edit layout")
                            else tr("Разделить кадр", "Split screen")) }
                        if (clip.videoLayers?.layout == null && clip.videoLayers != null) TextButton({
                            compositionEdit = LayoutEdit(index, clip, offset, clip.videoLayers, layout = false)
                            videoTools = false
                        }) { Text(tr("Править наложение клипа", "Edit clip overlay")) }
                    }
                    if (clip != null && group != null) {
                        val section = currentSection?.let { it.fromMs until it.untilMs } ?: shot?.let { it.start until it.end }
                        TextButton({
                            if (section != null) {
                                compositionEdit = LayoutEdit(index, clip, offset, currentSection?.layers, section)
                                videoTools = false
                            }
                        }, enabled = section != null) { Text(tr("Разделить текущий план", "Split current shot")) }
                        TextButton({
                            compositionEdit = LayoutEdit(index, clip, offset, clip.videoLayers?.takeIf { it.layout != null })
                            videoTools = false
                        }) { Text(tr("Разделить весь мультикам", "Split entire multicam")) }
                        if (clip.videoLayers?.layout == null && clip.videoLayers != null) TextButton({
                            compositionEdit = LayoutEdit(index, clip, offset, clip.videoLayers, layout = false)
                            videoTools = false
                        }) { Text(tr("Править наложение клипа", "Edit clip overlay")) }
                    }
                }
            }
        }
        addingOverlayAt?.let { at ->
            LayerSourcePicker(vm, emptyList(), onClose = { addingOverlayAt = null }) { name, _ ->
                addingOverlayAt = null
                val file = vm.previewFile(name)
                if (file != null) {
                    addingOverlay = true
                    videoScope.launch {
                        try {
                            val overlay = vm.addVideoOverlay(p.id, file, at)
                            if (overlay != null) {
                                selectedOverlayId = overlay.id
                                seekTo = overlay.startMs
                                editingOverlay = overlay to overlay.startMs
                            } else vm.message = tr("Предпросмотр недоступен", "Preview unavailable")
                        } finally {
                            addingOverlay = false
                        }
                    }
                } else vm.message = tr("Предпросмотр недоступен", "Preview unavailable")
            }
        }
        editingOverlay?.let { (overlay, clock) ->
            val currentOverlay = p.videoOverlays.firstOrNull { it.id == overlay.id } ?: return@let
            val at = clock.coerceIn(currentOverlay.startMs, currentOverlay.endMs - 1)
            val base = remember(p.clips, p.multicamGroups, p.audioClips) { p.copy(videoOverlays = emptyList()).renderedClips() }
            val starts = remember(base) { startsOf(base) }
            val index = starts.indexOfLast { it <= at }
            val clip = base.getOrNull(index)?.takeIf { at < starts[index] + it.durationMs }
            val backdrop = clip ?: ProjectClip(app.goultra.transfer.camera.Multicam.GAP_FILE, 0, 1, role = ProjectClip.Role.STILL)
            VideoLayersEditor(vm, p, backdrop, if (clip == null) 0 else at - starts[index], frame,
                currentOverlay.layers, layoutEditor = false, overlayOffset = at - currentOverlay.startMs,
                overlayMuted = currentOverlay.muted, onToggleOverlaySound = { vm.setOverlayAudio(currentOverlay.id, toggle = true) },
                onSave = { layers ->
                    if (layers != null) vm.saveVideoOverlay(currentOverlay, currentOverlay.copy(layers = layers))
                    editingOverlay = null
                }, onClose = { editingOverlay = null })
        }
        deletingOverlay?.let { overlay ->
            AlertDialog(onDismissRequest = { deletingOverlay = null },
                title = { Text(tr("Удалить наложение?", "Delete overlay?")) }, text = { Text(overlay.source.file) },
                confirmButton = { TextButton({ vm.saveVideoOverlay(overlay, null); selectedOverlayId = null; deletingOverlay = null }) {
                    Text(tr("Удалить", "Delete"))
                } },
                dismissButton = { TextButton({ deletingOverlay = null }) { Text(tr("Отмена", "Cancel")) } })
        }
        if (renamingProject) NameDialog(tr("Переименовать", "Rename"), tr("Готово", "Done"), p.name,
            onDismiss = { renamingProject = false }, onDone = { vm.renameProject(p, it); renamingProject = false })
        val syncingMulticam = vm.multicamProgress?.takeIf { it.projectId == p.id }
        syncingMulticam?.let { MulticamProgress(it) }
        for (analysis in vm.musicReanalyses(p.id)) {
            val stage by analysis.stage.collectAsState()
            val status = when (stage) {
                TrackAudio.Stage.READING -> tr("Читаем аудио", "Reading audio")
                TrackAudio.Stage.FINDING_BEATS -> tr("Проверяем ритм", "Checking rhythm")
                TrackAudio.Stage.FINDING_ACCENTS -> tr("Ищем дропы", "Finding drops")
                TrackAudio.Stage.APPLYING -> tr("Обновляем метки", "Updating markers")
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text(
                    "$status · ${analysis.name}", style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 3.dp))
            }
        }
        // The low-resolution copy is being encoded: show it, otherwise a paused project looks idle while the phone
        // is busy for a minute or more.
        vm.previewCacheTask?.let { task ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        tr("Готовлю кэш предпросмотра: файл %s из %s", "Preparing the preview cache: file %s of %s")
                            .format(task.file, task.count),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 2.dp))
                }
            }
        }
        // A save under way: the app's own bars are hidden on this screen, so it shows here, with its «Стоп».
        val copying = vm.download
        val encoding = vm.export
        if (copying != null || encoding != null) {
            val share = encoding?.let { it.percent / 100f }
                ?: copying?.let { if (it.total > 0) (it.done.toFloat() / it.total).coerceIn(0f, 1f) else 0f } ?: 0f
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        (encoding?.name ?: copying?.name).orEmpty() + " · " + (share * 100).toInt() + " %",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    LinearProgressIndicator({ share }, Modifier.fillMaxWidth().padding(top = 2.dp))
                }
                TextButton(vm::cancelExport) { Text(tr("Стоп", "Stop")) }
            }
        }
        if (saving) {
            SaveProjectDialog(vm, p, onDismiss = { saving = false })
        }
        Column(Modifier.weight(1f)) {
            // Every piece, photos included: a still plays as its own picture, held for its length (asked for on the phone,
            // 07.11); a piece out of reach plays as its card's frame, marked, so the project can be worked on without the
            // camera and plays for real once it is back.
            val master = entry?.let(viewProject::masterFor)
            val localClock = (clockMs - origin).coerceAtLeast(0L)
            val localSeek = seekTo?.let { (it - origin).coerceAtLeast(0L) }
            val audition = auditionAngle?.takeIf { id ->
                entry?.montage?.takes?.any { it.id == id } == true && master?.contains(localSeek ?: localClock) == true
            }
            val pieces = remember(rendered, entry, master, audition) {
                (if (audition == null) rendered else viewProject.renderedClips(audition)).withIndex().toList()
            }
            val cardStarts = remember(p.clips) { startsOf(p.clips) }
            val renderedStarts = remember(rendered) { startsOf(rendered) }
            val cardIndex = if (editingAngles) p.clips.indexOfFirst { it.file == entry?.file }
                else cardStarts.indexOfLast { it <= clockMs }
            val layoutEdit = p.clips.getOrNull(cardIndex)?.let { card ->
                val offset = clockMs - if (editingAngles) origin else cardStarts[cardIndex]
                if (offset !in 0L until card.durationMs || audition != null) return@let null
                val sourceAt = p.groupForCard(card.file)?.let(p::masterFor)?.let { it.fromMs + offset }
                val section = sourceAt?.let { at -> card.videoLayoutSections.lastOrNull { at in it.fromMs until it.untilMs } }
                val style = section?.layers ?: card.videoLayers
                if (style?.layout == null || style.layout == VideoLayout.FULL) null
                else LayoutEdit(cardIndex, card, offset, style, section?.let { it.fromMs until it.untilMs })
            }
            val frameable = p.clips.getOrNull(cardIndex)?.takeIf {
                !editingAngles && ProjectSolid.colour(it.file) == null &&
                    clockMs < cardStarts[cardIndex] + it.durationMs
            }
            if (pieces.isNotEmpty() || p.audioClips.isNotEmpty()) {
                ProjectPreview(
                    vm, pieces, play,
                    backgroundColour = p.backgroundColour,
                    frame = frame,
                    framingDraft = framingEdit?.draft,
                    onReframe = { value -> framingEdit = framingEdit?.copy(draft = value) },
                    onOpenFraming = frameable?.let { clip -> {
                        selectedCaption = null
                        voiceover.finish()
                        seekTo = clockMs
                        framingEdit = FramingEdit(cardIndex, clip)
                    } },
                    onOpenLayout = layoutEdit?.let { edit -> {
                        framingEdit = null
                        selectedCaption = null
                        compositionEdit = edit
                    } },
                    voiceover = voiceover,
                    onPlayed = { play = null },
                    onPlaying = { index ->
                        playingNow = index?.let { renderedStarts.getOrNull(it) }?.let { at ->
                            cardStarts.indexOfLast { it <= at }.takeIf { it >= 0 }
                        }
                    },
                    // A card in the hand means the preview stands still: its own moving about got in the way of the drag.
                    carrying = carrying,
                    audioClips = if (audition == null) viewProject.audioClips else emptyList(),
                    beats = if (audition == null) audioBeats else emptyList(),
                    audioEndMs = if (audition == null) viewProject.audioEndMs else 0L,
                    clickVolume = p.clickVolume,
                    videoVolume = if (audition == null) p.videoVolume else 1.0,
                    musicVolume = p.musicVolume,
                    overlayAudio = if (audition == null) overlayAudio else VideoOverlayAudioSources(),
                    heard = musicClock,
                    captions = captions,
                    captionDraft = captionDraft,
                    onMoveCaption = { cue ->
                        vm.saveCaption(cue.copy(edited = true))
                        selectedCaption = cue.id
                    },
                    onMoveCaptionDraft = { captionDraft = it },
                    onClock = { ms, plays ->
                        clockMs = origin + ms
                        clockPlaying = plays
                    },
                    seek = localSeek,
                    onSeeked = { seekTo = null },
                    onScrub = { ms -> voiceover.finish(); selectAt(origin + ms) },
                    editorOpen = editorOpen || showVariants || videoDialog || framingEdit != null || choosingAudio || configuringMulticam || addingMedia || cutawayAt != null ||
                        syncingMulticam != null || captionDraft != null || autoCaptions,
                    keepProjectTime = p.multicamGroups.isNotEmpty() || viewProject.videoOverlays.isNotEmpty(),
                    onLiveFallback = { compositionFallback = it },
                    draftVideoFrame = if (videoDragging) ({ at ->
                        videoDraft.value?.let { draft ->
                            val index = draftStarts.indexOfLast { it <= at }
                            val base = draftBase.getOrNull(index)?.takeIf { at < draftStarts[index] + it.durationMs }
                            videoDraftFrame(at, base, if (base == null) 0L else at - draftStarts[index],
                                viewProject.videoOverlays, draft)
                        }
                    }) else null,
                )
            }
            framingEdit?.let { editing ->
                ClipFramingControls(editing.draft, frame.fit, set = { framingEdit = editing.copy(draft = it) },
                    save = { vm.setClipFraming(editing.index, editing.clip, editing.draft); framingEdit = null },
                    close = { framingEdit = null })
            }
            if (!hasMedia) {
                Column(Modifier.padding(24.dp)) {
                    Text(tr("Выделите записи в «Файлах» и нажмите «В проект». Для нескольких ракурсов откройте «Мультикам» и выберите записи.",
                        "Select recordings in Files and tap Add to project. For multiple angles, open Multicam and choose your recordings."))
                    Row {
                        TextButton({ vm.tab = Tab.FILES; vm.touch() }) { Text(tr("Файлы", "Files")) }
                        TextButton({ pickerGroup = null; configuringMulticam = true }) { Text(tr("Мультикам", "Multicam")) }
                    }
                }
            }
            if (!editingAngles && captionDraft == null) editingState.SaveableStateProvider("strip:${p.id}") {
                ProjectStrip(
                    vm, p, stale, playingNow, onPlay = {
                        framingEdit = null
                        auditionAngle = null
                        selectedOverlayId = null
                        speechSelection = captionVideoSelection(p, it)
                        val target = speechSelection as? CaptionSelection.Source
                        target?.id?.removePrefix("audio:")?.let(vm::selectAudioClip)
                        play = renderedStarts.indexOf(cardStarts[it]).takeIf { index -> index >= 0 }
                    }, onCarrying = { carrying = it }, onEditMulticam = ::editAngles,
                    onEdit = { clip ->
                        if (ProjectSolid.colour(clip.file) != null) {
                            solidToEdit = clip
                            editingSolid = true
                        } else if (vm.viewProjectPiece(clip)) {
                            play = null
                            voiceover.finish()
                        }
                    },
                    onAddFiles = { addingMedia = true },
                )
                // The same pieces in time: as wide as they last, the track under them, one line for the clock.
            }
            if (hasMedia && captionDraft == null) {
                val group = entry?.montage
                if (editingAngles && group != null && master != null) {
                    MulticamControls(vm, group, master, localClock, clockPlaying, editingAngles, audition,
                        selectedShotAt = selectedShotAt, onShotSelected = { selectedShotAt = it },
                        onHighlight = { shotHighlight = it },
                        onResult = { auditionAngle = null }, onSeek = { seekTo = origin + it },
                        onExpand = { editAngles(null) }, movingCut = movingCut, onMovingCut = { movingCut = it })
                }
                editingState.SaveableStateProvider("timeline:${p.id}:${entry?.id}") {
                    val timelineScroll = rememberScrollState()
                    Column(Modifier.weight(1f).fillMaxWidth()
                        .onGloballyPositioned { timelineBounds = it.boundsInRoot() }
                        .verticalScroll(timelineScroll)) {
                    ProjectTimeline(
                        vm, if (editingAngles) viewProject.copy(clips = rendered) else p,
                        localClock, clockPlaying, musicClock, audioBeats, dropSelection, dropEditorClipId, editingAngles,
                        audition = audition,
                        shotHighlight = shotHighlight.takeIf { editingAngles },
                        onShotSelected = { if (editingAngles) selectedShotAt = it },
                        onResult = { auditionAngle = null; selectedCaption = null },
                        onInspect = { take, at ->
                            selectedCaption = null
                            auditionAngle = take.id
                            speechSelection = entry?.let { CaptionSelection.Source("angle:${it.id}:${take.id}") }
                            if (at != null && (!clockPlaying || !take.available(master?.sourceAt(localClock) ?: -1L))) seekTo = origin + at
                        },
                        onCutawayLibrary = {
                            selectedCaption = null
                            auditionAngle = null
                            cutawayEdit = null
                            cutawayAt = localSeek ?: localClock
                        },
                        onEditCutaway = { cut, at ->
                            selectedCaption = null
                            if (movingCut) selectedShotAt = at
                            else {
                                cutawayEdit = cut
                                cutawayAt = at
                            }
                        },
                        onSeek = { ms, clip ->
                            framingEdit = null
                            selectedCaption = null
                            selectedOverlayId = null
                            selectAt(origin + ms, clip)
                            if (clip != null) speechSelection = CaptionSelection.Source("audio:$clip")
                            seekTo = origin + ms
                        },
                        selectedOverlay = selectedOverlayId,
                        onOverlaySelected = { overlay, at ->
                            selectedOverlayId = overlay.id
                            selectedCaption = null
                            seekTo = at
                        },
                        onOverlayEdited = { overlay -> editingOverlay = overlay to (seekTo ?: clockMs) },
                        onOverlayDragFocus = { overlay ->
                            selectedCaption = null
                            selectedOverlayId = overlay.id
                        },
                        onVideoDraft = { videoDraft.value = it },
                        onSplitSourceEdited = { source, at ->
                            selectedCaption = null
                            selectedOverlayId = null
                            framingEdit = null
                            seekTo = at
                            compositionEdit = LayoutEdit(source.index, source.parent, at - source.startMs,
                                source.parent.videoLayers, zone = source.zone)
                        },
                        onCaptionVideoSelected = { index ->
                            speechSelection = if (editingAngles) master?.let { CaptionSelection.Source("audio:${it.id}") }
                                else captionVideoSelection(p, index)
                        },
                        captionVideoIndex = (speechSelection as? CaptionSelection.Video)?.index,
                        verticalScroll = timelineScroll,
                        captions = captions,
                        selectedCaption = selectedCaption,
                        onCaptionDeselect = { selectedCaption = null },
                        onCaptionTools = { captionTools = true },
                        onCaptionTap = { item, at ->
                            framingEdit = null
                            auditionAngle = null
                            dropSelection.value = null
                            dropEditorClipId.value = null
                            selectedCaption = item?.cue?.id
                            seekTo = origin + at
                        },
                        onMoveCaption = { item, from, until ->
                            selectedCaption = item.cue.id
                            vm.moveCaption(item.cue, entry?.id, from, until)
                        },
                    )
                    }
                }
            }
        }
        val editingText = captionDraft
        if (editingText != null) {
            BackHandler { captionDraft = null }
            val styleCount = 1 + p.textCues.count {
                it.id != editingText.id && it.kind == editingText.kind && it.inCaptionScope(entry?.id)
            }
            CaptionEditor(editingText, { captionDraft = it }, styleCount, onSave = { all, height ->
                val old = p.textCues.firstOrNull { it.id == editingText.id }
                vm.saveCaption(editingText.copy(text = editingText.text.trim(),
                    edited = editingText.edited || old?.text != editingText.text || !all && old?.style != editingText.style),
                    all, entry?.id, applyHeightToSubtitles = height)
                selectedCaption = editingText.id
                captionDraft = null
            }, onDelete = if (p.textCues.any { it.id == editingText.id }) ({
                vm.deleteCaption(editingText.id)
                captionDraft = null
                selectedCaption = null
            }) else null, onClose = { captionDraft = null }, modifier = Modifier.weight(1.25f))
        } else ProjectMusicLane(vm, viewProject, toolAudio, (clockMs - origin).coerceAtLeast(0L), choosingAudio,
            selectedOverlayId = selectedOverlayId.takeUnless { editingAngles },
            groupId = entry?.id, onChooseAudio = { choosingAudio = it },
            onVoiceover = { voiceSettings = true },
            onOpenCaptions = { captionTools = true },
            onOpenVideo = { videoTools = true },
            onOpenMulticam = {
                if (entry == null) managingGroups = true
                else { pickerGroup = entry.id; configuringMulticam = true }
            },
            onOpenDrops = {
                dropSelection.value = null
                dropEditorClipId.value = toolAudio?.id
            },
        )
        if (captionTools) {
            val selected = captions.firstOrNull { it.cue.id == selectedCaption }
            val speech = speechSelection?.takeIf { target ->
                when (target) {
                    is CaptionSelection.Video -> p.clips.getOrNull(target.index) != null
                    is CaptionSelection.Source -> p.captionSources().any { it.id == target.id }
                }
            }
            fun addText(kind: TextCueKind) {
                captionTools = false
                val length = maxOf(viewProject.audioEndMs, viewProject.overlayEndMs, viewProject.clips.sumOf { it.durationMs })
                if (length > 0) {
                    val start = (clockMs - origin).coerceIn(0L, (length - 100L).coerceAtLeast(0L))
                    val style = if (kind == TextCueKind.TITLE) TitlePreset.OPENING.style else AppPrefs.captionPreset.style
                    captionDraft = ProjectTextCue(java.util.UUID.randomUUID().toString(), "", start, minOf(length, start + 3_000L),
                        style = style, groupId = entry?.id, kind = kind)
                }
            }
            CaptionTools(onAdd = { addText(TextCueKind.CAPTION) }, onAddTitle = { addText(TextCueKind.TITLE) },
                onAutomatic = { captionTools = false; autoCaptionSelection = null; autoCaptions = true },
                selectedKind = selected?.cue?.kind, inGroup = entry != null,
                onSelected = speech?.let { target ->
                    { captionTools = false; autoCaptionSelection = target; autoCaptions = true }
                }, onEdit = selected?.let { item ->
                { captionTools = false; captionDraft = item.cue; seekTo = origin + item.fromMs }
            }, onClear = if (p.textCues.any { it.kind == TextCueKind.CAPTION && it.inCaptionScope(entry?.id) }) ({
                vm.clearCaptions(entry?.id)
                selectedCaption = null
                captionTools = false
            }) else null, onClose = { captionTools = false })
        }
        if (autoCaptions) AutoCaptionsSheet(vm, p, entry?.id, autoCaptionSelection) { autoCaptions = false }
        if (managingGroups) MulticamGroupsDialog(vm, p, onDismiss = { managingGroups = false },
            onOpen = { id -> managingGroups = false; editAngles(id) },
            onNew = { managingGroups = false; pickerGroup = null; configuringMulticam = true })
        if (configuringMulticam) MulticamSetup(vm, p, groupId = pickerGroup, onDismiss = { configuringMulticam = false })
        if (addingMedia) MulticamSetup(vm, p, addMedia = true, onAddSolid = {
            addingMedia = false
            solidToEdit = null
            editingSolid = true
        }, onDismiss = { addingMedia = false })
        if (projectSettings) ProjectFrameDialog(frame, p.backgroundColour, save = { settings, colour ->
            vm.setProjectFrame(settings, colour)
            projectSettings = false
        }, close = { projectSettings = false })
        if (editingSolid) SolidClipDialog(solidToEdit, p.backgroundColour, save = { colour, duration ->
            vm.saveSolidClip(solidToEdit, colour, duration)
            editingSolid = false
        }, close = { editingSolid = false })
        if (entry != null && addingCutaways) {
            MulticamSetup(vm, p, groupId = entry.id, addCutaways = true, onDismiss = { addingCutaways = false })
        }
        val insertionAt = cutawayAt
        if (entry != null && cutawaySheetOpen && insertionAt != null) {
            val duration = p.masterFor(entry)?.durationMs ?: 0L
            MulticamCutawaySheet(vm, entry, insertionAt, insertionAt in 0 until duration, cutawayEdit,
                onAdd = { addingCutaways = true }, onClose = { cutawayAt = null; cutawayEdit = null })
        }
        if (voiceSettings) VoiceoverSettings(
            voiceover, canStart = hasMedia && !editingAngles && (clockPlaying || voiceover.autoStart) && auditionAngle == null,
            waitingForPlayback = hasMedia && !clockPlaying && !voiceover.autoStart,
            onRecord = { voiceSettings = false; toggleVoiceover() },
            onDismiss = { voiceSettings = false },
        )
    }
}
/**
 * How to save the project as one video: as shot (fast, pieces start on key frames) or precisely (re-encoded, cut where
 * marked, photos held) — always asked, since the two differ in both time and result. A project with a photo is only
 * saved precisely; one with a piece out of reach waits for the camera.
 */
private fun captionVideoSelection(project: Project, index: Int): CaptionSelection? {
    val clip = project.clips.getOrNull(index) ?: return null
    val group = project.multicamGroups.firstOrNull { it.file == clip.file }
    if (group != null) return CaptionSelection.Source("audio:${group.masterId}")
    return if (clip.role == ProjectClip.Role.STILL) null else CaptionSelection.Video(index)
}

@Composable
private fun SaveProjectDialog(vm: CameraController, p: Project, onDismiss: () -> Unit) {
    val hasMulticam = p.multicamGroups.isNotEmpty()
    val text = remember(p) { p.positionedText() }
    val hasSubtitles = text.any { it.cue.kind == TextCueKind.CAPTION }
    val hasTitles = text.any { it.cue.kind == TextCueKind.TITLE }
    var subtitles by remember { mutableStateOf(true) }
    val hasText = hasTitles || subtitles && hasSubtitles
    val customBackground = p.backgroundColour != 0xff000000.toInt()
    val solids = p.clips.any { ProjectSolid.colour(it.file) != null }
    val rendered = remember(p.clips, p.multicamGroups, p.audioClips, p.videoOverlays) { p.renderedClips() }
    val hasLayers = rendered.any { it.hasCompositing }
    val hasBackgroundTail = p.audioEndMs > rendered.sumOf { it.durationMs }
    val framing = ProjectExport.requiresFraming(p.frame, rendered)
    val canCopy = !hasText && !hasMulticam && !customBackground &&
        !hasBackgroundTail && !framing && ProjectExport.canCopy(rendered)
    val coloured = remember(p.clips) { vm.projectHasColour(p) }
    var preferPrecise by remember { mutableStateOf(!canCopy || coloured) }
    val precise = !canCopy || preferPrecise
    var sound by remember { mutableStateOf(true) }
    val away = vm.projectUnreachable(p)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Save, null) },
        title = { Text(tr("Сохранить видео проекта", "Save the project's video")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = canCopy) { preferPrecise = false },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(!precise, { preferPrecise = false }, enabled = canCopy)
                    Column {
                        Text(tr("Быстро — как снято", "Fast — as shot"))
                        Text(
                            if (hasMulticam) tr(
                                "В проекте есть мультикам. Его склейки экспортируются в режиме «Точно».",
                                "Multicam edits are exported in Precise mode.",
                            )
                            else if (hasText) tr("Текст на видео экспортируется в режиме «Точно».", "On-screen text is exported in Precise mode.")
                            else if (hasLayers) tr("Наложения и раскладки требуют режима «Точно».", "Video layers require Precise export.")
                            else if (rendered.isEmpty()) tr("Для быстрого экспорта нужен видеоклип.", "Fast export requires a video clip.")
                            else if (solids || customBackground || hasBackgroundTail) tr("Фон и однотонные клипы экспортируются в режиме «Точно».",
                                "Background and solid clips are exported in Precise mode.")
                            else if (framing) tr("Кадрирование и формат проекта требуют режима «Точно».", "Framing requires Precise export.")
                            else if (!canCopy) tr("В проекте есть фото — только точно", "The project has photos — precise only")
                            else if (coloured) tr(
                                "Без перекодирования; цвет, настроенный в файлах, не сохранится",
                                "No re-encoding; the colour set in the files is not kept",
                            ) else tr(
                                "Без перекодирования, качество оригинала; куски начинаются с ближайшего ключевого кадра",
                                "No re-encoding, the original quality; clips start on the nearest key frame",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (canCopy && coloured) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp).clickable { preferPrecise = true },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(precise, { preferPrecise = true })
                    Column {
                        Text(tr("Точно — с перекодированием", "Precise — re-encoded"))
                        Text(
                            tr(
                                "Каждый кусок ровно по отметкам, с цветом файлов, фото — свою длину; заметно дольше",
                                "Every clip exactly as marked, with the files' colour, photos for their length; takes much longer",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp).clickable { sound = !sound },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(sound, { sound = it })
                    Text(tr("Со звуком", "With sound"))
                }
                if (hasSubtitles) {
                    Row(
                        Modifier.fillMaxWidth().clickable { subtitles = !subtitles },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(subtitles, { subtitles = it })
                        Text(tr("Добавить субтитры", "Include subtitles"))
                    }
                }
                if (away > 0) {
                    Text(
                        tr("%s кусков без файла — подключите камеру", "%s clips without their file — connect the camera").format(away),
                        Modifier.padding(top = 8.dp),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton({ vm.exportProject(p, precise, sound, subtitles); onDismiss() }, enabled = away == 0) {
                Text(tr("Сохранить", "Save"))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(tr("Отмена", "Cancel")) } },
    )
}
