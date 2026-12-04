package app.goultra.transfer.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** The project's sound made anew for a save «as shot» with music: the two levels added, never wrapped round. */
class ProjectSoundTest {
    @Test
    fun `wave byte ranges start at the requested project offset and end at the advertised size`() {
        val raw = ByteArray(44 + 192_000)
        ProjectSound.Wave(emptyList(), 1_000, { error("A gap needs no decoder") }).use { wave ->
            assertEquals(raw.size.toLong(), wave.length)
            var offset = 0
            while (offset < raw.size) offset += wave.read(raw, offset, minOf(7_919, raw.size - offset))
            assertEquals(-1, wave.read(raw, 0, 1))
        }
        val header = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(raw, 0, 4))
        assertEquals(raw.size - 8, header.getInt(4))
        assertEquals(48_000, header.getInt(24))
        assertEquals(raw.size - 44, header.getInt(40))
        for (position in listOf(19, 43, 47, raw.size - 5)) {
            val slice = ByteArray(minOf(77, raw.size - position))
            ProjectSound.Wave(emptyList(), 1_000, { error("A gap needs no decoder") }, position.toLong()).use { wave ->
                var offset = 0
                while (offset < slice.size) offset += wave.read(slice, offset, slice.size - offset)
            }
            assertArrayEquals(raw.copyOfRange(position, position + slice.size), slice)
        }
    }

    @Test
    fun `changing a clip gain keeps streaming the next frames from the same decoder`() {
        val clip = ProjectAudioClip("voice", ProjectMusic("voice.m4a", lengthMs = 1_000))
        var levels = mapOf(clip.id to 1.0)
        var opened = 0
        val reads = mutableListOf<Long>()
        val pcm = ByteArray(4_096 * 4)
        ProjectSound.Wave(listOf(clip), 1_000, {
            opened++
            object : ClipAudio.PcmSource {
                override val rate = 48_000
                override val channels = 1
                override val durationMs = 1_000L
                override val delayFrames = 0
                override fun read(from: Long, count: Int): ShortArray {
                    reads += from
                    return ShortArray(count) { 16_384 }
                }
                override fun release() = Unit
            }
        }, position = 44 + 4_800L * 4, clipLevels = { levels }).use { wave ->
            val samples = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(pcm.size, wave.read(pcm, 0, pcm.size))
            assertEquals(16_384.toShort(), samples.getShort(0))
            levels = mapOf(clip.id to 0.5)
            assertEquals(pcm.size, wave.read(pcm, 0, pcm.size))
            assertEquals(8_192.toShort(), samples.getShort(0))
        }
        assertEquals(1, opened)
        assertEquals(listOf(4_800L, 8_896L, 12_992L), reads)
    }

    @Test
    fun `overlay audio follows its trim and mute without changing the music level`() {
        val overlay = ProjectVideoOverlay("a", 100, 1_000, 1_000, VideoLayers(extra = listOf(VideoLayer("a.mp4", 200))))
        val sound = overlay.audioClip("a.mp4")
        val music = ProjectAudioClip("music", ProjectMusic("music.mp3", lengthMs = 1_000))
        val silent = sound.copy(id = "silent", source = ProjectMusic("silent.mp4", lengthMs = 1_000))
        var levels = emptyMap<String, Double>()
        val positions = mutableListOf<Long>()
        val pcm = ByteArray(4_096 * 4)
        ProjectSound.Wave(listOf(music), 1_000, { uri ->
            if (uri == "silent.mp4") null else object : ClipAudio.PcmSource {
                override val rate = 48_000
                override val channels = 1
                override val durationMs = 1_000L
                override val delayFrames = 0
                override fun read(from: Long, count: Int): ShortArray {
                    if (uri == "a.mp4") positions += from
                    return ShortArray(count) { 16_384 }
                }
                override fun release() = Unit
            }
        }, position = 44 + 19_200L * 4, clipLevels = { levels }, overlays = listOf(sound, silent),
            masterLevels = { 0.25f to 0.5f }).use { wave ->
            val samples = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(pcm.size, wave.read(pcm, 0, pcm.size))
            assertEquals(12_288.toShort(), samples.getShort(0))
            levels = mapOf(sound.id to 0.0)
            assertEquals(pcm.size, wave.read(pcm, 0, pcm.size))
            assertEquals(4_096.toShort(), samples.getShort(0))
            levels = mapOf(sound.id to 1.0)
            assertEquals(pcm.size, wave.read(pcm, 0, pcm.size))
            assertEquals(12_288.toShort(), samples.getShort(0))
        }
        assertEquals(listOf(24_000L, 28_096L, 32_192L, 36_288L), positions)
        assertEquals(0.0, overlay.copy(muted = true).audioClip("a.mp4").volume, 0.0)
    }

    @Test
    fun `the clips' sound and the music are added at their own levels`() {
        val clips = floatArrayOf(0.5f, -0.5f)
        val music = floatArrayOf(0.2f, 0.2f)
        // 0.5·0.35 + 0.2·1 = 0.375; −0.5·0.35 + 0.2 = 0.025.
        val out = ProjectSound.mixed(clips, 0.35f, music, 1f, 2)
        assertEquals((0.375f * 32767).roundToInt().toShort(), out[0])
        assertEquals((0.025f * 32767).roundToInt().toShort(), out[1])
    }

    @Test
    fun `too loud a sum is clipped, not wrapped round to the other side`() {
        val out = ProjectSound.mixed(floatArrayOf(0.9f, -0.9f), 1f, floatArrayOf(0.9f, -0.9f), 1f, 2)
        assertEquals(Short.MAX_VALUE, out[0])
        assertEquals((-32767).toShort(), out[1])
    }

    @Test
    fun `at zero the clips are silent and only the music is heard`() {
        val out = ProjectSound.mixed(floatArrayOf(1f), 0f, floatArrayOf(0.5f), 1f, 1)
        assertEquals(ProjectSound.mixed(floatArrayOf(0f), 1f, floatArrayOf(0.5f), 1f, 1)[0], out[0])
    }
}
