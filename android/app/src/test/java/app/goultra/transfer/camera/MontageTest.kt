package app.goultra.transfer.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The editorial arithmetic of the auto montage: four long takes become a musical cut, a source is never used twice,
 * a moving tempo keeps its actual beats, and a rerun with the same seed is the same film. No decoder, no phone.
 */
class MontageTest {
    @Test
    fun `fixed length cuts at offset drops only with musical timing`() {
        val track = Montage.Track(beats = listOf(3_900L, 7_000L), offsetMs = 1_000L,
            drops = listOf(5_600L), activeDropMs = 8_400L)
        val options = Montage.Custom(shotMs = 3_000L)
        fun starts(custom: Montage.Custom) = Montage.slots(Scenario.CUSTOM, Dynamics.EVEN, track, 10_000L,
            custom = custom).map { it.startMs }
        assertTrue(listOf(4_600L, 7_400L).all { it in starts(options) })
        assertEquals(listOf(0L, 3_000L, 6_000L, 9_000L), starts(options.copy(snapToBeat = false)))
    }

    private fun src(
        file: String,
        from: Long = 0L,
        to: Long = 120_000L,
        energy: Double? = null,
        role: ProjectClip.Role = ProjectClip.Role.TAKE,
    ) = Montage.Source(ProjectClip(file, from, to, energy = energy, role = role))

    private fun grid(period: Long = 500L, length: Long = 60_000L): List<Long> =
        (0..length step period).map { it }

    private fun four() = listOf(
        src("a.mp4"), src("b.mp4"), src("c.mp4"), src("d.mp4"),
    )

    /** Where each output piece begins and ends on the project's own timeline. */
    private fun boundaries(clips: List<ProjectClip>): List<Long> =
        clips.runningFold(0L) { at, clip -> at + clip.durationMs }.drop(1)

    private fun median(values: List<Long>): Long {
        if (values.isEmpty()) return 0L
        return values.sorted()[values.size / 2]
    }

    private fun threeMinutes(dynamics: Dynamics, drops: List<Long> = emptyList()): Montage.Result =
        Montage.montage(
            Scenario.MUSIC,
            dynamics,
            four(),
            Montage.Track(
                beats = grid(period = 480L, length = 180_000L),
                lengthMs = 180_000L,
                activeDropMs = drops.firstOrNull(),
                drops = drops,
                energy = List(180) { 0.55f },
            ),
            seed = 42L,
        )

    @Test
    fun `four long takes are cut into a whole track`() {
        val result = Montage.montage(
            Scenario.TRAVEL, Dynamics.EVEN, four(),
            Montage.Track(beats = grid(), lengthMs = 60_000L),
        )
        assertEquals(60_000L, result.usedMs)
        assertEquals(60_000L, result.targetMs)
        assertFalse(result.exhausted)
        // Not one card per file: the music asked for many pieces, and each file's material is behind several of them.
        assertTrue("only ${result.clips.size} pieces", result.clips.size >= 10)
        assertEquals(setOf("a.mp4", "b.mp4", "c.mp4", "d.mp4"), result.clips.map { it.file }.toSet())
        assertTrue(result.clips.all { it.auto && it.atMs == null })
        // Every file is read forward, once: no range of it is used twice.
        for ((file, pieces) in result.clips.groupBy { it.file }) {
            val ranges = pieces.sortedBy { it.fromMs }
            assertTrue(file, ranges.all { it.fromMs >= 0L && it.toMs <= 120_000L && it.toMs > it.fromMs })
            assertTrue(file, ranges.zipWithNext().all { (a, b) -> a.toMs <= b.fromMs })
        }
    }

    @Test
    fun `a seed is the same cut and another seed is another one`() {
        val track = Montage.Track(beats = grid(), lengthMs = 60_000L)
        fun cut(seed: Long) = Montage.montage(Scenario.TRAVEL, Dynamics.SHUFFLE, four(), track, seed)
        assertEquals(cut(7L), cut(7L))
        assertNotEquals(cut(7L).clips, cut(8L).clips)
    }

    @Test
    fun `without a grid the fallback still cuts evenly`() {
        val result = Montage.montage(
            Scenario.VLOG, Dynamics.EVEN, four(),
            Montage.Track(beats = emptyList(), lengthMs = 60_000L, fallbackBeatMs = 500L),
        )
        assertEquals(60_000L, result.usedMs)
        assertTrue(result.clips.size > 1)
        // VLOG holds longer, and the pieces still cover the whole track without gaps; the pattern may vary them.
        assertTrue(result.clips.all { it.durationMs >= Montage.MIN_PIECE_MS })
        assertTrue(result.clips.map { it.durationMs }.distinct().size >= 2)
        assertEquals(60_000L, boundaries(result.clips).last())
    }

    @Test
    fun `the offset is the project's zero and the drop is a cut`() {
        val track = Montage.Track(
            beats = grid(length = 120_000L),
            lengthMs = 63_000L,
            offsetMs = 3_000L,
            activeDropMs = 33_000L,
            fallbackBeatMs = 500L,
        )
        val result = Montage.montage(Scenario.MUSIC, Dynamics.DYNAMIC, four(), track)
        assertEquals(60_000L, result.usedMs)
        val cuts = boundaries(result.clips)
        assertTrue("drop is not a cut: $cuts", 30_000L in cuts)
    }

    @Test
    fun `a moving tempo cuts on its actual beats`() {
        // The beats drift: the first four last 2.6 s, not the 4 × 500 ms a fixed BPM would give.
        val beats = listOf(0L, 500L, 1_300L, 1_800L, 2_600L, 3_100L, 4_100L, 4_600L, 5_400L, 6_000L)
        val result = Montage.montage(
            Scenario.TRAVEL, Dynamics.EVEN, four(),
            Montage.Track(beats = beats, lengthMs = 6_000L, fallbackBeatMs = 500L),
        )
        // The first plan is a whole number of real beats, not a fixed number of 500 ms steps.
        assertTrue("first piece ${result.clips.first().durationMs}", result.clips.first().durationMs in beats.drop(1))
        assertTrue(boundaries(result.clips).dropLast(1).all { it in beats })
    }

    @Test
    fun `a photo fills its slot and is not a missing video range`() {
        val photo = src("IMG_0001.jpg", 0L, 3_000L, role = ProjectClip.Role.STILL)
        val result = Montage.montage(
            Scenario.SLIDESHOW, Dynamics.EVEN, listOf(photo),
            Montage.Track(beats = grid(length = 2_000L), lengthMs = 2_000L),
        )
        assertEquals(2_000L, result.usedMs)
        assertEquals(ProjectClip.Role.STILL, result.clips.single().role)
        assertEquals(2_000L, result.clips.single().durationMs)
    }

    @Test
    fun `too little material stops at its end and says so`() {
        val pool = listOf(src("a.mp4", 0, 1_000), src("b.mp4", 0, 1_000))
        val result = Montage.montage(
            Scenario.MUSIC, Dynamics.RHYTHMIC, pool,
            Montage.Track(beats = grid(), lengthMs = 60_000L),
        )
        assertEquals(60_000L, result.targetMs)
        assertEquals(2_000L, result.usedMs)
        assertTrue(result.exhausted)
        assertEquals(2_000L, result.clips.sumOf { it.durationMs })
        assertTrue(result.clips.all { it.durationMs > 0L })
    }

    @Test
    fun `short cutaways survive into the second half when one take is much longer`() {
        val pool = listOf(src("main.mp4", 0, 80_000), src("a.mp4", 0, 16_000), src("b.mp4", 0, 16_000))
        for (mode in Dynamics.entries) {
            val result = Montage.montage(
                Scenario.TRAVEL, mode, pool, Montage.Track(beats = grid(length = 311_000), lengthMs = 311_000), 42,
            )
            val lastCutaway = result.clips.indexOfLast { it.file != "main.mp4" }
            assertTrue(mode.name, lastCutaway >= 0)
            val start = result.clips.take(lastCutaway).sumOf { it.durationMs }
            assertTrue("$mode: last cutaway at $start", start > result.usedMs / 2)
            assertTrue(mode.name, result.clips.last().durationMs < 30_000)
            assertEquals(311_000L, result.targetMs)
            assertTrue(result.exhausted)
        }
    }

    @Test
    fun `a grid ending early leaves measured montage slots through the outro`() {
        val track = Montage.Track(beats = grid(length = 12_000), lengthMs = 60_000)
        val slots = Montage.slots(Scenario.MUSIC, Dynamics.EVEN, track, track.lengthMs)
        assertEquals(60_000L, slots.last().endMs)
        assertTrue(slots.all { it.durationMs <= Montage.MAX_PIECE_MS })
        assertTrue(slots.count { it.startMs >= 12_000 } >= 4)
    }

    @Test
    fun `a tail too small for a card is not a flash`() {
        val result = Montage.montage(
            Scenario.TRAVEL, Dynamics.EVEN, listOf(src("a.mp4", 0, 500)),
            Montage.Track(beats = grid(), lengthMs = 2_000L),
        )
        assertEquals(500L, result.usedMs)
        assertEquals(500L, result.clips.single().durationMs)
        assertTrue(result.exhausted)
    }

    @Test
    fun `an exact source fills the track and leaves nothing exhausted`() {
        val result = Montage.montage(
            Scenario.TRAVEL, Dynamics.EVEN, listOf(src("a.mp4", 0, 2_000)),
            Montage.Track(beats = grid(length = 2_000L), lengthMs = 2_000L),
        )
        assertFalse(result.exhausted)
        assertEquals(2_000L, result.clips.single().durationMs)
    }

    @Test
    fun `the source's own start is honoured and its energy carried`() {
        val pool = listOf(src("a.mp4", from = 5_000L, to = 9_000L, energy = 0.73))
        val result = Montage.montage(
            Scenario.MUSIC, Dynamics.EVEN, pool,
            Montage.Track(beats = grid(length = 4_000L), lengthMs = 4_000L),
        )
        val pieces = result.clips.sortedBy { it.fromMs }
        assertEquals(5_000L, pieces.first().fromMs)
        assertEquals(9_000L, pieces.last().toMs)
        assertTrue(pieces.all { it.energy == 0.73 })
    }

    @Test
    fun `an energy-led scene opens on a moving source and turns to the other after it`() {
        val pool = listOf(
            src("quiet.mp4", energy = 0.05),
            src("busy.mp4", energy = 0.95),
        )
        val result = Montage.montage(
            Scenario.MUSIC, Dynamics.EVEN, pool,
            Montage.Track(
                beats = grid(length = 12_000L),
                lengthMs = 12_000L,
                energy = List(12) { 0.9f },
            ),
        )
        assertEquals("busy.mp4", result.clips.first().file)
        // The busy source is not used over and over: one of the following pieces is the other take's turn.
        assertTrue(result.clips.drop(1).any { it.file == "quiet.mp4" })
    }

    @Test
    fun `the loudness curve follows the wave and survives silence and bad values`() {
        val quiet = FloatArray(20) { 0.1f }
        val loud = FloatArray(20) { 0.8f }
        val curve = Montage.intensities(quiet + loud, bucketMs = 1_000L, stepMs = 1_000L)
        assertEquals(40, curve.size)
        assertTrue(curve[0] < 0.2f)
        assertTrue(curve.last() > 0.95f)
        // Silence is zero and not NaN; a broken sample must not poison the whole curve.
        val broken = Montage.intensities(floatArrayOf(0f, 0f, Float.NaN), 25L, 1_000L)
        assertTrue(broken.all { !it.isNaN() && it in 0f..1f })
    }

    @Test
    fun `an empty pool makes nothing`() {
        val result = Montage.montage(
            Scenario.CUSTOM, Dynamics.EVEN, emptyList(),
            Montage.Track(beats = grid(), lengthMs = 60_000L),
        )
        assertTrue(result.clips.isEmpty())
        assertEquals(0L, result.usedMs)
    }

    @Test
    fun `slots cover the track exactly once`() {
        val slots = Montage.slots(
            Scenario.TRAVEL, Dynamics.EVEN,
            Montage.Track(beats = grid(), lengthMs = 60_000L), 60_000L,
        )
        assertEquals(0L, slots.first().startMs)
        assertEquals(60_000L, slots.last().endMs)
        assertTrue(slots.zipWithNext().all { (a, b) -> a.endMs == b.startMs })
        assertTrue(slots.all { it.durationMs > 0L })
    }

    @Test
    fun `a three minute rhythmic cut is varied and keeps breathing room`() {
        val result = threeMinutes(Dynamics.RHYTHMIC)
        assertEquals(180_000L, result.usedMs)
        assertTrue("only ${result.clips.size} pieces", result.clips.size in 20..120)
        val lengths = result.clips.map { it.durationMs }
        assertTrue("lengths: ${lengths.distinct()}", lengths.distinct().size >= 4)
        assertTrue("median ${median(lengths)}", median(lengths) >= 1_500L)
        var shortRun = 0
        for (ms in lengths) {
            shortRun = if (ms < 1_000L) shortRun + 1 else 0
            assertTrue("four short plans in a row at $ms: $lengths", shortRun <= Montage.MAX_SHORT_RUN)
        }
    }

    @Test
    fun `mood is calmer than rhythmic and even is not one fixed length`() {
        val rhythmic = threeMinutes(Dynamics.RHYTHMIC)
        val mood = threeMinutes(Dynamics.MOOD)
        val even = threeMinutes(Dynamics.EVEN)
        assertTrue(median(mood.clips.map { it.durationMs }) > median(rhythmic.clips.map { it.durationMs }))
        assertTrue(even.clips.map { it.durationMs }.distinct().size >= 2)
    }

    @Test
    fun `every drop is a boundary and the plan after it breathes`() {
        val drops = listOf(45_000L, 90_000L, 135_000L)
        val result = threeMinutes(Dynamics.DYNAMIC, drops)
        val cuts = boundaries(result.clips)
        assertTrue("drops missing from $cuts", cuts.containsAll(drops))
        for (drop in drops) {
            val at = cuts.indexOf(drop)
            val after = result.clips.getOrNull(at + 1) ?: result.clips.getOrNull(at)
            assertTrue("after drop $drop: ${after?.durationMs}", (after?.durationMs ?: 0L) >= 3_000L)
        }
    }

    @Test
    fun `the main drop wins either side of a pair closer than the minimum shot`() {
        val drops = listOf(3850L, 4080L)
        for (main in drops) {
            val track = Montage.Track(beats = grid(length = 12_000), lengthMs = 12_000, activeDropMs = main, drops = drops)
            val ends = Montage.slots(Scenario.MUSIC, Dynamics.EVEN, track, track.lengthMs).map { it.endMs }
            assertTrue(ends.toString(), main in ends)
            assertTrue(ends.toString(), drops.single { it != main } !in ends)
        }
    }

    @Test
    fun `a short source tail is redistributed without moving the drop or the next cut`() {
        val track = Montage.Track(
            beats = grid(length = 10_000), lengthMs = 10_000, activeDropMs = 4000, drops = listOf(8000),
        )
        val pool = listOf("a.mp4", "b.mp4", "c.mp4", "d.mp4").map { src(it, 0, 3800) }
        val result = Montage.montage(Scenario.TRAVEL, Dynamics.EVEN, pool, track)
        assertEquals(10_000L, result.usedMs)
        assertTrue(boundaries(result.clips).toString(), boundaries(result.clips).containsAll(listOf(4000L, 8000L)))
        assertTrue(result.clips.all { it.durationMs >= Montage.MIN_PIECE_MS })
    }

    @Test
    fun `an available cutaway makes the drop visible while a lone take stays continuous`() {
        val track = Montage.Track(beats = grid(length = 9000), lengthMs = 9000, activeDropMs = 3000)
        val main = src("main.mp4", 0, 90_000, energy = 0.95)
        val cutaway = src("cutaway.mp4", 0, 6000, energy = 0.05)
        val sources = Montage.montage(Scenario.MUSIC, Dynamics.EVEN, listOf(main, cutaway), track)
        assertEquals("main.mp4", sources.clips.first().file)
        assertEquals(3000L, sources.clips.first().durationMs)
        assertEquals("cutaway.mp4", sources.clips[1].file)
        val lone = Montage.montage(Scenario.MUSIC, Dynamics.EVEN, listOf(main), track)
        assertEquals(listOf(9000L), lone.clips.map { it.durationMs })
    }

    @Test
    fun `one uninterrupted file without music is not a montage`() {
        val result = Montage.montage(
            Scenario.TRAVEL, Dynamics.EVEN, listOf(src("a.mp4", 0L, 10_000L)),
            Montage.Track(beats = emptyList(), lengthMs = 0L, fallbackBeatMs = 500L),
        )
        assertEquals(10_000L, result.usedMs)
        assertEquals(1, result.clips.size)
        assertTrue(result.unchanged)
    }

    @Test
    fun `adjacent ranges of one video keep their different framing after auto montage`() {
        val opening = ClipFraming(FrameFit.FILL, y = -0.75f)
        val ending = ClipFraming(FrameFit.FIT)
        val first = ProjectClip("a.mp4", 0L, 3_000L, framing = opening)
        val second = ProjectClip("a.mp4", 3_000L, 6_000L, framing = ending)
        val sources = listOf(Montage.Source(first), Montage.Source(second))
        val result = (0L..15L).asSequence().map { seed ->
            Montage.montage(Scenario.CUSTOM, Dynamics.EVEN, sources, Montage.Track(), seed,
                custom = Montage.Custom(shotMs = 3_000L, snapToBeat = false))
        }.first { it.clips.first().fromMs == first.fromMs }
        assertEquals(listOf(0L, 3_000L), result.clips.map { it.fromMs })
        assertEquals(listOf(opening, ending), result.clips.map { it.framing })
        assertTrue(result.unchanged)
    }

    @Test
    fun `a cut to the same music length is unchanged and a shorter one is a real cut`() {
        val same = Montage.montage(
            Scenario.TRAVEL, Dynamics.EVEN, listOf(src("a.mp4", 0L, 10_000L)),
            Montage.Track(beats = grid(length = 10_000L), lengthMs = 10_000L),
        )
        assertTrue(same.unchanged)
        val shorter = Montage.montage(
            Scenario.TRAVEL, Dynamics.EVEN, listOf(src("a.mp4", 0L, 10_000L)),
            Montage.Track(beats = grid(length = 6_000L), lengthMs = 6_000L),
        )
        assertFalse(shorter.unchanged)
        assertEquals(6_000L, shorter.usedMs)
    }
}
