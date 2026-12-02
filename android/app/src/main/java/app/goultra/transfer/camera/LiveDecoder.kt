package app.goultra.transfer.camera

import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.view.Surface
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Hardware AVC/HEVC decoder for the camera preview stream, rendering straight into [surface].
 * Video packets: `01 00 00 20 [u64 LE timestamp µs]` + Annex B NAL units from byte 12.
 * The codec is configured when the stream's parameter sets arrive: some decoders (Huawei Kirin)
 * output nothing when parameter sets only arrive in-band.
 * The first [DUMP_BYTES] of the stream are saved to [dumpFile] for offline analysis.
 */
class LiveDecoder(
    @Volatile private var surface: Surface,
    private val log: (String) -> Unit,
    private val dumpFile: File? = null,
    /** Real picture size from the decoder: the stream follows the recording's shape (16:9, 4:3, 2.35:1). */
    private val onSize: (Int, Int) -> Unit = { _, _ -> },
) {
    private val queue = ArrayBlockingQueue<Pair<ByteArray, Long>>(90)
    @Volatile private var running = true
    @Volatile private var config: LiveCodecConfig? = null
    @Volatile private var receivedStreamPacket = false
    @Volatile private var receivedVideoPacket = false
    private val firstFrame = CompletableDeferred<Unit>()
    private val codecHeaders = LiveCodecHeaders()
    @Volatile var width = 1280
    @Volatile var height = 720
    private var dropped = 0
    private var dump: FileOutputStream? = runCatching { dumpFile?.let { FileOutputStream(it) } }.getOrNull()
    private var dumped = 0L
    /** Guards codec calls: [setSurface] comes from the UI thread while the loop runs on its own. */
    private val codecLock = Any()
    private var codec: MediaCodec? = null
    private val thread = Thread(::loop, "live-decoder").apply { start() }

    /**
     * Moves the picture to another view without restarting the stream (portrait box ↔ full-screen landscape).
     * Synchronous, so the caller may release the old surface right after.
     */
    fun setSurface(s: Surface) {
        synchronized(codecLock) {
            if (s == surface) return
            surface = s
            codec?.let { c -> runCatching { c.setOutputSurface(s) }.onFailure { log("декодер: смена экрана: ${it.message}") } }
        }
    }

    /** Called with every stream packet (reader thread); non-video packets are ignored. */
    fun onPacket(p: ByteArray) {
        if (!running || p.size <= 12) return
        if (!receivedStreamPacket) receivedStreamPacket = true
        dump?.let { out ->
            runCatching { out.write(le32(p.size)); out.write(p) } // whole packets, for offline analysis
            dumped += p.size + 4
            if (dumped > DUMP_BYTES) {
                runCatching { out.close() }
                dump = null
                log("трансляция: ${dumped / 1024} КБ потока сохранено в ${dumpFile?.name}")
            }
        }
        if (p[3].toInt() != 0x20) return // gyro / sync packets
        if (!receivedVideoPacket) receivedVideoPacket = true
        val data = p.copyOfRange(12, p.size)
        val nals = splitNals(data)
        val first = nals.firstOrNull() ?: return
        val stream = config ?: (codecHeaders.accept(data, nals) ?: return).also {
            config = it
            log("трансляция: получены параметры ${it.codec.name}, ${it.buffers.sumOf { buffer -> buffer.size }} Б")
        }
        // A frame comes as 3 slice packets; decoders (Huawei Kirin) want the whole access unit in one input
        // buffer. A new frame starts at a parameter set after a slice or at the first slice of the next picture
        // (timestamps can't be used: slices of one frame may differ by 1 ms). Timestamps are milliseconds.
        if (auHasSlice && stream.codec.startsPicture(data, first.first, first.second)) {
            if (!queue.offer(au.toByteArray() to auTs)) dropped++ // decoder too slow: drop rather than lag
            au.reset()
            auHasSlice = false
        }
        if (!auHasSlice && nals.any { (start, _) -> stream.codec.isSlice(stream.codec.type(data[start])) }) {
            auHasSlice = true
            auTs = ((u32(p, 4).toLong() and 0xFFFFFFFFL) or (u32(p, 8).toLong() shl 32)) * 1000
        }
        au.write(data)
    }

    private val au = java.io.ByteArrayOutputStream()
    private var auHasSlice = false
    private var auTs = -1L

    private fun loop() {
        while (running && config == null) Thread.sleep(10)
        val stream = config ?: return
        val codec = synchronized(codecLock) { openCodec(stream)?.also { codec = it } } ?: return
        val info = MediaCodec.BufferInfo()
        var frames = 0
        var fed = 0
        try {
            while (running) {
                queue.poll(10, TimeUnit.MILLISECONDS)?.let { (data, ts) ->
                    val index = synchronized(codecLock) { codec.dequeueInputBuffer(20_000) }
                    if (index >= 0) {
                        synchronized(codecLock) {
                            codec.getInputBuffer(index)!!.apply { clear(); put(data) }
                            codec.queueInputBuffer(index, 0, data.size, ts, 0)
                        }
                        fed++
                    } else {
                        dropped++
                    }
                }
                while (true) {
                    val out = synchronized(codecLock) { codec.dequeueOutputBuffer(info, 0) }
                    if (out >= 0) {
                        synchronized(codecLock) { codec.releaseOutputBuffer(out, true) }
                        if (++frames == 1) {
                            log("трансляция: первый кадр на экране")
                            firstFrame.complete(Unit)
                        }
                    } else if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val f = codec.outputFormat
                        // The visible area (crop) if the decoder reports one, else the full buffer.
                        val w = if (f.containsKey("crop-right")) f.getInteger("crop-right") - f.getInteger("crop-left") + 1
                        else f.getInteger(MediaFormat.KEY_WIDTH)
                        val h = if (f.containsKey("crop-bottom")) f.getInteger("crop-bottom") - f.getInteger("crop-top") + 1
                        else f.getInteger(MediaFormat.KEY_HEIGHT)
                        log("трансляция: ${w}×$h")
                        onSize(w, h)
                    } else {
                        break
                    }
                }
            }
        } catch (e: Exception) {
            log("декодер остановлен: ${e.message}")
        } finally {
            synchronized(codecLock) {
                this.codec = null
                runCatching { codec.stop() }
                runCatching { codec.release() }
            }
            log("трансляция: подано $fed, кадров $frames, пропущено $dropped")
        }
    }

    /** Tries decoders for the detected format, hardware first. */
    private fun openCodec(stream: LiveCodecConfig): MediaCodec? {
        val mime = stream.codec.mime
        val names = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { !it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, true) } }
            .sortedBy { if (Build.VERSION.SDK_INT >= 29 && it.isSoftwareOnly) 1 else 0 }
            .map { it.name }
        for (name in names) {
            val codec = runCatching { MediaCodec.createByCodecName(name) }.getOrNull() ?: continue
            try {
                val format = MediaFormat.createVideoFormat(mime, width, height)
                stream.buffers.forEachIndexed { index, buffer -> format.setByteBuffer("csd-$index", ByteBuffer.wrap(buffer)) }
                codec.configure(format, surface, null, 0)
                codec.start()
                log("декодер: $name, ${width}×$height")
                return codec
            } catch (e: Exception) {
                log("декодер $name не настроился: ${e.message}")
                runCatching { codec.release() }
            }
        }
        log("ни один декодер ${stream.codec.name} не подошёл")
        return null
    }

    fun release() {
        running = false
        firstFrame.cancel()
        thread.join(1_000)
        runCatching { dump?.close() }
    }

    suspend fun awaitFirstFrame(timeoutMs: Long): Boolean = withTimeoutOrNull(timeoutMs) { firstFrame.await() } != null

    suspend fun awaitFirstFrame() = firstFrame.await()

    fun startupStatus(): String = "пакеты=$receivedStreamPacket, видео=$receivedVideoPacket, кодек=${config?.codec ?: "не определён"}"

    private companion object {
        const val DUMP_BYTES = 5_000_000L

        /** [start, end) of every NAL payload (after its start code). */
        fun splitNals(data: ByteArray): List<Pair<Int, Int>> {
            val starts = mutableListOf<Pair<Int, Int>>() // (start code position, payload start)
            var i = 0
            while (i + 3 <= data.size) {
                if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) {
                    if (data[i + 2].toInt() == 1) {
                        starts += i to i + 3
                        i += 3
                        continue
                    }
                    if (i + 4 <= data.size && data[i + 2].toInt() == 0 && data[i + 3].toInt() == 1) {
                        starts += i to i + 4
                        i += 4
                        continue
                    }
                }
                i++
            }
            return starts.mapIndexedNotNull { n, (_, payload) ->
                val end = if (n + 1 < starts.size) starts[n + 1].first else data.size
                if (end > payload) payload to end else null
            }
        }
    }
}
