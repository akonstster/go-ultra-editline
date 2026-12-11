package app.goultra.transfer.camera

import android.system.Os
import java.io.FileDescriptor
import java.nio.ByteBuffer

/** Update the standard movie creation/modification fields without rewriting video or audio data. */
internal fun stampMp4MovieDate(fd: FileDescriptor, millis: Long) {
    val size = Os.fstat(fd).st_size
    val movie = findMp4Box(fd, 0, size, "moov") ?: return
    val header = findMp4Box(fd, movie.first, movie.second, "mvhd") ?: return
    val version = ByteArray(1)
    if (Os.pread(fd, version, 0, 1, header.first) != 1) return
    val seconds = millis / 1000L + 2_082_844_800L
    val dates = when (version[0].toInt()) {
        0 -> ByteBuffer.allocate(8).putInt(seconds.coerceIn(0L, 0xffffffffL).toInt())
            .putInt(seconds.coerceIn(0L, 0xffffffffL).toInt()).array()
        1 -> ByteBuffer.allocate(16).putLong(seconds).putLong(seconds).array()
        else -> return
    }
    val start = header.first + 4
    if (start + dates.size > header.second) return
    if (Os.pwrite(fd, dates, 0, dates.size, start) != dates.size)
        throw java.io.IOException("Incomplete MP4 date write")
}

private fun findMp4Box(fd: FileDescriptor, from: Long, until: Long, type: String): Pair<Long, Long>? {
    var position = from
    val bytes = ByteArray(16)
    val header = ByteBuffer.wrap(bytes)
    while (until - position >= 8) {
        if (Os.pread(fd, bytes, 0, 8, position) != 8) return null
        var size = header.getInt(0).toLong() and 0xffffffffL
        var length = 8L
        when (size) {
            0L -> size = until - position
            1L -> {
                if (until - position < 16 || Os.pread(fd, bytes, 8, 8, position + 8) != 8) return null
                size = header.getLong(8)
                length = 16L
            }
        }
        if (size < length || size > until - position) return null
        if (String(bytes, 4, 4, Charsets.US_ASCII) == type) return position + length to position + size
        position += size
    }
    return null
}
