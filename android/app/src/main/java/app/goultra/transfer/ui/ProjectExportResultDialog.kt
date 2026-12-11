package app.goultra.transfer.ui

import android.content.ClipData
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ProjectExportResult(val name: String, val uri: Uri)

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun ProjectExportResultDialog(result: ProjectExportResult, inBackground: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    var previewFailed by remember(result.uri) { mutableStateOf(false) }
    val player = remember(result.uri) {
        ExoPlayer.Builder(context).build().apply {
            addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) { previewFailed = true }
            })
            setMediaItem(MediaItem.fromUri(result.uri))
            prepare()
        }
    }
    KeepScreenAwake(player)
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, inBackground) { if (inBackground) player.pause() }
    val details by produceState<List<String>>(emptyList(), result.uri) {
        value = withContext(Dispatchers.IO) {
            val video = runCatching {
                MediaMetadataRetriever().use { reader ->
                    reader.setDataSource(context, result.uri)
                    val width = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                    val height = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                    val rotation = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    val seconds = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.div(1000)
                    buildList {
                        if (seconds != null) add(formatDuration(seconds.toInt()))
                        if (width != null && height != null) add(if (rotation % 180 == 0) "$width × $height" else "$height × $width")
                    }
                }
            }.getOrDefault(emptyList())
            val bytes = runCatching {
                context.contentResolver.query(result.uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
                    if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
                }
            }.getOrNull()
            video + listOfNotNull(bytes?.let(::formatSize))
        }
    }
    val openLabel = tr("Открыть в другом приложении", "Open in another app")
    val shareLabel = tr("Поделиться", "Share")
    fun launchChooser(intent: Intent, title: String) {
        player.pause()
        intent.clipData = ClipData.newRawUri(result.name, result.uri)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, title))
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("Экспорт завершён", "Export complete")) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(result.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
                if (previewFailed) Text(tr("Предпросмотр недоступен", "Preview unavailable"))
                else AndroidView(
                    factory = { PlayerView(it).apply {
                        setShowNextButton(false)
                        setShowPreviousButton(false)
                        controllerShowTimeoutMs = 0
                    } },
                    update = { it.player = player; it.showController() },
                    onRelease = { it.player = null },
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                )
                TextButton({
                    launchChooser(Intent(Intent.ACTION_VIEW).setDataAndType(result.uri, "video/mp4"), openLabel)
                }) { Text(openLabel) }
                TextButton({
                    launchChooser(Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, result.uri), shareLabel)
                }) { Text(shareLabel) }
            }
        },
        confirmButton = { TextButton(onClose) { Text(tr("Готово", "Done")) } },
    )
}
