package app.goultra.transfer.camera

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WhisperTextCacheTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `recognition cache trims least recent results and clears only its directory`() {
        var now = System.currentTimeMillis() + 10_000L
        val cache = WhisperTextCache(folder.root) { now }
        val keep = byteArrayOf(1, 2, 3)
        cache.write("first", keep)
        cache.write("second", byteArrayOf(5, 6, 7))
        assertArrayEquals(keep, cache.read("first"))
        cache.trim(maxBytes = 3)
        assertEquals(3L, cache.bytes())
        assertNull(cache.read("second"))
        assertArrayEquals(keep, cache.read("first"))

        val model = folder.newFile("small.bin")
        now += 46L * 24 * 60 * 60 * 1000
        cache.trim()
        assertEquals(0L, cache.bytes())
        cache.write("third", keep)
        assertTrue(cache.clear())
        assertTrue(model.isFile)
    }
}
