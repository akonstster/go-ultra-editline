package app.goultra.transfer.ui

import android.app.Application
import android.os.PowerManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.goultra.transfer.CameraService
import app.goultra.transfer.R
import app.goultra.transfer.camera.ClipAudio
import app.goultra.transfer.camera.ProjectPcmCache
import app.goultra.transfer.camera.BeatGrid
import app.goultra.transfer.camera.AudioAccents
import app.goultra.transfer.camera.AudioAnalysisMode
import app.goultra.transfer.camera.Multicam
import app.goultra.transfer.camera.MulticamGroup
import app.goultra.transfer.camera.MulticamCutaway
import app.goultra.transfer.camera.CutawayMode
import app.goultra.transfer.camera.CameraPlan
import app.goultra.transfer.camera.CameraRole
import app.goultra.transfer.camera.MulticamSpan
import app.goultra.transfer.camera.MulticamTake
import app.goultra.transfer.camera.MulticamSync
import app.goultra.transfer.camera.CutawayScenes
import androidx.compose.ui.graphics.asAndroidBitmap
import app.goultra.transfer.camera.Look
import app.goultra.transfer.camera.FilmMath
import app.goultra.transfer.camera.ColorMath
import app.goultra.transfer.camera.CamSettings
import app.goultra.transfer.camera.CameraConf
import app.goultra.transfer.camera.CameraInfo
import app.goultra.transfer.camera.CameraFile
import app.goultra.transfer.camera.CameraHttpDataSource
import app.goultra.transfer.camera.Highlight
import app.goultra.transfer.camera.Highlights
import app.goultra.transfer.camera.ClipEnergy
import app.goultra.transfer.camera.ClipMaker
import app.goultra.transfer.camera.CubeLut
import app.goultra.transfer.camera.Montage
import app.goultra.transfer.camera.Dynamics
import app.goultra.transfer.camera.Scenario
import app.goultra.transfer.camera.KeyFrames
import app.goultra.transfer.camera.FrameReader
import app.goultra.transfer.camera.Mp4Index
import app.goultra.transfer.camera.LocalTrailer
import app.goultra.transfer.camera.RemoteFrames
import app.goultra.transfer.camera.CameraTcp
import app.goultra.transfer.camera.CameraSession
import app.goultra.transfer.camera.CaptureStatus
import app.goultra.transfer.camera.CardInfo
import app.goultra.transfer.camera.CardState
import app.goultra.transfer.camera.StorageEvent
import app.goultra.transfer.camera.PbWriter
import app.goultra.transfer.camera.Project
import app.goultra.transfer.camera.CaptionSpan
import app.goultra.transfer.camera.CaptionStyle
import app.goultra.transfer.camera.inCaptionScope
import app.goultra.transfer.camera.replacedByRecognition
import app.goultra.transfer.camera.repositionCaption
import app.goultra.transfer.camera.withAppearanceFrom
import app.goultra.transfer.camera.TextCueKind
import app.goultra.transfer.camera.LocalWhisper
import app.goultra.transfer.camera.WhisperTextCache
import app.goultra.transfer.camera.PositionedText
import app.goultra.transfer.camera.ProjectTextCue
import app.goultra.transfer.camera.captionSources
import app.goultra.transfer.camera.positionedText
import app.goultra.transfer.camera.ProjectClip
import app.goultra.transfer.camera.ProjectExport
import app.goultra.transfer.camera.ProjectFrame
import app.goultra.transfer.camera.SplitBackground
import app.goultra.transfer.camera.VideoLayers
import app.goultra.transfer.camera.ProjectVideoOverlay
import app.goultra.transfer.camera.VideoLayer
import app.goultra.transfer.camera.layoutAudioSpans
import app.goultra.transfer.camera.activeLayoutSections
import app.goultra.transfer.camera.replaceShotCrop
import app.goultra.transfer.camera.withVideoLayers
import app.goultra.transfer.camera.VideoZone
import app.goultra.transfer.camera.ClipFraming
import app.goultra.transfer.camera.ProjectPlacement
import app.goultra.transfer.camera.ProjectSolid
import app.goultra.transfer.camera.ProjectBranding
import app.goultra.transfer.camera.ProjectSound
import app.goultra.transfer.camera.Projects
import app.goultra.transfer.camera.clipsAdded
import app.goultra.transfer.camera.filesInProjectOrder
import app.goultra.transfer.camera.PreviewProxyCache
import app.goultra.transfer.camera.ProjectMusic
import app.goultra.transfer.camera.SourceCrop
import app.goultra.transfer.camera.cropFor
import app.goultra.transfer.camera.withTempoAnchors
import app.goultra.transfer.camera.ProjectAudioClip
import app.goultra.transfer.camera.AudioOverlap
import app.goultra.transfer.camera.AudioLane
import app.goultra.transfer.camera.audioRenderClips
import app.goultra.transfer.camera.TrackAudio
import app.goultra.transfer.camera.Proto
import app.goultra.transfer.camera.SettingCodes
import app.goultra.transfer.camera.Downloader
import app.goultra.transfer.camera.AlreadyInGalleryException
import app.goultra.transfer.camera.LiveDecoder
import app.goultra.transfer.camera.LiveCover
import app.goultra.transfer.camera.LivePhoto
import app.goultra.transfer.camera.MediaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.derivedStateOf
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime

sealed interface ConnState {
    data object Idle : ConnState
    data class Working(val step: Phrase) : ConnState
    data object Connected : ConnState
    /** BLE control only (recording works, no files / live view): after «разбудить и записать». */
    data object Remote : ConnState
    data class Failed(val message: Phrase) : ConnState
}

/**
 * The gallery's filter: by kind, favorites, files added from the phone, videos with a colour of their own, and what the
 * app saved (clips …_HL, copies with colour …_COLOR, without sound …_MUTE).
 */
enum class Filter { ALL, CAMERA, PHOTO, VIDEO, AUDIO, FAVORITE, ADDED, COLOURED, SAVED }

/**
 * Colour over a video while viewing: the I-Log LUT on / off and how much of it (0…1) — I-Log files only; exposure in
 * stops (−2…+2), saturation as a factor (0 grey … 1 as shot … 2), sharpness (0…1) and its radius (px) for any video;
 * the «Стиль» tab (FilmLook): how much of the film print (0…1), warmth (−1 cold … +1 warm), an even skin tone (0…1),
 * grain and halation (0…1), a film look preset ([Look] ordinal) and its strength.
 */
data class ColorLook(
    val lut: Boolean = true,
    val strength: Float = 1f,
    val exposure: Float = 0f,
    val saturation: Float = 1f,
    val sharpness: Float = 0f,
    val sharpRadius: Float = 1f,
    val film: Float = 0f,
    val warmth: Float = 0f,
    val skin: Float = 0f,
    val grain: Float = 0f,
    val halation: Float = 0f,
    val preset: Int = 0,
    val presetStrength: Float = 1f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
) {
    fun encode() = "$lut,$strength,$exposure,$saturation,$sharpness,$sharpRadius,$film,$warmth,$skin,$grain,$halation,$preset,$presetStrength,$highlights,$shadows"

    val hasLightAdjustments get() = exposure != 0f || saturation != 1f || highlights != 0f || shadows != 0f

    /** Anything for the «Стиль» shader (FilmLook) to do. */
    val hasStyle get() = film != 0f || warmth != 0f || skin != 0f || grain != 0f || halation != 0f || (preset != 0 && presetStrength > 0f)

    /** Nothing to change for a file in [iLog] or not. */
    fun isPlain(iLog: Boolean) = (!iLog || !lut || strength == 0f) && !hasLightAdjustments && sharpness == 0f &&
        film == 0f && warmth == 0f && skin == 0f && grain == 0f && halation == 0f && (preset == 0 || presetStrength == 0f)

    companion object {
        /**
         * Also the shorter forms saved by earlier versions (4, 6 and 11 values; in the 11 the skin value was a
         * protection strength — protection is always on now, so it is dropped).
         */
        fun decode(s: String): ColorLook? {
            val p = s.split(',')
            if (p.size !in setOf(4, 6, 11, 13, 15)) return null
            fun f(i: Int, default: Float) = p.getOrNull(i)?.toFloatOrNull() ?: default
            return ColorLook(
                p[0] == "true", f(1, 1f), f(2, 0f), f(3, 1f), f(4, 0f), f(5, 1f),
                f(6, 0f), f(7, 0f), if (p.size >= 13) f(8, 0f) else 0f, f(9, 0f), f(10, 0f),
                p.getOrNull(11)?.toIntOrNull() ?: 0, f(12, 1f),
                f(13, 0f).coerceIn(-1f, 1f), f(14, 0f).coerceIn(-1f, 1f),
            )
        }
    }
}

enum class Tab { FILES, CAMERA, PROJECTS }

data class DownloadProgress(
    val name: String,
    val index: Int,
    val count: Int,
    val done: Long,
    val total: Long,
    val bytesPerSec: Long,
)

/** The low-resolution preview copy being made: file [file] of [count] in the project's order. */
data class PreviewCacheTask(val file: Int, val count: Int)

/**
 * App-wide camera state: lives as long as the process (kept alive by [CameraService] while connected),
 * so downloads continue when the screen is off or the app is in the background.
 */
class CameraController(private val app: Application) {
    companion object {
        private const val IDLE_VISIBLE_MS = 5 * 60_000L
        private const val BACKGROUND_GRACE_MS = 3 * 60_000L

        /** A photo put into a project: this long until the montage decides otherwise. */
        private const val STILL_MS = 3_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeMediaSaves by mutableStateOf(0)
    internal val savingMedia: Boolean get() = activeMediaSaves > 0

    private fun launchMediaSave(save: suspend CoroutineScope.() -> Unit): Job = scope.launch {
        val lock = app.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "goultra:media-save")
        activeMediaSaves++
        try {
            lock.acquire()
            save()
        } finally {
            if (lock.isHeld) lock.release()
            activeMediaSaves--
        }
    }
    private val prefs = app.getSharedPreferences("camera", 0)

    var editorOnly by mutableStateOf(prefs.getBoolean("no_camera", false))
        private set

    var onboarded by mutableStateOf(prefs.getBoolean("onboarded", false))
        private set
    var setup by mutableStateOf<ConnState>(ConnState.Idle)
        private set
    var conn by mutableStateOf<ConnState>(ConnState.Idle)
        private set

    var files by mutableStateOf<List<CameraFile>>(emptyList())
        private set
    var filter by mutableStateOf(Filter.ALL)
    var fileProjectId by mutableStateOf<String?>(null)
        private set
    internal val fileProject: Project? get() = projects.firstOrNull { it.id == fileProjectId }

    /** Files marked with the heart, by name (the camera's file and its phone copy share it); kept on the phone. */
    var favorites by mutableStateOf(prefs.getStringSet("favorites", emptySet())!!.toSet())
        private set

    // ---------- colour: I-Log videos get Insta360's LUT (shown in the viewer; the file stays as shot) ----------

    private var ilogLut: CubeLut? = null

    /** Insta360's «GO Ultra I-Log to Rec.709» table (app assets), read once. */
    private val lutLock = kotlinx.coroutines.sync.Mutex()

    /** Parsed once: pages opening together wait for the same one (not a parse each). */
    suspend fun lut(): CubeLut? = ilogLut ?: lutLock.withLock {
        ilogLut ?: withContext(Dispatchers.IO) {
            runCatching { app.assets.open("luts/GO_Ultra_I-Log_To_Rec.709_V1.0.cube").use { it.readBytes().decodeToString() } }
                .mapCatching(CubeLut::parse)
                .onFailure { log("LUT: ${it.message}") }
                .getOrNull()
        }?.also { ilogLut = it }
    }

    private val iLogCache = mutableMapOf<String, Boolean>()

    /**
     * Shot in I-Log? The camera's file list says so (metadata 212.8); a file listed from the phone has it in its own
     * trailer. False when it can't be told.
     */
    suspend fun isILog(file: CameraFile): Boolean {
        iLogCache[file.name]?.let { return it }
        file.iLog?.let { return it.also { iLogCache[file.name] = it; log("цвет ${file.name}: режим ${file.colorMode} (список камеры)") } }
        val local = file.localUri ?: return false.also {
            iLogCache[file.name] = false
            log("цвет ${file.name}: режима в списке камеры нет")
        }
        val mode = withContext(Dispatchers.IO) {
            runCatching { LocalTrailer.read(app, android.net.Uri.parse(local))?.colorMode }.getOrNull()
        }
        log("цвет ${file.name}: режим ${mode ?: "не указан"}" + if (mode == CameraFile.COLOR_MODE_ILOG) " (I-Log)" else "")
        return (mode == CameraFile.COLOR_MODE_ILOG).also { iLogCache[file.name] = it }
    }

    /** A video's colour settings: null = shown as shot. Kept on the phone per file name. */
    fun look(file: CameraFile): ColorLook? = prefs.getString("look2_" + file.name, null)?.let(ColorLook::decode)

    fun saveLook(file: CameraFile, look: ColorLook?) {
        prefs.edit().apply { if (look == null) remove("look2_" + file.name) else putString("look2_" + file.name, look.encode()) }.apply()
        lookKeys = if (look == null) lookKeys - file.name else lookKeys + (file.name to look.encode())
    }

    internal var fileCrops by mutableStateOf(prefs.all.mapNotNull { (key, value) ->
        if (!key.startsWith("crop_") || value !is String) null
        else runCatching { SourceCrop.decode(org.json.JSONObject(value)) }.getOrNull()
            ?.let { key.removePrefix("crop_") to it }
    }.toMap())
        private set

    internal fun saveFileCrop(file: CameraFile, crop: SourceCrop?) {
        val saved = crop?.takeUnless { it.isFull }
        val key = "crop_" + file.name
        prefs.edit().apply { if (saved == null) remove(key) else putString(key, saved.toJson().toString()) }.apply()
        fileCrops = if (saved == null) fileCrops - file.name else fileCrops + (file.name to saved)
    }

    internal fun resolvedClipCrops(clip: ProjectClip): ProjectClip {
        fun ClipFraming.inherit(name: String): ClipFraming = if (crop == null && name in fileCrops)
            copy(crop = fileCrops[name]) else this
        fun VideoLayers.resolve(base: Boolean): VideoLayers {
            val baseFrame = if (base) baseFraming.copy(crop = baseFraming.crop ?: clip.framing.crop).inherit(clip.file) else baseFraming
            return mapLayers { it.copy(framing = it.framing.inherit(it.file)) }.copy(baseFraming = baseFrame)
        }
        return clip.copy(framing = clip.framing.inherit(clip.file),
            videoLayers = clip.videoLayers?.let { it.resolve(it.layout != null) },
            overlayStack = clip.overlayStack.map { it.resolve(false) })
    }

    internal suspend fun cropSourceSize(file: CameraFile): Pair<Int, Int>? =
        projectFrameInput(file, ProjectFrame())?.takeIf { it.hasSource }?.let { it.sourceWidth to it.sourceHeight }
            ?: file.width?.takeIf { it > 0 }?.let { w -> file.height?.takeIf { it > 0 }?.let { h -> w to h } }

    /**
     * The videos with a colour of their own: name → the colour, encoded. In memory (read once), so the gallery asks it
     * per tile for free, and a tile redraws only when its own video's colour changes.
     */
    var lookKeys by mutableStateOf(
        prefs.all.mapNotNull { (k, v) -> if (k.startsWith("look2_") && v is String) k.removePrefix("look2_") to v else null }.toMap(),
    )
        private set

    /** The video has a colour of its own set in the viewer. */
    fun hasLook(file: CameraFile): Boolean = file.name in lookKeys

    /** The copied colour onto every selected video or photo; how many got it. */
    fun pasteLookToSelected(): Int {
        val look = copiedLook ?: return 0
        val targets = selectedFiles.filter { it.kind == MediaKind.VIDEO || canColourPhoto(it) }
        targets.forEach { saveLook(it, look) }
        message = tr("Цвет вставлен: %s", "Colour pasted: %s").format(targets.size)
        return targets.size
    }

    /** A photo the colour applies to: the decoders here read JPEG and the like, not RAW. */
    fun canColourPhoto(file: CameraFile): Boolean =
        file.kind == MediaKind.PHOTO && !file.name.endsWith(".dng", ignoreCase = true)

    /** The photo's colour as set in the viewer, or null when it is shown as shot (observed: the viewer follows it). */
    fun photoLook(file: CameraFile): ColorLook? =
        if (!canColourPhoto(file)) null else lookKeys[file.name]?.let(ColorLook::decode)?.takeIf { !it.isPlain(false) }

    // A plain JPEG (no clip), so a live photo's copy is named as a photo: IMG_…_COLOR.jpg.
    private fun photoColourName(file: CameraFile, n: Int) =
        LivePhoto.cameraName(file.name).substringBeforeLast('.').replaceFirst(Regex("^LIV_"), "IMG_") +
            "_COLOR" + (if (n > 1) "$n" else "") + ".jpg"

    /**
     * Saves [file] with [look] as a copy, `…_COLOR.jpg` (EXIF kept): drawn by the same GPU steps as on the screen
     * ([PhotoSteps.forSaving]), at most [PHOTO_SAVE_SIDE] px on the long side. From the phone's copy when there is one,
     * else from the camera. Runs on its own (closing the viewer doesn't stop it); «Стоп» cancels; the result is a message.
     */
    fun savePhotoColour(file: CameraFile, look: ColorLook) {
        if (exportJob?.isActive == true || isDownloading) {
            message = tr("Подождите — идёт другая работа", "Wait — another job is running")
            return
        }
        export = ExportProgress(file.name, 0)
        exportJob = launchMediaSave {
            message = try {
                val name = withContext(Dispatchers.IO) {
                    var n = 1
                    while (Downloader.galleryUri(app, photoColourName(file, n)) != null) n++
                    photoColourName(file, n)
                }
                export = ExportProgress(name, 10)
                val (bitmap, exif) = withContext(Dispatchers.IO) { decodeForSaving(file) }
                export = ExportProgress(name, 40)
                try {
                    val jpeg = withContext(Dispatchers.IO) {
                        renderStepsInto(bitmap, PhotoSteps.forSaving(look, bitmap))
                        LiveCover.jpeg(bitmap, exif)
                    }
                    export = ExportProgress(name, 80)
                    val takenAt = file.created?.atZone(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
                    withContext(Dispatchers.IO) {
                        Downloader.saveFile(app, name, "image/jpeg", takenAt) { fd -> java.io.FileOutputStream(fd).use { it.write(jpeg) } }
                    }
                } finally {
                    bitmap.recycle()
                }
                loadPhoneFiles()
                tr("Сохранено: %s", "Saved: %s").format(name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("цвет фото ${file.name}: ${e.javaClass.simpleName}: ${e.message}")
                tr("Не удалось сохранить: ", "Couldn't save: ") + e.message
            } finally {
                export = null
            }
        }
    }

    /**
     * The photo for saving, as stored (BitmapFactory leaves the EXIF orientation alone, so the copied EXIF stays
     * right), mutable ARGB_8888 within [PHOTO_SAVE_SIDE]; and its first bytes for the EXIF. The phone's copy if any.
     */
    private suspend fun decodeForSaving(file: CameraFile): Pair<Bitmap, ByteArray> {
        val local = file.localUri?.let(android.net.Uri::parse)
            ?: withContext(Dispatchers.IO) { Downloader.galleryUri(app, file.name) }
        val bytes: ByteArray? = if (local == null) session.fetchFile(file.uri) else null
        fun open(): java.io.InputStream = bytes?.inputStream()
            ?: app.contentResolver.openInputStream(local!!) ?: throw java.io.IOException("не открыть фото")
        val head = open().use { input -> input.readNBytesCompat(256 * 1024) }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw java.io.IOException("не удалось прочитать фото")
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > PHOTO_SAVE_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = open().use { BitmapFactory.decodeStream(it, null, options) } ?: throw java.io.IOException("не удалось прочитать фото")
        return bitmap to head
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val buf = ByteArray(max)
        var n = 0
        while (n < max) {
            val r = read(buf, n, max - n)
            if (r < 0) break
            n += r
        }
        return buf.copyOf(n)
    }
    /** A video's whole colour, copied to paste onto other videos (kept across restarts); null: nothing copied. */
    var copiedLook by mutableStateOf(prefs.getString("look_copied", null)?.let(ColorLook::decode))
        private set

    fun copyLook(look: ColorLook) {
        copiedLook = look
        prefs.edit().putString("look_copied", look.encode()).apply()
    }

    /** Clipping stripes over the video in the viewer (blown whites red, crushed blacks blue), for every video. */
    /**
     * The «камера не подключена» bar and the Bluetooth / Wi-Fi / VPN hints, put away with × for working without the
     * camera: until the app starts again, or until a connection is asked for ([showLinkHints]) — then they matter.
     */
    var connectBarHidden by mutableStateOf(false)
        private set
    var radioHintsHidden by mutableStateOf(false)
        private set
    var vpnHintHidden by mutableStateOf(false)
        private set

    fun hideConnectBar() {
        connectBarHidden = true
    }

    fun hideRadioHints() {
        radioHintsHidden = true
    }

    fun hideVpnHint() {
        vpnHintHidden = true
    }

    fun showLinkHints() {
        connectBarHidden = false
        radioHintsHidden = false
        vpnHintHidden = false
    }

    /** A check while setting the colour, not a setting: off at start, and off again when the colour panel closes. */
    var clipping by mutableStateOf(false)
        private set

    fun toggleClipping() {
        clipping = !clipping
    }

    fun clippingOff() {
        clipping = false
    }

    fun toggleFavorite(file: CameraFile) {
        favorites = if (file.name in favorites) favorites - file.name else favorites + file.name
        prefs.edit().putStringSet("favorites", favorites).apply()
    }

    /** Downloaded files in the phone's gallery: the Files tab shows them while the camera isn't connected. */
    var phoneFiles by mutableStateOf<List<CameraFile>>(emptyList())
        private set

    /** The Files tab lists the phone's copies (no camera), not the camera's card. */
    val showsPhone: Boolean get() = conn != ConnState.Connected
    var downloaded by mutableStateOf<Set<String>>(emptySet())
        private set
    var download by mutableStateOf<DownloadProgress?>(null)
        private set
    var message by mutableStateOf<String?>(null)

    /** The camera's own verdict on its card (notifications 8198/8201) — the screens warn instead of a bare «0». */
    var cardState by mutableStateOf(CardState.OK)
        private set

    /**
     * Files the camera lists but that are not on its card: they answer HTTP 404 (after a card swap its index keeps
     * the old card's entries — measured 06.11.2026). Tiles show «нет на карте»; every new listing clears the marks
     * and the files are asked again, so a card put back heals them by itself.
     */
    var missingFiles by mutableStateOf<Set<String>>(emptySet())
        private set

    /** A newer build of our own channel on GitHub (see [UpdateCheck]); shown once per version unless skipped. */
    var update by mutableStateOf<UpdateInfo?>(null)
        private set

    /** The app's own version («0.17-alpha3») — the About dialog, the log and the update check. */
    val appVersion: String get() = app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: ""

    /** Result of the last download batch. */
    var lastResult: String = ""
        private set

    /** Result of a finished batch not yet shown as a notification (taken by [CameraService]). */
    private var downloadResult: String? = null

    fun takeDownloadResult(): String? = downloadResult.also { downloadResult = null }

    /** Selected file names (map used as a snapshot-aware set). */
    val selected = mutableStateMapOf<String, Unit>()

    private val logLines = ArrayDeque<String>()
    private val logTime = java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.US)
    /** Android/data/app.goultra.transfer/files/log.txt — readable with adb even where logcat is filtered (Huawei). */
    private val logFile = app.getExternalFilesDir(null)?.let { File(it, "log.txt") }
    private val session = CameraSession(app, ::log)

    /** The log file is written here, never on the caller's thread (main, BLE binder…). */
    private val logWriter = java.util.concurrent.Executors.newSingleThreadExecutor()

    /** Logcat + an in-memory tail (shared via «Отправить журнал») + a log file. */
    fun log(msg: String) {
        Log.i("GUT", msg)
        val line = "${synchronized(logTime) { logTime.format(java.util.Date()) }} $msg"
        synchronized(logLines) {
            logLines.addLast(line)
            while (logLines.size > 1000) logLines.removeFirst()
        }
        logFile?.let { f ->
            logWriter.execute {
                runCatching {
                    if (f.length() > 2_000_000) f.renameTo(File(f.path + ".1"))
                    f.appendText(line + "\n")
                }
            }
        }
    }

    private fun appLogHeader(): String = "${app.getString(R.string.app_name)} $appVersion"

    fun logText(): String = buildString {
        appendLine(appLogHeader())
        appendLine("${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}")
        synchronized(logLines) { logLines.forEach { appendLine(it) } }
    }

    private val memCache = LruCache<String, ImageBitmap>(300)
    private val thumbPermits = Semaphore(3)
    private val thumbDir = File(app.cacheDir, "thumbs").apply { mkdirs() }
    private var downloadJob: Job? = null
    /** The running connect() or runSetup() chain; both use the same BLE link, so only one at a time. */
    private var linkJob: Job? = null
    private var autoConnected = false
    /** The background timer dropped a live connection: restore it when the app comes back. */
    private var resumeOnForeground = false
    private var resumeControlOnly = false

    // Idle timeout: don't keep the camera awake and the phone on its Wi-Fi for nothing.
    private var lastActivity = SystemClock.elapsedRealtime()
    private var projectPlaybackUsesCamera = false
    private var backgroundSince = 0L
    private var uiShown by mutableStateOf(false)

    val inBackground: Boolean get() = !uiShown

    val isLinked: Boolean get() = conn == ConnState.Connected || conn == ConnState.Remote

    var tab by mutableStateOf(Tab.FILES)

    /** The camera screen (live view, recording) is on screen: never disconnect on idle then. */
    private val keepConnected: Boolean get() = tab == Tab.CAMERA && uiShown

    /** Recording state, polled over BLE once a second while the camera tab is visible. */
    var capture by mutableStateOf<CaptureStatus?>(null)
        private set

    /**
     * Phone-clock moment (elapsedRealtime) the running recording started: the time on screen ticks from it every
     * second, the camera's whole seconds (polled every 1–2 s) only correct it.
     */
    private var recordStartedAt by mutableStateOf<Long?>(null)

    /** Wall-clock start of the running recording (the notification's chronometer), stable between polls. */
    fun recordStartedWallClock(): Long {
        val started = recordStartedAt ?: return System.currentTimeMillis() - (capture?.seconds ?: 0) * 1000L
        return System.currentTimeMillis() - (SystemClock.elapsedRealtime() - started)
    }

    /** Seconds recorded by [now] (elapsedRealtime). */
    fun recordSeconds(now: Long): Int {
        val at = if (paused) pausedAt else now // paused: the time stands
        val s = recordStartedAt?.let { ((at - it) / 1000).toInt().coerceAtLeast(0) } ?: capture?.seconds ?: 0
        if (capture?.recording != true) return s
        shownSeconds = maxOf(shownSeconds, s)
        return shownSeconds
    }

    /**
     * A TimeShift recording: true = normal speed, false = Auto (sped up), null = no TimeShift recording. Auto picks
     * its speed itself (5× … 15×+ by what happens in the frame) and doesn't report it, so the video length is
     * known only after the stop, from the file list ([reportTimeShift]).
     */
    var timeShiftNormal by mutableStateOf<Boolean?>(null)
        private set
    var speedBusy by mutableStateOf(false)
        private set
    /** A poll sent before a speed switch may answer with the old speed: polls this soon after it are ignored. */
    private var speedSwitchedAt = 0L
    /** A TimeShift recording just ended: the next file list tells its video length. */
    private var reportTimeShift = false

    /** When Wi-Fi last came up, and the last silent reconnect after an early drop (once per 3 min, no loops). */
    private var wifiUpAt = 0L
    private var earlyRetryAt = 0L

    /**
     * Economy recording: live view stopped and the camera's Wi-Fi left; the camera keeps its access point off until
     * the recording ends, Bluetooth alone follows and stops it. After the stop Wi-Fi is joined again.
     */
    var ecoRecording by mutableStateOf(false)
        private set
    var recordBusy by mutableStateOf(false)
        private set
    var liveError by mutableStateOf<String?>(null)
        private set
    /** Width / height of the live picture (16:9 normally, 4:3 in FreeFrame, 2.35:1…). */
    var liveAspect by mutableStateOf(16f / 9f)
        private set
    private var liveDecoder: LiveDecoder? = null

    /** Shooting mode, settings and battery levels read from the camera (camera tab). */
    var settings by mutableStateOf<CamSettings?>(null)
        private set
    /** The camera's capability description (/CONF), cached on disk: allowed values per mode. */
    var conf by mutableStateOf<CameraConf?>(null)
        private set
    var settingBusy by mutableStateOf<String?>(null)
        private set

    private var powerJob: Job? = null
    private val confFile = File(app.filesDir, "camera_conf.json")

    /** Bluetooth / Wi-Fi / VPN on the phone; the UI asks to fix what blocks the connection. */
    var radios by mutableStateOf(PhoneRadios.check(app))
        private set
    /** Connection the user asked for while Bluetooth or Wi-Fi was off: runs as soon as they are on. */
    private var afterRadios by mutableStateOf<(() -> Unit)?>(null)

    val isDownloading: Boolean get() = downloadJob?.isActive == true

    init {
        log(appLogHeader())
        // A save with colour cut short by the process dying leaves its temp files (gigabytes for a long 4K video).
        File(app.cacheDir, "export.mp4").delete()
        File(app.cacheDir, "export.aac").delete()
    }

    init {
        if (!prefs.getBoolean("migrated_to_dcim", false)) {
            scope.launch(Dispatchers.IO) {
                runCatching { Downloader.migrateLegacy(app) }
                    .onSuccess { log("migrated legacy gallery items: $it") }
                    .onFailure { log("legacy migration failed: ${it.message}") }
                prefs.edit().putBoolean("migrated_to_dcim", true).apply()
            }
        }
        scope.launch {
            while (true) {
                delay(10_000)
                disconnectIfIdle()
            }
        }
        scope.launch {
            // Connections are made from the visible app, so the foreground service may start here.
            snapshotFlow { isLinked }.collect { if (it) CameraService.start(app) }
        }
        scope.launch(Dispatchers.IO) {
            if (confFile.exists()) runCatching { CameraConf(confFile.readText()) }.getOrNull()?.let { conf = it }
        }
        scope.launch {
            // Without the camera the Files tab lists the phone's copies: re-read on start, after a disconnect and
            // when the app comes back (files may have been deleted in the gallery meanwhile).
            // A camera file left open in the viewer can't play any more: close it.
            snapshotFlow { showsPhone && uiShown }.collect {
                if (!it) return@collect
                loadPhoneFiles()
            }
        }
        scope.launch {
            // The list changed between the card and the phone: a selection made for one must not act on the other
            // (shared phone copies must not turn into «delete from camera»), and a viewer opened with the camera may
            // hold camera files on other pages — close it.
            snapshotFlow { showsPhone }.drop(1).collect {
                selected.clear()
                viewing = null
                if (it && filter == Filter.CAMERA) filter = Filter.ALL
            }
        }
        scope.launch {
            // Connected: the list also shows what is only on the phone (clips made here).
            snapshotFlow { conn == ConnState.Connected && uiShown }.collect { if (it) loadPhoneFiles() }
        }
        scope.launch {
            // Camera tab opened (or the link came up while it is open): read the current settings.
            snapshotFlow { Triple(tab, conn, uiShown) }.collect { (t, c, shown) ->
                if (t == Tab.CAMERA && shown && (c == ConnState.Connected || c == ConnState.Remote)) refreshSettings()
            }
        }
        scope.launch {
            var tick = 0
            while (true) {
                delay(1_000)
                tick++
                if (uiShown && tick % 3 == 0) refreshRadios()
                val linked = conn == ConnState.Connected || conn == ConnState.Remote
                if (linked && !recordBusy && !session.hasControl) onControlLost()
                if (!linked || recordBusy || !session.hasControl) continue
                // A running recording is followed on any tab, and in the background every 5 s: the notification
                // shows it and its end restarts the release timer.
                val recording = capture?.recording == true
                if (if (uiShown) tab == Tab.CAMERA || recording else recording && tick % 5 == 0) followCapture()
                // Battery / charging and settings changed on the camera itself: re-read every 30 s.
                if (uiShown && tab == Tab.CAMERA && tick % 30 == 0 && settingBusy == null) {
                    runCatching { session.readSettings() }.getOrNull()?.let(::showSettings)
                }
            }
        }
        PhoneRadios.watch(app) {
            scope.launch {
                refreshRadios()
                afterRadios?.let { retry ->
                    afterRadios = null
                    retry() // checks the radios again and waits further if something is still off
                }
            }
        }
        session.onLiveParams = { scope.launch { onLiveParamsChanged() } }
        // The mode changed on the camera (its menu, or by itself: Video → Pure Video in the dark): settings, the
        // photo-while-recording button etc. follow it. A change from the app itself is re-read anyway: harmless.
        session.onModeChanged = { scope.launch { if (settingBusy == null) refreshSettings() } }
        // Paused / resumed (our button or the camera's): the time on screen stops and goes on with the camera's.
        session.onCapturePhase = { phase -> scope.launch { if (capture?.recording == true) applyPause(phase == 1) } }
        // Pod put on / taken off, charging started… : the batteries on screen follow (a burst of these is read once).
        session.onPowerChanged = {
            scope.launch {
                // Read once a second after the last one of a burst (the final state comes last).
                powerJob?.cancel()
                powerJob = scope.launch {
                    delay(1_000)
                    if (settingBusy == null) refreshSettings()
                }
            }
        }
        // The card's state and sizes come by themselves (8198/8290), and a refused capture says why (8201).
        session.onStorage = { event -> scope.launch { onStorageEvent(event) } }
        session.onLost = {
            scope.launch {
                if (conn == ConnState.Connected) {
                    pauseLive() // the screen's surface is kept: the stream comes back after a reconnect
                    // Drop the dead TCP link and the camera network request (else keepalives / 10 s waits go on).
                    session.closeWifi()
                    val now = SystemClock.elapsedRealtime()
                    if (now - wifiUpAt < 60_000 && now - earlyRetryAt > 180_000) {
                        // A woken camera restarts its access point once, ~30 s after the wake: the phone was on the
                        // first one. Reconnecting at once (~2 s) instead of showing an error.
                        log("Wi-Fi камеры пропал сразу после подключения (перезапуск точки доступа): подключаюсь заново")
                        earlyRetryAt = now
                        conn = if (session.hasControl) ConnState.Remote else ConnState.Idle
                        connect()
                        return@launch
                    }
                    // Wi-Fi gone but Bluetooth still there: recording control keeps working.
                    conn = if (session.hasControl) ConnState.Remote else ConnState.Failed(Phrase("Связь с камерой потеряна", "Lost the link to the camera"))
                }
            }
        }
    }

    /** Clip of each live photo (LIV_….jpg → LIV_….mp4): shown as one LIVE tile, downloaded together. */
    private val liveClips: Map<String, CameraFile>
        get() {
            val clips = files.filter { it.isLive && it.kind == MediaKind.VIDEO }.associateBy { it.stem }
            return files.filter { it.isLivePhoto }.mapNotNull { p -> clips[p.stem]?.let { p.name to it } }.toMap()
        }

    fun liveClipOf(file: CameraFile): CameraFile? = if (file.isLivePhoto) liveClips[file.name] else null

    /** A cover change (frame → photo, or back) is running. */
    var coverBusy by mutableStateOf<String?>(null)
        private set

    /** Shots whose cover is a frame of the clip instead of the camera's photo (to offer «back to the photo»). */
    private var replacedCovers by mutableStateOf(prefs.getStringSet("covers_replaced", emptySet())!!.toSet())

    fun coverReplaced(file: CameraFile): Boolean = file.stem in replacedCovers

    /** Bumped after every cover change: the viewer reloads the photo. */
    var coverVersion by mutableStateOf(0)
        private set

    private fun markCover(file: CameraFile, replaced: Boolean) {
        replacedCovers = if (replaced) replacedCovers + file.stem else replacedCovers - file.stem
        prefs.edit().putStringSet("covers_replaced", replacedCovers).apply()
        coverVersion++
    }

    /**
     * The live photo's cover becomes the clip's frame at [us]: in the gallery file the photo part is replaced by
     * that frame (EXIF kept, clip untouched). Not in the gallery yet, as a plain photo, or with the light copy of
     * the clip: it is first downloaded as a live photo with the original clip (the frame then is 3840×2880).
     */
    fun setLiveCover(file: CameraFile, us: Long) = changeCover(file, tr("Меняю обложку…", "Changing the cover…")) {
        val v = liveFileWithOriginalClip(file) ?: return@changeCover tr("Не удалось скачать живое фото", "Couldn't download the live photo")
        if (!v.writable) return@changeCover notWritableMessage()
        val frame = withContext(Dispatchers.IO) { LiveCover.frame(app, v, us) }
            ?: return@changeCover tr("Не удалось взять кадр из видео", "Couldn't take the frame from the clip")
        try {
            val stored = withContext(Dispatchers.IO) { LiveCover.originalPhoto(app, v) }
            val original = stored ?: if (coverReplaced(file) && !v.originalPhotoTracked) {
                val cameraFile = files.firstOrNull { it.name == file.name && it.isLivePhoto }
                if (conn != ConnState.Connected || cameraFile == null) {
                    return@changeCover tr("Исходное фото уже заменено. Подключите камеру, чтобы сохранить оригинал перед новой заменой.",
                        "The original photo was already replaced. Connect the camera to preserve it before changing the cover again.")
                }
                LivePhoto.head(session.fetchFile(cameraFile.uri), v.length)
            } else {
                withContext(Dispatchers.IO) { LiveCover.photoPart(app, v) }
                    ?: error(tr("не удалось прочитать исходное фото", "couldn't read the original photo"))
            }
            withContext(Dispatchers.IO) {
                val photo = LiveCover.jpeg(frame, original)
                LiveCover.replacePhoto(app, v, photo, original, coverUs = us)
                showThumb(file, frame)
            }
        } finally {
            frame.recycle()
        }
        loadPhoneFiles()
        markCover(file, true)
        tr("Обложка заменена кадром из видео", "The cover is now the frame from the clip")
    }

    /** Back to the camera's own photo as the cover (downloaded again from the camera). */
    fun restoreLiveCover(file: CameraFile) = changeCover(file, tr("Возвращаю исходное фото…", "Restoring the original photo…")) {
        val v = withContext(Dispatchers.IO) { LiveCover.video(app, file.name) }
            ?: return@changeCover tr("Скачанного живого фото нет в галерее. При необходимости скачайте его с камеры.",
                "The downloaded live photo isn't in the gallery. Download it from the camera if needed.")
        if (!v.writable) return@changeCover notWritableMessage()
        val saved = withContext(Dispatchers.IO) { LiveCover.originalPhoto(app, v) }
        if (saved == null && v.originalPhotoTracked) {
            if (coverReplaced(file)) markCover(file, false)
            return@changeCover tr("Исходное фото уже установлено", "The original photo is already the cover")
        }
        val original = saved ?: run {
            val cameraFile = files.firstOrNull { it.name == file.name && it.isLivePhoto }
            if (conn != ConnState.Connected || cameraFile == null) {
                return@changeCover tr("Оригинал не сохранён в этом файле. Подключите камеру, чтобы вернуть исходное фото.",
                    "This file has no saved original. Connect the camera to restore the original photo.")
            }
            LivePhoto.head(session.fetchFile(cameraFile.uri), v.length)
        }
        withContext(Dispatchers.IO) { LiveCover.replacePhoto(app, v, original, restore = true) }
        loadPhoneFiles()
        memCache.remove(file.name)
        File(thumbDir, file.name + ".jpg").delete()
        markCover(file, false)
        tr("Обложка — снова исходное фото", "The cover is the original photo again")
    }

    private fun changeCover(file: CameraFile, busy: String, work: suspend () -> String) {
        if (coverBusy != null || isDownloading) return
        touch()
        coverBusy = busy
        scope.launch {
            message = try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("cover ${file.name}: ${e.message}")
                tr("Ошибка: ", "Error: ") + e.message
            } finally {
                coverBusy = null
            }
        }
    }

    /** A file saved by an earlier install of the app (a different UID): readable, but this install can't write it. */
    private fun notWritableMessage() = tr(
        "Файл сохранён прошлой установкой приложения — изменить его нельзя. Удалите его в галерее и скачайте заново.",
        "This file was saved by an earlier install of the app and can't be changed. Delete it in the gallery and download it again.",
    )

    /** The gallery live photo of [file], downloaded from the camera only if no local motion photo exists. */
    private suspend fun liveFileWithOriginalClip(file: CameraFile): LiveCover.Video? {
        val have = withContext(Dispatchers.IO) { LiveCover.video(app, file.name) }
        if (have != null) return have
        val clip = liveClipOf(file)
        if (conn != ConnState.Connected || clip == null) {
            return null
        }
        coverBusy = tr("Скачиваю живое фото…", "Downloading the live photo…")
        session.download(file, overwrite = true, liveVideo = clip) { done, total ->
            scope.launch { coverBusy = tr("Скачиваю живое фото… ", "Downloading the live photo… ") + (if (total > 0) "${done * 100 / total} %" else "") }
        }
        if (coverReplaced(file)) {
            markCover(file, false)
            forgetThumbnail(file.name)
        }
        downloaded = downloaded + file.name
        coverBusy = tr("Меняю обложку…", "Changing the cover…")
        return withContext(Dispatchers.IO) { LiveCover.video(app, file.name) }
    }

    /** The list tile shows the new cover (the cached camera thumbnail would show the old photo). */
    private fun showThumb(file: CameraFile, frame: Bitmap) {
        val w = 480
        val small = Bitmap.createScaledBitmap(frame, w, (w.toFloat() * frame.height / frame.width).toInt(), true)
        saveAtomically(File(thumbDir, file.name + ".jpg"), small)
        memCache.put(file.name, small.asImageBitmap())
    }

    private val combinedGalleryFiles: List<CameraFile> by derivedStateOf {
        val paired = liveClips.values.map { it.name }.toSet()
        val onCard = files.filter { it.name !in paired }
        // With the camera there too: what is only on the phone — clips made here, files already deleted from the
        // card — so they don't vanish from the app while connected.
        val names = files.map { it.name }.toSet()
        val phoneOnly = localFiles.filter { it.name !in names }
        if (phoneOnly.isEmpty()) onCard
        else (onCard + phoneOnly).sortedWith(compareByDescending<CameraFile> { it.created }.thenByDescending { it.name })
    }

    /** The file list without live-photo clips (they belong to their photo's tile); the phone's copies without the camera. */
    val listedFiles: List<CameraFile> by derivedStateOf {
        if (showsPhone) localFiles else combinedGalleryFiles
    }

    val multicamVideoFiles: List<CameraFile> by derivedStateOf {
        combinedGalleryFiles.filter { it.kind == MediaKind.VIDEO }.distinctBy { it.name }
    }
    val projectPickerFiles: List<CameraFile> by derivedStateOf { combinedGalleryFiles.distinctBy { it.name } }

    val visibleFiles: List<CameraFile> by derivedStateOf {
        fileProject?.let { return@derivedStateOf filesForProject(it) }
        when (filter) {
            Filter.ALL -> listedFiles
            Filter.CAMERA -> cameraFiles(listedFiles, !showsPhone)
            Filter.PHOTO -> listedFiles.filter { it.kind == MediaKind.PHOTO }
            Filter.VIDEO -> listedFiles.filter { it.kind == MediaKind.VIDEO }
            Filter.AUDIO -> listedFiles.filter { it.kind == MediaKind.AUDIO }
            Filter.FAVORITE -> listedFiles.filter { it.name in favorites }
            Filter.ADDED -> listedFiles.filter { it.isAdded }
            Filter.COLOURED -> listedFiles.filter { (it.kind == MediaKind.VIDEO || canColourPhoto(it)) && hasLook(it) }
            Filter.SAVED -> listedFiles.filter(::isSaved)
        }
    }

    /** The filter chips' counts, worked out once per change of the list, favorites or colours (not per tap). */
    data class FilterCounts(val all: Int, val camera: Int, val photos: Int, val videos: Int, val favorites: Int, val added: Int, val coloured: Int, val saved: Int)

    val filterCounts: FilterCounts by derivedStateOf {
        val l = listedFiles
        val photos = l.count { it.kind == MediaKind.PHOTO }
        FilterCounts(
            l.size, cameraFiles(l, !showsPhone).size, photos, l.count { it.kind == MediaKind.VIDEO },
            l.count { it.name in favorites },
            l.count { it.isAdded },
            l.count { (it.kind == MediaKind.VIDEO || canColourPhoto(it)) && hasLook(it) },
            l.count(::isSaved),
        )
    }

    /** A file the app saved: a clip of pieces, a copy with colour or without sound. */
    fun isSaved(file: CameraFile): Boolean = file.stem.let { it.contains("_HL") || it.contains("_COLOR") || it.contains("_MUTE") }

    /** The phone's side of the list: the app's own folder and the files added to it, newest first. */
    private val localFiles: List<CameraFile> by derivedStateOf {
        if (addedFiles.isEmpty()) phoneFiles
        else (phoneFiles + addedFiles).sortedWith(compareByDescending<CameraFile> { it.created }.thenByDescending { it.name })
    }

    // ---------- files added from elsewhere on the phone ----------

    /** Files added from the phone (the system's file picker): listed, viewed, coloured and saved like the app's own. */
    var addedFiles by mutableStateOf<List<CameraFile>>(emptyList())
        private set

    /**
     * Added files, one entry each: uri → «name, size, length, width, height, modified», all read once when added. The
     * name is fixed then (kept apart from every name in the list: colours, pieces and favorites go by name), so the
     * list comes up without reading the files again.
     */
    private val addedStore = app.getSharedPreferences("added", android.content.Context.MODE_PRIVATE)
    private val addedLock = kotlinx.coroutines.sync.Mutex()

    private fun storedAdded(): List<CameraFile> = addedStore.all.mapNotNull { (uri, v) ->
        val f = (v as? String)?.split('\t') ?: return@mapNotNull null
        if (f.size < 6) return@mapNotNull null
        val name = f[0]
        CameraFile(
            uri = CameraFile.ADDED_PREFIX + name,
            size = f[1].toLongOrNull(),
            durationSec = f[2].toIntOrNull(),
            width = f[3].toIntOrNull(),
            height = f[4].toIntOrNull(),
            fps = null,
            created = CameraFile.createdFromName(name) ?: f[5].toLongOrNull()?.let {
                java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it), java.time.ZoneId.systemDefault())
            },
            localUri = uri,
            isAudio = f.getOrNull(6) == "audio",
        )
    }

    /**
     * Adds [uris] to the list — not copied: the app keeps the link and a lasting permission to read it (so they stay
     * after a restart; the files themselves aren't touched).
     */
    fun addFiles(uris: List<android.net.Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val (added, already) = addedLock.withLock {
                withContext(Dispatchers.IO) {
                    val taken = (phoneFiles.map { it.name } + files.map { it.name } + storedAdded().map { it.name }).toMutableSet()
                    // Links already in the list: added ones, and the phone copies that show up on their own.
                    val knownUris = (phoneFiles.mapNotNull { it.localUri } + addedStore.all.keys).toMutableSet()
                    var count = 0
                    var skipped = 0
                    for (u in uris) {
                        // Already here: the very same link, or a file the list already shows under that name (a phone
                        // copy is listed by its camera name, so a picked «…_MP.jpg» is matched through LivePhoto too).
                        val raw = runCatching { addedName(u) }.getOrNull() ?: u.lastPathSegment ?: "file"
                        val name = raw.replace('/', '_').replace('\t', ' ')
                        val audio = isAudioDocument(u, name)
                        if (u.toString() in knownUris || !audio && (name in taken || LivePhoto.cameraName(name) in taken)) {
                            skipped++
                            continue
                        }
                        runCatching { app.contentResolver.takePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                            .onFailure { log("добавить ${u.lastPathSegment}: нет постоянного доступа (${it.message})") }
                        val entry = runCatching { describeAdded(u, taken) }.onFailure { log("добавить ${u.lastPathSegment}: ${it.message}") }.getOrNull() ?: continue
                        taken += entry.first
                        knownUris += u.toString()
                        addedStore.edit().putString(u.toString(), entry.second).apply()
                        count++
                    }
                    count to skipped
                }
            }
            addedFiles = storedAdded()
            message = tr("Добавлено: %s", "Added: %s").format(added) +
                (if (already > 0) tr(", уже в списке: %s", ", already in the list: %s").format(already) else "")
        }
    }

    /** The picker file's display name (without touching its media metadata), or null. */
    private fun addedName(uri: android.net.Uri): String? =
        app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    /** Takes [files] off the list (only the app forgets them: nothing is deleted from the phone). */
    fun removeAdded(files: List<CameraFile>) {
        val gone = files.filter { it.isAdded }.mapNotNull { it.localUri }.toSet()
        if (gone.isEmpty()) return
        val keptAudio = projects.flatMap { project ->
            val history = projectHistory[project.id]
            val snapshots = history?.undo.orEmpty() + history?.redo.orEmpty()
            project.audioClips + snapshots.flatMap { it.project.audioClips }
        }.map { it.source.uri }.toSet()
        files.forEach { selected.remove(it.name) }
        scope.launch {
            addedLock.withLock { forgetAdded(gone, keptAudio) }
            addedFiles = storedAdded()
            message = tr("Убрано из списка: %s (на телефоне файлы остались)", "Taken off the list: %s (the files stay on the phone)").format(gone.size)
        }
    }

    private fun forgetAdded(uris: Set<String>, keepPermissions: Set<String> = emptySet()) {
        for (u in uris - keepPermissions) runCatching { app.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(u), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        addedStore.edit().apply { uris.forEach(::remove) }.apply()
    }

    /**
     * The list from what was stored (no reading of the files); then each one checked quietly: one whose file is gone or
     * whose permission was taken away drops off — a passing error (a card not mounted yet) leaves it be.
     */
    private fun loadAddedFiles() {
        scope.launch {
            addedLock.withLock {
                // Files added by the first version of this (a plain set of links): described now, once.
                val old = prefs.getStringSet("added_files", null)
                if (old != null) {
                    withContext(Dispatchers.IO) {
                        val taken = storedAdded().map { it.name }.toMutableSet()
                        for (u in old) {
                            if (addedStore.contains(u)) continue
                            runCatching { describeAdded(android.net.Uri.parse(u), taken) }.getOrNull()?.let { (name, line) ->
                                taken += name
                                addedStore.edit().putString(u, line).apply()
                            }
                        }
                    }
                    prefs.edit().remove("added_files").apply()
                }
                addedFiles = storedAdded()
                val lost = withContext(Dispatchers.IO) {
                    addedStore.all.keys.filter { u ->
                        try {
                            app.contentResolver.openFileDescriptor(android.net.Uri.parse(u), "r")?.close()
                            false
                        } catch (e: SecurityException) {
                            true
                        } catch (e: java.io.FileNotFoundException) {
                            true
                        } catch (e: Exception) {
                            false
                        }
                    }.toSet()
                }
                if (lost.isNotEmpty()) {
                    log("добавленные файлы: недоступно ${lost.size} — убраны из списка")
                    forgetAdded(lost)
                    addedFiles = storedAdded()
                }
            }
        }
    }

    /** An added file's name (kept apart from [taken]) and its stored line: name, size, length, width, height, modified. */
    private fun describeAdded(uri: android.net.Uri, taken: Set<String>): Pair<String, String> {
        var name: String? = null
        var size: Long? = null
        var modified: Long? = null
        app.contentResolver.query(uri, null, null, null, null)?.use { c ->
            require(c.moveToFirst()) { "пустой ответ" }
            fun col(n: String) = c.getColumnIndex(n).takeIf { it >= 0 && !c.isNull(it) }
            name = col(android.provider.OpenableColumns.DISPLAY_NAME)?.let(c::getString)
            size = col(android.provider.OpenableColumns.SIZE)?.let(c::getLong)
            modified = col(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED)?.let(c::getLong)
        } ?: error("нет ответа")
        val base = (name ?: uri.lastPathSegment ?: "file").replace('/', '_').replace('\t', ' ')
        var shown = base
        var n = 2
        while (shown in taken) shown = base.substringBeforeLast('.') + " (${n++})." + base.substringAfterLast('.')
        var duration: Int? = null
        var w: Int? = null
        var h: Int? = null
        val audio = isAudioDocument(uri, shown)
        if (audio || shown.substringAfterLast('.').lowercase() in CameraFile.VIDEO_EXTENSIONS) {
            val r = android.media.MediaMetadataRetriever()
            try {
                r.setDataSource(app, uri)
                fun meta(k: Int) = r.extractMetadata(k)
                duration = meta(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { ((it + 500) / 1000).toInt() }
                w = meta(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                h = meta(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            } catch (e: RuntimeException) {
                log("добавленное видео $shown: ${e.message}")
            } finally {
                r.release()
            }
        }
        return shown to listOf(shown, size ?: "", duration ?: "", w ?: "", h ?: "", modified ?: "", if (audio) "audio" else "").joinToString("\t")
    }

    private fun isAudioDocument(uri: android.net.Uri, name: String): Boolean =
        app.contentResolver.getType(uri)?.startsWith("audio/") == true ||
            name.substringAfterLast('.').lowercase() in setOf("mp3", "wav", "flac", "m4a", "aac", "ogg", "opus", "aiff", "amr")

    /** Selected files of the list on screen: the camera's card, or the phone's copies (for sharing). */
    val selectedFiles: List<CameraFile> by derivedStateOf {
        (if (fileProject != null) visibleFiles else listedFiles).filter { it.name in selected }
    }

    // ---------- camera info (menu ⋮ → «Камера») ----------

    /** Model / firmware / serial, read when the «Camera» window opens; kept after a disconnect (they don't change). */
    var cameraInfo by mutableStateOf<CameraInfo?>(null)
        private set

    /** This phone's camera name («AB12CD»), remembered at setup or on the first connection. */
    val cameraName: String? get() = session.cameraName

    fun loadCameraInfo() {
        if (!session.hasControl) return
        refreshSettings() // battery, Pod, card
        scope.launch { runCatching { session.cameraInfo() }.getOrNull()?.let { cameraInfo = it } }
    }

    // ---------- first-run setup ----------

    /** Several cameras found in setup: their names, shown for the user to pick ([chooseCamera]). */
    var cameraChoices by mutableStateOf<List<String>?>(null)
        private set
    private var cameraChoice: CompletableDeferred<String?>? = null

    /** The user picked a camera (null = cancel). */
    fun chooseCamera(name: String?) {
        cameraChoice?.complete(name)
    }

    fun runSetup() {
        if (setup is ConnState.Working) return
        if (!radiosReady(needWifi = false, retry = ::runSetup)) return
        disconnect()
        linkJob = scope.launch {
            setup = ConnState.Working(Phrase("Подготовка…", "Preparing…"))
            val error = try {
                session.setup(
                    step = { step -> scope.launch { setup = ConnState.Working(step) } },
                    choose = { names ->
                        val choice = CompletableDeferred<String?>()
                        cameraChoice = choice
                        cameraChoices = names
                        try {
                            choice.await()
                        } finally {
                            cameraChoices = null
                            cameraChoice = null
                        }
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("setup failed: ${e.message}")
                Phrase("Ошибка: ", "Error: ") + e.message
            }
            setup = if (error == null) ConnState.Connected else ConnState.Failed(error)
        }
    }

    fun finishOnboarding() {
        prefs.edit().putBoolean("onboarded", true).putBoolean("no_camera", false).apply()
        editorOnly = false
        onboarded = true
        setup = ConnState.Idle
        autoConnected = true
        connect()
    }

    /**
     * «Пропустить» on the first-run wizard: open the app without a camera (phone files only). No automatic connection
     * on later starts until a camera is set up (menu ⋮ → «Настроить камеру заново»); «Подключиться» still works.
     */
    fun skipOnboarding() {
        if (setup is ConnState.Working) return
        disconnect()
        prefs.edit().putBoolean("onboarded", true).putBoolean("no_camera", true).apply()
        editorOnly = true
        tab = Tab.FILES
        if (filter == Filter.CAMERA) chooseFilter(Filter.ALL)
        onboarded = true
        setup = ConnState.Idle
        autoConnected = true
    }

    fun restartOnboarding() {
        disconnect()
        prefs.edit().putBoolean("onboarded", false).apply()
        onboarded = false
        setup = ConnState.Idle
    }

    // ---------- connection ----------

    /** Connects once per process start, when the app is opened. */
    fun autoConnect() {
        if (autoConnected) return
        autoConnected = true
        // The wizard was skipped: there is no camera to look for.
        if (editorOnly) return
        connect()
    }

    /** Full connection (files, live view). From [ConnState.Remote] it adds Wi-Fi to the existing BLE link. */
    fun connect() {
        if (conn is ConnState.Working || conn == ConnState.Connected || setup is ConnState.Working) return
        if (ecoRecording && capture?.recording == true) {
            message = tr("Wi-Fi камеры вернётся после остановки записи", "The camera's Wi-Fi comes back after the recording stops")
            return
        }
        if (!radiosReady(needWifi = true, retry = ::connect)) return
        linkJob = scope.launch {
            conn = ConnState.Working(Phrase("Подключение…", "Connecting…"))
            val error = try {
                val step: (Phrase) -> Unit = { step -> scope.launch { conn = ConnState.Working(step) } }
                session.connect(step)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("connect failed: ${e.message}")
                Phrase("Ошибка: ", "Error: ") + e.message
            }
            if (error != null) {
                // Only Wi-Fi failed during a recording: keep Bluetooth, the recording stays under control (the camera
                // keeps its access point off mid-recording). Otherwise the error stays on screen (VPN hint…).
                val recording = session.hasControl && runCatching { session.captureStatus() }.getOrNull()?.recording == true
                if (recording) {
                    session.closeWifi()
                    conn = ConnState.Remote
                    message = error.text
                    followCapture()
                } else {
                    session.disconnect()
                    conn = ConnState.Failed(error)
                }
                return@launch
            }
            conn = ConnState.Connected
            // A camera turned up after «Пропустить»: connect by itself on later starts again.
            editorOnly = false
            prefs.edit().putBoolean("no_camera", false).apply()
            wifiUpAt = SystemClock.elapsedRealtime()
            touch()
            resumeLive()
            loadFiles()
            loadConf()
        }
    }

    fun refresh() {
        touch()
        // On the camera tab: re-read settings (they may have been changed on the camera itself).
        if (tab == Tab.CAMERA) {
            refreshSettings()
            debugSnapshot()
        } else if (conn == ConnState.Connected) {
            scope.launch { loadFiles() }
        } else {
            loadPhoneFiles()
        }
    }

    private fun loadPhoneFiles() {
        scope.launch {
            phoneFiles = withContext(Dispatchers.IO) {
                runCatching { Downloader.phoneFiles(app) }.onFailure { log("файлы на телефоне: ${it.message}") }.getOrNull()
            } ?: return@launch
        }
    }

    /** Settings whose allowed values depend on others (CONF depend_on) and that the app can rewrite. */
    private val DEPENDENT_PARAMS = listOf(
        "flowstate_level", "fov_type", "horizon_lock", "hdr_switch", "i_log_switch", "filter_mode",
        "damage_zoom", "undamage_zoom", "metering_mode", "sharpness_level",
        "self_portrait_switch_2", // portrait mode only up to 30 fps — switched off before 4K60 & co.
    )

    private val debuggable = app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
    /** Previous snapshot per set of function modes read (a wide scan is compared only with a wide one). */
    private val lastSnapshots = mutableMapOf<List<Int>, Map<String, String>>()
    private var snapshotJob: Job? = null

    val isDebugBuild: Boolean get() = debuggable

    /** Debug: raw GET_CURRENT_CAPTURE_STATUS (15) reply every second for [seconds] — to map recording fields. */
    fun debugCaptureStatus(seconds: Int) {
        if (!debuggable || !session.hasControl) return
        scope.launch {
            var last = ""
            repeat(seconds) {
                val raw = session.rawCommand(Proto.CMD_GET_CURRENT_CAPTURE_STATUS)
                if (raw != last) log("DEBUG статус записи: $raw")
                last = raw
                delay(1_000)
            }
            log("DEBUG статус записи: конец")
        }
    }

    /** Debug: one allowed command ([CameraSession.rawCommand]) with a hex body, reply logged. */
    fun debugCommand(code: Int, bodyHex: String) {
        if (!debuggable || !session.hasControl) return
        val body = bodyHex.chunked(2).mapNotNull { it.toIntOrNull(16)?.toByte() }.toByteArray()
        scope.launch {
            val reply = runCatching { session.rawCommand(code, body) }.getOrElse { "ошибка: ${it.message}" }
            log("DEBUG команда $code [$bodyHex] → $reply")
        }
    }

    /** Debug: copies one camera file (read-only HTTP GET) into the app's files folder, for analysis on the PC. */
    fun debugFetch(uri: String) {
        if (!debuggable || conn != ConnState.Connected || !uri.startsWith("/DCIM/")) return
        scope.launch {
            runCatching {
                val bytes = session.fetchFile(uri)
                withContext(Dispatchers.IO) { File(app.getExternalFilesDir(null), uri.substringAfterLast('/')).writeBytes(bytes) }
                log("DEBUG скопирован $uri: ${bytes.size} Б")
            }.onFailure { log("DEBUG копирование $uri: ${it.message}") }
        }
    }

    /** Debug: the newest video's metadata, field by field (where are the highlight marks?). */
    fun debugVideoInfo(nameContains: String? = null) {
        if (!debuggable || conn != ConnState.Connected) return
        scope.launch { log("DEBUG видео: " + runCatching { session.debugNewestVideoInfo(nameContains) }.getOrElse { "ошибка: ${it.message}" }) }
    }

    /** Debug: unfiltered BLE scan into the log (works without a connection). */
    fun debugScan() {
        if (debuggable) scope.launch { runCatching { session.scanAll() }.onFailure { log("скан: ${it.message}") } }
    }

    /** Debug: GET_OPTIONS for exactly [types], one request each, raw reply logged. */
    fun debugOptions(types: List<Int>) {
        if (!debuggable || !session.hasControl) return
        scope.launch { for (t in types) log("DEBUG opt $t → ${session.rawOptions(listOf(t))}") }
    }

    var selfTestRunning by mutableStateOf(false)
        private set

    /** What the self-test goes through (CONF names), also the order the restore writes back (resolution first). */
    private val SELF_TEST_PARAMS = listOf(
        "record_resolution", "photo_resolution", "fov_type", "flowstate_level", "horizon_lock", "dark_eis_enable",
        "hdr_switch", "i_log_switch", "filter_mode", "sharpness_level", "self_portrait_switch_2",
        // EV before the exposure mode: it does nothing in full manual, which the exposure loop ends with.
        "exposure_bias", "exposure_program", "exposure_iso", "exposure_shutter_speed", "white_balance", "metering_mode",
        "raw_capture_type", "lapse_time", "burst_capture_params", "cache_capture_enable", "record_duration",
        "export_type", "photography_self_timer", "live_photo_switch", "damage_zoom", "undamage_zoom",
    )

    /**
     * Debug builds: every mode, every value CONF allows — written exactly like the settings screen does it, read back,
     * mismatches logged («САМОПРОВЕРКА ОШИБКА»). The user's values and mode are restored at the end.
     */
    fun selfTest() {
        val c = conf
        if (!debuggable || selfTestRunning || c == null || !session.hasControl || settingBusy != null) return
        selfTestRunning = true
        settingBusy = "selftest"
        scope.launch {
            val problems = mutableListOf<String>()
            var checks = 0
            val startMode = settings?.mode ?: runCatching { session.readSettings() }.getOrNull()?.mode
            try {
                for ((mode, m) in SettingCodes.modes) {
                    message = tr("Самопроверка: %s…", "Self-test: %s…").format(mode.lowercase())
                    if (!switchMode(m)) {
                        problems += "$mode: режим не включился"
                        continue
                    }
                    val original = session.readSettings() ?: continue
                    if (original.mode != mode) {
                        problems += "$mode: после переключения камера в ${original.mode}"
                        continue
                    }
                    log("самопроверка $mode: исходные ${original.values}")
                    for (param in SELF_TEST_PARAMS) {
                        if (!c.supports(mode, param) || !shown(mode, param)) continue
                        var cur = session.readSettings() ?: break
                        val options = optionsFor(c, mode, param, cur.values).filter { offered(param, it) && encodable(param, it) }
                        for (value in options) {
                            touch() // the idle timer must not drop the link mid-test
                            if (locked(param, cur.values)) break
                            if (sameValue(param, currentValue(param, cur.values), value)) continue
                            // An earlier value of the same setting may have changed what is allowed now.
                            if (value !in optionsFor(c, mode, param, cur.values)) continue
                            checks++
                            val ok = writeSetting(param, value, cur)
                            delay(250)
                            cur = session.readSettings() ?: break
                            var read = currentValue(param, cur.values)
                            if (ok == true && !sameValue(param, read, value)) {
                                delay(1_000) // slow to apply (portrait…) is not the same as ignored
                                cur = session.readSettings() ?: break
                                read = currentValue(param, cur.values)
                                if (sameValue(param, read, value)) log("самопроверка: $mode $param=$value применилось с задержкой")
                            }
                            if (ok != true || !sameValue(param, read, value)) {
                                problems += "$mode $param=$value: ответ $ok, прочитано $read"
                                log("САМОПРОВЕРКА ОШИБКА: ${problems.last()}")
                            }
                        }
                    }
                    restoreSettings(mode, original, problems)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problems += "сбой: ${e.message}"
                log("самопроверка: ${e.message}")
            } finally {
                runCatching {
                    startMode?.let { SettingCodes.modes[it] }?.let { switchMode(it) }
                    session.readSettings()?.let(::showSettings)
                }
                log("самопроверка: проверок $checks, ошибок ${problems.size}" + problems.joinToString("") { "\n  $it" })
                message = tr(
                    "Самопроверка: проверок %s, ошибок %s (подробности в журнале)",
                    "Self-test: %s checks, %s errors (details in the log)",
                ).format(checks, problems.size)
                settingBusy = null
                selfTestRunning = false
            }
        }
    }

    private suspend fun switchMode(m: SettingCodes.Mode): Boolean {
        val ok = if (m.photoSub != null) {
            session.writeOption(SettingCodes.OPT_PHOTO_SUB_MODE, m.photoSub.toLong())
        } else {
            session.writeOption(SettingCodes.OPT_VIDEO_SUB_MODE, m.videoSub!!.toLong())
        }
        delay(600)
        return ok
    }

    /** Writes back what the self-test changed in [mode] (two passes: some values need others restored first). */
    private suspend fun restoreSettings(mode: String, original: CamSettings, problems: MutableList<String>) {
        repeat(2) {
            for (param in SELF_TEST_PARAMS) {
                // Locked values (e.g. the shutter the camera remembers in auto) must not be written back.
                if (locked(param, original.values)) continue
                val want = currentValue(param, original.values) ?: continue
                val cur = session.readSettings() ?: return
                if (sameValue(param, currentValue(param, cur.values), want)) continue
                writeSetting(param, want, cur)
                delay(250)
            }
        }
        val after = session.readSettings() ?: return
        val left = SELF_TEST_PARAMS.filter { p ->
            !locked(p, original.values) &&
                currentValue(p, original.values)?.let { !sameValue(p, currentValue(p, after.values), it) } == true
        }
        if (left.isNotEmpty()) {
            problems += "$mode: не восстановлено " +
                left.joinToString { "$it=${currentValue(it, after.values)} (было ${currentValue(it, original.values)})" }
        }
    }

    /** Debug builds, mapping settings: logs every camera field that changed since the previous ⟳ (read-only). */
    fun debugSnapshot(functionModes: List<Int>? = null) {
        if (!debuggable || snapshotJob?.isActive == true || !session.hasControl) return
        touch()
        snapshotJob = scope.launch {
            message = "Снимок настроек…"
            // Video 7 / Pure 27 (verified); photo candidates by the FunctionMode enum: single 6, burst 5, interval 3, starlapse 18.
            // Real modes (others echo VIDEO_NORMAL): timelapse 2, interval 3, burst 5, photo 6, timeshift 12,
            // FreeFrame 16, loop 17, starlapse 18, slow motion 21, Pure 27; the narrow scan reads more field numbers.
            val fms = functionModes ?: listOf(7, 27, 6, 5, 3, 18, 2, 12, 16, 17, 21)
            val snap = runCatching { session.snapshot(fms, if (functionModes == null) 300 else 100) }.onFailure { log("снимок: ${it.message}") }.getOrNull()
                ?: return@launch
            // Static noise (calibration strings, card space, temperature) is left out of the diff.
            val noisy = setOf("o.9", "o.19", "o.20.2", "o.158.2", "o.77") + snap.keys.filter { it.startsWith("p") && it.endsWith(".41") }
            val prev = lastSnapshots[fms]?.filterKeys { it !in noisy }
            if (prev == null) {
                log("снимок (${snap.size}): $snap")
            } else {
                val diff = (prev.keys + snap.keys).filter { it !in noisy && prev[it] != snap[it] }.sorted()
                    .joinToString("; ") { "$it: ${prev[it]} → ${snap[it]}" }
                log("снимок, изменилось: ${diff.ifEmpty { "ничего" }}")
            }
            lastSnapshots[fms] = snap
            message = "Настройки перечитаны с камеры"
        }
    }

    private suspend fun loadFiles() {
        val list = try {
            session.files()?.also { refreshDownloaded() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("file list failed: ${e.message}")
            null
        }
        if (list == null) {
            message = tr("Не удалось получить список файлов", "Couldn't get the file list")
            return
        }
        files = list
        // The marks of files the camera listed but that weren't on the card: a fresh listing asks again.
        missingFiles = emptySet()
        noLrv = emptySet()
        if (reportTimeShift) {
            reportTimeShift = false
            // The new TimeShift file: its real length (sped-up parts are as short as Auto chose to make them).
            list.filter { it.kind == MediaKind.VIDEO }.maxByOrNull { it.name }?.durationSec?.let {
                message = tr("TimeShift: видео ", "TimeShift: video ") + formatDuration(it)
            }
        }
        selected.keys.retainAll(list.map { it.name }.toSet())
        fillMissingSizes(list)
    }

    /** The listing has no size for some files (RAW .dng): ask the HTTP server, one by one, and patch the list. */
    private fun fillMissingSizes(list: List<CameraFile>) {
        val missing = list.filter { (it.size ?: 0L) <= 0L }
        if (missing.isEmpty()) return
        scope.launch {
            val sizes = mutableMapOf<String, Long>()
            for (f in missing) {
                if (conn != ConnState.Connected) return@launch
                // The Wi-Fi link may vanish between the check and the request (link getter throws then).
                runCatching { session.fileSize(f) }.getOrNull()?.let { sizes[f.uri] = it }
            }
            if (sizes.isNotEmpty()) files = files.map { f -> sizes[f.uri]?.let { f.copy(size = it) } ?: f }
            log("размеры по HEAD: ${sizes.size} из ${missing.size}")
        }
    }

    private suspend fun refreshDownloaded() {
        downloaded = withContext(Dispatchers.IO) { Downloader.downloadedNames(app) }
    }

    /**
     * Bluetooth (and Wi-Fi for [needWifi]) must be on. Otherwise the UI shows what to switch on
     * and [retry] runs once it is — no need to press «Подключиться» again.
     */
    private fun radiosReady(needWifi: Boolean, retry: () -> Unit): Boolean {
        refreshRadios()
        val ok = radios.bluetooth && (radios.wifi || !needWifi)
        afterRadios = if (ok) null else retry
        if (!ok) log("ждём: Bluetooth ${radios.bluetooth}, Wi-Fi ${radios.wifi}")
        return ok
    }

    /** The UI shows the Bluetooth / Wi-Fi prompt only while a connection waits for it. */
    val waitingForRadios: Boolean get() = afterRadios != null && (!radios.bluetooth || !radios.wifi)

    private fun refreshRadios() {
        val current = PhoneRadios.check(app)
        if (!radios.vpn && current.vpn) vpnHintHidden = false
        radios = current
    }

    fun disconnect() {
        if (isLinked) log("отключение от камеры (Wi-Fi и Bluetooth)")
        ecoRecording = false
        afterRadios = null
        linkJob?.cancel()
        linkJob = null
        downloadJob?.cancel()
        detachLive()
        session.disconnect()
        files = emptyList()
        selected.clear()
        capture = null
        recordStartedAt = null
        timeShiftNormal = null
        reportTimeShift = false
        settings = null // battery, card, mode: re-read on the next connection, never shown stale
        conn = ConnState.Idle
        if (setup is ConnState.Working) setup = ConnState.Idle
    }

    // ---------- recording ----------

    /** Wakes the camera over BLE if needed (no Wi-Fi) and starts recording; ~4 s from a powered-off camera. */
    fun startRecording() = recordAction(start = true)

    fun stopRecording() = recordAction(start = false)

    fun toggleRecording() = if (capture?.recording == true) stopRecording() else startRecording()

    /** Home-screen shortcut «Начать запись»: no auto-connect over Wi-Fi, straight to recording. */
    fun onRecordShortcut() {
        autoConnected = true
        tab = Tab.CAMERA
        startRecording()
    }

    /** New capture status; the end of a recording counts as activity, so the release timer starts from there. */
    private fun updateCapture(status: CaptureStatus) {
        if (capture?.recording == true && !status.recording) {
            touch()
            if (ecoRecording) {
                // The camera brings its access point back after the stop (~20 s): join it again.
                ecoRecording = false
                if (conn == ConnState.Remote) scope.launch { connect() }
            }
            // The new file's length needs the file list (Wi-Fi); stopped on the camera, the list is loaded here
            // (a stop from the app loads it itself).
            if (capture?.state == CaptureStatus.TIMESHIFT && conn == ConnState.Connected) {
                reportTimeShift = true
                if (!recordBusy) scope.launch { loadFiles() }
            }
        }
        capture = status
        val now = SystemClock.elapsedRealtime()
        if (!status.recording) {
            recordStartedAt = null
            shownSeconds = 0
            paused = false
        } else if (recordStartedAt == null) {
            // A recording seen for the first time (started now, or joined — maybe paused): the camera's time.
            shownSeconds = 0
            recordStartedAt = now - status.seconds * 1000L - 500
            paused = status.paused
            if (paused) pausedAt = now
        } else {
            applyPause(status.paused)
            if (!paused) {
                // The camera's seconds are whole (true time is s…s+1): re-anchor only when the phone clock drifts out.
                val shown = (now - recordStartedAt!!) / 1000.0
                if (shown < status.seconds - 0.2 || shown > status.seconds + 1.5) {
                    recordStartedAt = now - status.seconds * 1000L - 500
                }
            }
        }
        if (status.state != CaptureStatus.TIMESHIFT) timeShiftNormal = null
    }

    /**
     * Bluetooth dropped (camera out of range, battery empty…): the recording state can't be followed any more, so it
     * is dropped — a stale «recording» would keep the notification, the locks and the link forever.
     */
    private fun onControlLost() {
        if (conn == ConnState.Remote) {
            log("Bluetooth-связь с камерой потеряна")
            disconnect()
            conn = ConnState.Failed(Phrase("Связь с камерой потеряна", "Lost the link to the camera"))
        } else if (capture != null) {
            capture = null
            recordStartedAt = null
            timeShiftNormal = null
        }
    }

    /** The last capture status request failed (logged once, until one succeeds again). */
    private var statusFailed = false

    /** Capture status and, in a TimeShift recording, its speed (switchable on the camera too). */
    private suspend fun followCapture() {
        val status = runCatching { session.captureStatus() }.getOrNull()
        if (status == null) {
            if (!statusFailed) log("статус записи: нет ответа")
            statusFailed = true
            return
        }
        statusFailed = false
        updateCapture(status)
        if (status.state != CaptureStatus.TIMESHIFT) return
        val normal = runCatching { session.timeShiftNormal() }.getOrNull() ?: return
        if (capture?.state == CaptureStatus.TIMESHIFT && SystemClock.elapsedRealtime() - speedSwitchedAt >= 2_000) {
            timeShiftNormal = normal
        }
    }

    /** Economy recording (after the user's confirmation): see [ecoRecording]. */
    fun startEcoRecording() {
        if (capture?.recording != true || conn != ConnState.Connected) return
        touch()
        log("экономия: трансляция и Wi-Fi камеры отключены до конца записи, остаётся Bluetooth")
        ecoRecording = true
        pauseLive()
        session.closeWifi()
        conn = ConnState.Remote
    }

    /** A photo during a video recording is allowed now (CONF `shoot_on_video`: Video, Loop, FreeFrame, Toddler Titan,
     * not at every resolution / field of view). */
    val canShootOnVideo: Boolean
        get() {
            if (capture?.recording != true) return false
            val s = settings ?: return false
            val mode = s.mode ?: return false
            // Not at zoom ×2 (the camera refuses; CONF doesn't say so).
            if (s.values["undamage_zoom"] == "true" || s.values["damage_zoom"] == "true") return false
            return conf?.allowed(mode, "shoot_on_video", s.values)?.contains("true") == true
        }

    var photoBusy by mutableStateOf(false)
        private set

    /** The running recording is paused (tracked here: set by the app's own toggle, cleared when it ends). */
    var paused by mutableStateOf(false)
        private set

    /** Pause is offered in the modes whose CONF lists `pause_in_video` (Video, Pure, Toddler Titan, slow motion…). */
    val canPause: Boolean
        get() = capture?.recording == true && settings?.mode?.let { conf?.supports(it, "pause_in_video") } == true

    /** When the pause began (phone clock): the timer stands still meanwhile. */
    private var pausedAt = 0L

    /** The highest time shown in this recording: corrections never make it step back. Reset per recording. */
    private var shownSeconds = 0

    /** Paused ↔ running: the timer stands still while paused and goes on from the same second. */
    private fun applyPause(now: Boolean) {
        if (now == paused) return
        paused = now
        if (now) {
            pausedAt = SystemClock.elapsedRealtime()
        } else {
            recordStartedAt = recordStartedAt?.let { it + (SystemClock.elapsedRealtime() - pausedAt) }
        }
    }

    /** The state itself comes from the camera's 8208 ([CameraSession.onCapturePhase]). */
    fun togglePause() = recordingAction(if (paused) tr("Запись продолжена", "Recording resumed") else tr("Пауза", "Paused")) {
        session.togglePause()
    }

    /** Marks during any video recording (Pure Video included). */
    val canMark: Boolean get() = capture?.recording == true

    fun markHighlight() = recordingAction(tr("Отметка поставлена", "Highlight marked")) {
        session.markHighlight(recordSeconds(SystemClock.elapsedRealtime()) * 1000L)
    }

    private fun recordingAction(done: String, action: suspend () -> Boolean) {
        if (photoBusy || !session.hasControl) return
        touch()
        photoBusy = true
        scope.launch {
            try {
                message = if (action()) done else tr("Камера не выполнила команду", "The camera didn't do it")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("recording action: ${e.message}")
                message = tr("Ошибка: ", "Error: ") + e.message
            } finally {
                photoBusy = false
            }
        }
    }

    /** TAKE_PICTURE while the camera records: the recording goes on, a photo file appears next to the video. */
    fun takePhotoWhileRecording() {
        if (photoBusy || !session.hasControl) return
        touch()
        photoBusy = true
        scope.launch {
            try {
                val refusal = session.takePicture()
                message = when {
                    // Code 200 is not a promise: with a card it can't write the camera may still send a file uri —
                    // the storage state is what tells the truth (measured on an unusable card, 05.11).
                    refusal == null && cardUnwritable() ->
                        (cardMessage(cardState) ?: cardMessage(CardState.NO_CARD))?.text
                            ?: tr("Камера не сделала снимок", "The camera didn't take the photo")
                    refusal == null -> tr("Фото снято", "Photo taken")
                    refusal.isNotEmpty() -> cameraRefusal(refusal)
                    else -> tr("Камера не сделала снимок", "The camera didn't take the photo")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("photo while recording: ${e.message}")
                message = tr("Ошибка: ", "Error: ") + e.message
            } finally {
                photoBusy = false
            }
        }
    }

    /** TimeShift during a recording: Auto (sped up) ↔ normal speed, like the camera's own switch. */
    fun toggleTimeShiftSpeed() {
        val current = timeShiftNormal ?: return
        if (speedBusy) return
        touch()
        speedBusy = true
        scope.launch {
            try {
                if (session.setTimeShiftNormal(!current)) {
                    speedSwitchedAt = SystemClock.elapsedRealtime()
                    timeShiftNormal = !current
                } else {
                    message = tr("Камера не переключила скорость", "The camera didn't switch the speed")
                }
            } finally {
                speedBusy = false
            }
        }
    }

    /** Self-timer seconds left before a photo (the camera applies its timer only to its own button). */
    var countdown by mutableStateOf<Int?>(null)
        private set
    private var recordJob: Job? = null

    private fun recordAction(start: Boolean) {
        // The shutter during a countdown cancels it.
        if (countdown != null) {
            recordJob?.cancel()
            message = tr("Таймер отменён", "Timer cancelled")
            return
        }
        if (recordBusy || conn is ConnState.Working || setup is ConnState.Working) return
        if (!session.hasControl && !radiosReady(needWifi = false) { recordAction(start) }) return
        touch()
        recordBusy = true
        recordJob = scope.launch {
            try {
                if (!session.hasControl) {
                    conn = ConnState.Working(Phrase("Подключение…", "Connecting…"))
                    val error = session.connectControl { step -> scope.launch { conn = ConnState.Working(step) } }
                    if (error != null) {
                        session.disconnect()
                        conn = ConnState.Failed(error)
                        return@launch
                    }
                    conn = ConnState.Remote
                }
                // Photo / burst: the shutter takes a picture; other modes (incl. interval, starlapse) record.
                if (start && settings == null) session.readSettings()?.let(::showSettings)
                val picture = start && settings?.mode?.let { SettingCodes.modes[it] }?.takesPicture == true
                // TAKE_PICTURE fires at once even with the camera's self-timer set: count down here instead.
                val timer = if (picture) settings?.values?.get("photography_self_timer")?.toIntOrNull() ?: 0 else 0
                for (left in timer downTo 1) {
                    countdown = left
                    delay(1_000)
                }
                countdown = null
                val ok = when {
                    // The camera answers 200 whatever happens: its own words and the storage state tell the truth.
                    picture -> when (val refusal = session.takePicture()) {
                        null -> if (cardUnwritable()) {
                            // The state may still be on its way (another channel): fall back to the no-card wording.
                            message = (cardMessage(cardState) ?: cardMessage(CardState.NO_CARD))?.text
                            false
                        } else {
                            true
                        }
                        "" -> {
                            message = tr("Камера не сделала снимок", "The camera didn't take the photo")
                            false
                        }
                        else -> {
                            message = cameraRefusal(refusal)
                            false
                        }
                    }
                    start -> session.startRecording()
                    else -> session.stopRecording()
                }
                if (!ok) {
                    message = when {
                        picture -> tr("Камера не сделала снимок", "The camera didn't take the photo")
                        start -> tr("Камера не начала запись", "The camera didn't start recording")
                        else -> tr("Камера не остановила запись", "The camera didn't stop recording")
                    }
                } else if (picture) {
                    message = tr("Снято", "Taken")
                }
                session.captureStatus()?.let(::updateCapture)
                // The new file shows up in the list.
                if ((picture || !start) && ok && conn == ConnState.Connected) loadFiles()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("record failed: ${e.message}")
                message = tr("Ошибка: ", "Error: ") + e.message
            } finally {
                countdown = null
                recordBusy = false
            }
        }
    }

    // ---------- shooting settings ----------

    /** Downloads /CONF over Wi-Fi when there is no cached copy yet (it only changes with firmware updates). */
    private suspend fun loadConf() {
        if (conf != null) return
        val text = try {
            session.fetchConf()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("CONF не загружен: ${e.message}")
            return
        }
        val parsed = runCatching { CameraConf(text) }.onFailure { log("CONF: ${it.message}") }.getOrNull() ?: return
        withContext(Dispatchers.IO) { runCatching { confFile.writeText(text) } }
        conf = parsed
        log("CONF: режимов ${parsed.modes.size}")
    }

    /**
     * Storage notifications: the card's state (8198), its sizes (8290) and why a capture was refused (8201 —
     * 2 no card, 11 can't write). The camera's own screen warns the moment the card goes bad; so does the message
     * here, once per change (the camera keeps repeating the same state while the trouble lasts).
     */
    private fun onStorageEvent(event: StorageEvent) {
        event.state?.let { state ->
            val changed = state != cardState
            cardState = state
            if (changed) cardMessage(state)?.let { message = it.text }
        }
        // Sizes straight from the camera (an 8290 follows every recording): no extra request, no stale numbers.
        event.totalBytes?.let { total ->
            settings = settings?.let { s ->
                val c = s.card
                s.copy(
                    card = CardInfo(
                        totalBytes = total,
                        freeBytes = event.freeBytes ?: c?.freeBytes ?: 0,
                        reserveBytes = event.reserveBytes ?: c?.reserveBytes ?: 0,
                        videoSecondsLeft = c?.videoSecondsLeft,
                        photosLeft = c?.photosLeft,
                    ),
                )
            }
        }
        event.stopReason?.let { reason -> stopMessage(reason)?.let { message = it.text } }
        // The card came in or went out (or its state changed): the camera re-scans it — take the fresh listing.
        if (event.mediaChanged || event.state != null) scheduleListRefresh()
    }

    /** A card insertion comes as a burst of signals: wait it out, then re-list. Cancelled by the next signal. */
    private var cardJob: Job? = null

    private fun scheduleListRefresh() {
        if (conn != ConnState.Connected) return // the list needs Wi-Fi
        cardJob?.cancel()
        cardJob = scope.launch {
            delay(2_000)
            if (conn == ConnState.Connected && !recordBusy && settingBusy == null) {
                log("карта сменилась: перечитываю список файлов")
                runCatching { loadFiles() }
            }
        }
    }

    /** True when the camera can't write at all — a «full» card still takes photos, so it is not here. */
    private fun cardUnwritable(): Boolean =
        cardState == CardState.NO_CARD || cardState == CardState.UNUSABLE || cardState == CardState.WRITE_ERROR ||
            // A fresh start with a bad card: the state is unknown (the camera sends 8198 only on a change), but
            // zero sizes mean the card isn't usable — an empty formatted card still reports its size.
            (cardState == CardState.OK && settings?.card?.totalBytes == 0L)

    /** A file that is listed but not on the card: say so instead of opening a black screen. */
    fun missingFileMessage() {
        message = tr(
            "Камера показывает этот файл, но на карте его нет — возможно, карту меняли. Обновите список или вставьте ту карту.",
            "The camera lists this file, but it isn't on the card — the card may have been changed. Refresh the list or insert that card.",
        )
    }

    /**
     * The camera's files the phone hasn't got yet — without those the camera only *lists* (a stale index after a card
     * swap): a file that isn't on the card can't be downloaded, so it must not swell the counter or the selection.
     */
    val notDownloadedCount: Int by derivedStateOf {
        visibleFiles.count { !it.isOnPhone && it.name !in downloaded && it.name !in missingFiles }
    }

    /**
     * Marks a file the camera lists but that answers HTTP 404 (its index keeps entries of another card after a swap).
     * The tile then says «нет на карте»; called from a failed thumbnail, a failed photo fetch and a player error.
     */
    fun markMissing(name: String) {
        if (name in missingFiles) return
        missingFiles = missingFiles + name
        log("файл «$name» есть в списке камеры, но на карте его нет")
    }

    /** Manual and automatic checks share an in-flight request. */
    private var updateRequest: Deferred<List<UpdateInfo>?>? = null
    private var automaticUpdateJob: Job? = null

    /** A manual check bypasses the schedule and the reminder preferences. */
    fun checkUpdate() {
        scope.launch { checkForUpdate(manual = true) }
    }

    /** Returns false if GitHub could not be reached, so the startup check can retry. */
    private suspend fun checkForUpdate(manual: Boolean = false): Boolean {
        val prefs = app.getSharedPreferences("update", 0)
        if (manual) message = tr("Проверяю обновление…", "Checking for updates…")
        val request = updateRequest ?: scope.async { UpdateCheck.fetch() }.also { updateRequest = it }
        val releases = try {
            request.await()
        } finally {
            if (updateRequest === request && request.isCompleted) updateRequest = null
        }
        if (releases == null) {
            if (manual) message = tr(
                "Не удалось проверить обновление — нужен интернет.",
                "Couldn't check for updates — the internet is needed.",
            )
            return false
        }
        val current = appVersion
        val found = UpdateCheck.best(releases, current, UpdateCheck.isAlpha(current))
        when {
            found == null -> if (manual) message = tr(
                "Обновлений нет — у вас последняя версия.",
                "No updates — you're on the latest version.",
            )
            !manual && !UpdateCheck.shouldOfferAutomatically(
                found.tag,
                skippedTag = prefs.getString("skip", null),
                deferredTag = prefs.getString("deferred_tag", null),
                deferredUntil = prefs.getLong("deferred_until", 0L),
                now = System.currentTimeMillis(),
            ) -> Unit
            else -> update = found
        }
        return true
    }

    /** «Позже»: defer this version for a day. */
    fun dismissUpdate() {
        update?.let { info ->
            app.getSharedPreferences("update", 0).edit()
                .putString("deferred_tag", info.tag)
                .putLong("deferred_until", System.currentTimeMillis() + 24 * 3_600_000L)
                .apply()
        }
        update = null
    }

    /** «Не напоминать»: this version never pops up by itself again. */
    fun skipUpdate(tag: String) {
        app.getSharedPreferences("update", 0).edit().putString("skip", tag).apply()
        update = null
    }

    /** What to tell about a card state (null for OK/UNKNOWN: the chip on the picture speaks for itself). */
    private fun cardMessage(state: CardState): Phrase? = when (state) {
        CardState.NO_CARD -> Phrase("Нет SD-карты — вставьте её в камеру.", "No SD card — insert one into the camera.")
        CardState.UNUSABLE -> Phrase(
            "Камера не принимает карту — проверьте её или отформатируйте в камере.",
            "The camera can't use this card — check it or format it in the camera.",
        )
        CardState.WRITE_ERROR -> Phrase("Ошибка записи на карту — проверьте её.", "A card write error — check the card.")
        CardState.FULL -> Phrase("Карта заполнена — запись невозможна.", "The card is full — recording isn't possible.")
        else -> null
    }

    /** The 8201 stop reason (2 no card, 11 can't write — a full or an unusable card) as the user sees it. */
    private fun stopMessage(reason: Int): Phrase? = when (reason) {
        2 -> cardMessage(CardState.NO_CARD)
        Proto.STOP_REASON_CANNOT_WRITE -> cardMessage(cardState)
            ?: Phrase("Камера не смогла записать — проверьте карту.", "The camera couldn't write — check the card.")
        else -> null
    }

    /** The camera's own refusal inside a reply («No SD card»): the known ones get our wording, others go as they are. */
    private fun cameraRefusal(words: String): String = when {
        words.contains("SD") || words.contains("card", ignoreCase = true) ->
            (cardMessage(cardState) ?: cardMessage(CardState.NO_CARD))?.text ?: words
        else -> words
    }

    private fun showSettings(s: CamSettings) {
        if (s != settings) log("настройки: ${s.mode} ${s.values} батарея ${s.batteryPercent}/${s.podBatteryPercent}")
        settings = s
        s.batteryPercent?.let { lastBattery = it to s.charging }
        restartLiveIfShapeChanged(s)
    }

    /** The camera's battery as last read, and whether it was charging: kept after the link goes (settings are not). */
    private var lastBattery: Pair<Int, Boolean>? = null

    /** The camera most likely ran out of battery: at 10 % or less and not charging when last read. */
    private val cameraLikelyFlat: Boolean get() = lastBattery?.let { (percent, charging) -> percent <= 10 && !charging } == true

    private var liveRestartAt = 0L

    /**
     * The camera keeps the stream's frame size until the stream is restarted: after switching to FreeFrame (4:3) or
     * 2.35:1 the picture would stay 16:9. When the recording's shape and the stream's differ, restart the stream.
     */
    private fun restartLiveIfShapeChanged(s: CamSettings) {
        if (liveDecoder == null || conn != ConnState.Connected || !liveSizeKnown) return
        val res = (if (s.mode?.let { SettingCodes.modes[it]?.photo } == true) s.values["photo_resolution"] else s.values["record_resolution"])
            ?.split('_')?.mapNotNull { it.toIntOrNull() } ?: return
        if (res.size < 2 || res[1] == 0) return
        val want = res[0].toFloat() / res[1]
        if (kotlin.math.abs(want - liveAspect) / want < 0.04f) return
        val now = SystemClock.elapsedRealtime()
        if (now - liveRestartAt < 5_000) return // the stream may simply not support that shape: don't loop
        liveRestartAt = now
        val surface = liveSurfaces.lastOrNull() ?: return
        log("трансляция: перезапуск под кадр %.2f (сейчас %.2f)".format(want, liveAspect))
        restartLive(surface)
    }

    fun refreshSettings() {
        if (!session.hasControl) return
        scope.launch {
            if (session.hasWifi) loadConf()
            runCatching { session.readSettings() }
                .onFailure { log("settings read failed: ${it.message}") }
                .getOrNull()
                ?.let(::showSettings)
        }
    }

    /** Switches the shooting mode: video_sub_mode (SET_OPTIONS 41) or photo_sub_mode (40). */
    fun selectMode(mode: String) {
        val m = SettingCodes.modes[mode] ?: return
        applyChange("mode") {
            if (m.photoSub != null) {
                session.writeOption(SettingCodes.OPT_PHOTO_SUB_MODE, m.photoSub.toLong())
            } else {
                session.writeOption(SettingCodes.OPT_VIDEO_SUB_MODE, m.videoSub!!.toLong())
            }
        }
    }

    /**
     * Writes one setting of the current mode ([param] is the CONF name, [value] a CONF value),
     * then re-reads everything: the camera adjusts dependent values itself (e.g. no horizon lock without FlowState).
     */
    fun setSetting(param: String, value: String) {
        val current = settings ?: return
        applyChange(param, param to value) {
            writeSetting(param, value, current) ?: true.also { message = tr("Это значение приложение пока не умеет выставлять", "The app can't set this value yet") }
        }
    }

    /**
     * One setting of the current mode, exactly as the settings screen does it (the self-test uses it too).
     * Returns whether the camera answered OK, or null when the app can't encode this value.
     */
    private suspend fun writeSetting(param: String, value: String, current: CamSettings): Boolean? {
        val mode = current.mode ?: return null
        val m = SettingCodes.modes[mode] ?: return null
        val fm = m.functionMode
        fun pb(build: PbWriter.() -> PbWriter) = PbWriter().build().toByteArray()
        return when {
            // The camera's own menu sets both option 134 and PhotographyOptions 42.
            param == "dark_eis_enable" -> {
                val on = if (value == "true") 1L else 0L
                session.writeOption(SettingCodes.OPT_BLUR_REDUCTION, on, SettingCodes.OPT_BLUR_REDUCTION_TYPE) &&
                    session.writePhotoOptions(fm, mapOf(SettingCodes.DARK_EIS to pb { varint(SettingCodes.DARK_EIS, on) }))
            }
            param == "lapse_time" -> {
                val tm = m.timelapseMode ?: return null
                val ms = value.toDoubleOrNull()?.let { (it * 1000).toLong() }?.takeIf { it > 0 } ?: return null
                session.writeLapse(tm, ms)
            }
            else -> {
                val fields = encode(param, value, current) ?: return null
                // Dependents first, in their own SET: the camera checks a new value against the settings it has *now*.
                val dependents = dependentFixes(mode, current, param, value)
                (dependents.isEmpty() || session.writePhotoOptions(fm, dependents)) && session.writePhotoOptions(fm, fields)
            }
        }
    }
    /**
     * Settings the camera menu itself adjusts when a choice makes them impossible (4K60 → HDR off, Ultrawide →
     * MegaView). A write with an impossible combination is silently ignored by the camera, so the app sends these
     * first: the first value CONF allows (off for switches). Two passes for chains (FOV → horizon lock).
     */
    private fun dependentFixes(mode: String, current: CamSettings, param: String, value: String): Map<Int, ByteArray> {
        val c = conf ?: return emptyMap()
        val values = current.values.toMutableMap().apply { put(param, value) }
        val out = mutableMapOf<Int, ByteArray>()
        if (values["hdr_switch"] == "true" && !c.hdrPossible(mode, values["record_resolution"])) {
            encode("hdr_switch", "false", current)?.let { out.putAll(it); values["hdr_switch"] = "false" }
            log("hdr_switch: true → false (нет HDR при ${values["record_resolution"]})")
        }
        repeat(2) {
            for (dep in DEPENDENT_PARAMS) {
                if (dep == param || !c.supports(mode, dep)) continue
                val now = values[dep] ?: continue
                val allowed = c.allowed(mode, dep, values)
                if (allowed.isEmpty() || now in allowed) continue
                val pick = if ("false" in allowed) "false" else allowed.firstOrNull { encode(dep, it, current) != null } ?: continue
                encode(dep, pick, current)?.let {
                    out.putAll(it)
                    values[dep] = pick
                    log("$dep: $now → $pick (несовместимо с $param=$value)")
                }
            }
        }
        return out
    }

    /** PhotographyOptions fields for one CONF value; null when the app doesn't know how to encode it. */
    private fun encode(param: String, value: String, current: CamSettings): Map<Int, ByteArray>? {
        fun pb(build: PbWriter.() -> PbWriter) = PbWriter().build().toByteArray()
        fun seconds(vararg fields: Int) = fields.associateWith { f -> pb { varint(f, value.toLong()) } }
        /** Both exposure blocks (20 still, 21 video) with the program derived from ISO / shutter like the camera does. */
        fun exposure(iso: Long, shutter: Double): Map<Int, ByteArray> {
            val program = SettingCodes.exposurePrograms.getValue(SettingCodes.programFor(iso, shutter)).toLong()
            val body = PbWriter().varint(1, program).varint(2, iso).double(3, shutter).toByteArray()
            return listOf(SettingCodes.STILL_EXPOSURE, SettingCodes.VIDEO_EXPOSURE).associateWith { f -> pb { bytes(f, body) } }
        }
        val iso = current.values["exposure_iso"]?.toLongOrNull() ?: 0L
        val shutter = current.values["exposure_shutter_speed"]?.let(SettingCodes::shutterSeconds) ?: 0.0
        fun burst(params: String, cache: Boolean): Map<Int, ByteArray>? {
            val (shots, secs) = params.split('/').map { it.toLongOrNull() ?: return null }
            val cached = if (cache) SettingCodes.burstCacheFrames[params] ?: return null else 0
            return with(SettingCodes) {
                mapOf(
                    BURST_COUNT to pb { varint(BURST_COUNT, shots) },
                    BURST_SECONDS to pb { varint(BURST_SECONDS, secs) },
                    BURST_CACHE_FRAMES to pb { varint(BURST_CACHE_FRAMES, cached.toLong()) },
                    BURST_CACHE to pb { varint(BURST_CACHE, if (cache) 1 else 0) },
                )
            }
        }
        fun bool(field: Int) = mapOf(field to pb { varint(field, if (value == "true") 1 else 0) })
        fun code(field: Int, map: Map<String, Int>): Map<Int, ByteArray>? =
            map[value]?.let { c -> mapOf(field to pb { varint(field, c.toLong()) }) }
        return with(SettingCodes) {
            when (param) {
                "record_resolution" -> code(RESOLUTION, resolutions)
                "fov_type" -> code(FOV, fov)
                "flowstate_level" -> code(FLOWSTATE, flowstate)
                "sharpness_level" -> code(SHARPNESS, sharpness)
                "filter_mode" -> code(FILTER, filter)
                "metering_mode" -> code(METERING, metering)
                "white_balance" -> mapOf(WHITE_BALANCE to pb { varint(WHITE_BALANCE, value.toLong()) })
                "exposure_bias" -> mapOf(EXPOSURE_BIAS to pb { varint(EXPOSURE_BIAS, zigzag(evToTenths(value))) })
                "horizon_lock" -> bool(HORIZON_LOCK)
                "hdr_switch" -> bool(HDR)
                "i_log_switch" -> bool(I_LOG)
                "damage_zoom", "undamage_zoom" -> {
                    val on = value == "true"
                    mapOf(
                        DAMAGE_ZOOM to pb { varint(DAMAGE_ZOOM, if (on) 1 else 0) },
                        ZOOM_SCALE to pb { double(ZOOM_SCALE, if (on) 1.0 else 0.0) },
                    )
                }
                // Manual starts from the current values, or ISO 400 + 1/100 when they are auto.
                "exposure_program" -> if (value == "FULL_AUTO") exposure(0, 0.0)
                    else exposure(iso.takeIf { it > 0 } ?: 400, shutter.takeIf { it > 0 } ?: 0.01)
                // «AUTO_3200»: auto ISO with that maximum (field 24), as the camera menu offers it.
                "exposure_iso" -> if (value.startsWith("AUTO_")) {
                    val limit = value.removePrefix("AUTO_").toLongOrNull() ?: 0
                    exposure(0, shutter) + (ISO_TOP_LIMIT to pb { varint(ISO_TOP_LIMIT, limit) })
                } else {
                    exposure(value.toLongOrNull() ?: 0, shutter)
                }
                "exposure_shutter_speed" -> exposure(iso, shutterSeconds(value))
                "video_iso_top_limit" -> seconds(ISO_TOP_LIMIT)
                "self_portrait_switch_2" -> portrait[value]?.let { (brighten, smooth) ->
                    val body = PbWriter().float(1, if (brighten) 1f else 0f).float(2, if (smooth) 1f else 0f).toByteArray()
                    mapOf(BEAUTY to pb { bytes(BEAUTY, body) })
                }
                "photo_resolution" -> code(PHOTO_RESOLUTION, photoResolutions)
                "raw_capture_type" -> code(RAW_CAPTURE, rawCapture)
                "export_type" -> code(EXPORT_TYPE, exportType)
                "photography_self_timer" -> seconds(SELF_TIMER)
                "record_duration" -> seconds(DURATION, DURATION_2)
                "live_photo_switch" -> mapOf(LIVE_PHOTO to pb { bytes(LIVE_PHOTO, PbWriter().varint(2, if (value == "true") 2 else 1).toByteArray()) })
                "burst_capture_params" -> burst(value, current.values["cache_capture_enable"] == "true")
                "cache_capture_enable" -> current.values["burst_capture_params"]?.let { burst(it, value == "true") }
                else -> null
            }
        }
    }

    /** Writes, then reads back; [expect] (param → value): some (live photo, portrait) show up only ~1–2 s later. */
    private fun applyChange(what: String, expect: Pair<String, String>? = null, write: suspend () -> Boolean) {
        if (settingBusy != null || !session.hasControl) return
        touch()
        settingBusy = what
        scope.launch {
            try {
                val ok = write()
                if (!ok) message = tr("Камера не приняла настройку", "The camera didn't accept the setting")
                delay(300)
                var read = session.readSettings()?.also(::showSettings)
                var tries = 0
                while (ok && expect != null && read != null && read.values[expect.first] != expect.second && ++tries <= 4) {
                    delay(700)
                    read = session.readSettings()?.also(::showSettings)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("setting $what failed: ${e.message}")
                message = tr("Ошибка: ", "Error: ") + e.message
            } finally {
                settingBusy = null
            }
        }
    }

    // ---------- live view ----------

    /** Preview surfaces on screen, latest last (portrait box, full-screen landscape view). */
    private val liveSurfaces = mutableListOf<android.view.Surface>()
    private val liveCommandLock = kotlinx.coroutines.sync.Mutex()

    /**
     * A preview surface appeared (camera tab, full connection): show the stream there. With the stream already
     * running (another view is up) the decoder just moves to this surface — no restart, no black pause.
     */
    fun attachLive(surface: android.view.Surface) {
        liveSurfaces.remove(surface)
        liveSurfaces.add(surface)
        liveDecoder?.let { it.setSurface(surface); return }
        if (conn != ConnState.Connected) return
        // Debug builds keep the first 5 MB of the stream (live.h265, length-prefixed packets) for analysis.
        val debuggable = app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        val dump = if (debuggable) app.getExternalFilesDir(null)?.let { File(it, "live.h265") } else null
        val decoder = newDecoder(surface, dump)
        liveDecoder = decoder
        scope.launch { startLivePreview(decoder, retryStart = true) }
    }

    private suspend fun startLivePreview(decoder: LiveDecoder, retryStart: Boolean) {
        val started = liveCommandLock.withLock {
            if (liveDecoder !== decoder || conn != ConnState.Connected) return
            liveError = null
            liveStartedAt = SystemClock.elapsedRealtime()
            session.startLive(decoder::onPacket)
        }
        if (started && decoder.awaitFirstFrame(2_500L)) return
        if (liveDecoder !== decoder || conn != ConnState.Connected) return
        if (started) {
            log("трансляция: нет первого кадра (${decoder.startupStatus()}), повторяю запрос ключевого кадра")
            liveCommandLock.withLock {
                if (liveDecoder !== decoder || conn != ConnState.Connected) return
                session.requestLiveKeyframe()
            }
            if (decoder.awaitFirstFrame(2_500L)) return
        }
        if (liveDecoder !== decoder || conn != ConnState.Connected) return
        log("трансляция: кадр не появился (${decoder.startupStatus()})")
        val surface = liveSurfaces.lastOrNull()
        if (retryStart && capture?.recording != true && surface != null) {
            restartLive(surface, retryStart = false)
        } else {
            liveError = tr("Камера не начала трансляцию", "The camera didn't start the live view")
            if (started) {
                decoder.awaitFirstFrame()
                if (liveDecoder === decoder) liveError = null
            }
        }
    }

    /** The decoder reported this stream's real size (until then [liveAspect] may be the previous stream's). */
    private var liveSizeKnown = false

    private fun newDecoder(surface: android.view.Surface, dump: File? = null): LiveDecoder {
        liveSizeKnown = false
        return LiveDecoder(surface, ::log, dump) { w, h ->
            scope.launch {
                if (h > 0) liveAspect = w.toFloat() / h
                liveSizeKnown = true
                settings?.let(::restartLiveIfShapeChanged)
            }
        }
    }

    /**
     * The camera restarted its encoder (8234 UPDATE_LIVE_STREAM_PARAMS) after a setting change (live photo, photo
     * mode…). Frames keep coming, but the decoder set up from the first keyframe stays frozen: restart the stream.
     * The 8234 that follows our own StartLiveStream is ignored.
     */
    private fun onLiveParamsChanged() {
        val now = SystemClock.elapsedRealtime()
        if (liveDecoder == null || conn != ConnState.Connected || now - liveStartedAt < 5_000) return
        // During a recording 8234 comes with a zoom (the crop window changes, twice): the official app just keeps
        // the stream; a stop/start then would land in the middle of the camera's work.
        if (capture?.recording == true) return
        val surface = liveSurfaces.lastOrNull() ?: return
        log("камера перезапустила поток (8234): перезапускаю трансляцию")
        restartLive(surface)
    }

    /** When the app last sent StartLiveStream (its own 8234 comes ~1–2 s later). */
    private var liveStartedAt = 0L

    /** Stop, then start again — strictly in this order (two parallel requests may arrive swapped). */
    private fun restartLive(surface: android.view.Surface, retryStart: Boolean = true) {
        val old = liveDecoder ?: return
        val decoder = newDecoder(surface)
        liveDecoder = decoder
        liveStartedAt = SystemClock.elapsedRealtime()
        scope.launch {
            liveCommandLock.withLock {
                if (liveDecoder === decoder && conn == ConnState.Connected) session.stopLive()
            }
            withContext(Dispatchers.IO) { old.release() }
            startLivePreview(decoder, retryStart)
        }
    }

    /** A preview surface is going away: move the picture to the remaining one, or stop the stream. */
    fun detachLive(surface: android.view.Surface) {
        val wasCurrent = liveSurfaces.lastOrNull() == surface
        liveSurfaces.remove(surface)
        val next = liveSurfaces.lastOrNull()
        if (next == null) detachLive() else if (wasCurrent) liveDecoder?.setSurface(next)
    }

    fun detachLive() {
        liveSurfaces.clear()
        pauseLive()
    }

    /** Stops the stream but keeps the screen's surface: [resumeLive] restarts it there. */
    private fun pauseLive() {
        val decoder = liveDecoder ?: return
        liveDecoder = null
        scope.launch { liveCommandLock.withLock { session.stopLive() } }
        scope.launch(Dispatchers.IO) { decoder.release() }
    }

    /** Back from the background with the preview still on screen: restart its stream. */
    private fun resumeLive() {
        if (liveDecoder == null && conn == ConnState.Connected) liveSurfaces.lastOrNull()?.let(::attachLive)
    }

    /** Any user action (tap, scroll, refresh…) postpones the idle disconnect. */
    fun touch() {
        lastActivity = SystemClock.elapsedRealtime()
    }

    internal fun setProjectCameraPlayback(active: Boolean) {
        if (projectPlaybackUsesCamera == active) return
        projectPlaybackUsesCamera = active
        if (!active) touch()
    }

    /**
     * App went to the background (or was closed with Back): the connection is kept for [BACKGROUND_GRACE_MS]
     * — e.g. to look at a downloaded file in the gallery — then released. [CameraService] (foreground service)
     * keeps the process unfrozen meanwhile, otherwise the timer may never fire and the open BLE link / Wi-Fi
     * keep the camera awake all night. Without a link the camera falls asleep by itself ~2.5 min later.
     */
    fun onBackground() {
        uiShown = false
        backgroundSince = SystemClock.elapsedRealtime()
    }

    /** Seconds left before the background disconnect, or null when the app is visible / nothing to release. */
    fun backgroundSecondsLeft(): Int? {
        if (uiShown || !isLinked || isDownloading || isExporting || coverBusy != null || capture?.recording == true) return null
        val since = maxOf(backgroundSince, lastActivity)
        return ((BACKGROUND_GRACE_MS - (SystemClock.elapsedRealtime() - since)) / 1000).toInt().coerceAtLeast(0)
    }

    /** Back in the foreground: reconnect if the background timer dropped the connection. */
    fun onForeground() {
        uiShown = true
        if (automaticUpdateJob == null) {
            automaticUpdateJob = scope.launch {
                UpdateCheck.runAutomaticChecks {
                    snapshotFlow { uiShown }.first { it }
                    checkForUpdate()
                }
            }
        }
        refreshRadios()
        touch()
        resumeLive()
        // Files deleted in the gallery meanwhile lose their «downloaded» tick.
        scope.launch { refreshDownloaded() }
        if (resumeOnForeground && onboarded && !editorOnly) {
            resumeOnForeground = false
            if (resumeControlOnly) reconnectControl() else connect()
        }
    }

    /** BLE control link only (after «разбудить и записать»): restores [ConnState.Remote]. */
    private fun reconnectControl() {
        if (conn is ConnState.Working) return
        if (!radiosReady(needWifi = false, retry = ::reconnectControl)) return
        linkJob = scope.launch {
            conn = ConnState.Working(Phrase("Подключение…", "Connecting…"))
            val error = try {
                session.connectControl { step -> scope.launch { conn = ConnState.Working(step) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("reconnect failed: ${e.message}")
                Phrase("Ошибка: ", "Error: ") + e.message
            }
            if (error != null) {
                session.disconnect()
                conn = ConnState.Failed(error)
            } else {
                conn = ConnState.Remote
                // The old state is kept: a recording that ended meanwhile shows up as an end (release timer…).
                followCapture()
            }
        }
    }

    private fun disconnectIfIdle() {
        if (!isLinked || isDownloading || isExporting || coverBusy != null || keepConnected || recordBusy ||
            (uiShown && (viewing != null || projectPlaybackUsesCamera))) return
        if (capture?.recording == true) {
            // Recording: stay connected (the notification's Stop needs it), but in the background stop the live
            // view — the camera's biggest extra drain. Wi-Fi is kept: mid-recording the camera turns its access
            // point off once the phone leaves, and OPEN_CAMERA_WIFI doesn't bring it back until the stop.
            if (!uiShown && liveDecoder != null && SystemClock.elapsedRealtime() - backgroundSince > 30_000) {
                log("запись идёт, приложение в фоне: трансляция остановлена, связь остаётся")
                pauseLive()
            }
            return
        }
        if (!uiShown) {
            // In the background: grace period from leaving the app or from the end of the last download.
            if (backgroundSecondsLeft() != 0) return
            log("приложение в фоне ${BACKGROUND_GRACE_MS / 60_000} мин: отключаюсь от камеры")
            resumeOnForeground = true
            resumeControlOnly = conn == ConnState.Remote
            disconnect()
            return
        }
        if (SystemClock.elapsedRealtime() - lastActivity < IDLE_VISIBLE_MS) return
        log("idle for ${IDLE_VISIBLE_MS / 1000} s: disconnecting")
        disconnect()
        conn = ConnState.Failed(
            Phrase(
                "Камера отключена, чтобы не разряжаться без дела.\nНажмите «Подключиться».",
                "Disconnected to save the camera's battery.\nTap «Connect».",
            ),
        )
    }

    // ---------- selection ----------

    fun chooseFilter(value: Filter) {
        if (fileProjectId != null) clearSelection()
        fileProjectId = null
        if (value == Filter.CAMERA) {
            listedFiles.filter { it.isOnPhone }.forEach { selected.remove(it.name) }
        }
        filter = value
        touch()
    }

    fun toggle(file: CameraFile) {
        touch()
        if (selected.remove(file.name) == null) selected[file.name] = Unit
    }

    /** Selects all visible files that are not in the gallery yet. */
    fun selectNew() {
        touch()
        // Missing files (a stale index) can't be downloaded: they stay out of «select new» too.
        visibleFiles.filter { !it.isOnPhone && it.name !in downloaded && it.name !in missingFiles }
            .forEach { selected[it.name] = Unit }
    }

    fun clearSelection() = selected.clear()

    // ---------- viewing ----------

    /** File shown in the in-app viewer: still on the camera (the link is kept alive while it is open) or a phone copy. */
    var projectEditorStartMs by mutableStateOf<Long?>(null)
        private set
    private data class ProjectPieceEdit(val projectId: String, val index: Int, val template: ProjectClip,
                                     val clips: List<ProjectClip>)
    private var projectPieceEdit: ProjectPieceEdit? = null
    private var viewedFile by mutableStateOf<CameraFile?>(null)
    var viewing: CameraFile?
        get() = viewedFile
        set(value) {
            viewedFile = value
            projectEditorStartMs = null
            projectPieceEdit = null
        }

    fun viewProjectPiece(clip: ProjectClip): Boolean {
        touch()
        val listed = projectFile(clip.file)
        val file = listed?.takeIf { it.isOnPhone || conn == ConnState.Connected && it.name !in missingFiles }
            ?: localFiles.firstOrNull { it.name == clip.file }
        if (file == null) {
            if (clip.file in missingFiles) missingFileMessage()
            else message = if (conn != ConnState.Connected) {
                tr("Файл недоступен. Если он на камере, подключите её.",
                    "File unavailable. If it is on the camera, connect the camera.")
            } else {
                tr("Файл недоступен. Обновите список файлов.", "File unavailable. Refresh the file list.")
            }
            return false
        }
        val project = seenProject
        val edit = if (file.kind == MediaKind.VIDEO && project?.usesLocalPieceEdits == true) {
            val index = project.clips.indexOfFirst { it === clip }.takeIf { it >= 0 } ?: project.clips.indexOf(clip)
            if (index < 0) return false
            ProjectPieceEdit(project.id, index, clip, listOf(clip))
        } else null
        viewing = file
        if (file.kind == MediaKind.VIDEO) projectEditorStartMs = clip.fromMs
        projectPieceEdit = edit
        return true
    }

    /**
     * A downloaded file opens from the phone even with the camera there: full quality, no Wi-Fi traffic. The item
     * keeps the camera's uri, so a video's marks still come from the camera (they may have been edited there since).
     */
    suspend fun withPhoneCopy(file: CameraFile): CameraFile {
        // A live photo stays the camera's while connected: its clip and the cover choice need the camera.
        if (file.isOnPhone || file.name !in downloaded || (liveClipOf(file) != null && conn == ConnState.Connected)) return file
        val uri = withContext(Dispatchers.IO) { Downloader.galleryUri(app, file.name) } ?: return file
        return file.copy(localUri = uri.toString())
    }

    fun view(file: CameraFile) {
        touch()
        if (file.isOnPhone || conn == ConnState.Connected) viewing = file else message = tr("Чтобы посмотреть файл с камеры, подключитесь", "Connect to view a file from the camera")
    }

    /**
     * One disk cache for camera media, shared by the viewer and the project preview. A project's pieces are many
     * short ranges of the same large files; a cache turns a second viewing (and the next piece) into a local read.
     * 512 MB, LRU: enough for a project without competing with gallery space. The cache is recreated after Settings
     * clears it, so its data source is fetched from here rather than kept in one immutable field.
     */
    private var previewHttpCache: androidx.media3.datasource.cache.SimpleCache? = null

    @Synchronized
    private fun httpPreviewCache(): androidx.media3.datasource.cache.SimpleCache =
        previewHttpCache ?: androidx.media3.datasource.cache.SimpleCache(
            File(app.cacheDir, "project-preview"),
            androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor(512L * 1024L * 1024L),
            androidx.media3.database.StandaloneDatabaseProvider(app),
        ).also { previewHttpCache = it }

    @Synchronized
    private fun releaseHttpPreviewCache() {
        val cache = previewHttpCache ?: return
        previewHttpCache = null
        runCatching { cache.release() }
    }

    /** Player data source for the in-app viewer, or null without the camera Wi-Fi. */
    fun previewSource(): androidx.media3.datasource.DataSource.Factory? =
        session.wifiLink?.let { link ->
            // Only the camera's HTTP source goes through the cache; DefaultDataSource above it still sends content://
            // and file:// to the phone's own readers.
            androidx.media3.datasource.cache.CacheDataSource.Factory()
                .setCache(httpPreviewCache())
                .setUpstreamDataSourceFactory(CameraHttpDataSource.Factory(link))
                // The same path on another camera (the alpha models) must not hit this camera's bytes.
                .setCacheKeyFactory { data ->
                    (session.cameraName ?: "camera") + "|" + data.uri
                }
                .setFlags(androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        }

    // ---------- preview cache: low-resolution copies for the project preview ----------

    private val previewProxyCache = PreviewProxyCache(app, ::log)
    private var previewProxyJob: Job? = null
    private var previewProxyRunKey: String? = null
    /** file key → source URI, so a 10 Hz preview recomposition does no disk lookups for every card. */
    private val previewUriCache = mutableMapOf<String, String>()

    /** Bumped when a copy becomes ready: the preview rebuilds its playlist from the new source. */
    var previewProxyVersion by mutableIntStateOf(0)
        private set

    /** Bytes taken by the low-resolution copies, shown in Settings. */
    var previewCacheUsedBytes by mutableLongStateOf(0L)
        private set

    var previewCacheClearing by mutableStateOf(false)
        private set

    /** Shown while a low-resolution copy is being encoded: null when nothing is being prepared. */
    var previewCacheTask by mutableStateOf<PreviewCacheTask?>(null)
        private set

    /** The source the project preview plays for [file]: its low-resolution copy when ready, else its local original. */
    fun previewPlaybackUri(file: CameraFile): String {
        if (!file.isOnPhone) return previewUrl(file)
        val key = "${file.localUri}|${file.name}|${file.size}|${file.created}"
        previewUriCache[key]?.let { return it }
        val proxy = previewProxyCache.proxyFor(file)
        val uri = proxy?.let { android.net.Uri.fromFile(it).toString() }
            ?: file.localUri ?: file.uri
        previewUriCache[key] = uri
        log(
            if (proxy != null) "предпросмотр ${file.name}: копия 540p"
            else if (file.isOnPhone) "предпросмотр ${file.name}: локальный оригинал (копии нет)"
            else "предпросмотр ${file.name}: LRV камеры",
        )
        return uri
    }

    private fun previewColourRange(file: CameraFile, clip: ProjectClip, look: String) =
        PreviewProxyCache.ColourRange(look, session.cameraName.takeUnless { file.isOnPhone }, clip.fromMs, clip.toMs)

    internal fun colouredPreviewUri(file: CameraFile, clip: ProjectClip, look: String): String? =
        previewProxyCache.colourProxyFor(file, previewColourRange(file, clip, look))
            ?.let { android.net.Uri.fromFile(it).toString() }

    private fun layersPreviewRange(file: CameraFile, clip: ProjectClip, frame: ProjectFrame, background: Int): PreviewProxyCache.ColourRange? {
        if (!clip.hasCompositing) return null
        val layers = clip.compositingLayers()
        val inputs = layers.flatMap { it.visibleLayers() }.map {
            val f = previewFile(it.file) ?: return null
            if (!f.isOnPhone && (conn != ConnState.Connected || f.name in missingFiles)) return null
            listOf(f.name, f.localUri, f.size, f.created, session.cameraName.takeUnless { f.isOnPhone },
                lookKeys[f.name].takeIf { AppPrefs.projectPreviewColour })
        }
        val colour = if (AppPrefs.projectPreviewColour) lookKeys[file.name] else null
        return previewColourRange(file, clip, "layers-v7|${layers.map { it.pictureOnly().toJson().put("motionOffset", it.motionOffsetMs).put("motionDuration", it.motionDurationMs) }}|$inputs|$frame|$background|${clip.framing}|$colour")
    }

    internal fun layersPreviewUri(file: CameraFile, clip: ProjectClip, frame: ProjectFrame, background: Int): String? =
        layersPreviewRange(file, clip, frame, background)?.let { range ->
            previewProxyCache.colourProxyFor(file, range)?.let { android.net.Uri.fromFile(it).toString() }
        }

    private val DIAG_NO_LIVE_LAYERS = false

    private data class LiveLayerAsset(val movie: LayerMovie, val colour: List<ColorStep>)

    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    private fun projectCanvas(clip: ProjectClip, width: Int, height: Int, frame: ProjectFrame, background: Int): ProjectCanvasEffect {
        val layers = clip.videoLayers
        val zones = layers?.zones().orEmpty()
        val split = layers?.layout != null && layers.splitFirstZone == null
        val projectBackdrop = layers?.splitBackground == SplitBackground.PROJECT
        val solid = clip.file == Multicam.GAP_FILE || ProjectSolid.colour(clip.file) != null
        return ProjectCanvasEffect(width, height, background, stretch = solid,
            framing = if (split) layers.baseFraming else clip.framing, defaultFit = frame.fit,
            zone = zones.firstOrNull().takeIf { split } ?: VideoZone(0f, 0f, 1f, 1f),
            backgroundOnly = clip.file == Multicam.GAP_FILE || clip.file == ProjectBranding.PADDING ||
                layers?.splitFirstZone != null && projectBackdrop, cover = split,
            motion = layers?.takeIf { split && it.hasPanelMotion }, originalFraming = clip.framing, projectBackdrop = projectBackdrop)
    }

    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    private suspend fun projectPictureEffects(clip: ProjectClip, width: Int, height: Int, frame: ProjectFrame,
                                              background: Int, preview: Boolean): List<androidx.media3.common.Effect> {
        val base = projectCanvas(clip, width, height, frame, background)
        val effects = buildList {
            for (stack in clip.compositingLayers()) {
                val layerZones = stack.zones()
                for ((slot, layer) in stack.pictureLayers()) {
                    val zone = layerZones[slot]
                    val file = (if (preview) previewFile(layer.file) else projectFile(layer.file)) ?: error(layer.file)
                    val movie = if (file.isOnPhone) {
                        val proxy = if (preview) previewProxyCache.ensure(file) else null
                        val uri = proxy?.let(android.net.Uri::fromFile) ?: android.net.Uri.parse(file.localUri!!)
                        LayerMovie { setDataSource(app, uri, null) }
                    } else {
                        val proxy = if (preview) session.previewUri(file) else file.uri
                        val stream = session.indexSource(file.copy(uri = proxy, size = file.size.takeIf { proxy == file.uri }))
                        LayerMovie { setDataSource(stream) }
                    }
                    val look = if (!preview || AppPrefs.projectPreviewColour) look(file) else null
                    val colour = if (look == null) emptyList() else {
                        val table = if (look.lut && look.strength > 0f && isILog(file)) lut() else null
                        exportEffects(table, look, minOf(file.width ?: height, file.height ?: height)).filterIsInstance<ColorStep>()
                    }
                    add(VideoLayerEffect(movie, layer, stack, zone, colour, maxOf(width, height),
                        slot))
                }
            }
        }
        return listOf(base) + effects
    }

    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    internal suspend fun liveProjectComposition(clips: List<ProjectClip>, frame: ProjectFrame, background: Int,
                                                useColour: Boolean): androidx.media3.transformer.Composition {
        val (w, h) = frame.size()
        // Live layouts redraw several textures per displayed frame. Keep the working canvas compact;
        // precise export and the cached still editor use their own sizes.
        val scale = minOf(1f, 720f / maxOf(w, h))
        val width = (w * scale / 2f).toInt().coerceAtLeast(1) * 2
        val height = (h * scale / 2f).toInt().coerceAtLeast(1) * 2
        log("живой предпросмотр: холст ${width}×${height}")
        val names = clips.flatMap { clip ->
            listOf(clip.file) + clip.compositingLayers().flatMap { style -> style.visibleLayers().map { it.file } }
        }.distinct()
        val files = names.mapNotNull { name -> previewFile(name)?.let { name to it } }.toMap()
        val colours = files.mapValues { (_, file) ->
            val look = if (useColour) look(file) else null
            if (look == null) emptyList() else {
                val table = if (look.lut && look.strength > 0f && isILog(file)) lut() else null
                exportEffects(table, look, minOf(width, height))
            }
        }
        val layerInputs = clips.flatMap { it.compositingLayers().flatMap(VideoLayers::visibleLayers) }.map { it.file }.distinct()
        // DIAGNOSTIC (build 106): no upper-layer decoders, base only — checks whether they cause the cut stalls.
        val assets = if (DIAG_NO_LIVE_LAYERS) emptyMap() else layerInputs.mapNotNull { name ->
            val file = files[name] ?: return@mapNotNull null
            val movie = if (file.isOnPhone) {
                val uri = android.net.Uri.parse(previewPlaybackUri(file))
                LayerMovie { setDataSource(app, uri, null) }
            } else {
                if (conn != ConnState.Connected || name in missingFiles) return@mapNotNull null
                val proxy = session.previewUri(file)
                val source = session.indexSource(file.copy(uri = proxy, size = file.size.takeIf { proxy == file.uri }))
                LayerMovie { setDataSource(source.fork()) }
            }
            name to LiveLayerAsset(movie, colours[name].orEmpty().filterIsInstance<ColorStep>())
        }.toMap()
        var startUs = 0L
        val windows = clips.map { clip ->
            val split = clip.videoLayers?.takeIf { it.layout != null }
            val splitZones = split?.zones().orEmpty()
            val pictures = List(4) { slot ->
                val layer = split?.zoneLayer(slot)
                val asset = layer?.let { assets[it.file] }
                if (split != null && layer != null && asset != null && slot < splitZones.size)
                    LiveLayerPicture(layer, split, splitZones[slot], asset.movie, asset.colour, slot)
                else null
            } + clip.compositingLayers().filter { it.layout == null }.map { style ->
                val layer = style.extra.firstOrNull()
                val asset = layer?.let { assets[it.file] }
                if (layer != null && asset != null) LiveLayerPicture(layer, style, style.zones().first(), asset.movie, asset.colour)
                else null
            }
            LiveLayerWindow(startUs, pictures).also { startUs += clip.durationMs * 1_000L }
        }
        val base = liveBaseClips(clips)
        val canvas = mutableMapOf<LiveBaseGeometry, ProjectCanvasEffect>()
        val sequence = androidx.media3.transformer.EditedMediaItemSequence.Builder(setOf(androidx.media3.common.C.TRACK_TYPE_VIDEO))
        for (clip in base) {
            currentCoroutineContext().ensureActive()
            val file = files[clip.file]
            val still = file == null || clip.role == ProjectClip.Role.STILL
            val uri = if (file == null) offlineStill(offlineFile(clip.file), clip.fromMs) else previewPlaybackUri(file)
            val media = androidx.media3.common.MediaItem.Builder().setUri(uri)
            if (still) media.setImageDurationMs(clip.durationMs)
            else media.setClippingConfiguration(androidx.media3.common.MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(clip.fromMs).setEndPositionMs(clip.toMs).build())
            val effect = if (clip.videoLayers?.hasPanelMotion == true) projectCanvas(clip, width, height, frame, background)
                else canvas.getOrPut(liveBaseGeometry(clip)) { projectCanvas(clip, width, height, frame, background) }
            val effects = colours[clip.file].orEmpty() + effect
            val item = androidx.media3.transformer.EditedMediaItem.Builder(media.build()).setRemoveAudio(true)
                .setDurationUs(if (still) clip.durationMs * 1_000L else clip.toMs * 1_000L)
                .setEffects(androidx.media3.transformer.Effects(emptyList(), effects))
            if (still) item.setFrameRate(30)
            sequence.addItem(item.build())
        }
        return androidx.media3.transformer.Composition.Builder(sequence.build())
            .setEffects(androidx.media3.transformer.Effects(emptyList(), listOf(LiveCompositionLayers(windows, ::log))))
            .build()
    }

    internal fun pickerPlaybackSources(file: CameraFile, includeSample: Boolean = true): List<String> {
        val original = file.localUri
        if (original == null) return listOf(previewUrl(file), previewUrlOf(file)).distinct()
        return listOfNotNull(
            previewProxyCache.proxyFor(file)?.let { android.net.Uri.fromFile(it).toString() },
            previewProxyCache.pickerSampleFor(file)?.takeIf { includeSample }?.let { ready ->
                ready.setLastModified(System.currentTimeMillis())
                android.net.Uri.fromFile(ready).toString()
            },
            original,
        ).distinct()
    }

    internal suspend fun preparePickerSample(file: CameraFile): String? {
        val sample = previewProxyCache.ensure(file, sampleMs = minOf(8_000L, file.durationSec?.times(1000L)
            ?.takeIf { it > 0L } ?: 8_000L)) ?: return null
        withContext(Dispatchers.IO) { previewProxyCache.trim(AppPrefs.previewCacheMb * 1024L * 1024L, sample) }
        return android.net.Uri.fromFile(sample).toString()
    }

    /**
     * Makes low-resolution copies for the project's phone videos while the preview is paused: the current piece first,
     * then the rest. An encoder and the player compete for the same hardware, so playback cancels the work rather than
     * stuttering; the next pause resumes it. Camera files already play their own light copy (LRV) and are skipped.
     */
    fun prepareProjectProxies(p: Project, atMs: Long, paused: Boolean, renderEffects: Boolean = true) {
        if (!paused) {
            previewProxyJob?.cancel()
            previewProxyJob = null
            previewProxyRunKey = null
            previewCacheTask = null
            return
        }
        val ordered = previewProxyOrder(p, atMs)
        val composed = if (renderEffects) ordered.take(24).mapNotNull { (file, clip) ->
            layersPreviewRange(file, clip, p.frame, p.backgroundColour)?.let { Triple(file, clip, it) }
        }.distinct() else emptyList()
        val coloured = if (renderEffects && AppPrefs.projectPreviewColour) ordered.mapNotNull { (file, clip) ->
            if (clip.hasCompositing || file.kind != MediaKind.VIDEO) return@mapNotNull null
            lookKeys[file.name]?.let { file to previewColourRange(file, clip, it) }
        }.distinct() else emptyList()
        val plain = (ordered.map { it.first } + ordered.asSequence().flatMap { (_, clip) ->
            clip.compositingLayers().asSequence().flatMap { it.visibleLayers() }.map { it.file }
        }.distinct().mapNotNull(::previewFile).toList())
            .filter { it.isOnPhone && it.kind == MediaKind.VIDEO }.distinctBy { it.name }
        val count = composed.size + coloured.size + plain.size
        if (count == 0) {
            stopProjectProxies()
            return
        }
        val key = p.id + "|" + plain.joinToString(",") { it.name } + "|" + coloured.hashCode() + "|" + composed.hashCode()
        if (previewProxyJob?.isActive == true && previewProxyRunKey == key) return
        previewProxyJob?.cancel()
        previewProxyRunKey = key
        previewProxyJob = scope.launch {
            // Let the player prepare the first pieces before the encoder starts: they share the phone's hardware.
            delay(1_500)
            try {
                for ((index, request) in composed.withIndex()) {
                    coroutineContext.ensureActive()
                    val (file, clip, range) = request
                    if (previewProxyCache.colourProxyFor(file, range) != null) continue
                    val (w, h) = p.frame.size()
                    val scale = minOf(1f, 960f / maxOf(w, h))
                    val width = (w * scale / 2f).toInt().coerceAtLeast(1) * 2
                    val height = (h * scale / 2f).toInt().coerceAtLeast(1) * 2
                    val look = if (AppPrefs.projectPreviewColour) look(file) else null
                    val effects = look?.let {
                        exportEffects(if (it.lut && isILog(file)) lut() else null, it, minOf(width, height))
                    }.orEmpty()
                    val source = if (file.isOnPhone) null else previewSource() ?: continue
                    previewCacheTask = PreviewCacheTask(index + 1, count)
                    try {
                        previewProxyCache.ensureColour(file, PreviewProxyCache.ColourRender(range,
                            previewPlaybackUri(file), effects + projectPictureEffects(clip, width, height, p.frame,
                                p.backgroundColour, preview = true), source, image = clip.role == ProjectClip.Role.STILL))?.let(::previewProxyReady)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        log("предпросмотр композиции ${file.name}: ${e.message}")
                    }
                }
                for ((index, request) in coloured.withIndex()) {
                    coroutineContext.ensureActive()
                    val (file, range) = request
                    val ready = previewProxyCache.colourProxyFor(file, range)
                    if (ready != null) {
                        ready.setLastModified(System.currentTimeMillis())
                        continue
                    }
                    val look = ColorLook.decode(range.look) ?: continue
                    val iLog = look.lut && look.strength > 0f && isILog(file)
                    val effects = exportEffects(if (iLog) lut() else null, look, 540)
                    if (effects.isEmpty()) continue
                    val source = if (file.isOnPhone) null else previewSource() ?: continue
                    previewCacheTask = PreviewCacheTask(composed.size + index + 1, count)
                    previewProxyCache.ensureColour(file,
                        PreviewProxyCache.ColourRender(range, previewPlaybackUri(file), effects, source))
                        ?.let(::previewProxyReady)
                }
                for ((index, file) in plain.withIndex()) {
                    coroutineContext.ensureActive()
                    if (previewProxyCache.proxyFor(file) != null) {
                        previewProxyCache.touch(file)
                        continue
                    }
                    previewCacheTask = PreviewCacheTask(composed.size + coloured.size + index + 1, count)
                    previewProxyCache.ensure(file)?.let(::previewProxyReady)
                }
            } finally {
                previewCacheTask = null
            }
        }
    }

    private fun previewProxyReady(file: File) {
        previewProxyCache.trim(AppPrefs.previewCacheMb * 1024L * 1024L, file)
        previewUriCache.clear()
        previewProxyVersion++
        refreshPreviewCacheUsage()
    }

    /** The project's phone videos in the order they will be needed: the current piece first, then the rest. */
    private fun previewProxyOrder(p: Project, atMs: Long): List<Pair<CameraFile, ProjectClip>> {
        if (p.clips.isEmpty()) return emptyList()
        val lengths = p.clips.map { it.durationMs }
        var index = 0
        var left = atMs.coerceAtLeast(0L)
        while (index < lengths.lastIndex && left >= lengths[index]) {
            left -= lengths[index]
            index++
        }
        val fromNow = p.clips.drop(index) + p.clips.take(index)
        return fromNow.mapNotNull { clip ->
            val file = previewFile(clip.file)
            file?.takeIf { it.kind == MediaKind.VIDEO || clip.hasCompositing }?.let { it to clip }
        }
    }

    /** Leaving the project: no encoder in the background under a closed screen. */
    fun stopProjectProxies() {
        previewProxyJob?.cancel()
        previewProxyJob = null
        previewProxyRunKey = null
        previewCacheTask = null
    }

    fun refreshPreviewCacheUsage() {
        scope.launch {
            previewCacheUsedBytes = withContext(Dispatchers.IO) { previewProxyCache.bytes() }
        }
    }

    var speechCacheBytes by mutableLongStateOf(0L)
        private set
    var whisperModelBytes by mutableLongStateOf(0L)
        private set
    var speechCacheClearing by mutableStateOf(false)
        private set

    fun refreshSpeechCacheUsage() {
        scope.launch {
            val (results, models) = withContext(Dispatchers.IO) {
                val cache = WhisperTextCache(app.cacheDir)
                cache.trim()
                LocalWhisper.pruneIncompleteDownloads(app)
                cache.bytes() to LocalWhisper.downloadedBytes(app)
            }
            speechCacheBytes = results
            whisperModelBytes = models
        }
    }

    fun clearSpeechCache() {
        if (speechCacheClearing) return
        speechCacheClearing = true
        scope.launch {
            try {
                val (cleared, remaining) = withContext(Dispatchers.IO) {
                    val cache = WhisperTextCache(app.cacheDir)
                    cache.clear() to cache.bytes()
                }
                speechCacheBytes = remaining
                message = if (cleared) tr("Кэш распознавания очищен", "The recognition cache is cleared")
                    else tr("Не удалось очистить кэш распознавания", "Could not clear the recognition cache")
            } finally {
                speechCacheClearing = false
            }
        }
    }

    /** The setting changed: free space now rather than on the next copy. */
    fun trimPreviewCache() {
        scope.launch {
            withContext(Dispatchers.IO) {
                previewProxyCache.trim(AppPrefs.previewCacheMb * 1024L * 1024L)
            }
            previewUriCache.clear()
            refreshPreviewCacheUsage()
        }
    }

    /**
     * Settings → «Очистить кэш превью»: the low-resolution copies and the camera ranges. Saving reads the camera
     * through the same cache, so it waits; originals, projects and saved clips are never touched.
     */
    fun clearPreviewCaches() {
        if (previewCacheClearing) return
        if (download != null || export != null || exportJob?.isActive == true) {
            message = tr("Сейчас нельзя: идёт сохранение", "Not now — a save is running")
            return
        }
        previewCacheClearing = true
        scope.launch {
            try {
                previewProxyJob?.cancelAndJoin()
                previewProxyJob = null
                previewProxyRunKey = null
                previewCacheTask = null
                // Transformer.cancel is asynchronous: give it a moment to let go of the .part file before the
                // directory is deleted (otherwise the encoder can recreate it after the clear).
                delay(500)
                withContext(Dispatchers.IO) {
                    previewProxyCache.clear()
                    releaseHttpPreviewCache()
                    File(app.cacheDir, "project-preview").deleteRecursively()
                }
                previewProxyVersion++
                previewUriCache.clear()
                previewCacheUsedBytes = 0L
                message = tr("Кэш предпросмотра очищен", "The preview cache is cleared")
            } finally {
                previewCacheClearing = false
            }
        }
    }

    fun previewUrl(file: CameraFile): String =
        // The camera's low-res copy is the preview; a video whose .lrv turned out to be gone plays itself.
        if (file.name in noLrv) "http://${CameraTcp.HOST}${file.uri}"
        else "http://${CameraTcp.HOST}${session.previewUri(file)}"

    /**
     * Videos whose low-res `.lrv` answered 404 while the video itself is on the card: play the file itself from then
     * on (the camera's index can keep an `.lrv` that is no longer there — a stale entry after a card swap).
     */
    var noLrv by mutableStateOf<Set<String>>(emptySet())
        private set

    /**
     * The player (or a fetch) hit an HTTP 404: either the whole file is gone — the camera's index keeps entries of
     * another card after a swap — or only its `.lrv` preview. Ask about the file itself: a missing one gets the
     * «нет на карте» mark and a message, a present one is then played as it is.
     */
    fun checkMissing(file: CameraFile) {
        scope.launch {
            val here = runCatching { session.fileAvailable(file.uri) }.getOrDefault(true)
            when {
                !here -> {
                    markMissing(file.name)
                    missingFileMessage()
                }
                file.name !in noLrv -> {
                    log("превью ${file.name}: .lrv нет на карте — играю сам файл")
                    noLrv = noLrv + file.name
                }
            }
        }
    }

    /** Film strip frames: one per piece (its middle), small; null where a frame couldn't be read. */
    suspend fun pieceFrames(file: CameraFile, pieces: List<Highlight>): List<ImageBitmap?> {
        val times = pieces.map { (it.startMs + (it.endMs ?: it.startMs)) / 2 }
        file.localUri?.let { uri ->
            return withContext(Dispatchers.IO) {
                RemoteFrames.local(app, android.net.Uri.parse(uri), times, 320).map { it?.asImageBitmap() }
            }
        }
        if (conn != ConnState.Connected || pieces.isEmpty()) return pieces.map { null }
        return runCatching { session.frames(file, times, 320) }.getOrElse { times.map { null } }.map { it?.asImageBitmap() }
    }

    /** The video's highlight marks for the viewer; empty when there are none or they couldn't be read. */
    suspend fun highlights(file: CameraFile): List<Highlight> {
        // A camera file with a phone copy: the camera's record first (marks edited there after the download).
        val onCard = !file.uri.startsWith(Downloader.PHONE_PREFIX) && !file.isAdded && conn == ConnState.Connected
        val fromCamera = if (onCard) runCatching { session.highlights(file) }.getOrNull() else null
        // Otherwise a downloaded copy keeps the camera's trailer: the same record, read from the end of the file.
        val marks = fromCamera ?: file.localUri?.let { local ->
            withContext(Dispatchers.IO) {
                runCatching {
                    LocalTrailer.read(app, android.net.Uri.parse(local))?.let { t ->
                        t.highlight?.let { Highlights.parse(it, t.firstFrameUs, file.durationSec?.let { s -> (s + 1) * 1000L }) }
                    }
                }.onFailure { log("отметки ${file.name} с телефона: ${it.message}") }.getOrNull()
            }
        }
        return marks.orEmpty()
            .also { if (debuggable) log("отметки ${file.name}: ${it.joinToString { h -> "${h.startMs}" + (h.endMs?.let { e -> "–$e" } ?: "") }}") }
    }

    /** Photo for the viewer, decoded to about screen size (a 50 MP JPEG must not be decoded in full). */
    suspend fun previewPhoto(file: CameraFile, maxSide: Int, software: Boolean = false): ImageBitmap? = withContext(Dispatchers.IO) {
        // A copy on the phone: decoded from there (ImageDecoder also reads RAW .dng where the phone supports it).
        // [software]: pixels in memory, for the colour's GPU steps (a HARDWARE bitmap can't be uploaded as a texture).
        file.localUri?.let { local ->
            return@withContext runCatching {
                val source = android.graphics.ImageDecoder.createSource(app.contentResolver, android.net.Uri.parse(local))
                android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val side = maxOf(info.size.width, info.size.height)
                    var sample = 1
                    while (side / (sample * 2) >= maxSide) sample *= 2
                    decoder.setTargetSampleSize(sample)
                    if (software) decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                }.asImageBitmap()
            }.onFailure { log("просмотр ${file.name} с телефона: ${it.message}") }.getOrNull()
        }
        // A live photo with a frame as its cover: show that (the gallery file), not the camera's photo.
        val bytes = (if (coverReplaced(file)) LiveCover.video(app, file.name)?.let { LiveCover.photoPart(app, it) } else null)
            ?: runCatching { session.fetchFile(session.previewUri(file)) }
                .onFailure {
                    log("просмотр ${file.name}: ${it.message}")
                    // A photo the camera lists but that isn't on the card (its index keeps another card's entries).
                    if (it.message?.contains("HTTP 404") == true) {
                        markMissing(file.name)
                        missingFileMessage()
                    }
                }.getOrNull() ?: return@withContext null
        shownPhoto = file.name to bytes.copyOf(minOf(bytes.size, 256 * 1024)) // the EXIF is at the start
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?.asImageBitmap()
    }

    /** The last camera photo shown in the viewer, for its EXIF in «i» without fetching it again. */
    private var shownPhoto: Pair<String, ByteArray>? = null

    /** The photo as a software ARGB_8888 bitmap within [PHOTO_STILL_SIDE], for its colour drawn by the GPU. */
    suspend fun photoStill(file: CameraFile): Bitmap? = withContext(Dispatchers.IO) {
        val decoded = previewPhoto(file, PHOTO_STILL_SIDE, software = true)?.asAndroidBitmap() ?: return@withContext null
        val argb = if (decoded.config == Bitmap.Config.ARGB_8888) decoded
            else decoded.copy(Bitmap.Config.ARGB_8888, false).also { decoded.recycle() }
        val side = maxOf(argb.width, argb.height)
        if (side <= PHOTO_STILL_SIDE) argb else {
            val k = PHOTO_STILL_SIDE.toFloat() / side
            Bitmap.createScaledBitmap(argb, Math.round(argb.width * k), Math.round(argb.height * k), true).also { argb.recycle() }
        }
    }

    /**
     * «i» in the viewer: what is known about [file] — name, place, size, date; a photo's EXIF (camera, exposure,
     * place); a video's resolution, frame rate, length, bit rate. From the phone's copy when there is one.
     */
    suspend fun fileInfo(file: CameraFile): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val out = mutableListOf<Pair<String, String>>()
        fun add(ru: String, en: String, value: Any?) {
            value?.toString()?.takeIf { it.isNotBlank() }?.let { out += tr(ru, en) to it }
        }
        add("Файл", "File", file.name)
        add("Где", "Where", when {
            file.isAdded -> tr("на телефоне, добавлен в список", "on the phone, added to the list")
            file.isOnPhone -> tr("на телефоне (DCIM/Camera)", "on the phone (DCIM/Camera)")
            else -> tr("на камере", "on the camera")
        })
        add("Дата", "Date", file.created?.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss")))
        // A live photo on the camera is two files (the picture LIV_….jpg and its clip LIV_….mp4): show their total.
        // A copy on the phone is a single Motion Photo that already holds the clip, so its own size is the whole thing
        // (adding the camera's clip again would count the video twice).
        val liveClip = liveClipOf(file)
        val localBytes = if (file.isLivePhoto) file.localUri?.let { uri ->
            runCatching { readLocal(android.net.Uri.parse(uri)) { size, _ -> size } }.getOrNull()?.takeIf { it > 0 }
        } else null
        val sizeBytes = when {
            localBytes != null -> localBytes
            file.size == null -> liveClip?.size
            liveClip?.size == null -> file.size
            else -> file.size!! + liveClip.size!!
        }
        add("Размер", "Size", sizeBytes?.let(::formatSize))
        add("Избранное", "Favorite", if (file.name in favorites) "♥" else null)
        val local = file.localUri?.let(android.net.Uri::parse)
        if (file.kind == MediaKind.VIDEO) {
            // The streams as the file has them (codecs, frame rate, sound): the phone's copy, or the camera's file over
            // Wi-Fi (its index only).
            val streams = runCatching {
                when {
                    local != null -> streamInfo(readLocal(local) { size, read -> Mp4Index.frameRate(size, read) }) { it.setDataSource(app, local, null) }
                    conn == ConnState.Connected -> session.indexSource(file).let { src ->
                        streamInfo(Mp4Index.frameRate(src.getSize()) { at, n -> src.bytes(at, n) }) { it.setDataSource(src) }
                    }
                    else -> null
                }
            }.onFailure { log("сведения ${file.name}: ${it.message}") }.getOrNull()
            if (local != null) {
                val r = android.media.MediaMetadataRetriever()
                try {
                    r.setDataSource(app, local)
                    fun meta(key: Int) = r.extractMetadata(key)
                    val w = meta(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    val h = meta(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    if (w != null && h != null) add("Разрешение", "Resolution", "$w × $h")
                    add("Кадров/с", "Frame rate", streams?.fps ?: meta(android.media.MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull()?.let { "%.2f".format(it) } ?: file.fps)
                    add("Видео", "Video", streams?.video)
                    add("Звук", "Sound", streams?.audio ?: streams?.let { tr("нет", "none") })
                    add("Длительность", "Length", meta(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { formatDuration((it / 1000).toInt()) })
                    add("Битрейт", "Bit rate", meta(android.media.MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()?.let { "${it / 1_000_000} " + tr("Мбит/с (весь файл)", "Mbit/s (whole file)") })
                    add("Поворот", "Rotation", meta(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.takeIf { it != "0" }?.let { "$it°" })
                    add("Место", "Location", meta(android.media.MediaMetadataRetriever.METADATA_KEY_LOCATION))
                } catch (e: RuntimeException) {
                    log("сведения ${file.name}: ${e.message}")
                } finally {
                    r.release()
                }
            } else {
                if (file.width != null && file.height != null) add("Разрешение", "Resolution", "${file.width} × ${file.height}")
                add("Кадров/с", "Frame rate", streams?.fps ?: file.fps)
                add("Видео", "Video", streams?.video)
                add("Звук", "Sound", streams?.audio ?: streams?.let { tr("нет", "none") })
                add("Длительность", "Length", file.durationSec?.let(::formatDuration))
            }
            add("Отметок", "Highlights", highlights(file).size.takeIf { it > 0 })
        } else {
            val bounds = local?.let { uri ->
                runCatching {
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    val input = app.contentResolver.openInputStream(uri) ?: throw java.io.IOException("не открыть фото")
                    input.use { BitmapFactory.decodeStream(it, null, options) }
                    if (options.outWidth > 0 && options.outHeight > 0) options.outWidth to options.outHeight else null
                }.onFailure { log("размер фото ${file.name}: ${it.message}") }.getOrNull()
            }
            val exif = runCatching {
                when {
                    local != null -> app.contentResolver.openInputStream(local)?.use { android.media.ExifInterface(it) }
                    shownPhoto?.first == file.name -> android.media.ExifInterface(java.io.ByteArrayInputStream(shownPhoto!!.second))
                    else -> null
                }
            }.onFailure { log("EXIF ${file.name}: ${it.message}") }.getOrNull()
            if (exif == null) {
                val width = bounds?.first ?: file.width
                val height = bounds?.second ?: file.height
                if (width != null && height != null) add("Разрешение", "Resolution", "$width × $height")
            } else {
                fun tag(t: String) = exif.getAttribute(t)
                val w = bounds?.first?.toString() ?: tag(android.media.ExifInterface.TAG_IMAGE_WIDTH) ?: tag(android.media.ExifInterface.TAG_PIXEL_X_DIMENSION)
                val h = bounds?.second?.toString() ?: tag(android.media.ExifInterface.TAG_IMAGE_LENGTH) ?: tag(android.media.ExifInterface.TAG_PIXEL_Y_DIMENSION)
                if (w != null && h != null) add("Разрешение", "Resolution", "$w × $h")
                add("Камера", "Camera", listOfNotNull(tag(android.media.ExifInterface.TAG_MAKE), tag(android.media.ExifInterface.TAG_MODEL)).joinToString(" "))
                add("Снято", "Taken", tag(android.media.ExifInterface.TAG_DATETIME_ORIGINAL))
                add("Выдержка", "Shutter", exif.getAttributeDouble(android.media.ExifInterface.TAG_EXPOSURE_TIME, 0.0).takeIf { it > 0 }?.let {
                    if (it >= 1) "%.1f ".format(it) + tr("с", "s") else "1/${Math.round(1 / it)} " + tr("с", "s")
                })
                add("Диафрагма", "Aperture", tag(android.media.ExifInterface.TAG_F_NUMBER)?.let { "f/$it" })
                add("ISO", "ISO", tag(android.media.ExifInterface.TAG_ISO_SPEED_RATINGS))
                add("Экспокоррекция", "Exposure bias", tag(android.media.ExifInterface.TAG_EXPOSURE_BIAS_VALUE)?.takeIf { it != "0/1" && it != "0/10" && it != "0" })
                add("Фокусное", "Focal length", exif.getAttributeDouble(android.media.ExifInterface.TAG_FOCAL_LENGTH, 0.0).takeIf { it > 0 }?.let { "%.1f ".format(it) + tr("мм", "mm") })
                add("Баланс белого", "White balance", tag(android.media.ExifInterface.TAG_WHITE_BALANCE)?.let { if (it == "0") tr("авто", "auto") else tr("ручной", "manual") })
                add("Программа", "Software", tag(android.media.ExifInterface.TAG_SOFTWARE))
                val latLong = FloatArray(2)
                if (exif.getLatLong(latLong)) add("Место", "Location", "%.5f, %.5f".format(latLong[0], latLong[1]))
            }
            add("Живое фото", "Live photo", when {
                localBytes == null && file.size != null && liveClip?.size != null ->
                    tr("фото %s + ролик %s", "photo %s + clip %s")
                        .format(formatSize(file.size!!), formatSize(liveClip.size!!))
                file.isLive -> tr("да", "yes")
                else -> null
            })
        }
        out
    }

    /** [block] on a phone file's bytes: its size and a reader (position, length) → bytes; null if it can't be opened. */
    private fun <T> readLocal(uri: android.net.Uri, block: (Long, (Long, Int) -> ByteArray) -> T): T? =
        app.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            java.io.FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                block(ch.size()) { at, n ->
                    val buf = java.nio.ByteBuffer.allocate(n)
                    while (buf.hasRemaining() && ch.read(buf, at + buf.position()) > 0) Unit
                    buf.array()
                }
            }
        }

    /** A video's streams as text: the video codec and bit depth and rate, the frame rate, the sound (null: none). */
    private class Streams(val video: String?, val fps: String?, val audio: String?)

    /**
     * The tracks of a video ([open] sets the extractor's source); the frame rate from the file's index ([indexFps],
     * [Mp4Index.frameRate]) or, without one, the container's figure; bit depth from the codec profile.
     */
    private fun streamInfo(indexFps: Double?, open: (android.media.MediaExtractor) -> Unit): Streams {
        val ex = android.media.MediaExtractor()
        try {
            open(ex)
            var video: String? = null
            var fps: String? = null
            var audio: String? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(android.media.MediaFormat.KEY_MIME) ?: continue
                fun int(key: String) = if (f.containsKey(key)) runCatching { f.getInteger(key) }.getOrNull() else null
                val kbps = int(android.media.MediaFormat.KEY_BIT_RATE)?.takeIf { it > 0 }
                if (mime.startsWith("video/") && video == null) {
                    val tenBit = when (mime) {
                        android.media.MediaFormat.MIMETYPE_VIDEO_HEVC -> int(android.media.MediaFormat.KEY_PROFILE) in setOf(
                            android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10,
                            android.media.MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10,
                        )
                        android.media.MediaFormat.MIMETYPE_VIDEO_AVC -> int(android.media.MediaFormat.KEY_PROFILE) == android.media.MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10
                        else -> false
                    }
                    video = listOfNotNull(
                        codecName(mime),
                        if (tenBit) tr("10 бит", "10-bit") else tr("8 бит", "8-bit"),
                        kbps?.let { "${it / 1_000_000} " + tr("Мбит/с", "Mbit/s") },
                    ).joinToString(" · ")
                    // From the index (frames over their duration): counting frames over a second in stored order went
                    // wrong for files with B-frames (re-encoded ones showed 24.9 for 30).
                    fps = (indexFps ?: int(android.media.MediaFormat.KEY_FRAME_RATE)?.toDouble())?.let { "%.2f".format(it) }
                } else if (mime.startsWith("audio/") && audio == null) {
                    val channels = int(android.media.MediaFormat.KEY_CHANNEL_COUNT)
                    audio = listOfNotNull(
                        codecName(mime),
                        int(android.media.MediaFormat.KEY_SAMPLE_RATE)?.let { "%.1f ".format(it / 1000.0) + tr("кГц", "kHz") },
                        when (channels) {
                            null -> null
                            1 -> tr("моно", "mono")
                            2 -> tr("стерео", "stereo")
                            else -> "$channels " + tr("кан.", "ch")
                        },
                        kbps?.let { "${it / 1000} " + tr("кбит/с", "kbit/s") },
                    ).joinToString(" · ")
                }
            }
            return Streams(video, fps, audio)
        } finally {
            ex.release()
        }
    }

    private fun codecName(mime: String) = when (mime) {
        android.media.MediaFormat.MIMETYPE_VIDEO_HEVC -> "H.265 (HEVC)"
        android.media.MediaFormat.MIMETYPE_VIDEO_AVC -> "H.264 (AVC)"
        "video/av01" -> "AV1"
        "video/x-vnd.on2.vp9" -> "VP9"
        android.media.MediaFormat.MIMETYPE_AUDIO_AAC -> "AAC"
        "audio/opus" -> "Opus"
        "audio/raw" -> "PCM"
        else -> mime.substringAfter('/')
    }

    /** «Скачать» from the viewer: just this file. */
    fun downloadOne(file: CameraFile) {
        if (isDownloading) return
        selected.clear()
        selected[file.name] = Unit
        downloadSelected(overwrite = false)
    }

    var deleting by mutableStateOf(false)
        private set

    /** Deletes the selected files from the camera card (the UI asks for confirmation first). */
    fun deleteSelected() {
        val files = selectedFiles.filter { !it.isOnPhone } // only what is on the card
        if (files.isEmpty() || deleting || conn != ConnState.Connected || isDownloading) return
        touch()
        deleting = true
        scope.launch {
            try {
                // A live photo's tile stands for its clip too (and the clip's .lrv, added by deleteFiles).
                val failed = session.deleteFiles(files + files.mapNotNull(::liveClipOf))
                message = when {
                    failed == null -> tr("Камера не удалила файлы", "The camera didn't delete the files")
                    failed.isEmpty() -> tr("Удалено с камеры: ", "Deleted from the camera: ") + files.size
                    else -> tr("Не удалось удалить: ", "Couldn't delete: ") + failed.joinToString { it.substringAfterLast('/') }
                }
                selected.clear()
                loadFiles()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("delete failed: ${e.message}")
                message = tr("Ошибка: ", "Error: ") + e.message
            } finally {
                deleting = false
            }
        }
    }

    // ---------- thumbnails ----------

    suspend fun thumbnail(file: CameraFile): ImageBitmap? {
        memCache.get(file.name)?.let { return it }
        val cached = File(thumbDir, file.name + ".jpg")
        val bitmap = withContext(Dispatchers.IO) {
            cached.takeIf { it.exists() }?.let { f ->
                BitmapFactory.decodeFile(f.path) ?: null.also { f.delete() } // corrupt cache entry: refetch
            } ?: if (file.name in missingFiles && file.localUri == null) {
                null
            } else if (file.localUri != null) {
                thumbPermits.withPermit {
                    // Picked files can lack a provider thumbnail, so keep the decoded fallback on disk too.
                    runCatching { app.contentResolver.loadThumbnail(android.net.Uri.parse(file.localUri), android.util.Size(320, 320), null) }
                        .recoverCatching { localThumbnail(file) ?: throw it }
                        .onFailure { log("миниатюра ${file.name} с телефона: ${it.message}") }
                        .getOrNull()
                        ?.also { saveAtomically(cached, it) }
                }
            } else if (conn == ConnState.Connected) {
                thumbPermits.withPermit {
                    val bmp = runCatching { session.thumbnail(file) }
                        .onFailure { log("thumbnail ${file.name}: ${it.message}") }
                        .getOrNull()
                    when {
                        bmp != null -> {
                            saveAtomically(cached, bmp)
                            bmp
                        }
                        // No picture at all: either the camera makes none for this kind of file, or the file isn't
                        // on the card at all — its index keeps entries of another card (HTTP 404 for the file).
                        !runCatching { session.fileAvailable(file.uri) }.getOrDefault(true) -> {
                            markMissing(file.name)
                            null
                        }
                        else -> null
                    }
                }
            } else {
                null
            }
        } ?: return null
        return bitmap.asImageBitmap().also { memCache.put(file.name, it) }
    }

    /** Coloured tiles: per file its colour and picture, kept within 24 MB (one version per file). */
    private val colouredThumbs = object : LruCache<String, Pair<String, ImageBitmap>>(24 shl 20) {
        override fun sizeOf(key: String, value: Pair<String, ImageBitmap>) = value.second.width * value.second.height * 4
    }

    /** A colour baked into a small 3D table (see [bake]), per colour and LUT. */
    private val bakedColours = LruCache<String, IntArray>(32)

    /** Colouring tiles takes at most two cores: the gallery stays smooth while they come. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val tileWork = Dispatchers.Default.limitedParallelism(2)
    private data class TileRequest(val name: String, val uri: String, val size: Long?, val look: String?, val connection: ConnState)
    private val pendingTiles = mutableMapOf<TileRequest, Deferred<ImageBitmap?>>()
    private val unavailableTiles = LruCache<TileRequest, Long>(300)

    internal fun cachedTileImage(file: CameraFile): ImageBitmap? {
        val look = lookKeys[file.name] ?: return memCache.get(file.name)
        return colouredThumbs.get(file.name)?.takeIf { it.first == look }?.second
    }

    /**
     * A tile's picture: the thumbnail, and for a video with a colour of its own that colour on it — the LUT (I-Log),
     * exposure / saturation and the «Стиль» grade, the same math as the shaders (sharpening, halation and grain don't
     * show at this size). The colour is baked once into a 17³ table and the thumbnail looked up in it.
     */
    suspend fun tileImage(file: CameraFile): ImageBitmap? {
        cachedTileImage(file)?.let { return it }
        val request = TileRequest(file.name, file.localUri ?: file.uri, file.size, lookKeys[file.name], conn)
        if ((unavailableTiles.get(request) ?: 0) > android.os.SystemClock.elapsedRealtime()) return null
        // Scrolling disposes the row, but the gallery and picker can still use the completed tile.
        val loading = pendingTiles[request] ?: scope.async(start = CoroutineStart.LAZY) {
            try {
                loadTileImage(file).also { tile ->
                    if (tile == null) unavailableTiles.put(request, android.os.SystemClock.elapsedRealtime() + 1_500L)
                }
            } finally {
                pendingTiles.remove(request)
            }
        }.also { pendingTiles[request] = it }
        return loading.await()
    }

    private suspend fun loadTileImage(file: CameraFile): ImageBitmap? {
        val base = thumbnail(file) ?: return null
        if (file.kind != MediaKind.VIDEO && !canColourPhoto(file)) return base
        val key = lookKeys[file.name] ?: return base
        colouredThumbs.get(file.name)?.takeIf { it.first == key }?.let { return it.second }
        val coloured = colourThumbnail(file, base, key)
        colouredThumbs.put(file.name, key to coloured)
        return coloured
    }

    private suspend fun colourThumbnail(file: CameraFile, base: ImageBitmap, key: String): ImageBitmap {
        val look = ColorLook.decode(key) ?: return base
        val table = if (look.lut && look.strength > 0f && isILog(file)) lut() else null
        if (look.isPlain(table != null)) return base
        return withContext(tileWork) {
            val bakeKey = "$key|${table != null}"
            val baked = bakedColours.get(bakeKey) ?: bake(look, table).also { bakedColours.put(bakeKey, it) }
            colourBitmap(base.asAndroidBitmap(), baked).asImageBitmap()
        }
    }

    private val bakeSize = 17

    /** [look] (with Insta360's [lut] for I-Log) for every colour of a 17³ grid, as 0xRRGGBB. */
    private fun bake(look: ColorLook, lut: CubeLut?): IntArray {
        val n = bakeSize
        val matrix = if (look.hasLightAdjustments) ColorMath.saturationMatrix(look.saturation) else null
        val exposure = ColorMath.exposureGain(look.exposure)
        val grade = if (look.hasStyle) Look.grade(Look.of(look.preset), look.presetStrength, look.film, look.warmth, look.skin) else null
        val out = IntArray(n * n * n)
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) {
            var c = floatArrayOf(r / (n - 1f), g / (n - 1f), b / (n - 1f))
            if (lut != null) c = lut.apply(c, look.strength)
            if (matrix != null) c = ColorMath.light(c, exposure, matrix, look.highlights, look.shadows)
            if (grade != null) c = FilmMath.apply(c, grade)
            fun q(v: Float) = Math.round(v.coerceIn(0f, 1f) * 255f)
            out[r + n * (g + n * b)] = (q(c[0]) shl 16) or (q(c[1]) shl 8) or q(c[2])
        }
        return out
    }

    /** [src] through the [baked] table (trilinear), no allocation per pixel; stops when the tile's work is cancelled. */
    private suspend fun colourBitmap(src: Bitmap, baked: IntArray): Bitmap {
        val bmp = src.copy(Bitmap.Config.ARGB_8888, true)
        val w = bmp.width
        val px = IntArray(w * bmp.height)
        bmp.getPixels(px, 0, w, 0, 0, w, bmp.height)
        val n = bakeSize
        val k = (n - 1) / 255f
        for (i in px.indices) {
            if (i % (w * 16) == 0) kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val p = px[i]
            val fr = ((p shr 16) and 0xFF) * k
            val fg = ((p shr 8) and 0xFF) * k
            val fb = (p and 0xFF) * k
            val r0 = minOf(fr.toInt(), n - 2)
            val g0 = minOf(fg.toInt(), n - 2)
            val b0 = minOf(fb.toInt(), n - 2)
            val tr = fr - r0
            val tg = fg - g0
            val tb = fb - b0
            var or = 0f
            var og = 0f
            var ob = 0f
            for (corner in 0..7) {
                val dr = corner and 1
                val dg = (corner shr 1) and 1
                val db = corner shr 2
                val wgt = (if (dr == 1) tr else 1 - tr) * (if (dg == 1) tg else 1 - tg) * (if (db == 1) tb else 1 - tb)
                val v = baked[(r0 + dr) + n * ((g0 + dg) + n * (b0 + db))]
                or += wgt * ((v shr 16) and 0xFF)
                og += wgt * ((v shr 8) and 0xFF)
                ob += wgt * (v and 0xFF)
            }
            px[i] = (p and -0x1000000) or (Math.round(or).coerceIn(0, 255) shl 16) or (Math.round(og).coerceIn(0, 255) shl 8) or Math.round(ob).coerceIn(0, 255)
        }
        bmp.setPixels(px, 0, w, 0, 0, w, bmp.height)
        return bmp
    }

    /** A thumbnail made here: a video's frame at 1 s, or the photo decoded small. */
    private fun localThumbnail(file: CameraFile): Bitmap? {
        val uri = android.net.Uri.parse(file.localUri ?: return null)
        return if (file.kind == MediaKind.VIDEO) {
            val r = android.media.MediaMetadataRetriever()
            try {
                r.setDataSource(app, uri)
                r.getScaledFrameAtTime(1_000_000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 320)
            } finally {
                r.release()
            }
        } else {
            android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(app.contentResolver, uri)) { d, info, _ ->
                val k = maxOf(1, maxOf(info.size.width, info.size.height) / 320)
                d.setTargetSize(info.size.width / k, info.size.height / k)
                d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
    }

    /** A gallery file was written again under [name]: its old thumbnail must not be shown. */
    private fun forgetThumbnail(name: String) {
        memCache.remove(name)
        File(thumbDir, "$name.jpg").delete()
    }

    /** Temp file + rename: a killed process never leaves a truncated thumbnail behind. */
    private fun saveAtomically(target: File, bmp: Bitmap) {
        val tmp = File(target.path + ".tmp")
        runCatching {
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            if (!tmp.renameTo(target)) tmp.delete()
        }.onFailure { tmp.delete() }
    }

    // ---------- downloads ----------

    /** Selected files that are already in the gallery (the UI asks: skip or overwrite). */
    val selectedAlreadyDownloaded: Int get() = selectedFiles.count { it.name in downloaded }

    fun downloadSelected(overwrite: Boolean) {
        if (isDownloading) return
        // A live photo goes with its clip as one gallery file.
        // Only the card's files (a selection of phone files has nothing to download); files the camera merely lists
        // but doesn't have (a stale index after a card swap) can't be fetched — they are left out and explained.
        val stale = selectedFiles.any { !it.isOnPhone && it.name in missingFiles }
        val queue = selectedFiles.filter { !it.isOnPhone && (overwrite || it.name !in downloaded) && it.name !in missingFiles }
            .sortedBy { it.created }
        if (queue.isEmpty()) {
            selected.clear()
            if (stale) missingFileMessage()
            else message = tr("Все выбранные файлы уже в галерее", "All selected files are already in the gallery")
            return
        }
        downloadJob = launchMediaSave {
            var ok = 0
            var failed = 0
            var skipped = 0
            try {
                for ((i, file) in queue.withIndex()) {
                    if (conn != ConnState.Connected) break
                    val startedAt = System.currentTimeMillis()
                    var startedFrom = -1L
                    download = DownloadProgress(file.name, i + 1, queue.size, 0, file.size ?: 0, 0)
                    try {
                        val resetCover = file.isLivePhoto && coverReplaced(file) &&
                            (overwrite || withContext(Dispatchers.IO) { Downloader.galleryUri(app, file.name) == null })
                        session.download(file, overwrite, liveVideo = liveClipOf(file)) { done, total ->
                            if (startedFrom < 0) startedFrom = done
                            val sec = (System.currentTimeMillis() - startedAt) / 1000.0
                            val speed = if (sec > 0.5) ((done - startedFrom) / sec).toLong() else 0L
                            scope.launch { download = DownloadProgress(file.name, i + 1, queue.size, done, total, speed) }
                        }
                        if (resetCover) {
                            markCover(file, false)
                            forgetThumbnail(file.name)
                        }
                        ok++
                        downloaded = downloaded + file.name
                        selected.remove(file.name)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: AlreadyInGalleryException) {
                        // A file with this name is already in the gallery but this install may not see it (its own UID
                        // differs, e.g. after a reinstall — the gallery permission shows it, but it may be refused):
                        // not a download error, just skip it.
                        log("download ${file.name} skipped: ${e.message}")
                        skipped++
                    } catch (e: Exception) {
                        log("download ${file.name} failed: ${e.message}")
                        failed++
                    }
                }
                lastResult = tr("Скачано: %s", "Downloaded: %s").format(ok) +
                    (if (skipped > 0) tr(", уже в галерее: %s", ", already in the gallery: %s").format(skipped) else "") +
                    (if (failed > 0) tr(", ошибок: %s", ", errors: %s").format(failed) else "") +
                    (if (ok + failed + skipped < queue.size) tr(", прервано", ", interrupted") else "")
            } catch (e: CancellationException) {
                lastResult = tr(
                    "Остановлено, скачано: %s (недокачанное продолжится в следующий раз)",
                    "Stopped, downloaded: %s (unfinished files resume next time)",
                ).format(ok)
                throw e
            } finally {
                download = null
                message = lastResult
                downloadResult = lastResult
                touch() // the idle / background countdown starts after the download
                loadPhoneFiles()
            }
        }
        CameraService.start(app)
    }

    /** «Стоп» on the notification or the bar: a download, a clip or a save with colour — and a batch of them. */
    fun cancelDownload() {
        batchJob?.cancel()
        downloadJob?.cancel()
        exporter?.cancel()
        exportJob?.cancel()
    }

    // ---------- pieces: edits and clips ----------

    /** Pieces edited in the film strip, per file name (the camera's file and its phone copy share them). */
    private val piecePrefs = app.getSharedPreferences("pieces", 0)

    /** The pieces as edited on the phone; null = never edited (the camera's marks apply). */
    fun editedPieces(file: CameraFile): List<Highlight>? = piecePrefs.getString(file.name, null)?.let(Highlights::decode)

    internal fun projectPieceRanges(file: CameraFile): List<Highlight>? =
        projectPieceEdit?.takeIf { it.template.file == file.name }?.clips?.map { Highlight(it.fromMs, it.toMs) }

    /** [pieces] null: back to the camera's marks. */
    fun savePieces(file: CameraFile, pieces: List<Highlight>?, effective: List<Highlight>) {
        val open = seenProject
        val edit = projectPieceEdit
        if (edit != null && edit.template.file == file.name) {
            if (open?.id != edit.projectId || edit.index + edit.clips.size > open.clips.size ||
                open.clips.subList(edit.index, edit.index + edit.clips.size) != edit.clips) return
            val replacement = effective.mapIndexed { index, range ->
                val old = edit.clips.firstOrNull { it.fromMs == range.startMs && it.toMs == range.endMs }
                val captionId = if (index == 0) edit.template.captionId else old?.captionId?.takeUnless { it == edit.template.captionId }
                val at = edit.template.atMs?.plus(range.startMs - effective.first().startMs)
                val source = old ?: edit.template
                source.copy(fromMs = range.startMs, toMs = range.endMs ?: range.startMs,
                    atMs = at, captionId = captionId, videoLayers = source.videoLayers?.shifted(range.startMs - source.fromMs))
            }
            if (replacement != edit.clips) {
                val next = open.clips.toMutableList()
                next.subList(edit.index, edit.index + edit.clips.size).clear()
                next.addAll(edit.index, replacement)
                saveProject(open.copy(clips = next,
                    baseFile = open.baseFile?.takeIf { base -> next.any { it.file == base } }).editedByHand(),
                    Phrase("Изменён кусок", "Edited piece"))
                projectPieceEdit = edit.copy(clips = replacement)
            }
            return
        }
        val encoded = pieces?.let(Highlights::encode)
        val before = piecePrefs.getString(file.name, null)
        if (encoded == before) return
        writePieces(file.name, encoded)
        val openId = seenProject?.id
        for (project in projects) {
            if (project.usesLocalPieceEdits || project.clips.none { it.file == file.name }) continue
            val next = project.resynced(mapOf(file.name to effective))
            val snapshot = if (project.id == openId) PieceSnapshot(file.name, before) else null
            if (next != project || snapshot != null) {
                saveProjectEdit(next.editedByHand(), Phrase("Изменён кусок", "Edited piece"), snapshot)
            }
        }
    }

    private fun writePieces(name: String, encoded: String?) {
        piecePrefs.edit().apply { if (encoded == null) remove(name) else putString(name, encoded) }.apply()
        piecesVersion++
    }

    fun clipName(file: CameraFile, n: Int = 1): String = file.stem + "_HL" + (if (n > 1) "$n" else "") + ".mp4"

    // ---------- projects: a montage of references to the camera's files ----------

    /** The projects of this phone: small JSONs of references in the app's own storage (the media stays on the camera). */
    private val projectStore = Projects(File(app.filesDir, "projects"))

    /** The projects as last read; the tab refreshes them when it opens and after every change. */
    var projects by mutableStateOf<List<Project>>(emptyList())
        private set
    internal val rootProjects: List<Project>
        get() {
            val ids = projects.mapTo(hashSetOf()) { it.id }
            return projects.filter { project -> project.variantOf?.let(ids::contains) != true }
        }

    internal fun projectRoot(project: Project): Project =
        projects.firstOrNull { it.id == project.variantOf } ?: project

    internal fun projectVariants(root: Project): List<Project> = projects.filter { it.variantOf == root.id }

    internal fun projectLabel(project: Project): String =
        projectRoot(project).takeUnless { it.id == project.id }?.let { "${it.name} / ${project.name}" } ?: project.name

    internal fun createProjectVariant(project: Project, name: String) {
        val source = projects.firstOrNull { it.id == project.id } ?: return
        val variant = projectStore.createVariant(projectRoot(source), source, name.trim())
        reloadProjects()
        showProject(variant)
    }

    fun reloadProjects() {
        projects = projectStore.list()
        // The open project is read from the same store: a save made elsewhere (Add to project, from the gallery) must
        // show up in it too — otherwise the file sits in the store but not on the screen until it is opened again.
        seenProject?.let { open -> seenProject = projects.firstOrNull { it.id == open.id } }
        pruneFrames(projects)
    }

    /** Card frames no project refers to any more (a piece removed, re-cut or its project deleted) leave the disk. */
    private fun pruneFrames(all: List<Project>) {
        // The pieces before the last auto montage stay on disk too: «отменить авто» must not leave the user with a
        // strip of blank cards, least of all while the camera is away.
        val kept = all.flatMap { p ->
            val history = projectHistory[p.id]
            val snapshots = listOf(p) + history?.undo.orEmpty().map { it.project } + history?.redo.orEmpty().map { it.project }
            snapshots.flatMap { snapshot ->
                (snapshot.renderedClips() + snapshot.previous.orEmpty()).map { "${it.file}@${it.fromMs}.jpg" }
            }
        }.toSet() + "_black.jpg" + Multicam.GAP_FILE
        scope.launch(Dispatchers.IO) {
            frameDir.listFiles()?.forEach { if (it.name !in kept && !it.name.endsWith(".tmp")) it.delete() }
        }
    }

    /**
     * The files any project holds: the gallery marks them, so a file already taken into a project is visible as such
     * and the same clip is not added twice (asked for on the phone, 07.11).
     */
    val projectFiles: Set<String> by derivedStateOf {
        projects.flatMap { p ->
            p.clips.map { it.file } + p.audioClips.map { it.source.name } +
                p.multicamGroups.flatMap { group -> group.montage.takes.map { it.file } }
        }.toSet()
    }

    val projectAudioFiles: List<CameraFile> get() = addedFiles.filter { it.kind == MediaKind.AUDIO }

    internal data class MulticamProgress(val projectId: String, val done: Int, val total: Int)
    internal var multicamProgress by mutableStateOf<MulticamProgress?>(null)
        private set

    internal data class MulticamPickerRequest(val projectId: String, val videos: List<String>, val audio: String?)
    internal data class MulticamPickerSelection(val cameras: Map<String, Int>, val reference: String?)
    internal var multicamPickerRequest by mutableStateOf<MulticamPickerRequest?>(null)
        private set

    internal fun openMulticamPicker(p: Project, selection: List<CameraFile>) {
        val videos = selection.filter { it.kind == MediaKind.VIDEO }.map { it.name }
        if (videos.isEmpty()) return
        multicamPickerRequest = MulticamPickerRequest(p.id, videos, selection.firstOrNull { it.kind == MediaKind.AUDIO }?.name)
        showProject(p)
    }

    internal var editingMulticamId by mutableStateOf<String?>(null)
        private set

    internal fun editMulticamGroup(id: String?) {
        val project = seenProject
        val group = project?.group(id)
        if (editingMulticamId != group?.id) montageNote = null
        editingMulticamId = group?.id
        if (project != null && group != null) project.masterFor(group)?.let { selectAudioClip(it.id) }
    }

    internal fun closeMulticamPicker(p: Project) {
        if (multicamPickerRequest?.projectId == p.id) multicamPickerRequest = null
    }

    internal fun multicamPickerSelection(p: Project, id: String?): MulticamPickerSelection {
        val group = p.group(id)?.montage
        return MulticamPickerSelection(group?.takes.orEmpty().associate { it.file to it.camera },
            group?.referenceFile ?: p.audioClips.firstOrNull { clip ->
                !MulticamGroup.isMaster(clip.id) && projectAudioFiles.any { it.name == clip.source.name }
            }?.source?.name)
    }

    private fun multicamMembers(old: Multicam, cameras: Map<String, Int>, cutaways: Set<String>): List<MulticamTake> =
        cameras.map { (file, camera) ->
            val prior = old.takes.filter { it.file == file }
            val length = (previewFile(file)?.durationSec?.times(1_000L) ?: 0L)
                .coerceAtLeast(prior.maxOfOrNull { it.sourceFromMs + it.lengthMs } ?: 0L)
            MulticamTake(file, camera, length, needsReview = file !in cutaways, cutaway = file in cutaways)
        }

    internal fun multicamCompositionImpact(p: Project, id: String, cameras: Map<String, Int>,
                                           cutaways: Set<String>): List<Multicam.Shot> {
        val group = p.group(id) ?: return emptyList()
        val master = p.masterFor(group) ?: return emptyList()
        val changed = group.montage.takes.filter { it.file !in cameras || it.cutaway != (it.file in cutaways) }
            .map { it.file }.toSet()
        return group.montage.shots(master.fromMs, master.sourceEndMs).filter { it.file in changed }
    }

    internal suspend fun applyMulticamMembers(id: String, name: String, cameras: Map<String, Int>, cutaways: Set<String>): Boolean {
        val p = seenProject ?: return false
        val group = p.group(id) ?: return false
        val resolved = multicamMembers(group.montage, cameras, cutaways).map { take ->
            if (!take.cutaway || group.montage.takes.any { it.file == take.file && it.cutaway && it.lengthMs > 0L }) take
            else take.copy(lengthMs = previewFile(take.file)?.let { multicamVideoLength(it) } ?: take.lengthMs)
        }
        val current = projects.firstOrNull { it.id == p.id } ?: return false
        if (current.group(id) != group) return false
        val updated = group.copy(name = name.trim(), montage = group.montage.withMembers(resolved))
        if (updated == group) return true
        val action = if (updated.montage == group.montage) Phrase("Переименована группа", "Renamed group")
            else Phrase("Изменён состав мультикама", "Changed multicam group")
        saveProject(current.withGroup(updated), action)
        return true
    }

    internal fun buildMulticam(p: Project, cameras: Map<String, Int>, referenceName: String, reset: Boolean = false,
                               groupId: String? = null, name: String = "", cutaways: Set<String> = emptySet()) {
        if (multicamProgress != null || montageRunning || cameras.isEmpty()) return
        val existing = p.group(groupId)
        if (groupId != null && existing == null) return
        val previous = existing?.montage?.let { it.withMembers(multicamMembers(it, cameras, cutaways)) }
        val id = groupId ?: java.util.UUID.randomUUID().toString()
        val reference = previewFile(referenceName) ?: return
        val files = cameras.mapNotNull { (name, id) -> previewFile(name)?.let { it to id } }
        if (files.size != cameras.size) {
            message = tr("Часть записей недоступна", "Some recordings are unavailable")
            return
        }
        val stages = files.size * 2 + 1
        multicamProgress = MulticamProgress(p.id, 0, stages)
        scope.launch {
            var keptAudio: File? = null
            var saved = false
            try {
                val result = withContext(Dispatchers.IO) {
                    val syncJob = coroutineContext[kotlinx.coroutines.Job]
                    fun checkSync() { if (syncJob?.isActive == false) throw CancellationException() }
                    val cachedMaster = existing?.let(p::masterFor)?.source
                        ?.takeIf { existing.montage.referenceFile == referenceName }
                    val cachedUri = cachedMaster?.uri?.takeIf { uri ->
                        val local = android.net.Uri.parse(uri)
                        local.scheme == "file" && local.path?.let { File(it).isFile } == true
                    }
                    val masterUri = reference.localUri ?: cachedUri ?: run {
                        val directory = File(app.filesDir, "multicam-audio").apply { mkdirs() }
                        val wav = File.createTempFile("reference-", ".wav", directory)
                        keptAudio = wav
                        val duration = withMulticamExtractor(reference) { open ->
                            ClipAudio.openPcm(open)?.let { reader ->
                                try { reader.durationMs } finally { reader.release() }
                            }
                        } ?: return@withContext null
                        if (duration <= 0) return@withContext null
                        withMulticamExtractor(reference) { open ->
                            val source = ProjectMusic("multicam-reference", reference.name, lengthMs = duration)
                            val clip = ProjectAudioClip(Multicam.MASTER_ID, source)
                            ProjectSound.renderLane(listOf(clip), duration, { ClipAudio.openPcm(open) }, wav) {
                                syncJob?.isActive == false
                            }
                            android.net.Uri.fromFile(wav).toString()
                        }
                    }
                    val master = ClipAudio.openPcm { it.setDataSource(app, android.net.Uri.parse(masterUri), null) }
                        ?: return@withContext null
                    val referenceMs = master.durationMs
                    val masterPrint = try { MulticamSync.analyse(master, ::checkSync) } finally { master.release() }
                    if (referenceMs <= 0L) return@withContext null
                    withContext(Dispatchers.Main) { multicamProgress = MulticamProgress(p.id, 1, stages) }
                    val fingerprints = mutableMapOf<String, MulticamSync.Recording>()
                    val acceptedCutaways = previous?.takes.orEmpty().filter { it.cutaway }.associateBy { it.file }
                    val takes = files.mapIndexed { i, (file, camera) ->
                        checkSync()
                        val cutaway = acceptedCutaways[file.name]?.takeUnless { file.name == referenceName }
                        val take = if (file.name in cutaways && file.name != referenceName) {
                            val length = multicamVideoLength(file) ?: cutaway?.lengthMs ?: 0L
                            cutaway?.copy(camera = camera, lengthMs = length)
                                ?: MulticamTake(file.name, camera, length, cutaway = true)
                        } else try {
                            val precise = withMulticamExtractor(file) { open ->
                                android.media.MediaExtractor().let { extractor ->
                                    try {
                                        open(extractor)
                                        (0 until extractor.trackCount).asSequence().map(extractor::getTrackFormat)
                                            .firstOrNull { it.getString(android.media.MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                                            ?.takeIf { it.containsKey(android.media.MediaFormat.KEY_DURATION) }
                                            ?.getLong(android.media.MediaFormat.KEY_DURATION)?.div(1000)
                                    } finally { extractor.release() }
                                }
                            }
                            val audioDuration = if (file.name == referenceName) {
                                writePeaks(multicamWaveKey(file.name), masterPrint.peaks)
                                referenceMs
                            } else withMulticamExtractor(file) { open ->
                                ClipAudio.openPcm(open)?.let { reader ->
                                    try {
                                        val recording = MulticamSync.analyse(reader, ::checkSync)
                                        fingerprints[file.name] = recording
                                        writePeaks(multicamWaveKey(file.name), recording.peaks)
                                        reader.durationMs
                                    } finally { reader.release() }
                                }
                            }
                            val duration = precise ?: audioDuration ?: (file.durationSec ?: 0) * 1000L
                            MulticamTake(file.name, camera, duration,
                                if (file.name == referenceName) 0L else null)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            log("multicam ${file.name}: ${error.message}")
                            MulticamTake(file.name, camera, (file.durationSec ?: 0) * 1000L)
                        }
                        withContext(Dispatchers.Main) { multicamProgress = MulticamProgress(p.id, i + 2, stages) }
                        take
                    }
                    val aligned = MulticamSync.alignRecordings(masterPrint, takes, fingerprints, onCompared = { done ->
                        scope.launch {
                            if (multicamProgress?.projectId == p.id) {
                                multicamProgress = MulticamProgress(p.id, files.size + 1 + done, stages)
                            }
                        }
                    }, checkCancelled = ::checkSync)
                    val group = previous?.withNewAlignment(referenceName, referenceMs, aligned, cameras, reset)
                        ?: Multicam(referenceName, referenceMs, aligned)
                    val audio = cachedMaster?.takeIf { it.uri == masterUri }?.copy(lengthMs = referenceMs)
                        ?: ProjectMusic(masterUri, reference.name, lengthMs = referenceMs)
                    group to audio
                }
                if (result == null) {
                    message = tr("Не удалось прочитать основной звук", "Could not read the reference sound")
                    return@launch
                }
                val current = projects.firstOrNull { it.id == p.id } ?: return@launch
                if (current != p) {
                    message = tr("Проект изменился во время синхронизации", "The project changed during synchronisation")
                    return@launch
                }
                val (group, audio) = result
                val entry = MulticamGroup(id, name.trim(), group, existing?.scenario ?: p.scenario,
                    existing?.dynamics ?: p.dynamics, existing?.customMontage ?: p.customMontage,
                    existing?.cutawayMode ?: CutawayMode.ACCENTS, existing?.cameraPlans.orEmpty())
                val master = existing?.let(current::masterFor)?.takeIf { it.source.uri == audio.uri }?.copy(source = audio)
                    ?: ProjectAudioClip(entry.masterId, audio)
                val root = if (existing == null) current.copy(baseFile = null, previous = null) else current
                saveProject(root.withGroup(entry, master),
                    if (reset) Phrase("Сброшена синхронизация мультикама", "Reset multicam sync")
                    else if (existing == null) Phrase("Создан мультикам", "Created multicam")
                    else Phrase("Изменён состав мультикама", "Changed multicam group"))
                if (seenProject?.id == current.id) editMulticamGroup(id)
                saved = true
                musicVersion++
                analyseMusic(audio)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                log("multicam: ${error.message}")
                message = tr("Не удалось синхронизировать ракурсы", "Could not synchronise camera angles")
            } finally {
                if (!saved) keptAudio?.delete()
                multicamProgress = null
            }
        }
    }

    private suspend fun <T> withMulticamExtractor(file: CameraFile, block: ((android.media.MediaExtractor) -> Unit) -> T): T {
        val local = file.localUri
        if (local != null) return block { it.setDataSource(app, android.net.Uri.parse(local), null) }
        // Each extractor owns its range reader.
        val camera = session.clipSource(file)
        return block { it.setDataSource(camera) }
    }

    private suspend fun multicamVideoLength(file: CameraFile): Long? = withContext(Dispatchers.IO) {
        try {
            withMulticamExtractor(file) { open ->
                val extractor = android.media.MediaExtractor()
                try {
                    open(extractor)
                    (0 until extractor.trackCount).asSequence().map(extractor::getTrackFormat)
                        .firstOrNull { it.getString(android.media.MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                        ?.takeIf { it.containsKey(android.media.MediaFormat.KEY_DURATION) }
                        ?.getLong(android.media.MediaFormat.KEY_DURATION)?.div(1_000L)?.takeIf { it > 0L }
                } finally { extractor.release() }
            } ?: file.durationSec?.takeIf { it > 0 }?.times(1_000L)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            file.durationSec?.takeIf { it > 0 }?.times(1_000L)
        }
    }

    internal suspend fun findMulticamScenes(groupId: String, take: MulticamTake, progress: suspend (Float) -> Unit): Int? {
        val project = seenProject ?: return null
        val file = previewFile(take.file) ?: return null
        val scanned = withContext(Dispatchers.IO) {
            try {
                val camera = if (file.localUri == null) session.clipSource(file) else null
                try {
                    android.media.MediaMetadataRetriever().use { reader ->
                        if (camera != null) reader.setDataSource(camera)
                        else {
                            val proxy = previewProxyCache.proxyFor(file)
                            if (proxy != null) reader.setDataSource(proxy.path)
                            else reader.setDataSource(app, android.net.Uri.parse(file.localUri))
                        }
                        val duration = reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull()?.minus(take.sourceFromMs)?.takeIf { it > 0L } ?: take.lengthMs
                        if (duration <= 0L) return@withContext null
                        val pixels = IntArray(CutawayScenes.WIDTH * CutawayScenes.HEIGHT)
                        fun read(at: Long): CutawayScenes.Frame? {
                            val bitmap = reader.getScaledFrameAtTime((at + take.sourceFromMs) * 1_000L,
                                android.media.MediaMetadataRetriever.OPTION_CLOSEST, CutawayScenes.WIDTH, CutawayScenes.HEIGHT)
                                ?: return null
                            val scaled = Bitmap.createScaledBitmap(bitmap, CutawayScenes.WIDTH, CutawayScenes.HEIGHT, true)
                            try {
                                scaled.getPixels(pixels, 0, CutawayScenes.WIDTH, 0, 0, CutawayScenes.WIDTH, CutawayScenes.HEIGHT)
                            } finally {
                                if (scaled !== bitmap) scaled.recycle()
                                bitmap.recycle()
                            }
                            return CutawayScenes.frame(at, pixels)
                        }
                        val step = maxOf(350L, (duration + 1_199L) / 1_200L)
                        val frames = mutableListOf<CutawayScenes.Frame>()
                        for (at in 0 until duration step step) {
                            ensureActive()
                            read(at)?.let(frames::add)
                            if ((at / step) % 8 == 0L) progress(0.9f * at.toFloat() / duration)
                        }
                        if (frames.isEmpty()) return@withContext null
                        val pairs = CutawayScenes.boundaries(frames, duration)
                        val cuts = pairs.map { (before, after) ->
                            ensureActive()
                            var left = before.atMs
                            var right = after.atMs
                            while (right - left > 80L) {
                                val middle = (left + right) / 2L
                                val frame = read(middle) ?: break
                                if (frame.distance(before) <= frame.distance(after)) left = middle else right = middle
                            }
                            right
                        }
                        progress(1f)
                        duration to cuts
                    }
                } finally {
                    camera?.close()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("перебивки ${file.name}: ${e.message}")
                null
            }
        } ?: return null
        val current = seenProject?.takeIf { it.id == project.id && editingMulticamId == groupId } ?: return null
        val group = current.group(groupId) ?: return null
        if (group.montage.takes.none { it == take }) return null
        val (duration, cuts) = scanned
        val length = maxOf(take.lengthMs, duration)
        val updated = group.montage.copy(takes = group.montage.takes.map {
            if (it == take) it.copy(lengthMs = length, sceneCutsMs = cuts) else it
        })
        if (updated != group.montage) saveProject(current.withGroup(group.copy(montage = updated)),
            Phrase("Найдены планы перебивки", "Detected cutaway shots"))
        return cuts.size
    }

    private fun multicamWaveKey(file: String) = "multicam-wave:$file"

    internal fun multicamPeaks(file: String): FloatArray? = musicPeaks(multicamWaveKey(file))

    internal suspend fun loadMulticamWaves(names: List<String>) {
        val files = names.mapNotNull(::previewFile)
        for (file in files) {
            val written = withContext(Dispatchers.IO) {
                if (trackFile(multicamWaveKey(file.name)).exists()) return@withContext false
                val job = coroutineContext[kotlinx.coroutines.Job]
                try {
                    withMulticamExtractor(file) { open ->
                        val reader = ClipAudio.openPcm(open)
                        val wave = try {
                            reader?.let {
                                MulticamSync.analyse(it, {
                                    if (job?.isActive == false) throw CancellationException()
                                }, features = false).peaks
                            }
                        } finally { reader?.release() }
                        writePeaks(multicamWaveKey(file.name), wave ?: FloatArray(0))
                        true
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    log("multicam wave ${file.name}: ${error.message}")
                    false
                }
            }
            if (written) musicVersion++
        }
    }

    internal fun placeMulticamTake(id: String, start: Long) {
        val p = seenProject ?: return
        val entry = p.group(editingMulticamId) ?: return
        val group = entry.montage
        val updated = group.alignWholeTake(id, start) ?: return
        saveProject(p.withGroup(entry.copy(montage = updated)),
            Phrase("Выровнен ракурс", "Aligned camera angle"))
    }

    internal fun editMulticam(action: Phrase = Phrase("Сменён ракурс", "Switched camera angle"),
                              change: (Multicam) -> Multicam?) {
        val p = seenProject ?: return
        val entry = p.group(editingMulticamId) ?: return
        val group = entry.montage
        val updated = change(group) ?: return
        saveProject(p.withGroup(entry.copy(montage = updated)), action)
    }

    internal fun canJoinMulticamShots(left: Multicam.Shot, right: Multicam.Shot): Boolean {
        val project = seenProject ?: return false
        val entry = project.group(editingMulticamId) ?: return false
        val card = project.clips.firstOrNull { it.file == entry.file } ?: return false
        val edge = right.start
        if (card.activeLayoutSections().any { it.fromMs == edge || it.untilMs == edge }) return false
        val firstCrop = card.shotCrops.cropFor(left.file, left.start, left.end)?.crop
        val secondCrop = card.shotCrops.cropFor(right.file, right.start, right.end)?.crop
        return firstCrop == secondCrop
    }

    internal fun resolveMulticamAlignment(id: String, keepWhole: Boolean, spans: List<MulticamSpan>? = null) {
        val p = seenProject ?: return
        val entry = p.group(editingMulticamId) ?: return
        val current = entry.montage
        val group = (if (keepWhole) current.keepWholeTake(id) else current.acceptPartialAlignment(id, spans)) ?: return
        saveProject(p.withGroup(entry.copy(montage = group)),
            if (keepWhole) Phrase("Сохранён целый ракурс", "Kept the full take")
            else Phrase("Добавлены совпавшие части", "Added matching sections"))
    }

    internal fun useMulticamCutaway(id: String) {
        val project = seenProject ?: return
        val entry = project.group(editingMulticamId) ?: return
        val group = entry.montage.keepCutaway(id) ?: return
        saveProject(project.withGroup(entry.copy(montage = group)),
            Phrase("Добавлена перебивка", "Added cutaway"))
    }

    internal fun reopenMulticamCutaway(id: String) {
        val project = seenProject ?: return
        val entry = project.group(editingMulticamId) ?: return
        val group = entry.montage.reopenCutaway(id) ?: return
        saveProject(project.withGroup(entry.copy(montage = group)),
            Phrase("Перебивка возвращена к синхронизации", "Cutaway returned to sync"))
    }

    internal fun placeMulticamCutaway(id: String, groupMs: Long, source: LongRange? = null): Boolean {
        val project = seenProject ?: return false
        val entry = project.group(editingMulticamId) ?: return false
        val master = project.masterFor(entry) ?: return false
        if (groupMs !in 0L until master.durationMs) return false
        val action = Phrase("Перебивка поставлена у курсора", "Placed cutaway at playhead")
        val take = entry.montage.takes.firstOrNull { it.id == id && it.cutaway } ?: return false
        if (take.lengthMs >= 100L) {
            return saveMulticamCutaway(project, entry, entry.montage.placeCutaway(id, groupMs, master, source), action)
        }
        scope.launch {
            val length = previewFile(take.file)?.let { multicamVideoLength(it) }
            val current = seenProject?.takeIf { it.id == project.id && it.group(entry.id) == entry &&
                it.masterFor(entry) == master } ?: return@launch
            if (length == null || length <= take.sourceFromMs) {
                message = tr("Часть записей недоступна", "Some recordings are unavailable")
                return@launch
            }
            val resolved = entry.montage.copy(takes = entry.montage.takes.map {
                if (it.id == id) it.copy(lengthMs = length - it.sourceFromMs) else it
            })
            saveMulticamCutaway(current, entry, resolved.placeCutaway(id, groupMs, master, source), action)
        }
        return true
    }

    internal fun applyMulticamCutawayDrag(cut: MulticamCutaway, edited: MulticamCutaway): Boolean {
        val project = seenProject ?: return false
        val entry = project.group(editingMulticamId) ?: return false
        val master = project.masterFor(entry) ?: return false
        if (edited == cut) return false
        val group = entry.montage.applyCutawayDrag(cut, edited, master.fromMs, master.sourceEndMs) ?: return false
        val action = if (cut.lengthMs == edited.lengthMs) Phrase("Перемещена перебивка", "Moved cutaway")
            else Phrase("Изменены границы перебивки", "Trimmed cutaway")
        return saveMulticamCutaway(project, entry, group, action)
    }

    internal fun trimMulticamCutaway(cut: MulticamCutaway, source: LongRange): Boolean {
        val project = seenProject ?: return false
        val entry = project.group(editingMulticamId) ?: return false
        val master = project.masterFor(entry) ?: return false
        return saveMulticamCutaway(project, entry, entry.montage.trimCutaway(cut, source, master.fromMs, master.sourceEndMs),
            Phrase("Изменены границы перебивки", "Trimmed cutaway"))
    }

    internal fun deleteMulticamCutaway(cut: MulticamCutaway) {
        val project = seenProject ?: return
        val entry = project.group(editingMulticamId) ?: return
        if (cut !in entry.montage.cutaways) return
        saveMulticamCutaway(project, entry, entry.montage.copy(cutaways = entry.montage.cutaways - cut),
            Phrase("Удалена вставка перебивки", "Removed cutaway insert"))
    }

    private fun saveMulticamCutaway(project: Project, entry: MulticamGroup, group: Multicam?, action: Phrase): Boolean {
        if (group == null) {
            message = tr("Для перебивки здесь нет места", "No room for a cutaway here")
            return false
        }
        saveProject(project.withGroup(entry.copy(montage = group)), action)
        return true
    }

    internal fun moveMulticamTo(id: String, at: Long) {
        val project = seenProject ?: return
        val entry = project.group(id) ?: return
        val group = project.clips.indexOfFirst { it.file == entry.file }
        if (group < 0) return
        var time = 0L
        var slot = 0
        for ((index, clip) in project.clips.withIndex()) {
            if (index != group && at >= time + clip.durationMs / 2) slot++
            time += clip.durationMs
        }
        moveProjectClip(group, slot)
    }

    /** A new, empty project (see `memory-bank/projects-plan.md`); the tab calls [reloadProjects] before showing it. */
    fun createProject(name: String): Project = projectStore.create(name.trim()).also { reloadProjects() }

    private data class PieceSnapshot(val name: String, val encoded: String?)
    private data class ProjectSnapshot(val project: Project, val pieces: PieceSnapshot?, val action: Phrase)

    private class ProjectHistory {
        val undo = androidx.compose.runtime.mutableStateListOf<ProjectSnapshot>()
        val redo = androidx.compose.runtime.mutableStateListOf<ProjectSnapshot>()
    }

    private val projectHistory = mutableStateMapOf<String, ProjectHistory>()

    internal fun projectHistoryActions(id: String, redo: Boolean): List<Phrase> {
        val history = projectHistory[id] ?: return emptyList()
        return (if (redo) history.redo else history.undo).asReversed().map { it.action }
    }

    private fun saveProject(p: Project, action: Phrase): Project = saveProjectEdit(p, action, null)

    internal fun whisperReady(model: LocalWhisper.Model): Boolean = LocalWhisper.hasModel(app, model)

    internal fun saveCaption(cue: ProjectTextCue, applyStyleToAll: Boolean = false, groupId: String? = cue.groupId,
                             applyHeightToSubtitles: Boolean = false) {
        val project = seenProject ?: return
        val exists = project.textCues.any { it.id == cue.id }
        val next = project.textCues.map { old ->
            when {
                old.id == cue.id -> cue
                old.kind == cue.kind && old.inCaptionScope(groupId) -> {
                    val style = if (applyStyleToAll) old.style.withAppearanceFrom(cue.style) else old.style
                    val height = if (applyHeightToSubtitles && old.kind == TextCueKind.CAPTION) cue.style.y else style.y
                    old.copy(style = style.copy(y = height))
                }
                else -> old
            }
        }
        saveProject(project.copy(textCues = if (exists) next else next + cue), Phrase("Изменён текст проекта", "Edited project text"))
    }

    internal fun deleteCaption(id: String) {
        val project = seenProject ?: return
        saveProject(project.copy(textCues = project.textCues.filterNot { it.id == id }), Phrase("Удалён текст проекта", "Deleted project text"))
    }

    internal fun clearCaptions(groupId: String?) {
        val project = seenProject ?: return
        saveProject(project.copy(textCues = project.textCues.filterNot { it.kind == TextCueKind.CAPTION && it.inCaptionScope(groupId) }),
            Phrase("Очищены субтитры", "Cleared captions"))
    }

    internal fun moveCaption(cue: ProjectTextCue, groupId: String?, from: Long, until: Long) {
        val project = seenProject ?: return
        project.repositionCaption(cue, groupId, from, until)?.let { saveCaption(it) }
    }

    internal suspend fun recogniseCaptions(snapshot: Project, plan: List<CaptionSpan>, language: String,
                                           groupId: String?, modelChoice: LocalWhisper.Model, style: CaptionStyle, replaceAll: Boolean,
                                           onModel: (Float) -> Unit,
                                           onWork: (CaptionProgress) -> Unit, onText: (String) -> Unit): Int {
        val total = plan.sumOf { it.untilMs - it.fromMs }.coerceAtLeast(1L)
        val resolved = plan.map { span -> span to if (span.source.uri == null) previewFile(span.source.name) else null }
        val generated = withContext(Dispatchers.IO) {
            LocalWhisper(modelChoice, onModel).use { whisper ->
                val found = mutableListOf<ProjectTextCue>()
                var elapsed = 0L
                var readSources = 0
                for ((span, file) in resolved) {
                    ensureActive()
                    val source = span.source
                    onWork(CaptionProgress(source.name, elapsed, total, true))
                    suspend fun read(reader: ClipAudio.PcmSource?) {
                        if (reader == null) return
                        readSources++
                        try {
                            val fingerprint = file?.let { "${it.localUri ?: it.uri}|${it.size}|${it.created}" } ?: source.uri.orEmpty()
                            whisper.transcribe(app, reader, fingerprint, span.fromMs, span.untilMs, language,
                                onProgress = { done, reading -> onWork(CaptionProgress(source.name, elapsed + done, total, reading)) }
                            ) { segments ->
                                found += segments.map { segment ->
                                    ProjectTextCue(java.util.UUID.randomUUID().toString(), segment.text, segment.fromMs, segment.untilMs,
                                        groupId = groupId ?: source.groupId, sourceId = source.id, generated = true)
                                }
                                segments.lastOrNull()?.text?.let(onText)
                            }
                        } finally {
                            reader.release()
                        }
                    }
                    val uri = source.uri
                    // Project audio is decoded continuously from zero. MP3 seeks can supply
                    // a different frame, or no usable frames, when Whisper requests overlapping windows.
                    if (uri != null) read(openProjectAudio(uri))
                    else if (file != null) {
                        val camera = if (file.localUri == null) session.clipSource(file) else null
                        try {
                            if (camera != null) read(ClipAudio.openPcm { it.setDataSource(camera) })
                            else file.localUri?.let { local ->
                                read(ClipAudio.openPcm { it.setDataSource(app, android.net.Uri.parse(local), null) })
                            }
                        } finally {
                            camera?.close()
                        }
                    }
                    elapsed += span.untilMs - span.fromMs
                    onWork(CaptionProgress(source.name, elapsed, total, false))
                }
                check(readSources > 0) { "No decodable audio" }
                found
            }
        }
        if (generated.isEmpty()) return 0
        val project = projects.firstOrNull { it.id == snapshot.id } ?: return 0
        check(project.clips.map { it.copy(captionId = null) } == snapshot.clips.map { it.copy(captionId = null) }) {
            "Video clips changed during transcription"
        }
        val identified = project.copy(clips = snapshot.clips)
        val sourceIds = plan.map { it.source.id }.toSet()
        val old = project.textCues.filterNot { it.replacedByRecognition(groupId, replaceAll, sourceIds) }
        val result = generated.map { it.copy(style = style) }
        saveProject(identified.copy(textCues = old + result), Phrase("Созданы автосубтитры", "Generated captions"))
        return result.size
    }

    private fun saveProjectEdit(p: Project, action: Phrase, pieces: PieceSnapshot?): Project {
        val before = projects.firstOrNull { it.id == p.id }
        if (before == p && pieces == null) return p
        if (before != null) {
            val history = projectHistory.getOrPut(p.id) { ProjectHistory() }
            if (history.undo.size == 50) history.undo.removeAt(0)
            history.undo.add(ProjectSnapshot(before, pieces, action))
            history.redo.clear()
        }
        return writeProject(p)
    }

    private fun writeProject(p: Project): Project {
        val ready = ProjectBranding.arrange(p.withMulticamAudio())
        projectStore.save(ready)
        reloadProjects()
        return ready
    }

    fun restoreProjectEdit(redo: Boolean) {
        val current = seenProject ?: return
        val history = projectHistory[current.id] ?: return
        val from = if (redo) history.redo else history.undo
        val to = if (redo) history.undo else history.redo
        val snapshot = from.lastOrNull() ?: return
        from.removeAt(from.lastIndex)
        val currentPieces = snapshot.pieces?.let { PieceSnapshot(it.name, piecePrefs.getString(it.name, null)) }
        snapshot.pieces?.let { writePieces(it.name, it.encoded) }
        to.add(ProjectSnapshot(current, currentPieces, snapshot.action))
        montageNote = null
        writeProject(snapshot.project.copy(endingOffered = current.endingOffered || snapshot.project.endingOffered,
            workInMs = current.workInMs, workOutMs = current.workOutMs))
    }

    var selectedAudioId by mutableStateOf<String?>(null)
        private set

    fun selectAudioClip(id: String) { selectedAudioId = id }

    /** The project open on its own screen (null: the list is showing). */
    var seenProject by mutableStateOf<Project?>(null)
        private set

    /** Bumped by every piece edit: the open project re-reads the files' pieces and refreshes its marks (plan §7). */
    var piecesVersion by mutableIntStateOf(0)
        private set

    fun showProject(p: Project) {
        touch()
        seenProject = p
        editingMulticamId = null
        selectedAudioId = null
        // The last run's note belongs to the project it was made in, not to the next one.
        montageNote = null
    }

    internal fun showProjectFiles(p: Project) {
        viewing = null
        clearSelection()
        fileProjectId = p.id
        filter = Filter.ALL
        tab = Tab.FILES
        touch()
    }

    internal fun openFileProject(p: Project) {
        if (seenProject?.id != p.id) showProject(p)
        clearSelection()
        tab = Tab.PROJECTS
        touch()
    }

    private fun filesForProject(p: Project): List<CameraFile> {
        val sources = p.audioClips.map { it.source }.distinctBy { it.uri }
        val voiceoverUris = p.audioClips.filter { it.voiceover }.mapTo(hashSetOf()) { it.source.uri }
        val audioUris = sources.mapTo(hashSetOf()) { it.uri }
        val names = p.clips.mapTo(hashSetOf()) { it.file }
        p.clips.flatMap { clip ->
            clip.videoLayers?.visibleLayers().orEmpty() + clip.activeLayoutSections().flatMap { it.layers.visibleLayers() }
        }.mapTo(names) { it.file }
        p.videoOverlays.mapTo(names) { it.source.file }
        for (group in p.multicamGroups) {
            names += group.montage.referenceFile
            names += group.montage.takes.map { it.file }
            names += group.montage.cutaways.map { it.file }
        }
        val matches = listedFiles.filter {
            if (it.kind == MediaKind.AUDIO) it.localUri in audioUris
            else it.name in names || it.isLivePhoto && "${it.stem}.mp4" in names
        }
        val matchedUris = matches.mapTo(hashSetOf()) { it.localUri }
        val usedNames = matches.mapTo(hashSetOf()) { it.name }
        val extraAudio = sources.filterNot { it.uri in matchedUris }.map { source ->
            val base = source.name.ifBlank { android.net.Uri.parse(source.uri).lastPathSegment.orEmpty() }
            var name = base
            var suffix = 2
            while (!usedNames.add(name)) name = "$base (${suffix++})"
            val recordedAtMs = source.recordedAtMs ?: if (source.uri in voiceoverUris) {
                val uri = android.net.Uri.parse(source.uri)
                uri.path?.takeIf { uri.scheme == "file" }?.let { File(it).lastModified().takeIf { time -> time > 0L } }
            } else null
            val created = recordedAtMs?.let {
                LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it), java.time.ZoneId.systemDefault())
            }
            CameraFile("/project-audio/$name", null, (source.lengthMs / 1000).toInt(), null, null,
                null, created, localUri = source.uri, isAudio = true)
        }
        return (matches + extraAudio).sortedWith(compareByDescending<CameraFile> { it.created }.thenByDescending { it.name })
    }

    fun closeProject() {
        if (multicamPickerRequest?.projectId == seenProject?.id) multicamPickerRequest = null
        val root = seenProject?.variantOf?.let { id -> projects.firstOrNull { it.id == id } }
        if (root != null) {
            showProject(root)
            return
        }
        seenProject = null
        editingMulticamId = null
        montageNote = null
    }

    /** The ✕ on a card: the clip leaves the project; the base goes with its last clip (see [Project.without]). */
    fun removeProjectClip(clip: ProjectClip) {
        // [saveProject] reloads the list, and the open project comes with it.
        seenProject?.let { saveProject(it.without(clip).editedByHand(), Phrase("Удалён видеоклип", "Deleted video clip")) }
    }

    /** Dragging a card along the strip: the piece takes another place in the project's order (see [Project.movedSequence]). */
    fun moveProjectClip(from: Int, to: Int) {
        seenProject?.let { saveProject(it.movedSequence(from, to).editedByHand(), Phrase("Перемещён видеоклип", "Moved video clip")) }
    }

    /** A still's length in the project, set by hand from its card (the slider opens on the length of a photo). */
    fun setClipLength(clip: ProjectClip, ms: Long) {
        seenProject?.let { p ->
            saveProject(
                p.copy(clips = p.clips.map { if (it == clip) it.copy(toMs = it.fromMs + ms) else it }).editedByHand(),
                Phrase("Изменена длительность клипа", "Changed clip duration"),
            )
        }
    }

    /** The scenario and dynamics the auto montage uses: a hand pick, kept in the project like the mix. */
    fun setProjectStyle(scenario: Scenario, dynamics: Dynamics, groupId: String? = null) {
        val p = seenProject ?: return
        val next = if (groupId == null) p.copy(scenario = scenario, dynamics = dynamics) else {
            val group = p.group(groupId) ?: return
            p.withGroup(group.copy(scenario = scenario, dynamics = dynamics))
        }
        if (next != p) saveProject(next, Phrase("Изменены настройки монтажа", "Changed montage settings"))
    }

    internal fun setCustomMontage(custom: Montage.Custom, groupId: String?) {
        val p = seenProject ?: return
        val next = if (groupId == null) p.copy(customMontage = custom) else {
            val group = p.group(groupId) ?: return
            p.withGroup(group.copy(customMontage = custom))
        }
        if (next != p) saveProject(next, Phrase("Изменены настройки монтажа", "Changed montage settings"))
    }

    internal fun setCameraPlan(groupId: String, camera: Int, plan: CameraPlan) {
        val project = seenProject ?: return
        val group = project.group(groupId) ?: return
        if (group.montage.takes.none { !it.cutaway && it.camera == camera }) return
        val plans = group.cameraPlans.mapValues { (id, value) ->
            if (id != camera && plan.role == CameraRole.PRIMARY && value.role == CameraRole.PRIMARY)
                value.copy(role = CameraRole.AUTO) else value
        } + (camera to plan)
        val next = project.withGroup(group.copy(cameraPlans = plans))
        if (next != project) saveProject(next, Phrase("Изменены роли камер", "Changed camera roles"))
    }

    internal fun setCutawayMode(groupId: String, mode: CutawayMode) {
        val project = seenProject ?: return
        val group = project.group(groupId) ?: return
        if (group.cutawayMode == mode) return
        saveProject(project.withGroup(group.copy(cutawayMode = mode)), Phrase("Изменены настройки монтажа", "Changed montage settings"))
        montageNote = null
    }

    /** True while the auto montage reads frames and cuts: the button waits, the sheet says what is happening. */
    var montageRunning by mutableStateOf(false)
        private set

    /** What the last auto montage made, in the language the interface is in now; null when there was none. */
    var montageNote by mutableStateOf<Phrase?>(null)
        private set

    /**
     * The auto montage (P3): every source range is walked like a take and cut into the track's musical slots, so four
     * long files become a whole cut instead of four cards. The previous list is kept for one undo; the sources' measured
     * energy is saved beside their clips (it is a property of the file range, not of this run). A project with a base
     * file or cutaways is left alone: that is the base mode's own montage, a separate step.
     */
    fun autoMontage(groupId: String? = null) {
        val current = seenProject ?: return
        val open = if (groupId == null) current.copy(clips = current.clips.filterNot(ProjectBranding::isSpecial)) else current
        if (montageRunning) return
        if (groupId != null) {
            val entry = open.group(groupId) ?: return
            val multicam = entry.montage
            val master = open.masterFor(entry) ?: return
            val source = master.source
            val usesAnalysis = Montage.usesMusicalTiming(entry.scenario, entry.customMontage)
            val analysisFailed = source.uri in musicFailed && (usesAnalysis || source.lengthMs <= 0L)
            if (analysisFailed || source.lengthMs <= 0L || usesAnalysis && source.uri in musicAnalysing) {
                montageNote = if (analysisFailed) Phrase("Не удалось определить длительность трека", "The track's length could not be read")
                    else Phrase("Дождитесь анализа трека", "Wait for the track analysis")
                return
            }
            val beats = source.beats
            val track = Montage.Track(
                beats = beats,
                offsetMs = master.fromMs,
                lengthMs = source.lengthMs,
                activeDropMs = source.activeDropMs,
                drops = source.drops,
                energy = musicPeaks(source.uri)?.let { Montage.intensities(it) }.orEmpty(),
                fallbackBeatMs = fallbackBeat(beats),
            )
            val slots = Montage.slots(entry.scenario, entry.dynamics, track,
                master.durationMs, System.currentTimeMillis(), entry.customMontage).map {
                it.copy(startMs = it.startMs + master.fromMs, endMs = it.endMs + master.fromMs)
            }
            val updated = multicam.autoSwitch(slots,
                alternateOften = entry.scenario != Scenario.CUSTOM || entry.customMontage.alternateOften,
                cutawayMode = entry.cutawayMode,
                drops = if (usesAnalysis || entry.cameraPlans.values.any { it.role == CameraRole.ACCENT })
                    (source.drops + listOfNotNull(source.activeDropMs)).toSet() else emptySet(),
                cameraPlans = entry.cameraPlans)
            saveProject(open.withGroup(entry.copy(montage = updated)),
                Phrase("Выполнен автомонтаж", "Ran auto montage"))
            val unfilled = updated.unfilledVideoMs(master.fromMs, master.sourceEndMs, manualOnly = false)
            montageNote = if (unfilled > 0) Phrase("Осталось без видео: %s", "Still without video: %s",
                arrayOf(cutawayTime(unfilled))) else Phrase("Монтаж обновлён", "Montage updated")
            return
        }
        if (open.clips.none { !MulticamGroup.isCard(it.file) }) {
            montageNote = Phrase("Сначала добавьте файлы в проект", "Add files to the project first")
            return
        }
        if (open.baseFile != null || open.covers.isNotEmpty()) {
            montageNote = Phrase(
                "Для проекта с основой АВТО будет отдельным шагом",
                "For a project with a base file the auto montage is a separate step",
            )
            return
        }
        val rootAudio = open.audioClips.filterNot { MulticamGroup.isMaster(it.id) }
        val sources = rootAudio.map { it.source }
        val usesAnalysis = Montage.usesMusicalTiming(open.scenario, open.customMontage)
        val analysisFailed = sources.any { it.uri in musicFailed && (usesAnalysis || it.lengthMs <= 0L) }
        if (analysisFailed || sources.any { it.lengthMs <= 0L || usesAnalysis && it.uri in musicAnalysing }) {
            montageNote = if (analysisFailed) {
                Phrase("Не удалось определить длительность трека", "The track's length could not be read")
            } else {
                Phrase("Дождитесь анализа трека", "Wait for the track analysis")
            }
            return
        }
        if (sources.isNotEmpty() && open.audioEndMs <= 0L) {
            montageNote = Phrase(
                "В выбранной части трека нет длительности",
                "The chosen part of the track has no length",
            )
            return
        }
        // A rerun is built from the material before the last auto montage, never from its small result pieces.
        val base = open.montageBase()
        if (base.isEmpty()) {
            montageNote = Phrase("Не из чего собирать — проверьте куски проекта", "Nothing to cut — check the project's clips")
            return
        }
        montageRunning = true
        montageNote = null
        val before = current.clips
        val ending = before.filter(ProjectBranding::isEnding)
        scope.launch {
            try {
                var project = open.copy(clips = base)
                if (project.scenario == Scenario.MUSIC || project.scenario == Scenario.ACTION) {
                    project = project.copy(clips = measureEnergies(project))
                }
                // A hand edit while the frames were being read wins: the montage must not overwrite work it never saw.
                val current = seenProject
                if (current?.id != project.id || current.clips != before || current.audioClips != open.audioClips ||
                    current.scenario != open.scenario || current.dynamics != open.dynamics || current.customMontage != open.customMontage
                ) {
                    montageNote = Phrase("Проект изменился — АВТО не тронул его", "The project changed — the montage left it alone")
                    return@launch
                }
                val audio = AudioLane(rootAudio)
                val beats = audio.marks { it.beats }
                val track = Montage.Track(
                    beats = beats,
                    lengthMs = rootAudio.maxOfOrNull { it.endMs } ?: 0L,
                    activeDropMs = audio.marks { listOfNotNull(it.activeDropMs) }.firstOrNull(),
                    drops = audio.marks { it.drops },
                    energy = audio.energy(::musicPeaks),
                    fallbackBeatMs = fallbackBeat(beats),
                )
                if (project.multicamGroups.isNotEmpty()) {
                    val result = project.montageAroundGroups(track, project.createdMs xor System.currentTimeMillis())
                    saveProject(current.autoMontaged(result), Phrase("Выполнен автомонтаж", "Ran auto montage"))
                    montageNote = Phrase("Монтаж обновлён", "Montage updated")
                    return@launch
                }
                val result = Montage.montage(
                    scenario = project.scenario,
                    dynamics = project.dynamics,
                    pool = project.sequence.map { Montage.Source(it) },
                    track = track,
                    seed = project.createdMs xor System.currentTimeMillis(),
                    custom = project.customMontage,
                )
                if (result.unchanged) {
                    montageNote = Phrase(
                        "Содержимое и порядок не изменятся — добавьте другие файлы или музыку",
                        "The content and order would not change — add other files or music",
                    )
                    return@launch
                }
                if (result.clips.isEmpty()) {
                    montageNote = Phrase("Не из чего собирать — проверьте куски проекта", "Nothing to cut — check the project's clips")
                    return@launch
                }
                val next = current.copy(clips = project.clips + ending).autoMontaged(result.clips)
                if (next == project) {
                    montageNote = Phrase(
                        "Содержимое и порядок не изменятся — добавьте другие файлы или музыку",
                        "The content and order would not change — add other files or music",
                    )
                    return@launch
                }
                saveProject(next, Phrase("Выполнен автомонтаж", "Ran auto montage"))
                montageNote = if (result.usedMs < result.targetMs - 1_000L) {
                    Phrase(
                        "Материала хватило на %s из %s",
                        "The material filled %s of %s",
                        arrayOf(
                            formatDuration((result.usedMs / 1000L).toInt()),
                            formatDuration((result.targetMs / 1000L).toInt()),
                        ),
                    )
                } else {
                    Phrase("Монтаж обновлён", "Montage updated")
                }
                log("АВТО: ${result.clips.size} кусков, ${result.usedMs} из ${result.targetMs} мс, слотов ${result.slots}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("АВТО: ${e.message}")
                montageNote = Phrase("Не удалось собрать автоматически", "The auto montage failed")
            } finally {
                montageRunning = false
            }
        }
    }

    /** «Отменить авто»: the exact pieces from before the last auto montage. */
    fun undoAutoMontage() {
        val p = seenProject ?: return
        val next = p.undoAutoMontage()
        if (next != p) {
            saveProject(next, Phrase("Отменён автомонтаж", "Reverted auto montage"))
            montageNote = Phrase("Авто отменено", "The auto montage was undone")
        }
    }

    /**
     * The movement of every video source that has no measured energy yet: five frames across its range, through the
     * same frame reader the film strip uses. A decode that fails is simply «not measured» — the montage still runs.
     */
    private suspend fun measureEnergies(p: Project): List<ProjectClip> {
        val cache = HashMap<String, Double?>()
        return p.sequence.map { clip ->
            if (clip.role == ProjectClip.Role.STILL || clip.energy != null) return@map clip
            val file = projectFile(clip.file) ?: return@map clip
            val key = "${clip.file}@${clip.fromMs}-${clip.toMs}"
            val energy = cache.getOrPut(key) { measureEnergy(clip, file) }
            if (energy != null) clip.copy(energy = energy) else clip
        }
    }

    /** Five small frames of one range, scored 0…1; null when fewer than two frames could be read. */
    private suspend fun measureEnergy(clip: ProjectClip, file: CameraFile): Double? = withContext(Dispatchers.IO) {
        val reader = openFrameReader(file) ?: return@withContext null
        try {
            val span = (clip.toMs - clip.fromMs).coerceAtLeast(1L)
            val frames = (1..5).mapNotNull { n ->
                val at = clip.fromMs + span * n / 6
                val frame = reader.frame(at, 96) ?: return@mapNotNull null
                try {
                    ClipEnergy.of(frame)
                } finally {
                    frame.recycle()
                }
            }
            if (frames.size < 2) null else ClipEnergy.score(frames)
        } catch (e: RuntimeException) {
            log("энергия ${clip.file}: ${e.message}")
            null
        } finally {
            reader.close()
        }
    }

    /** The track's usual step, for a fallback grid and one-beat accents: the median gap of its own beats. */
    private fun fallbackBeat(beats: List<Long>): Long {
        val gaps = beats.zipWithNext().map { it.second - it.first }.filter { it > 0L }.sorted()
        return gaps.getOrNull(gaps.size / 2)?.coerceIn(120L, 2_000L) ?: 500L
    }

    /** The file a clip refers to: the camera's list, the phone's copies, or a file added to the gallery. */
    internal fun ensureProjectEnding(project: Project) {
        val current = projects.firstOrNull { it.id == project.id } ?: return
        val updated = ProjectBranding.addEnding(current)
        if (updated != current) saveProject(updated, Phrase("Добавлена финальная заставка", "Added ending card"))
    }

    internal fun addProjectEnding(projectId: String, file: CameraFile? = null) {
        if (file == null) {
            val current = projects.firstOrNull { it.id == projectId } ?: return
            saveProject(ProjectBranding.setEnding(current), Phrase("Добавлена финальная заставка", "Added ending card"))
            return
        }
        scope.launch {
            val length = videoDurationMs(file.copy(durationSec = null)) ?: file.durationSec?.times(1_000L)
            if (length == null || length <= 0L) {
                message = tr("Не удалось открыть видео", "Could not open the video")
                return@launch
            }
            val current = projects.firstOrNull { it.id == projectId } ?: return@launch
            saveProject(ProjectBranding.setEnding(current, ProjectClip(file.name, 0, length, customEnding = true)),
                Phrase("Добавлена финальная заставка", "Added ending card"))
        }
    }

    @Synchronized
    private fun endingFile(): CameraFile {
        val name = ProjectBranding.ENDING
        val media = File(app.filesDir, "editline-ending-v2.mp4")
        if (!media.isFile) {
            val tmp = File.createTempFile("editline-", ".mp4", app.filesDir)
            try {
                app.resources.openRawResource(R.raw.editline_outro)
                    .use { input -> tmp.outputStream().use { input.copyTo(it) } }
                check(tmp.renameTo(media))
            } finally {
                tmp.delete()
            }
        }
        return CameraFile("/internal/$name", media.length(), 2, 1080, 1080, 30, null,
            localUri = android.net.Uri.fromFile(media).toString())
    }

    fun projectFile(name: String): CameraFile? =
        (if (name == ProjectBranding.ENDING) endingFile() else null)
            ?: ProjectSolid.colour(name)?.let { solidFile(name, it) }
            ?: (if (name == ProjectBranding.PADDING) solidFile(name, seenProject?.backgroundColour ?: 0xff000000.toInt()) else null)
            ?: (if (name == Multicam.GAP_FILE || MulticamGroup.isCard(name)) multicamGap()
                else files.firstOrNull { it.name == name } ?: localFiles.firstOrNull { it.name == name })
                ?.also { if (!it.isOnPhone) seenFiles[name] = it }

    @Synchronized
    private fun solidFile(name: String, colour: Int): CameraFile {
        val directory = File(app.cacheDir, "project-solids").apply { mkdirs() }
        val image = File(directory, "${colour.toUInt().toString(16)}.png")
        if (!image.isFile) {
            val bitmap = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
            val temp = File.createTempFile("solid-", ".tmp", directory)
            try {
                bitmap.eraseColor(colour)
                temp.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                check(temp.renameTo(image))
            } finally {
                bitmap.recycle()
                temp.delete()
            }
        }
        return CameraFile("/internal/$name", image.length(), null, 32, 18, null, null,
            localUri = android.net.Uri.fromFile(image).toString())
    }

    internal fun setProjectWorkArea(projectId: String, start: Long?, end: Long?) {
        val project = projects.firstOrNull { it.id == projectId } ?: return
        val next = project.copy(workInMs = start, workOutMs = end)
        if (next != project) writeProject(next)
    }

    internal fun setProjectFrame(frame: ProjectFrame, colour: Int, watermark: Boolean, projectId: String? = seenProject?.id) {
        val project = projects.firstOrNull { it.id == projectId } ?: return
        val source = project.frame
        val settings = frame.copy(sourceWidth = source.sourceWidth, sourceHeight = source.sourceHeight,
            sourceBitrate = source.sourceBitrate, sourceFile = source.sourceFile)
        val action = if (settings == source && watermark == project.exportWatermark) Phrase("Изменён фон проекта", "Changed project background")
            else Phrase("Настройки проекта", "Project settings")
        saveProject(project.copy(frame = settings, backgroundColour = colour, exportWatermark = watermark), action)
    }

    internal fun setClipFraming(index: Int, expected: ProjectClip, framing: ClipFraming) {
        val project = seenProject ?: return
        if (project.clips.getOrNull(index) != expected || framing == expected.framing) return
        val clips = project.clips.toMutableList().apply { set(index, expected.copy(framing = framing)) }
        saveProject(project.copy(clips = clips).editedByHand(), Phrase("Кадрирование", "Framing"))
    }

    internal fun setShotCrop(index: Int, expected: ProjectClip, shot: Multicam.Shot, crop: SourceCrop?) {
        val project = seenProject ?: return
        if (project.clips.getOrNull(index) != expected) return
        val next = expected.shotCrops.replaceShotCrop(shot, crop)
        if (next == expected.shotCrops) return
        val clips = project.clips.toMutableList().apply { set(index, expected.copy(shotCrops = next)) }
        saveProject(project.copy(clips = clips).editedByHand(), Phrase("Кроп плана", "Shot crop"))
    }

    internal fun setVideoLayers(index: Int, expected: ProjectClip, layers: VideoLayers?, section: LongRange? = null) {
        val project = seenProject ?: return
        val clip = project.clips.getOrNull(index) ?: return
        if (clip != expected) return
        val next = clip.withVideoLayers(layers, section)
        if (clip == next) return
        val clips = project.clips.toMutableList().apply { set(index, next) }
        saveProject(project.copy(clips = clips).editedByHand(), Phrase("Изменена композиция кадра", "Edited video composition"))
    }

    internal suspend fun layoutSourceLength(name: String): Long? {
        val file = previewFile(name) ?: return null
        return videoDurationMs(file.copy(durationSec = null))?.takeIf { it > 0L }
            ?: file.durationSec?.times(1_000L)?.takeIf { it > 0L }
    }

    internal suspend fun addVideoOverlay(projectId: String, file: CameraFile, at: Long): ProjectVideoOverlay? {
        val length = (videoDurationMs(file.copy(durationSec = null)) ?: file.durationSec?.times(1_000L))
            ?.takeIf { it > 0L } ?: return null
        val project = seenProject?.takeIf { it.id == projectId } ?: return null
        val layer = ProjectVideoOverlay(java.util.UUID.randomUUID().toString(), at.coerceAtLeast(0L), length, length,
            VideoLayers(extra = listOf(VideoLayer(file.name))))
        saveProject(project.copy(videoOverlays = project.videoOverlays + layer), Phrase("Добавлено видеоналожение", "Added video overlay"))
        return layer
    }

    internal fun saveVideoOverlay(original: ProjectVideoOverlay, next: ProjectVideoOverlay?) {
        val project = seenProject ?: return
        if (original !in project.videoOverlays || original == next) return
        saveProject(project.copy(videoOverlays = project.videoOverlays.mapNotNull { if (it.id == original.id) next else it }),
            Phrase("Изменено видеоналожение", "Edited video overlay"))
    }

    internal fun setOverlayAudio(id: String, volume: Double? = null, toggle: Boolean = false) {
        val overlay = seenProject?.videoOverlays?.firstOrNull { it.id == id } ?: return
        saveVideoOverlay(overlay, overlay.copy(volume = volume?.coerceIn(0.0, 1.0) ?: overlay.volume,
            muted = if (toggle) !overlay.muted else overlay.muted))
    }

    internal fun overlayAudioSources(project: Project, rendered: List<ProjectClip>): VideoOverlayAudioSources {
        val camera = mutableMapOf<String, CameraFile>()
        fun sourceUri(name: String): String? {
            val file = previewFile(name)?.takeIf { it.kind == MediaKind.VIDEO } ?: return null
            return file.localUri ?: run {
                if (conn != ConnState.Connected || file.name in missingFiles) return null
                "video-overlay-camera:${session.cameraName}:${file.uri}:${file.size}:${file.created}".also { camera[it] = file }
            }
        }
        val overlays = project.videoOverlays.mapNotNull { overlay -> sourceUri(overlay.source.file)?.let(overlay::audioClip) }
        val zones = layoutAudioSpans(rendered).mapNotNull { span ->
            val uri = sourceUri(span.file) ?: return@mapNotNull null
            ProjectAudioClip("layout:${span.slot}:${span.startMs}",
                ProjectMusic(uri, name = span.file, lengthMs = span.fromMs + span.durationMs),
                startMs = span.startMs, fromMs = span.fromMs, toMs = span.fromMs + span.durationMs, volume = span.volume)
        }
        return VideoOverlayAudioSources(overlays + zones, camera)
    }

    private suspend fun projectFrameInput(file: CameraFile, frame: ProjectFrame): ProjectFrame? = withContext(Dispatchers.IO) {
        try {
            val source = withMulticamExtractor(file) { open -> exportSource(file.size, open) }
            frame.copy(sourceWidth = source.width, sourceHeight = source.height,
                sourceBitrate = source.originalBitrate, sourceFile = file.name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("формат проекта ${file.name}: ${e.message}")
            null
        }
    }

    internal suspend fun initialiseProjectFrame(projectId: String, file: CameraFile) {
        val project = projects.firstOrNull { it.id == projectId && !it.frame.hasSource } ?: return
        val frame = projectFrameInput(file, project.frame) ?: return
        val current = projects.firstOrNull { it.id == projectId && !it.frame.hasSource } ?: return
        writeProject(current.copy(frame = current.frame.copy(sourceWidth = frame.sourceWidth,
            sourceHeight = frame.sourceHeight, sourceBitrate = frame.sourceBitrate, sourceFile = frame.sourceFile)))
    }

    internal fun saveSolidClip(existing: ProjectClip?, colour: Int, durationMs: Long) {
        val project = seenProject ?: return
        val solid = ProjectSolid.clip(colour, durationMs, existing)
        val index = existing?.let(project.clips::indexOf) ?: -1
        if (existing != null && index < 0) return
        val clips = if (index >= 0) project.clips.toMutableList().apply { set(index, solid) } else project.clips + solid
        val action = if (index >= 0) Phrase("Изменён однотонный клип", "Edited solid clip")
            else Phrase("Добавлен однотонный клип", "Added solid clip")
        saveProject(project.copy(clips = clips).editedByHand(), action)
    }
    private fun multicamGap(): CameraFile {
        val black = File(frameDir, Multicam.GAP_FILE)
        if (!black.exists()) {
            val bitmap = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLACK) }
            try { saveAtomically(black, bitmap) } finally { bitmap.recycle() }
        }
        return CameraFile("/internal/${Multicam.GAP_FILE}", null, null, 16, 9, null, null,
            localUri = android.net.Uri.fromFile(black).toString())
    }

    /** The shooting time of a project's source: the list's date first, then the name (it survives the file being away). */
    private fun projectClipCreated(name: String): LocalDateTime? =
        projectFile(name)?.created ?: seenFiles[name]?.created ?: CameraFile.createdFromName(name)

    /**
     * The file the preview should play: a local copy when there is one, even with the camera connected — it is faster,
     * carries no Wi-Fi latency at the joins, and is the one the low-resolution proxy is made from. The camera's LRV is
     * only a fallback for a file that has not been downloaded.
     */
    fun previewFile(name: String): CameraFile? =
        localFiles.firstOrNull { it.name == name } ?: projectFile(name)

    /** The camera's files of projects as last seen: the project goes on showing them while the camera is away. */
    private val seenFiles = HashMap<String, CameraFile>()

    /**
     * A project's file that is out of reach (the camera is away, or this file is not on its card now): as last seen, or
     * known only by its name. Nothing is asked of the camera for it — its pictures come from the phone's caches.
     */
    fun offlineFile(name: String): CameraFile =
        seenFiles[name] ?: CameraFile("/DCIM/Camera01/$name", null, null, null, null, null, null)

    /** Frames of project cards kept on disk, so a project still shows its pieces with the camera away (see [offlineStill]). */
    private val frameDir = File(app.cacheDir, "frames").apply { mkdirs() }

    private fun frameFile(file: CameraFile, ms: Long) = File(frameDir, "${file.name}@$ms.jpg")

    /**
     * The picture that stands in the preview for a piece out of reach, as a file URI the player can show: the piece's
     * own card frame, else its file's tile, else black — the preview always has something to hold for the piece's length.
     */
    suspend fun offlineStill(file: CameraFile, ms: Long): String = withContext(Dispatchers.IO) {
        val frame = frameFile(file, ms).takeIf { it.exists() }
            ?: File(thumbDir, file.name + ".jpg").takeIf { it.exists() }
            ?: File(frameDir, "_black.jpg").also { black ->
                if (!black.exists()) saveAtomically(black, Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLACK) })
            }
        android.net.Uri.fromFile(frame).toString()
    }

    fun renameProject(p: Project, name: String) {
        val current = projects.firstOrNull { it.id == p.id } ?: return
        saveProject(current.copy(name = name.trim()), Phrase("Переименован проект", "Renamed project"))
    }

    fun deleteProject(p: Project) {
        val root = projectRoot(p)
        val wasOpen = seenProject?.id == p.id
        val deleted = if (root.id == p.id) projectVariants(p) + p else listOf(p)
        deleted.forEach {
            projectHistory.remove(it.id)
            projectStore.delete(it)
        }
        reloadProjects()
        if (wasOpen && p.id != root.id && seenProject == null) showProject(root)
    }

    // ---------- a project's music: the picked track, its wave and its grid (P2) ----------

    /**
     * A track's wave waits on the phone between openings: one small file per picked uri (the [TrackAudio.BUCKETS]
     * columns), so a project opened again draws at once instead of decoding the track again.
     */
    private val trackDir = File(app.cacheDir, "tracks").apply { mkdirs() }

    private fun trackFile(uri: String): File = File(
        trackDir,
        java.security.MessageDigest.getInstance("SHA-1").digest(uri.toByteArray())
            .joinToString("") { "%02x".format(it) }.take(24) + ".w25v2",
    )

    /** The wave of a track as last analysed (one value 0…1 per [TrackAudio.BUCKET_MS]), or null while there is none. */
    fun musicPeaks(uri: String): FloatArray? {
        val f = trackFile(uri)
        if (!f.exists()) return null
        return runCatching {
            java.io.DataInputStream(f.inputStream().buffered()).use { s -> FloatArray((f.length() / 4).toInt()) { s.readFloat() } }
        }.onFailure { log("музыка: ${it.message}") }.getOrNull()
    }

    /** Bumped when a track's analysis lands: the lane redraws what came of it. */
    var musicVersion by mutableIntStateOf(0)
        private set

    /** Tracks the phone could not read (a broken file, a permission taken away): the lane says so, not «waiting». */
    var musicFailed by mutableStateOf<Set<String>>(emptySet())
        private set

    /**
     * Tracks being read right now: the lane's effect and a fresh pick must not decode the same file twice. It is
     * observable because the wave lands before the grid and drops do, so «peaks are here» no longer means «analysis
     * has finished» — the lane has to keep saying that it is still working.
     */
    var musicAnalysing by mutableStateOf<Set<String>>(emptySet())
        private set
    internal data class MusicReanalysis(
        val projectId: String,
        val name: String,
        val stage: kotlinx.coroutines.flow.StateFlow<TrackAudio.Stage>,
    )
    private val reanalysisByUri = mutableStateMapOf<String, MusicReanalysis>()

    internal fun musicReanalyses(projectId: String): List<MusicReanalysis> =
        reanalysisByUri.values.filter { it.projectId == projectId }

    fun updateAudioClip(id: String, action: Phrase, change: (ProjectAudioClip) -> ProjectAudioClip) {
        val p = seenProject ?: return
        saveProject(p.copy(audioClips = p.audioClips.map {
            if (it.id != id) it
            else if (MulticamGroup.isMaster(id)) {
                val edited = change(it).copy(startMs = it.startMs)
                edited.takeIf { clip -> clip.durationMs > 0L } ?: it
            }
            else change(it)
        }), action)
    }

    internal fun removeAudioCrossfade(tapped: AudioOverlap) {
        val project = seenProject ?: return
        val tracks = separateAudioCrossfade(project.audioClips, tapped.left.id, tapped.right.id)
        if (tracks != project.audioClips) saveProject(project.copy(audioClips = tracks), Phrase("Изменён кроссфейд", "Changed crossfade"))
    }

    internal fun moveProjectAudioClip(id: String, startMs: Long, row: Int) {
        val project = seenProject ?: return
        val tracks = placeAudioInRow(project.audioClips, id, startMs, row)
        if (tracks != project.audioClips) saveProject(project.copy(audioClips = tracks), Phrase("Перемещён аудиоклип", "Moved audio clip"))
    }

    internal fun addVoiceover(projectId: String, file: File, startMs: Long, playedMs: Long, gain: Double, recordedAtMs: Long) {
        scope.launch {
            val duration = withContext(Dispatchers.IO) {
                runCatching {
                    android.media.MediaMetadataRetriever().use { reader ->
                        reader.setDataSource(file.path)
                        reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong()
                    }
                }.getOrNull()
            }
            val project = projects.firstOrNull { it.id == projectId }
            if (project == null || duration == null || minOf(playedMs, duration) < 200L) {
                file.delete()
                message = tr("Не удалось сохранить дубляж", "Could not save voiceover")
                return@launch
            }
            val name = tr("Дубляж", "Voiceover") + " · " + formatDuration((startMs / 1000L).toInt())
            val source = ProjectMusic(android.net.Uri.fromFile(file).toString(), name,
                lengthMs = duration, gridEdited = true, dropsEdited = true, recordedAtMs = recordedAtMs)
            val clip = ProjectAudioClip(file.nameWithoutExtension, source, startMs = startMs,
                toMs = minOf(playedMs, duration), volume = gain, voiceover = true)
            saveProject(project.copy(audioClips = project.audioClips + clip), Phrase("Записан дубляж", "Recorded voiceover"))
            if (seenProject?.id == projectId) selectAudioClip(clip.id)
        }
    }

    fun editProjectAudioSource(clipId: String, action: Phrase, change: (ProjectMusic) -> ProjectMusic): Boolean {
        val p = seenProject ?: return false
        val source = p.audioClips.firstOrNull { it.id == clipId }?.source ?: return false
        val updated = change(source)
        if (updated == source) return false
        saveProject(p.copy(audioClips = p.audioClips.map { clip ->
            if (clip.source.uri == source.uri) clip.copy(source = updated) else clip
        }), action)
        return true
    }

    internal fun deleteTempoAnchor(clipId: String, at: Long): Boolean =
        editProjectAudioSource(clipId, Phrase("Удалена опора темпа", "Deleted tempo anchor")) { music ->
            if (music.tempoAnchors.none { it.atMs == at }) music
            else music.withTempoAnchors(music.tempoAnchors.filterNot { it.atMs == at })
        }

    fun setProjectClickVolume(value: Double) {
        val p = seenProject ?: return
        saveProject(p.copy(clickVolume = value.coerceIn(0.0, 1.0)), Phrase("Изменена громкость клика", "Changed click volume"))
    }

    /** The project's own music level: it survives removing the track, just as the track's sound under it does. */
    fun setProjectMusicVolume(value: Double) {
        val p = seenProject ?: return
        val level = value.coerceIn(0.0, 1.0)
        if (level != p.musicVolume) saveProject(p.copy(musicVolume = level), Phrase("Изменена громкость музыки", "Changed music volume"))
    }

    /** The project's own level for the clips' sound under the music (0 — music only, 1 — as recorded). */
    fun setProjectVideoVolume(value: Double) {
        val p = seenProject ?: return
        val level = value.coerceIn(0.0, 1.0)
        if (level != p.videoVolume) saveProject(p.copy(videoVolume = level), Phrase("Изменена громкость видео", "Changed video volume"))
    }

    /** The ✕ on the lane: the project has no music (the track itself stays on the phone). */
    fun removeProjectMusic(id: String) {
        val p = seenProject ?: return
        if (MulticamGroup.isMaster(id)) return
        saveProject(p.copy(audioClips = p.audioClips.filterNot { it.id == id }), Phrase("Удалён аудиоклип", "Deleted audio clip"))
    }

    /**
     * The music's grid edited by hand (a tap tempo, a nudge, a shift, a halved or doubled pace): [change] gets the beats
     * as they stand and the track's length, and gives the new grid. Nothing is written when the change gives the same
     * beats back — a hand-made grid is kept as it was made.
     */
    fun editMusicGrid(clipId: String, change: (beats: List<Long>, lengthMs: Long) -> List<Long>) {
        val p = seenProject ?: return
        val clip = p.audioClips.firstOrNull { it.id == clipId } ?: return
        val music = clip.source
        if (music.tempoAnchors.isNotEmpty()) return
        val length = music.lengthMs.coerceAtLeast(music.beats.lastOrNull() ?: 0L)
        val next = change(music.beats, length)
        if (next.isEmpty() || next == music.beats) return
        // A hand-made grid is marked: a later detector may improve an automatic grid, never this one.
        editProjectAudioSource(clip.id, Phrase("Изменена сетка битов", "Edited beat grid")) {
            it.copy(beats = next, gridEdited = true, gridVersion = BeatGrid.ANALYSIS_VERSION)
        }
    }

    /**
     * Debug: the real analysis of one file on the phone, end to end — the decoder, the same [TrackAudio.analyse] the
     * project uses, and the numbers the lane would receive. Used to compare the detector against real tracks without
     * picking each one in the interface; the file is never changed.
     */
    fun debugMusic(path: String) {
        if (!debuggable) return
        scope.launch {
            val file = File(path)
            if (!file.exists()) {
                log("DEBUG музыка: файла нет — $path")
                return@launch
            }
            val startedAt = android.os.SystemClock.elapsedRealtime()
            val found = withContext(Dispatchers.IO) {
                runCatching { TrackAudio.analyse(file) }.onFailure { log("DEBUG музыка: ${it.message}") }.getOrNull()
            }
            if (found == null) {
                log("DEBUG музыка: не читается — ${file.name}")
                return@launch
            }
            val took = android.os.SystemClock.elapsedRealtime() - startedAt
            val beats = found.beats
            val firstGap = beats.take(8).zipWithNext { a, b -> b - a }.sorted().getOrNull(3)
            log(
                "DEBUG музыка ${file.name}: %.1f BPM, уверенность %.3f, ударов %d, первый %d, последний %d, начало-шаг %s, дроп %s, длина %d, за %d мс".format(
                    found.bpm, found.confidence, beats.size, beats.firstOrNull() ?: -1L,
                    beats.lastOrNull() ?: -1L, firstGap?.toString() ?: "нет",
                    found.profile?.drops?.takeIf { it.isNotEmpty() }?.joinToString(",") ?: "нет", found.lengthMs, took,
                ),
            )
        }
    }

    /**
     * The wave and the grid of [music] in the background: the wave to a small file on the phone, the grid into the
     * project's JSON (a cut snaps to it, P3). A track already analysed is not decoded again.
     */
    fun analyseMusic(music: ProjectMusic) = analyseMusic(music, mode = music.analysisMode, projectId = null)

    fun reanalyseProjectMusic(clipId: String, mode: AudioAnalysisMode) {
        val project = seenProject ?: return
        val source = project.audioClips.firstOrNull { it.id == clipId }?.source ?: return
        analyseMusic(source, mode, project.id)
    }

    fun reanalyseProjectTempo(clipId: String, deep: Boolean) {
        val project = seenProject ?: return
        val source = project.audioClips.firstOrNull { it.id == clipId }?.source ?: return
        analyseMusic(source, source.analysisMode, project.id, deep)
    }

    private fun analyseMusic(music: ProjectMusic, mode: AudioAnalysisMode, projectId: String?, tempoOnly: Boolean? = null) {
        if (music.uri in musicAnalysing) return
        val replacing = projectId != null
        if (!replacing && music.uri in musicFailed) return
        // A current grid and its drops are kept. An automatic grid from an older detector is read again: real tracks got
        // grids that began 51 and 84 seconds in, and asking every project to re-pick its track would hide the fix. The
        // drops have their own version, so a grid edited by hand is never overwritten while its drops can still be updated.
        val gridCached = music.gridEdited ||
            (music.lengthMs > 0L && music.gridVersion >= BeatGrid.ANALYSIS_VERSION)
        val dropsCached = music.dropsEdited || music.dropVersion >= AudioAccents.VERSION
        if (!replacing && gridCached && dropsCached && musicPeaks(music.uri) != null) return
        val uri = android.net.Uri.parse(music.uri)
        val stage = projectId?.let {
            kotlinx.coroutines.flow.MutableStateFlow(TrackAudio.Stage.READING).also { progress ->
                reanalysisByUri[music.uri] = MusicReanalysis(it, music.name, progress)
            }
        }
        musicAnalysing += music.uri
        scope.launch {
            try {
                val found = withContext(Dispatchers.IO) {
                    runCatching { TrackAudio.analyse(app, uri, mode, tempoOnly ?: music.deepTempo, tempoOnly != null) {
                        if (stage != null) stage.value = it
                    } }
                        .onFailure { log("музыка ${music.name}: ${it.message}") }
                        .getOrNull()
                }
                if (found == null) {
                    if (replacing) message = tr("Не удалось повторить анализ", "Could not reanalyse audio")
                    else musicFailed = musicFailed + music.uri
                    return@launch
                }
                if (stage != null) stage.value = TrackAudio.Stage.APPLYING
                withContext(Dispatchers.IO) {
                    runCatching { writePeaks(music.uri, found.peaks) }.onFailure { log("музыка: ${it.message}") }
                }
                // What the analysis made of the track: the numbers to look at when a grid or a drop is out of place.
                log(
                    "музыка ${music.name}: %.1f BPM, %d ударов (первый %d), %s, уверенность %.2f, дроп %s, длина %d мс, задержка кодека %d мс".format(
                        found.bpm, found.beats.size, found.beats.firstOrNull() ?: -1L,
                        if (found.beats.isEmpty()) "сетки нет" else "сетка v${BeatGrid.ANALYSIS_VERSION}",
                        found.confidence,
                        found.profile?.drops?.takeIf { it.isNotEmpty() }?.joinToString(",") ?: "нет", found.lengthMs, found.delayMs,
                    ),
                )
                musicFailed = musicFailed - music.uri
                musicVersion++
                if (replacing) {
                    val target = projects.firstOrNull { it.id == projectId } ?: return@launch
                    val current = target.audioClips.firstOrNull { it.source.uri == music.uri }?.source ?: return@launch
                    if (tempoOnly != null) {
                        if (found.beats.isNotEmpty()) {
                            val updated = current.copy(beats = found.beats, tempoBase = null, gridEdited = false,
                                lengthMs = current.lengthMs.takeIf { it > 0L } ?: found.lengthMs,
                                gridVersion = BeatGrid.ANALYSIS_VERSION, gridConfidence = found.confidence, deepTempo = tempoOnly)
                                .withTempoAnchors(current.tempoAnchors)
                            saveProject(target.copy(audioClips = target.audioClips.map { clip ->
                                if (clip.source.uri == music.uri) clip.copy(source = updated) else clip
                            }), Phrase("Повторно проанализирован темп", "Reanalysed tempo"))
                            message = tr("Анализ темпа завершён", "Tempo analysis complete")
                        } else message = tr("Не удалось найти бит", "No beat found")
                        return@launch
                    }
                    if (current.drops != music.drops || current.activeDropMs != music.activeDropMs ||
                        current.dropsEdited != music.dropsEdited || current.analysisMode != music.analysisMode
                    ) {
                        message = tr("Дропы изменились во время анализа", "Drops changed during analysis")
                        return@launch
                    }
                    val drops = found.profile?.drops.orEmpty()
                    val updated = current.copy(
                        lengthMs = current.lengthMs.takeIf { it > 0L } ?: found.lengthMs,
                        beats = if (current.gridEdited) current.beats else found.beats,
                        gridVersion = if (current.gridEdited) current.gridVersion else BeatGrid.ANALYSIS_VERSION,
                        gridConfidence = if (current.gridEdited) current.gridConfidence else found.confidence,
                        drops = drops,
                        activeDropMs = drops.firstOrNull(),
                        dropsEdited = false,
                        dropVersion = AudioAccents.VERSION,
                        analysisMode = mode,
                        detectedMode = found.detectedMode,
                        tempoBase = if (current.gridEdited) current.tempoBase else null,
                    ).withTempoAnchors(current.tempoAnchors)
                    saveProject(
                        target.copy(audioClips = target.audioClips.map { clip ->
                            if (clip.source.uri == music.uri) clip.copy(source = updated) else clip
                        }),
                        Phrase("Повторно проанализирован трек", "Reanalysed audio"),
                    )
                    message = tr("Анализ завершён. Меток: %s", "Analysis complete. Markers: %s").format(drops.size)
                    return@launch
                }
                // The grid and the profile go into whichever project still holds this track: it may have been replaced
                // meanwhile. A hand-made grid is never written over; an older automatic one is brought up to date. The
                // drops are versioned on their own, so even a hand-edited grid gets the new drops.
                fun updated(project: Project): Project = project.copy(audioClips = project.audioClips.map { clip ->
                    val m = clip.source
                    if (m.uri != music.uri || m.analysisMode != mode) return@map clip
                    val newDrops = !m.dropsEdited && m.dropVersion < AudioAccents.VERSION
                    val newGrid = !m.gridEdited && (m.gridVersion < BeatGrid.ANALYSIS_VERSION ||
                        newDrops && found.detectedMode == AudioAnalysisMode.SPEECH)
                    val drops = if (newDrops) found.profile?.drops.orEmpty() else m.drops
                    clip.copy(source = m.copy(
                        beats = if (newGrid) found.beats else m.beats,
                        lengthMs = if (m.lengthMs == 0L) found.lengthMs else m.lengthMs,
                        drops = drops,
                        activeDropMs = m.activeDropMs?.takeIf { it in drops } ?: drops.firstOrNull(),
                        gridVersion = if (newGrid) BeatGrid.ANALYSIS_VERSION else m.gridVersion,
                        dropVersion = if (newDrops) AudioAccents.VERSION else m.dropVersion,
                        gridConfidence = if (newGrid) found.confidence else m.gridConfidence,
                        detectedMode = if (newDrops) found.detectedMode else m.detectedMode,
                        tempoBase = if (newGrid) null else m.tempoBase,
                    ).withTempoAnchors(m.tempoAnchors))
                })
                for (history in projectHistory.values) {
                    for (i in history.undo.indices) {
                        val step = history.undo[i]
                        history.undo[i] = step.copy(project = updated(step.project))
                    }
                    for (i in history.redo.indices) {
                        val step = history.redo[i]
                        history.redo[i] = step.copy(project = updated(step.project))
                    }
                }
                projects.forEach { held ->
                    val next = updated(held)
                    if (next != held) writeProject(next)
                }
            } finally {
                if (replacing) reanalysisByUri.remove(music.uri)
                musicAnalysing -= music.uri
            }
        }
    }

    private val audioRenderLock = kotlinx.coroutines.sync.Mutex()

    private suspend fun renderProjectAudio(clips: List<ProjectAudioClip>, lengthMs: Long, overlays: VideoOverlayAudioSources,
                                           musicGain: Float, videoGain: Float, timelineFromMs: Long = 0L): String =
        audioRenderLock.withLock {
            withContext(Dispatchers.IO) {
                val dir = File(app.cacheDir, "project-audio").apply { mkdirs() }
                val info = audioRenderClips(clips)
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                digest.update("pcm8:$timelineFromMs:$lengthMs:$musicGain:$videoGain:${info.size}".toByteArray())
                for (clip in info + audioRenderClips(overlays.clips)) {
                    digest.update(clip.uri.toByteArray())
                    digest.update(0.toByte())
                    digest.update(org.json.JSONArray().put(clip.id).put(clip.start).put(clip.from)
                        .put(clip.end).put(clip.gain).put(clip.voiceover)
                        .put(org.json.JSONObject(clip.crossfades.toSortedMap())).toString().toByteArray())
                }
                val key = digest.digest().joinToString("") { "%02x".format(it) }
                val ready = File(dir, "$key.wav")
                if (!ready.isFile) {
                    val temporary = File.createTempFile("mix-", ".tmp", dir)
                    try {
                        val job = coroutineContext[Job]
                        ProjectSound.renderLane(clips, lengthMs, { uri -> openProjectMixAudio(uri, overlays.cameras[uri]) },
                            temporary, overlays.clips, musicGain, videoGain, timelineFromMs) { job?.isActive == false }
                        coroutineContext.ensureActive()
                        check(temporary.renameTo(ready))
                    } finally {
                        temporary.delete()
                    }
                    // Keep recent mixes reusable on undo while letting old intermediates expire.
                    val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1_000L
                    val files = dir.listFiles().orEmpty().filter { it != ready }.sortedBy { it.lastModified() }
                    var bytes = ready.length() + files.sumOf { it.length() }
                    val forgetBefore = System.currentTimeMillis() - 5 * 60 * 1_000L
                    for (file in files) {
                        if (file.lastModified() >= cutoff &&
                            (bytes <= 384L * 1024 * 1024 || file.lastModified() >= forgetBefore)
                        ) continue
                        val size = file.length()
                        if (file.delete()) bytes -= size
                    }
                }
                ready.setLastModified(System.currentTimeMillis())
                android.net.Uri.fromFile(ready).toString()
            }
        }

    private fun openProjectAudio(uri: String): ClipAudio.PcmSource? = ProjectPcmCache.of(app).open(uri)

    internal fun openProjectMixAudio(uri: String, camera: CameraFile?): ClipAudio.PcmSource? =
        if (camera == null) openProjectAudio(uri) else ProjectPcmCache.of(app).open(uri) {
            val source = kotlinx.coroutines.runBlocking { session.clipSource(camera) }
            ClipAudio.openPcm { it.setDataSource(source) }
        }

    /** Written beside and moved over: a lane never reads half a wave. */
    private fun writePeaks(uri: String, peaks: FloatArray) {
        val target = trackFile(uri)
        val tmp = File.createTempFile("wave-", ".tmp", target.parentFile)
        try {
            java.io.DataOutputStream(tmp.outputStream().buffered()).use { s -> peaks.forEach { s.writeFloat(it) } }
            java.nio.file.Files.move(tmp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
    }

    /**
     * Adds the selected files to [p]: each video's pieces as they stand (edited on the phone, or the camera's marks; a
     * video without marks goes in whole), each photo as a still — see `memory-bank/projects-plan.md`. The batch itself
     * goes oldest first; an empty project just takes it, while [placement] says where it joins a project that already
     * has clips. The camera's files are only read: nothing is copied, cut or changed here.
     */
    fun addToProject(p: Project, files: List<CameraFile>, placement: ProjectPlacement = ProjectPlacement.END) {
        scope.launch {
            var skipped = 0
            val ordered = filesInProjectOrder(files.filter { it.kind != MediaKind.AUDIO })
            val music = files.filter { it.kind == MediaKind.AUDIO }.mapNotNull { file ->
                val uri = file.localUri ?: return@mapNotNull null
                val cached = projects.firstOrNull { it.id == p.id }?.audioClips?.firstOrNull { it.source.uri == uri }?.source
                    ?: projects.asSequence().flatMap { it.audioClips.asSequence() }.map { it.source }
                        .firstOrNull { it.uri == uri && !it.gridEdited && !it.dropsEdited }
                val length = cached?.lengthMs?.takeIf { it > 0L } ?: videoDurationMs(file.copy(durationSec = null))
                if (length == null) {
                    skipped++
                    return@mapNotNull null
                }
                cached?.copy(lengthMs = length) ?: ProjectMusic(uri, file.name, lengthMs = length)
            }
            // Reading a duration may touch the camera or the phone's media store: keep it off the main thread.
            val groups = withContext(Dispatchers.IO) {
                ordered.mapNotNull { file ->
                    val group = if (file.kind == MediaKind.PHOTO) {
                        listOf(ProjectClip(file.name, 0L, STILL_MS, role = ProjectClip.Role.STILL))
                    } else {
                        // The camera's list does not always carry field 10 (length). Ask the file itself before
                        // calling it «without a duration» and dropping it from the project.
                        val durationMs = file.durationSec?.let { it * 1000L } ?: videoDurationMs(file)
                        val limit = durationMs?.let { it + 1000L }
                        val length = durationMs
                        val pieces = Highlights.inEffect(editedPieces(file), highlights(file), limit, length)
                        // A file nobody marked and nobody edited goes in as one whole take; its marked pieces as inserts.
                        val whole = length != null && pieces.size == 1 && pieces[0].startMs == 0L && pieces[0].endMs == length
                        if (pieces.isEmpty()) {
                            skipped++
                            emptyList()
                        } else {
                            pieces.map {
                                ProjectClip(
                                    file.name, it.startMs, it.endMs!!,
                                    role = if (whole) ProjectClip.Role.TAKE else ProjectClip.Role.INSERT,
                                )
                            }
                        }
                    }
                    group.takeIf { it.isNotEmpty() }
                }
            }
            val added = groups.flatten()
            val inputsBeforeAdd = projects.firstOrNull { it.id == p.id }
            val input = if (inputsBeforeAdd != null && !inputsBeforeAdd.frame.hasSource &&
                inputsBeforeAdd.renderedClips().none { it.role != ProjectClip.Role.STILL }) {
                val first = added.firstOrNull { it.role != ProjectClip.Role.STILL }?.file
                ordered.firstOrNull { it.name == first }?.let { projectFrameInput(it, p.frame) }
            } else null
            // Added again on purpose: pieces taken out of that file by hand are welcome back.
            if (added.isNotEmpty() || music.isNotEmpty()) {
                val current = projects.firstOrNull { it.id == p.id } ?: return@launch
                val names = added.map { it.file }.toSet()
                var audioStart = current.audioEndMs
                val audio = music.map { source ->
                    ProjectAudioClip(java.util.UUID.randomUUID().toString(), source, audioStart).also { audioStart = it.endMs }
                }
                val withVideo = if (added.isEmpty()) current else current.copy(
                    clips = clipsAdded(current.clips, groups, placement, ::projectClipCreated),
                    hidden = current.hidden.filterNot { it.file in names },
                ).editedByHand()
                val action = when {
                    audio.isEmpty() -> Phrase("Добавлено видео", "Added video")
                    withVideo.clips == current.clips -> Phrase("Добавлено аудио", "Added audio")
                    else -> Phrase("Добавлены файлы", "Added files")
                }
                val base = current.frame
                val frame = if (input != null && !base.hasSource) base.copy(sourceWidth = input.sourceWidth,
                    sourceHeight = input.sourceHeight, sourceBitrate = input.sourceBitrate, sourceFile = input.sourceFile) else base
                saveProject(withVideo.copy(audioClips = current.audioClips + audio, frame = frame), action)
                if (seenProject?.id == current.id) audio.lastOrNull()?.let { selectAudioClip(it.id) }
                music.distinctBy { it.uri }.forEach(::analyseMusic)
            }
            message = tr("В «%s»: +%s кусков", "Into «%s»: +%s clips").format(p.name, added.size + music.size) +
                if (skipped > 0) tr(", %s без длины пропущено", ", %s without a duration skipped").format(skipped) else ""
        }
    }

    /**
     * A video's length when [CameraFile.durationSec] is missing: read it from the phone's copy or from the camera's
     * light preview. Null only when the file cannot be opened or reports no duration at all.
     */
    private suspend fun videoDurationMs(file: CameraFile): Long? = withContext(Dispatchers.IO) {
        file.durationSec?.let { return@withContext it * 1000L }
        val source = file.localUri ?: if (conn == ConnState.Connected) previewUrl(file) else null
        if (source == null) return@withContext null
        val retriever = android.media.MediaMetadataRetriever()
        try {
            if (source.startsWith("http://", ignoreCase = true) || source.startsWith("https://", ignoreCase = true)) {
                retriever.setDataSource(source)
            } else {
                retriever.setDataSource(app, android.net.Uri.parse(source))
            }
            retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.takeIf { it > 0L }
        } catch (e: Exception) {
            log("длительность ${file.name}: ${e.message}")
            null
        } finally {
            retriever.release()
        }
    }

    // ---------- the editor's timeline: frames along the whole video ----------

    private val timelineLock = kotlinx.coroutines.sync.Mutex()
    private var timelineReader: Pair<String, FrameReader>? = null
    private val timelineFrames = LruCache<String, ImageBitmap>(600)

    /**
     * A small frame of [file] near [ms] (its key frame), from the phone's copy or the camera's light copy. [keep]: the
     * frame is also kept on disk (a project's card), so it is there with the camera away and after a restart.
     */
    suspend fun timelineFrame(file: CameraFile, ms: Long, keep: Boolean = false, exact: Boolean = false): ImageBitmap? {
        val key = if (exact) "${file.localUri ?: file.uri}@$ms:exact" else "${file.name}@$ms"
        timelineFrames.get(key)?.let { return it }
        frameFile(file, ms).takeIf { !exact && it.exists() }?.let { kept ->
            withContext(Dispatchers.IO) { BitmapFactory.decodeFile(kept.path) }?.asImageBitmap()?.let {
                timelineFrames.put(key, it)
                return it
            }
        }
        return timelineLock.withLock {
            withContext(Dispatchers.IO) {
                timelineFrames.get(key) ?: run {
                    val id = file.localUri ?: file.uri
                    val reader = timelineReader?.takeIf { it.first == id }?.second
                        ?: openFrameReader(file)?.also { r -> timelineReader?.second?.close(); timelineReader = id to r }
                        ?: return@withContext null
                    (if (exact) reader.exact(ms, 240) else reader.frame(ms, 192))
                        ?.also { if (keep && !exact) saveAtomically(frameFile(file, ms), it) }
                        ?.asImageBitmap()?.also { timelineFrames.put(key, it) }
                }
            }
        }
    }

    internal suspend fun layerStill(file: CameraFile, ms: Long, lookKey: String?, exact: Boolean): ImageBitmap? {
        val base = if (file.kind == MediaKind.PHOTO) thumbnail(file)
            else timelineFrame(file, ms, exact = exact) ?: thumbnail(file)
        return if (base != null && lookKey != null) colourThumbnail(file, base, lookKey) else base
    }

    /**
     * The frame of [file] at exactly [ms], upright, about 1920 px wide — the still the colour is shown on while paused
     * (the phone's copy, or the camera's light copy the viewer plays). Null when it can't be read.
     */
    suspend fun stillFrame(file: CameraFile, ms: Long): android.graphics.Bitmap? = stillLock.withLock {
        // One decode at a time: a native decode can't be stopped half-way, so they mustn't pile up.
        withContext(Dispatchers.IO) {
            val reader = openFrameReader(file) ?: return@withContext null
            try {
                reader.exact(ms, 1920)
            } finally {
                reader.close()
            }
        }
    }

    private val stillLock = kotlinx.coroutines.sync.Mutex()

    private suspend fun openFrameReader(file: CameraFile): FrameReader? = runCatching {
        file.localUri?.let { RemoteFrames.localReader(app, android.net.Uri.parse(it)) }
            ?: if (conn == ConnState.Connected) session.frameReader(file) else null
    }.onFailure { log("лента ${file.name}: ${it.message}") }.getOrNull()

    /** The viewer closed: let the video go. */
    fun closeTimeline() {
        scope.launch {
            timelineLock.withLock {
                timelineReader?.second?.close()
                timelineReader = null
            }
        }
    }

    private val keyFrameCache = mutableMapOf<String, KeyFrames>()

    /**
     * Key frames of the full-quality video (the one clips are cut from — not the camera's light copy): from the
     * phone's copy, or the index of the camera's file over Range reads. Null when they couldn't be read.
     */
    suspend fun keyFrames(file: CameraFile): KeyFrames? {
        keyFrameCache[file.name]?.let { return it }
        val keys = withContext(Dispatchers.IO) {
            runCatching {
                val local = file.localUri
                if (local != null) {
                    app.contentResolver.openFileDescriptor(android.net.Uri.parse(local), "r")?.use { pfd ->
                        java.io.FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                            Mp4Index.keyFrames(ch.size()) { at, n ->
                                val buf = java.nio.ByteBuffer.allocate(n)
                                while (buf.hasRemaining() && ch.read(buf, at + buf.position()) > 0) Unit
                                buf.array()
                            }
                        }
                    }
                } else if (conn == ConnState.Connected) {
                    val src = session.indexSource(file)
                    Mp4Index.keyFrames(src.getSize()) { at, n -> src.bytes(at, n) }.also { log("индекс ${file.name}: прочитано ${src.fetched / 1024} КБ") }
                } else {
                    null
                }
            }.onFailure { log("ключевые кадры ${file.name}: ${it.message}") }.getOrNull()
        } ?: return null
        keyFrameCache[file.name] = keys
        return keys
    }

    /**
     * One clip of [pieces] into the gallery ([ClipMaker]): from the phone's copy when there is one, otherwise from the
     * camera, reading only the file's index and the pieces. Runs as a download (progress below, «Стоп» stops it).
     */
    fun saveClip(file: CameraFile, marked: List<Highlight>, name: String = clipName(file), withSound: Boolean = true) {
        if (isDownloading || marked.isEmpty()) return
        val local = file.localUri
        if (local == null && conn != ConnState.Connected) {
            message = tr("Чтобы сделать клип с камеры, подключитесь", "Connect to make a clip from the camera")
            return
        }
        // Pieces moved together are one piece in the clip (no seam); starts on the nearest key frame, as the editor
        // sets them (camera marks never edited aren't there yet).
        val joined = Highlights.joinTouching(marked)
        val keys = keyFrameCache[file.name]
        var pieces = keys?.let { k -> joined.fold(emptyList<Highlight>()) { done, p -> done + k.snapStart(p, done) } } ?: joined
        val wantedUs = pieces.sumOf { (it.endMs ?: it.startMs) - it.startMs } * 1000
        // Progress in bytes, as for downloads: the share of the file the pieces make up.
        val estimate = file.size?.let { size -> file.durationSec?.takeIf { it > 0 }?.let { size * wantedUs / (it * 1_000_000L) } } ?: 0L
        downloadJob = launchMediaSave {
            val startedAt = System.currentTimeMillis()
            var reportedAt = 0L
            download = DownloadProgress(name, 1, 1, 0, estimate, 0)
            try {
                var cut = emptyList<Highlight>()
                // Without the key frames yet (never edited): read them first, then snap as above.
                if (keys == null) {
                    keyFrames(file)?.let { k -> pieces = joined.fold(emptyList()) { done, p -> done + k.snapStart(p, done) } }
                }
                withContext(Dispatchers.IO) {
                    val job = coroutineContext[Job]
                    val camera = if (local == null) session.clipSource(file) else null
                    val open: (android.media.MediaExtractor) -> Unit = if (camera != null) {
                        { ex -> ex.setDataSource(camera) }
                    } else {
                        val uri = android.net.Uri.parse(local!!)
                        ({ ex -> ex.setDataSource(app, uri, null) })
                    }
                    Downloader.saveClip(app, name, file.created?.atZone(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli()) { fd ->
                        cut = ClipMaker.join(open, pieces, fd, withSound) { us ->
                            if (job?.isActive == false) throw CancellationException("остановлено")
                            val now = System.currentTimeMillis()
                            if (now - reportedAt >= 250) {
                                reportedAt = now
                                val done = camera?.fetched ?: if (wantedUs > 0) estimate * us / wantedUs else 0L
                                val sec = (now - startedAt) / 1000.0
                                val speed = if (camera != null && sec > 0.5) (done / sec).toLong() else 0L
                                scope.launch { download = DownloadProgress(name, 1, 1, done, maxOf(estimate, done), speed) }
                            }
                        }
                    }
                }
                val seconds = cut.sumOf { it.endMs!! - it.startMs } / 1000.0
                lastResult = tr("Клип сохранён: %s · ", "Clip saved: %s · ").format(name) + "%.1f ".format(seconds) + tr("с", "s")
                // Asked for vs cut (the starts move back to key frames: shows how far apart they are on this camera).
                log(
                    "клип $name " + (if (local == null) "(с камеры)" else "(с телефона)") +
                        ": отмечено " + marked.joinToString { "${it.startMs}–${it.endMs}" } +
                        "; вырезано " + cut.joinToString { "${it.startMs}–${it.endMs}" } + "; итого %.1f с".format(seconds) +
                        "; ключевые кадры " + keyFrames(file)?.ms.orEmpty()
                            .filter { k -> pieces.any { k >= it.startMs - 5_000 && k <= it.endMs!! } }.joinToString(),
                )
                forgetThumbnail(name)
                lastSaveOk = true
                loadPhoneFiles()
            } catch (e: CancellationException) {
                lastResult = tr("Клип не сохранён: остановлено", "Clip not saved: stopped")
                throw e
            } catch (e: Exception) {
                log("клип $name: ${e.message}")
                lastResult = tr("Не удалось сделать клип", "Couldn't make the clip") + (e.message?.let { ": $it" } ?: "")
            } finally {
                download = null
                message = lastResult
                touch()
            }
        }
        if (local == null) CameraService.start(app)
    }


    // ---------- saving: the whole video or the marked pieces, as shot or with the colour ----------

    /** Saving with colour: the file being written and how far (0…100). */
    data class ExportProgress(val name: String, val percent: Int)

    internal var projectExportResult by mutableStateOf<ProjectExportResult?>(null)
        private set

    internal fun dismissProjectExportResult() {
        projectExportResult = null
    }

    var export by mutableStateOf<ExportProgress?>(null)
        private set
    val isExporting: Boolean get() = export != null
    private var exportJob: Job? = null
    private var exporter: androidx.media3.transformer.Transformer? = null

    /**
     * The gallery name of a save: …_HL (marked pieces), …_COLOR (with colour), …_MUTE (no sound), e.g. …_HL_COLOR_MUTE;
     * [n] > 1 adds a number.
     */
    fun saveName(file: CameraFile, pieces: Boolean, color: Boolean, mute: Boolean = false, n: Int = 1): String =
        file.stem + (if (pieces) "_HL" else "") + (if (color) "_COLOR" else "") + (if (mute) "_MUTE" else "") +
            (if (n > 1) "$n" else "") + ".mp4"

    suspend fun nameTaken(name: String): Boolean = withContext(Dispatchers.IO) { Downloader.galleryUri(app, name) != null }

    /** The first free name for this kind of save: …2, …3 … */
    suspend fun freeSaveName(file: CameraFile, pieces: Boolean, color: Boolean, mute: Boolean): String {
        var n = 2
        while (nameTaken(saveName(file, pieces, color, mute, n))) n++
        return saveName(file, pieces, color, mute, n)
    }

    /**
     * One way to save a video, whatever is asked: [pieces] null = the whole video, else these pieces as one clip;
     * [look] null = as shot, else with this colour ([iLog] for the LUT). As shot: the whole is a download, pieces a
     * clip cut without re-encoding ([saveClip]). With colour it is re-encoded ([exportWithColor]); a file still on the
     * camera is downloaded first, or with [direct] read straight from the camera (only what is needed — no room on the
     * phone for the original). Without [sound] the sound is left out — less work: no sound to cut, join or encode; the
     * whole video as shot then becomes a copy without it (no re-encoding either).
     */
    fun save(file: CameraFile, pieces: List<Highlight>?, look: ColorLook?, iLog: Boolean, name: String, direct: Boolean, sound: Boolean,
             crop: SourceCrop? = null) {
        // The whole video as one piece, to its end (a little past the listed seconds: the copy stops at the end).
        val whole = listOf(Highlight(0, ((file.durationSec ?: 86_400) + 1) * 1000L))
        when {
            look == null && crop == null && pieces == null && sound -> downloadOne(file)
            look == null && crop == null -> saveClip(file, pieces ?: whole, name, sound)
            else -> exportWithColor(file, look, iLog, pieces, name, direct, sound, crop)
        }
    }

    /**
     * [file] re-encoded with [look] (the viewer's effects in full, see [exportEffects]) into the gallery as [name]: the
     * original's size and frame rate, its codec (H.265 / H.264, another if the phone has no encoder for it) at its
     * bitrate. The whole video keeps its sound as is; [pieces] are cut exactly where they are marked (re-encoding
     * anyway, no key frames needed) and joined, their sound crossfaded at each join as a video editor does — 0.1 s each
     * side of the cut, overlapping ([AudioJoin]) — and re-encoded (AAC 256 kbit/s). From the phone's copy; a file on the camera is downloaded first, or with [direct]
     * read from the camera over Wi-Fi. Written to the app's cache first (the transformer takes a file path), then into
     * the gallery. The Insta360 data at the file's end (marks) isn't carried over. One at a time; «Стоп» cancels.
     */
    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    fun exportWithColor(file: CameraFile, look: ColorLook?, iLog: Boolean, pieces: List<Highlight>?, name: String,
                        direct: Boolean, sound: Boolean = true, crop: SourceCrop? = null) {
        if (exportJob?.isActive == true || isDownloading) return
        if (file.localUri == null && conn != ConnState.Connected) {
            message = tr("Чтобы сохранить файл с камеры, подключитесь", "Connect to save a file from the camera")
            return
        }
        export = ExportProgress(name, 0)
        exportJob = launchMediaSave {
            val tmp = java.io.File(app.cacheDir, "export.mp4")
            val soundTmp = java.io.File(app.cacheDir, "export.aac")
            val startedAt = System.currentTimeMillis()
            try {
                // The original: the phone's copy; downloaded first when asked so; or the camera's file.
                var local = file.localUri
                if (local == null && !direct) {
                    downloadOne(file)
                    downloadJob?.join()
                    local = withContext(Dispatchers.IO) { Downloader.galleryUri(app, file.name) }?.toString()
                        ?: error(tr("оригинал не скачался", "the original didn't download"))
                }
                val camera = if (local == null) session.indexSource(file) else null
                val source = withContext(Dispatchers.IO) {
                    exportSource(file.size) { ex -> if (camera != null) ex.setDataSource(camera) else ex.setDataSource(app, android.net.Uri.parse(local!!), null) }
                }
                // The original's key-frame interval (seconds): a longer one on the copy leaves more bitrate for the
                // picture. Only when it is clearly longer than the 1 s media3 uses by default.
                val gopSeconds = withContext(Dispatchers.IO) {
                    runCatching {
                        val keys = if (camera != null) Mp4Index.keyFrames(camera.getSize()) { at, n -> camera.bytes(at, n) }
                        else readLocal(android.net.Uri.parse(local!!)) { size, read -> Mp4Index.keyFrames(size, read) }
                        keys?.ms?.takeIf { it.size >= 2 }?.let { t -> ((t.last() - t.first()) / 1000.0 / (t.size - 1)).toFloat() }
                    }.getOrNull()
                }?.takeIf { it >= 1.5f }?.coerceAtMost(30f)
                if (camera != null) CameraService.start(app)
                val uri = local ?: previewUrlOf(file)
                val table = if (iLog && look?.lut == true && look.strength > 0f) lut() else null
                val effects = look?.let { exportEffects(table, it, source.lines) }.orEmpty() + listOfNotNull(
                    crop?.let { androidx.media3.effect.Crop(it.left * 2f - 1f, it.right * 2f - 1f,
                        1f - it.bottom * 2f, 1f - it.top * 2f) })
                // Pieces end where the video does (a piece past it would get sound without picture).
                val parts = pieces?.let { Highlights.joinTouching(it) }?.let { ps ->
                    if (source.durationMs <= 0) ps
                    else ps.mapNotNull { p -> if (p.startMs >= source.durationMs) null else p.copy(endMs = minOf(p.endMs ?: p.startMs, source.durationMs)) }
                }
                tmp.delete()
                // Pieces with sound: the picture first (90 %), then the sound with crossfades and the two together.
                transform(uri, camera != null, parts, tmp, effects, source, gopSeconds, sound) { export = ExportProgress(name, if (parts != null && sound) it * 9 / 10 else it) }
                val takenAt = file.created?.atZone(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
                withContext(Dispatchers.IO) {
                    if (parts == null || !sound) {
                        Downloader.saveClip(app, name, takenAt) { fd ->
                            java.io.FileInputStream(tmp).use { input -> java.io.FileOutputStream(fd).use { input.copyTo(it, 1 shl 20) } }
                        }
                    } else {
                        val job = coroutineContext[Job]
                        val audioSource = if (local == null) session.clipSource(file) else null
                        val audio = ClipAudio.encode(
                            { ex -> if (audioSource != null) ex.setDataSource(audioSource) else ex.setDataSource(app, android.net.Uri.parse(local!!), null) },
                            parts,
                            soundTmp,
                        ) { job?.isActive == false }
                        withContext(Dispatchers.Main) { export = ExportProgress(name, 97) }
                        Downloader.saveClip(app, name, takenAt) { fd -> ClipAudio.mux(tmp, audio, fd) }
                    }
                }
                val sec = (System.currentTimeMillis() - startedAt) / 1000
                // The picture's length against what was asked: shows at once if the pieces weren't cut.
                val gotMs = runCatching {
                    android.media.MediaMetadataRetriever().run {
                        try {
                            setDataSource(tmp.absolutePath)
                            extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                        } finally {
                            release()
                        }
                    }
                }.getOrNull()
                val wantedMs = parts?.sumOf { (it.endMs ?: it.startMs) - it.startMs }
                log("с цветом $name: картинка ${gotMs ?: "?"} мс" + (wantedMs?.let { ", куски $it мс" } ?: ""))
                // The copy against the original: the frame rate must stay, the bitrate is what the encoder gave.
                val original = local
                val (inFps, outFps) = withContext(Dispatchers.IO) {
                    runCatching {
                        if (camera != null) Mp4Index.frameRate(camera.getSize()) { at, n -> camera.bytes(at, n) }
                        else readLocal(android.net.Uri.parse(original!!)) { size, read -> Mp4Index.frameRate(size, read) }
                    }.getOrNull() to runCatching {
                        java.io.RandomAccessFile(tmp, "r").use { f ->
                            Mp4Index.frameRate(f.length()) { at, n -> ByteArray(n).also { b -> f.seek(at); f.readFully(b) } }
                        }
                    }.getOrNull()
                }
                val outRate = gotMs?.takeIf { it > 0 }?.let { tmp.length() * 8 / it / 1000 } // Мбит/с
                log("с цветом $name: кадров/с ${inFps?.let { "%.2f".format(it) } ?: "?"} → ${outFps?.let { "%.2f".format(it) } ?: "?"}, " +
                    "битрейт: просили ${bitrateText(source.bitrate)}, вышло ${outRate ?: "?"} Мбит/с")
                log(
                    "с цветом $name: ${source.mime}, ${bitrateText(source.bitrate)}, ${source.lines} строк, " +
                        "GOP ${gopSeconds?.let { "%.1f".format(it) } ?: "1.0"}с, ${effects.size} эффектов, " +
                        (parts?.let { "куски ${it.joinToString { p -> "${p.startMs}–${p.endMs}" }}, " } ?: "целиком, ") +
                        (if (camera != null) "с камеры, " else "") + "$sec с",
                )
                lastResult = tr("Сохранено: %s", "Saved: %s").format(name)
                forgetThumbnail(name)
                lastSaveOk = true
                loadPhoneFiles()
            } catch (e: CancellationException) {
                lastResult = tr("Не сохранено: остановлено", "Not saved: stopped")
                throw e
            } catch (e: Exception) {
                log("с цветом $name: ${e.javaClass.simpleName}: ${e.message} ${e.cause?.message ?: ""}")
                lastResult = tr("Не удалось сохранить", "Couldn't save") + (e.message?.let { ": $it" } ?: "")
            } finally {
                tmp.delete()
                soundTmp.delete()
                export = null
                message = lastResult
                touch()
            }
        }
    }

    // ---------- a project into one video ----------

    /** The pieces of [p] whose file can't be read now: not on the list, or on the camera while it is away. */
    fun projectUnreachable(p: Project): Int = projectUnreachable(p.renderedClips())

    internal fun projectUnreachable(clips: List<ProjectClip>): Int = clips.count { c ->
        (listOf(c.file) + c.compositingLayers().flatMap { it.visibleLayers() }.map { it.file }).any { name ->
            val f = projectFile(name)
            f == null || (!f.isOnPhone && (conn != ConnState.Connected || name in missingFiles))
        }
    }

    /** Whether any file of [p] has its colour set: that colour is kept only by a precise (re-encoded) save. */
    fun projectHasColour(p: Project): Boolean = p.renderedClips().map { it.file }.distinct().any { name ->
        val f = projectFile(name) ?: return@any false
        look(f)?.let { !it.isPlain(f.iLog ?: true) } ?: false
    }

    /** Why the files of a project can't be joined as shot, in words. */
    private fun mismatchText(why: ClipMaker.Mismatch) = when (why) {
        ClipMaker.Mismatch.CODEC -> tr("разные кодеки", "different codecs")
        ClipMaker.Mismatch.SIZE -> tr("разные размеры кадра", "different frame sizes")
        ClipMaker.Mismatch.ROTATION -> tr("разный поворот кадра", "different rotation")
        ClipMaker.Mismatch.SETUP -> tr("разные режимы съёмки", "different shooting modes")
        ClipMaker.Mismatch.SOUND -> tr("разный звук", "different sound")
    }

    /**
     * A constant volume as media3's own gain processor: the music's own level, or the video's level under the music
     * (the ducking, P2). A level of one is unity — the processor then does nothing at all.
     */
    private fun gain(factor: Float): androidx.media3.common.audio.GainProcessor =
        androidx.media3.common.audio.GainProcessor(object : androidx.media3.common.audio.GainProcessor.GainProvider {
            override fun getGainFactorAtSamplePosition(samplePosition: Long, channelCount: Int): Float =
                factor.coerceIn(0f, 1f)

            override fun isUnityUntil(samplePosition: Long, channelCount: Int): Long =
                // Media3 expects C.TIME_END_OF_SOURCE here. Long.MAX_VALUE overflowed
                // (readFrames - Long.MAX_VALUE) * bytesPerFrame and made GainProcessor call
                // ByteBuffer.limit(negative), which crashed the whole save.
                if (factor >= 1f) androidx.media3.common.C.TIME_END_OF_SOURCE else samplePosition
        })

    /** Include the export time in the file name so recent renders are easy to find. */
    private suspend fun projectSaveName(p: Project): String {
        val timestamp = java.time.LocalDateTime.now().format(
            java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", java.util.Locale.ROOT))
        val stem = "${ProjectExport.fileStem(p.name)}_$timestamp"
        var n = 1
        while (nameTaken(stem + (if (n > 1) "$n" else "") + ".mp4")) n++
        return stem + (if (n > 1) "$n" else "") + ".mp4"
    }

    /**
     * [p] into one video in the gallery. Not [precise]: as shot — the pieces copied without re-encoding, each starting
     * on its key frame; only for video pieces of one format (a photo, or files shot differently, need [precise]).
     * [precise]: re-encoded, each piece cut exactly, photos held for their length. Every piece's file has to be at
     * hand: a camera file needs the camera.
     */
    /** Why a project's save failed, in words: a camera that most likely ran flat is said to be so. */
    private fun projectFailure(e: Exception, fromCamera: Boolean): String =
        if (fromCamera && cameraLikelyFlat) {
            tr("Камера, похоже, разрядилась (%s %%) — зарядите её и сохраните проект ещё раз", "The camera seems to have run flat (%s %%) — charge it and save the project again")
                .format(lastBattery?.first ?: 0)
        } else {
            tr("Не удалось сохранить проект", "Couldn't save the project") + (e.message?.let { ": $it" } ?: "")
        }

    internal fun exportProject(p: Project, precise: Boolean, sound: Boolean, subtitles: Boolean, range: LongRange? = null) {
        startProjectExport(ProjectExport.withSubtitles(p, subtitles), precise, sound, retried = false, range = range)
    }

    private fun startProjectExport(p: Project, precise: Boolean, sound: Boolean, retried: Boolean, range: LongRange? = null) {
        if (isDownloading || exportJob?.isActive == true || batchJob?.isActive == true) return
        val full = ProjectExport.withBackgroundTail(p.renderedClips().map(::resolvedClipCrops), p.audioEndMs)
        val clips = ProjectExport.inRange(full, range)
        if (clips.isEmpty()) return
        val away = projectUnreachable(clips)
        if (away > 0) {
            message = tr("Не сохранить: %s кусков без файла — подключите камеру", "Can't save: %s clips without their file — connect the camera").format(away)
            return
        }
        val files = clips.flatMap { listOf(it.file) + it.compositingLayers().flatMap { it.visibleLayers() }.map { layer -> layer.file } }
            .distinct().associateWith { name ->
            if (name == Multicam.GAP_FILE || name == ProjectBranding.PADDING) solidFile(name, p.backgroundColour) else projectFile(name)!!
        }
        // The battery read fresh: if the camera goes during the save, its level tells whether it ran flat.
        if (files.values.any { !it.isOnPhone }) refreshSettings()
        val captions = ProjectExport.textInRange(p.positionedText(), range)
        if (range == null && p.multicamGroups.isEmpty() && captions.isEmpty() && p.backgroundColour == 0xff000000.toInt() &&
            !precise && !ProjectExport.requiresFraming(p.frame, clips) && ProjectExport.canCopy(clips)) copyProject(p, files, sound, retried)
        else encodeProject(p, clips, files, sound, retried, captions, full, range)
    }

    /**
     * The camera's Wi-Fi went while a project was being saved (it restarts its access point once, about half a minute
     * after it wakes): instead of a bare read error, the save waits for the link to come back and starts once more.
     * True when it took that on — the caller then says so rather than reporting a failure.
     */
    private fun retryWhenBack(p: Project, precise: Boolean, sound: Boolean, retried: Boolean, fromCamera: Boolean, error: Exception,
                              range: LongRange? = null): Boolean {
        val readFailed = error is java.io.IOException || error.cause is java.io.IOException
        if (!fromCamera || retried || (conn == ConnState.Connected && !readFailed)) return false
        // Low and not charging when last read: it ran out — nothing to wait for.
        if (cameraLikelyFlat) {
            log("проект: связь пропала, заряд камеры был ${lastBattery?.first} % — похоже, разрядилась")
            return false
        }
        log("проект: связь с камерой пропала во время сохранения — жду её и начну заново")
        scope.launch {
            // The loss may not have been noticed yet: the link is looked at again only after it had time to show.
            delay(5_000)
            val back = kotlinx.coroutines.withTimeoutOrNull(120_000) {
                androidx.compose.runtime.snapshotFlow { conn }.first { it == ConnState.Connected }
            }
            downloadJob?.join()
            exportJob?.join()
            if (back == null) {
                message = tr("Камера не вернулась — сохраните проект ещё раз", "The camera didn't come back — save the project again")
                return@launch
            }
            delay(2_000)
            // The project as it was when Save was pressed: edits made since belong to the next save.
            startProjectExport(p, precise, sound, retried = true, range = range)
        }
        return true
    }

    /** The project as shot: one extractor per run of pieces ([ProjectExport.runs]), all into one muxer ([ClipMaker.joinAll]). */
    private fun copyProject(p: Project, files: Map<String, CameraFile>, sound: Boolean, retried: Boolean) {
        val runs = ProjectExport.runs(p.clips)
        val wantedUs = p.clips.sumOf { it.durationMs } * 1000
        // Progress in bytes, as for downloads: each piece's share of its file's size.
        val estimate = p.clips.sumOf { c ->
            val f = files.getValue(c.file)
            f.size?.let { size -> f.durationSec?.takeIf { it > 0 }?.let { size * c.durationMs / (it * 1000L) } } ?: 0L
        }
        val fromCamera = files.values.any { !it.isOnPhone }
        downloadJob = launchMediaSave {
            val name = projectSaveName(p)
            download = DownloadProgress(name, 1, 1, 0, estimate, 0)
            try {
                val sources = withContext(Dispatchers.IO) {
                    runs.map { run ->
                        val file = files.getValue(run.file)
                        val local = file.localUri
                        val open: (android.media.MediaExtractor) -> Unit = if (local == null) {
                            val camera = session.clipSource(file);
                            { ex -> ex.setDataSource(camera) }
                        } else {
                            val uri = android.net.Uri.parse(local);
                            { ex -> ex.setDataSource(app, uri, null) }
                        }
                        ClipMaker.Source(open, run.pieces)
                    }
                }
                var lengthUs = 0L
                // With music: the picture is copied as it is into a file of its own, the sound made anew (the clips'
                // sound exactly where the picture was cut, the music under it) and the two put together.
                val music = p.audioClips.takeIf { sound && it.isNotEmpty() }
                val mixAudio = sound && (music != null || p.videoVolume < 1.0)
                val videoTmp = java.io.File(app.cacheDir, "project_video.mp4")
                val soundTmp = java.io.File(app.cacheDir, "project_sound.aac")
                val uri = try {
                withContext(Dispatchers.IO) {
                    val job = coroutineContext[Job]
                    var reportedAt = 0L
                    val progress: (Long) -> Unit = { us ->
                        if (job?.isActive == false) throw CancellationException("остановлено")
                        val now = System.currentTimeMillis()
                        if (now - reportedAt >= 250) {
                            reportedAt = now
                            // With music the picture is most of the work, the sound the last few per cent.
                            val share = if (mixAudio) 0.92 else 1.0
                            val done = if (wantedUs > 0) (estimate * share * minOf(us, wantedUs) / wantedUs).toLong() else 0L
                            scope.launch { download = DownloadProgress(name, 1, 1, done, maxOf(estimate, done), 0) }
                        }
                    }
                    if (!mixAudio) {
                        Downloader.saveProjectClip(app, name) { fd ->
                            lengthUs = ClipMaker.joinAll(sources, fd, sound, progress).lengthUs
                        }
                    } else {
                        val joined = java.io.FileOutputStream(videoTmp).use { ClipMaker.joinAll(sources, it.fd, false, progress) }
                        lengthUs = joined.lengthUs
                        // Read again for the sound, each through a source of its own: a camera source goes with the
                        // extractor that used it.
                        val parts = runs.zip(joined.cuts).map { (run, cut) ->
                            val file = files.getValue(run.file)
                            val local = file.localUri
                            val open: (android.media.MediaExtractor) -> Unit = if (local == null) {
                                val camera = session.clipSource(file);
                                { ex -> ex.setDataSource(camera) }
                            } else {
                                val uri = android.net.Uri.parse(local);
                                { ex -> ex.setDataSource(app, uri, null) }
                            }
                            ProjectSound.Part(open, cut)
                        }
                        val mixed = ProjectSound.mix(
                            parts,
                            p.videoVolume.toFloat(),
                            music.orEmpty(),
                            p.musicVolume.toFloat(),
                            ::openProjectAudio,
                            soundTmp,
                        ) { job?.isActive == false }
                        Downloader.saveProjectClip(app, name) { fd -> ClipAudio.mux(videoTmp, mixed, fd) }
                    }
                }
                } finally {
                    videoTmp.delete()
                    soundTmp.delete()
                }
                lastResult = tr("Проект сохранён: %s · ", "Project saved: %s · ").format(name) + "%.1f ".format(lengthUs / 1e6) + tr("с", "s")
                log("проект $name как снято: ${runs.size} отрезков, ${p.clips.size} кусков, %.1f с".format(lengthUs / 1e6) +
                    (music?.let { ", музыка ${(p.musicVolume * 100).toInt()} %, ролики ${(p.videoVolume * 100).toInt()} %" } ?: ""))
                forgetThumbnail(name)
                lastSaveOk = true
                projectExportResult = ProjectExportResult(name, uri)
                loadPhoneFiles()
            } catch (e: CancellationException) {
                lastResult = tr("Проект не сохранён: остановлено", "Project not saved: stopped")
                throw e
            } catch (e: ClipMaker.MismatchException) {
                val run = runs.getOrNull(e.piece - 1)
                log("проект как снято: ${run?.file} — ${e.why}: ${e.first} / ${e.other}")
                val detail = mismatchText(e.why) + when (e.why) {
                    ClipMaker.Mismatch.SIZE -> " ${e.first.width}×${e.first.height} / ${e.other.width}×${e.other.height}"
                    else -> ""
                }
                lastResult = tr(
                    "Куски сняты по-разному (%s, кусок %s) — сохраните точно, с перекодированием",
                    "The clips were shot differently (%s, clip %s) — save precisely, re-encoding",
                ).format(detail, (run?.first ?: (e.piece - 1)) + 1)
            } catch (e: Exception) {
                log("проект как снято: ${e.javaClass.simpleName}: ${e.message}")
                lastResult = if (retryWhenBack(p, false, sound, retried, fromCamera, e)) {
                    tr("Связь с камерой прервалась — сохраню заново, когда она вернётся", "The camera's link dropped — saving again once it is back")
                } else {
                    projectFailure(e, fromCamera)
                }
            } finally {
                download = null
                message = lastResult
                touch()
            }
        }
        if (fromCamera) CameraService.start(app)
    }

    /**
     * The project re-encoded: one sequence — each video piece clipped exactly, each photo held for its length — at the
     * first video's frame size (the others fitted into it) and its codec and bitrate, as a save with colour keeps them.
     */
    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    private fun encodeProject(p: Project, clips: List<ProjectClip>, files: Map<String, CameraFile>, sound: Boolean, retried: Boolean,
                              captions: List<PositionedText>, full: List<ProjectClip>, range: LongRange?) {
        val fromCamera = files.values.any { !it.isOnPhone }
        exportJob = launchMediaSave {
            val name = projectSaveName(p)
            export = ExportProgress(name, 0)
            val tmp = java.io.File(app.cacheDir, "export.mp4")
            val startedAt = System.currentTimeMillis()
            try {
                val camera = if (fromCamera) previewSource() ?: error(tr("нет связи с камерой по Wi-Fi", "no Wi-Fi link to the camera")) else null
                if (fromCamera) CameraService.start(app)
                fun uriOf(f: CameraFile) = f.localUri ?: previewUrlOf(f)
                // The look of the copy is the first video's: its codec, its bitrate, its frame.
                val firstVideo = clips.firstOrNull { it.role != ProjectClip.Role.STILL && !ProjectBranding.isGenerated(it.file) }?.let { files.getValue(it.file) }
                val input = firstVideo?.let { f ->
                    withContext(Dispatchers.IO) {
                        val index = if (f.localUri == null) session.indexSource(f) else null
                        exportSource(f.size) { ex -> if (index != null) ex.setDataSource(index) else ex.setDataSource(app, android.net.Uri.parse(f.localUri!!), null) }
                    }
                } ?: ExportSource(androidx.media3.common.MimeTypes.VIDEO_H264, 0, 1080, 0)
                val frame = if (p.frame.hasSource || input.width <= 0 || input.height <= 0) p.frame
                    else p.frame.copy(sourceWidth = input.width, sourceHeight = input.height, sourceBitrate = input.originalBitrate)
                val (w, h) = frame.size()
                val source = ExportSource(input.mime, frame.bitrate(), minOf(w, h), input.durationMs)
                // Each file's own colour, as set in its viewer: the same effects a save with colour uses, per piece.
                var table: CubeLut? = null
                val colours = files.values.associate { f ->
                    val look = look(f)
                    val iLog = if (look != null) isILog(f) else false
                    f.name to look?.takeIf { !it.isPlain(iLog) }?.let { l ->
                        val lut = if (iLog && l.lut && l.strength > 0f) table ?: lut().also { table = it } else null
                        exportEffects(lut, l, minOf(f.width ?: 1080, f.height ?: 1080))
                    }.orEmpty()
                }
                // The music plays under the picture, and the video's own sound stays at its own slider's level:
                // media3 mixes the sequences' sound, each item with a gain of its own.
                val overlays = if (sound) overlayAudioSources(p, full) else VideoOverlayAudioSources()
                val music = sound && (p.audioClips.isNotEmpty() || overlays.clips.any { it.volume > 0.0 })
                val keepOriginalSound = sound && clips.any { it.sourceSoundGain > 0 && it.role != ProjectClip.Role.STILL }
                val items = clips.map { c ->
                    val level = if (c.file == ProjectBranding.ENDING) 1.0 else p.videoVolume * c.sourceSoundGain
                    val under = if (sound && level < 1.0) listOf(gain(level.toFloat())) else emptyList()
                    val f = files.getValue(c.file)
                    val effects = colours[f.name].orEmpty()
                    val visual = effects + projectPictureEffects(c, w, h, frame, p.backgroundColour, preview = false)
                    val colour = androidx.media3.transformer.Effects(under, visual)
                    if (c.role == ProjectClip.Role.STILL) {
                        val media = androidx.media3.common.MediaItem.Builder().setUri(uriOf(f)).setImageDurationMs(c.durationMs).build()
                        androidx.media3.transformer.EditedMediaItem.Builder(media)
                            .setDurationUs(c.durationMs * 1000)
                            .setFrameRate(30)
                            .setEffects(colour)
                            .build()
                    } else {
                        val media = androidx.media3.common.MediaItem.Builder().setUri(uriOf(f))
                            .setClippingConfiguration(
                                androidx.media3.common.MediaItem.ClippingConfiguration.Builder()
                                    .setStartPositionMs(c.fromMs)
                                    .setEndPositionMs(c.toMs)
                                    .build(),
                            ).build()
                        androidx.media3.transformer.EditedMediaItem.Builder(media).setRemoveAudio(!sound || c.sourceSoundGain <= 0).setEffects(colour).build()
                    }
                }
                // The picture sequence already includes any background needed to reach the end of the audio.
                // Render the audio mix to that same length so both sequences share the project's endpoint.
                // Media3 1.11 rejects the deprecated Composition.forceAudioTrack path: it merges the old
                // TRACK_TYPE_NONE default with TRACK_TYPE_AUDIO and fails on «trackTypes must only contain…».
                // Name the tracks on each sequence instead; that is the supported way and says exactly what is heard.
                val mainTypes = if (keepOriginalSound) {
                    setOf(
                        androidx.media3.common.C.TRACK_TYPE_AUDIO,
                        androidx.media3.common.C.TRACK_TYPE_VIDEO,
                    )
                } else {
                    setOf(androidx.media3.common.C.TRACK_TYPE_VIDEO)
                }
                val sequences = mutableListOf(
                    androidx.media3.transformer.EditedMediaItemSequence.Builder(mainTypes).addItems(items).build(),
                )
                val lengthMs = clips.sumOf { it.durationMs }
                if (music && lengthMs > 0L) {
                    val media = androidx.media3.common.MediaItem.Builder()
                        .setUri(renderProjectAudio(p.audioClips, lengthMs, overlays,
                            p.musicVolume.toFloat(), p.videoVolume.toFloat(), range?.first ?: 0L))
                        .build()
                    val track = androidx.media3.transformer.EditedMediaItem.Builder(media)
                        .setRemoveVideo(true)
                        .build()
                    val audio = setOf(androidx.media3.common.C.TRACK_TYPE_AUDIO)
                    sequences += androidx.media3.transformer.EditedMediaItemSequence.Builder(audio)
                        .addItem(track)
                        .build()
                }
                val composition = androidx.media3.transformer.Composition.Builder(sequences)
                    .setEffects(androidx.media3.transformer.Effects(emptyList(), buildList {
                        if (captions.isNotEmpty() || p.exportWatermark) {
                            val watermark = if (p.exportWatermark) app.getDrawable(R.drawable.editline_mark) else null
                            val watermarkUntil = clips.takeWhile { it.file != ProjectBranding.ENDING }.sumOf { it.durationMs }
                            add(captionEffect(app.assets, captions, watermark, watermarkUntil))
                        }
                    }))
                    .build()
                tmp.delete()
                runComposition(composition, tmp, source, null, camera) { export = ExportProgress(name, it) }
                val uri = withContext(Dispatchers.IO) {
                    Downloader.saveProjectClip(app, name) { fd ->
                        java.io.FileInputStream(tmp).use { input -> java.io.FileOutputStream(fd).use { input.copyTo(it, 1 shl 20) } }
                    }
                }
                log("проект $name точно: ${items.size} кусков, ${w}×$h, ${source.mime}, ${bitrateText(source.bitrate)}, " +
                    "с цветом ${colours.count { it.value.isNotEmpty() }} файлов, ${(System.currentTimeMillis() - startedAt) / 1000} с")
                lastResult = tr("Проект сохранён: %s", "Project saved: %s").format(name)
                forgetThumbnail(name)
                lastSaveOk = true
                projectExportResult = ProjectExportResult(name, uri)
                loadPhoneFiles()
            } catch (e: CancellationException) {
                lastResult = tr("Проект не сохранён: остановлено", "Project not saved: stopped")
                throw e
            } catch (e: Exception) {
                log(
                    "проект точно: ${e.javaClass.name}: ${e.message}; " +
                        "cause=${e.cause?.javaClass?.name ?: "нет"}: ${e.cause?.message ?: ""}\n" +
                        e.stackTraceToString().take(4000),
                )
                lastResult = if (retryWhenBack(p, true, sound, retried, fromCamera, e, range)) {
                    tr("Связь с камерой прервалась — сохраню заново, когда она вернётся", "The camera's link dropped — saving again once it is back")
                } else {
                    projectFailure(e, fromCamera)
                }
            } finally {
                tmp.delete()
                export = null
                message = lastResult
                touch()
            }
        }
    }

    /** A batch save: which video of how many. */
    data class BatchProgress(val index: Int, val count: Int)

    var batch by mutableStateOf<BatchProgress?>(null)
        private set
    private var batchJob: Job? = null

    /** Set by a clip or a save with colour that got into the gallery (a batch counts by it). */
    private var lastSaveOk = false

    /**
     * The same save for every video of [files], one after another: [marked] = each one's own pieces (edited, or the
     * camera's marks; a video without any is skipped), [colour] = each one's own colour (one without stays as shot),
     * [sound], [direct] as in [save]. A name already taken gets the next free one (nothing is overwritten); the whole
     * video as shot that is already on the phone is skipped.
     */
    fun saveBatch(files: List<CameraFile>, marked: Boolean, colour: Boolean, sound: Boolean, direct: Boolean) {
        if (batchJob?.isActive == true || isDownloading || exportJob?.isActive == true) return
        val videos = files.filter { it.kind == MediaKind.VIDEO }
        if (videos.isEmpty()) return
        selected.clear()
        batchJob = scope.launch {
            var started = 0
            var failed = 0
            var skipped = 0
            try {
                for ((i, listed) in videos.withIndex()) {
                    batch = BatchProgress(i + 1, videos.size)
                    val file = withPhoneCopy(listed)
                    val limitMs = file.durationSec?.let { (it + 1) * 1000L }
                    val pieces = if (marked) Highlights.clip(editedPieces(file) ?: Highlights.pieces(highlights(file), limitMs), limitMs) else null
                    if (marked && pieces.isNullOrEmpty()) { skipped++; continue }
                    val iLog = isILog(file)
                    val look = if (colour) look(file)?.takeIf { !it.isPlain(iLog) } else null
                    val download = pieces == null && look == null && sound
                    if (download && file.isOnPhone) { skipped++; continue }
                    val name = if (download) {
                        file.name
                    } else {
                        var n = 1
                        while (nameTaken(saveName(file, pieces != null, look != null, !sound, n))) n++
                        saveName(file, pieces != null, look != null, !sound, n)
                    }
                    lastSaveOk = false
                    val before = downloadJob to exportJob
                    save(file, pieces, look, iLog, name, direct, sound)
                    // Nothing started (no camera, something else running): a failure, not a success.
                    if (downloadJob === before.first && exportJob === before.second) { failed++; continue }
                    downloadJob?.join()
                    exportJob?.join()
                    val ok = if (download) withContext(Dispatchers.IO) { Downloader.galleryUri(app, file.name) != null } else lastSaveOk
                    if (ok) started++ else failed++
                }
                lastResult = tr("Пачка готова: сохранено %s из %s", "Batch done: %s of %s saved")
                    .format(started, videos.size) +
                    (if (failed > 0) tr(", не удалось %s (см. журнал)", ", %s failed (see the log)").format(failed) else "") +
                    (if (skipped > 0) tr(", пропущено %s (нечего сохранять)", ", %s skipped (nothing to save)").format(skipped) else "")
            } catch (e: CancellationException) {
                lastResult = tr("Пачка остановлена: сделано %s из %s", "Batch stopped: %s of %s done").format(started, videos.size)
                throw e
            } finally {
                batch = null
                message = lastResult
            }
        }
    }

    /** The camera's full file (not its light copy) over Wi-Fi. */
    private fun previewUrlOf(file: CameraFile) = "http://${CameraTcp.HOST}${file.uri}"

    fun cancelExport() {
        batchJob?.cancel()
        exporter?.cancel()
        exportJob?.cancel()
        downloadJob?.cancel()
    }

    /** What the copy keeps from the original: the video codec, its bitrate (0 = the track has none), the short side
     * (px), its codec profile / level (0 = unknown). */
    private class ExportSource(
        val mime: String, val bitrate: Int, val lines: Int, val durationMs: Long,
        val profile: Int = 0, val level: Int = 0,
        val width: Int = 0, val height: Int = 0, val originalBitrate: Int = 0,
    )

    private fun exportSource(fileBytes: Long?, open: (android.media.MediaExtractor) -> Unit): ExportSource {
        val ex = android.media.MediaExtractor()
        try {
            open(ex)
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(android.media.MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("video/")) continue
                val w = f.getInteger(android.media.MediaFormat.KEY_WIDTH)
                val h = f.getInteger(android.media.MediaFormat.KEY_HEIGHT)
                val trackRate = if (f.containsKey(android.media.MediaFormat.KEY_BIT_RATE)) f.getInteger(android.media.MediaFormat.KEY_BIT_RATE) else 0
                // Without it in the track: the whole file's rate (size over length), a little over the video's.
                val durationUs = if (f.containsKey(android.media.MediaFormat.KEY_DURATION)) f.getLong(android.media.MediaFormat.KEY_DURATION) else 0L
                val rate = trackRate.takeIf { it > 0 } ?: fileBytes?.takeIf { durationUs > 0 }?.let { (it * 8_000_000L / durationUs).toInt() } ?: 0
                // The original's own codec when it is one of the two every phone encodes; at its bitrate and half
                // more (no less than 20 Mbit/s, no more than 200). No bitrate in the track and no file size: 0 — the
                // encoder then targets high quality itself (media3 refuses a set bitrate together with that).
                val out = if (mime == androidx.media3.common.MimeTypes.VIDEO_H265) mime else androidx.media3.common.MimeTypes.VIDEO_H264
                val target = if (rate > 0) (rate.toLong() * 15 / 10).coerceIn(20_000_000L, 200_000_000L).toInt() else 0
                val profile = if (f.containsKey(android.media.MediaFormat.KEY_PROFILE)) f.getInteger(android.media.MediaFormat.KEY_PROFILE) else 0
                val level = if (f.containsKey(android.media.MediaFormat.KEY_LEVEL)) f.getInteger(android.media.MediaFormat.KEY_LEVEL) else 0
                val rotation = if (f.containsKey(android.media.MediaFormat.KEY_ROTATION))
                    f.getInteger(android.media.MediaFormat.KEY_ROTATION) else 0
                val sideways = rotation % 180 != 0
                return ExportSource(out, target, minOf(w, h), durationUs / 1000, profile, level,
                    if (sideways) h else w, if (sideways) w else h, rate.coerceAtLeast(0))
            }
            error(tr("в файле нет видео", "no video in the file"))
        } finally {
            ex.release()
        }
    }

    /**
     * The video encoder settings for a save with colour, as close to the original as this install can ask for:
     * the original's codec profile / level (H.264 only — for H.265 the encoder picks its own 8-bit profile, since the
     * 10 bits of an I-Log file aren't kept), a longer key-frame interval when the original had one (fewer key frames
     * leave more bitrate for the picture), and the bitrate — the original's +50 %. A track without a bitrate and no
     * file size leaves it to the encoder's own high-quality targeting: media3 refuses a set bitrate together with it.
     */
    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    private fun encoderSettings(source: ExportSource, gopSeconds: Float?): androidx.media3.transformer.VideoEncoderSettings {
        val b = androidx.media3.transformer.VideoEncoderSettings.Builder()
        if (source.bitrate > 0) {
            b.setBitrate(source.bitrate)
        } else {
            // media3 1.11 has no high-quality targeting any more: the encoder's own default rate.
        }
        if (source.mime == androidx.media3.common.MimeTypes.VIDEO_H264 && source.profile != 0) {
            b.setEncodingProfileLevel(source.profile, source.level.takeIf { it != 0 } ?: androidx.media3.transformer.EncoderUtil.LEVEL_UNSET)
        }
        gopSeconds?.let { b.setiFrameIntervalSeconds(it) }
        return b.build()
    }

    /** How the copy's bitrate is described in the log: asked for, or left to the encoder's high-quality targeting. */
    private fun bitrateText(bitrate: Int) =
        if (bitrate > 0) "${bitrate / 1_000_000} Мбит/с" else tr("высокое качество (кодировщик сам)", "high quality (encoder's own)")

    /**
     * Runs the transformer on the main thread until it is done; [onPercent] twice a second. [uri]: the phone's copy, or
     * with [fromCamera] the camera's file over Wi-Fi (our data source, reading only what is needed). [parts] null: the
     * whole video, its sound copied (left out without [sound]); else those pieces in a row, each cut exactly, without
     * sound (joined afterwards, see [exportWithColor]).
     */
    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    private suspend fun transform(
        uri: String,
        fromCamera: Boolean,
        parts: List<Highlight>?,
        out: java.io.File,
        effects: List<androidx.media3.common.Effect>,
        source: ExportSource,
        gopSeconds: Float?,
        sound: Boolean,
        onPercent: (Int) -> Unit,
    ) {
        val camera = if (fromCamera) previewSource() ?: error(tr("нет связи с камерой по Wi-Fi", "no Wi-Fi link to the camera")) else null
        // A piece: the media item clipped to it, its picture only — the sound of pieces is joined with crossfades
        // afterwards (ClipAudio), which the transformer can't do.
        fun item(piece: Highlight?): androidx.media3.transformer.EditedMediaItem {
            val media = androidx.media3.common.MediaItem.Builder().setUri(uri).apply {
                if (piece != null) {
                    setClippingConfiguration(
                        androidx.media3.common.MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(piece.startMs)
                            .setEndPositionMs(piece.endMs ?: piece.startMs)
                            .build(),
                    )
                }
            }.build()
            return androidx.media3.transformer.EditedMediaItem.Builder(media)
                .setRemoveAudio(piece != null || !sound)
                .setEffects(androidx.media3.transformer.Effects(emptyList(), effects))
                .build()
        }
        val composition = androidx.media3.transformer.Composition.Builder(
            androidx.media3.transformer.EditedMediaItemSequence.Builder(parts?.map { item(it) } ?: listOf(item(null))).build(),
        ).build()
        runComposition(composition, out, source, gopSeconds, camera, onPercent)
    }

    /**
     * Runs the transformer on [composition] on the main thread until it is done; [onPercent] twice a second. [camera]:
     * the camera's data source, under the stock one — items may then be the camera's files over Wi-Fi as well as the
     * phone's own. Photos are taken in at half their size: a 50 MP photo whole does not fit in memory, and the video it
     * goes into is no bigger than 4K.
     */
    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    private suspend fun runComposition(
        composition: androidx.media3.transformer.Composition,
        out: java.io.File,
        source: ExportSource,
        gopSeconds: Float?,
        camera: androidx.media3.datasource.DataSource.Factory?,
        onPercent: (Int) -> Unit,
    ) = kotlinx.coroutines.coroutineScope {
        val done = kotlinx.coroutines.CompletableDeferred<Unit>()
        val encoders = androidx.media3.transformer.DefaultEncoderFactory.Builder(app)
            .setRequestedVideoEncoderSettings(encoderSettings(source, gopSeconds))
            .setEnableFallback(true)
            .build()
        val data = if (camera != null) androidx.media3.datasource.DefaultDataSource.Factory(app, camera)
        else androidx.media3.datasource.DefaultDataSource.Factory(app)
        val t = androidx.media3.transformer.Transformer.Builder(app)
            .setVideoMimeType(source.mime)
            .setEncoderFactory(encoders)
            .setAssetLoaderFactory(
                androidx.media3.transformer.DefaultAssetLoaderFactory(
                    app,
                    androidx.media3.transformer.DefaultDecoderFactory.Builder(app).build(),
                    androidx.media3.common.util.Clock.DEFAULT,
                    // Not ProgressiveMediaSource.Factory: that ignores the items' clipping (the whole picture came out).
                    androidx.media3.exoplayer.source.DefaultMediaSourceFactory(data),
                    androidx.media3.datasource.DataSourceBitmapLoader(
                        androidx.media3.datasource.DataSourceBitmapLoader.DEFAULT_EXECUTOR_SERVICE.get(),
                        data,
                        android.graphics.BitmapFactory.Options().apply { inSampleSize = 2 },
                    ),
                ),
            )
            .addListener(object : androidx.media3.transformer.Transformer.Listener {
                override fun onCompleted(composition: androidx.media3.transformer.Composition, exportResult: androidx.media3.transformer.ExportResult) {
                    done.complete(Unit)
                }

                override fun onError(
                    composition: androidx.media3.transformer.Composition,
                    exportResult: androidx.media3.transformer.ExportResult,
                    exportException: androidx.media3.transformer.ExportException,
                ) {
                    done.completeExceptionally(exportException)
                }
            })
            .build()
        exporter = t
        val ticker = launch {
            val holder = androidx.media3.transformer.ProgressHolder()
            while (true) {
                delay(500)
                if (t.getProgress(holder) == androidx.media3.transformer.Transformer.PROGRESS_STATE_AVAILABLE) onPercent(holder.progress)
            }
        }
        try {
            t.start(composition, out.absolutePath)
            done.await()
        } finally {
            ticker.cancel()
            if (!done.isCompleted) t.cancel()
            exporter = null
        }
    }

    // Last in the class: everything it uses (the lock, the store) exists only once the fields above are made — called
    // from an earlier init it crashed the app at start.
    init {
        loadAddedFiles()
    }
}
