package app.goultra.transfer.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectTextTest {
    @Test
    fun `a small caption size survives saving its style`() {
        val style = CaptionStyle(scale = 0.6f)
        assertEquals(style, CaptionStyle.from(style.toJson()))
    }

    private fun cue(id: String, from: Long, until: Long) =
        PositionedText(ProjectTextCue(id, id, from, until), from, until)

    @Test
    fun `snapping an edge respects the minimum gesture length`() {
        val current = cue("current", 1_000, 1_500)
        val next = cue("next", 1_440, 2_000)
        val snapped = current.snapCaption(CaptionEdge.END, listOf(next), 100, 4_000, minLength = 500)
        assertEquals(current, snapped)
    }

    @Test
    fun `Small retries a long audible gap but leaves quiet or unrecognised windows alone`() {
        val duration = 22_650
        val pcm = FloatArray(duration * 16) { 0.03f }
        val opening = LocalWhisper.Segment(0, 2_000, "Вступление")
        val gaps = whisperSpeechGaps(listOf(opening), pcm)
        assertEquals(2_000L, gaps.first().from)
        assertEquals(duration.toLong(), gaps.last().end)
        assertTrue(gaps.all { it.end - it.from <= 9_000 })
        assertEquals(gaps.dropLast(1).map { it.end }, gaps.drop(1).map { it.from })
        assertTrue(whisperSpeechGaps(listOf(opening), FloatArray(pcm.size)).isEmpty())
        assertTrue(whisperSpeechGaps(emptyList(), pcm).isEmpty())
    }

    @Test
    fun `a caption remembers its parent after detaching and follows it again when returned`() {
        val audio = ProjectAudioClip("v", ProjectMusic("file:///voice.wav", "voice", lengthMs = 8_000),
            startMs = 4_000, fromMs = 2_000)
        val cue = ProjectTextCue("1", "Привет", 2_500, 3_500, sourceId = "audio:v", generated = true)
        val project = Project("p", "Video", audioClips = listOf(audio), textCues = listOf(cue))
        val detached = checkNotNull(project.repositionCaption(cue, null, 1_000, 2_000))
        assertEquals(null, detached.sourceId)
        assertEquals(cue.sourceId, detached.parentSourceId)
        assertEquals(detached, ProjectTextCue.from(detached.toJson()))

        val moved = project.copy(audioClips = listOf(audio.copy(startMs = 6_000)), textCues = listOf(detached))
        assertEquals(1_000L, moved.positionedText().single().fromMs)
        val attached = checkNotNull(moved.repositionCaption(detached, null, 7_000, 8_000))
        assertEquals(cue.sourceId, attached.sourceId)
        assertEquals(3_000L, attached.fromMs)
        val movedAgain = moved.copy(audioClips = listOf(audio.copy(startMs = 9_000)), textCues = listOf(attached))
        assertEquals(10_000L, movedAgain.positionedText().single().fromMs)
    }

    @Test
    fun `recognition windows reuse the original file cache across trims and distinguish languages and models`() {
        val full = whisperWindows(0, 68_000, 68_000).toList()
        val trim = whisperWindows(8_000, 40_000, 68_000).toList()
        assertEquals(full.take(2), trim)
        val window = trim.last()
        val cached = window.cacheKey(LocalWhisper.Model.BASE, "audio", "ru")
        assertEquals(cached, full[1].cacheKey(LocalWhisper.Model.BASE, "audio", "ru"))
        assertTrue(cached != window.cacheKey(LocalWhisper.Model.SMALL, "audio", "ru"))
        assertTrue(cached != window.cacheKey(LocalWhisper.Model.BASE, "audio", "en"))
        assertTrue(cached != window.cacheKey(LocalWhisper.Model.BASE, "audio", "auto"))
        assertEquals(68_000L, full.last().audioEnd)
    }

    @Test
    fun `caption edges snap to adjacent blocks and release into a second row on overlap`() {
        val previous = cue("previous", 0, 1000)
        val next = cue("next", 2_000, 3_000)
        val moving = cue("moving", 950, 1_950)
        val neighbors = listOf(previous, next)
        val snapped = moving.snapCaption(CaptionEdge.BOTH, neighbors, 100, 4_000)
        assertEquals(1_000L, snapped.fromMs)
        assertEquals(2_000L, snapped.untilMs)
        assertEquals(0, captionRows(neighbors + snapped).first { it.item == snapped }.row)
        val overlap = moving.copy(fromMs = 800, untilMs = 1_800)
        assertEquals(overlap, overlap.snapCaption(CaptionEdge.BOTH, neighbors, 100, 4_000))
        assertEquals(1, captionRows(neighbors + overlap).first { it.item == overlap }.row)
        val trimmed = moving.snapCaption(CaptionEdge.END, neighbors, 100, 4_000)
        assertEquals(950L, trimmed.fromMs)
        assertEquals(2_000L, trimmed.untilMs)
    }

    @Test
    fun `copying a subtitle appearance keeps the target position`() {
        val style = CaptionPreset.TIKTOK.style
        val target = CaptionStyle(x = 0.2f, y = 0.7f)
        assertEquals(style.copy(x = 0.2f, y = 0.7f), target.withAppearanceFrom(style))
    }

    @Test
    fun `automatic speech chooses one source per interval and allows an explicit music track`() {
        val video = CaptionSource("video", "clip", null, 2_000, 12_000, 0, CaptionSource.Kind.VIDEO)
        val dub = CaptionSource("dub", "voice", "voice.wav", 0, 3_000, 4_000, CaptionSource.Kind.DUB)
        val music = CaptionSource("music", "song", "song.wav", 0, 10_000, 0, CaptionSource.Kind.AUDIO)
        val standalone = music.copy(id = "mp3", atMs = 12_000, fromMs = 2_000, untilMs = 6_000)
        val input = listOf(music, video, dub, standalone)
        assertEquals(listOf(CaptionSpan(video, 2_000, 6_000), CaptionSpan(dub, 0, 3_000),
            CaptionSpan(video, 9_000, 12_000), CaptionSpan(standalone, 2_000, 6_000)), captionSpeechPlan(input, null))
        assertEquals(listOf(CaptionSpan(music, 0, 10_000)), captionSpeechPlan(input, "music"))
        assertEquals(listOf(CaptionSpan(music, 0, 10_000)), captionSpeechPlan(listOf(music), null))
        assertEquals(emptyList<CaptionSpan>(), captionSpeechPlan(input, "missing"))
    }

    @Test
    fun `words near the end of real audio stay inside the recognition window`() {
        val padded = LocalWhisper.Segment(20_000, 30_000, "Это конец реплики.")
        val cue = phrasesWithinAudio(padded, 22_650).single()
        assertEquals(20_000L, cue.fromMs)
        assertEquals(22_650L, cue.untilMs)
        assertEquals("Это конец реплики.", cue.text)
    }

    @Test
    fun `captions retain source timing when their audio moves and clips against a trim`() {
        val sound = ProjectAudioClip("v", ProjectMusic("file:///voice.wav", "voice", lengthMs = 8_000),
            startMs = 4_000, fromMs = 2_000)
        val cue = ProjectTextCue("1", "Привет", 1_000, 3_500, sourceId = "audio:v", generated = true, edited = true)
        val project = Project("p", "Video", audioClips = listOf(sound), textCues = listOf(cue))
        assertEquals(PositionedText(cue, 4_000, 5_500), project.positionedText().single())
        val moved = project.copy(audioClips = listOf(sound.copy(startMs = 8_000)))
        assertEquals(PositionedText(cue, 8_000, 9_500), moved.positionedText().single())
        assertEquals(project, Project.decode(Project.encode(project)))
        assertTrue(project.copy(audioClips = emptyList()).positionedText().isEmpty())
    }

    @Test
    fun `Whisper preserves multilingual text and divides a long segment into shorter cues`() {
        val input = "10\t9000\t0:10,12:2600,\tЗдравствуй! 你好 🌍.\u0000".toByteArray()
        val decoded = LocalWhisper.decode(input).single()
        assertEquals("Здравствуй! 你好 🌍.", decoded.text)
        assertEquals(listOf(LocalWhisper.SpeechAnchor(0, 10), LocalWhisper.SpeechAnchor(12, 2_600)), decoded.anchors)
        val long = decoded.copy(text = "Проверка субтитров с длинной репликой. ".repeat(4).trim(), anchors = emptyList())
        val phrases = LocalWhisper.phrases(long)
        assertEquals(long.fromMs, phrases.first().fromMs)
        assertEquals(long.untilMs, phrases.last().untilMs)
        assertTrue(phrases.all { it.text.length <= 44 && it.untilMs - it.fromMs in 1..3_000 })
        assertEquals(long.text, phrases.joinToString(" ") { it.text })
        val wide = LocalWhisper.Segment(0, 10_000, "你好🌍".repeat(298))
        assertEquals(wide.text, LocalWhisper.phrases(wide).joinToString("") { it.text })
    }

    @Test
    fun `short text spoken slowly still splits at actual word onsets`() {
        val slow = LocalWhisper.Segment(0, 7_000, "Первый второй третий.", listOf(
            LocalWhisper.SpeechAnchor(7, 2_100), LocalWhisper.SpeechAnchor(14, 4_700),
        ))
        val cues = LocalWhisper.phrases(slow)
        assertEquals(listOf(0L, 2_100L, 4_700L), cues.map { it.fromMs })
        assertEquals(listOf(2_100L, 4_700L, 7_000L), cues.map { it.untilMs })
        assertEquals("Первый второй третий.", cues.joinToString(" ") { it.text })
    }

    @Test
    fun `fast speech reduces how much text is shown at once without losing words`() {
        val text = "Когда спектакль закончился, зрители долго аплодировали и потом поблагодарили всех актёров."
        val fast = LocalWhisper.phrases(LocalWhisper.Segment(0, 3_300, text))
        val slow = LocalWhisper.phrases(LocalWhisper.Segment(0, 8_000, text))
        assertTrue(fast.maxOf { it.text.length } < slow.maxOf { it.text.length })
        assertTrue(fast.all { it.text.length <= 28 && it.untilMs - it.fromMs <= 3_000 })
        assertEquals(text, fast.joinToString(" ") { it.text })
    }

    @Test
    fun `full Whisper windows resample stereo PCM without overflowing frame counts`() {
        for (sampleRate in listOf(44_100, 48_000, 96_000)) {
            val reader = object : ClipAudio.PcmSource {
                override val rate = sampleRate
                override val channels = 2
                override val durationMs = 30_000L
                override val delayFrames = 7

                override fun read(from: Long, count: Int): ShortArray {
                    assertEquals(2L * rate + delayFrames, from)
                    assertEquals(((352_000 - 1L) * rate / 16_000).toInt() + 2, count)
                    return ShortArray(count * channels) { i -> if (i % 2 == 0) 8192 else 16384 }
                }

                override fun release() = Unit
            }
            val pcm = whisperMono16k(reader, 2_000, 24_000)
            assertEquals(352_000, pcm.size)
            assertEquals(0.375f, pcm.first(), 0f)
            assertEquals(0.375f, pcm.last(), 0f)
        }
    }

    @Test
    fun `caption color selection keeps the requested swatch with readable contrast`() {
        val white = -1
        val dark = 0xff101217.toInt()
        val style = CaptionStyle(font = CaptionFont.PLAYFAIR, weight = 700, color = white, background = dark)
        val lightBg = style.withBackground(white)
        assertEquals(white, lightBg.background)
        assertTrue(captionContrast(lightBg.color, lightBg.background) >= 4.5)
        val darkText = style.withTextColor(dark)
        assertEquals(dark, darkText.color)
        assertTrue(captionContrast(darkText.color, darkText.background) >= 4.5)
        assertEquals(white, style.withBackground(0).color)
        assertEquals(style, CaptionStyle.from(style.toJson()))
    }

    @Test
    fun `caption presets preserve typography and outline in the project`() {
        assertTrue(CaptionPreset.entries.map { it.style }.distinct().size == CaptionPreset.entries.size)
        for (preset in CaptionPreset.entries) {
            assertEquals(preset.style, CaptionStyle.from(preset.style.toJson()))
        }
        assertTrue(CaptionPreset.OUTLINED.style.outline > 0f)
        assertTrue(CaptionPreset.TIKTOK.style.scale > CaptionPreset.NETFLIX.style.scale)
    }

    @Test
    fun `full transcription replaces generated captions from old sources within scope`() {
        val sources = setOf("new")
        val previous = ProjectTextCue("old", "Phrase", 1_000, 2_000, groupId = "a", sourceId = "old", generated = true)
        assertTrue(previous.copy(edited = true).replacedByRecognition("a", true, sources))
        assertTrue(previous.copy(sourceId = "new", parentSourceId = "new").replacedByRecognition("a", false, sources))
        assertTrue(previous.copy(sourceId = null, parentSourceId = "new", edited = true).replacedByRecognition("a", false, sources))
        assertTrue(!previous.replacedByRecognition("a", false, sources))
        assertTrue(!previous.replacedByRecognition("b", true, sources))
        assertTrue(!previous.copy(generated = false).replacedByRecognition(null, true, sources))
    }

    @Test
    fun `title appearance and kind persist independently of generated subtitles`() {
        for (preset in TitlePreset.entries) {
            val title = ProjectTextCue("title", "Chapter", 0L, 3_000L, style = preset.style, kind = TextCueKind.TITLE)
            assertEquals(title, ProjectTextCue.from(title.toJson()))
            assertTrue(!title.replacedByRecognition(null, true, emptySet()))
        }
    }

    @Test
    fun `overlapping captions use separate rows while captions touching at an endpoint share a row`() {
        fun cue(id: String, from: Long, until: Long) =
            PositionedText(ProjectTextCue(id, id, from, until), from, until)
        val long = cue("long", 0, 10_000)
        val first = cue("first", 1_000, 4_000)
        val second = cue("second", 2_000, 3_000)
        val touching = cue("touching", 10_000, 12_000)
        assertEquals(listOf(CaptionRow(long, 0, true), CaptionRow(first, 1, true), CaptionRow(second, 2, true),
            CaptionRow(touching, 0, false)), captionRows(listOf(touching, first, second, long)))
    }

    @Test
    fun `captions follow a clip when marked cuts are reloaded or split`() {
        val clip = ProjectClip("clip", 1_000, 6_000, captionId = "video")
        val cue = ProjectTextCue("1", "Привет", 2_500, 4_500, sourceId = "video:video", generated = true)
        val project = Project("p", "Video", clips = listOf(clip), textCues = listOf(cue))
        val edited = project.resynced(mapOf("clip" to listOf(Highlight(2_000, 3_000), Highlight(4_000, 6_000))))
        assertEquals(listOf(PositionedText(cue, 500, 1_000), PositionedText(cue, 1_000, 1_500)), edited.positionedText())
    }
}
