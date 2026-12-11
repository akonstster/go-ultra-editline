package app.goultra.transfer.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TempoAnchorTest {
    @Test
    fun anchorEditsUseSourceTimeAndRemovingThemRestoresTheAnalysis() {
        val source = ProjectMusic("test", beats = (0L until 15_000L step 500).toList(), lengthMs = 15_000)
        val marked = source.withTempoAnchors(listOf(TempoAnchor(103), TempoAnchor(4_001, 150.0), TempoAnchor(8_007, 120.0)))
        assertTrue(listOf(103L, 603L, 4_001L, 4_401L, 8_007L, 8_507L).all { it in marked.beats })
        val restored = ProjectMusic.from(marked.toJson())!!
        assertEquals(marked, restored)
        assertEquals(source, restored.withTempoAnchors(emptyList()))
    }

    @Test
    fun aTempoChangeKeepsEarlierBeatsAndCanBeMovedByOneMillisecond() {
        val base = (0L until 10_000L step 500).toList()
        val beats = anchoredBeats(base, 10_000, listOf(TempoAnchor(5_001, 150.0)))
        assertEquals(base.take(10), beats.take(10))
        assertEquals(listOf(5_001L, 5_401L, 5_801L), beats.drop(10).take(3))
    }
}
