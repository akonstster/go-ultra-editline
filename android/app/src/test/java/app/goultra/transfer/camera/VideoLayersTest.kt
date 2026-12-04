package app.goultra.transfer.camera

import app.goultra.transfer.ui.layerViewport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoLayersTest {
    @Test
    fun `feather keeps the mask viewport and the same part of the source`() {
        val full = VideoZone(0f, 0f, 1f, 1f)
        val mask = VideoLayers(mask = VideoMask.CIRCLE, width = 0.4f, height = 0.5f)
        assertEquals(layerViewport(mask.copy(feather = 0f), full, 16f / 9),
            layerViewport(mask.copy(feather = 0.2f), full, 16f / 9))
    }

    @Test
    fun `manual framing can zoom and pan a fitted image without moving the viewport`() {
        val fit = ClipFraming(FrameFit.FIT)
        val changed = fit.transform(1f, 1f, 0.25f, -0.25f, 0.10f, 0f, 2f)
        val result = changed.placement(1f, 1f, FrameFit.FILL)
        assertEquals(2f, result.width, 0.001f)
        assertEquals(2f, result.height, 0.001f)
        assertEquals(-0.15f, result.x, 0.001f)
        assertEquals(0.25f, result.y, 0.001f)
        assertEquals(changed, ClipFraming.decode(changed.toJson()))
    }

    @Test
    fun `zone fills each axis and can slide back immediately after reaching an edge`() {
        val old = ClipFraming(FrameFit.FIT, x = 1f, y = 1f, zoom = 0.4f, manual = true)
        val initial = old.placement(2f, 1f, FrameFit.FIT, cover = true)
        assertEquals(2f, initial.width, 0.001f)
        assertEquals(1f, initial.height, 0.001f)
        assertEquals(0f, initial.y, 0.001f)
        val zoomed = old.transform(2f, 1f, 0f, 0f, 4f, 3f, 2f, cover = true)
        val edge = zoomed.placement(2f, 1f, FrameFit.FILL, cover = true)
        assertEquals(edge.roomX, edge.x, 0.001f)
        assertEquals(edge.roomY, edge.y, 0.001f)
        val moved = zoomed.transform(2f, 1f, 0f, 0f, -0.02f, -0.08f, 1f, cover = true)
        val inside = moved.placement(2f, 1f, FrameFit.FILL, cover = true)
        assertEquals(edge.x - 0.02f, inside.x, 0.001f)
        assertEquals(edge.y - 0.08f, inside.y, 0.001f)
        val snapped = moved.snapToEdges(2f, 1f, 0.03f, 0.03f).placement(2f, 1f, FrameFit.FILL, cover = true)
        assertEquals(edge.x, snapped.x, 0.001f)
        assertEquals(inside.y, snapped.y, 0.001f)
    }

    @Test
    fun `aligned zone appears and plays only inside its source range`() {
        val source = VideoLayer("extra.mp4", muted = false, sourceEndMs = 1_000).alignBy(900, 3_000)
        assertEquals(900L until 1_900L, source.rangeWithin(3_000))
        val layout = VideoLayers(VideoLayout.COLUMNS, listOf(source))
        val project = Project("edit", "Split", clips = listOf(ProjectClip("main.mp4", 100, 3_100, videoLayers = layout)))
        assertEquals(project, Project.decode(Project.encode(project)))
        val rendered = project.renderedClips()
        assertEquals(listOf(900L, 1_000L, 1_100L), rendered.map { it.durationMs })
        assertEquals(listOf(100L, 1_000L, 2_000L), rendered.map { it.fromMs })
        assertEquals(listOf(LayoutAudioSpan(1, source.file, 900, 0, 1_000, 1.0)), layoutAudioSpans(rendered))
        assertEquals(600L, source.alignBy(-1_500, 3_000).fromMs)
    }

    @Test
    fun `all fifteen movable layouts partition the output frame`() {
        assertEquals(15, VideoLayout.entries.size)
        assertEquals(10, VideoMask.entries.size)
        for (layout in VideoLayout.entries) {
            for ((x, y) in listOf(0.15f to 0.85f, 0.5f to 0.5f, 0.85f to 0.15f)) {
                val zones = layout.zones(x, y)
                assertEquals(layout.slots, zones.size)
                for (i in 0..18) for (j in 0..18) {
                    val p = VideoPoint((i + 0.17f) / 19, (j + 0.42f) / 19)
                    assertEquals("$layout at $p", 1, zones.count { zone ->
                        p.x in zone.left..<zone.right && p.y in zone.top..<zone.bottom &&
                            zone.planes.all { it.distance(p) <= 0f }
                    })
                }
            }
        }
    }

    @Test
    fun `composition survives project save and requires precise export`() {
        val layers = VideoLayers(VideoLayout.DIAGONAL_GRID, listOf(VideoLayer("one.mp4", 400), null,
            VideoLayer("angle.mp4", camera = 3)), x = 0.6f, y = 0.4f, blend = VideoBlend.MULTIPLY,
            baseFraming = ClipFraming(FrameFit.FILL, 0.1f, 0.2f))
        val clip = ProjectClip("main.mp4", 100, 1_100, videoLayers = layers)
        val project = Project("edit", "Split", clips = listOf(clip))
        assertEquals(project, Project.decode(Project.encode(project)))
        assertFalse(ProjectExport.canCopy(project.clips))
        assertTrue(ProjectExport.canCopy(listOf(clip.copy(videoLayers = null))))
    }

    @Test
    fun `layout stores independent zone audio without changing the picture cache key`() {
        val original = VideoLayers(VideoLayout.COLUMNS, listOf(VideoLayer("angle.mp4")))
        val mixed = original.copy(baseMuted = true, baseVolume = 0.6,
            extra = listOf(VideoLayer("angle.mp4", muted = false, volume = 0.25)))
        assertEquals(mixed, VideoLayers.from(mixed.toJson()))
        assertEquals(original.pictureOnly(), mixed.pictureOnly())
        val clip = ProjectClip("main.mp4", 0, 1_000, videoLayers = mixed)
        assertEquals(0.0, clip.sourceSoundGain, 0.0)
        assertEquals(0.6, clip.copy(videoLayers = mixed.copy(baseMuted = false)).sourceSoundGain, 0.0)
    }

    @Test
    fun `zone audio stays continuous across cuts and can add original multicam sound`() {
        val layout = VideoLayers(VideoLayout.COLUMNS, listOf(VideoLayer("other.mp4", 400, muted = false, volume = 0.5)),
            baseMuted = false, baseVolume = 0.25)
        val a = ProjectClip("main.mp4", 100, 1_100, muteSource = true, videoLayers = layout)
        val b = ProjectClip("second.mp4", 600, 1_100, muteSource = true, videoLayers = layout.shifted(1_000))
        assertEquals(0.0, a.sourceSoundGain, 0.0)
        assertEquals(listOf(
            LayoutAudioSpan(0, "main.mp4", 0, 100, 1_000, 0.25),
            LayoutAudioSpan(1, "other.mp4", 0, 400, 1_500, 0.5),
            LayoutAudioSpan(0, "second.mp4", 1_000, 600, 500, 0.25),
        ), layoutAudioSpans(listOf(a, b)))
    }

    @Test
    fun `camera layers switch source at confirmed take boundaries`() {
        val montage = Multicam("main.mp4", 3_000, listOf(
            MulticamTake("angle-a.mp4", 2, 1_000, startMs = 0, sourceFromMs = 100),
            MulticamTake("angle-b.mp4", 2, 1_000, startMs = 2_000, sourceFromMs = 200),
        ))
        val overlay = VideoLayers(VideoLayout.GRID, listOf(VideoLayer("angle-a.mp4", camera = 2), VideoLayer("b-roll.mp4", 60)))
        assertEquals(600L, overlay.forMulticam(montage, 0, 500).extra[0]?.fromMs)
        assertEquals(null, overlay.forMulticam(montage, 0, 1_300).extra[0])
        val later = overlay.forMulticam(montage, 100, 2_000).extra
        assertEquals("angle-b.mp4", later[0]?.file)
        assertEquals(300L, later[0]?.fromMs)
        assertEquals(2_060L, later[1]?.fromMs)
    }

    @Test
    fun `overlays cut across base clips and extend onto the project background`() {
        fun overlay(id: String, start: Long, length: Long) = ProjectVideoOverlay(id, start, length, length,
            VideoLayers(extra = listOf(VideoLayer("$id.mp4"))))
        val first = overlay("a", 800, 1_500)
        val second = overlay("b", 1_200, 300)
        val project = Project("edit", "Layers", clips = listOf(
            ProjectClip("one.mp4", 100, 1_100),
            ProjectClip("two.mp4", 500, 1_500),
        ), videoOverlays = listOf(first, second))
        assertEquals(project, Project.decode(Project.encode(project)))
        val rendered = project.renderedClips()
        assertEquals(listOf(800L, 200L, 200L, 300L, 500L, 300L), rendered.map { it.durationMs })
        assertEquals(500L, rendered[2].fromMs)
        assertEquals(listOf("a.mp4", "b.mp4"), rendered[3].overlayStack.map { it.visibleLayers().single().file })
        assertEquals(listOf(400L, 0L), rendered[3].overlayStack.map { it.visibleLayers().single().fromMs })
        assertEquals(Multicam.GAP_FILE, rendered.last().file)
        assertEquals(1_200L, rendered.last().overlayStack.single().visibleLayers().single().fromMs)
    }

    @Test
    fun `trim handles clamp to the original video and keep the other edge fixed`() {
        val original = ProjectVideoOverlay("a", 100, 500, 900, VideoLayers(extra = listOf(VideoLayer("a.mp4", 300))))
        val left = original.trimStart(-1_000)
        assertEquals(0L, left.startMs)
        assertEquals(200L, left.source.fromMs)
        assertEquals(original.endMs, left.endMs)
        assertEquals(900L, left.trimEnd(5_000).toMs)
        val right = original.trimEnd(-1_000)
        assertEquals(100L, right.durationMs)
        assertEquals(original.startMs, right.startMs)
    }

    @Test
    fun `updating a shot layout retains the surrounding settings and source offset`() {
        val wide = VideoLayers(VideoLayout.COLUMNS, listOf(VideoLayer("layer.mp4", 100)))
        val range = listOf(VideoLayoutSection(1_000, 4_000, wide))
        val updated = range.replaceSection(2_000, 3_000, VideoLayers(VideoLayout.DIAGONAL_UP))
        assertEquals(listOf(1_000L, 2_000L, 3_000L), updated.map { it.fromMs })
        assertEquals(VideoLayout.DIAGONAL_UP, updated[1].layers.layout)
        assertEquals(2_100L, updated[2].layers.extra.single()!!.fromMs)
        assertEquals(updated[2], VideoLayoutSection.from(updated[2].toJson()))
    }

    @Test
    fun `full-frame multicam follows the card crop even with saved layout settings`() {
        val group = MulticamGroup("concert", "Concert", Multicam("ref", 3_000,
            listOf(MulticamTake("angle.mp4", 1, 3_000, startMs = 0L))))
        val audio = ProjectAudioClip(group.masterId, ProjectMusic("ref", lengthMs = 3_000))
        val crop = ClipFraming(FrameFit.FILL, 0.6f, -0.5f)
        val full = VideoLayers(VideoLayout.FULL, baseFraming = ClipFraming(FrameFit.FIT))
        val card = ProjectClip(group.file, 0, 3_000, framing = crop, videoLayers = full)
        val project = Project("edit", "Concert", clips = listOf(card), multicamGroups = listOf(group), audioClips = listOf(audio))
        val restored = checkNotNull(Project.decode(Project.encode(project)))
        assertEquals(crop, restored.renderedClips().single().framing)
        assertFalse(restored.renderedClips().single().hasCompositing)

        val split = VideoLayers(VideoLayout.COLUMNS, listOf(VideoLayer("other.mp4")))
        val ranged = project.copy(clips = listOf(card.copy(videoLayers = split,
            videoLayoutSections = listOf(VideoLayoutSection(1_000, 2_000, full)))))
        val played = ranged.renderedClips()
        assertEquals(listOf(1_000L, 1_000L, 1_000L), played.map { it.durationMs })
        assertEquals(listOf(VideoLayout.COLUMNS, null, VideoLayout.COLUMNS), played.map { it.videoLayers?.layout })
        assertEquals(crop, played[1].framing)
        assertFalse(played[1].hasCompositing)
    }
}
