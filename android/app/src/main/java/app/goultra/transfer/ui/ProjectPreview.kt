package app.goultra.transfer.ui

import app.goultra.transfer.camera.PositionedText
import app.goultra.transfer.camera.ProjectTextCue
import app.goultra.transfer.camera.MediaKind
import app.goultra.transfer.camera.Multicam
import app.goultra.transfer.camera.ProjectSolid
import app.goultra.transfer.camera.ClipFraming
import app.goultra.transfer.camera.FrameFit
import app.goultra.transfer.camera.ProjectFrame
import app.goultra.transfer.camera.placement
import app.goultra.transfer.R

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.LayoutInflater
import androidx.compose.material3.TextButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.Slider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.media3.common.MediaItem
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.image.BitmapFactoryImageDecoder
import androidx.media3.exoplayer.image.ImageOutput
import androidx.media3.exoplayer.image.ImageRenderer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager
import androidx.media3.exoplayer.source.preload.TargetPreloadStatusControl
import kotlinx.coroutines.delay
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.jpeg.JpegExtractor
import androidx.media3.ui.PlayerView
import androidx.media3.ui.AspectRatioFrameLayout
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean
import app.goultra.transfer.camera.CameraFile
import app.goultra.transfer.camera.ProjectClip
import app.goultra.transfer.camera.ProjectBranding
import app.goultra.transfer.camera.ProjectMusic
import app.goultra.transfer.camera.ProjectAudioClip

/**
 * One piece as a media3 item: its file's URI, cut to its range. A still has no range to cut — it is one picture, and
 * its length is how long the picture stands: the player holds it that long and moves on to the next piece.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private fun mediaItem(piece: Piece, id: String): MediaItem {
    val clip = piece.clip
    val uri = checkNotNull(piece.playbackUri)
    // A stable per-card id: the same piece may legally appear twice in a project, and the preload manager keys
    // sources by MediaItem equality, while the player needs two independent items.
    val builder = MediaItem.Builder().setUri(uri).setMediaId(id)
    if (piece.image) {
        return builder.setImageDurationMs(clip.durationMs.coerceAtLeast(1L)).build()
    }
    return builder
        .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(if (piece.coloured) 0L else clip.fromMs)
                .setEndPositionMs(if (piece.coloured) clip.durationMs else clip.toMs)
                .build(),
        )
        .build()
}

/**
 * The pieces' lengths, ms: the project's own numbers, never the player's. media3 knows a length only once an item is
 * prepared, and for a while it reported a still's length as its loading time — a clock built from its windows grew as it
 * played, a seek landed in the wrong piece, and the timeline (which draws by the clips' own lengths) and the click (which
 * counts project time) came apart at the joins. One sum for the picture, the lines and the sound: the model.
 */
private fun lengthsOf(clips: List<ProjectClip>): List<Long> = clips.map { it.durationMs }

/**
 * The project's clock at [posMs] into item [index]: everything before it plus the position in it. The position is kept
 * inside the piece — the player may read a moment past the model's end at a join, and the clock must not.
 */
internal fun clockAt(lengths: List<Long>, index: Int, posMs: Long): Long {
    if (lengths.isEmpty()) return posMs.coerceAtLeast(0L)
    val at = index.coerceIn(0, lengths.size - 1)
    return lengths.take(at).sum() + posMs.coerceIn(0L, lengths[at].coerceAtLeast(0L))
}

/** The item and the place in it that an absolute time of the project falls on (the end holds at the last item). */
internal fun seekPoint(lengths: List<Long>, atMs: Long): Pair<Int, Long> {
    if (lengths.isEmpty()) return 0 to 0L
    var left = atMs.coerceAtLeast(0L)
    for ((i, ms) in lengths.withIndex()) {
        if (left < ms || i == lengths.lastIndex) return i to left.coerceAtMost(ms)
        left -= ms
    }
    return lengths.lastIndex to 0L
}

/**
 * The long side of a photo as the preview decodes it: more than a phone screen needs, little enough to keep in hand ?
 * media3's own decoder samples a 50 MP photo down to it instead of taking it whole.
 */
private const val STILL_SIDE = 1280

/**
 * Where the player puts the picture of a still. The player waits while it is not here (a still's length starts only
 * once its picture is ready), and the preview draws it over the black the video surface leaves.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private class PhotoSink : ImageOutput {
    var shown by mutableStateOf<Bitmap?>(null)

    override fun onImageAvailable(presentationTimeUs: Long, bitmap: Bitmap) {
        shown = bitmap
    }

    /** Another piece (or the end): the picture goes, so the next still never shows the last one's. */
    override fun onDisabled() {
        shown = null
    }
}

/**
 * One piece of the preview's playlist: its card ([at] — its place in the project's clips), its file, and whether that
 * file is out of reach right now ([offline]: then the piece plays as its card's frame, marked).
 */
private data class Piece(val at: IndexedValue<ProjectClip>, val file: CameraFile, val offline: Boolean,
                         val playbackUri: String? = null, val coloured: Boolean = false, val composited: Boolean = false) {
    val clip: ProjectClip get() = at.value
    val image: Boolean get() = clip.role == ProjectClip.Role.STILL && !composited
}

/**
 * The project's preview: the pieces in the order they will play, each cut to its own range — a still is not cut, it is
 * one picture held for its length, and the player shows it (and waits for it, so its length never counts loading). They
 * are a media3 playlist: the pieces one after another for now; the base with its cutaways needs the montage engine
 * (P3). A camera file plays its light copy over Wi-Fi and a phone copy plays itself — the same sources the viewer uses.
 * A piece is known by its place in the project's clips ([clips] carries it), so the same piece put in twice is still
 * two cards.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun ProjectPreview(
    vm: CameraController,
    clips: List<IndexedValue<ProjectClip>>,
    play: Int?,
    backgroundColour: Int,
    frame: ProjectFrame,
    framingDraft: ClipFraming?,
    onReframe: (ClipFraming) -> Unit,
    onOpenFraming: (() -> Unit)?,
    onOpenLayout: (() -> Unit)? = null,
    onPlayed: () -> Unit,
    onPlaying: (Int?) -> Unit,
    carrying: Boolean,
    audioClips: List<ProjectAudioClip>,
    beats: List<Long>,
    audioEndMs: Long,
    clickVolume: Double,
    /** The project's own level for the clips' sound under the music (0 — music only, 1 — as recorded). */
    videoVolume: Double = ProjectMusic.UNDER_MUSIC,
    /** The project's own music level: it is kept whether a track is picked or not. */
    musicVolume: Double = 1.0,
    overlayAudio: VideoOverlayAudioSources = VideoOverlayAudioSources(),
    heard: MusicClock,
    captions: List<PositionedText>,
    captionDraft: ProjectTextCue?,
    onMoveCaption: (ProjectTextCue) -> Unit,
    onMoveCaptionDraft: (ProjectTextCue) -> Unit,
    /** The project's own clock, told out every tick: where the film is, and whether it plays (the timeline draws by it). */
    onClock: (timeMs: Long, playing: Boolean) -> Unit = { _, _ -> },
    /** A jump asked from outside (a tap on the timeline), in project ms; [onSeeked] says it has been taken. */
    seek: Long? = null,
    onSeeked: () -> Unit = {},
    onScrub: (Long) -> Unit,
    keepProjectTime: Boolean = false,
    onLiveFallback: (Boolean) -> Unit = {},
    draftVideoFrame: ((Long) -> ProjectClip?)? = null,
    voiceover: ProjectVoiceover,
    editorOpen: Boolean,
    workRange: LongRange? = null,
    workIn: Long? = null,
    workOut: Long? = null,
    onMarkWork: ((Long, Boolean) -> Unit)? = null,
    onClearWork: () -> Unit = {},
) {
    val context = LocalContext.current
    // Every piece with its file: the real one, or — out of reach — a stand-in played as its card's frame.
    val originals by remember(clips, vm) { derivedStateOf {
        val sources = mutableMapOf<String, Pair<CameraFile, Boolean>>()
        clips.map { item ->
            val name = item.value.file
            val (file, offline) = sources.getOrPut(name) {
                val real = vm.previewFile(name)
                (real ?: vm.offlineFile(name)) to (real == null)
            }
            Piece(item, file, offline)
        }
    } }
    val colourEnabled = AppPrefs.projectPreviewColour
    val colourKeys = if (colourEnabled) vm.lookKeys else emptyMap()
    val hasEffects = remember(clips) { clips.any { it.value.hasCompositing } }
    var liveFailed by remember(clips, frame, backgroundColour, colourKeys, vm.conn) { mutableStateOf(false) }
    val wantsLive = hasEffects && !liveFailed && framingDraft == null
    val onLiveFallbackNow by rememberUpdatedState(onLiveFallback)
    LaunchedEffect(liveFailed) { onLiveFallbackNow(liveFailed) }
    var playing by remember { mutableStateOf(false) }
    var reviewLoop by remember { mutableStateOf(false) }
    var reviewingRange by remember { mutableStateOf(false) }
    var replayFrom by remember { mutableLongStateOf(0L) }
    val rangeNow by rememberUpdatedState(workRange)
    KeepScreenAwake(playing)
    var playStartedAt by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val availableProxyVersion = vm.previewProxyVersion
    var playlistProxyVersion by remember { mutableIntStateOf(availableProxyVersion) }
    // A proxy can finish while Play is being pressed. Switch copies at the next pause, when rebuilding is safe.
    SideEffect {
        if (!playing && dragging == null) playlistProxyVersion = availableProxyVersion
    }
    val editingFraming = framingDraft != null
    val items = remember(originals, colourKeys, frame, backgroundColour, playlistProxyVersion, editingFraming, wantsLive) {
        originals.map { piece ->
            val composite = if (!wantsLive && (!editingFraming || piece.clip.videoLayers?.layout != null))
                vm.layersPreviewUri(piece.file, piece.clip, frame, backgroundColour) else null
            val coloured = if (wantsLive) null else colourKeys[piece.file.name]?.let { vm.colouredPreviewUri(piece.file, piece.clip, it) }
            val uri = composite ?: coloured ?: if (piece.offline) null else vm.previewPlaybackUri(piece.file)
            piece.copy(offline = uri == null, playbackUri = uri, coloured = composite != null || coloured != null,
                composited = composite != null)
        }
    }
    val photoLooks = remember(originals, colourKeys) {
        originals.asSequence().map { it.file }.distinctBy { it.name }.filter(vm::canColourPhoto)
            .mapNotNull { file -> colourKeys[file.name]?.let(ColorLook::decode)?.let { file.name to it } }.toMap()
    }
    val signature = remember(items, playlistProxyVersion, colourEnabled) {
        items.joinToString("|") { "${it.clip.file}:${it.clip.fromMs}-${it.clip.toMs}:${it.clip.muteSource}:${it.playbackUri}" } +
            ":proxy$playlistProxyVersion:colour$colourEnabled"
    }
    val pieceStarts = remember(items) { startsOf(items.map { it.clip }) }
    // Read by the clock's loop, which outlives a composition: a list captured once named the wrong card after a change.
    val onPlayingNow by rememberUpdatedState(onPlaying)
    val onClockNow by rememberUpdatedState(onClock)
    val onSeekedNow by rememberUpdatedState(onSeeked)
    val videoVolumeNow by rememberUpdatedState(videoVolume)
    // The camera's own data source (its Wi-Fi is bound to this app) under the stock one: content and file URIs keep
    // going to the phone's own readers. A photo is a plain JPEG by content, and the stock JPEG reader takes a JPEG for
    // a motion photo — the flag is what makes it a picture the playlist can show.
    val factory = remember(vm.conn) {
        val extractors = DefaultExtractorsFactory().setJpegExtractorFlags(JpegExtractor.FLAG_READ_IMAGE)
        val camera = vm.previewSource()
        if (camera == null) DefaultMediaSourceFactory(DefaultDataSource.Factory(context), extractors)
        else DefaultMediaSourceFactory(DefaultDataSource.Factory(context, camera), extractors)
    }
    // Where the picture of a still lands.
    val photo = remember { PhotoSink() }
    // The preload manager reads the pieces around the current one into the same disk cache the player uses. The
    // target control keeps it to the neighbours: a project may hold hundreds of pieces, but only a few are useful now.
    val preloadIndex = remember { AtomicInteger(0) }
    val compositionOwnsVideo = remember { AtomicBoolean(false) }
    // Photos and offline frames are skipped: their decode is local and quick, and their image renderer shares the
    // PhotoSink the preview draws — a preloaded next photo must not appear over the current piece.
    val noPreload = remember { java.util.concurrent.ConcurrentHashMap.newKeySet<Int>() }
    // The stock renderers, and an image renderer after them: a still is shown by the player itself, so the playlist
    // plays photos and pieces alike and one clock counts them both.
    var prewarmVideo by remember { mutableStateOf(true) }
    val engine = remember(factory, photo, prewarmVideo) {
        // In place of the stock image renderer, not after it: the track selector gives a picture to the first one
        // that takes it, so a renderer added at the end never saw a photo (the stock one decoded it whole, to nowhere).
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildImageRenderers(out: java.util.ArrayList<Renderer>) {
                out.add(ImageRenderer(BitmapFactoryImageDecoder.Factory(context).setMaxOutputSize(STILL_SIDE), photo))
            }
        }.experimentalSetEnableMediaCodecVideoRendererPrewarming(prewarmVideo)
        val target = TargetPreloadStatusControl<Int, DefaultPreloadManager.PreloadStatus> { index ->
            if (compositionOwnsVideo.get() || index in noPreload) {
                DefaultPreloadManager.PreloadStatus.PRELOAD_STATUS_NOT_PRELOADED
            } else when (index - preloadIndex.get()) {
                // A montage piece is often 2–4 s, but a hand-cut one can be longer: eight seconds ahead covers a whole
                // ordinary piece without leaving its tail to be fetched during playback.
                1, 2 -> DefaultPreloadManager.PreloadStatus.specifiedRangeLoaded(8_000L)
                -1, 3, 4 -> DefaultPreloadManager.PreloadStatus.PRELOAD_STATUS_SOURCE_PREPARED
                else -> DefaultPreloadManager.PreloadStatus.PRELOAD_STATUS_NOT_PRELOADED
            }
        }
        val builder = DefaultPreloadManager.Builder(context, target)
            .setMediaSourceFactory(factory)
            .setRenderersFactory(renderers)
        val player = builder.buildExoPlayer(ExoPlayer.Builder(context)).apply { playWhenReady = false }
        player to builder.build()
    }
    val player = engine.first
    val preload = engine.second
    val videoSync = remember(player) { PreviewVideoSync() }
    // The media items currently held by the manager, so a changed playlist releases exactly those.
    val loadedMedia = remember(player) { mutableListOf<MediaItem>() }
    fun preloadAt(index: Int) {
        preloadIndex.set(index)
        preload.setCurrentPlayingIndex(index)
        preload.invalidate()
    }
    // What the player holds right now: its indices mean this list, not the one just composed.
    val inPlayer = remember(player) { mutableListOf<Piece>() }
    val inPlayerStarts = remember(player) { mutableListOf<Long>() }
    // The same pieces in the same order, only their cards' places moved (a photo taken out before them): no rebuild,
    // but the cards they stand for are the new ones.
    LaunchedEffect(items, player) {
        if (inPlayer.size == items.size && inPlayer.indices.all { index ->
                val old = inPlayer[index]
                val new = items[index]
                old.clip.file == new.clip.file && old.clip.fromMs == new.clip.fromMs && old.clip.toMs == new.clip.toMs &&
                    old.clip.muteSource == new.clip.muteSource && old.playbackUri == new.playbackUri
            }) {
            inPlayer.clear()
            inPlayer.addAll(items)
        }
    }
    // The piece and the place in it, kept across a new player (the camera coming or going makes one): the preview goes
    // on from there instead of starting over.
    var resume by remember { mutableStateOf<Pair<ProjectClip, Long>?>(null) }
    // The piece the player is on: its picture is what the preview shows when that piece is a still.
    var current by remember(player) { mutableIntStateOf(0) }
    var videoAspect by remember(player) { mutableStateOf<Float?>(null) }
    val totalMs = remember(items) { items.sumOf { it.clip.durationMs } }
    // The clock of the whole timeline: absolute milliseconds, and its total.
    var shown by remember { mutableLongStateOf(0L) }
    val shownTotal = maxOf(totalMs, audioEndMs)
    val liveClips = remember(clips) { clips.map { it.value } }
    val live = rememberLiveProjectVideo(vm, wantsLive, liveClips, frame, backgroundColour, colourKeys, colourEnabled,
        playlistProxyVersion, factory, position = { seek ?: dragging?.toLong() ?: shown }, onFailure = { liveFailed = true })
    val liveNow by rememberUpdatedState(live)
    // The same window the preloader can open. Buffering still counts as playback for the camera's idle timer.
    val pictureRemaining by remember(totalMs) { derivedStateOf { shown < totalMs } }
    val cameraOverlay by remember(overlayAudio) { derivedStateOf {
        overlayAudio.clips.any {
            it.volume > 0 && it.source.uri in overlayAudio.cameras && it.endMs > shown && it.startMs <= shown + 2_000L
        }
    } }
    val needsCamera = playing && (cameraOverlay || pictureRemaining && (current until minOf(items.size, current + 5)).any { index ->
        val piece = items[index]
        (!piece.offline && !piece.file.isOnPhone && !piece.coloured) ||
            live != null && piece.clip.compositingLayers().any { style ->
                style.visibleLayers().any { vm.previewFile(it.file)?.isOnPhone == false }
            }
    })
    DisposableEffect(vm, needsCamera) {
        if (needsCamera) vm.setProjectCameraPlayback(true)
        onDispose { if (needsCamera) vm.setProjectCameraPlayback(false) }
    }
    val musicPlayer = rememberProjectMusicPlayer(audioClips, overlayAudio, shownTotal, beats, musicVolume, videoVolume, clickVolume,
        vm::openProjectMixAudio)
    val originalSoundIsSilent = remember(items) {
        items.all { it.clip.role == ProjectClip.Role.STILL || it.clip.sourceSoundGain <= 0.0 }
    }
    var audioBuffering by remember(musicPlayer) { mutableStateOf(false) }
    var audioFailed by remember(musicPlayer) { mutableStateOf(false) }
    // The mix already clocks this composition. Don't open every file a second time for a silent transport.
    val skipPictureTransport = live != null && musicPlayer != null && originalSoundIsSilent && !audioFailed
    val skipPictureTransportNow by rememberUpdatedState(skipPictureTransport)
    SideEffect {
        val hasLiveVideo = live != null
        val tracks = player.trackSelectionParameters
        if ((C.TRACK_TYPE_VIDEO in tracks.disabledTrackTypes) != hasLiveVideo) {
            player.trackSelectionParameters = tracks.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, hasLiveVideo).build()
        }
        if (compositionOwnsVideo.getAndSet(hasLiveVideo) != hasLiveVideo) preload.invalidate()
    }
    val recordingGain = voiceover.playbackGain
    SideEffect {
        voiceover.playingPosition = {
            if (!playing || dragging != null) null
            else if (musicPlayer != null && musicPlayer.playerError == null) {
                musicPlayer.currentPosition.takeIf { musicPlayer.isPlaying }
            } else player.currentPosition.takeIf { player.isPlaying }?.let { position ->
                clockAt(lengthsOf(inPlayer.map { it.clip }), player.currentMediaItemIndex, position)
            }
        }
    }
    DisposableEffect(voiceover, player) {
        onDispose {
            voiceover.finish()
            voiceover.playingPosition = { null }
            voiceover.startPlayback = {}
        }
    }

    fun setVideoSpeed(speed: Float) {
        if (player.playbackParameters.speed != speed) player.setPlaybackSpeed(speed)
    }

    fun clipAudioAudible(): Boolean = voiceover.playbackGain > 0f && videoVolumeNow > 0.0 &&
        (inPlayer.getOrNull(player.currentMediaItemIndex)?.clip?.sourceSoundGain ?: 0.0) > 0.0 &&
        player.currentTracks.isTypeSelected(C.TRACK_TYPE_AUDIO)

    fun applyVideoGain(source: ProjectClip? = inPlayer.getOrNull(player.currentMediaItemIndex)?.clip) {
        val level = if (source?.file == ProjectBranding.ENDING) 1.0 else videoVolumeNow
        player.volume = (level * (source?.sourceSoundGain ?: 1.0)).toFloat().coerceIn(0f, 1f) *
            voiceover.playbackGain
    }

    fun setPlaying(enabled: Boolean) {
        if (enabled && !playing) {
            playStartedAt = shown
            replayFrom = shown
        }
        playing = enabled
        if (enabled) {
            musicPlayer?.volume = voiceover.playbackGain
            applyVideoGain()
        }
        if (enabled && musicPlayer?.playerError != null) musicPlayer.prepare()
        musicPlayer?.playWhenReady = enabled && dragging == null
        player.playWhenReady = !skipPictureTransportNow && enabled && dragging == null &&
            (musicPlayer == null || musicPlayer.isPlaying || musicPlayer.playerError != null)
        if (!enabled) {
            liveNow?.player?.pause()
            voiceover.finish()
            videoSync.reset()
            setVideoSpeed(1f)
            val at = SystemClock.elapsedRealtime()
            heard.told(heard.now(at), at, false)
        }
        onClockNow(shown, enabled)
    }

    fun seekMusic(projectMs: Long) {
        val audio = musicPlayer ?: return
        heard.discontinuity()
        if (audio.currentPosition != projectMs || audio.playbackState == Player.STATE_ENDED) audio.seekTo(projectMs)
        audio.playWhenReady = playing && dragging == null
    }

    fun seekProject(projectMs: Long, keepRecordingRequest: Boolean = false) {
        if (!keepRecordingRequest) voiceover.finish()
        videoSync.reset()
        setVideoSpeed(1f)
        val lengths = lengthsOf(inPlayer.map { it.clip })
        val target = projectMs.coerceIn(0L, shownTotal)
        if (!skipPictureTransportNow && lengths.isNotEmpty()) {
            val (index, at) = seekPoint(lengths, target.coerceAtMost(lengths.sum()))
            player.seekTo(index, at)
            preloadAt(index)
        }
        seekMusic(target)
        liveNow?.seek(target)
        if (playing && liveNow?.hasFrame != true) playStartedAt = target
        shown = target
        onClockNow(target, playing && dragging == null)
    }
    SideEffect {
        voiceover.startPlayback = {
            if (!playing && shownTotal > 0 && shown >= shownTotal) seekProject(0L, keepRecordingRequest = true)
            setPlaying(true)
        }
    }
    LaunchedEffect(musicPlayer, recordingGain) { musicPlayer?.volume = recordingGain }

    LaunchedEffect(musicPlayer) {
        videoSync.reset()
        setVideoSpeed(1f)
        shown = shown.coerceAtMost(shownTotal)
        player.playWhenReady = playing && dragging == null && musicPlayer == null
        if (musicPlayer == null) heard.discontinuity() else seekMusic(shown)
    }

    DisposableEffect(player, musicPlayer) {
        val audio = musicPlayer
        val listener = object : Player.Listener {
            override fun onEvents(playerState: Player, events: Player.Events) {
                audioBuffering = playerState.playbackState == Player.STATE_BUFFERING
                audioFailed = playerState.playerError != null
                player.playWhenReady = !skipPictureTransportNow && playing && dragging == null && (playerState.isPlaying || audioFailed)
                if (audioFailed && clips.isEmpty() && playing) setPlaying(false)
            }

            override fun onPlayerError(error: PlaybackException) {
                vm.log("предпросмотр аудио: ${error.cause?.message ?: error.message}")
            }
        }
        if (audio != null) {
            audio.addListener(listener)
            audioBuffering = audio.playbackState == Player.STATE_BUFFERING
        }
        onDispose { audio?.removeListener(listener) }
    }

    DisposableEffect(player) {
        var joinAt = 0L
        var joinIndex = C.INDEX_UNSET
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                current = player.currentMediaItemIndex
                applyVideoGain()
                preloadAt(current)
                photo.shown = null
                joinAt = SystemClock.elapsedRealtime()
                joinIndex = current
                inPlayer.getOrNull(current)?.let { piece ->
                    val source = when {
                        piece.offline -> "сохранённый кадр"
                        piece.coloured -> "цветная копия"
                        !piece.file.isOnPhone -> "камера"
                        piece.playbackUri == piece.file.localUri -> "локальный оригинал"
                        else -> "обычная копия"
                    }
                    vm.log("предпросмотр: стык ${current + 1} из ${inPlayer.size}, ${piece.file.name} ${piece.clip.fromMs}–${piece.clip.toMs}, $source")
                }
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                if (clipAudioAudible()) setVideoSpeed(1f)
            }

            override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
                videoAspect = if (size.width > 0 && size.height > 0)
                    size.width * size.pixelWidthHeightRatio / size.height else null
            }

            // A picture the phone cannot read must not stop the film: the piece is passed over and the rest plays on.
            override fun onPlayerError(error: PlaybackException) {
                if (prewarmVideo && (error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                        error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED)) {
                    vm.log("предпросмотр: отключаю прогрев после ошибки декодера ${error.errorCodeName}")
                    prewarmVideo = false
                    return
                }
                val now = inPlayer.getOrNull(player.currentMediaItemIndex) ?: return
                if (!now.image && !now.offline) return
                photo.shown = null
                if (!player.hasNextMediaItem()) return
                player.seekToNextMediaItem()
                player.prepare()
            }
        }
        player.addListener(listener)
        // The decoder a join has to rebuild is the reason a playlist of tiny pieces can still hitch. The log names
        // it and its start-up time, so a stutter can be told apart from a slow read.
        val analytics = object : AnalyticsListener {
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) {
                vm.log("предпросмотр: видеодекодер $decoderName, запуск $initializationDurationMs мс")
            }

            override fun onRenderedFirstFrame(
                eventTime: AnalyticsListener.EventTime,
                surface: Any,
                renderTimeMs: Long,
            ) {
                if (joinAt > 0L && joinIndex == eventTime.windowIndex) {
                    vm.log("предпросмотр: первый кадр после стыка через ${(renderTimeMs - joinAt).coerceAtLeast(0L)} мс")
                    joinAt = 0L
                }
            }

            override fun onAudioUnderrun(
                eventTime: AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long,
            ) {
                vm.log("предпросмотр: нехватка звука $bufferSize байт, пусто $bufferSizeMs мс")
            }

            override fun onDroppedVideoFrames(
                eventTime: AnalyticsListener.EventTime,
                droppedFrames: Int,
                elapsedMs: Long,
            ) {
                if (droppedFrames > 0) vm.log("предпросмотр: пропущено кадров $droppedFrames за $elapsedMs мс")
            }
        }
        player.addAnalyticsListener(analytics)
        onDispose {
            player.removeAnalyticsListener(analytics)
            player.removeListener(listener)
            preload.release()
            player.release()
        }
    }
    // A card in the hand: the preview stands still (its own playing got in the way of carrying a piece about).
    LaunchedEffect(carrying, editorOpen) {
        if (carrying || editorOpen) setPlaying(false)
    }
    // The video's own sound: the project's slider always controls it, with or without a track. (Without music the
    // slider used to fall back to 1.0, so moving it changed the saved project and nothing that was heard.)
    LaunchedEffect(player, videoVolume, current, signature, recordingGain, items.getOrNull(current)?.clip?.sourceSoundGain) {
        applyVideoGain()
    }
    // The playlist follows the pieces: one item per piece, cut at its range. DefaultMediaSourceFactory honours the
    // clipping — a progressive source would play the whole file.
    LaunchedEffect(signature, player, skipPictureTransport) {
        videoSync.reset()
        setVideoSpeed(1f)
        if (skipPictureTransport) {
            player.playWhenReady = false
            player.clearMediaItems()
            if (loadedMedia.isNotEmpty()) preload.removeMediaItems(loadedMedia.toList())
            loadedMedia.clear()
            inPlayer.clear()
            inPlayer.addAll(items)
            inPlayerStarts.clear()
            inPlayerStarts.addAll(pieceStarts)
            return@LaunchedEffect
        }
        // A rebuild keeps the piece and the place in it: the piece is looked up in the list the player held (its index
        // meant that list), then found again in the new order — a move or an addition must not jump to another piece.
        val previous = inPlayer.getOrNull(player.currentMediaItemIndex)
        val was = previous?.clip?.let { it to player.currentPosition.coerceAtLeast(0L) }
            ?: resume
        // A piece out of reach plays as a picture held for its length: the clock and the order stay the project's own.
        val media = items.map { piece ->
            // The playlist signature keeps an old item from comparing equal to its replacement when a rebuild keeps
            // the same card (moving a card changes indices, adding one shifts them), so releasing the old is safe.
            val id = "piece-${signature.hashCode()}-${piece.at.index}"
            if (!piece.offline) mediaItem(piece, id)
            else MediaItem.Builder()
                .setMediaId(id)
                .setUri(vm.offlineStill(piece.file, piece.clip.fromMs))
                .setImageDurationMs(piece.clip.durationMs.coerceAtLeast(1L))
                .build()
        }
        // The preloader reads the neighbours into the same disk cache; the player then opens its own sources and
        // finds those bytes already cached. Keeping the two source sets apart means a playlist rebuild can never
        // release a source out from under the player.
        val oldMedia = loadedMedia.toList()
        loadedMedia.clear()
        noPreload.clear()
        items.forEachIndexed { index, piece ->
            if (piece.offline || piece.image) noPreload.add(index)
        }
        preload.addMediaItems(media, media.indices.toList())
        loadedMedia.addAll(media)
        // The player takes the preloaded sources themselves: setMediaItems(MediaItem) would build fresh sources
        // and throw away everything the preloader has read into the cache.
        val sources = media.map { item -> preload.getMediaSource(item) ?: factory.createMediaSource(item) }
        val at = was?.let { (clip, _) ->
            val sameCard = items.indexOfFirst { it.at.index == previous?.at?.index && it.clip == clip }
            if (sameCard >= 0) sameCard else items.indexOfFirst { it.clip == clip }
        } ?: -1
        val preserveClock = keepProjectTime || hasEffects || inPlayer.any { it.clip.overlayStack.isNotEmpty() }
        val absolute = if (preserveClock && items.isNotEmpty()) seekPoint(lengthsOf(items.map { it.clip }), seek ?: shown) else null
        val startAt = absolute?.first ?: at.coerceAtLeast(0)
        val position = absolute?.second ?: if (at >= 0) minOf(was!!.second, items[at].clip.durationMs) else 0L
        player.playWhenReady = false
        inPlayer.clear()
        inPlayer.addAll(items)
        inPlayerStarts.clear()
        inPlayerStarts.addAll(startsOf(items.map { it.clip }))
        applyVideoGain(items.getOrNull(startAt)?.clip)
        if (sources.isEmpty()) player.clearMediaItems() else player.setMediaSources(sources, startAt, position)
        if (oldMedia.isNotEmpty()) preload.removeMediaItems(oldMedia)
        preloadAt(startAt)
        player.prepare()
        player.playWhenReady = playing && dragging == null &&
            (musicPlayer == null || musicPlayer.isPlaying || musicPlayer.playerError != null)
    }
    LaunchedEffect(player, musicPlayer, shownTotal, totalMs) {
        while (true) {
            val now = inPlayer
            val index = player.currentMediaItemIndex
            val piece = now.getOrNull(index)
            val pictureAt = if (piece == null) player.currentPosition.coerceAtLeast(0L) else
                inPlayerStarts[index] + player.currentPosition.coerceIn(0L, piece.clip.durationMs)
            val at = SystemClock.elapsedRealtime()
            val musicAt = musicPlayer?.takeIf { it.playerError == null }?.currentPosition
            val musicRunning = musicAt != null && musicPlayer?.isPlaying == true
            voiceover.updateClock(musicAt ?: pictureAt, playing && if (musicAt != null) musicRunning else player.isPlaying)
            heard.told(musicAt, at, musicRunning)
            if (dragging == null && (playing || musicAt != null || now.isNotEmpty() && shown <= totalMs)) {
                shown = (musicAt ?: pictureAt).coerceIn(0L, shownTotal)
                val videoEnded = player.playbackState == Player.STATE_ENDED
                val finished = musicAt != null && (shown >= shownTotal || musicPlayer?.playbackState == Player.STATE_ENDED) ||
                    musicAt == null && videoEnded
                val repeatRange = rangeNow.takeIf { (reviewingRange || reviewLoop) && !voiceover.recording }
                val end = repeatRange?.let { it.last + 1 }
                if (playing && (finished || end != null && shown >= end)) {
                    if (reviewLoop && !voiceover.recording) seekProject(repeatRange?.first ?: 0L)
                    else {
                        setPlaying(false)
                        if (end != null && shown != end) seekProject(end)
                    }
                }
            }
            val syncAt = musicAt?.takeIf {
                liveNow == null && playing && dragging == null && musicRunning && player.isPlaying &&
                    now.isNotEmpty() && it < totalMs
            }
            liveNow?.follow(shown, playing && dragging == null && (musicRunning || musicAt == null && player.isPlaying))
            val correction = videoSync.update(pictureAt, syncAt, at, player.playbackParameters.speed, clipAudioAudible())
            setVideoSpeed(correction.speed)
            correction.seekToMs?.let { target ->
                val (jump, pos) = seekPoint(lengthsOf(now.map { it.clip }), target)
                player.seekTo(jump, pos)
                preloadAt(jump)
                vm.log("предпросмотр: видео догоняет музыку вперёд на ${target - pictureAt} мс после задержки")
            }
            val activeIndex = if (skipPictureTransportNow) {
                val found = inPlayerStarts.binarySearch(shown)
                if (found >= 0) found else -found - 2
            } else player.currentMediaItemIndex
            if (skipPictureTransportNow && activeIndex >= 0) current = activeIndex
            if (!skipPictureTransportNow) now.getOrNull(activeIndex)?.let {
                resume = it.clip to player.currentPosition.coerceAtLeast(0L)
            }
            // Told to the screen: its card is marked in the strip and the strip follows it.
            onPlayingNow(now.getOrNull(activeIndex)?.at?.index?.takeIf { shown <= totalMs })
            // And the project's own clock, for the timeline: the line it draws must move with the picture, so the loop
            // is quick while the film plays and slow while it stands.
            onClockNow(dragging?.toLong() ?: shown, playing && dragging == null)
            // The line and the slider need a moving clock, not a 20 Hz recomposition of the whole screen: at
            // 20 Hz the UI missed ~21 % of frame deadlines on the phone while the film was playing (gfxinfo).
            val end = rangeNow?.last?.plus(1)?.takeIf { reviewingRange || reviewLoop }
            val untilRangeEnd = (end ?: Long.MAX_VALUE) - shown
            delay(if (playing) (untilRangeEnd - 12L).coerceIn(12L, 100L) else 200L)
        }
    }
    // A card tapped: the preview jumps to that piece — video or photo alike — and plays on from it.
    LaunchedEffect(play, signature, editorOpen) {
        val at = inPlayer.indexOfFirst { it.at.index == play }
        if (at >= 0 && !editorOpen) {
            reviewingRange = false
            seekProject(clockAt(lengthsOf(inPlayer.map { it.clip }), at, 0L))
            setPlaying(true)
        }
        if (play != null) onPlayed()
    }
    // A jump asked from outside — a tap on the timeline — by the very arithmetic the slider uses, so a tap lands where
    // the strip's own seek would. The film does not start by itself: the tap moves the picture, it does not press play.
    LaunchedEffect(seek, signature) {
        val ms = seek ?: return@LaunchedEffect
        seekProject(ms)
        onSeekedNow()
    }
    val videoDragging = draftVideoFrame != null
    LaunchedEffect(videoDragging) {
        if (videoDragging && playing) setPlaying(false)
    }

    Column(Modifier.fillMaxWidth()) {
        if (shownTotal > 0L || captions.isNotEmpty() || captionDraft != null || voiceover.recording)
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val maxPreview = (LocalConfiguration.current.screenHeightDp * 0.40f).dp
        val (frameWidth, frameHeight) = frame.size()
        val aspect = frameWidth.toFloat() / frameHeight
        val heightLimit = if (captionDraft != null) (maxHeight - 52.dp).coerceAtLeast(0.dp) else maxPreview
        val height = minOf(maxWidth / aspect, maxPreview, heightLimit)
        val visiblePiece = inPlayer.getOrNull(current)
        val livePicture = live?.takeIf { shown < totalMs || shownTotal == totalMs }
        val piece = visiblePiece?.takeIf {
            (it.clip.file != Multicam.GAP_FILE || it.composited) && (audioEndMs <= totalMs || shown < totalMs)
        }
        val solid = piece?.clip?.file?.let(ProjectSolid::colour)
        val decoded = photo.shown.takeIf { piece?.image == true }
        val inputAspect = decoded?.let { it.width.toFloat() / it.height }
            ?: videoAspect.takeIf { piece?.image == false && !piece.offline }
            ?: piece?.file?.let { file ->
                val w = file.width ?: return@let null
                val h = file.height ?: return@let null
                if (w > 0 && h > 0) w.toFloat() / h else null
            } ?: aspect
        val sourceFraming = piece?.let { items.getOrNull(current)?.clip?.framing } ?: ClipFraming()
        val framing = framingDraft?.let { it.copy(crop = it.crop ?: sourceFraming.crop) } ?: sourceFraming
        val fit = if (piece?.composited == true || livePicture != null) FrameFit.FIT else framing.fit ?: frame.fit
        val placement = framing.placement(if (framingDraft != null) framing.crop?.aspect(inputAspect) ?: inputAspect else inputAspect, aspect, fit)
        val texture = frame.fit == FrameFit.FILL || clips.any { it.value.framing.fit == FrameFit.FILL } || framingDraft != null
        val moveNow by rememberUpdatedState(onReframe)
        val frameNow by rememberUpdatedState(framing)
        val placementNow by rememberUpdatedState(placement)
        val drag = if (framingDraft != null && fit == FrameFit.FILL) Modifier.pointerInput(Unit) {
            detectDragGestures { change, distance ->
                change.consume()
                val room = placementNow
                val active = frameNow
                val x = if (room.roomX == 0f) active.x else active.x + distance.x / (size.width * room.roomX)
                val y = if (room.roomY == 0f) active.y else active.y + distance.y / (size.height * room.roomY)
                moveNow(active.copy(x = x.coerceIn(-1f, 1f), y = y.coerceIn(-1f, 1f)))
            }
        } else Modifier
        val fill = fit == FrameFit.FILL
        val enlarged = if (fill) Modifier.graphicsLayer {
            // The texture fills its layout before we restore the source proportions. Round outwards by one pixel
            // on each edge so a fractional transform cannot expose the canvas at the crop boundary.
            scaleX = placement.width + 2f / size.width.coerceAtLeast(1f)
            scaleY = placement.height + 2f / size.height.coerceAtLeast(1f)
            translationX = size.width * placement.x
            translationY = size.height * placement.y
        } else Modifier
        Box(Modifier.size(height * aspect, height).clipToBounds().background(Color(backgroundColour)).then(drag)) {
            if (livePicture != null) {
                LiveCompositionSurface(livePicture, Modifier.fillMaxSize())
            } else key(colourEnabled, texture) {
                AndroidView(
                    factory = { ctx ->
                        val view = if (texture) LayoutInflater.from(ctx).inflate(R.layout.picker_video_preview, null) as PlayerView
                            else PlayerView(ctx)
                        view.apply { useController = false; setKeepContentOnPlayerReset(true) }
                    },
                    update = { view ->
                        if (view.player !== player) view.player = player
                        view.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_FILL else AspectRatioFrameLayout.RESIZE_MODE_FIT
                        view.setShutterBackgroundColor(backgroundColour)
                        view.setBackgroundColor(backgroundColour)
                    },
                    onRelease = { it.player = null },
                    modifier = Modifier.fillMaxSize().then(if (texture) enlarged else Modifier),
                )
            }
            val blank = piece == null && (visiblePiece?.clip?.file == Multicam.GAP_FILE || shown >= totalMs || items.isEmpty())
            if (livePicture == null && (blank || solid != null && piece?.composited != true)) {
                Box(Modifier.matchParentSize().background(Color(solid ?: backgroundColour)))
            } else if (livePicture == null && decoded != null) {
                val look = piece?.let { photoLooks[it.file.name] }
                if (look != null && !look.isPlain(false)) {
                    val bitmap = remember(decoded) {
                        if (decoded.config == Bitmap.Config.HARDWARE) decoded.copy(Bitmap.Config.ARGB_8888, false) else decoded
                    }
                    val steps = remember(bitmap, look) { PhotoSteps.forSaving(look, bitmap) }
                    key(steps) {
                        val warp = if (fill) Modifier.graphicsLayer {
                            val zoom = maxOf(placement.width, placement.height)
                            scaleX = zoom
                            scaleY = zoom
                            translationX = size.width * placement.x
                            translationY = size.height * placement.y
                        } else Modifier
                        StillFrame(bitmap, steps, 0L, 1f, androidx.compose.ui.geometry.Offset.Zero,
                            Modifier.fillMaxSize().then(warp), backgroundColour = backgroundColour)
                    }
                } else {
                    val bitmap = remember(decoded) { decoded.asImageBitmap() }
                    Image(bitmap, null, Modifier.fillMaxSize().then(enlarged),
                        contentScale = if (fill) ContentScale.FillBounds else ContentScale.Fit)
                }
            } else if (livePicture == null) {
                // Until it comes, the piece's own card picture stands in (it is already on the phone): a full photo
                // over the camera's Wi-Fi takes a moment.
                val now = piece?.takeIf { it.image || it.offline }
                val cached by produceState<ImageBitmap?>(null, now?.clip) {
                    value = now?.let {
                        if (it.image) vm.thumbnail(it.file)
                        else vm.timelineFrame(it.file, it.clip.fromMs, keep = true)
                    }
                }
                val stand = cached
                if (stand != null) Image(stand, null, Modifier.fillMaxSize().then(enlarged),
                    contentScale = if (fill) ContentScale.FillBounds else ContentScale.Fit)
            }
            val waitingForLive = playing && wantsLive && livePicture?.hasFrame != true
            val cursor = seek ?: dragging?.toLong() ?: if (waitingForLive) playStartedAt else shown
            val draftFrame = draftVideoFrame?.invoke(cursor)
            val stillFrame = if (draftFrame != null) draftFrame to 0L
            else if (framingDraft != null && framing.crop?.isFull == false && piece != null) {
                val offset = (cursor - pieceStarts.getOrElse(current) { cursor }).coerceIn(0L, (piece.clip.durationMs - 1).coerceAtLeast(0L))
                piece.clip.copy(framing = framing) to offset
            } else if (framingDraft == null && (!playing || dragging != null || wantsLive && livePicture?.hasFrame != true)) {
                val index = pieceStarts.indexOfLast { it <= cursor }
                val cursorPiece = items.getOrNull(index)
                val startingLive = wantsLive && livePicture?.hasFrame != true
                if (cursorPiece != null && (startingLive || cursorPiece.clip.hasCompositing) &&
                    (!cursorPiece.composited || livePicture != null) &&
                    (cursor < totalMs || shownTotal == totalMs)) {
                    val offset = (cursor - pieceStarts[index]).coerceIn(0L, (cursorPiece.clip.durationMs - 1).coerceAtLeast(0L))
                    cursorPiece.clip to offset
                } else null
            } else null
            if (stillFrame != null) {
                VideoCompositionStill(vm, stillFrame.first, stillFrame.second, frame, backgroundColour, Modifier.matchParentSize())
            }
            if (captions.isNotEmpty() || captionDraft != null) {
                CaptionPicture(captions, { shown }, captionDraft,
                    onMoveCaption.takeIf { !playing && framingDraft == null }, onMoveCaptionDraft, aspect, Modifier.matchParentSize())
            }
            // A piece out of reach says so over its frame: the camera is away, or this file is not on its card now.
            if (piece?.offline == true) {
                Text(
                    if (vm.conn == ConnState.Connected) tr("Файла нет на камере", "The file is not on the camera")
                    else tr("Камера не подключена — показан кадр", "Camera offline — showing a frame"),
                    Modifier.align(Alignment.TopCenter).padding(8.dp)
                        .background(Color(0xAA000000), RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    color = Color.White,
                    fontSize = 12.sp,
                )
            }
            if (voiceover.recording) VoiceoverMeter(voiceover, Modifier.align(Alignment.TopStart).padding(10.dp))
        }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                if (!playing) {
                    reviewingRange = false
                    val loopRange = workRange.takeIf { reviewLoop }
                    if (loopRange != null && shown !in loopRange) seekProject(loopRange.first)
                    else if (shownTotal > 0L && shown >= shownTotal) seekProject(0L)
                }
                setPlaying(!playing)
            }, enabled = framingDraft == null && (clips.isNotEmpty() || musicPlayer != null)) {
                Icon(
                    if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    if (playing) tr("Пауза", "Pause") else tr("Играть", "Play"),
                )
            }
            Slider(
                value = dragging ?: shown.toFloat(),
                onValueChange = {
                    if (dragging == null) {
                        musicPlayer?.playWhenReady = false
                        player.playWhenReady = false
                        heard.discontinuity()
                    }
                    dragging = it
                    val at = it.toLong()
                    onScrub(at)
                    onClockNow(at, false)
                },
                onValueChangeFinished = {
                    val position = dragging?.toLong()
                    dragging = null
                    position?.let {
                        seekProject(it)
                        setPlaying(playing)
                    }
                },
                valueRange = 0f..maxOf(shownTotal, 1L).toFloat(),
                enabled = framingDraft == null,
                modifier = Modifier.weight(1f),
            )
            Text(
                formatDuration(((dragging?.toLong() ?: shown) / 1000).toInt()) + " / " + formatDuration((shownTotal / 1000).toInt()),
                Modifier.padding(start = 8.dp),
                fontSize = 12.sp,
            )
        }
        if (framingDraft == null && (onOpenFraming != null || onOpenLayout != null || onMarkWork != null)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (onOpenFraming != null) IconButton(onOpenFraming, Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Crop, tr("Кадрирование", "Framing"), Modifier.size(19.dp))
                }
                if (onOpenLayout != null) IconButton(onOpenLayout, Modifier.size(36.dp)) {
                    Icon(Icons.Filled.ViewColumn, tr("Править раскладку", "Edit layout"), Modifier.size(19.dp))
                }
                if (onMarkWork != null) {
                    TextButton({ onMarkWork(shown, true) }, enabled = shownTotal > 0L, modifier = Modifier.height(36.dp)) {
                        Text(tr("Начало", "In"), color = if (workIn != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                    TextButton({ onMarkWork(shown, false) }, enabled = shownTotal > 0L, modifier = Modifier.height(36.dp)) {
                        Text(tr("Конец", "Out"), color = if (workOut != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                    IconButton({
                        reviewingRange = workRange != null
                        seekProject(workRange?.first ?: replayFrom.coerceIn(0L, (shownTotal - 1).coerceAtLeast(0L)))
                        setPlaying(true)
                    }, Modifier.size(36.dp), enabled = shownTotal > 0L && !voiceover.recording) {
                        Icon(Icons.Filled.Replay, tr("Играть сначала", "Play from start"), Modifier.size(19.dp))
                    }
                    IconButton({ reviewLoop = !reviewLoop }, Modifier.size(36.dp), enabled = shownTotal > 0L) {
                        Icon(Icons.Filled.Repeat, tr("Повтор", "Loop"), Modifier.size(19.dp),
                            tint = if (reviewLoop) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                    if (workIn != null || workOut != null) IconButton(onClearWork, Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Close, tr("Сбросить границы", "Clear work range"), Modifier.size(17.dp))
                    }
                }
            }
        }
        if (audioFailed || playing && audioBuffering) {
            Text(
                if (audioFailed) tr("Трек не читается", "The track could not be read")
                else tr("Загружаем звук…", "Buffering audio…"),
                Modifier.padding(horizontal = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = if (audioFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun VoiceoverMeter(voiceover: ProjectVoiceover, modifier: Modifier) {
    var level by remember { mutableStateOf(0f) }
    LaunchedEffect(voiceover) {
        while (true) {
            level = maxOf(voiceover.inputLevel(), level * 0.65f)
            delay(45L)
        }
    }
    Box(modifier.size(32.dp).background(Color(0xCC181818), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.Mic, tr("Микрофон", "Microphone"), Modifier.size(24.dp), tint = Color(0xFFFF5252))
        Icon(Icons.Filled.Mic, null, Modifier.size(24.dp).drawWithContent {
            clipRect(top = size.height * (1f - level)) { this@drawWithContent.drawContent() }
        }, tint = Color(0xFF53E483))
    }
}
