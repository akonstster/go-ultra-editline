package app.goultra.transfer.camera

import app.goultra.transfer.ui.LiveStallAction
import app.goultra.transfer.ui.LiveVideoResync
import app.goultra.transfer.ui.LiveVideoStallGuard
import app.goultra.transfer.ui.layerViewport
import app.goultra.transfer.ui.liveBaseClips
import app.goultra.transfer.ui.maskDistance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoLayersTest {
    @Test
    fun `next shot fade uses only available incoming source frames before the cut`() {
        val style = VideoLayers(VideoLayout.COLUMNS, listOf(VideoLayer("side.mp4")),
            exit = VideoTransition(VideoTransitionMode.NEXT_SHOT, 400), splitBackground = SplitBackground.ORIGINAL)
        assertEquals(style, VideoLayers.from(style.toJson()))
        val first = ProjectClip("main.mp4", 0, 1_000, videoLayers = style)
        val next = ProjectClip("incoming.mp4", 180, 1_000)
        val project = Project("edit", "Next", clips = listOf(first, next), backgroundColour = 0xff193038.toInt())
        val clips = project.renderedClips()
        assertEquals(listOf(820L, 180L, 820L), clips.map { it.durationMs })
        val fade = clips[1].overlayStack.single()
        assertEquals("incoming.mp4", fade.visibleLayers().single().file)
        assertEquals(0L, fade.visibleLayers().single().fromMs)
        assertEquals(project.backgroundColour, fade.transitionBackground)
        assertEquals(0.5f, fade.panelMotion(90, 0).opacity, 0.001f)
        assertEquals(180L, clips.last().fromMs)
        val noHandle = project.copy(clips = listOf(first, next.copy(fromMs = 0)))
        assertTrue(noHandle.renderedClips().all { it.overlayStack.isEmpty() })
    }

    @Test
    fun `new splits use project background and old splits retain their original backdrop`() {
        val layout = VideoLayers(VideoLayout.COLUMNS)
        assertEquals(SplitBackground.PROJECT, VideoLayers.from(layout.toJson()).splitBackground)
        val old = layout.toJson().apply { remove("splitBackground") }
        assertEquals(SplitBackground.ORIGINAL, VideoLayers.from(old).splitBackground)
    }

    @Test
    fun `removing group layout drops full frame overrides but keeps local layouts`() {
        val layout = VideoLayers(VideoLayout.COLUMNS, listOf(VideoLayer("other.mp4")))
        val card = ProjectClip("main.mp4", 0, 3_000, videoLayers = layout)
            .withVideoLayers(VideoLayers(VideoLayout.FULL, extra = layout.extra), 0L until 1_000L)
            .withVideoLayers(layout, 1_000L until 2_000L)
        assertTrue(card.videoLayoutSections.first().layers.extra.isEmpty())
        val noGroupLayout = card.withVideoLayers(null, null)
        assertEquals(listOf(1_000L), noGroupLayout.videoLayoutSections.map { it.fromMs })
        val noLocalLayout = noGroupLayout.withVideoLayers(null, 1_000L until 2_000L)
        assertTrue(noLocalLayout.videoLayoutSections.isEmpty())
    }

    @Test
    fun `resetting a shot crop clears every local fragment inside the shot`() {
        val crop = SourceCrop(0.1f, 0.1f, 0.8f, 0.8f)
        val first = ShotCrop("main.mp4", 0, 900, crop)
        val last = ShotCrop("main.mp4", 1_400, 2_000, crop)
        val other = ShotCrop("other.mp4", 0, 2_000, crop)
        val shot = Multicam.Shot(500, 1_500, "main.mp4", 1)
        val reset = listOf(first, last, other).replaceShotCrop(shot, null)
        assertEquals(listOf(first.copy(untilMs = 500), last.copy(fromMs = 1_500), other), reset)
    }

    @Test
    fun `removing all group videos clears picture edits before media is added again`() {
        val take = MulticamTake("angle.mp4", 1, 3_000, startMs = 0)
        val group = MulticamGroup("concert", "Concert", Multicam("ref", 3_000, listOf(take)))
        val audio = ProjectAudioClip(group.masterId, ProjectMusic("ref", lengthMs = 3_000))
        val layout = VideoLayers(VideoLayout.COLUMNS, listOf(VideoLayer("other.mp4")))
        val crop = SourceCrop(0.1f, 0.1f, 0.8f, 0.8f)
        val card = ProjectClip(group.file, 0, 3_000, videoLayers = layout,
            videoLayoutSections = listOf(VideoLayoutSection(1_000, 2_000, layout)),
            shotCrops = listOf(ShotCrop(take.file, 1_000, 2_000, crop)))
        val original = Project("edit", "Concert", clips = listOf(card),
            multicamGroups = listOf(group), audioClips = listOf(audio))
        val empty = original.withGroup(group.copy(montage = group.montage.withMembers(emptyList())))
        val blank = empty.clips.single()
        assertEquals(null, blank.videoLayers)
        assertTrue(blank.videoLayoutSections.isEmpty())
        assertTrue(blank.shotCrops.isEmpty())
        assertEquals(audio.copy(lane = 0), empty.masterFor(group))
        val restored = empty.withGroup(group).renderedClips().single()
        assertEquals(take.file, restored.file)
        assertEquals(null, restored.videoLayers)
        assertEquals(null, restored.framing.crop)
    }

    @Test
    fun `multicam rendering subdivisions keep a single timeline plan and a real split can rejoin`() {
        val montage = Multicam("ref", 3_000, listOf(
            MulticamTake("main.mp4", 1, 3_000, startMs = 0),
            MulticamTake("other.mp4", 2, 1_000, startMs = 1_000),
        ))
        val group = MulticamGroup("concert", "Concert", montage)
        val audio = ProjectAudioClip(group.masterId, ProjectMusic("ref", lengthMs = 3_000))
        val card = ProjectClip(group.file, 0, 3_000, videoLayers = VideoLayers(
            VideoLayout.COLUMNS, listOf(VideoLayer("other.mp4", camera = 2)),
        ), shotCrops = listOf(ShotCrop("main.mp4", 0, 3_000, SourceCrop(0.1f, 0.1f, 0.8f, 0.8f))))
        val project = Project("edit", "Concert", clips = listOf(card), multicamGroups = listOf(group), audioClips = listOf(audio))
        val rendered = project.renderedClips()
        assertEquals(listOf(1_000L, 1_000L, 1_000L), rendered.map { it.durationMs })
        val items = app.goultra.transfer.ui.timelineVideoInfo(project, rendered, group)
        assertEquals(listOf(true, false, false), items.map { it.planStart })
        assertEquals(3_000L, app.goultra.transfer.ui.timelinePlanLabels(items).single().untilMs)
        val shot = montage.shots(0, 3_000).single()
        val divided = requireNotNull(montage.splitShot(shot, 1_500))
        val (left, right) = divided.shots(0, 3_000)
        assertEquals(montage, divided.joinShots(left, right, 0, 3_000))
    }

    @Test
    fun `first zone has an independent source and reveals over the original shot`() {
        val alternate = VideoLayer("angle.mp4", delayMs = 100L, sourceEndMs = 400L)
        val style = VideoLayers(VideoLayout.COLUMNS, listOf(VideoLayer("right.mp4")),
            firstZone = alternate, entrance = VideoTransition(VideoTransitionMode.WIPE, 200L),
            splitBackground = SplitBackground.ORIGINAL)
        assertEquals(style, VideoLayers.from(style.toJson()))
        val clip = ProjectClip("original.mp4", 2_000L, 3_000L, videoLayers = style.withMotion(1_000L))
        val parts = splitAtLayerEdges(clip)
        assertEquals(listOf(100L, 400L, 500L), parts.map { it.durationMs })
        assertTrue(parts.all { it.file == clip.file })
        assertEquals(listOf(null, "angle.mp4", null), parts.map { it.videoLayers?.splitFirstZone?.file })
        assertEquals(0f, clip.videoLayers!!.panelMotion(0L, 0).opacity, 0f)
        assertEquals(1f, clip.videoLayers.copy(splitBackground = SplitBackground.PROJECT).panelMotion(0L, 0).opacity, 0f)
        assertEquals(0.5f, parts[1].videoLayers!!.panelMotion(0L, 0).opacity, 0.001f)
        assertEquals(null, app.goultra.transfer.ui.liveBaseGeometry(parts[1]).zone)
    }

    @Test
    fun `moving partitions cover the canvas from the first zone to the configured split`() {
        for (layout in VideoLayout.entries) {
            val point = VideoPoint(0.82f, 0.79f)
            fun covers(zone: VideoZone, p: VideoPoint) =
                p.x in zone.left..<zone.right && p.y in zone.top..<zone.bottom && zone.planes.all { it.distance(p) <= 0f }

            val collapsed = layout.zones(0.41f, 0.62f, 0f)
            assertTrue("$layout must start on zone 1", covers(collapsed.first(), point))
            assertEquals(1, collapsed.count { covers(it, point) })
            assertEquals(layout.zones(0.41f, 0.62f), layout.zones(0.41f, 0.62f, 1f))
            for (p in listOf(0.15f, 0.45f, 0.85f)) for (i in 0..14) for (j in 0..14) {
                val sample = VideoPoint((i + 0.21f) / 15, (j + 0.64f) / 15)
                assertEquals("$layout $p $sample", 1, layout.zones(0.41f, 0.62f, p).count { covers(it, sample) })
            }
        }
        assertEquals(0.7f, VideoLayout.COLUMNS.zones(0.4f, 0.5f, 0.5f).first().right, 0.0001f)
    }

    @Test
    fun `overlay fade stays on the overlay clock when it crosses a base cut`() {
        val style = VideoLayers(extra = listOf(VideoLayer("overlay.mp4")),
            entrance = VideoTransition(VideoTransitionMode.FADE, 400), exit = VideoTransition(VideoTransitionMode.FADE, 200))
        val overlay = ProjectVideoOverlay("a", 900, 600, 600, style)
        val clips = composeVideoOverlays(listOf(ProjectClip("one.mp4", 0, 1000), ProjectClip("two.mp4", 0, 1000)), listOf(overlay))
        assertEquals(100L, clips[2].overlayStack.single().motionOffsetMs)
        assertEquals(0.5f, clips[2].overlayStack.single().panelMotion(100, 0).opacity, 0.001f)
        assertEquals(0.5f, clips[2].overlayStack.single().panelMotion(400, 0).opacity, 0.001f)
        assertEquals(style, VideoLayers.from(style.toJson()))
    }

    @Test
    fun `split plates reveal in order and short entrance and exit meet at full size`() {
        val style = VideoLayers(VideoLayout.GRID, entrance = VideoTransition(VideoTransitionMode.STEPS, 500),
            exit = VideoTransition(VideoTransitionMode.FLIP, 500)).withMotion(500)
        assertEquals(1f, style.panelMotion(100, 0).opacity, 0f)
        assertEquals(0f, style.panelMotion(100, 2).opacity, 0f)
        assertEquals(PanelMotion.FULL, style.panelMotion(250, 3))
        assertTrue(style.panelMotion(430, 3).width < style.panelMotion(430, 0).width)
    }

    @Test
    fun `frozen video gets a single recovery attempt while audio keeps advancing`() {
        val guard = LiveVideoStallGuard()
        assertEquals(LiveStallAction.NONE, guard.check(100, true, 0, 0))
        assertEquals(LiveStallAction.NONE, guard.check(1_599, true, 100, 1_000))
        assertEquals(LiveStallAction.SEEK, guard.check(1_600, true, 100, 1_000))
        assertEquals(LiveStallAction.NONE, guard.check(3_099, true, 100, 2_500))
        assertEquals(LiveStallAction.NONE, guard.check(3_100, true, 3_080, 1_000))
        assertEquals(LiveStallAction.FALL_BACK, guard.check(4_580, true, 3_080, 2_500))
        assertEquals(LiveStallAction.NONE, guard.check(6_080, true, 3_080, 3_000))
        assertEquals(LiveStallAction.NONE, guard.check(6_100, false, 3_080, 3_000))
        assertEquals(LiveStallAction.NONE, guard.check(9_000, true, 3_080, 0))
    }

    @Test
    fun `preview resync waits for visible recovery and cannot repeatedly flush the decoder`() {
        val sync = LiveVideoResync()
        assertFalse(sync.shouldSeek(0, 900, displaying = true))
        assertFalse(sync.shouldSeek(1_499, 900, displaying = true))
        assertFalse(sync.shouldSeek(1_500, 900, displaying = false))
        assertFalse(sync.shouldSeek(2_000, 900, displaying = true))
        assertTrue(sync.shouldSeek(3_500, 900, displaying = true))
        sync.reset(3_500)
        assertFalse(sync.shouldSeek(4_000, 1_100, displaying = true))
        assertFalse(sync.shouldSeek(11_499, 1_100, displaying = true))
        assertTrue(sync.shouldSeek(11_500, 1_100, displaying = true))
    }

    @Test
    fun `mask geometry uses physical distances across aspect ratios`() {
        fun distance(shape: VideoMask, x: Float, y: Float, aspect: Float) =
            maskDistance(shape, false, x / aspect, y, 0.3f / aspect, 0.3f, aspect)
        for (shape in listOf(VideoMask.HEART, VideoMask.STAR, VideoMask.ROUNDED)) {
            assertEquals(distance(shape, 0.17f, -0.07f, 16f / 9), distance(shape, 0.17f, -0.07f, 9f / 16), 0.00001f)
        }
        assertEquals(0.02f, distance(VideoMask.STAR, 0f, -0.32f, 16f / 9), 0.00001f)
        assertEquals(0.02f, distance(VideoMask.ROUNDED, 0.32f, 0f, 9f / 16), 0.00001f)
        val oval = VideoLayers(mask = VideoMask.OVAL, ovalTurned = true)
        assertEquals(oval, VideoLayers.from(oval.toJson()))
        assertEquals(0f, maskDistance(VideoMask.OVAL, true, 0f, 0.3f, 0.3f, 0.3f, 1f), 0.00001f)
        assertEquals(0f, distance(VideoMask.OVAL, 0.3f, 0f, 1f), 0.00001f)
    }

    @Test
    fun `preview keeps a continuous base across changes to overlay sources`() {
        val layout = VideoLayers(VideoLayout.COLUMNS, listOf(VideoLayer("one.mp4")))
        val first = ProjectClip("main.mp4", 100, 1_100, videoLayers = layout)
        val second = first.copy(fromMs = 1_100, toMs = 2_100,
            videoLayers = layout.copy(extra = listOf(VideoLayer("two.mp4"))))
        val third = second.copy(fromMs = 2_100, toMs = 3_100, videoLayers = layout.copy(layout = VideoLayout.ROWS))
        assertEquals(listOf(first.copy(toMs = 2_100), third), liveBaseClips(listOf(first, second, third)))
    }

    @Test
    fun `feather keeps the mask viewport and the same part of the source`() {
        val full = VideoZone(0f, 0f, 1f, 1f)
        val mask = VideoLayers(mask = VideoMask.CIRCLE, width = 0.4f, height = 0.5f)
        assertEquals(layerViewport(mask.copy(feather = 0f), full),
            layerViewport(mask.copy(mask = VideoMask.OVAL, feather = 0.2f), full))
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
    fun `editing a plan inside a wider saved layout leaves the next plan alone`() {
        val montage = Multicam("ref", 3_000, listOf(
            MulticamTake("left.mp4", 1, 3_000, startMs = 0),
            MulticamTake("right.mp4", 2, 3_000, startMs = 0),
        ), switches = mapOf(1_500L to 2))
        val group = MulticamGroup("concert", "Concert", montage)
        val audio = ProjectAudioClip(group.masterId, ProjectMusic("ref", lengthMs = 3_000), fromMs = 500)
        val shared = VideoLayers(VideoLayout.COLUMNS, listOf(VideoLayer("extra.mp4", 200)))
        val card = ProjectClip(group.file, 0, audio.durationMs,
            videoLayoutSections = listOf(VideoLayoutSection(750, 2_500, shared)))
        val shot = montage.shots(audio.fromMs, audio.sourceEndMs).last()
        val edit = card.layoutForShot(shot, 1_700, audio.fromMs)
        assertEquals(1_500L until 2_500L, edit.range)
        assertEquals(950L, edit.layers?.extra?.single()?.fromMs)
        val local = edit.layers?.copy(layout = VideoLayout.DIAGONAL_UP)
        val updated = card.copy(videoLayoutSections = card.videoLayoutSections.replaceSection(edit.range.first, edit.range.last + 1, local))
        val project = Project("edit", "Concert", clips = listOf(updated), multicamGroups = listOf(group), audioClips = listOf(audio))
        assertEquals(listOf(null, VideoLayout.COLUMNS, VideoLayout.DIAGONAL_UP, null),
            project.renderedClips().map { it.videoLayers?.layout })
    }

    @Test
    fun `local layout stops at a manual cut even on a continuous angle`() {
        val montage = Multicam("ref", 3_000, listOf(MulticamTake("angle.mp4", 1, 3_000, startMs = 0)),
            switches = mapOf(1_500L to 1), manualCuts = setOf(1_500L))
        val group = MulticamGroup("concert", "Concert", montage)
        val audio = ProjectAudioClip(group.masterId, ProjectMusic("ref", lengthMs = 3_000))
        val card = ProjectClip(group.file, 0, audio.durationMs)
        val shot = montage.shots(audio.fromMs, audio.sourceEndMs).first()
        val edit = card.layoutForShot(shot, 750, audio.fromMs)
        assertEquals(0L until 1_500L, edit.range)
        val selected = VideoLayers(VideoLayout.COLUMNS, listOf(VideoLayer("extra.mp4")))
        val updated = card.copy(videoLayoutSections = card.videoLayoutSections.replaceSection(edit.range.first, edit.range.last + 1, selected))
        val project = Project("edit", "Concert", clips = listOf(updated), multicamGroups = listOf(group), audioClips = listOf(audio))
        assertEquals(listOf(VideoLayout.COLUMNS, null), project.renderedClips().map { it.videoLayers?.layout })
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
