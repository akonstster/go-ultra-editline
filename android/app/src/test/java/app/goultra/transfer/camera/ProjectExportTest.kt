package app.goultra.transfer.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectExportTest {
    @Test
    fun `work range slices the video and layer at source time and persists separately`() {
        val style = VideoLayers(extra = listOf(VideoLayer("overlay.mp4", 125)),
            entrance = VideoTransition(VideoTransitionMode.FADE, 700)).withMotion(1_500)
        val a = ProjectClip("a.mp4", 1_000, 2_500, overlayStack = listOf(style))
        val b = ProjectClip("b.mp4", 300, 1_300)
        val p = Project("p", "Work", clips = listOf(a, b), workInMs = 500, workOutMs = 1_800)
        val restored = checkNotNull(Project.decode(Project.encode(p)))
        val clips = ProjectExport.inRange(listOf(a, b), restored.workRange(2_500))
        assertEquals(listOf(1_500L, 300L), clips.map { it.fromMs })
        assertEquals(listOf(1_000L, 300L), clips.map { it.durationMs })
        assertEquals(625L, clips.first().overlayStack.single().extra.single()?.fromMs)
        assertEquals(500L, clips.first().overlayStack.single().motionOffsetMs)
    }

    @Test
    fun `export can omit both kinds of subtitles while retaining titles`() {
        val title = ProjectTextCue("title", "Opening", 0L, 500L, kind = TextCueKind.TITLE)
        val manual = ProjectTextCue("manual", "Manually entered", 1_000L, 2_000L)
        val automatic = ProjectTextCue("automatic", "Recognized", 2_000L, 3_000L, generated = true)
        val project = Project("p", "Video", textCues = listOf(title, manual, automatic))
        assertEquals(listOf(title, manual, automatic), ProjectExport.withSubtitles(project, true).textCues)
        assertEquals(listOf(title), ProjectExport.withSubtitles(project, false).positionedText().map { it.cue })
        assertEquals(3, project.textCues.size)
    }

    private fun clip(file: String, from: Long, to: Long, still: Boolean = false) =
        ProjectClip(file, from, to, role = if (still) ProjectClip.Role.STILL else ProjectClip.Role.TAKE)

    @Test
    fun `portrait source keeps its dimensions and clip framing survives project JSON`() {
        val source = ProjectFrame(sourceWidth = 1080, sourceHeight = 1920, sourceBitrate = 16_000_000, sourceFile = "A")
        val picture = clip("A", 0, 1000)
        assertEquals(1080 to 1920, source.size())
        assertEquals(16_000_000, source.bitrate())
        assertFalse(ProjectExport.requiresFraming(source, listOf(picture)))
        assertTrue(ProjectExport.requiresFraming(source, listOf(picture.copy(file = "B"), picture)))
        val frame = source.copy(aspect = FrameAspect.SQUARE, lines = 720, quality = RenderQuality.HIGH)
        assertEquals(720 to 720, frame.size())
        assertEquals(6_220_800, frame.bitrate())
        val framed = picture.copy(framing = ClipFraming(FrameFit.FILL, y = 0.75f))
        val project = Project("p", "Video", clips = listOf(framed), frame = frame)
        assertEquals(project, Project.decode(Project.encode(project)))
        assertTrue(ProjectExport.requiresFraming(source, listOf(framed)))
    }

    @Test
    fun `fill can slide only on the axis that extends beyond the project frame`() {
        assertEquals(FramePlacement(0.5f, 1f, 0f, 0f), framePlacement(1f, 2f, FrameFit.FIT, 1f, 1f))
        assertEquals(FramePlacement(1f, 2f, 0f, 0.5f), framePlacement(1f, 2f, FrameFit.FILL, 1f, 1f))
        assertEquals(FramePlacement(2f, 1f, -0.5f, 0f), framePlacement(2f, 1f, FrameFit.FILL, -1f, -1f))
    }

    @Test
    fun `export fills the audio tail with background and supports audio only`() {
        val picture = listOf(clip("A", 200, 1_200))
        assertEquals(picture, ProjectExport.withBackgroundTail(picture, 1_000))
        val extended = ProjectExport.withBackgroundTail(picture, 2_500)
        assertEquals(picture.single(), extended.first())
        assertEquals(clip(Multicam.GAP_FILE, 0, 1_500, still = true), extended.last())
        assertEquals(2_500L, extended.sumOf { it.durationMs })
        assertFalse(ProjectExport.canCopy(extended))
        assertEquals(listOf(clip(Multicam.GAP_FILE, 0, 2_500, still = true)),
            ProjectExport.withBackgroundTail(emptyList(), 2_500))
    }

    @Test
    fun `pieces of one file in order go as one run`() {
        val runs = ProjectExport.runs(listOf(clip("A", 0, 1000), clip("A", 2000, 3000), clip("B", 0, 500)))
        assertEquals(listOf("A", "B"), runs.map { it.file })
        assertEquals(listOf(Highlight(0, 1000), Highlight(2000, 3000)), runs[0].pieces)
        // Each run knows its first card: an error names the card the user sees.
        assertEquals(listOf(0, 2), runs.map { it.first })
    }

    @Test
    fun `a piece moved before another of its file starts a new run`() {
        // The cutter only goes forward through a file: an earlier piece after a later one is read again.
        val runs = ProjectExport.runs(listOf(clip("A", 2000, 3000), clip("A", 0, 1000)))
        assertEquals(2, runs.size)
        // Overlapping counts as going back too.
        assertEquals(2, ProjectExport.runs(listOf(clip("A", 0, 3000), clip("A", 2000, 4000))).size)
        // Touching does not.
        assertEquals(1, ProjectExport.runs(listOf(clip("A", 0, 1000), clip("A", 1000, 2000))).size)
    }

    @Test
    fun `the same file further on, after another, is a run of its own`() {
        val runs = ProjectExport.runs(listOf(clip("A", 0, 1000), clip("B", 0, 1000), clip("A", 2000, 3000)))
        assertEquals(listOf("A", "B", "A"), runs.map { it.file })
    }

    @Test
    fun `a project with a photo cannot be copied as shot`() {
        assertTrue(ProjectExport.canCopy(listOf(clip("A", 0, 1000))))
        assertFalse(ProjectExport.canCopy(listOf(clip("A", 0, 1000), clip("P.jpg", 0, 3000, still = true))))
        assertFalse(ProjectExport.canCopy(emptyList()))
    }

    @Test
    fun `a project's name becomes a file name every gallery takes`() {
        assertEquals("Trip_to_the_sea", ProjectExport.fileStem("  Trip to the sea "))
        assertEquals("a_b_c", ProjectExport.fileStem("a/b:c"))
        assertEquals("Project", ProjectExport.fileStem("  ///  "))
    }

    private fun sig(mime: String = "video/hevc", w: Int = 1920, setup: String = "x", audio: String? = "audio/mp4a-latm") =
        ClipMaker.Signature(mime, w, 1080, 0, setup, audio, 48000, 2)

    @Test
    fun `files join as shot only with the same formats`() {
        assertNull(ClipMaker.mismatch(sig(), sig()))
        assertEquals(ClipMaker.Mismatch.CODEC, ClipMaker.mismatch(sig(), sig(mime = "video/avc")))
        assertEquals(ClipMaker.Mismatch.SIZE, ClipMaker.mismatch(sig(), sig(w = 3840)))
        assertEquals(ClipMaker.Mismatch.SETUP, ClipMaker.mismatch(sig(), sig(setup = "y")))
        assertEquals(ClipMaker.Mismatch.SOUND, ClipMaker.mismatch(sig(), sig(audio = null)))
    }
}
