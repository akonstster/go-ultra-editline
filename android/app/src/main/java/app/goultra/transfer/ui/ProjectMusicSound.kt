package app.goultra.transfer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.wav.WavExtractor
import app.goultra.transfer.camera.ProjectAudioClip
import app.goultra.transfer.camera.CameraFile
import app.goultra.transfer.camera.ClipAudio
import app.goultra.transfer.camera.ProjectAudioDataSource
import app.goultra.transfer.camera.ProjectSound
import app.goultra.transfer.camera.audioRenderClips
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference

internal data class VideoOverlayAudioSources(
    val clips: List<ProjectAudioClip> = emptyList(),
    val cameras: Map<String, CameraFile> = emptyMap(),
)

private data class PreviewMix(val clipLevels: Map<String, Double>, val beatMix: BeatMix,
                              val masterLevels: Pair<Float, Float>)

/** One continuous audio source for the preview. Transport commands are owned by ProjectPreview. */
@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun rememberProjectMusicPlayer(
    clips: List<ProjectAudioClip>, overlays: VideoOverlayAudioSources, lengthMs: Long, grid: List<Long>,
    volume: Double, videoVolume: Double, clickVolume: Double, open: (String, CameraFile?) -> ClipAudio.PcmSource?,
): ExoPlayer? {
    if (clips.isEmpty() && overlays.clips.none { it.volume > 0.0 } || lengthMs <= 0L) return null
    val context = LocalContext.current
    val layout = remember(clips) { audioRenderClips(clips).map { it.copy(gain = 1.0) } }
    val overlayLayout = remember(overlays.clips) { overlays.clips.map { it.copy(volume = 1.0) } }
    val beats = if (AppPrefs.metronome) grid else emptyList()
    val mix = remember(clips, overlays.clips, beats, volume, videoVolume, clickVolume) {
        PreviewMix((clips + overlays.clips).associate { it.id to it.volume },
            BeatMix(beats, 1f, clickVolume.toFloat().coerceIn(0f, 1f)),
            volume.toFloat().coerceIn(0f, 1f) to videoVolume.toFloat().coerceIn(0f, 1f))
    }
    val liveMix = remember(context, layout, overlayLayout, overlays.cameras, lengthMs) { AtomicReference(mix) }
    SideEffect { liveMix.set(mix) }
    val player = remember(context, layout, overlayLayout, overlays.cameras, lengthMs) {
        // A seek positions the WAV reader in project frames. Mix the click there, before the extractor can
        // retimestamp its buffers at the seek point. Both the music and the click then travel as the same PCM.
        val click = beatClick(ProjectSound.RATE)
        val mixPreview: (ByteBuffer, Long) -> Unit = { buffer, frame ->
            mixBeatBuffer(buffer, frame, ProjectSound.RATE, ProjectSound.CHANNELS, false, click, liveMix.get().beatMix)
        }
        val source = ProgressiveMediaSource.Factory(
            DataSource.Factory {
                ProjectAudioDataSource(clips, lengthMs, mixPreview, overlays.clips,
                    { uri -> open(uri, overlays.cameras[uri]) }, { liveMix.get().masterLevels }) { liveMix.get().clipLevels }
            },
            ExtractorsFactory { arrayOf(WavExtractor()) },
        ).setContinueLoadingCheckIntervalBytes(96_000)
            .createMediaSource(MediaItem.fromUri("project-audio:///mix.wav"))
        // Keep a short queue so already mixed samples can play out before a level change is heard.
        val load = DefaultLoadControl.Builder().setBufferDurationsMs(1_000, 1_500, 250, 750).build()
        ExoPlayer.Builder(context).setLoadControl(load).build().apply {
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .build()
            setMediaSource(source)
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    return player
}
