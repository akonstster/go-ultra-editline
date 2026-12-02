package app.goultra.transfer.camera

import java.io.File

internal class WhisperTextCache(
    cacheDir: File,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val directory = File(cacheDir, "whisper-text")

    fun read(name: String): ByteArray? = synchronized(lock) {
        runCatching {
            val entry = File(directory, name)
            entry.takeIf { it.isFile }?.readBytes()?.also { entry.setLastModified(now()) }
        }.getOrNull()
    }

    fun write(name: String, data: ByteArray) = synchronized(lock) {
        runCatching {
            directory.mkdirs()
            val temp = File.createTempFile("captions-", ".part", directory)
            try {
                temp.writeBytes(data)
                temp.renameTo(File(directory, name))
            } finally {
                temp.delete()
            }
        }
        Unit
    }

    fun bytes(): Long = synchronized(lock) { entries().sumOf(File::length) }

    fun clear(): Boolean = synchronized(lock) {
        entries().forEach { it.delete() }
        entries().isEmpty()
    }

    fun trim(maxBytes: Long = MAX_BYTES) = synchronized(lock) {
        val files = entries().sortedBy(File::lastModified)
        val cutoff = now() - RETENTION_MS
        var total = files.sumOf(File::length)
        var count = files.size
        for (file in files) {
            if (file.lastModified() >= cutoff && total <= maxBytes && count <= MAX_ENTRIES) break
            val bytes = file.length()
            if (file.delete()) {
                total -= bytes
                count--
            }
        }
    }

    private fun entries(): List<File> = directory.listFiles().orEmpty().filter(File::isFile)

    companion object {
        private val lock = Any()
        private const val MAX_BYTES = 16L * 1024 * 1024
        private const val MAX_ENTRIES = 4096
        private const val RETENTION_MS = 45L * 24 * 60 * 60 * 1000
    }
}
