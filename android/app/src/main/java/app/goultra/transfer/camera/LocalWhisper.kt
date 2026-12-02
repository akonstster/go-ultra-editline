package app.goultra.transfer.camera

import android.content.Context
import androidx.annotation.Keep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.BreakIterator
import java.util.Locale
import java.util.function.IntPredicate
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

@Keep
internal class LocalWhisper(private val model: Model, private val onModelProgress: (Float) -> Unit) : AutoCloseable {
    private var handle = 0L
    private var textCache: WhisperTextCache? = null

    enum class Model(
        val fileName: String, val size: Long, val sha: String, val revision: String,
    ) {
        BASE("base-q5_1.bin", 59_707_625L, "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898",
            "5359861c739e955e79d9a303bcbc70fb988958b1"),
        SMALL("small-q5_1.bin", 190_085_487L, "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb",
            "0b364b566045a405be7225ee1e415a073e04da77"),
    }

    data class Segment(val fromMs: Long, val untilMs: Long, val text: String, val anchors: List<SpeechAnchor> = emptyList())
    data class SpeechAnchor(val offset: Int, val atMs: Long)

    private suspend fun recognise(context: Context, pcm: FloatArray, language: String, onProgress: (Int) -> Unit): ByteArray {
        if (handle == 0L) {
            val file = prepare(context, model, onModelProgress)
            System.loadLibrary("project_whisper")
            handle = nativeOpen(file.path).also { check(it != 0L) { "Could not load Whisper model" } }
        }
        coroutineContext.ensureActive()
        val work = coroutineContext[Job]
        var reported = -250
        val stopOrReport = IntPredicate { ms ->
            val cancelled = work?.isActive == false
            if (!cancelled && ms >= 0 && ms - reported >= 250) {
                reported = ms
                onProgress(ms)
            }
            cancelled
        }
        val result = nativeRun(handle, pcm, language, Runtime.getRuntime().availableProcessors().coerceIn(1, 4), stopOrReport)
        coroutineContext.ensureActive()
        return checkNotNull(result) { "Whisper inference failed" }
    }

    override fun close() {
        if (handle != 0L) {
            nativeClose(handle)
            handle = 0L
        }
        textCache?.trim()
    }

    private external fun nativeRun(handle: Long, pcm: FloatArray, language: String, threads: Int, control: IntPredicate): ByteArray?
    private external fun nativeClose(handle: Long)

    companion object {
        private fun modelFile(context: Context, model: Model) = File(context.noBackupFilesDir, "whisper/${model.fileName}")
        fun hasModel(context: Context, model: Model) = modelFile(context, model).length() == model.size

        fun downloadedBytes(context: Context): Long = Model.entries.sumOf { model ->
            if (hasModel(context, model)) model.size else 0L
        }

        fun pruneIncompleteDownloads(context: Context) {
            val directory = modelFile(context, Model.BASE).parentFile ?: return
            val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
            directory.listFiles().orEmpty().filter {
                it.isFile && it.name.startsWith("whisper-") && it.extension == "part" && it.lastModified() < cutoff
            }.forEach { it.delete() }
        }

        private suspend fun prepare(context: Context, model: Model, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
            val file = modelFile(context, model)
            if (hasModel(context, model)) return@withContext file
            pruneIncompleteDownloads(context)
            progress(0f)
            check(file.parentFile?.mkdirs() == true || file.parentFile?.isDirectory == true)
            val temp = File.createTempFile("whisper-", ".part", file.parentFile)
            val path = "https://huggingface.co/ggerganov/whisper.cpp/resolve/${model.revision}/ggml-${model.fileName}"
            val connection = URL(path).openConnection() as HttpURLConnection
            connection.connectTimeout = 12_000
            connection.readTimeout = 15_000
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                connection.inputStream.use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            downloaded += n
                            check(downloaded <= model.size)
                            digest.update(buffer, 0, n)
                            output.write(buffer, 0, n)
                            progress((downloaded.toDouble() / model.size).toFloat())
                        }
                    }
                }
                check(downloaded == model.size && digest.digest().toHex() == model.sha) { "Invalid Whisper model" }
                check(temp.renameTo(file) || hasModel(context, model))
                file
            } finally {
                connection.disconnect()
                temp.delete()
            }
        }

        @JvmStatic
        private external fun nativeOpen(path: String): Long

        fun decode(bytes: ByteArray): List<Segment> = bytes.toString(Charsets.UTF_8).split('\u0000').mapNotNull { line ->
            val fields = line.split('\t', limit = 4)
            if (fields.size != 4) return@mapNotNull null
            val from = fields[0].toLongOrNull() ?: return@mapNotNull null
            val until = fields[1].toLongOrNull() ?: return@mapNotNull null
            val anchors = fields[2].split(',').mapNotNull {
                val offset = it.substringBefore(':').toIntOrNull() ?: return@mapNotNull null
                val time = it.substringAfter(':').toLongOrNull() ?: return@mapNotNull null
                SpeechAnchor(offset, time)
            }
            val text = fields[3]
            Segment(from, until, text, anchors).takeIf { until > from && text.any(Char::isLetterOrDigit) }
        }

        fun phrases(segment: Segment): List<Segment> {
            val text = segment.text
            val length = text.codePointCount(0, text.length)
            if (text.isBlank() || segment.untilMs <= segment.fromMs) return emptyList()
            val wide = text.any { Character.isIdeographic(it.code) || it in '\u3040'..'\u30ff' }
            val cps = length * 1000.0 / (segment.untilMs - segment.fromMs)
            val maxChars = if (wide) {
                if (cps > 10) 16 else 22
            } else when {
                cps > 24 -> 28
                cps > 18 -> 34
                else -> 44
            }

            val anchors = buildList {
                add(SpeechAnchor(0, segment.fromMs))
                for (point in segment.anchors) {
                    if (point.offset > last().offset && point.offset < length &&
                        point.atMs > last().atMs && point.atMs < segment.untilMs
                    ) add(point)
                }
                add(SpeechAnchor(length, segment.untilMs))
            }
            val breaks = BreakIterator.getLineInstance(Locale.ROOT).apply { setText(text) }
            val boundaries = buildList {
                add(0)
                var next = breaks.next()
                while (next != BreakIterator.DONE) {
                    add(next)
                    next = breaks.next()
                }
            }
            var anchor = 0
            val times = boundaries.map { boundary ->
                val offset = text.codePointCount(0, boundary)
                while (anchors[anchor + 1].offset < offset) anchor++
                val left = anchors[anchor]
                val right = anchors[anchor + 1]
                left.atMs + (right.atMs - left.atMs) * (offset - left.offset) / (right.offset - left.offset)
            }
            val last = boundaries.lastIndex
            val cost = DoubleArray(boundaries.size)
            val nextCue = IntArray(last)
            for (start in last - 1 downTo 0) {
                cost[start] = Double.POSITIVE_INFINITY
                for (end in start + 1..last) {
                    val duration = times[end] - times[start]
                    val phrase = text.substring(boundaries[start], boundaries[end]).trim()
                    val chars = phrase.codePointCount(0, phrase.length)
                    if (end > start + 1 && (duration > 3_000 || chars > maxChars)) break
                    val punctuation = phrase.trimEnd('"', '\'', '»', '”', ')', ']').lastOrNull()
                    val reward = when (punctuation) {
                        '.', '!', '?', '…', '。', '！', '？' -> 0.38
                        ',', ';', ':', '—', '，', '、' -> 0.20
                        else -> 0.0
                    }
                    val ideal = ((duration - 2_350) / 2_350.0)
                    val short = ((800 - duration).coerceAtLeast(0L) / 800.0)
                    val score = 0.75 + ideal * ideal + short - reward + cost[end]
                    if (score < cost[start]) {
                        cost[start] = score
                        nextCue[start] = end
                    }
                }
            }
            return buildList {
                var start = 0
                while (start < last) {
                    val end = nextCue[start]
                    val phrase = text.substring(boundaries[start], boundaries[end]).trim().replace(Regex("\\s+"), " ")
                    val from = times[start]
                    val until = minOf(from + 3_000L, times[end])
                    if (phrase.isNotEmpty() && until > from) add(Segment(from, until, phrase))
                    start = end
                }
            }
        }

        private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    }

    suspend fun transcribe(
        context: Context, reader: ClipAudio.PcmSource, mediaKey: String, fromMs: Long, untilMs: Long,
        language: String, onProgress: (Long, Boolean) -> Unit, onChunk: (List<Segment>) -> Unit,
    ) {
        val cache = textCache ?: WhisperTextCache(context.cacheDir).also { textCache = it }
        for (window in whisperWindows(fromMs, untilMs, reader.durationMs)) {
            coroutineContext.ensureActive()
            val (start, end, windowStart, windowEnd) = window
            val requestedStart = maxOf(fromMs, start)
            val requestedEnd = minOf(untilMs, end)
            val key = window.cacheKey(model, mediaKey, language)
            val name = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).toHex()
            val bytes = cache.read(name) ?: run {
                onProgress(requestedStart - fromMs, true)
                val pcm = runInterruptible { whisperMono16k(reader, windowStart, windowEnd) }
                coroutineContext.ensureActive()
                val recognised = if (pcm.none { abs(it) >= 0.003f }) ByteArray(0) else {
                    onProgress(requestedStart - fromMs, false)
                    val primary = recognise(context, pcm, language) { at ->
                        onProgress((windowStart + at).coerceIn(requestedStart, requestedEnd) - fromMs, false)
                    }
                    if (model == Model.SMALL) recoverSpeechGaps(context, pcm, language, primary) else primary
                }
                coroutineContext.ensureActive()
                cache.write(name, recognised)
                recognised
            }
            val segments = decode(bytes).flatMap { phrasesWithinAudio(it, windowEnd - windowStart) }.mapNotNull { segment ->
                val from = segment.fromMs + windowStart
                val until = segment.untilMs + windowStart
                if (from + (until - from) / 2 !in start until end) return@mapNotNull null
                val clippedFrom = maxOf(from, requestedStart)
                val clippedEnd = minOf(until, requestedEnd)
                segment.copy(fromMs = clippedFrom, untilMs = clippedEnd).takeIf { clippedEnd > clippedFrom }
            }
            coroutineContext.ensureActive()
            onChunk(segments)
            onProgress(requestedEnd - fromMs, false)
        }
    }

    private suspend fun recoverSpeechGaps(context: Context, pcm: FloatArray, language: String, primary: ByteArray): ByteArray {
        val duration = pcm.size / 16L
        val decoded = decode(primary)
        val ranges = whisperSpeechGaps(decoded, pcm)
        if (ranges.isEmpty()) return primary
        val extra = mutableListOf<Segment>()
        for ((from, until) in ranges) {
            coroutineContext.ensureActive()
            val audioStart = maxOf(0L, from - 350L)
            val audioEnd = minOf(duration, until + 350L)
            val samples = pcm.copyOfRange((audioStart * 16).toInt(), (audioEnd * 16).toInt())
            val words = decode(recognise(context, samples, language) {}).flatMap { phrasesWithinAudio(it, audioEnd - audioStart) }
            for (phrase in words) {
                val start = audioStart + phrase.fromMs
                val end = audioStart + phrase.untilMs
                if (start + (end - start) / 2 !in from until until) continue
                extra += phrase.copy(fromMs = maxOf(start, from), untilMs = minOf(end, until))
            }
        }
        if (extra.isEmpty()) return primary
        return buildString {
            for (segment in (decoded + extra).sortedBy { it.fromMs }) {
                append(segment.fromMs).append('\t').append(segment.untilMs).append('\t')
                for (point in segment.anchors) append(point.offset).append(':').append(point.atMs).append(',')
                append('\t').append(segment.text).append('\u0000')
            }
        }.toByteArray(Charsets.UTF_8)
    }

}

internal data class WhisperWindow(val start: Long, val end: Long, val audioStart: Long, val audioEnd: Long) {
    fun cacheKey(model: LocalWhisper.Model, mediaKey: String, language: String): String {
        val version = if (model == LocalWhisper.Model.SMALL) 5 else 4
        return "$version|${model.sha}|$mediaKey|$language|$audioStart|$audioEnd"
    }
}

internal data class SpeechGap(val from: Long, val end: Long)

internal fun whisperSpeechGaps(segments: List<LocalWhisper.Segment>, pcm: FloatArray): List<SpeechGap> {
    val duration = pcm.size / 16L
    // A window that Whisper classified as entirely silent is left alone. Retry sustained missing
    // audio only within a window that already contains recognised speech.
    if (segments.isEmpty() || duration < 4_500L) return emptyList()
    return buildList {
        fun addGap(from: Long, end: Long) {
            val length = end - from
            if (length < 4_500L) return
            var activeMs = 0L
            for (start in from until end step 250L) {
                val stop = minOf(start + 250L, end)
                val first = (start * 16).toInt()
                val last = (stop * 16).toInt()
                var energy = 0.0
                for (i in first until last) energy += pcm[i] * pcm[i]
                if (last > first && energy / (last - first) >= 0.000025) activeMs += stop - start
            }
            if (activeMs < maxOf(1_500L, length / 4)) return
            val parts = ((length + 8_999L) / 9_000L).toInt()
            for (i in 0 until parts) add(SpeechGap(from + length * i / parts, from + length * (i + 1) / parts))
        }
        var covered = 0L
        for (segment in segments.sortedBy { it.fromMs }) {
            addGap(covered, segment.fromMs.coerceIn(0L, duration))
            covered = maxOf(covered, segment.untilMs.coerceIn(0L, duration))
        }
        addGap(covered, duration)
    }
}

internal fun whisperWindows(fromMs: Long, untilMs: Long, durationMs: Long): Sequence<WhisperWindow> = sequence {
    val blockMs = 22_000L
    val overlapMs = 650L
    val mediaEnd = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
    // Keep windows fixed in source time so trims and moves reuse already recognised speech.
    for (start in (fromMs / blockMs * blockMs) until minOf(untilMs, mediaEnd) step blockMs) {
        val end = minOf(start + blockMs, mediaEnd)
        if (end > fromMs) yield(WhisperWindow(start, end, maxOf(0L, start - overlapMs), minOf(mediaEnd, end + overlapMs)))
    }
}

// Whisper can time the last segment against its padded input. Constrain its text
// to real audio before using the per-phrase midpoint to assign it to a window.
internal fun phrasesWithinAudio(segment: LocalWhisper.Segment, durationMs: Long): List<LocalWhisper.Segment> =
    LocalWhisper.phrases(segment.copy(fromMs = segment.fromMs.coerceAtLeast(0L), untilMs = minOf(segment.untilMs, durationMs)))

internal fun whisperMono16k(reader: ClipAudio.PcmSource, fromMs: Long, untilMs: Long): FloatArray {
    val targetRate = 16_000
    val length = ((untilMs - fromMs) * targetRate / 1000).toInt()
    if (length <= 0) return FloatArray(0)
    val sourceStart = fromMs * reader.rate / 1000 + reader.delayFrames
    // Include both source frames used by the final interpolated sample.
    val lastSourceFrame = (length - 1).toLong() * reader.rate / targetRate
    val samples = reader.read(sourceStart, lastSourceFrame.toInt() + 2)
    return FloatArray(length) { i ->
        val sourcePosition = i.toLong() * reader.rate
        val frame = (sourcePosition / targetRate).toInt()
        val fraction = (sourcePosition % targetRate).toDouble() / targetRate
        var sum = 0.0
        for (ch in 0 until reader.channels) {
            val a = samples[frame * reader.channels + ch].toDouble()
            val b = samples[(frame + 1) * reader.channels + ch].toDouble()
            sum += a + (b - a) * fraction
        }
        (sum / (reader.channels * 32768.0)).toFloat()
    }
}
