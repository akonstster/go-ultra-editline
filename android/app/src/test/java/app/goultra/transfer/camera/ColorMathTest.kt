package app.goultra.transfer.camera

import app.goultra.transfer.ui.ColorLook

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ColorMathTest {
    private val orange = floatArrayOf(0.8f, 0.5f, 0.2f)

    @Test
    fun `light controls round trip and old grades keep neutral tonal settings`() {
        val look = ColorLook(exposure = -0.5f, skin = 0.3f, highlights = -0.4f, shadows = 0.6f)
        org.junit.Assert.assertEquals(look, ColorLook.decode(look.encode()))
        val old = look.encode().split(',').take(13).joinToString(",")
        org.junit.Assert.assertEquals(look.copy(highlights = 0f, shadows = 0f), ColorLook.decode(old))
        org.junit.Assert.assertFalse(ColorLook(shadows = 0.1f).isPlain(false))
    }

    @Test
    fun noChangeIsIdentity() {
        assertArrayEquals(orange, ColorMath.apply(ColorMath.saturationMatrix(1f), orange), 1e-5f)
    }

    @Test
    fun noSaturationIsGreyOfTheSameLuma() {
        val grey = ColorMath.apply(ColorMath.saturationMatrix(0f), orange)
        val luma = 0.2126f * 0.8f + 0.7152f * 0.5f + 0.0722f * 0.2f
        assertArrayEquals(floatArrayOf(luma, luma, luma), grey, 1e-5f)
    }

    @Test
    fun oneStopUpIsTwiceTheLight() {
        val before = floatArrayOf(0.04f, 0.4f, 0f)
        val after = ColorMath.light(before, ColorMath.exposureGain(1f), ColorMath.saturationMatrix(1f), 0f, 0f)
        assertEquals(2f * ColorMath.toLinear(before[0]), ColorMath.toLinear(after[0]), 1e-6f)
        assertEquals(2f * ColorMath.toLinear(before[1]), ColorMath.toLinear(after[1]), 1e-6f)
        assertEquals(0f, after[2], 0f)
    }
}
