package app.goultra.transfer.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.goultra.transfer.R
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.goultra.transfer.camera.CameraFile
import app.goultra.transfer.camera.MediaKind
import app.goultra.transfer.camera.Project
import app.goultra.transfer.camera.ProjectPlacement
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The day header's date: the month names and the order of the chosen language (Chinese and Japanese write it as 年月日). */
private fun dayFormat(): DateTimeFormatter {
    val tag = AppPrefs.languageTag
    val pattern = when (tag) {
        "ru" -> "d MMMM yyyy, EEEE"
        "zh", "ja" -> "yyyy年M月d日"
        else -> "EEEE, MMMM d, yyyy"
    }
    return DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag(tag))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    controller: CameraController,
    onConnect: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onShareLog: () -> Unit,
    onRecord: () -> Unit,
    onOpenOsc: () -> Unit,
) {
    val vm = controller
    var showHelp by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (showHelp) HelpDialog { showHelp = false }
    // Asking for the camera brings back the link hints put away with ×.
    val connect = { vm.showLinkHints(); onConnect() }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }
    val selectionCount = vm.selected.size
    // A project open on its own screen is an editor: the app's top bar and the tabs step aside so the screen is all
    // project (asked for on the phone, 07.11 — the save and export buttons will live in its own header).
    val editor = vm.tab == Tab.PROJECTS && vm.seenProject != null
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        topBar = {
            if (!editor) TopAppBar(
                title = {
                    Text(when {
                        selectionCount > 0 -> tr("Выбрано: %s", "Selected: %s").format(selectionCount)
                        vm.editorOnly -> tr("Видеоредактор", "Video editor")
                        else -> stringResource(R.string.app_name)
                    })
                },
                navigationIcon = {
                    if (selectionCount > 0) {
                        IconButton(vm::clearSelection) { Icon(Icons.Filled.Close, tr("Снять выбор", "Clear selection")) }
                    }
                },
                actions = {
                    // The «камера не подключена» bar put away: connecting from up here.
                    if (!vm.editorOnly && vm.connectBarHidden && vm.tab == Tab.FILES && selectionCount == 0 && vm.conn != ConnState.Connected && vm.conn !is ConnState.Working) {
                        IconButton(connect) { Icon(Icons.Filled.Videocam, tr("Подключить камеру", "Connect the camera")) }
                    }
                    // Videos and photos from elsewhere on the phone, to view, cut and colour (with or without the camera).
                    if (vm.tab == Tab.FILES && selectionCount == 0) {
                        val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> vm.addFiles(uris) }
                        IconButton({ pick.launch(arrayOf("video/*", "image/*", "audio/*")) }) {
                            Icon(Icons.Filled.LibraryAdd, tr("Добавить с телефона", "Add from the phone"))
                        }
                    }
                    if (vm.conn == ConnState.Connected || (vm.tab == Tab.CAMERA && vm.conn == ConnState.Remote)) {
                        IconButton(vm::refresh, enabled = vm.download == null) { Icon(Icons.Filled.Refresh, tr("Обновить", "Refresh")) }
                    }
                    var menu by remember { mutableStateOf(false) }
                    var showSettings by remember { mutableStateOf(false) }
                    var showCamera by remember { mutableStateOf(false) }
                    var showAbout by remember { mutableStateOf(false) }
                    if (showSettings) AppSettingsDialog(vm) { showSettings = false }
                    if (showCamera) CameraInfoDialog(vm) { showCamera = false }
                    if (showAbout) AboutDialog { showAbout = false }
                    // A newer build of our own channel: offered by the daily check or ⋮ → «Проверить обновление».
                    vm.update?.let { UpdateDialog(vm, it) { vm.dismissUpdate() } }
                    IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, tr("Меню", "Menu")) }
                    DropdownMenu(menu, { menu = false }) {
                        if (!vm.editorOnly) DropdownMenuItem({ Text(tr("Камера", "Camera")) }, { menu = false; showCamera = true })
                        if (!vm.editorOnly && vm.conn != ConnState.Idle) {
                            DropdownMenuItem({ Text(tr("Отключиться", "Disconnect")) }, { menu = false; vm.disconnect() })
                        }
                        DropdownMenuItem({ Text(tr("Настройки", "Settings")) }, { menu = false; showSettings = true })
                        DropdownMenuItem({ Text(tr("Справка", "Help")) }, { menu = false; showHelp = true })
                        DropdownMenuItem({ Text(tr("О приложении", "About")) }, { menu = false; showAbout = true })
                        DropdownMenuItem({ Text(tr("Проверить обновление", "Check for updates")) }, { menu = false; vm.checkUpdate(manual = true) })
                        if (!vm.editorOnly) DropdownMenuItem({ Text(tr("Настроить камеру заново", "Set up the camera again")) }, { menu = false; vm.restartOnboarding() })
                        if (!vm.editorOnly) DropdownMenuItem({ Text(tr("Другая камера (альфа)…", "Another camera (alpha)…")) }, { menu = false; onOpenOsc() })
                        DropdownMenuItem({ Text(tr("Отправить журнал", "Send log")) }, { menu = false; onShareLog() })
                        // Developer tools, in debug builds only.
                        if (vm.isDebugBuild && !vm.editorOnly) {
                            DropdownMenuItem({ Text(tr("Диагностика", "Diagnostics")) }, { menu = false; onOpenDiagnostics() })
                        }
                        if (vm.isDebugBuild && vm.isLinked) {
                            DropdownMenuItem(
                                {
                                    Text(
                                        if (vm.selfTestRunning) tr("Самопроверка идёт…", "Self-test running…")
                                        else tr("Самопроверка настроек", "Settings self-test"),
                                    )
                                },
                                { menu = false; vm.selfTest() },
                                enabled = !vm.selfTestRunning,
                            )
                        }
                    }
                },
            )
        },
        bottomBar = { if (vm.tab == Tab.FILES) BottomPanel(vm) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (!editor) TabRow(selectedTabIndex = if (vm.editorOnly) {
                if (vm.tab == Tab.PROJECTS) 1 else 0
            } else vm.tab.ordinal) {
                Tab(vm.tab == Tab.FILES, { vm.tab = Tab.FILES; vm.touch() }, text = { Text(tr("Файлы", "Files")) })
                if (!vm.editorOnly) Tab(vm.tab == Tab.CAMERA, { vm.tab = Tab.CAMERA; vm.touch() }, text = { Text(tr("Камера", "Camera")) })
                Tab(vm.tab == Tab.PROJECTS, { vm.tab = Tab.PROJECTS; vm.touch() }, text = { Text(tr("Проекты", "Projects")) })
            }
            if (!editor && !vm.editorOnly) PhoneRadiosBanner(vm)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    !vm.editorOnly && vm.tab == Tab.CAMERA -> CameraTab(vm, connect, onRecord)
                    vm.tab == Tab.PROJECTS -> {
                        val open = vm.seenProject
                        if (open == null) ProjectsTab(vm) else androidx.compose.runtime.key(open.id) { ProjectScreen(vm, open) }
                        // The file editor opens over the project screen as well: a card taps through to its piece.
                        vm.viewing?.let { FileViewer(vm, it, snackbar, vm.projectEditorStartMs) { vm.viewing = null } }
                    }
                    vm.editorOnly || vm.conn == ConnState.Connected -> FileGrid(vm, snackbar)
                    // No camera: what is already on the phone, with the way to connect above it.
                    vm.listedFiles.isNotEmpty() || vm.fileProject != null -> Column(Modifier.fillMaxSize()) {
                        if (!vm.connectBarHidden) ConnectBar(vm.conn, connect, vm::hideConnectBar)
                        FileGrid(vm, snackbar)
                    }
                    else -> ConnectPanel(vm.conn, connect, onRecord)
                }
            }
        }
    }
    vm.projectExportResult?.let {
        ProjectExportResultDialog(it, vm.inBackground, vm::dismissProjectExportResult)
    }
    // Phone turned sideways on the camera tab: full-screen live view (the tilt sensor runs only here).
    var sideways = 0
    if (vm.tab == Tab.CAMERA && vm.conn == ConnState.Connected) {
        sideways = rememberSidewaysRotation()
        if (sideways != 0) LandscapeLive(vm, sideways, onRecord)
    }
    // Messages away from the controls (they are at the bottom): under the tabs, or mid-screen turned with the
    // picture when the phone is sideways.
    if (vm.viewing == null) {
        SnackbarHost(
            snackbar,
            Modifier.align(if (sideways != 0) Alignment.Center else Alignment.TopCenter)
                .padding(top = if (sideways != 0) 0.dp else 150.dp)
                .graphicsLayer { rotationZ = sideways.toFloat() },
        )
    }
    }
}

@Composable
private fun ConnectPanel(state: ConnState, onConnect: () -> Unit, onRecord: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Which camera this is about; its LED pulses while connecting.
        CameraArt(Modifier.fillMaxWidth(0.62f).widthIn(max = 320.dp), withPod = true, blinking = state is ConnState.Working)
        Spacer(Modifier.height(28.dp))
        when (state) {
            is ConnState.Working -> {
                LinearProgressIndicator(Modifier.widthIn(max = 200.dp).fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                Text(state.step.text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
            else -> {
                Text(
                    if (state == ConnState.Remote) tr("Подключено только по Bluetooth", "Connected over Bluetooth only") else tr("Камера не подключена", "Camera not connected"),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                if (state is ConnState.Failed) {
                    Text(
                        state.message.text,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                Text(
                    tr(
                        "Включать камеру не нужно — приложение разбудит её по Bluetooth. " +
                            "При самом первом подключении включите её кнопкой.",
                        "No need to switch the camera on — the app wakes it over Bluetooth. " +
                            "For the very first connection, switch it on with its button.",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 360.dp),
                )
                Spacer(Modifier.height(24.dp))
                Button(onConnect) { Text(if (state == ConnState.Remote) tr("Подключиться по Wi-Fi", "Connect over Wi-Fi") else tr("Подключиться", "Connect")) }
                Spacer(Modifier.height(8.dp))
                TextButton(onRecord) { Text(tr("● Разбудить и начать запись", "● Wake up and start recording")) }
            }
        }
    }
}

/** Above the phone's files while the camera isn't connected: the link state and «Подключиться». */
@Composable
private fun ConnectBar(state: ConnState, onConnect: () -> Unit, onHide: () -> Unit) {
    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    when (state) {
                        is ConnState.Working -> state.step.text
                        ConnState.Remote -> tr("Подключено только по Bluetooth", "Connected over Bluetooth only")
                        else -> tr("Камера не подключена", "Camera not connected")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    if (state is ConnState.Failed) state.message.text else tr("Показаны файлы на телефоне", "Showing the files on the phone"),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state is ConnState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state is ConnState.Working) {
                CircularProgressIndicator(Modifier.padding(end = 8.dp).size(22.dp), strokeWidth = 2.dp)
            } else {
                TextButton(onConnect) { Text(if (state == ConnState.Remote) tr("Подключиться по Wi-Fi", "Connect over Wi-Fi") else tr("Подключиться", "Connect")) }
                // Working without the camera: away until the next start or «Подключиться» (the camera icon on top).
                IconButton(onHide) { Icon(Icons.Filled.Close, tr("Скрыть", "Hide")) }
            }
        }
    }
}

@Composable
private fun FileGrid(vm: CameraController, snackbar: SnackbarHostState) {
    val scope = rememberCoroutineScope()
    /** Everything opens in the in-app viewer: the phone's copy when there is one, otherwise from the camera. */
    fun open(file: CameraFile) {
        if (file.isOnPhone) {
            vm.view(file)
            return
        }
        // From the camera: the phone's copy when downloaded (a live photo stays the camera's — its cover choice).
        scope.launch { vm.view(vm.withPhoneCopy(file)) }
    }
    // With the camera there, one selection is either the card's files or the phone's (its first file decides): the
    // bottom bar then offers what fits — download / delete, or share / paste colour / take off the list.
    val selectionOnPhone = vm.selectedFiles.firstOrNull()?.isOnPhone
    fun selectable(file: CameraFile) = vm.showsPhone || selectionOnPhone == null || selectionOnPhone == file.isOnPhone
    // A file of the other side: say why it isn't taken (no answer felt like a stuck phone).
    fun notSelectable() {
        vm.message = if (selectionOnPhone == true) {
            tr("Выбраны файлы телефона — файлы камеры к ним не добавить. Снимите выбор, чтобы выбрать файлы камеры.", "Phone files are selected — camera files can't join them. Clear the selection to pick camera files.")
        } else {
            tr("Выбраны файлы камеры — файлы телефона к ним не добавить. Снимите выбор, чтобы выбрать файлы телефона.", "Camera files are selected — phone files can't join them. Clear the selection to pick phone files.")
        }
    }
    vm.viewing?.let { FileViewer(vm, it, snackbar) { vm.viewing = null } }
    val files = vm.visibleFiles
    val project = vm.fileProject
    var projectsMenu by remember { mutableStateOf(false) }
    var audioPreview by remember { mutableStateOf<CameraFile?>(null) }
    val context = LocalContext.current
    val playingAudio = audioPreview?.takeIf { audio ->
        vm.viewing == null && !vm.inBackground && vm.selected.isEmpty() && files.any { it.localUri == audio.localUri }
    }
    LaunchedEffect(playingAudio) { if (playingAudio == null) audioPreview = null }
    if (playingAudio != null) {
        val awake = LocalScreenAwake.current
        DisposableEffect(playingAudio, awake) {
            val player = ExoPlayer.Builder(context).build()
            val stopObserving = awake?.observe(player)
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED && audioPreview == playingAudio) audioPreview = null
                }
                override fun onPlayerError(error: PlaybackException) {
                    if (audioPreview == playingAudio) {
                        audioPreview = null
                        vm.message = tr("Предпросмотр недоступен", "Preview unavailable")
                    }
                }
            })
            player.setMediaItem(MediaItem.fromUri(checkNotNull(playingAudio.localUri)))
            player.prepare()
            player.play()
            onDispose {
                stopObserving?.invoke()
                player.release()
            }
        }
    }
    val byDay = remember(files) { files.groupBy { it.created?.toLocalDate() } }
    val gridState = rememberLazyGridState()
    LaunchedEffect(vm.filter, project?.id) { gridState.scrollToItem(0) }
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.firstVisibleItemIndex }.collect { vm.touch() } // scrolling counts as activity
    }
    Column(Modifier.fillMaxSize()) {
        // Scrolls sideways when the chips don't fit (narrow screens, large font).
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Counted once per change of the list (vm.filterCounts), not on every tap.
            val counts = vm.filterCounts
            val pick = vm::chooseFilter
            FilterChip(project == null && vm.filter == Filter.ALL, { pick(Filter.ALL) }, { Text(tr("Все %s", "All %s").format(counts.all)) })
            if (vm.projects.isNotEmpty()) Box {
                FilterChip(project != null, { projectsMenu = true }, {
                    Text(project?.let(vm::projectLabel) ?: tr("Проекты", "Projects"), Modifier.widthIn(max = 160.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                })
                DropdownMenu(projectsMenu, { projectsMenu = false }) {
                    for (item in vm.projects) {
                        DropdownMenuItem(text = { Text(vm.projectLabel(item), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            onClick = { projectsMenu = false; vm.showProjectFiles(item) })
                    }
                }
            }
            if (project != null) IconButton({ vm.openFileProject(project) }) {
                Icon(Icons.Filled.FolderOpen, tr("Открыть проект", "Open project"))
            }
            if (!vm.editorOnly && !vm.showsPhone) {
                FilterChip(vm.filter == Filter.CAMERA, { pick(Filter.CAMERA) }, { Text(tr("Камера %s", "Camera %s").format(counts.camera)) })
            }
            FilterChip(vm.filter == Filter.PHOTO, { pick(Filter.PHOTO) }, { Text(tr("Фото %s", "Photos %s").format(counts.photos)) })
            FilterChip(vm.filter == Filter.VIDEO, { pick(Filter.VIDEO) }, { Text(tr("Видео %s", "Videos %s").format(counts.videos)) })
            // The rest only when there is something in them (or picked).
            @Composable
            fun Extra(f: Filter, count: Int, label: String) {
                if (count > 0 || vm.filter == f) FilterChip(vm.filter == f, { pick(f) }, { Text("$label $count") })
            }
            Extra(Filter.AUDIO, counts.all - counts.photos - counts.videos, tr("Аудио", "Audio"))
            Extra(Filter.FAVORITE, counts.favorites, "♥")
            Extra(Filter.ADDED, counts.added, tr("Добавленные", "Added"))
            Extra(Filter.COLOURED, counts.coloured, tr("Свой цвет", "Own colour"))
            Extra(Filter.SAVED, counts.saved, tr("Сохранённые", "Saved"))
        }
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(110.dp),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (files.isEmpty() && (project != null || vm.filter == Filter.CAMERA)) {
                item(key = "empty-files", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        if (project == null) tr("На камере нет файлов", "No files on the camera")
                        else tr("Ничего не найдено", "No results"),
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            byDay.forEach { (day, dayFiles) ->
                item(key = "day-$day", span = { GridItemSpan(maxLineSpan) }) {
                    DayHeader(day, dayFiles.size)
                }
                items(dayFiles, key = { it.uri }) { file ->
                    // A file the camera lists but that isn't on the card (HTTP 404): shown marked, never opened.
                    val missing = !file.isOnPhone && file.name in vm.missingFiles
                    FileTile(
                        file = file,
                        selected = file.name in vm.selected,
                        missing = missing,
                        // On the phone list everything is downloaded: no mark needed.
                        downloaded = !file.isOnPhone && file.name in vm.downloaded,
                        favorite = file.name in vm.favorites,
                        coloured = file.kind == MediaKind.VIDEO && vm.hasLook(file),
                        phoneOnly = file.isOnPhone && !vm.showsPhone,
                        added = file.isAdded,
                        // Already in a project (by name — the camera's file and its phone copy are the same shot).
                        inProject = file.name in vm.projectFiles,
                        // With the video's own colour on it; drawn again when a colour changes.
                        loadThumbnail = { vm.tileImage(it) },
                        audioPlaying = playingAudio?.localUri == file.localUri && playingAudio != null,
                        onAudioPreview = if (file.kind == MediaKind.AUDIO && file.localUri != null && vm.selected.isEmpty()) ({
                            audioPreview = if (playingAudio?.localUri == file.localUri) null else file
                        }) else null,
                        colourKey = if (file.kind == MediaKind.VIDEO || vm.canColourPhoto(file)) vm.lookKeys[file.name] else null,
                        // Tap opens; long press starts selecting, then taps add / remove (like a gallery). On the
                        // phone list a selection is for sharing; with the camera it is for its card (download,
                        // delete), so files only on the phone just open. A missing file only says what it is.
                        onClick = {
                            when {
                                missing -> vm.missingFileMessage()
                                vm.selected.isEmpty() -> open(file)
                                selectable(file) -> vm.toggle(file)
                                else -> notSelectable()
                            }
                        },
                        onLongClick = {
                            when {
                                missing -> vm.missingFileMessage()
                                selectable(file) -> vm.toggle(file)
                                else -> notSelectable()
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DayHeader(day: LocalDate?, count: Int) {
    Text(
        (day?.format(dayFormat()) ?: tr("Без даты", "No date")) + " · $count",
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileTile(
    file: CameraFile,
    selected: Boolean,
    missing: Boolean,
    downloaded: Boolean,
    favorite: Boolean,
    coloured: Boolean,
    phoneOnly: Boolean,
    added: Boolean,
    inProject: Boolean,
    loadThumbnail: suspend (CameraFile) -> ImageBitmap?,
    audioPlaying: Boolean,
    onAudioPreview: (() -> Unit)?,
    colourKey: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    // Keyed by size too: a just-shot RAW gets its size a moment later, by then its paired .jpg (the preview) exists.
    // A just-taken shot may not be readable yet (the camera is still writing it): fresh files retry a few times.
    // And by the phone copy: a file saved again under the same name is a new gallery item.
    val thumb by produceState<ImageBitmap?>(null, file.uri, file.size, file.localUri, colourKey) {
        if (file.kind == MediaKind.AUDIO) return@produceState
        val fresh = file.created?.isAfter(java.time.LocalDateTime.now().minusMinutes(10)) == true
        var attempt = 0
        while (true) {
            value = loadThumbnail(file)
            if (value != null || !fresh || ++attempt > 3) break
            kotlinx.coroutines.delay(2_000L * attempt)
        }
    }
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        thumb?.let { Image(it, file.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Text(
                if (file.kind == MediaKind.AUDIO) file.name else file.name.substringBefore('_'),
                Modifier.align(Alignment.Center).padding(horizontal = 8.dp)
                    .padding(bottom = if (onAudioPreview != null) 32.dp else 0.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        if (onAudioPreview != null) IconButton(onAudioPreview,
            Modifier.align(Alignment.Center).padding(top = 46.dp).size(48.dp)) {
            Icon(if (audioPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                if (audioPlaying) tr("Стоп", "Stop") else tr("Играть", "Play"))
        }
        val label = when {
            missing -> null // the badge below says «нет на карте»
            file.kind == MediaKind.AUDIO -> "♫ " + (file.durationSec?.let(::formatDuration) ?: "")
            file.kind == MediaKind.VIDEO -> "▶ " + (file.durationSec?.let(::formatDuration) ?: "")
            file.name.endsWith(".dng", ignoreCase = true) -> "RAW"
            file.isLive -> "LIVE"
            else -> null
        }
        if (missing) {
            // The camera lists it but answers 404 for the file: dim the tile and name the trouble.
            Box(Modifier.matchParentSizeOverlay().background(Color(0x8A000000)))
            Badge(tr("нет на карте", "not on the card"), Modifier.align(Alignment.BottomStart), warn = true)
        } else {
            label?.let { Badge(it, Modifier.align(Alignment.BottomStart)) }
        }
        if (favorite) {
            Icon(
                Icons.Filled.Favorite, tr("Избранное", "Favorite"),
                Modifier.align(Alignment.TopStart).padding(5.dp).size(18.dp),
                tint = Color(0xFFFF5252),
            )
        }
        if (coloured) {
            // A colour of its own set in the viewer (or pasted).
            Box(
                Modifier.align(Alignment.TopStart).padding(start = if (favorite) 27.dp else 5.dp, top = 5.dp).size(18.dp)
                    .background(Color(0x99000000), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Palette, tr("Свой цвет", "Own colour"), Modifier.size(12.dp), tint = MARK_COLOR) }
        }
        if (added) {
            // Added from elsewhere on the phone.
            Box(
                Modifier.align(Alignment.BottomEnd).padding(4.dp).size(18.dp)
                    .background(Color(0x99000000), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.FolderOpen, tr("Добавлен с телефона", "Added from the phone"), Modifier.size(12.dp), tint = Color.White) }
        } else if (phoneOnly) {
            // Only on the phone (a clip made here, or deleted from the card).
            Box(
                Modifier.align(Alignment.BottomEnd).padding(4.dp).size(18.dp)
                    .background(Color(0x99000000), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.PhoneAndroid, tr("Только на телефоне", "On the phone only"), Modifier.size(12.dp), tint = Color.White) }
        }
        if (downloaded) {
            Box(
                Modifier.align(Alignment.BottomEnd).padding(4.dp).size(18.dp)
                    .background(Color(0xFF2E7D32), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Check, tr("Скачано", "Downloaded"), Modifier.size(13.dp), tint = Color.White) }
        }
        if (inProject) {
            // Taken into a project (any of them): the mark shows while scrolling, so a file already used is not added
            // a second time. The same green the auto montage's badge wears on a project's cards.
            Box(
                Modifier.align(Alignment.TopEnd).padding(5.dp).size(18.dp)
                    .background(Color(0xCC0B6E4F), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, tr("В проекте", "In a project"), Modifier.size(12.dp), tint = Color.White) }
        }
        if (selected) {
            Box(Modifier.matchParentSizeOverlay())
            Box(
                Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Check, tr("Выбрано", "Selected"), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary) }
        }
    }
}

/** « · пачка 3 из 10» while a batch save runs. */
private fun batchNote(vm: CameraController): String = vm.batch?.let { tr(" · пачка %s из %s", " · batch %s of %s").format(it.index, it.count) } ?: ""

/**
 * The save of several videos at once, with the choices of the viewer's «Сохранить» applied to each: whole / each one's
 * marked pieces, as shot / each one's own colour, sound on / off; camera files with colour downloaded first or read
 * straight from the camera. Videos with nothing to save are skipped; nothing is overwritten.
 */
@Composable
private fun BatchSaveDialog(vm: CameraController, videos: List<CameraFile>, onDismiss: () -> Unit) {
    var marked by remember { mutableStateOf(false) }
    var colour by remember { mutableStateOf(videos.any { vm.hasLook(it) }) }
    var sound by remember { mutableStateOf(true) }
    var direct by remember { mutableStateOf(false) }
    val onCamera = videos.any { !it.isOnPhone }
    val nothing = !marked && !colour && sound && !onCamera
    @Composable
    fun Choice(selected: Boolean, onClick: () -> Unit, label: String, note: String? = null) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected, onClick)
            Column {
                Text(label)
                if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Сохранить %s видео", "Save %s videos").format(videos.size)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Choice(!marked, { marked = false }, tr("Целиком", "Whole videos"))
                Choice(marked, { marked = true }, tr("Только отмеченное", "Marked pieces only"), tr("у каждого — свои куски; без кусков — пропускается", "each its own pieces; one without any is skipped"))
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Choice(!colour, { colour = false }, tr("Как снято", "As shot"))
                Choice(colour, { colour = true }, tr("С моим цветом", "With my colour"), tr("у каждого — свой; без своего цвета — как снято", "each its own; one without stays as shot"))
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Row(Modifier.fillMaxWidth().clickable { sound = !sound }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Звук", "Sound"))
                        Text(if (sound) tr("сохраняется", "kept") else tr("без звука — быстрее", "no sound — faster"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(sound, { sound = it })
                }
                if (onCamera && colour) {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Choice(!direct, { direct = false }, tr("Скачать оригиналы, потом сохранить", "Download the originals, then save"))
                    Choice(direct, { direct = true }, tr("Прямо с камеры", "Straight from the camera"), tr("только нужное; камера на связи всё время", "only what is needed; the camera stays connected"))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (nothing) tr("Все эти видео уже на телефоне.", "These videos are already on the phone.")
                    else tr("По очереди, с общим «Стоп». Занятые имена получат номер — ничего не перезаписывается.", "One after another, one «Stop» for all. Taken names get a number — nothing is overwritten."),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton({ vm.saveBatch(videos, marked, colour, sound, direct); onDismiss() }, enabled = !nothing) { Text(tr("Сохранить", "Save")) }
        },
        dismissButton = { TextButton(onDismiss) { Text(tr("Отмена", "Cancel")) } },
    )
}

/**
 * «В проект»: the selected files into a montage project — each video with the pieces it has today (edited on the
 * phone or the camera's marks), each photo as a still. See `memory-bank/projects-plan.md`; the pieces are only
 * referenced, the files themselves are not touched.
 */
@Composable
private fun AddToProject(vm: CameraController, selection: List<CameraFile>, onDismiss: () -> Unit) {
    var picking by remember { mutableStateOf(true) }
    var creating by remember { mutableStateOf(false) }
    var placing by remember { mutableStateOf<Project?>(null) }
    val hasVideo = selection.any { it.kind == MediaKind.VIDEO }
    fun take(p: Project, at: ProjectPlacement) {
        vm.addToProject(p, selection, at)
        vm.showProject(p)
        vm.tab = Tab.PROJECTS
        vm.clearSelection()
        picking = false
        creating = false
        placing = null
        onDismiss()
    }
    if (picking) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(tr("В проект", "Add to project")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    vm.projects.forEach { p ->
                        TextButton({
                            if (selection.all { it.kind == MediaKind.AUDIO } || p.clips.isEmpty() && !hasVideo) {
                                take(p, ProjectPlacement.END)
                            } else {
                                picking = false
                                placing = p
                            }
                        }) { Text(vm.projectLabel(p)) }
                    }
                    TextButton({ picking = false; creating = true }) { Text(tr("Новый проект", "New project")) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onDismiss) { Text(tr("Отмена", "Cancel")) } },
        )
    }
    if (creating) {
        NameDialog(
            title = tr("Новый проект", "New project"),
            confirm = tr("Создать", "Create"),
            initial = "",
            onDismiss = onDismiss,
            onDone = { name ->
                val project = vm.createProject(name)
                if (hasVideo) {
                    creating = false
                    placing = project
                } else take(project, ProjectPlacement.END)
            },
        )
    }
    placing?.let { p ->
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(tr("Куда добавить файлы?", "Where to add the files?")) },
            text = {
                Column {
                    Text(p.name)
                    TextButton({ take(p, ProjectPlacement.START) }) { Text(tr("В начало", "To the start")) }
                    TextButton({ take(p, ProjectPlacement.END) }) { Text(tr("В конец", "To the end")) }
                    TextButton({ take(p, ProjectPlacement.BY_DATE) }) { Text(tr("По дате", "By date")) }
                    if (hasVideo) TextButton({
                        placing = null
                        vm.openMulticamPicker(p, selection)
                        onDismiss()
                        vm.clearSelection()
                    }) { Text(tr("Мультикам", "Multicam")) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onDismiss) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}

private fun Modifier.matchParentSizeOverlay(): Modifier = fillMaxSize().background(Color(0x33000000))

@Composable
private fun Badge(text: String, modifier: Modifier, warn: Boolean = false) {
    Text(
        text,
        modifier
            .padding(4.dp)
            .background(if (warn) Color(0xCC7F1D1D) else Color(0x99000000), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp),
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun BottomPanel(vm: CameraController) {
    val progress = vm.download
    val selection = vm.selectedFiles
    // Saving a video with its colour (from the viewer): its own bar, in percent.
    vm.export?.let { e ->
        Surface(tonalElevation = 3.dp) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Сохранение с цветом · %s", "Saving with colour · %s").format(e.name) + batchNote(vm), fontSize = 14.sp)
                        Text("${e.percent} %", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(vm::cancelExport) { Text(tr("Стоп", "Stop")) }
                }
                LinearProgressIndicator(progress = { e.percent / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            }
        }
        return
    }
    if (progress == null && selection.isNotEmpty()) {
        SelectionActions(vm, selection)
        return
    }
    if (progress == null && vm.showsPhone) return
    if (progress == null && (vm.conn != ConnState.Connected)) return
    Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            when {
                progress != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Скачивание %s из %s · %s", "Downloading %s of %s · %s").format(progress.index, progress.count, progress.name) + batchNote(vm), fontSize = 14.sp)
                            Text(
                                progress.details(),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(vm::cancelDownload) { Text(tr("Стоп", "Stop")) }
                    }
                    LinearProgressIndicator(
                        progress = { if (progress.total > 0) progress.done.toFloat() / progress.total else 0f },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    // Files the camera only lists (not on the card) don't count: nothing to download.
                    val newCount = vm.notDownloadedCount
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (newCount > 0) tr("Не скачано: %s", "Not downloaded: %s").format(newCount) else tr("Всё скачано", "All downloaded"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            tr("Нажмите — открыть, удерживайте — выбрать", "Tap to open, hold to select"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (newCount > 0) TextButton(vm::selectNew) { Text(tr("Выбрать новые", "Select new")) }
                }
            }
        }
    }
}

@Composable
private fun SelectionActions(vm: CameraController, selection: List<CameraFile>) {
    val context = LocalContext.current
    val phone = selection.all { it.isOnPhone }
    val camera = selection.none { it.isOnPhone } && vm.conn == ConnState.Connected
    val videos = selection.filter { it.kind == MediaKind.VIDEO }
    var menu by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var askAlready by remember { mutableStateOf(0) }
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                tr("%s шт.", "%s items").format(selection.size) + " · ${formatSize(selection.sumOf { it.size ?: 0L })}",
                Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Box {
                TextButton({ menu = true }) {
                    Text(tr("Ещё", "More"))
                    Icon(Icons.Filled.MoreVert, null)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false },
                    containerColor = Color(0xFF25292E)) {
                    @Composable
                    fun Action(icon: ImageVector, label: String, enabled: Boolean = true, run: () -> Unit) {
                        val tint = if (enabled) Color.White else Color(0xFF9A9EA4)
                        DropdownMenuItem(text = { Text(label, color = tint) },
                            leadingIcon = { Icon(icon, null, tint = tint) }, enabled = enabled,
                            onClick = { menu = false; run() })
                    }
                    Action(Icons.AutoMirrored.Filled.PlaylistAdd, tr("В проект", "Add to project")) {
                        vm.reloadProjects()
                        picking = true
                    }
                    Action(Icons.Filled.Share, tr("Поделиться", "Share"), phone) {
                        share(context, selection)
                        vm.clearSelection()
                    }
                    Action(Icons.Filled.SaveAlt, tr("Скачать", "Download"), camera) {
                        val already = vm.selectedAlreadyDownloaded
                        if (already > 0) askAlready = already else vm.downloadSelected(overwrite = false)
                    }
                    Action(Icons.Filled.SaveAlt, tr("Сохранить выбранные видео", "Save the selected videos"), videos.isNotEmpty()) {
                        saving = true
                    }
                    Action(Icons.Filled.ContentPaste, tr("Вставить цвет в выбранные видео", "Paste the colour into the selected videos"),
                        vm.copiedLook != null && videos.isNotEmpty(), vm::pasteLookToSelected)
                    Action(Icons.Filled.PlaylistRemove, tr("Убрать из списка приложения", "Remove from app list"), selection.all { it.isAdded }) {
                        vm.removeAdded(selection)
                    }
                    Action(Icons.Filled.Delete, tr("Удалить с камеры", "Delete from camera"), camera && !vm.deleting) {
                        confirmDelete = true
                    }
                }
            }
        }
    }
    if (picking) AddToProject(vm, selection) { picking = false }
    if (saving && videos.isNotEmpty()) BatchSaveDialog(vm, videos) { saving = false }
    if (askAlready > 0) AlreadyDownloadedDialog(vm, askAlready) { askAlready = 0 }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            icon = { Icon(Icons.Filled.Delete, null) },
            title = { Text(tr("Удалить с камеры?", "Delete from the camera?")) },
            text = {
                Text(
                    if (selection.size == 1) {
                        tr(
                            "Файл будет удалён с карты камеры — восстановить его будет нельзя. " +
                                "Уже скачанная копия в галерее телефона останется.",
                            "The file will be deleted from the camera's card and can't be recovered. " +
                                "A copy already in the phone's gallery stays.",
                        )
                    } else {
                        tr(
                            "%s будут удалены с карты камеры — восстановить их " +
                                "будет нельзя. Уже скачанные копии в галерее телефона останутся.",
                            "%s will be deleted from the camera's card and can't be " +
                                "recovered. Copies already in the phone's gallery stay.",
                        ).format(countLabel(selection.size))
                    },
                )
            },
            confirmButton = {
                TextButton(
                    { confirmDelete = false; vm.deleteSelected() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(tr("Удалить", "Delete")) }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}

/** Some selected files are already in the gallery: skip them or overwrite (same file, no duplicate). */
@Composable
private fun AlreadyDownloadedDialog(vm: CameraController, count: Int, onDismiss: () -> Unit) {
    val total = vm.selected.size
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Уже в галерее: %s из %s", "Already in the gallery: %s of %s").format(count, total)) },
        text = { Text(tr("Пропустить их или скачать заново поверх имеющихся? Дубликатов не будет.", "Skip them or download again over the existing ones? No duplicates will be made.")) },
        confirmButton = {
            TextButton({ onDismiss(); vm.downloadSelected(overwrite = false) }) { Text(tr("Пропустить", "Skip")) }
        },
        dismissButton = {
            TextButton({ onDismiss(); vm.downloadSelected(overwrite = true) }) { Text(tr("Перезаписать", "Overwrite")) }
        },
    )
}
