package app.goultra.transfer.camera

import kotlin.math.abs

/** Detect sustained changes in colour and image layout in a sequence of small, equally sized frames. */
internal object CutawayScenes {
    const val WIDTH = 32
    const val HEIGHT = 18

    data class Frame(val atMs: Long, val histogram: FloatArray, val blocks: FloatArray) {
        fun distance(other: Frame): Float {
            val colour = histogram.indices.sumOf { abs(histogram[it] - other.histogram[it]).toDouble() } / 6.0
            val layout = blocks.indices.sumOf { abs(blocks[it] - other.blocks[it]).toDouble() } / blocks.size
            return (0.65 * colour + 0.35 * layout).toFloat()
        }
    }

    fun frame(atMs: Long, pixels: IntArray): Frame {
        val histogram = FloatArray(24)
        val blocks = FloatArray(24)
        for ((i, pixel) in pixels.withIndex()) {
            val r = (pixel shr 16) and 255
            val g = (pixel shr 8) and 255
            val b = pixel and 255
            histogram[r / 32]++
            histogram[8 + g / 32]++
            histogram[16 + b / 32]++
            val x = (i % WIDTH) / 8
            val y = (i / WIDTH) / 3
            blocks[y * 4 + x] += (r + 2 * g + b) / (4f * 255f * 24f)
        }
        for (i in histogram.indices) histogram[i] /= pixels.size.toFloat()
        return Frame(atMs, histogram, blocks)
    }

    fun boundaries(frames: List<Frame>, durationMs: Long): List<Pair<Frame, Frame>> = buildList {
        var last = 0L
        for (i in 2 until frames.lastIndex) {
            val previous = frames[i - 1]
            val next = frames[i]
            if (next.atMs - last < 700L || durationMs - next.atMs < 700L) continue
            val before = frames[i - 2]
            val after = frames[i + 1]
            val change = previous.distance(next)
            if (change >= 0.27f && before.distance(after) >= 0.24f &&
                before.distance(previous) < change * 0.8f && next.distance(after) < change * 0.8f) {
                add(previous to next)
                last = next.atMs
            }
        }
    }
}
