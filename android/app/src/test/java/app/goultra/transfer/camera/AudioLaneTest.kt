package app.goultra.transfer.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioLaneTest {
    @Test
    fun `the incoming clip crossfades automatically with only the most recent overlapping clip`() {
        val left = clip("a", 0, 8_000)
        val middle = clip("b", 2_000, 7_000)
        val right = clip("c", 5_000, 6_000)
        val intoRight = AudioLane(listOf(left, middle, right)).intersections.filter { it.right.id == right.id }
        assertEquals(listOf("b"), intoRight.filter { it.primary && it.crossfade }.map { it.left.id })
        assertFalse(intoRight.first { it.left.id == left.id }.crossfade)
        val override = left.copy(crossfades = mapOf(right.id to true))
        assertTrue(AudioLane(listOf(override, middle, right)).intersections.first {
            it.left.id == left.id && it.right.id == right.id
        }.crossfade)
    }

    @Test
    fun `overlap preserves power while an exposed edge fades to silence`() {
        val lane = AudioLane(listOf(clip("a", 0, 2_000), clip("b", 1_000, 2_000)))
        val gains = FloatArray(2)
        for (ms in 1_000..1_999 step 13) {
            lane.gains(ms.toDouble(), lane.active(ms.toDouble()), gains)
            assertEquals(1f, gains.sumOf { (it * it).toDouble() }.toFloat(), 0.0001f)
        }
        lane.gains(1_500.0, lane.active(1_500.0), gains)
        assertEquals(gains[0], gains[1], 0.0001f)
        lane.gains(30.0, lane.active(30.0), gains)
        assertEquals(0.5f, gains[0], 0.0001f)
        lane.gains(2_970.0, lane.active(2_970.0), gains)
        assertEquals(0.5f, gains[1], 0.0001f)
    }

    @Test
    fun `a contained clip crossfades in and back without a hard jump`() {
        val lane = AudioLane(listOf(clip("a", 0, 3_000), clip("b", 1_000, 1_000)))
        val gains = FloatArray(2)
        lane.gains(1_500.0, lane.active(1_500.0), gains)
        assertEquals(1f, gains[1], 0.0001f)
        lane.gains(1_999.0, lane.active(1_999.0), gains)
        assertEquals(1f, gains[0], 0.0001f)
        assertEquals(0f, gains[1], 0.004f)
    }

    @Test
    fun `marks follow trims and moves with one beat source in the crossfade`() {
        val first = clip("a", 0, 2_500).copy(fromMs = 500, source = ProjectMusic(
            "a", lengthMs = 2_500, beats = listOf(100, 500, 1_600, 2_100, 2_500),
        ))
        val second = clip("b", 1_000, 2_100).copy(source = ProjectMusic(
            "b", lengthMs = 2_100, beats = listOf(200, 800, 1_900),
        ))
        assertEquals(listOf(0L, 1_100L, 1_800L, 2_900L), AudioLane(listOf(first, second)).marks { it.beats })
    }

    @Test
    fun `only intersections longer than five seconds mix in parallel by default`() {
        val left = clip("a", 0, 8_000)
        val exactly = clip("b", 3_000, 8_000)
        assertTrue(AudioLane(listOf(left, exactly)).intersections.single().crossfade)
        val longer = exactly.copy(startMs = 2_999)
        val lane = AudioLane(listOf(left, longer))
        assertFalse(lane.intersections.single().crossfade)
        val gains = FloatArray(2)
        lane.gains(5_000.0, lane.active(5_000.0), gains)
        assertEquals(1f, gains[0], 0.0001f)
        assertEquals(1f, gains[1], 0.0001f)
    }

    @Test
    fun `explicit pair setting survives saving and swapping clip order`() {
        val left = clip("a", 0, 8_000).copy(crossfades = mapOf("b" to true))
        val right = clip("b", 3_000, 8_000)
        val saved = checkNotNull(ProjectAudioClip.from(left.toJson()))
        val lane = AudioLane(listOf(saved.copy(startMs = 4_000), right))
        assertTrue(lane.intersections.single().crossfade)
        val disabled = saved.copy(crossfades = mapOf("b" to false))
        assertFalse(AudioLane(listOf(disabled, right)).intersections.single().crossfade)
    }

    @Test
    fun `short voiceover keeps music audible and does not own beat markers`() {
        val music = clip("song", 0, 8_000).let { it.copy(source = it.source.copy(beats = listOf(2_500))) }
        val voice = clip("voice", 2_000, 2_000).copy(voiceover = true)
        val lane = AudioLane(listOf(music, voice))
        assertFalse(lane.intersections.single().crossfade)
        val gains = FloatArray(2)
        lane.gains(2_500.0, lane.active(2_500.0), gains)
        assertEquals(1f, gains[0], 0.0001f)
        assertEquals(1f, gains[1], 0.0001f)
        assertEquals(listOf(2_500L), lane.marks { it.beats })
    }

    private fun clip(id: String, start: Long, duration: Long) =
        ProjectAudioClip(id, ProjectMusic(id, lengthMs = duration), startMs = start)
}
