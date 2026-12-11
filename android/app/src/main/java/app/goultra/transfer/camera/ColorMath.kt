package app.goultra.transfer.camera

import kotlin.math.pow

/** Shared light and saturation maths for the GL renderer and the thumbnail LUT. */
object ColorMath {
    private val LUMA = floatArrayOf(0.2126f, 0.7152f, 0.0722f)

    fun exposureGain(ev: Float): Float = 2.0.pow(ev.toDouble()).toFloat()

    fun toLinear(value: Float): Float =
        if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).pow(2.4f)

    fun toEncoded(value: Float): Float =
        if (value <= 0.0031308f) 12.92f * value else 1.055f * value.pow(1f / 2.4f) - 0.055f

    fun saturationMatrix(saturation: Float): FloatArray {
        val out = FloatArray(16)
        for (row in 0..2) {
            for (col in 0..2) {
                out[col * 4 + row] = (if (row == col) saturation else 0f) + (1f - saturation) * LUMA[col]
            }
        }
        out[15] = 1f
        return out
    }

    fun light(rgb: FloatArray, gain: Float, matrix: FloatArray, highlights: Float, shadows: Float): FloatArray {
        val exposed = if (gain == 1f) rgb else FloatArray(3) { toEncoded(toLinear(rgb[it]) * gain) }
        val adjusted = apply(matrix, exposed)
        val luma = adjusted.indices.sumOf { (LUMA[it] * adjusted[it].coerceIn(0f, 1f)).toDouble() }.toFloat()
        fun smooth(from: Float, to: Float): Float {
            val t = ((luma - from) / (to - from)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
        val shadow = shadows * (1f - smooth(0f, 0.55f)) * if (shadows < 0f) minOf(luma, 0.22f) else 0.22f
        val highlight = highlights * smooth(0.40f, 1f) * 0.26f
        return FloatArray(3) { (adjusted[it] + shadow + highlight).coerceIn(0f, 1f) }
    }

    /** Applies [m] (column-major) to an RGB colour — for tests and checks. */
    fun apply(m: FloatArray, rgb: FloatArray): FloatArray =
        FloatArray(3) { row -> (0..2).sumOf { col -> (m[col * 4 + row] * rgb[col]).toDouble() }.toFloat() }
}
