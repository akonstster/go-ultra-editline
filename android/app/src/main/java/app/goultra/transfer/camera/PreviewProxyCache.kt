package app.goultra.transfer.camera

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Effect
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Clock
import androidx.media3.datasource.DataSource
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExoPlayerAssetLoader
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/**
 * Low-resolution copies of the phone's own videos, used by the project preview instead of the originals. Decoding a
 * 4K frame costs the player about as much as six 540p frames: the copies trade disk space for a preview that keeps up
 * with the music. Camera files keep their own LRV; only phone videos taller/wider than [LONG_SIDE] are copied.
 *
 * A copy is keyed by its source (URI, size and date), so a replaced or re-edited file gets a new key and the old copy
 * is simply trimmed away. Writes go to `*.part` and are renamed on success: a killed process never leaves a truncated
 * file that the player could mistake for a ready copy. Sizes are trimmed least-recently-used first.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
class PreviewProxyCache(context: Context, private val log: (String) -> Unit = {}) {
    internal data class ColourRange(val look: String, val camera: String?, val fromMs: Long, val toMs: Long)

    internal data class ColourRender(
        val range: ColourRange,
        val input: String,
        val effects: List<Effect>,
        val cameraSource: DataSource.Factory? = null,
        val image: Boolean = false,
    )

    companion object {
        /** A source whose longer side is above this is worth a 540-line preview copy. */
        internal const val LONG_SIDE = 960
        private const val BITRATE = 2_500_000

        /** Frequent key frames: a piece starts at an arbitrary time inside the long copy, and a 1 s GOP made the
         * player decode up to a second of frames before the first one could be shown (97–105 ms at each join). */
        private const val GOP_SECONDS = 0.25f
        private const val KEY_VERSION = 3
        private const val PART = ".part.mp4"
        private const val READY = ".mp4"

        /** The target height preserves the source's orientation and limits its longest edge. */
        internal fun targetHeight(width: Int, height: Int): Int =
            ((height.toDouble() * LONG_SIDE / maxOf(width, height) / 2).roundToInt() * 2).coerceAtLeast(2)

        /** Whether a source of this size is worth copying; unknown dimensions are inspected before deciding. */
        internal fun needsProxy(width: Int?, height: Int?): Boolean {
            if (width == null || height == null || width <= 0 || height <= 0) return false
            return maxOf(width, height) > LONG_SIDE
        }

        /** A stable name for a source; a different size or recording time means different bytes. */
        internal fun keyFor(uri: String, size: Long?, createdMs: Long?): String {
            val input = "$KEY_VERSION|$uri|${size ?: -1L}|${createdMs ?: -1L}"
            return MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }
    }

    private val app: Context = context.applicationContext
    private val dir = File(app.cacheDir, "preview-proxy")
    private val lock = Any()

    init {
        dir.mkdirs()
        // No encodes are active yet. An interrupted process can leave unfinished copies behind.
        dir.listFiles { file -> file.isFile && file.name.endsWith(PART) }.orEmpty().forEach { it.delete() }
    }

    /** A ready copy for [file], or null while it has to be made. */
    fun proxyFor(file: CameraFile): File? {
        if (!eligible(file)) return null
        val ready = File(dir, keyFor(file) + READY)
        return ready.takeIf { it.isFile && it.length() > 0L }
    }

    /** Marks a copy as just used: the least recently used ones go first when the cache is full. */
    fun touch(file: CameraFile) {
        proxyFor(file)?.setLastModified(System.currentTimeMillis())
    }

    /**
     * Makes the copy for [file] if it is missing. Returns null for a file that needs none, or when the phone cannot
     * encode it (the original is still playable, so a failed copy is only a missed optimisation, never an error).
     */
    fun pickerSampleFor(file: CameraFile): File? =
        File(dir, keyFor(file) + ".picker" + READY).takeIf { file.isOnPhone && it.isFile && it.length() > 0L }

    internal fun colourProxyFor(file: CameraFile, range: ColourRange): File? =
        File(dir, colourKey(file, range) + READY).takeIf { it.isFile && it.length() > 0L }

    suspend fun ensure(file: CameraFile, sampleMs: Long? = null): File? = ensure(file, sampleMs, colour = null)

    internal suspend fun ensureColour(file: CameraFile, colour: ColourRender): File? = ensure(file, null, colour)

    private suspend fun ensure(file: CameraFile, sampleMs: Long?, colour: ColourRender?): File? {
        if (file.kind != MediaKind.VIDEO && colour?.image != true ||
            colour == null && (!file.isOnPhone || sampleMs == null && !eligible(file))) return null
        migrateIfNeeded()
        val existing = when {
            colour != null -> colourProxyFor(file, colour.range)
            sampleMs != null -> pickerSampleFor(file)
            else -> proxyFor(file)
        }
        existing?.let { it.setLastModified(System.currentTimeMillis()); return it }
        val uri = colour?.input ?: file.localUri ?: return null
        val (width, height) = (if (colour?.cameraSource == null) dimensions(uri) else null) ?: (file.width to file.height)
        if (colour == null && sampleMs == null && !needsProxy(width, height)) return null
        val key = when {
            colour != null -> colourKey(file, colour.range)
            sampleMs != null -> keyFor(file) + ".picker"
            else -> keyFor(file)
        }
        val out = File(dir, key + READY)
        val part = File(dir, key + "." + java.util.UUID.randomUUID() + PART)
        val targetHeight = targetHeight(width?.takeIf { it > 0 } ?: 960, height?.takeIf { it > 0 } ?: 540)
        val item = MediaItem.Builder().setUri(Uri.parse(uri))
        val until = colour?.range?.toMs ?: sampleMs
        val imageMs = colour?.takeIf { it.image }?.range?.let { it.toMs - it.fromMs }
        if (imageMs != null) item.setImageDurationMs(imageMs)
        else if (until != null) item.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(colour?.range?.fromMs ?: 0L).setEndPositionMs(until).build())
        val edited = EditedMediaItem.Builder(item.build()).apply {
            if (imageMs != null) setDurationUs(imageMs * 1_000L).setFrameRate(30)
        }
            .setEffects(
                Effects(
                    emptyList(),
                    listOf(
                        Presentation.createForHeight(targetHeight),
                    ) + colour?.effects.orEmpty(),
                ),
            )
            .build()
        val composition = Composition.Builder(
            EditedMediaItemSequence.Builder(listOf(edited)).build(),
        ).build()
        val done = CompletableDeferred<Unit>()
        val encoder = DefaultEncoderFactory.Builder(app)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(BITRATE)
                    .setiFrameIntervalSeconds(GOP_SECONDS)
                    .build(),
            )
            .setEnableFallback(true)
            .build()
        val transformer = Transformer.Builder(app)
            .apply {
                colour?.cameraSource?.let { source ->
                    setAssetLoaderFactory(ExoPlayerAssetLoader.Factory(app, DefaultDecoderFactory.Builder(app).build(),
                        Clock.DEFAULT, DefaultMediaSourceFactory(source)))
                }
            }
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoder)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: androidx.media3.transformer.ExportResult) {
                    done.complete(Unit)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: androidx.media3.transformer.ExportResult,
                    exportException: androidx.media3.transformer.ExportException,
                ) {
                    done.completeExceptionally(exportException)
                }
            })
            .build()
        try {
            withContext(Dispatchers.Main.immediate) { transformer.start(composition, part.absolutePath) }
            done.await()
            coroutineContext.ensureActive()
            if (!part.isFile || part.length() <= 0L) return null
            synchronized(lock) {
                out.delete()
                if (!part.renameTo(out)) {
                    part.copyTo(out, overwrite = true)
                    part.delete()
                }
            }
            return out.takeIf { it.isFile && it.length() > 0L }
                ?.also { log("превью-копия ${file.name}: ${it.length() / 1024} КБ, высота ${targetHeight}px" +
                    if (colour != null) ", цвет ${colour.range.fromMs}–${colour.range.toMs}" else "") }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            log("превью-копия ${file.name}: ${e.javaClass.simpleName}: ${e.message}")
            return null
        } finally {
            if (!done.isCompleted) {
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    runCatching { transformer.cancel() }
                }
            }
            part.delete()
        }
    }

    /** Frees space, least recently used first; [keep] is never deleted. */
    fun trim(maxBytes: Long, keep: File? = null) {
        synchronized(lock) {
            val ready = dir.listFiles { f -> f.isFile && f.name.endsWith(READY) && !f.name.endsWith(PART) }.orEmpty()
            var total = ready.sumOf { it.length() }
            if (total <= maxBytes) return
            for (f in ready.sortedBy { it.lastModified() }) {
                if (total <= maxBytes) break
                if (f == keep) continue
                val size = f.length()
                if (f.delete()) total -= size
            }
        }
    }

    /** Every byte of the cache: copies and unfinished ones. */
    fun bytes(): Long = synchronized(lock) {
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun clear() = synchronized(lock) {
        dir.deleteRecursively()
        dir.mkdirs()
    }

    /** A cache made with other encoder settings is not reused: old copies are dropped once, then the marker stays. */
    private suspend fun migrateIfNeeded() = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val marker = File(dir, "version")
            val stored = runCatching { marker.readText().trim() }.getOrNull()
            if (stored == KEY_VERSION.toString()) return@synchronized
            dir.listFiles().orEmpty().filter { it.name != "version" }.forEach { it.deleteRecursively() }
            runCatching { marker.writeText(KEY_VERSION.toString()) }
        }
    }

    private fun eligible(file: CameraFile): Boolean =
        file.isOnPhone && file.kind == MediaKind.VIDEO &&
            (file.width == null || file.height == null || needsProxy(file.width, file.height))

    private fun keyFor(file: CameraFile): String =
        keyFor(
            file.localUri ?: file.uri,
            file.size,
            file.created?.atZone(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
        )

    private fun colourKey(file: CameraFile, range: ColourRange): String = keyFor(
        "colour1|${keyFor(file)}|${range.camera.orEmpty()}|${range.look}", range.fromMs, range.toMs,
    )

    private suspend fun dimensions(uri: String): Pair<Int?, Int?>? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(app, Uri.parse(uri))
            fun key(name: Int) = retriever.extractMetadata(name)?.toIntOrNull()
            val width = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val height = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val rotation = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) ?: 0
            if (rotation % 180 == 0) width to height else height to width
        } catch (e: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
