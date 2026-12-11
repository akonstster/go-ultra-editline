package app.goultra.transfer.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.text.style.TextAlign
import androidx.media3.common.Player
import androidx.media3.exoplayer.SeekParameters
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.Flag
import androidx.compose.ui.draw.clip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.Switch
import app.goultra.transfer.camera.CubeLut
import app.goultra.transfer.camera.Look
import androidx.compose.foundation.horizontalScroll
import app.goultra.transfer.camera.CameraFile
import app.goultra.transfer.camera.Downloader
import app.goultra.transfer.camera.Highlight
import app.goultra.transfer.camera.Highlights
import app.goultra.transfer.camera.KeyFrames
import app.goultra.transfer.camera.LivePhoto
import app.goultra.transfer.camera.LiveCover
import app.goultra.transfer.camera.LiveVideoDataSource
import app.goultra.transfer.camera.MediaKind
import androidx.media3.datasource.DataSource

/**
 * The in-app viewer. A file still on the camera: video plays its low-res LRV copy (or the file itself if there is
 * none), photos open full size; «Скачать» takes just this file. A file on the phone ([CameraFile.isOnPhone]) shows
 * from there, full quality (a video's marks read from the file). Pinch to zoom; swipe up / down for the next file;
 * ♥ favorite, «i» info, share (files on the phone).
 */
@Composable
fun FileViewer(
    vm: CameraController,
    file: CameraFile,
    snackbar: SnackbarHostState,
    initialEditAt: Long? = null,
    onClose: () -> Unit,
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Swipe up / down: the next / previous file of the gallery as it is listed (filter included). The list is
        // taken when the viewer opens; each page shows the phone's copy of a file when there is one.
        val list = remember {
            if (vm.projectPieceRanges(file) != null) listOf(file)
            else vm.visibleFiles.takeIf { l -> l.any { it.name == file.name } } ?: listOf(file)
        }
        val pager = rememberPagerState(initialPage = list.indexOfFirst { it.name == file.name }.coerceAtLeast(0)) { list.size }
        var locked by remember { mutableStateOf(initialEditAt != null) }
        Box(Modifier.fillMaxSize()) {
            VerticalPager(
                pager,
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
                userScrollEnabled = !locked,
                key = { list[it].name },
            ) { page ->
                val listed = list[page]
                val shown by produceState(if (listed.name == file.name) file else null, listed.name) {
                    if (value == null) value = vm.withPhoneCopy(listed)
                }
                shown?.let {
                    FilePage(
                        vm, it, active = pager.settledPage == page, onClose = onClose,
                        onLock = { if (pager.settledPage == page) locked = it },
                        initialEditAt = initialEditAt.takeIf { listed.name == file.name },
                    )
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 64.dp))
        }
    }
}

/** One file in the viewer: video, photo or live photo, with its top bar. [active]: the page on screen (plays). */
@kotlin.OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class) // FlowRow
@Composable
private fun FilePage(
    vm: CameraController,
    file: CameraFile,
    active: Boolean,
    onClose: () -> Unit,
    onLock: (Boolean) -> Unit,
    initialEditAt: Long?,
) {
    val context = LocalContext.current
    val addedFileAvailable by produceState<Boolean?>(if (!file.isAdded) true else null, file.uri, file.localUri) {
        if (file.isAdded) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openFileDescriptor(
                        android.net.Uri.parse(file.localUri),
                        "r",
                    )?.use { true } ?: false
                }.getOrDefault(false)
            }
        }
    }
    if (file.kind == MediaKind.AUDIO) {
        when (addedFileAvailable) {
            true -> AudioFilePage(file, active && !vm.inBackground, onClose)
            false -> MissingAddedFile(file.name, { vm.removeAdded(listOf(file)); onClose() }, onClose)
            null -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        return
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        val clip = vm.liveClipOf(file)
        val localState by key(file.name, vm.coverVersion) {
            produceState<Pair<Boolean, LiveCover.Video?>>(false to null) {
                // A live photo: our download (by name) or any added/phone file that carries a video (by content).
                val video = if (file.kind == MediaKind.PHOTO) withContext(Dispatchers.IO) {
                    runCatching {
                        if (!file.isAdded) LiveCover.video(context, file.name)
                        else file.localUri?.let { LiveCover.video(context, android.net.Uri.parse(it), file.name) }
                    }.onFailure { vm.log("живое фото ${file.name}: ${it.message}") }.getOrNull()
                } else null
                value = true to video
            }
        }
        val localLive = localState.second
        val photo = currentLivePhoto(file, localLive?.item?.toString(), localLive?.size)
        val photoReady = !file.isLivePhoto || localState.first
        var editingLive by remember(file.uri) { mutableStateOf(false) }
        var playingLive by remember(file.uri) { mutableStateOf(false) }
        var livePlaybackError by remember(file.uri) { mutableStateOf<String?>(null) }
        val autoplay = remember(file.uri) { LiveAutoplay() }
        val hasLive = clip != null || localLive != null
        // Colour on photos: panel and the decoded photo with the look (viewing only; the file stays as shot).
        var photoColouring by remember(file.uri) { mutableStateOf(false) }
        // Full screen (the button at the bottom): the top bar and the chips hide. A landscape file is turned 90° there,
        // since the app is locked to portrait; a portrait one stays as it is.
        var full by remember(file.uri) { mutableStateOf(false) }
        var videoOverlay by remember(file.uri) { mutableStateOf(false) } // a video panel (timeline / film strip) is open
        val landscapeFile = isLandscape(file.width, file.height)
        LaunchedEffect(active, vm.inBackground, localState.first, hasLive, editingLive, photoColouring, full, vm.coverBusy) {
            if (!full && autoplay.update(active, !vm.inBackground, localState.first && hasLive && vm.coverBusy == null, editingLive || photoColouring || full)) {
                playingLive = true
            }
            if (!active || vm.inBackground || editingLive || photoColouring || full || vm.coverBusy != null) playingLive = false
        }
        // Video: the pieces to play, show in the film strip and download — the camera's marks as its film strip
        // shows them (2 s pieces, nearby ones merged), or the pieces as edited on the phone.
        val isVideo = file.kind == MediaKind.VIDEO
        // The video's real length once the player knows it; until then the listed whole seconds + 1 s. A mark set
        // just before the recording stopped must not reach past the end.
        var exactMs by remember(file.uri) { mutableStateOf<Long?>(null) }
        val limitMs = exactMs ?: file.durationSec?.let { (it + 1) * 1000L }
        val marks by produceState(emptyList<Highlight>(), file.uri, file.localUri) { if (isVideo) value = vm.highlights(file) }
        val cameraPieces = remember(marks, limitMs) { Highlights.pieces(marks, limitMs) }
        val localRanges = remember(file.name) { vm.projectPieceRanges(file) }
        val projectTrim = localRanges != null
        var edited by remember(file.name) { mutableStateOf(localRanges ?: vm.editedPieces(file)) }
        val pieces = remember(edited, cameraPieces, limitMs) { Highlights.clip(edited ?: cameraPieces, limitMs) }
        /** Saves an edit (null: back to the camera's marks); returns the pieces now in effect. */
        fun edit(new: List<Highlight>?): List<Highlight> {
            val tidy = new?.let { Highlights.normalize(it, limitMs) }
            edited = tidy
            val duration = exactMs ?: file.durationSec?.times(1_000L)
            vm.savePieces(file, tidy, Highlights.inEffect(tidy, marks, limitMs, duration))
            return tidy ?: cameraPieces
        }
        var choose by remember(file.uri) { mutableStateOf(false) }
        var choosePhoto by remember(file.uri) { mutableStateOf(false) }
        var info by remember(file.uri) { mutableStateOf(false) }
        // Setting the colour: only the video and the panel — the top bar and the ♥ / «i» / share column hide.
        var colouring by remember(file.uri) { mutableStateOf(false) }
        // Full screen: the system bars hide (as the sideways live preview does) and Back leaves it before the viewer.
        val view = LocalView.current
        DisposableEffect(full) {
            if (!full) return@DisposableEffect onDispose {}
            val window = (view.context as? android.app.Activity)?.window
            val bars = window?.let { w -> androidx.core.view.WindowCompat.getInsetsController(w, view) }
            bars?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            onDispose { bars?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
        }
        BackHandler(enabled = full) { full = false }
        // The top bar's real height (a large system font makes it taller): the chips under it start below it.
        val density = LocalDensity.current
        var topBar by remember { mutableStateOf(52.dp) }
        // «Сохранить» / «Скачать» sit in the row of chips under the top bar, not in the bar: there it squeezed the
        // file name and its caption.
        val busy = vm.isDownloading || vm.export != null
        val saveButton: (@Composable () -> Unit)? = when {
            // A video: one «Сохранить» for every way (whole / marked, as shot / with colour).
            isVideo && (!file.isOnPhone || pieces.isNotEmpty() || vm.look(file) != null) ->
                { { SaveAction(tr("Сохранить", "Save"), icon = true, enabled = !busy) { choose = true } } }
            // A photo with its colour: as shot (a download) or a copy with the colour, as with videos.
            !isVideo && photoReady && vm.photoLook(file) != null ->
                { { SaveAction(tr("Сохранить", "Save"), icon = true, enabled = !busy) { choosePhoto = true } } }
            !isVideo && !file.isOnPhone && file.name !in vm.downloaded ->
                { { SaveAction(tr("Скачать", "Download"), icon = false, enabled = !busy) { vm.downloadOne(file); onClose() } } }
            else -> null
        }
        if (info && photoReady) FileInfo(vm, if (file.isLivePhoto || localLive != null) photo else file) { info = false }
        when {
            file.isAdded && addedFileAvailable == false -> MissingAddedFile(
                fileName = file.name,
                onRemove = { vm.removeAdded(listOf(file)); onClose() },
                onClose = onClose,
            )
            file.isAdded && addedFileAvailable == null -> CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center),
            )
            isVideo -> VideoPreview(
                vm, file, pieces, edited != null, ::edit, active, onLock, { colouring = it }, topBar, saveButton,
                full = full, onOverlay = { videoOverlay = it }, initialEditAt = initialEditAt,
                onProjectTrimDone = onClose.takeIf { projectTrim },
            ) { ms ->
                // A camera file plays its light copy (.lrv), which may end a little before the file clips are cut
                // from: never cut the pieces shorter than the listed whole seconds.
                exactMs = if (file.isOnPhone) ms else maxOf(ms, (file.durationSec ?: 0) * 1000L)
            }
            hasLive && editingLive -> FramePicker(vm, photo, clip, localLive, active && !vm.inBackground) { editingLive = false }
            photoColouring && photoReady -> PhotoColourEditor(vm, photo, onLock) { photoColouring = false }
            else -> {
                val livePlays = hasLive && playingLive && active && !vm.inBackground
                if (photoReady) PhotoPreview(vm, photo, coloured = !livePlays, full = full, landscapeFile = landscapeFile)
                if (livePlays) {
                    LivePhotoPlayback(
                        vm, photo, clip, localLive,
                        onFinish = { playingLive = false },
                        onError = { livePlaybackError = it; playingLive = false },
                    )
                }
            }
        }
        // Live photo: its clip, where a frame can become the cover; and the way back to the camera's photo.
        if (hasLive && !editingLive && !photoColouring && !full && vm.coverBusy == null) {
            Column(
                Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                livePlaybackError?.let { error ->
                    Text(
                        error,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.background(Color(0xCC000000), RoundedCornerShape(8.dp)).padding(8.dp),
                    )
                }
                Button({ autoplay.suppress(); livePlaybackError = null; playingLive = true }, enabled = localState.first && !playingLive) {
                    Text(tr("▶ Повторить", "▶ Replay"))
                }
                if (localLive == null || (localLive.ownXmp && localLive.writable)) {
                    OutlinedButton({ autoplay.suppress(); playingLive = false; editingLive = true }, enabled = localState.first) {
                        Text(tr("Выбрать обложку", "Pick cover"), color = Color.White)
                    }
                }
                if (canRestoreLiveCover(localLive != null, localLive?.originalSize ?: 0L,
                        localLive?.originalPhotoTracked == true, vm.coverReplaced(file)) &&
                    (localLive == null || (localLive.ownXmp && localLive.writable))) {
                    OutlinedButton({ vm.restoreLiveCover(file) }) { Text(tr("Вернуть исходное фото", "Back to the original photo"), color = Color.White) }
                }
            }
        }
        vm.coverBusy?.let { busy ->
            Column(
                Modifier.align(Alignment.Center).background(Color(0xCC000000), RoundedCornerShape(12.dp)).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = Color.White)
                Spacer(Modifier.width(12.dp))
                Text(busy, color = Color.White, modifier = Modifier.padding(top = 12.dp))
            }
        }
        // Full screen: a bottom-left button (out of the way of the live photo's buttons and the ♥ column). It hides
        // while a video panel is open, the colour panel shows or the live photo's own buttons are there — it would sit on them.
        if (!colouring && !photoColouring && !editingLive && !videoOverlay && vm.coverBusy == null) {
            IconButton(
                { full = !full },
                Modifier.align(Alignment.BottomStart).safeDrawingPadding().padding(start = 8.dp, bottom = 12.dp)
                    .background(Color(0x66000000), CircleShape),
            ) {
                Icon(
                    if (full) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                    tr("На весь экран", "Full screen"),
                    tint = Color.White,
                )
            }
        }
        val palette = MaterialTheme.colorScheme
        val headerColour = palette.onSurface
        if (!colouring && !photoColouring && !full) Row(
            Modifier.fillMaxWidth().background(palette.surface).safeDrawingPadding()
                .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)
                .onSizeChanged { topBar = with(density) { it.height.toDp() } },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClose) { Icon(Icons.Filled.Close, tr("Закрыть", "Close"), tint = headerColour) }
            Column(Modifier.weight(1f)) {
                Text(file.name, color = headerColour, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (projectTrim) tr("Правки только в этом монтаже", "Changes affect only this edit")
                    else if (file.isOnPhone || (file.isLivePhoto && photo.isOnPhone) || (localLive != null && photo.isOnPhone)) {
                        tr("на телефоне", "on the phone")
                    } else if (file.kind == MediaKind.VIDEO && vm.previewUrl(file).endsWith(".lrv")) {
                        tr("с камеры · низкое качество", "from the camera · low quality")
                    } else {
                        tr("с камеры", "from the camera")
                    },
                    color = palette.onSurfaceVariant,
                    fontSize = 12.sp,
                    // One line: a wrapped caption makes the bar taller, and it then covers the chips below it.
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // A photo's chips and its «Сохранить» / «Скачать» (a video has its own row, with the same button).
        if (!colouring && !photoColouring && !isVideo && !full) FlowRow(
            Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(top = topBar + 8.dp, start = 12.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val chipColors = FilterChipDefaults.filterChipColors(
                containerColor = Color(0x99000000), labelColor = Color.White,
                selectedContainerColor = Color(0xCC000000), selectedLabelColor = MARK_COLOR,
            )
            if (photoReady && vm.canColourPhoto(file)) {
                val own = vm.photoLook(file) != null
                FilterChip(
                    selected = own,
                    onClick = { autoplay.suppress(); playingLive = false; photoColouring = true },
                    label = { Text(tr("Цвет", "Colour")) },
                    leadingIcon = { Icon(Icons.Filled.Palette, null, tint = if (own) MARK_COLOR else Color.White) },
                    colors = chipColors,
                )
            }
            saveButton?.invoke()
        }
        // ♥, «i», share: a column at the right edge, mid-height — the top bar keeps room for the name.
        if (!projectTrim && !colouring && !photoColouring && !full) Column(
            Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val round = Modifier.background(Color(0x66000000), CircleShape)
            IconButton({ vm.toggleFavorite(file) }, round) {
                val fav = file.name in vm.favorites
                Icon(
                    if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    tr("Избранное", "Favorite"),
                    tint = if (fav) Color(0xFFFF5252) else Color.White,
                )
            }
            IconButton({ info = true }, round) { Icon(Icons.Outlined.Info, tr("Сведения", "Info"), tint = Color.White) }
            // Sharing needs the file on the phone.
            if (photoReady && photo.localUri != null) {
                IconButton({ share(context, listOf(photo)) }, round) { Icon(Icons.Filled.Share, tr("Поделиться", "Share"), tint = Color.White) }
            }
            // An added file: off the list (it stays on the phone), and the viewer closes.
            if (file.isAdded) {
                IconButton({ vm.removeAdded(listOf(file)); onClose() }, round) {
                    Icon(Icons.Filled.PlaylistRemove, tr("Убрать из списка приложения", "Remove from app list"), tint = Color.White)
                }
            }
        }
        if (choose) SaveDialog(vm, file, pieces, onDismiss = { choose = false }, onStarted = { choose = false; onClose() })
        if (choosePhoto) PhotoSaveDialog(vm, file, photo, onDismiss = { choosePhoto = false }, onStarted = { choosePhoto = false; onClose() })
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun AudioFilePage(file: CameraFile, active: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val uri = file.localUri ?: file.uri
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
            setMediaItem(MediaItem.fromUri(uri))
        }
    }
    var failed by remember(uri) { mutableStateOf(false) }
    var playing by remember(uri) { mutableStateOf(false) }
    var dragged by remember(uri) { mutableStateOf<Long?>(null) }
    var duration by remember(uri) { mutableLongStateOf(0L) }
    var position by remember(uri) { mutableLongStateOf(0L) }
    KeepScreenAwake(player)
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) { duration = player.duration.coerceAtLeast(0L) }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                failed = true
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, active) {
        if (active) {
            if (player.playbackState == Player.STATE_IDLE && !failed) player.prepare()
            player.play()
        } else player.pause()
    }
    LaunchedEffect(player, active) {
        while (active) {
            position = player.currentPosition
            kotlinx.coroutines.delay(100)
        }
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding()) {
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose) { Icon(Icons.Filled.Close, tr("Закрыть", "Close")) }
            Icon(Icons.Filled.MusicNote, null, Modifier.padding(end = 8.dp).size(24.dp))
            Text(file.name, Modifier.weight(1f).padding(end = 16.dp),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({
                    if (playing) player.pause() else {
                        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
                        player.play()
                    }
                }, enabled = !failed) {
                    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        if (playing) tr("Пауза", "Pause") else tr("Воспроизвести", "Play"))
                }
                Slider((dragged ?: position).coerceIn(0L, duration).toFloat(),
                    { dragged = it.toLong() }, Modifier.weight(1f),
                    enabled = duration > 0L && !failed, valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
                    onValueChangeFinished = { dragged?.let { player.seekTo(it); position = it }; dragged = null })
            }
            Text("${clock(dragged ?: position)} / ${clock(duration)}", Modifier.align(Alignment.End))
        }
        if (failed) Text(tr("Предпросмотр недоступен", "Preview unavailable"), color = MaterialTheme.colorScheme.error,
            modifier = Modifier.align(Alignment.Center).padding(top = 120.dp))
    }
}

/** «Сохранить» / «Скачать» in the row of chips under the viewer's top bar. */
@Composable
private fun SaveAction(label: String, icon: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
        if (icon) {
            Icon(Icons.Filled.SaveAlt, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label)
    }
}

@Composable
private fun MissingAddedFile(fileName: String, onRemove: () -> Unit, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            tr("Файл «%s» недоступен или удалён.", "File “%s” is unavailable or was deleted.").format(fileName),
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Button(onRemove) { Text(tr("Убрать из списка", "Remove from list")) }
        OutlinedButton(onClose) { Text(tr("Назад", "Back"), color = Color.White) }
    }
}

/** «i»: what is known about the file (EXIF for photos, the stream for videos). */
@Composable
private fun FileInfo(vm: CameraController, file: CameraFile, onDismiss: () -> Unit) {
    val rows by produceState<List<Pair<String, String>>?>(null, file.uri, file.localUri) { value = vm.fileInfo(file) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Сведения", "Info")) },
        text = {
            val list = rows
            if (list == null) {
                CircularProgressIndicator()
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((name, value) in list) {
                        Row {
                            Text(name, Modifier.width(120.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                            Text(value, fontSize = 13.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("OK") } },
    )
}

/** The phone's share sheet for files on the phone (one or several). */
fun share(context: android.content.Context, files: List<CameraFile>) {
    val uris = files.mapNotNull { f -> f.localUri?.let(android.net.Uri::parse) }
    if (uris.isEmpty()) return
    val kinds = files.map { it.kind }.toSet()
    val type = when {
        kinds == setOf(MediaKind.VIDEO) -> "video/*"
        kinds == setOf(MediaKind.PHOTO) -> "image/*"
        kinds == setOf(MediaKind.AUDIO) -> "audio/*"
        else -> "*/*"
    }
    val intent = if (uris.size == 1) {
        android.content.Intent(android.content.Intent.ACTION_SEND).putExtra(android.content.Intent.EXTRA_STREAM, uris[0])
    } else {
        android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE)
            .putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, ArrayList(uris))
    }.setType(type).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(android.content.Intent.createChooser(intent, tr("Поделиться", "Share"))) }
}

/**
 * «Сохранить» for a photo with its colour: as shot (the camera's file downloaded) or a copy with the colour,
 * `…_COLOR.jpg` (EXIF kept, at most [PHOTO_SAVE_SIDE] px on the long side). [photo]: the file as on the phone, if it is.
 */
@Composable
private fun PhotoSaveDialog(vm: CameraController, file: CameraFile, photo: CameraFile, onDismiss: () -> Unit, onStarted: () -> Unit) {
    val look = vm.photoLook(file)
    val onCamera = !photo.isOnPhone && file.name !in vm.downloaded
    var colour by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Сохранить фото", "Save the photo")) },
        text = {
            Column {
                Row(Modifier.fillMaxWidth().clickable(enabled = onCamera) { colour = false }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(!colour, { colour = false }, enabled = onCamera)
                    Column {
                        Text(tr("Как снято", "As shot"), color = if (onCamera) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!onCamera) Text(tr("уже на телефоне", "already on the phone"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { colour = true }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(colour, { colour = true })
                    Text(tr("С моим цветом", "With my colour"))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (colour) tr("Копия …_COLOR.jpg, сведения о съёмке сохраняются; большие фото — до %s пикселей по длинной стороне.",
                        "A copy …_COLOR.jpg with the shooting details; big photos at most %s px on the long side.").format(PHOTO_SAVE_SIDE)
                    else tr("Скачивание оригинала.", "Downloads the original."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton({
                if (colour) look?.let { vm.savePhotoColour(photo, it) } else vm.downloadOne(file)
                onStarted()
            }, enabled = colour || onCamera) { Text(tr("Сохранить", "Save")) }
        },
        dismissButton = { TextButton(onDismiss) { Text(tr("Отмена", "Cancel")) } },
    )
}

/**
 * «Сохранить» for a video — one dialog for every way: what (the whole video / the marked pieces) and how (as shot /
 * with the colour set in the viewer); a file on the camera with colour: download the original first, or read only
 * what is needed straight from the camera. The line below says what comes out and how (cut without re-encoding,
 * fast — or re-encoded, slower). A name already in the gallery: replace it, or save another.
 */
@Composable
private fun SaveDialog(vm: CameraController, file: CameraFile, pieces: List<Highlight>, onDismiss: () -> Unit, onStarted: () -> Unit) {
    val scope = rememberCoroutineScope()
    val look = remember(file.name) { vm.look(file) ?: ColorLook() }
    val iLog by produceState<Boolean?>(null, file.uri, file.localUri) { value = vm.isILog(file) }
    val ilog = iLog == true
    val colourSet = iLog != null && !look.isPlain(ilog)
    var marked by remember { mutableStateOf(pieces.isNotEmpty()) }
    var colour by remember(colourSet) { mutableStateOf(colourSet) }
    val crop = vm.fileCrops[file.name]
    var applyCrop by remember(crop) { mutableStateOf(crop != null) }
    val changed = colour || applyCrop
    var direct by remember { mutableStateOf(false) }
    var sound by remember { mutableStateOf(true) }
    var taken by remember { mutableStateOf<String?>(null) }
    val onCamera = !file.isOnPhone
    val piecesMs = pieces.sumOf { (it.endMs ?: it.startMs) - it.startMs }
    val name = vm.saveName(file, marked, changed, !sound)
    // Nothing to do: the whole video as shot, with its sound, is already on the phone.
    val nothing = !marked && !changed && sound && !onCamera
    // The whole video as shot, with sound: a plain download under the camera's name.
    val download = !marked && !changed && sound
    fun start(as_: String) {
        vm.save(file, if (marked) pieces else null, if (colour) look else null, ilog, as_, direct, sound, crop.takeIf { applyCrop })
        onStarted()
    }
    val takenName = taken
    if (takenName != null) {
        AlertDialog(
            onDismissRequest = { taken = null },
            title = { Text(tr("Файл уже есть", "The file already exists")) },
            text = { Text(tr("В галерее уже есть %s. Заменить его или сохранить новый отдельно?", "%s is already in the gallery. Replace it, or save the new one separately?").format(takenName)) },
            confirmButton = { TextButton({ start(takenName) }) { Text(tr("Заменить", "Replace")) } },
            dismissButton = {
                TextButton({ scope.launch { start(vm.freeSaveName(file, marked, changed, !sound)) } }) { Text(tr("Сохранить отдельно", "Save separately")) }
            },
        )
        return
    }
    @Composable
    fun Choice(selected: Boolean, enabled: Boolean = true, onClick: () -> Unit, label: String, note: String? = null) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected, onClick, enabled = enabled)
            Column {
                Text(label, color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant)
                if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Сохранить видео", "Save the video")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Choice(!marked, onClick = { marked = false }, label = tr("Целиком", "Whole video") + (file.size?.let { " — ${formatSize(it)}" } ?: ""))
                Choice(
                    marked, enabled = pieces.isNotEmpty(), onClick = { marked = true },
                    label = tr("Только отмеченное", "Marked pieces only"),
                    note = if (pieces.isEmpty()) tr("кусков нет", "no pieces") else "${pieces.size} · " + "%.1f ".format(piecesMs / 1000.0) + tr("с", "s"),
                )
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Choice(!colour, onClick = { colour = false }, label = tr("Как снято", "As shot"))
                Choice(
                    colour, enabled = colourSet, onClick = { colour = true },
                    label = tr("С моим цветом", "With my colour"),
                    note = if (colourSet) null else tr("цвет не менялся", "the colour wasn't changed"),
                )
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                if (crop != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Применить кроп", "Apply crop"), Modifier.weight(1f))
                    Switch(applyCrop, { applyCrop = it })
                }
                // Without sound: less work (no sound to cut, join or encode).
                Row(Modifier.fillMaxWidth().clickable { sound = !sound }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("Звук", "Sound"))
                        Text(
                            if (sound) tr("сохраняется", "kept") else tr("без звука — быстрее", "no sound — faster"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(sound, { sound = it })
                }
                if (onCamera && changed) {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Choice(
                        !direct, onClick = { direct = false },
                        label = tr("Скачать оригинал, потом сохранить", "Download the original, then save"),
                        note = tr("надёжнее; оригинал останется на телефоне", "more reliable; the original stays on the phone"),
                    )
                    Choice(
                        direct, onClick = { direct = true },
                        label = tr("Прямо с камеры", "Straight from the camera"),
                        note = tr("читается только нужное — место под оригинал не нужно; камера должна быть на связи всё время", "only what is needed is read — no room for the original; the camera must stay connected"),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    when {
                        nothing -> tr("Видео уже на телефоне.", "The video is already on the phone.")
                        download -> tr("Скачивание оригинала.", "Downloads the original.")
                        !changed && !marked -> "$name · " + tr("копия без звука, без перекодирования, быстро.", "a copy without sound, no re-encoding, fast.")
                        !changed -> "$name · " + tr(
                            "без перекодирования, быстро, исходное качество; начало куска — с ключевого кадра перед ним.",
                            "no re-encoding, fast, original quality; a piece starts at the key frame before it.",
                        )
                        else -> "$name · " + (if (applyCrop) tr("перекодирование с кропом. ", "re-encoded with crop. ")
                            else tr("перекодирование в исходном размере: дольше. ", "re-encoded at full size: slower. ")) + when {
                            !sound -> tr("Без звука.", "No sound.")
                            marked -> tr("Куски точно по отметкам, звук на стыках сводится кроссфейдом 0,2 с.", "Pieces exactly as marked, the sound crossfaded 0.2 s at the joins.")
                            else -> tr("Звук копируется как есть.", "The sound is copied as is.")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(
                {
                    if (download) {
                        start(file.name)
                    } else {
                        scope.launch { if (vm.nameTaken(name)) taken = name else start(name) }
                    }
                },
                enabled = !nothing && iLog != null,
            ) { Text(tr("Сохранить", "Save")) }
        },
        dismissButton = { TextButton(onDismiss) { Text(tr("Отмена", "Cancel")) } },
    )
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class) // FlowRow
@Composable
private fun VideoPreview(
    vm: CameraController,
    file: CameraFile,
    pieces: List<Highlight>,
    edited: Boolean,
    onEdit: (List<Highlight>?) -> List<Highlight>,
    active: Boolean,
    onLock: (Boolean) -> Unit,
    onColouring: (Boolean) -> Unit,
    topBar: androidx.compose.ui.unit.Dp,
    saveButton: (@Composable () -> Unit)?,
    full: Boolean,
    onOverlay: (Boolean) -> Unit,
    initialEditAt: Long?,
    onProjectTrimDone: (() -> Unit)?,
    onDuration: (Long) -> Unit,
) {
    val context = LocalContext.current
    val palette = MaterialTheme.colorScheme
    val viewerBackground = palette.surface.toArgb()
    val source = remember { if (file.isOnPhone) null else vm.previewSource() }
    if (source == null && !file.isOnPhone) {
        Text(tr("Нет связи с камерой по Wi-Fi", "No Wi-Fi link to the camera"), color = palette.onSurface, modifier = Modifier.padding(24.dp))
        return
    }
    // Colour: every video goes through the player's effects (they exist only if set up before it starts):
    // Insta360's LUT for I-Log files, exposure / saturation as a matrix the sliders change live, clipping stripes on
    // demand. Only the LUT and the stripes rebuild the effects.
    val iLog by produceState<Boolean?>(null, file.uri, file.localUri) { value = vm.isILog(file) }
    // (loaded, table): a LUT that failed to load lets the video play as shot instead of waiting for it for ever.
    val lutState by produceState<Pair<Boolean, CubeLut?>>(false to null) { value = true to vm.lut() }
    val lut = lutState.second
    var saved by remember(file.name) { mutableStateOf(vm.look(file)) }
    val look = saved ?: ColorLook()
    var cropAt by remember(file.uri) { mutableStateOf<Long?>(null) }
    var colorPanel by remember(file.uri) { mutableStateOf(false) }
    var film by remember(file.uri) { mutableStateOf(initialEditAt != null) }
    var editing by remember(file.uri) { mutableStateOf(initialEditAt != null) }
    // A phone copy's size before the player starts, so its effects are made at the preview size from the first frame
    // (changing them as playback starts could leave it without a picture). The camera's light copy is small anyway.
    val knownLines by produceState<Int?>(if (file.isOnPhone) null else 0, file.localUri) {
        if (file.isOnPhone) value = withContext(Dispatchers.IO) { videoShortSide(context, file.localUri) }
    }
    val ilog = iLog == true
    val table = lut
    if (iLog == null || (ilog && !lutState.first) || knownLines == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    // The effects didn't show a picture on this phone (or failed): the video is shown as shot.
    var effectsFailed by remember(file.uri) { mutableStateOf(false) }
    val effects = !effectsFailed
    val matrix = remember(file.uri) { LiveLight(look) }
    val sharpen = remember(file.uri) { Sharpen(look.sharpness, look.sharpRadius) }
    val filmLook = remember(file.uri) { FilmLook(look) }
    // Insta360's LUT for an I-Log file, its strength live (0 = off); the clipping stripes, shown or not.
    val liveLut = remember(file.uri, table) { if (ilog && table != null) LiveLut(table, if (look.lut) look.strength else 0f) else null }
    val stripes = remember(file.uri) { ClippingStripes().also { it.on = vm.clipping } }
    val resumeAt = remember(file.uri) { longArrayOf(initialEditAt ?: 0L) }
    val firstFrame = remember(file.uri, effects) { BooleanArray(1) } // set by the player's listener
    // Preview weight. The effects work on a picture no bigger than the screen needs (PLAY_SIZES[level] lines, never
    // upscaled); a phone that can't keep up goes a step lower, the last step with lighter halation and sharpening
    // while playing (paused, they are full again — a setting, not a new set of effects).
    var level by remember(file.uri) { mutableIntStateOf(0) }
    // «До / после» in the colour panel: the video as shot (the clipping stripes stay, they measure, not grade).
    var bypass by remember(file.uri) { mutableStateOf(false) }
    val bypassNow by rememberUpdatedState(bypass)
    var paused by remember(file.uri) { mutableStateOf(!active || editing) }
    var sourceLines by remember(file.uri) { mutableIntStateOf(knownLines ?: 0) } // the video's short side
    val playbackUrl = vm.previewUrl(file)
    var videoLandscape by remember(file.uri, playbackUrl) { mutableStateOf(false) }
    var seeks by remember(file.uri) { mutableIntStateOf(0) } // jumps of the position: a paused still is taken again
    val previewLines = PLAY_SIZES[level].takeIf { sourceLines > it }
    val light = !paused && level == PLAY_SIZES.lastIndex
    fun stepDown(why: String): Boolean {
        if (level == PLAY_SIZES.lastIndex) return false
        level++
        vm.log("цвет ${file.name}: $why — превью проще: ${PLAY_SIZES[level]} строк${if (level == PLAY_SIZES.lastIndex) ", облегчённые ореол и резкость" else ""}")
        return true
    }
    fun dropEffects(why: String) {
        vm.log("цвет ${file.name}: $why — без обработки цвета")
        effectsFailed = true
        android.widget.Toast.makeText(context, tr("Цвет на этом телефоне не показывается", "Colour can't be shown on this phone"), android.widget.Toast.LENGTH_LONG).show()
    }
    // Re-created when the preview URL changes: a video whose .lrv is missing plays the file itself from then on.
    val player = remember(file.uri, effects, playbackUrl) {
        ExoPlayer.Builder(context).build().apply {
            addAnalyticsListener(object : AnalyticsListener {
                override fun onVideoInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format,
                                                       decoderReuseEvaluation: DecoderReuseEvaluation?) {
                    isLandscape(format.width, format.height, format.rotationDegrees, format.pixelWidthHeightRatio)
                        ?.let { videoLandscape = it }
                }
            })
            if (effects) setVideoEffects(colorEffects(liveLut, matrix, sharpen, filmLook, stripes, previewLines, 0))
            addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() { firstFrame[0] = true }
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { paused = !playWhenReady }
                // Only a paused jump needs a new still (playing, the video goes round with the panel open).
                override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                    if (!playWhenReady) seeks++
                }
                override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                    if (videoSize.width > 0 && videoSize.height > 0) {
                        sourceLines = minOf(videoSize.width, videoSize.height)
                    }
                }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    val text = (error.message ?: "") + " " + (error.cause?.let { "${it.javaClass.simpleName}: ${it.message}" } ?: "")
                    vm.log("плеер ${file.name}: ${error.errorCodeName} $text")
                    // HTTP 404: either the file isn't on the card (its index keeps another card's entries) or only the
                    // low-res .lrv preview is gone. The controller asks the camera and then either marks the file
                    // «нет на карте» or switches the playback to the file itself — never «can't show the colour».
                    if (text.contains("HTTP 404")) {
                        vm.checkMissing(file)
                        return
                    }
                    // Too heavy while playing: a lighter preview first (the effects are set again and the player
                    // restarted below); with nothing lighter left, no colour.
                    if (effects && !(playWhenReady && stepDown("ошибка плеера"))) dropEffects("ошибка плеера")
                }
            })
            if (source == null) {
                setMediaItem(MediaItem.fromUri(file.localUri!!)) // the phone's copy: the default (content://) source
            } else {
                setMediaSource(ProgressiveMediaSource.Factory(source).createMediaSource(MediaItem.fromUri(vm.previewUrl(file))))
            }
            if (resumeAt[0] > 0) seekTo(resumeAt[0])
            playWhenReady = active && !editing
            // A page not on screen yet (swiping) doesn't take a decoder and a GL pipeline: it prepares when it settles.
            if (active) prepare()
        }
    }
    // False once the player is released (the page swiped away, the viewer closed): late callers leave it alone.
    val alive = remember(player) { booleanArrayOf(true) }
    KeepScreenAwake(player)
    DisposableEffect(player) { onDispose { alive[0] = false; player.release(); vm.closeTimeline(); onOverlay(false) } }
    // Paused, the player draws no new frame — not even after a seek to the same spot (tried; many seeks of a 4K video
    // hung the viewer). When its view is made anew (the panel opened / closed) or its effects are rebuilt, it plays
    // without sound until one new frame is drawn (at most 0.4 s) and pauses again. Colour changes while paused show on
    // the still (StillFrame) instead.
    var redraw by remember(player) { mutableIntStateOf(0) }
    LaunchedEffect(redraw) {
        if (redraw == 0) return@LaunchedEffect
        delay(200)
        if (player.playWhenReady || player.playbackState != Player.STATE_READY) return@LaunchedEffect
        if (!alive[0]) return@LaunchedEffect
        withContext(NonCancellable) {
            val volume = player.volume
            val drawn = filmLook.frames.get()
            player.volume = 0f
            player.play()
            // Bypassed, the film look isn't in the chain and counts no frames: a short fixed wait then.
            withTimeoutOrNull(400L) { while (alive[0] && filmLook.frames.get() == drawn) delay(16) }
            if (alive[0]) {
                player.pause()
                player.volume = volume
            }
        }
    }
    // Full screen: a landscape video is turned 90° (the app is locked to portrait), a portrait one is left alone. The
    // player's own effect does it, so the SurfaceView, its layers and the zoom stay as they are.
    val rotation = if (full && videoLandscape) 90 else 0
    val rotationNow by rememberUpdatedState(rotation) // the gesture block is set up once — read it live there
    // The LUT, the stripes or the preview size changed: the effects again (not right after the player got them at its
    // start). After an error the player starts again with them.
    // Only the preview size rebuilds the effects (a phone that can't keep up); everything else — the LUT on / off and
    // its strength, the stripes, before / after — is read by the effects on every frame.
    val applied = remember(player) { arrayOf<Any>(listOf(previewLines, level, rotation)) }
    LaunchedEffect(player, previewLines, level, rotation) {
        val now = listOf(previewLines, level, rotation)
        if (effects && now != applied[0]) {
            applied[0] = now
            player.setVideoEffects(colorEffects(liveLut, matrix, sharpen, filmLook, stripes, previewLines, rotation))
            if (player.playerError != null) player.prepare() else redraw++
        }
    }
    val shownSwitches = remember(player) { arrayOf<Any>(listOf(look.lut, look.strength, vm.clipping, bypass)) }
    LaunchedEffect(look.lut, look.strength, vm.clipping, bypass) {
        liveLut?.strength = if (look.lut) look.strength else 0f
        stripes.on = vm.clipping
        liveLut?.bypass = bypass
        matrix.bypass = bypass
        sharpen.bypass = bypass
        filmLook.bypass = bypass
        shownSwitches[0] = listOf(look.lut, look.strength, vm.clipping, bypass)
    }
    LaunchedEffect(light) { sharpen.light = light; filmLook.light = light }
    val shownLook = remember(player) { arrayOf(look) }
    LaunchedEffect(look) {
        matrix.set(look)
        sharpen.amount = look.sharpness
        sharpen.radius = look.sharpRadius
        filmLook.set(look)
        shownLook[0] = look
    }
    // Playing slower than the video's frame rate (frames counted where the film look draws them): a lighter preview.
    LaunchedEffect(player) {
        if (!effects) return@LaunchedEffect
        var last = filmLook.frames.get()
        var settle = 2 // windows to skip after a start or a change
        while (true) {
            delay(2_000)
            val now = filmLook.frames.get()
            val drawn = now - last
            last = now
            // Bypassed, the film look draws nothing: no measure then.
            if (bypassNow || !player.isPlaying || player.playbackState != Player.STATE_READY) { settle = 2; continue }
            if (settle > 0) { settle--; continue }
            val fps = player.videoFormat?.frameRate?.takeIf { it > 0f } ?: 30f
            val wanted = fps * player.playbackParameters.speed * 2
            if (drawn < wanted * 0.8f && stepDown("${drawn / 2} кадров/с из ${Math.round(fps)}")) settle = 2
        }
    }
    // While setting the colour the video goes round, so the change is always in sight.
    LaunchedEffect(player, colorPanel) { player.repeatMode = if (colorPanel) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }
    // With effects: no frame after 5 s of playing means the picture doesn't come through — back to no effects.
    LaunchedEffect(player) {
        if (!effects) return@LaunchedEffect
        var playedMs = 0
        while (!firstFrame[0] && playedMs < 5_000) {
            delay(250)
            if (player.isPlaying && player.playbackState == Player.STATE_READY) playedMs += 250
        }
        if (!firstFrame[0]) dropEffects("нет кадров за 5 с (превью ${previewLines ?: "полное"}, ступень $level, ${sourceLines} строк)")
    }
    // Swiped away: stop; swiped back: play on.
    LaunchedEffect(active) {
        if (active) {
            if (player.playbackState == Player.STATE_IDLE && player.playerError == null) player.prepare()
            if (!editing) player.play()
        } else {
            player.pause()
        }
    }
    // The native time bar owns the entire gesture if the touch starts on it.
    var zoom by remember(file.uri) { mutableFloatStateOf(1f) }
    var shift by remember(file.uri) { mutableStateOf(Offset.Zero) }
    val playerView = remember(file.uri) { arrayOfNulls<PlayerView>(1) }
    var durationMs by remember(file.uri) { mutableLongStateOf(file.durationSec?.let { it * 1000L } ?: 0L) }
    LaunchedEffect(player) {
        var reported = false
        while (true) {
            if (player.duration > 0 && (!reported || player.duration != durationMs)) {
                durationMs = player.duration
                onDuration(durationMs)
                reported = true
            }
            resumeAt[0] = player.currentPosition
            delay(500)
        }
    }
    val colouring = colorPanel && !editing
    val timelineEditorOpen = film && !colouring && (editing || pieces.isEmpty())
    val highlightsOpen = film && !editing && pieces.isNotEmpty()
    // Paused with the colour panel open: the frame as shot, coloured by the same steps in our own view — every change
    // shows at once and in full (the player draws nothing new while paused).
    val stillAt = remember(player) { longArrayOf(0) }
    val still by produceState<android.graphics.Bitmap?>(null, colouring, paused, seeks, effects) {
        if (!(colouring && paused && effects)) {
            value = null
            return@produceState
        }
        // The last still stays up while the next is decoded; seeks in a row make one decode (after they settle).
        delay(300)
        val at = player.currentPosition
        vm.stillFrame(file, at)?.let { stillAt[0] = at; value = it }
    }
    val stillSteps = remember(player) { listOfNotNull<ColorStep>(liveLut, matrix, sharpen, filmLook, stripes) }
    // No swiping to the next file while the timeline or the colour sliders own the gestures.
    LaunchedEffect(timelineEditorOpen, colouring) { onLock(timelineEditorOpen || colouring) }
    // A video panel open (timeline or film strip): the viewer hides the full-screen button, which would sit on it.
    LaunchedEffect(film, editing) { onOverlay(film || editing) }
    LaunchedEffect(colouring) {
        onColouring(colouring)
        // The panel closed: the before / after and the clipping stripes were checks while setting it — both off.
        if (!colouring) {
            bypass = false
            vm.clippingOff()
        }
        // A new layout: back to the picture as it opens.
        zoom = 1f
        shift = Offset.Zero
    }
    // Swiped away: the zoom too, so the file is as it opens when it comes back.
    LaunchedEffect(active) { if (!active) { zoom = 1f; shift = Offset.Zero } }
    // The video's box changes size with the panel and gets a new view: paused, the same frame is drawn into it again.
    val shownColouring = remember(player) { booleanArrayOf(colouring) }
    LaunchedEffect(player, colouring) {
        if (colouring == shownColouring[0]) return@LaunchedEffect
        shownColouring[0] = colouring
        redraw++
    }
    var current by remember(file.uri) { mutableIntStateOf(-1) }
    var initialSelectionPending by remember(file.uri) { mutableStateOf(initialEditAt != null) }
    LaunchedEffect(pieces, editing) {
        if (!editing || !initialSelectionPending || initialEditAt == null) return@LaunchedEffect
        val match = pieces.indexOfFirst { initialEditAt >= it.startMs && initialEditAt < it.endMs!! }
        if (match >= 0) {
            current = match
            initialSelectionPending = false
        }
    }
    var filmPos by remember(player) { mutableLongStateOf(player.currentPosition) }
    var filmScrubbing by remember(player, highlightsOpen) { mutableStateOf(false) }
    val filmScrub = remember(player) { EditorScrub(player) }
    fun seekInFilm(at: Long) {
        filmPos = at
        player.seekTo(at)
    }
    LaunchedEffect(player, active, highlightsOpen, pieces) {
        if (!active || !highlightsOpen) return@LaunchedEffect
        while (true) {
            if (!filmScrubbing) {
                val pos = player.currentPosition
                val i = pieces.indexOfFirst { pos < it.endMs!! }
                if (player.playWhenReady && i < 0) {
                    player.pause()
                    seekInFilm(pieces.first().startMs)
                    current = 0
                } else if (player.playWhenReady && pos < pieces[i].startMs - SKIP_SLACK_MS) {
                    player.seekTo(pieces[i].startMs)
                    filmPos = pieces[i].startMs
                    current = i
                } else {
                    filmPos = pos
                    current = i.takeIf { it >= 0 && pos >= pieces[it].startMs } ?: -1
                }
            }
            delay(40)
        }
    }
    // Frames for the strip: read when the strip is open and the pieces change (Range reads of the light copy, or the
    // phone's file).
    var frames by remember(file.uri) { mutableStateOf<List<ImageBitmap?>>(emptyList()) }
    var framesOf by remember(file.uri) { mutableStateOf<List<Highlight>?>(null) }
    LaunchedEffect(film, pieces) {
        if (film && framesOf != pieces) {
            frames = vm.pieceFrames(file, pieces)
            framesOf = pieces
        }
    }
    // Key frames of the full-quality file: a piece's start snaps to the nearest one (the clip starts on a key frame),
    // so the strip shows what the clip will be. Read from the file's index when editing first starts.
    var keys by remember(file.uri) { mutableStateOf<KeyFrames?>(null) }
    LaunchedEffect(editing) { if (editing && keys == null) keys = vm.keyFrames(file) }
    /** An edit: the pieces in effect come back; [focusMs] picks the piece to keep selected. */
    fun commit(new: List<Highlight>?, focusMs: Long?) {
        initialSelectionPending = false
        val now = onEdit(new)
        current = focusMs?.let { f -> now.indexOfFirst { f >= it.startMs && f < it.endMs!! } } ?: -1
    }
    /** «Обрезать»: one piece over the whole video, selected in the timeline — drag its ends to trim. */
    fun trimWhole() {
        val end = durationMs.takeIf { it > 0 } ?: file.durationSec?.let { it * 1000L } ?: return
        commit(listOf(Highlight(0, end)), 0)
        film = true
        editing = true
    }
    var askTrim by remember(file.uri) { mutableStateOf(false) }
    if (askTrim) {
        AlertDialog(
            onDismissRequest = { askTrim = false },
            title = { Text(tr("Обрезать видео", "Trim the video")) },
            text = {
                Text(
                    tr(
                        "Уже есть отмеченные куски (%s). Заменить их одним куском на всё видео, чтобы обрезать начало и конец? Или оставить куски и править их.",
                        "There are marked pieces (%s). Replace them with one piece over the whole video to trim its start and end? Or keep the pieces and edit them.",
                    ).format(pieces.size),
                )
            },
            confirmButton = { TextButton({ askTrim = false; trimWhole() }) { Text(tr("Заменить", "Replace")) } },
            dismissButton = {
                TextButton({ askTrim = false; film = true; editing = true }) { Text(tr("Оставить куски", "Keep pieces")) }
            },
        )
    }
    Column(Modifier.fillMaxSize()) {
        // Setting the colour: the video keeps the upper part of the screen whatever the panel shows; the panel scrolls.
        Box(
            (if (colouring) Modifier.fillMaxHeight(0.45f).statusBarsPadding() else Modifier.weight(1f)).fillMaxWidth().pointerInput(file.uri) {
                val timeBarBounds = android.graphics.Rect()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val view = playerView[0]
                    val timeBar = view?.findViewById<android.view.View>(androidx.media3.ui.R.id.exo_progress)
                    if (view != null && timeBar?.isShown == true) {
                        timeBar.getDrawingRect(timeBarBounds)
                        view.offsetDescendantRectToMyCoords(timeBar, timeBarBounds)
                        if (timeBarBounds.contains(down.position.x.toInt(), down.position.y.toInt())) return@awaitEachGesture
                    }
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2) {
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, 5f)
                            shift = clampShift(shift + event.calculatePan(), zoom, size.width.toFloat(), size.height.toFloat(), player.videoSize, rotationNow != 0)
                            event.changes.forEach { it.consume() }
                        } else if (fingers == 1 && zoom > 1f) {
                            val pan = event.calculatePan()
                            if (pan != Offset.Zero) {
                                shift = clampShift(shift + pan, zoom, size.width.toFloat(), size.height.toFloat(), player.videoSize, rotationNow != 0)
                                event.changes.forEach { it.consume() }
                            }
                        }
                        if (zoom == 1f) shift = Offset.Zero
                    } while (event.changes.any { it.pressed })
                }
            },
        ) {
            // A new view (and so a new surface) when the colour panel opens or closes: the box changes size, and a
            // SurfaceView keeps a paused picture where it was until a new frame comes. The fresh one is drawn at once
            // (the paused frame is redrawn below).
            key(colouring) {
                AndroidView(
                    // Controls only on a tap on the picture, not on their own when the video starts or a slider moves.
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            this.player = player
                            setShowNextButton(false)
                            setShowPreviousButton(false)
                            controllerAutoShow = false
                            hideController()
                        }
                    },
                    update = { view ->
                        playerView[0] = view
                        view.setShutterBackgroundColor(viewerBackground)
                        view.setBackgroundColor(viewerBackground)
                        // The player is made again when the colour effects start or stop: the view must follow it.
                        if (view.player !== player) view.player = player
                        view.useController = !timelineEditorOpen && !(highlightsOpen && !colouring)
                        view.setExtraAdGroupMarkers(pieces.map { it.startMs }.toLongArray(), BooleanArray(pieces.size))
                        // Only the picture zooms, not the player's controls.
                        view.videoSurfaceView?.apply { scaleX = zoom; scaleY = zoom; translationX = shift.x; translationY = shift.y }
                    },
                    // The old view lets go of the player, so only the new one gets its pictures.
                    onRelease = {
                        if (playerView[0] === it) playerView[0] = null
                        it.player = null
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            still?.let { frame ->
                StillFrame(frame, stillSteps, stillAt[0] * 1000, zoom, shift, Modifier.fillMaxSize())
                // The still's surface covers the player's own controls: a tap anywhere on it plays, and a ▶ shows where.
                Box(
                    Modifier.fillMaxSize().pointerInput(player) { detectTapGestures { player.play() } },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(64.dp).background(Color(0x99000000), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.PlayArrow, tr("Воспроизвести", "Play"), Modifier.size(40.dp), tint = Color.White) }
                }
            }
            // The phone couldn't keep up: playing shows a lighter preview (a paused frame is in full).
            if (effects && level > 0 && !paused && !full) {
                Text(
                    tr("упрощённо", "simplified") + " · ${PLAY_SIZES[level]}p",
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier.align(if (colouring) Alignment.TopStart else Alignment.TopEnd).safeDrawingPadding()
                        .padding(top = if (colouring) 12.dp else 64.dp, start = 12.dp, end = 12.dp)
                        .background(Color(0x99000000), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            // Setting the colour: copy / paste the whole colour (to colour several videos alike), before / after (the
            // processing off while lit) and «Готово», over the video's top. A save in progress shows its percent.
            cropAt?.let { at ->
                SourceCropEditor(vm, file, at, vm.fileCrops[file.name],
                    onSave = { vm.saveFileCrop(file, it); cropAt = null }, onClose = { cropAt = null })
            }
            if (colouring) ColourActions(
                vm, look, bypass,
                onPaste = { saved = it; vm.saveLook(file, it) },
                onBypass = { bypass = !bypass },
                onDone = { colorPanel = false },
                onCrop = { player.pause(); cropAt = player.currentPosition },
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp),
            )
            if (onProjectTrimDone == null && !colouring && !full) FlowRow(
                Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(top = topBar + 8.dp, start = 12.dp, end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val chipColors = FilterChipDefaults.filterChipColors(
                    containerColor = palette.surfaceContainer, labelColor = palette.onSurface,
                    selectedContainerColor = palette.secondaryContainer, selectedLabelColor = palette.onSecondaryContainer,
                )
                // Shown without marks too: pieces can be added by hand in the strip.
                FilterChip(
                    selected = film,
                    onClick = {
                        film = !film
                        if (!film) editing = false
                        else if (pieces.isNotEmpty()) {
                            player.seekTo(pieces.first().startMs)
                            player.play()
                        }
                    },
                    label = { Text(if (film) tr("Отмеченное", "Highlights only") else "${pieces.size}") },
                    leadingIcon = { Icon(Icons.Filled.Flag, tr("Отметки", "Highlights"), tint = MARK_COLOR) },
                    colors = chipColors,
                )
                // Colour: a LUT (I-Log → Rec.709) with its strength, brightness, saturation — for viewing.
                if (!editing) {
                    FilterChip(
                        selected = !look.isPlain(ilog),
                        onClick = { colorPanel = !colorPanel },
                        label = { Text(if (ilog) "I-Log" else tr("Цвет", "Colour")) },
                        leadingIcon = { Icon(Icons.Filled.Palette, null, tint = if (!look.isPlain(ilog)) palette.primary else palette.onSurface) },
                        colors = chipColors,
                    )
                }
                // Trimming: the whole video as one piece, its ends on handles in the timeline.
                if (!editing) {
                    FilterChip(
                        selected = false,
                        onClick = { if (pieces.isEmpty()) trimWhole() else askTrim = true },
                        label = { Text(tr("Обрезать", "Trim")) },
                        leadingIcon = { Icon(Icons.Filled.ContentCut, null, tint = palette.onSurface) },
                        colors = chipColors,
                    )
                }
                saveButton?.invoke()
            }
        }
        if (colouring) {
            ColorPanel(
                Modifier.weight(1f),
                ilog, look, saved != null, effectsFailed, vm.clipping,
                onLook = { saved = it; vm.saveLook(file, it) },
                onLive = matrix::set,
                onSharpLive = { amount, radius -> sharpen.amount = amount; sharpen.radius = radius },
                onLutLive = { liveLut?.strength = it },
                onFilmLive = filmLook::set,
                onClipping = vm::toggleClipping,
                onReset = { saved = null; vm.saveLook(file, null) },
            )
        } else if (film) {
            if (highlightsOpen) {
                Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                    EditorPlaybackControls(
                        position = { filmPos },
                        durationMs = durationMs,
                        playing = !paused,
                        pieces = pieces,
                        onPlayPause = {
                            if (!paused) player.pause()
                            else {
                                val next = pieces.firstOrNull { filmPos < it.endMs!! } ?: pieces.first()
                                if (filmPos !in next.startMs until next.endMs!!) player.seekTo(next.startMs)
                                player.play()
                            }
                        },
                        onScrub = {
                            filmScrubbing = true
                            filmPos = it
                            filmScrub.preview(it)
                        },
                        onScrubFinished = {
                            if (filmScrubbing) seekInFilm(filmPos)
                            filmScrubbing = false
                        },
                        onJump = ::seekInFilm,
                    )
                }
                FilmStrip(pieces, frames, current) { i ->
                    current = i
                    seekInFilm(pieces[i].startMs)
                }
            }
            if (timelineEditorOpen) {
                TimelineEditor(
                    vm, file, player, paused, pieces, current, durationMs, edited, keys,
                    onSelect = { initialSelectionPending = false; current = it },
                    onChange = { i, piece -> commit(pieces.toMutableList().also { it[i] = piece }, piece.startMs) },
                    onSplit = { at ->
                        Highlights.splitAt(pieces, current, at)?.let { commit(it, at) }
                    },
                    onAdd = { at ->
                        // Not on top of another piece: into the free gap there (Highlights.pieceAt).
                        val added = Highlights.pieceAt(pieces, at, durationMs.takeIf { it > 0 })
                            ?.let { p -> keys?.snapStart(p, pieces) ?: p }
                        if (added == null) {
                            android.widget.Toast.makeText(context, tr("Здесь нет места для куска", "No room for a piece here"), android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            commit(pieces + added, added.startMs)
                            // The editor showed because there were no pieces: stay in it to add more.
                            editing = true
                        }
                    },
                    onDelete = { i -> commit(pieces.filterIndexed { j, _ -> j != i }, null) },
                    onReset = if (onProjectTrimDone == null) ({ commit(null, null) }) else null,
                    onDone = onProjectTrimDone ?: { initialSelectionPending = false; editing = false },
                )
            } else {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton({ editing = true }) {
                        Icon(Icons.Filled.Edit, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Править куски", "Edit pieces"))
                    }
                }
            }
        }
    }
}

/**
 * The player's effects, in order: the picture made smaller for a lighter preview ([previewLines] lines, at most what
 * the screen needs), Insta360's [lut] for an I-Log file, exposure / saturation ([matrix]), [sharpen] (on the coloured
 * picture, as editors do), the [film] look (after the sharpening, so its grain isn't sharpened), the clipping
 * [stripes]. All of them read their settings on every frame — on / off, strength, before / after included — so the
 * list stays the same while the video plays (changing it live stopped playback).
 */
@OptIn(UnstableApi::class)
private fun colorEffects(
    lut: LiveLut?,
    matrix: LiveLight,
    sharpen: Sharpen,
    film: FilmLook,
    stripes: ClippingStripes,
    previewLines: Int?,
    rotationDegrees: Int,
): List<androidx.media3.common.Effect> {
    val out = mutableListOf<androidx.media3.common.Effect>()
    if (previewLines != null) out += androidx.media3.effect.Presentation.createForHeight(previewLines)
    if (lut != null) out += lut
    out += matrix
    out += sharpen
    out += film
    out += stripes
    // Full screen: the landscape frame turned upright (the app is locked to portrait). The picture itself is rotated,
    // so the SurfaceView, its layers and the zoom are left as they are.
    if (rotationDegrees != 0) {
        out += androidx.media3.effect.ScaleAndRotateTransformation.Builder().setRotationDegrees(rotationDegrees.toFloat()).build()
    }
    return out
}

/** The short side (px) of a video on the phone; 0 when it can't be read. */
private fun videoShortSide(context: android.content.Context, uri: String?): Int {
    if (uri == null) return 0
    val r = android.media.MediaMetadataRetriever()
    return try {
        r.setDataSource(context, android.net.Uri.parse(uri))
        val w = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val h = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        minOf(w, h)
    } catch (e: Exception) {
        0
    } finally {
        r.release()
    }
}

/** Whether a picture is wider than tall (for the full-screen turn); null when its size is unknown. */
internal fun isLandscape(w: Int?, h: Int?, rotation: Int = 0, pixelAspect: Float = 1f): Boolean? {
    if (w == null || h == null || w <= 0 || h <= 0) return null
    val displayWidth = w * pixelAspect
    return if (rotation % 180 == 0) displayWidth > h else h > displayWidth
}

/** Preview sizes (lines), from the first choice to the lightest. */
private val PLAY_SIZES = intArrayOf(1080, 720, 540)

/**
 * Colour while viewing (the file stays as shot), on two tabs so the sliders don't cover the video. «Свет и цвет» —
 * I-Log: Insta360's «I-Log → Rec.709» on / off and its strength; any video: exposure (stops), saturation, sharpness.
 * «Стиль» — film look presets, the print look (FilmLook), warmth, even skin, grain, halation. Seen as the slider moves;
 * clipping stripes on / off. Settings are kept per video; «Сбросить» goes back to the default (I-Log: LUT on).
 */
@Composable
private fun ColorPanel(
    modifier: Modifier,
    iLog: Boolean,
    look: ColorLook,
    changed: Boolean,
    failed: Boolean,
    clipping: Boolean,
    onLook: (ColorLook) -> Unit,
    onLive: (ColorLook) -> Unit,
    onSharpLive: (amount: Float, radius: Float) -> Unit,
    onLutLive: (Float) -> Unit,
    onFilmLive: (ColorLook) -> Unit,
    onClipping: () -> Unit,
    onReset: () -> Unit,
) {
    var filmTab by remember { mutableStateOf(false) }
    // The tabs stay; the sliders under them scroll. Before / after and «Готово» sit over the video.
    Column(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val tabColors = FilterChipDefaults.filterChipColors(
                containerColor = Color.Transparent,
                labelColor = MaterialTheme.colorScheme.onSurface,
                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onSurface,
            )
            // The chips scroll and the «Сбросить» button keeps its full width: in a long language the label
            // must not be squeezed into a second line (French «Réinitialiser» used to wrap its last letter).
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(!filmTab, { filmTab = false }, { Text(tr("Свет и цвет", "Light & colour")) }, colors = tabColors)
                FilterChip(
                    filmTab, { filmTab = true }, { Text(tr("Стиль", "Look")) },
                    colors = tabColors,
                    leadingIcon = if (look.film > 0f || look.grain > 0f || look.halation > 0f || look.warmth != 0f ||
                        look.skin > 0f || (look.preset != 0 && look.presetStrength > 0f)
                    ) {
                        { Box(Modifier.size(8.dp).background(MARK_COLOR, CircleShape)) }
                    } else null,
                )
            }
            if (changed) TextButton(onReset) { Text(tr("Сбросить", "Reset"), color = MaterialTheme.colorScheme.onSurface, maxLines = 1) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (filmTab) {
                FilmSliders(look, onLook, onFilmLive)
            } else {
                LightSliders(iLog, look, onLook, onLive, onSharpLive, onLutLive)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = clipping, onCheckedChange = { onClipping() })
                Spacer(Modifier.width(10.dp))
                Text(tr("Пересвет и провалы", "Clipping"), color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
                Text(tr("  красным / синим", "  red / blue"), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.weight(1f))
            }
            if (failed) {
                Text(
                    tr("Обработка цвета на этом телефоне не показала картинку — видео показано как снято.", "Colour processing showed no picture on this phone — the video is shown as shot."),
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 12.sp,
                )
            }
            Text(tr("Только для просмотра — файл не меняется", "For viewing — the file stays as shot"), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        }
    }
}

/**
 * Over the picture while setting the colour, the same for videos and photos: a save in progress (percent), copy / paste
 * the whole colour (to colour several files alike), before / after (the processing off while lit) and «Готово».
 */
@Composable
private fun ColourActions(
    vm: CameraController,
    look: ColorLook,
    bypass: Boolean,
    onPaste: (ColorLook) -> Unit,
    onBypass: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    onCrop: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val saving = vm.export
        if (saving != null) {
            Text(
                tr("Сохранение %s %%", "Saving %s %%").format(saving.percent),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 12.sp,
                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        val round = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
        if (onCrop != null) IconButton(onCrop, round) {
            Icon(Icons.Filled.Crop, tr("Кроп", "Crop"))
        }
        IconButton({
            vm.copyLook(look)
            android.widget.Toast.makeText(context, tr("Цвет скопирован — вставьте его в другом файле", "Colour copied — paste it in another file"), android.widget.Toast.LENGTH_SHORT).show()
        }, round) {
            Icon(Icons.Filled.ContentCopy, tr("Копировать цвет", "Copy the colour"), tint = MaterialTheme.colorScheme.onSurface)
        }
        vm.copiedLook?.let { copied ->
            IconButton({
                onPaste(copied)
                android.widget.Toast.makeText(context, tr("Цвет вставлен", "Colour pasted"), android.widget.Toast.LENGTH_SHORT).show()
            }, round, enabled = copied != look) {
                Icon(Icons.Filled.ContentPaste, tr("Вставить цвет", "Paste the colour"), tint = if (copied != look) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
            }
        }
        IconButton(onBypass, Modifier.background(if (bypass) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)) {
            Icon(Icons.Filled.Compare, tr("До / после", "Before / after"), tint = if (bypass) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
        }
        Button(onDone) { Text(tr("Готово", "Done")) }
    }
}

/**
 * Setting a photo's colour (a live photo's too — its photo), laid out as a video's: the picture in the upper part with
 * [ColourActions] over it, [ColorPanel] below. The picture is drawn by the GPU through the video's own steps
 * ([PhotoSteps]), so the sliders show at once; the look is kept per file name, as with videos.
 */
@Composable
@kotlin.OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun PhotoColourEditor(vm: CameraController, file: CameraFile, onLock: (Boolean) -> Unit, onDone: () -> Unit) {
    var saved by remember(file.name) { mutableStateOf(vm.look(file)) }
    val look = saved ?: ColorLook()
    var bypass by remember(file.uri) { mutableStateOf(false) }
    var zoom by remember(file.uri) { mutableFloatStateOf(1f) }
    var shift by remember(file.uri) { mutableStateOf(Offset.Zero) }
    val photoZoom = rememberTransformableState { zoomChange, pan, _ ->
        zoom = (zoom * zoomChange).coerceIn(1f, 6f)
        shift = if (zoom == 1f) Offset.Zero else shift + pan
    }
    var failed by remember(file.uri) { mutableStateOf(false) }
    val still by produceState<android.graphics.Bitmap?>(null, file.uri, file.localUri, vm.coverVersion) {
        value = vm.photoStill(file)
        failed = value == null
    }
    val steps = remember(still) { still?.let { PhotoSteps(look, vm.clipping, PhotoSteps.scaleFor(it)) } }
    LaunchedEffect(steps, look) { steps?.set(look) }
    LaunchedEffect(steps, bypass) { steps?.bypass(bypass) }
    LaunchedEffect(steps, vm.clipping) { steps?.stripes?.on = vm.clipping }
    // The pager stays put while the panel is open (a swipe on a slider isn't the next file).
    DisposableEffect(Unit) {
        onLock(true)
        onDispose { onLock(false); vm.clippingOff() }
    }
    BackHandler(onBack = onDone)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxHeight(0.45f).statusBarsPadding().fillMaxWidth()) {
            val frame = still
            when {
                frame != null && steps != null -> key(frame) {
                    StillFrame(frame, steps.steps, 0, zoom, shift, Modifier.fillMaxSize())
                    Box(
                        Modifier.fillMaxSize().transformable(photoZoom, canPan = { zoom > 1f }),
                    )
                }
                failed -> Text(tr("Не удалось показать файл", "Couldn't show the file"), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.align(Alignment.Center))
                else -> CircularProgressIndicator(color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.align(Alignment.Center))
            }
            ColourActions(
                vm, look, bypass,
                onPaste = { saved = it; vm.saveLook(file, it) },
                onBypass = { bypass = !bypass },
                onDone = onDone,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp),
            )
        }
        ColorPanel(
            Modifier.weight(1f),
            false, look, saved != null, false, vm.clipping,
            onLook = { saved = it; vm.saveLook(file, it) },
            onLive = { steps?.matrix?.set(it) },
            onSharpLive = { amount, radius -> steps?.sharpLive(amount, radius) },
            onLutLive = {},
            onFilmLive = { steps?.film?.set(it) },
            onClipping = vm::toggleClipping,
            onReset = { saved = null; vm.saveLook(file, null) },
        )
    }
}

/** «Свет и цвет»: the I-Log LUT and its strength, exposure, saturation, sharpness and its radius. */
@Composable
private fun LightSliders(
    iLog: Boolean,
    look: ColorLook,
    onLook: (ColorLook) -> Unit,
    onLive: (ColorLook) -> Unit,
    onSharpLive: (amount: Float, radius: Float) -> Unit,
    onLutLive: (Float) -> Unit,
) {
    if (iLog) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = look.lut, onCheckedChange = { onLook(look.copy(lut = it)) })
            Spacer(Modifier.width(10.dp))
            Text("I-Log → Rec.709", color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
        }
    }
    // Every slider shows as it moves (the effects read their settings on each frame).
    if (iLog && look.lut) {
        LookSlider(tr("Сила LUT", "LUT strength"), look.strength, 0f..1f, { "${Math.round(it * 100)} %" }, live = onLutLive) {
            onLook(look.copy(strength = it))
        }
    }
    LookSlider(
        tr("Экспозиция", "Exposure"), look.exposure, -2f..2f, { "%+.1f EV".format(it) },
        live = { onLive(look.copy(exposure = it)) },
    ) { onLook(look.copy(exposure = it)) }
    val tonePercent: (Float) -> String = { "%+d %%".format(Math.round(it * 100)) }
    LookSlider(tr("Света", "Highlights"), look.highlights, -1f..1f, tonePercent,
        live = { onLive(look.copy(highlights = it)) }) { onLook(look.copy(highlights = it)) }
    LookSlider(tr("Тени", "Shadows"), look.shadows, -1f..1f, tonePercent,
        live = { onLive(look.copy(shadows = it)) }) { onLook(look.copy(shadows = it)) }
    LookSlider(
        tr("Насыщенность", "Saturation"), look.saturation, 0f..2f, { "${Math.round(it * 100)} %" },
        live = { onLive(look.copy(saturation = it)) },
    ) { onLook(look.copy(saturation = it)) }
    // Unsharp mask on brightness: how much, and how wide the contours it lifts (small = fine texture, large =
    // shapes; too large shows halos).
    LookSlider(
        tr("Резкость", "Sharpness"), look.sharpness, 0f..1f, { "${Math.round(it * 100)} %" },
        live = { onSharpLive(it, look.sharpRadius) },
    ) { onLook(look.copy(sharpness = it)) }
    if (look.sharpness > 0f) {
        LookSlider(
            tr("Радиус", "Radius"), look.sharpRadius, 0.5f..3f, { "%.1f ".format(it) + tr("пкс", "px") },
            live = { onSharpLive(look.sharpness, it) },
        ) { onLook(look.copy(sharpRadius = it)) }
    }
}

/**
 * «Стиль» (see FilmMath, Looks): a film look preset with its description and strength; the film print — contrast with
 * a soft shoulder, dense colour, split toning; warmth as a white balance; an even skin tone (skin keeps its hue through
 * all of it anyway); grain and halation.
 */
@Composable
private fun FilmSliders(look: ColorLook, onLook: (ColorLook) -> Unit, onFilmLive: (ColorLook) -> Unit) {
    fun percent(v: Float) = "${Math.round(v * 100)} %"
    val preset = Look.of(look.preset)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (l in Look.entries) {
            FilterChip(
                selected = l == preset,
                onClick = { onLook(look.copy(preset = l.ordinal)) },
                label = { Text(tr(l.ru, l.en)) },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = Color.Transparent, labelColor = MaterialTheme.colorScheme.onSurface,
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer, selectedLabelColor = MARK_COLOR,
                ),
            )
        }
    }
    if (preset != Look.NONE) {
        Text(tr(preset.aboutRu, preset.aboutEn), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        LookSlider(tr("Сила", "Strength"), look.presetStrength, 0f..1f, ::percent, live = { onFilmLive(look.copy(presetStrength = it)) }) {
            onLook(look.copy(presetStrength = it))
        }
    }
    LookSlider(tr("Плёнка", "Film"), look.film, 0f..1f, ::percent, live = { onFilmLive(look.copy(film = it)) }) {
        onLook(look.copy(film = it))
    }
    LookSlider(
        tr("Холод ↔ тепло", "Cool ↔ warm"), look.warmth, -1f..1f, { "%+d".format(Math.round(it * 100)) },
        live = { onFilmLive(look.copy(warmth = it)) },
    ) { onLook(look.copy(warmth = it)) }
    // Skin keeps its hue on its own; this evens it out (redness, a green cast from leaves).
    LookSlider(tr("Ровная кожа", "Even skin"), look.skin, 0f..1f, ::percent, live = { onFilmLive(look.copy(skin = it)) }) {
        onLook(look.copy(skin = it))
    }
    LookSlider(tr("Зерно", "Grain"), look.grain, 0f..1f, ::percent, live = { onFilmLive(look.copy(grain = it)) }) {
        onLook(look.copy(grain = it))
    }
    LookSlider(tr("Ореол", "Halation"), look.halation, 0f..1f, ::percent, live = { onFilmLive(look.copy(halation = it)) }) {
        onLook(look.copy(halation = it))
    }
}

/** One colour setting: name, slider, value; [live] as it moves, [onSet] when it is let go. */
@Composable
private fun LookSlider(
    name: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    label: (Float) -> String,
    live: (Float) -> Unit = {},
    onSet: (Float) -> Unit,
) {
    var v by remember(value) { mutableFloatStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, modifier = Modifier.width(104.dp))
        Slider(v, { v = it; live(it) }, Modifier.weight(1f), valueRange = range, onValueChangeFinished = { onSet(v) })
        Text(label(v), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.width(44.dp), textAlign = TextAlign.End)
    }
}

/**
 * A zoomed picture may move only as far as its edges reach the frame's. The picture is fitted into the [w]×[h] box
 * (black bars on two sides), so the room to move comes from its shown size, not the box's.
 */
private fun clampShift(shift: Offset, zoom: Float, w: Float, h: Float, video: androidx.media3.common.VideoSize, rotated: Boolean): Offset {
    val source = if (video.width > 0 && video.height > 0) video.width * video.pixelWidthHeightRatio / video.height else w / h
    // Full screen turns the picture 90°: on screen its width is the source's height and the other way round.
    val aspect = if (rotated) 1f / source else source
    val (shownW, shownH) = if (aspect > w / h) w to w / aspect else h * aspect to h
    val maxX = maxOf(0f, (zoom * shownW - w) / 2)
    val maxY = maxOf(0f, (zoom * shownH - h) / 2)
    return Offset(shift.x.coerceIn(-maxX, maxX), shift.y.coerceIn(-maxY, maxY))
}

/** The camera-style film strip: a frame per marked piece with its length; the playing one framed in yellow. */
@Composable
private fun FilmStrip(pieces: List<Highlight>, frames: List<ImageBitmap?>, current: Int, onPick: (Int) -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(current) { if (current >= 0) state.animateScrollToItem(maxOf(0, current - 1)) }
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding().padding(vertical = 10.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(pieces) { i, piece ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onPick(i) }) {
                Box(
                    Modifier.size(112.dp, 63.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(2.dp, if (i == current) MARK_COLOR else Color.Transparent, RoundedCornerShape(6.dp)),
                ) {
                    frames.getOrNull(i)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    val seconds = (piece.endMs!! - piece.startMs) / 1000.0
                    Text(
                        "%.1f ".format(seconds) + tr("с", "s"),
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier.align(Alignment.BottomEnd).background(Color(0x99000000)).padding(horizontal = 4.dp),
                    )
                }
                Text(clock(piece.startMs), color = if (i == current) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
        }
    }
}

/**
 * Editing the pieces as in a video editor: frames along the whole video under a fixed playhead in the middle — drag
 * the strip to move through the video (the picture follows), pinch to zoom from the whole video to a couple of
 * seconds. Pieces are yellow bands over the frames; a tap selects one, its edges get handles: the start snaps to the
 * nearest key frame (ticks at the top), the end is free (snaps too if the video has B-frames), neither crosses a
 * neighbour. «+ Кусок» adds one at the playhead (into the free gap there).
 */
@Composable
private fun TimelineEditor(
    vm: CameraController,
    file: CameraFile,
    player: ExoPlayer,
    paused: Boolean,
    pieces: List<Highlight>,
    current: Int,
    durationMs: Long,
    edited: Boolean,
    keys: KeyFrames?,
    onSelect: (Int) -> Unit,
    onChange: (Int, Highlight) -> Unit,
    onSplit: (Long) -> Unit,
    onAdd: (Long) -> Unit,
    onDelete: (Int) -> Unit,
    onReset: (() -> Unit)?,
    onDone: () -> Unit,
) {
    val density = LocalDensity.current
    val tilePx = with(density) { TILE_WIDTH.toPx() }
    val handlePx = with(density) { HANDLE_WIDTH.toPx() }
    val duration = maxOf(durationMs, 1L)
    var widthPx by remember { mutableIntStateOf(0) }
    // Zoom (px per ms; 0 until the width is known) and the time under the playhead.
    var pxPerMs by remember(file.uri) { mutableFloatStateOf(0f) }
    var pos by remember(file.uri) { mutableLongStateOf(player.currentPosition) }
    val minPpm = if (widthPx > 0) widthPx.toFloat() / duration else 0f
    val maxPpm = if (widthPx > 0) maxOf(minPpm, widthPx / MIN_SPAN_MS) else 0f
    LaunchedEffect(widthPx, duration) {
        if (widthPx > 0) pxPerMs = if (pxPerMs == 0f) widthPx / minOf(duration, START_SPAN_MS).toFloat() else pxPerMs.coerceIn(minPpm, maxPpm)
    }
    // While the strip is being dragged (and a moment after) it leads and the player follows; otherwise the strip
    // follows the playing video.
    var touchedAt by remember { mutableLongStateOf(0L) }
    var scrubbing by remember(player) { mutableStateOf(false) }
    var stripGesture by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf<Highlight?>(null) } // the selected piece while a handle is dragged
    var deleting by remember(file.uri) { mutableStateOf<Highlight?>(null) }
    val scrub = remember(player) { EditorScrub(player) }
    LaunchedEffect(player) {
        while (true) {
            if (!scrubbing && !stripGesture && drag == null && android.os.SystemClock.uptimeMillis() - touchedAt > 400) {
                pos = player.currentPosition
            }
            delay(30)
        }
    }
    fun seek(at: Long) {
        pos = at.coerceIn(0L, duration)
        touchedAt = android.os.SystemClock.uptimeMillis()
        player.seekTo(pos)
    }
    val shown = if (drag != null && current in pieces.indices) pieces.toMutableList().also { it[current] = drag!! } else pieces
    val latestShown by rememberUpdatedState(shown)
    val latestSelect by rememberUpdatedState(onSelect)

    // Frames: one per tile, at multiples of 2 s (the camera's key frame spacing), wider steps when zoomed out —
    // the same times at every zoom, so loaded frames are reused. Nearest the playhead first.
    val frames = remember(file.uri) { mutableStateMapOf<Long, ImageBitmap>() }
    val step = if (pxPerMs > 0f) tileStep(pxPerMs, tilePx) else 0L
    val half = if (pxPerMs > 0f) (widthPx / 2f / pxPerMs).toLong() else 0L
    val firstTile = if (step > 0) maxOf(0L, (pos - 2 * half) / step) else 0L
    val lastTile = if (step > 0) minOf((duration - 1) / step, (pos + 2 * half) / step) else -1L
    LaunchedEffect(file.uri, step, firstTile, lastTile) {
        if (step <= 0) return@LaunchedEffect
        val wanted = (firstTile..lastTile).map { it * step }.filter { it !in frames }.sortedBy { abs(it - pos) }
        for (t in wanted) vm.timelineFrame(file, t)?.let { frames[t] = it }
    }

    val palette = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(palette.surface).navigationBarsPadding().padding(vertical = 6.dp)) {
        EditorPlaybackControls(
            position = { pos },
            durationMs = durationMs,
            playing = !paused && (durationMs <= 0 || pos < durationMs),
            pieces = shown,
            onPlayPause = {
                if (!paused && (durationMs <= 0 || pos < durationMs)) player.pause()
                else {
                    if (player.playbackState == Player.STATE_ENDED || (durationMs > 0 && pos >= durationMs)) seek(0L)
                    player.play()
                }
            },
            onScrub = {
                scrubbing = true
                pos = it
                scrub.preview(it)
            },
            onScrubFinished = {
                if (scrubbing) seek(pos)
                scrubbing = false
            },
            onJump = ::seek,
        )
        // Where the playhead is, and the selected piece.
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            val sel = shown.getOrNull(current)
            Text(clockTenths(pos), color = palette.onSurface, fontSize = 13.sp)
            Text(
                if (sel != null) {
                    "   ${clockTenths(sel.startMs)} – ${clockTenths(sel.endMs!!)} · " + "%.1f ".format((sel.endMs - sel.startMs) / 1000.0) + tr("с", "s")
                } else if (pieces.isEmpty()) {
                    "   " + tr("Кусков нет — добавьте у линии", "No pieces — add one at the line")
                } else {
                    "   " + tr("Коснитесь куска, чтобы править", "Tap a piece to edit it")
                },
                color = if (sel != null) palette.primary else palette.onSurfaceVariant,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Button(onDone, Modifier.padding(start = 8.dp)) { Text(tr("Готово", "Done")) }
        }
        Box(
            Modifier.fillMaxWidth().height(TIMELINE_HEIGHT).onSizeChanged { widthPx = it.width }
                .pointerInput(player, duration) {
                    detectTapGestures { o ->
                        if (pxPerMs <= 0f) return@detectTapGestures
                        val ms = pos + ((o.x - size.width / 2f) / pxPerMs).toLong()
                        latestSelect(latestShown.indexOfFirst { ms >= it.startMs && ms < it.endMs!! })
                        seek(ms)
                    }
                }
                .pointerInput(player, widthPx, duration) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var pinching = false
                        var scrolling = false
                        var stripPosition = pos.toDouble()
                        try {
                            do {
                                val initial = awaitPointerEvent(PointerEventPass.Initial)
                                if (initial.changes.count { it.pressed } >= 2) pinching = true
                                if (pinching) {
                                    stripGesture = true
                                    pxPerMs = (pxPerMs * initial.calculateZoom()).coerceIn(minPpm, maxPpm)
                                    initial.changes.forEach { it.consume() }
                                } else {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed || change.isConsumed || pxPerMs <= 0f) continue
                                    val distance = change.position.x - down.position.x
                                    val dx = if (scrolling) change.position.x - change.previousPosition.x
                                    else if (abs(distance) > viewConfiguration.touchSlop) {
                                        scrolling = true
                                        stripGesture = true
                                        stripPosition = pos.toDouble()
                                        distance - viewConfiguration.touchSlop * if (distance > 0f) 1f else -1f
                                    } else continue
                                    change.consume()
                                    stripPosition = (stripPosition - dx / pxPerMs).coerceIn(0.0, duration.toDouble())
                                    pos = stripPosition.roundToLong()
                                    scrub.preview(pos)
                                }
                            } while (initial.changes.any { it.pressed })
                        } finally {
                            if (scrolling) seek(pos)
                            stripGesture = false
                        }
                    }
                },
        ) {
            androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                val ppm = pxPerMs
                if (ppm <= 0f || step <= 0) return@Canvas
                val cx = size.width / 2f
                fun x(ms: Long) = cx + (ms - pos) * ppm
                val stripTop = KEY_TICKS_PX
                val stripH = size.height - stripTop
                for (k in firstTile..lastTile) {
                    val t = k * step
                    val left = x(t)
                    val right = x(minOf(t + step, duration))
                    if (right < 0 || left > size.width) continue
                    // A dark gap between frames, so each one's edges show.
                    val img = frames[t]
                    if (img == null) {
                        drawRect(palette.surfaceVariant, Offset(left, stripTop), Size(right - left - FRAME_GAP_PX, stripH))
                    } else {
                        drawCover(img, left, stripTop, right - left - FRAME_GAP_PX, stripH)
                    }
                }
                // Key frames: where a piece can start (only when they aren't packed too tight to see).
                keys?.ms?.let { ks ->
                    if (ks.size > 1 && (ks[1] - ks[0]) * ppm >= 6f) {
                        for (k in ks) {
                            val kx = x(k)
                            if (kx in 0f..size.width) drawLine(palette.onSurfaceVariant, Offset(kx, 0f), Offset(kx, stripTop - 2), 2f)
                        }
                    }
                }
                // Pieces: a band, bold edges and a triangle inside each edge at the top — two pieces that meet still
                // show where one ends and the next begins.
                val edge = MARK_COLOR.copy(alpha = 1f)
                val tri = EDGE_TRIANGLE_PX
                for ((i, p) in shown.withIndex()) {
                    val left = x(p.startMs)
                    val right = x(p.endMs!!)
                    if (right < 0 || left > size.width) continue
                    drawRect(MARK_COLOR.copy(alpha = if (i == current) 0.45f else 0.3f), Offset(left, stripTop), Size(right - left, stripH))
                    drawLine(edge, Offset(left + 2, stripTop), Offset(left + 2, size.height), 4f)
                    drawLine(edge, Offset(right - 2, stripTop), Offset(right - 2, size.height), 4f)
                    val t = minOf(tri, (right - left) / 2)
                    drawPath(Path().apply { moveTo(left, stripTop); lineTo(left + t, stripTop); lineTo(left, stripTop + t); close() }, edge)
                    drawPath(Path().apply { moveTo(right, stripTop); lineTo(right - t, stripTop); lineTo(right, stripTop + t); close() }, edge)
                    if (i == current) drawRect(edge, Offset(left, stripTop), Size(right - left, stripH), style = Stroke(2f))
                }
                drawLine(palette.primary, Offset(cx, 0f), Offset(cx, stripTop), 4f)
                drawLine(Color.Black, Offset(cx, stripTop), Offset(cx, size.height), 6f)
                drawLine(Color.White, Offset(cx, stripTop), Offset(cx, size.height), 3f)
            }
            // Handles on the selected piece's edges.
            val sel = shown.getOrNull(current)
            if (sel != null) {
                for (edge in listOf(Edge.START, Edge.END)) {
                    Box(
                        Modifier
                            .offset {
                                val ms = if (edge == Edge.START) sel.startMs else sel.endMs!!
                                val cx = widthPx / 2f
                                IntOffset((cx + (ms - pos) * pxPerMs - handlePx / 2).roundToInt(), 0)
                            }
                            .size(HANDLE_WIDTH, TIMELINE_HEIGHT)
                            .pointerInput(player, current, edge, pieces, keys, duration) {
                                var raw = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        val p = pieces.getOrNull(current) ?: return@detectHorizontalDragGestures
                                        drag = p
                                        raw = (if (edge == Edge.START) p.startMs else p.endMs!!).toFloat()
                                    },
                                    onDragEnd = {
                                        drag?.let { p ->
                                            seek(if (edge == Edge.START) p.startMs else p.endMs!!)
                                            onChange(current, p)
                                        }
                                        drag = null
                                    },
                                    onDragCancel = { drag = null },
                                ) { change, dx ->
                                    change.consume()
                                    val p = drag ?: return@detectHorizontalDragGestures
                                    raw += dx / pxPerMs
                                    val before = pieces.take(current).maxOfOrNull { it.endMs!! } ?: 0L
                                    val after = pieces.drop(current + 1).minOfOrNull { it.startMs } ?: duration
                                    val minLen = Highlights.MIN_PIECE_MS
                                    val moved = if (edge == Edge.START) {
                                        val hi = p.endMs!! - minLen
                                        // A key frame, or right onto the end of the piece before (they then meet).
                                        val touch = if (current > 0) before else null
                                        (keys?.nearestStart(raw.toLong(), before, hi, touch) ?: raw.toLong()).coerceIn(before, maxOf(before, hi))
                                    } else {
                                        val lo = p.startMs + minLen
                                        val free = raw.toLong()
                                        (if (keys?.bFrames == true) keys.nearest(free, lo, after) else free).coerceIn(minOf(lo, after), after)
                                    }
                                    drag = if (edge == Edge.START) p.copy(startMs = moved) else p.copy(endMs = moved)
                                    scrub.preview(moved)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(HANDLE_WIDTH - 6.dp, TIMELINE_HEIGHT - 6.dp).background(MARK_COLOR, RoundedCornerShape(4.dp)))
                        Box(Modifier.size(2.dp, 18.dp).background(Color.Black))
                    }
                }
            }
        }
        val targets = Highlights.cursorTargets(pieces, current, pos, durationMs.takeIf { it > 0 })
        Row(
            Modifier.padding(horizontal = 8.dp).horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton({ onSplit(pos) }, enabled = targets.split != null) {
                Text(tr("Разделить", "Split"))
            }
            TextButton({ onAdd(pos) }, enabled = targets.canAdd) {
                Text(tr("+ Кусок", "+ Piece"))
            }
            TextButton(
                onClick = {
                    targets.start?.let { i -> onChange(i, pieces[i].copy(startMs = pos)) }
                },
                enabled = targets.start != null,
            ) { Text(tr("Начать тут", "Start here")) }
            TextButton(
                onClick = {
                    targets.end?.let { i -> onChange(i, pieces[i].copy(endMs = pos)) }
                },
                enabled = targets.end != null,
            ) { Text(tr("Закончить тут", "End here")) }
            if (current in pieces.indices) TextButton({ deleting = pieces[current] }) { Text(tr("Удалить", "Delete")) }
            if (edited && onReset != null) TextButton(onReset) { Text(tr("Как на камере", "As on camera")) }
        }
    }
    deleting?.let { piece ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(tr("Удалить кусок?", "Delete the clip?")) },
            confirmButton = {
                TextButton({
                    val index = pieces.indexOf(piece)
                    if (index >= 0) onDelete(index)
                    deleting = null
                }) { Text(tr("Удалить", "Delete")) }
            },
            dismissButton = { TextButton({ deleting = null }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}

private enum class Edge { START, END }

/** Draw the cursor on every move and give the decoder time to show a frame between intermediate seeks. */
private class EditorScrub(private val player: ExoPlayer) {
    private var lastSeekAt = -75L

    fun preview(positionMs: Long) {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastSeekAt < 75L) return
        lastSeekAt = now
        player.seekTo(positionMs)
    }
}

@Composable
@kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun EditorPlaybackControls(
    position: () -> Long,
    durationMs: Long,
    playing: Boolean,
    pieces: List<Highlight>,
    onPlayPause: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    onJump: (Long) -> Unit,
) {
    val pos = position()
    val duration = durationMs.coerceAtLeast(1L)
    val enabled = durationMs > 0L
    val points = remember(pieces, duration) { Highlights.navigationPoints(pieces, duration) }
    val previous = points.lastOrNull { it < pos }
    val next = points.firstOrNull { it > pos }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onPlayPause) {
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                if (playing) tr("Пауза", "Pause") else tr("Воспроизвести", "Play"),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Slider(
            value = pos.coerceIn(0L, duration).toFloat(),
            onValueChange = { onScrub(it.roundToLong()) },
            onValueChangeFinished = onScrubFinished,
            valueRange = 0f..duration.toFloat(),
            enabled = enabled,
            modifier = Modifier.weight(1f),
            thumb = { Box(Modifier.size(14.dp).background(MaterialTheme.colorScheme.primary, CircleShape)) },
            track = { EditorSeekTrack(pos, duration, pieces) },
        )
        Text(
            "${clock(pos)} / ${clock(durationMs)}",
            Modifier.padding(start = 10.dp),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        IconButton({ onJump(0L) }, enabled = enabled && pos > 0L) {
            Icon(Icons.Filled.SkipPrevious, tr("В начало файла", "Go to start of file"))
        }
        IconButton({ previous?.let(onJump) }, enabled = enabled && previous != null) {
            Icon(Icons.Filled.KeyboardArrowLeft, tr("К предыдущей границе", "Go to previous boundary"))
        }
        IconButton({ next?.let(onJump) }, enabled = enabled && next != null) {
            Icon(Icons.Filled.KeyboardArrowRight, tr("К следующей границе", "Go to next boundary"))
        }
        IconButton({ onJump(durationMs) }, enabled = enabled && pos < durationMs) {
            Icon(Icons.Filled.SkipNext, tr("В конец файла", "Go to end of file"))
        }
    }
}

@Composable
private fun EditorSeekTrack(pos: Long, duration: Long, pieces: List<Highlight>) {
    val palette = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        fun x(ms: Long): Float = size.width * (ms.coerceIn(0L, duration).toFloat() / duration)
        val corner = CornerRadius(size.height / 2f)
        drawRoundRect(palette.surfaceVariant, cornerRadius = corner)
        drawRoundRect(palette.primary, size = Size(x(pos), size.height), cornerRadius = corner)
        for (piece in pieces) {
            val left = x(piece.startMs)
            val right = x(piece.endMs ?: continue)
            if (right <= left) continue
            drawRect(Color(0xFFFFD54F), Offset(left, 0f), Size(right - left, size.height))
            // Keep the shared edge visible when two ranges touch.
            drawLine(Color(0xFF805B00), Offset(left, 0f), Offset(left, size.height), strokeWidth = 1.dp.toPx())
        }
    }
}

/** A frame fills its tile, cropped to the tile's shape. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCover(img: ImageBitmap, left: Float, top: Float, w: Float, h: Float) {
    if (w <= 0f || h <= 0f) return
    val tileAspect = w / h
    val imgAspect = img.width.toFloat() / img.height
    val (sw, sh) = if (imgAspect > tileAspect) (img.height * tileAspect).toInt() to img.height else img.width to (img.width / tileAspect).toInt()
    drawImage(
        img,
        srcOffset = IntOffset((img.width - sw) / 2, (img.height - sh) / 2),
        srcSize = IntSize(maxOf(1, sw), maxOf(1, sh)),
        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
        dstSize = IntSize(maxOf(1, w.roundToInt()), maxOf(1, h.roundToInt())),
    )
}

/** Time per frame tile: 2 s (the key frame spacing), doubled until a tile is at least [tilePx] wide. */
private fun tileStep(pxPerMs: Float, tilePx: Float): Long {
    var step = 2_000L
    while (step * pxPerMs < tilePx) step *= 2
    return step
}

private val TIMELINE_HEIGHT = 64.dp
private val TILE_WIDTH = 56.dp
private val HANDLE_WIDTH = 22.dp

/** Dark gap between frames on the timeline. */
private const val FRAME_GAP_PX = 3f

/** The triangles marking a piece's edges (inside it, at the top of the frames). */
private const val EDGE_TRIANGLE_PX = 26f

/** Room above the frames for the key frame ticks. */
private const val KEY_TICKS_PX = 14f

/** The timeline opens showing this much (or the whole video if shorter) and zooms in to [MIN_SPAN_MS] per screen. */
private const val START_SPAN_MS = 20_000L
private const val MIN_SPAN_MS = 1_500f

private fun clockTenths(ms: Long): String = "%d:%02d.%d".format(ms / 60_000, ms / 1000 % 60, ms / 100 % 10)

/** A seek can land a little before the piece's start (key frames); don't bounce on that. */
private const val SKIP_SLACK_MS = 300L

/** The seek bar's default marker colour (media3 ad markers), so the chips match the ticks. */
internal val MARK_COLOR = Color(0xB2FFFF00)

private fun clock(ms: Long): String = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)

@OptIn(UnstableApi::class)
private fun livePhotoSource(
    vm: CameraController,
    context: android.content.Context,
    clip: CameraFile?,
    local: LiveCover.Video?,
): DataSource.Factory? = when {
    local != null -> LiveVideoDataSource.Factory(context.contentResolver, local)
    clip != null -> vm.previewSource()
    else -> null
}

private fun cameraLivePreviewAvailable(vm: CameraController, clip: CameraFile?): Boolean =
    clip != null && vm.previewSource() != null && vm.previewUrl(clip).endsWith(".lrv", ignoreCase = true)

private fun livePlaybackMessage(error: PlaybackException): String = when (error.errorCode) {
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED ->
        tr("Телефон не смог декодировать видео живого фото.", "This phone couldn't decode the live photo video.")
    else -> tr("Не удалось прочитать видео живого фото. Проверьте файл или связь с камерой.",
        "Couldn't read the live photo video. Check the file or the camera connection.")
}

@OptIn(UnstableApi::class)
private fun livePlayer(context: android.content.Context): ExoPlayer =
    ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true)).build().apply {
        trackSelectionParameters = trackSelectionParameters.buildUpon()
            .setMaxVideoSize(1920, 1920)
            .build()
    }

@OptIn(UnstableApi::class)
@Composable
private fun LivePhotoPlayback(
    vm: CameraController,
    photo: CameraFile,
    clip: CameraFile?,
    local: LiveCover.Video?,
    onFinish: () -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val finish by rememberUpdatedState(onFinish)
    val fail by rememberUpdatedState(onError)
    var cameraFallback by remember(local?.item, clip?.uri) { mutableStateOf(false) }
    val playbackLocal = if (cameraFallback) null else local
    val source = remember(playbackLocal?.item, clip?.uri, cameraFallback) { livePhotoSource(vm, context, clip, playbackLocal) }
    if (source == null || (playbackLocal == null && clip == null)) {
        LaunchedEffect(Unit) {
            vm.log("живое фото ${photo.name}: нет связи с камерой по Wi-Fi")
            fail(tr("Нет связи с камерой по Wi-Fi", "No Wi-Fi link to the camera"))
        }
        return
    }
    var rendered by remember(playbackLocal?.item, clip?.uri, cameraFallback) { mutableStateOf(false) }
    val player = remember(playbackLocal?.item, clip?.uri, cameraFallback) {
        livePlayer(context).apply {
            addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() { rendered = true }
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) finish()
                }
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    vm.log("живое фото ${photo.name}: ${error.errorCodeName} ${error.message}")
                    if (!cameraFallback && playbackLocal != null && cameraLivePreviewAvailable(vm, clip)) {
                        cameraFallback = true
                    } else fail(livePlaybackMessage(error))
                }
            })
            val uri = playbackLocal?.item?.toString() ?: vm.previewUrl(clip!!)
            setMediaSource(ProgressiveMediaSource.Factory(source).createMediaSource(MediaItem.fromUri(uri)))
            repeatMode = Player.REPEAT_MODE_OFF
            playWhenReady = true
            prepare()
        }
    }
    KeepScreenAwake(player)
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = false } },
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (rendered) 1f else 0f },
    )
}

/**
 * A live photo's clip (its low-res copy, straight from the camera) as a frame picker: our own slider over the whole
 * clip, the frame large, a play button to watch it. «Сделать обложкой» replaces the photo in the gallery file with
 * that frame (taken from the full-resolution clip).
 */
@OptIn(UnstableApi::class)
@Composable
private fun FramePicker(vm: CameraController, photo: CameraFile, clip: CameraFile?, local: LiveCover.Video?, active: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    var cameraFallback by remember(local?.item, clip?.uri) { mutableStateOf(false) }
    val playbackLocal = if (cameraFallback) null else local
    val source = remember(playbackLocal?.item, clip?.uri, cameraFallback) {
        livePhotoSource(vm, context, clip, playbackLocal)
    }
    if (source == null || (playbackLocal == null && clip == null)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.Center) {
            Text(tr("Нет связи с камерой по Wi-Fi", "No Wi-Fi link to the camera"), color = Color.White)
            TextButton(onBack) { Text(tr("Назад", "Back")) }
        }
        return
    }
    var playerError by remember(local?.item, clip?.uri) { mutableStateOf<String?>(null) }
    val player = remember(playbackLocal?.item, clip?.uri, cameraFallback) {
        livePlayer(context).apply {
            addListener(object : Player.Listener {
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    vm.log("живое фото ${photo.name}: ${error.errorCodeName} ${error.message}")
                    if (!cameraFallback && playbackLocal != null && cameraLivePreviewAvailable(vm, clip)) {
                        cameraFallback = true
                    } else playerError = livePlaybackMessage(error)
                }
            })
            val uri = playbackLocal?.item?.toString() ?: vm.previewUrl(clip!!)
            setMediaSource(ProgressiveMediaSource.Factory(source).createMediaSource(MediaItem.fromUri(uri)))
            setSeekParameters(SeekParameters.EXACT)
            repeatMode = Player.REPEAT_MODE_ONE
            seekTo(LivePhoto.DEFAULT_COVER_US / 1000) // where the photo was taken
            playWhenReady = false
            prepare()
        }
    }
    KeepScreenAwake(player)
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, active) { if (!active) player.pause() }
    var durationMs by remember { mutableLongStateOf(0L) }
    var positionMs by remember { mutableLongStateOf(LivePhoto.DEFAULT_COVER_US / 1000) }
    var isPlaying by remember { mutableStateOf(false) }
    LaunchedEffect(player) {
        while (true) {
            if (player.duration > 0) durationMs = player.duration
            if (player.isPlaying) positionMs = player.currentPosition
            isPlaying = player.isPlaying
            delay(50)
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(top = 64.dp)) {
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply { this.player = player; useController = false } },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        Column(
            Modifier.fillMaxWidth().background(Color(0xCC000000)).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ if (player.isPlaying) player.pause() else player.play() }) {
                    Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White)
                }
                Slider(
                    value = positionMs.toFloat(),
                    onValueChange = { player.pause(); positionMs = it.toLong(); player.seekTo(positionMs) },
                    valueRange = 0f..maxOf(durationMs, 1L).toFloat(),
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                tr("Кадр: ", "Frame: ") + "%.2f ".format(positionMs / 1000.0) + tr("с", "s") + " · " +
                    tr("фото снято на 1,5 с", "the photo was taken at 1.5 s"),
                color = Color(0xCCFFFFFF),
                fontSize = 13.sp,
            )
            Spacer(Modifier.height(10.dp))
            playerError?.let { error ->
                Text(error, color = Color.White)
                TextButton({ playerError = null; player.prepare() }) { Text(tr("Повторить", "Retry")) }
            }
            Button(
                { player.pause(); vm.setLiveCover(photo, player.currentPosition * 1000); onBack() },
                Modifier.fillMaxWidth(),
                enabled = playerError == null && durationMs > 0,
            ) { Text(tr("Сделать обложкой", "Make it the cover")) }
            OutlinedButton(onBack, Modifier.fillMaxWidth()) { Text(tr("Отмена", "Cancel"), color = Color.White) }
            Text(
                tr(
                    "Фото в галерее заменится кадром из видео (он может быть мягче фото). Исходное фото сохраняется в файле.",
                    "The gallery photo is replaced by a frame from the video (which may be softer). The original is kept in the file.",
                ),
                color = Color(0x99FFFFFF),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/**
 * A photo in the viewer, zoomable. With a colour of its own ([CameraController.photoLook]) and [coloured] (not while a
 * live photo's clip plays over it — the GPU's surface would cover the player's) it is drawn by the GPU through the
 * colour's steps, as in [PhotoColourEditor]; otherwise as decoded.
 */
@kotlin.OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class) // transformable(canPan)
@Composable
private fun PhotoPreview(vm: CameraController, file: CameraFile, coloured: Boolean, full: Boolean, landscapeFile: Boolean?) {
    val config = LocalConfiguration.current
    val maxSide = with(LocalDensity.current) { (maxOf(config.screenWidthDp, config.screenHeightDp).dp.toPx() * 1.5f).toInt() }
    // Reloaded after a cover change (the photo is then the chosen frame).
    var failed by remember(file.uri) { mutableStateOf(false) }
    val look = if (coloured) vm.photoLook(file) else null
    val image by produceState<ImageBitmap?>(null, file.uri, file.localUri, vm.coverVersion) {
        value = vm.previewPhoto(file, maxSide)
        failed = value == null
    }
    val still by produceState<android.graphics.Bitmap?>(null, file.uri, file.localUri, vm.coverVersion, look != null) {
        value = if (look != null) vm.photoStill(file) else null
    }
    val steps = remember(still) { still?.let { PhotoSteps(look ?: ColorLook(), false, PhotoSteps.scaleFor(it)) } }
    LaunchedEffect(steps, look) { if (look != null) steps?.set(look) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val zoom = rememberTransformableState { zoomChange, pan, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 6f)
        offset = if (scale == 1f) Offset.Zero else offset + pan
    }
    val gestures = Modifier.fillMaxSize()
        .pointerInput(Unit) {
            // Double tap: 1x ↔ 2.5x.
            detectTapGestures(onDoubleTap = {
                if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
            })
        }
        // One finger moves the photo only when zoomed in; otherwise the swipe goes to the next file.
        .transformable(zoom, canPan = { scale > 1f })
    // Full screen: a landscape photo is turned 90° (the app is locked to portrait); a portrait one is left alone.
    val rotate = full && (landscapeFile ?: image?.let { it.width > it.height } ?: false)
    val bmp = image
    val frame = still
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            // Drawn by the player's own steps (a photo with a colour of its own): a SurfaceView can't be turned by the
            // layout, so it is turned inside its GL view. A new view on the turn (the renderer is bound once).
            look != null && frame != null && steps != null -> {
                key(frame, rotate) {
                    StillFrame(frame, steps.steps, 0, scale, offset, Modifier.fillMaxSize(), if (rotate) 90 else 0)
                }
                Box(gestures)
            }
            bmp == null && failed -> {
                // E.g. a RAW .dng the phone can't decode here: offer the phone's own apps.
                val context = LocalContext.current
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Text(tr("Не удалось показать файл", "Couldn't show the file"), color = Color.White)
                    file.localUri?.let { uri ->
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton({
                            runCatching {
                                context.startActivity(
                                    android.content.Intent(android.content.Intent.ACTION_VIEW)
                                        .setDataAndType(android.net.Uri.parse(uri), Downloader.mimeType(file.name))
                                        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                )
                            }
                        }) { Text(tr("Открыть в другом приложении", "Open in another app"), color = Color.White) }
                    }
                }
            }
            bmp == null -> CircularProgressIndicator(color = Color.White)
            else -> {
                val photo: @Composable () -> Unit = {
                    Image(
                        bmp,
                        file.name,
                        contentScale = ContentScale.Fit,
                        modifier = gestures.graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
                    )
                }
                if (rotate) {
                    // Laid out as if landscape, then turned to fill the portrait screen (as the sideways live preview does).
                    Box(
                        Modifier.fillMaxSize()
                            .layout { measurable, c ->
                                val p = measurable.measure(Constraints.fixed(c.maxHeight, c.maxWidth))
                                layout(c.maxWidth, c.maxHeight) { p.place((c.maxWidth - p.width) / 2, (c.maxHeight - p.height) / 2) }
                            }
                            .graphicsLayer { rotationZ = -90f },
                    ) { photo() }
                } else {
                    photo()
                }
            }
        }
    }
}
