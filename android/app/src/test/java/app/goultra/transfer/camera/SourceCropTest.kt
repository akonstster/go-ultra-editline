package app.goultra.transfer.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceCropTest {
    @Test
    fun `portrait crop on a wide original stays in bounds and retains its aspect`() {
        val source = 16f / 9f
        val preset = FrameAspect.PORTRAIT
        val placement = ClipFraming(FrameFit.FILL).transform(source, requireNotNull(preset.ratio),
            0.25f, -0.15f, 0.6f, -0.4f, 2.5f, cover = true)
        val crop = cropFromPlacement(source, preset, placement)
        val restored = cropFromPlacement(source, preset, crop.toPlacement(source))
        assertEquals(requireNotNull(preset.ratio), crop.aspect(source), 0.0001f)
        assertTrue(crop.left >= 0f && crop.top >= 0f && crop.right <= 1f && crop.bottom <= 1f)
        assertEquals(crop.left, restored.left, 0.0001f)
        assertEquals(crop.top, restored.top, 0.0001f)
        assertEquals(crop.width, restored.width, 0.0001f)
        assertEquals(crop.height, restored.height, 0.0001f)
    }

    @Test
    fun `a neighbouring plan and a different angle do not inherit a shot override`() {
        val crop = SourceCrop(0.25f, 0.25f, 0.5f, 0.5f)
        val override = ShotCrop("cam.mp4", 1000, 2000, crop)
        val crops = listOf(override)
        assertEquals(override, crops.cropFor("cam.mp4", 1100, 1900))
        assertNull(crops.cropFor("cam.mp4", 2000, 3000))
        assertNull(crops.cropFor("other.mp4", 1000, 2000))
    }
}
