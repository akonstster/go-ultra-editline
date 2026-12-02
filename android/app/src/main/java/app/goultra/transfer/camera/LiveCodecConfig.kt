package app.goultra.transfer.camera

internal enum class LiveVideoCodec(val mime: String) {
    AVC("video/avc"), HEVC("video/hevc");

    fun type(header: Byte): Int = when (this) {
        AVC -> header.toInt() and 0x1F
        HEVC -> (header.toInt() shr 1) and 0x3F
    }

    fun isSlice(type: Int): Boolean = when (this) {
        AVC -> type in 1..5
        HEVC -> type in 0..31
    }

    fun startsPicture(data: ByteArray, start: Int, end: Int): Boolean {
        val type = type(data[start])
        if (when (this) { AVC -> type in 7..9; HEVC -> type in 32..35 }) return true
        val payload = start + if (this == AVC) 1 else 2
        // AVC's Exp-Golomb first_mb_in_slice is zero when its first bit is set.
        // HEVC puts first_slice_segment_in_pic_flag at the same bit after its two-byte header.
        return isSlice(type) && payload < end && data[payload].toInt() and 0x80 != 0
    }
}

internal data class LiveCodecConfig(val codec: LiveVideoCodec, val buffers: List<ByteArray>)

/** A camera can send the parameter sets together with a keyframe or in separate packets. */
internal class LiveCodecHeaders {
    private val avc = arrayOfNulls<ByteArray>(2)
    private val hevc = arrayOfNulls<ByteArray>(3)
    private val startCode = byteArrayOf(0, 0, 0, 1)

    fun accept(data: ByteArray, nals: List<Pair<Int, Int>>): LiveCodecConfig? {
        for ((start, end) in nals) {
            if (end - start < 3 || data[start].toInt() and 0x80 != 0) continue
            val header = data[start].toInt() and 0xFF
            val avcType = LiveVideoCodec.AVC.type(data[start])
            when {
                header in 0x40..0x44 && header % 2 == 0 && data[start + 1].toInt() and 7 != 0 ->
                    hevc[(header - 0x40) / 2] = startCode + data.copyOfRange(start, end)
                avcType in 7..8 -> avc[avcType - 7] = startCode + data.copyOfRange(start, end)
            }
        }
        return when {
            hevc.all { it != null } -> LiveCodecConfig(LiveVideoCodec.HEVC,
                listOf(hevc.filterNotNull().reduce(ByteArray::plus)))
            avc.all { it != null } -> LiveCodecConfig(LiveVideoCodec.AVC, avc.filterNotNull())
            else -> null
        }
    }
}
