package app.goultra.transfer.ui

import android.content.Context

import android.graphics.SurfaceTexture
import android.os.Build
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.ColorInfo
import androidx.media3.common.DebugViewProvider
import androidx.media3.common.VideoGraph
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.image.BitmapFactoryImageDecoder
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.effect.DefaultVideoFrameProcessor
import androidx.media3.effect.SingleInputVideoGraph
import androidx.media3.transformer.CompositionPlayer
import app.goultra.transfer.camera.ProjectClip
import app.goultra.transfer.camera.ProjectFrame
import app.goultra.transfer.camera.ClipFraming
import app.goultra.transfer.camera.Multicam
import app.goultra.transfer.camera.ProjectSolid
import app.goultra.transfer.camera.SplitBackground
import app.goultra.transfer.camera.VideoZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import java.util.concurrent.Executor

internal data class LiveBaseGeometry(val framing: ClipFraming, val zone: VideoZone?, val solid: Boolean, val gap: Boolean, val backdropOnly: Boolean)

internal fun liveBaseGeometry(clip: ProjectClip): LiveBaseGeometry {
    val split = clip.videoLayers?.takeIf { it.layout != null }
    val zone = split?.takeIf { it.splitFirstZone == null }
    return LiveBaseGeometry(zone?.baseFraming ?: clip.framing, zone?.zones()?.firstOrNull(),
        ProjectSolid.colour(clip.file) != null, clip.file == Multicam.GAP_FILE,
        split?.splitFirstZone != null && split.splitBackground == SplitBackground.PROJECT)
}

/** Ranges cut only to change a top layer still share one base decoder. */
internal fun liveBaseClips(clips: List<ProjectClip>): List<ProjectClip> {
    val output = mutableListOf<ProjectClip>()
    for (clip in clips) {
        val last = output.lastOrNull()
        if (last != null && last.videoLayers?.hasPanelMotion != true && clip.videoLayers?.hasPanelMotion != true &&
            last.file == clip.file && last.role == clip.role && liveBaseGeometry(last) == liveBaseGeometry(clip)) {
            if (clip.role == ProjectClip.Role.STILL) {
                output[output.lastIndex] = last.copy(toMs = last.toMs + clip.durationMs)
                continue
            }
            if (last.toMs == clip.fromMs) {
                output[output.lastIndex] = last.copy(toMs = clip.toMs)
                continue
            }
        }
        output.add(clip)
    }
    return output
}

@OptIn(UnstableApi::class)
private object HuaweiPreviewVideoGraph : VideoGraph.Factory {
    override fun create(
        context: Context,
        outputColorInfo: ColorInfo,
        debugViewProvider: DebugViewProvider,
        listener: VideoGraph.Listener,
        listenerExecutor: Executor,
        initialTimestampOffsetUs: Long,
        renderFramesAutomatically: Boolean,
    ): VideoGraph = object : SingleInputVideoGraph(
        context, DefaultVideoFrameProcessor.Factory.Builder().build(), outputColorInfo, listener,
        debugViewProvider, listenerExecutor, renderFramesAutomatically,
    ) {
        // On Huawei's OMX decoder, up to four registered frames disappeared during a cut.
        // Make the renderer wait for the pending SurfaceTexture frame before accepting another.
        override fun registerInputFrame(inputIndex: Int): Boolean =
            getPendingInputFrameCount(inputIndex) == 0 && super.registerInputFrame(inputIndex)
    }

    override fun supportsMultipleInputs(): Boolean = false
}

/** A seek flushes the decoder. Only retry after playback has visibly recovered. */
internal class LiveVideoResync {
    private var healthySince: Long? = null
    private var lastSeek: Long? = null

    fun reset(now: Long) {
        healthySince = null
        lastSeek = now
    }

    fun shouldSeek(now: Long, lagMs: Long, displaying: Boolean): Boolean {
        if (!displaying || lagMs < 650L) {
            healthySince = null
            return false
        }
        val since = healthySince ?: now.also { healthySince = it }
        return now - since >= 1_500L && lastSeek?.let { now - it >= 8_000L } != false
    }
}

internal enum class LiveStallAction { NONE, SEEK, FALL_BACK }

/** Covers the case where the audio clock advances but the video queue stops completely. */
internal class LiveVideoStallGuard {
    private var runningSince: Long? = null
    private var attemptedAt: Long? = null
    private var failed = false

    fun reset() {
        runningSince = null
        attemptedAt = null
        failed = false
    }

    fun check(now: Long, playing: Boolean, lastFrameAt: Long, lagMs: Long): LiveStallAction {
        if (!playing) { reset(); return LiveStallAction.NONE }
        if (failed) return LiveStallAction.NONE
        val started = runningSince ?: now.also { runningSince = it }
        val attempt = attemptedAt
        val silenceFrom = maxOf(started, lastFrameAt, attempt ?: started)
        if (lagMs < 900L || now - silenceFrom < 1_500L) return LiveStallAction.NONE
        if (attempt == null) {
            attemptedAt = now
            return LiveStallAction.SEEK
        }
        failed = true
        return LiveStallAction.FALL_BACK
    }
}

/** The composition displays video. Project playback, audio and the metronome keep their existing clocks. */
@OptIn(UnstableApi::class, ExperimentalApi::class)
internal class ProjectLiveVideo(val player: CompositionPlayer, private val lengthMs: Long,
                                private val surfaceFailed: (Exception) -> Unit, private val log: (String) -> Unit,
                                private val stalled: () -> Unit) {
    var hasFrame by mutableStateOf(false)
    private val resync = LiveVideoResync()
    private val stallGuard = LiveVideoStallGuard()
    private var released = false
    private var output: Surface? = null
    private var sampleStart = 0L
    private var previousTick = 0L
    private var frames = 0
    private var bufferingMs = 0L
    private var previousBuffering = false
    private var syncSeeks = 0
    private var lastTextureTimestamp = 0L
    private var lastFrameAt = 0L
    private var longestFrameGap = 0L

    fun seek(atMs: Long) {
        stallGuard.reset()
        seekVideo(atMs)
    }

    private fun seekVideo(atMs: Long) {
        resync.reset(SystemClock.elapsedRealtime())
        player.seekTo(atMs.coerceIn(0L, (lengthMs - 1L).coerceAtLeast(0L)))
    }

    fun follow(atMs: Long, running: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val difference = atMs - player.currentPosition
        val play = running && atMs < lengthMs
        samplePlayback(now, play, atMs, difference)
        when (stallGuard.check(now, play, lastFrameAt, difference)) {
            LiveStallAction.SEEK -> {
                log("живой предпросмотр: кадры не поступают, восстанавливаю видео на ${atMs} мс")
                seekVideo(atMs)
                return
            }
            LiveStallAction.FALL_BACK -> {
                log("живой предпросмотр: повторная остановка кадров, переключаю на обычный предпросмотр")
                stalled()
                return
            }
            LiveStallAction.NONE -> Unit
        }
        val displaying = play && player.isPlaying && lastFrameAt > 0L && now - lastFrameAt < 200L
        if (resync.shouldSeek(now, difference, displaying)) {
            syncSeeks++
            seekVideo(atMs)
        }
        if (player.playWhenReady != play) player.playWhenReady = play
    }

    fun onTextureFrame(timestamp: Long) {
        if (timestamp == lastTextureTimestamp) return
        lastTextureTimestamp = timestamp
        val now = SystemClock.elapsedRealtime()
        if (sampleStart != 0L) {
            frames++
            val gap = now - maxOf(lastFrameAt, sampleStart)
            longestFrameGap = maxOf(longestFrameGap, gap)
            if (gap > 150L) log("живой предпросмотр: экран стоял $gap мс, позиция плеера ${player.currentPosition} мс")
        }
        lastFrameAt = now
    }

    private fun samplePlayback(now: Long, playing: Boolean, atMs: Long, lagMs: Long) {
        if (!playing) { sampleStart = 0L; return }
        val buffering = player.playbackState == Player.STATE_BUFFERING
        if (sampleStart == 0L) {
            sampleStart = now
            previousTick = now
            previousBuffering = buffering
            bufferingMs = 0L
            frames = 0
            syncSeeks = 0
            longestFrameGap = 0L
            return
        }
        if (previousBuffering) bufferingMs += now - previousTick
        previousTick = now
        previousBuffering = buffering
        val elapsed = now - sampleStart
        if (elapsed < 5_000L) return
        val gap = maxOf(longestFrameGap, now - maxOf(lastFrameAt, sampleStart))
        log("живой предпросмотр: позиция $atMs мс, $frames кадров за $elapsed мс, пауза кадров до $gap мс, " +
            "буфер $bufferingMs мс, отставание $lagMs мс, догоняющих переходов $syncSeeks, " +
            "склеек без переоткрытия слоёв ${layers?.adopted?.get() ?: 0}")
        sampleStart = 0L
    }

    fun setOutput(surface: Surface, width: Int, height: Int) {
        if (released || !surface.isValid || width <= 0 || height <= 0) return
        try {
            if (output !== surface) {
                output?.let(::clearOutput)
                hasFrame = false
            }
            output = surface
            player.setVideoSurface(surface, Size(width, height))
        } catch (error: Exception) {
            surfaceFailed(error)
        }
    }

    fun clearOutput(surface: Surface) {
        if (output !== surface) return
        output = null
        hasFrame = false
        if (released) return
        try {
            player.clearVideoSurface(surface)
        } catch (error: Exception) {
            surfaceFailed(error)
        }
    }

    /** The composition-wide layer pass whose upper decoders survive shader chain rebuilds at cuts. */
    var layers: LiveCompositionLayers? = null

    fun release() {
        released = true
        output = null
        try { player.release() } finally { layers?.dispose() }
    }
}

/** CompositionPlayer accepts an explicit Surface, while TextureView keeps captions above the video. */
@Composable
internal fun LiveCompositionSurface(video: ProjectLiveVideo, modifier: Modifier) {
    key(video) {
        AndroidView(factory = { context ->
            TextureView(context).also { view ->
                view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private var output: Surface? = null

                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        val surface = Surface(texture)
                        output = surface
                        video.setOutput(surface, width, height)
                    }

                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
                        output?.let { video.setOutput(it, width, height) }
                    }

                    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                        output?.let {
                            video.clearOutput(it)
                            it.release()
                        }
                        output = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = video.onTextureFrame(texture.timestamp)
                }
            }
        }, modifier = modifier)
    }
}

@Composable
@OptIn(UnstableApi::class, ExperimentalApi::class)
internal fun rememberLiveProjectVideo(
    vm: CameraController,
    enabled: Boolean,
    clips: List<ProjectClip>,
    frame: ProjectFrame,
    background: Int,
    looks: Map<String, String>,
    colourEnabled: Boolean,
    proxyVersion: Int,
    sourceFactory: MediaSource.Factory,
    position: () -> Long,
    onFailure: () -> Unit,
): ProjectLiveVideo? {
    val context = LocalContext.current
    val currentPosition by rememberUpdatedState(position)
    val failed by rememberUpdatedState(onFailure)
    var active by remember { mutableStateOf<ProjectLiveVideo?>(null) }
    // DIAGNOSTIC: Huawei hides app warnings from logcat; Media3 explains its stalls only there.
    remember {
        androidx.media3.common.util.Log.setLogger(object : androidx.media3.common.util.Log.Logger {
            val base = androidx.media3.common.util.Log.Logger.DEFAULT
            override fun d(tag: String, message: String, throwable: Throwable?) = base.d(tag, message, throwable)
            override fun i(tag: String, message: String, throwable: Throwable?) = base.i(tag, message, throwable)
            override fun w(tag: String, message: String, throwable: Throwable?) {
                base.w(tag, message, throwable); vm.log("media3 $tag: $message")
            }
            override fun e(tag: String, message: String, throwable: Throwable?) {
                base.e(tag, message, throwable); vm.log("media3 $tag: $message ${throwable?.message.orEmpty()}")
            }
        })
    }
    LaunchedEffect(enabled, clips, frame, background, looks, colourEnabled, proxyVersion, sourceFactory) {
        if (!enabled) return@LaunchedEffect
        var engine: CompositionPlayer? = null
        var session: ProjectLiveVideo? = null
        try {
            val composition = vm.liveProjectComposition(clips, frame, background, colourEnabled)
            val duration = clips.sumOf { it.durationMs }
            val live = CompositionPlayer.Builder(context)
                .setMediaSourceFactory(sourceFactory)
                .setImageDecoderFactory(BitmapFactoryImageDecoder.Factory(context).setMaxOutputSize(1280))
                .setLoadControl(DefaultLoadControl.Builder()
                    .setBufferDurationsMsForLocalPlayback(2_000, 6_000, 150, 300).build())
                .experimentalSetLateThresholdToDropInputUs(50_000L)
                .apply {
                    if (Build.MANUFACTURER.equals("Huawei", ignoreCase = true)) {
                        setVideoGraphFactory(HuaweiPreviewVideoGraph)
                    }
                }
                .build().also { engine = it }
            val video = ProjectLiveVideo(live, duration, surfaceFailed = { error ->
                vm.log("живой предпросмотр: подключение экрана — ${error.message}")
                failed()
            }, log = vm::log, stalled = { failed() }).also { session = it }
            video.layers = composition.effects.videoEffects.firstOrNull() as? LiveCompositionLayers
            live.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() { video.hasFrame = true }
                override fun onPlayerError(error: PlaybackException) {
                    vm.log("живой предпросмотр: ${error.errorCodeName}, ${error.cause?.message ?: error.message}")
                    failed()
                }
            })
            live.setComposition(composition, currentPosition().coerceIn(0L, (duration - 1L).coerceAtLeast(0L)))
            live.prepare()
            active = video
            vm.log("живой предпросмотр: CompositionPlayer, ${clips.size} отрезков")
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            vm.log("живой предпросмотр не запущен: ${e.message}")
            failed()
        } finally {
            if (active === session) active = null
            runCatching { session?.release() ?: engine?.release() }.onFailure { error ->
                vm.log("живой предпросмотр: отключение плеера — ${error.message}")
            }
        }
    }
    return active.takeIf { enabled }
}
