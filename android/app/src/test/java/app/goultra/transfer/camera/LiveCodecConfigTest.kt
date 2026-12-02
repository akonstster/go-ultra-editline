package app.goultra.transfer.camera

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveCodecConfigTest {
    private val annexB = byteArrayOf(0, 0, 0, 1)

    @Test
    fun `AVC collects SPS and PPS in separate codec buffers`() {
        val headers = LiveCodecHeaders()
        val sps = byteArrayOf(0x67, 0x64, 0x20)
        val pps = byteArrayOf(0x68, 0x11, 0x22)
        assertNull(headers.accept(sps, listOf(0 to sps.size)))
        val config = checkNotNull(headers.accept(pps, listOf(0 to pps.size)))
        assertEquals(LiveVideoCodec.AVC, config.codec)
        assertEquals(2, config.buffers.size)
        assertArrayEquals(annexB + sps, config.buffers[0])
        assertArrayEquals(annexB + pps, config.buffers[1])
    }

    @Test
    fun `HEVC waits for all three parameter sets and keeps them in one codec buffer`() {
        val headers = LiveCodecHeaders()
        val vps = byteArrayOf(0x40, 1, 0x10)
        val sps = byteArrayOf(0x42, 1, 0x20)
        val pps = byteArrayOf(0x44, 1, 0x30)
        val initial = vps + sps
        assertNull(headers.accept(initial, listOf(0 to 3, 3 to 6)))
        val config = checkNotNull(headers.accept(pps, listOf(0 to pps.size)))
        assertEquals(LiveVideoCodec.HEVC, config.codec)
        assertArrayEquals(annexB + vps + annexB + sps + annexB + pps, config.buffers.single())
    }

    @Test
    fun `picture boundaries read the first slice bit after the selected codec header`() {
        val avc = LiveVideoCodec.AVC
        val hevc = LiveVideoCodec.HEVC
        assertTrue(avc.startsPicture(byteArrayOf(0x65, 0x80.toByte()), 0, 2))
        assertFalse(avc.startsPicture(byteArrayOf(0x65, 0x40), 0, 2))
        assertTrue(hevc.startsPicture(byteArrayOf(0x26, 1, 0x80.toByte()), 0, 3))
        assertFalse(hevc.startsPicture(byteArrayOf(0x26, 1, 0x40), 0, 3))
    }
}
