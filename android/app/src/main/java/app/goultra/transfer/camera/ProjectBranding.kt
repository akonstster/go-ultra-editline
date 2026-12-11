package app.goultra.transfer.camera

internal object ProjectBranding {
    const val ENDING = "__editline_ending.mp4"
    const val PADDING = "__editline_ending_gap.png"
    const val DURATION_MS = 1_500L

    fun isGenerated(file: String): Boolean = file == ENDING || file == PADDING

    fun isEnding(clip: ProjectClip): Boolean = clip.file == ENDING || clip.customEnding
    fun isSpecial(clip: ProjectClip): Boolean = isEnding(clip) || clip.file == PADDING

    fun addEnding(project: Project): Project {
        if (project.endingOffered || project.clips.isEmpty() && project.audioEndMs == 0L && project.overlayEndMs == 0L) return project
        return setEnding(project)
    }

    fun setEnding(project: Project, custom: ProjectClip? = null): Project {
        val ending = custom ?: ProjectClip(ENDING, 0, DURATION_MS, framing = ClipFraming(FrameFit.FILL))
        return arrange(project.copy(endingOffered = true, clips = project.clips.filterNot(::isSpecial) + ending))
    }

    fun arrange(project: Project): Project {
        if (project.clips.none(::isSpecial)) return project
        val ending = project.clips.firstOrNull(::isEnding)
        val content = project.clips.filterNot(::isSpecial)
        if (ending == null) return project.copy(clips = content)
        val padding = (maxOf(project.audioEndMs, project.overlayEndMs) - content.sumOf { it.durationMs })
            .takeIf { it > 0L }?.let { ProjectClip(PADDING, 0, it, role = ProjectClip.Role.STILL) }
        return project.copy(clips = content + listOfNotNull(padding, ending))
    }
}
