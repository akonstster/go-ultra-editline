package app.goultra.transfer.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ProjectBrandingTest {
    @Test
    fun `ending follows the audio tail and never returns after deletion`() {
        val audio = ProjectAudioClip("bed", ProjectMusic("track", lengthMs = 5_000))
        val content = ProjectClip("clip.mp4", 0, 3_000)
        val base = Project("project", "Project", clips = listOf(content), audioClips = listOf(audio), exportWatermark = false)
        val branded = ProjectBranding.addEnding(base)
        assertEquals(listOf(3_000L, 2_000L, 1_500L), branded.clips.map { it.durationMs })
        assertEquals(branded, ProjectBranding.addEnding(branded))
        assertFalse(ProjectExport.canCopy(branded.clips))
        val deleted = ProjectBranding.arrange(branded.copy(clips = branded.clips.dropLast(1)))
        val reopened = checkNotNull(Project.decode(Project.encode(deleted)))
        assertEquals(listOf(content), ProjectBranding.addEnding(reopened).clips)
        assertFalse(reopened.exportWatermark)
    }

    @Test
    fun `automatic montage keeps the ending outside its source material and undo range`() {
        val content = ProjectClip("clip.mp4", 0, 3_000)
        val branded = ProjectBranding.addEnding(Project("project", "Project", clips = listOf(content)))
        val rebuilt = branded.autoMontaged(listOf(content.copy(toMs = 1_000, auto = true)))
        assertEquals(ProjectBranding.ENDING, rebuilt.clips.last().file)
        assertEquals(listOf(content), rebuilt.montageBase())
        assertEquals(branded.clips, rebuilt.undoAutoMontage().clips)
    }
    @Test
    fun `a custom ending replaces the automatic one without removing earlier uses of the same file`() {
        val clip = ProjectClip("own.mp4", 0, 3000)
        val original = ProjectBranding.addEnding(Project("project", "Project", clips = listOf(clip)))
        val custom = ProjectBranding.setEnding(original, clip.copy(customEnding = true))
        val roundTrip = checkNotNull(Project.decode(Project.encode(custom)))
        assertEquals(listOf(clip, clip.copy(customEnding = true)), roundTrip.clips)
        assertEquals(listOf(clip), roundTrip.montageBase())
    }
}
