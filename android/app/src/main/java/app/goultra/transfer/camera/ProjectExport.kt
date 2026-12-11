package app.goultra.transfer.camera

/** How a project is put into one video file: which pieces go together, and whether it can be made without re-encoding. */
object ProjectExport {
    internal fun withSubtitles(project: Project, include: Boolean): Project =
        if (include) project else project.copy(textCues = project.textCues.filter { it.kind == TextCueKind.TITLE })

    internal fun requiresFraming(frame: ProjectFrame, clips: List<ProjectClip>): Boolean =
        frame.changed || clips.any { it.framing != ClipFraming() } ||
            frame.sourceFile?.let { name -> clips.firstOrNull { it.role != ProjectClip.Role.STILL }?.file != name } == true

    internal fun withBackgroundTail(clips: List<ProjectClip>, audioEndMs: Long): List<ProjectClip> {
        val tailMs = audioEndMs - clips.sumOf { it.durationMs }
        if (tailMs <= 0L) return clips
        return clips + ProjectClip(Multicam.GAP_FILE, 0L, tailMs, role = ProjectClip.Role.STILL)
    }

    internal fun inRange(clips: List<ProjectClip>, range: LongRange?): List<ProjectClip> {
        if (range == null) return clips
        var position = 0L
        return clips.mapNotNull { clip ->
            val start = position
            position += clip.durationMs
            val from = maxOf(start, range.first) - start
            val until = minOf(position, range.last + 1) - start
            if (until <= from) return@mapNotNull null
            val input = if (clip.role == ProjectClip.Role.STILL) 0L else clip.fromMs + from
            clip.copy(fromMs = input, toMs = input + until - from,
                videoLayers = clip.videoLayers?.shifted(from), overlayStack = clip.overlayStack.map { it.shifted(from) })
        }
    }

    internal fun textInRange(text: List<PositionedText>, range: LongRange?): List<PositionedText> =
        if (range == null) text else text.mapNotNull {
            val from = maxOf(it.fromMs, range.first)
            val until = minOf(it.untilMs, range.last + 1)
            if (until <= from) null else it.copy(fromMs = from - range.first, untilMs = until - range.first)
        }

    /** One file's pieces in a row: read with one extractor, cut and joined without re-reading the file. [first]: its first card (from 0). */
    data class Run(val file: String, val pieces: List<Highlight>, val first: Int = 0)

    /**
     * The project's pieces as runs: a piece joins the run before it when it is of the same file and starts after that
     * run's last piece ends (the cutter needs its pieces sorted and apart); anything else starts a new run.
     */
    fun runs(clips: List<ProjectClip>): List<Run> {
        val out = mutableListOf<Run>()
        for ((i, c) in clips.withIndex()) {
            val piece = Highlight(c.fromMs, c.toMs)
            val last = out.lastOrNull()
            if (last != null && last.file == c.file && c.fromMs >= (last.pieces.last().endMs ?: 0L)) {
                out[out.lastIndex] = last.copy(pieces = last.pieces + piece)
            } else {
                out += Run(c.file, listOf(piece), i)
            }
        }
        return out
    }

    /**
     * As shot (no re-encoding of the picture) needs video pieces only: a photo has no frames to copy. Music is fine — only
     * the sound is made anew then ([ProjectSound]).
     */
    fun canCopy(clips: List<ProjectClip>): Boolean =
        clips.isNotEmpty() && clips.none { it.role == ProjectClip.Role.STILL || it.hasCompositing || ProjectBranding.isSpecial(it) }

    /** A file name made of the project's name: only what every gallery takes, and never empty. */
    fun fileStem(name: String): String =
        name.trim().replace(Regex("""[\\/:*?"<>|\s]+"""), "_").trim('_').take(60).ifEmpty { "Project" }
}
