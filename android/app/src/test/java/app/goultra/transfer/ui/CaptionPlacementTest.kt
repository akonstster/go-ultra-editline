package app.goultra.transfer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionPlacementTest {
    @Test
    fun `captions anchored at the same place stack within the frame`() {
        val first = CaptionFrameBox(20f, 160f, 150f, 35f)
        val wanted = CaptionFrameBox(30f, 150f, 155f, 22f)
        val second = checkNotNull(placeCaption(wanted, 200f, 5f, listOf(first)))
        val third = checkNotNull(placeCaption(wanted, 200f, 5f, listOf(first, second)))
        assertEquals(123f, second.top, 0.01f)
        assertEquals(96f, third.top, 0.01f)
        assertTrue(second.bottom < first.top)
    }

    @Test
    fun `independent horizontal positions stay at the same height`() {
        val left = CaptionFrameBox(5f, 50f, 35f, 20f)
        val right = CaptionFrameBox(55f, 95f, 35f, 20f)
        assertEquals(right, placeCaption(right, 100f, 4f, listOf(left)))
        assertNull(placeCaption(left.copy(height = 110f), 100f, 4f, emptyList()))
        assertNotNull(placeCaption(left.copy(height = 85f), 100f, 4f, emptyList()))
    }
}
