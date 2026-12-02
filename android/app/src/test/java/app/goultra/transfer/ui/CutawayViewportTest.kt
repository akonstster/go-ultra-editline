package app.goultra.transfer.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CutawayViewportTest {
    @Test
    fun `pinch keeps source time under the moving midpoint`() {
        val full = CutawayViewport.full(1_000L, 11_000L)
        val zoomed = full.zoom(2f, 0.5f, 0.6f, 1_000L, 11_000L)
        assertEquals(5_000.0, zoomed.duration, 0.001)
        assertEquals(0.6f, zoomed.fraction(6_000L), 0.0001f)
    }

    @Test
    fun `pan and zoom stay within the source and zoom can return to full view`() {
        val full = CutawayViewport.full(1_000L, 11_000L)
        val zoomed = full.zoom(1_000f, 0.5f, 0.5f, 1_000L, 11_000L)
        assertEquals(400.0, zoomed.duration, 0.001)
        assertEquals(1_000.0, zoomed.pan(100f, 1_000L, 11_000L).start, 0.001)
        assertEquals(11_000.0, zoomed.pan(-100f, 1_000L, 11_000L).end, 0.001)
        assertEquals(full, zoomed.zoom(0.001f, 0.5f, 0.5f, 1_000L, 11_000L))
    }
}
