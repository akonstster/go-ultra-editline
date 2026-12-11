package app.goultra.transfer.camera

import org.json.JSONArray
import org.json.JSONObject

/** What the project is being made for: the preset that shapes the montage (see `memory-bank/projects-plan.md`). */
enum class Scenario { TRAVEL, MUSIC, ACTION, VLOG, SLIDESHOW, TIMELAPSE, CUSTOM }

/** How the montage is paced; every one of them adapts to the track's structure (plan §3). */
enum class Dynamics { EVEN, RHYTHMIC, DYNAMIC, MOOD, SHUFFLE }

/** One piece of the montage: a range of one camera file, in the project's own order. */
data class ProjectClip(
    /** The camera file's name (the last part of its uri): names survive a reconnect, ids don't. */
    val file: String,
    val fromMs: Long,
    val toMs: Long,
    /** Put here by the auto montage: the UI marks it and «отменить авто» restores the previous list. */
    val auto: Boolean = false,
    /**
     * A cutaway: while the base's own time is here, the picture is this clip's and the base's sound goes on without a
     * break (see the plan «Основной файл и перебивки»). null = an ordinary clip, one after another.
     */
    val atMs: Long? = null,
    val role: Role = Role.TAKE,
    /** 0…1, how much motion the clip has (measured in the background from the LRV frames; null until then). */
    val energy: Double? = null,
    val muteSource: Boolean = false,
    val captionId: String? = null,
    val framing: ClipFraming = ClipFraming(),
    val videoLayers: VideoLayers? = null,
    val overlayStack: List<VideoLayers> = emptyList(),
    val videoLayoutSections: List<VideoLayoutSection> = emptyList(),
    internal val shotCrops: List<ShotCrop> = emptyList(),
    val customEnding: Boolean = false,
    internal val montagePlanStart: Boolean = true,
) {
    val hasCompositing: Boolean get() = videoLayers != null || overlayStack.isNotEmpty() || framing.crop?.isFull == false
    internal val sourceSoundGain: Double get() {
        if (muteSource) return 0.0
        val layout = videoLayers?.takeIf { it.layout != null && it.layout != VideoLayout.FULL } ?: return 1.0
        return if (layout.baseMuted == true) 0.0 else layout.baseVolume
    }
    fun compositingLayers(): List<VideoLayers> = listOfNotNull(videoLayers) + overlayStack

    /** A marked short piece (the camera's marks or the user's edit), a piece of a long take, or a still. */
    enum class Role { TAKE, INSERT, STILL }

    val durationMs: Long get() = (toMs - fromMs).coerceAtLeast(0L)

    fun toJson(): JSONObject = JSONObject().apply {
        put("file", file)
        put("from", fromMs)
        put("to", toMs)
        if (auto) put("auto", true)
        if (customEnding) put("customEnding", true)
        atMs?.let { put("at", it) }
        if (role != Role.TAKE) put("role", role.name)
        energy?.let { put("energy", it) }
        captionId?.let { put("captionId", it) }
        if (framing != ClipFraming()) put("framing", framing.toJson())
        videoLayers?.let { put("videoLayers", it.toJson()) }
        if (videoLayoutSections.isNotEmpty()) put("videoLayoutSections", JSONArray().apply {
            videoLayoutSections.forEach { put(it.toJson()) }
        })
        if (shotCrops.isNotEmpty()) put("shotCrops", JSONArray().apply { shotCrops.forEach { put(it.toJson()) } })
    }

    companion object {
        /** null for a broken entry: one bad clip must not lose the whole project. */
        fun from(o: JSONObject): ProjectClip? {
            val file = o.optString("file").takeIf { it.isNotEmpty() } ?: return null
            val from = o.optLong("from", -1L)
            val to = o.optLong("to", -1L)
            if (from < 0L || to <= from) return null
            return ProjectClip(
                file = file,
                fromMs = from,
                toMs = to,
                auto = o.optBoolean("auto", false),
                customEnding = o.optBoolean("customEnding"),
                atMs = if (o.has("at")) o.optLong("at") else null,
                role = runCatching { Role.valueOf(o.optString("role", Role.TAKE.name)) }.getOrDefault(Role.TAKE),
                energy = if (o.has("energy")) o.optDouble("energy").takeIf { !it.isNaN() } else null,
                captionId = o.optString("captionId").takeIf { it.isNotBlank() },
                framing = ClipFraming.decode(o.optJSONObject("framing")),
                videoLayers = o.optJSONObject("videoLayers")?.let(VideoLayers::from),
                videoLayoutSections = o.optJSONArray("videoLayoutSections")?.let { parts ->
                    (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.let(VideoLayoutSection::from) }
                }.orEmpty(),
                shotCrops = o.optJSONArray("shotCrops")?.let { parts ->
                    (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.let(ShotCrop::decode) }
                }.orEmpty(),
            )
        }
    }
}

internal object ProjectSolid {
    private val namePattern = Regex("__solid_([0-9a-f]{6})_([0-9a-f-]{36})\\.png")

    fun colour(file: String): Int? = namePattern.matchEntire(file)?.groupValues?.get(1)?.toIntOrNull(16)
        ?.or(0xff000000.toInt())

    fun clip(colour: Int, durationMs: Long, existing: ProjectClip? = null): ProjectClip {
        require(durationMs > 0L)
        val rgb = (colour and 0xffffff).toString(16).padStart(6, '0')
        val id = existing?.let { namePattern.matchEntire(it.file)?.groupValues?.get(2) } ?: java.util.UUID.randomUUID().toString()
        val file = "__solid_${rgb}_$id.png"
        return (existing ?: ProjectClip(file, 0L, durationMs, role = ProjectClip.Role.STILL))
            .copy(file = file, fromMs = 0L, toMs = durationMs)
    }
}

/** The music of a project: the picked file and what the analysis found about it. */
data class ProjectMusic(
    val uri: String,
    val name: String = "",
    /** The beat grid in ms (P3); empty until the track has been analysed. */
    val beats: List<Long> = emptyList(),
    /**
     * Every place the analysis found the track's energy returning after a quiet passage, in order (P3). A project may
     * hold several: the timeline marks them all, and the montage accents the active one.
     */
    val drops: List<Long> = emptyList(),
    /** Which of [drops] the montage accents; null when the track has no drop. */
    val activeDropMs: Long? = null,
    /** The drops were put in by hand: a newer analysis may improve the grid, never these marks. */
    val dropsEdited: Boolean = false,
    /** The track's length, ms, as the analysis read it (0 until then): the wave and its grid are drawn against it. */
    val lengthMs: Long = 0L,
    /** Which detector made this grid: an older one is read again when the project is opened. */
    val gridVersion: Int = 0,
    /** Which detector made [drops]: kept apart from the grid, so a hand-edited grid still gets new drops. */
    val dropVersion: Int = 0,
    /** How sure that detector was (0…1): a low value is a grid to check, not a truth to trust. */
    val gridConfidence: Double = 0.0,
    /** The grid was changed by hand: a newer detector may not overwrite it. */
    val gridEdited: Boolean = false,
    val analysisMode: AudioAnalysisMode = AudioAnalysisMode.AUTO,
    val detectedMode: AudioAnalysisMode? = null,
    val recordedAtMs: Long? = null,
    val tempoAnchors: List<TempoAnchor> = emptyList(),
    val tempoBase: List<Long>? = null,
    val deepTempo: Boolean = false,
) {
    fun addedDrop(atMs: Long): ProjectMusic {
        if (atMs !in 0 until lengthMs || atMs in drops) return this
        return copy(drops = (drops + atMs).sorted(), activeDropMs = activeDropMs ?: atMs, dropsEdited = true)
    }

    fun movedDrop(fromMs: Long, toMs: Long): ProjectMusic {
        if (fromMs !in drops || toMs !in 0 until lengthMs || fromMs == toMs || toMs in drops) return this
        return copy(
            drops = (drops - fromMs + toMs).sorted(),
            activeDropMs = if (activeDropMs == fromMs) toMs else activeDropMs,
            dropsEdited = true,
        )
    }

    fun removedDrop(atMs: Long): ProjectMusic {
        if (atMs !in drops) return this
        val remaining = drops - atMs
        return copy(
            drops = remaining,
            activeDropMs = if (activeDropMs == atMs) remaining.minByOrNull { kotlin.math.abs(it - atMs) } else activeDropMs,
            dropsEdited = true,
        )
    }

    fun primaryDrop(atMs: Long): ProjectMusic =
        if (atMs in drops && atMs != activeDropMs) copy(activeDropMs = atMs, dropsEdited = true) else this

    fun clearedDrops(): ProjectMusic =
        if (drops.isEmpty()) this else copy(drops = emptyList(), activeDropMs = null, dropsEdited = true)

    fun toJson(): JSONObject = JSONObject().apply {
        put("uri", uri)
        if (name.isNotEmpty()) put("name", name)
        if (beats.isNotEmpty()) put("beats", JSONArray(beats))
        if (drops.isNotEmpty()) put("drops", JSONArray(drops))
        activeDropMs?.let { put("activeDrop", it) }
        if (dropsEdited) put("dropsEdited", true)
        if (lengthMs > 0L) put("length", lengthMs)
        if (gridVersion != 0) put("gridVersion", gridVersion)
        if (dropVersion != 0) put("dropVersion", dropVersion)
        if (gridConfidence > 0.0) put("gridConfidence", gridConfidence)
        if (gridEdited) put("gridEdited", true)
        if (analysisMode != AudioAnalysisMode.AUTO) put("analysisMode", analysisMode.name)
        detectedMode?.let { put("detectedMode", it.name) }
        recordedAtMs?.let { put("recordedAt", it) }
        if (tempoAnchors.isNotEmpty()) put("tempoAnchors", JSONArray().apply { tempoAnchors.forEach { put(it.toJson()) } })
        tempoBase?.let { put("tempoBase", JSONArray(it)) }
        if (deepTempo) put("deepTempo", true)
    }

    companion object {
        /** The video's own sound under freshly picked music: the music leads, the place's sound still heard. */
        const val UNDER_MUSIC = 0.35

        fun from(o: JSONObject): ProjectMusic? {
            val uri = o.optString("uri").takeIf { it.isNotEmpty() } ?: return null
            val beats = o.optJSONArray("beats")?.let { a -> (0 until a.length()).map { a.optLong(it) } }.orEmpty()
            val drops = o.optJSONArray("drops")?.let { a -> (0 until a.length()).map { a.optLong(it) } }
                ?.filter { it >= 0L }?.distinct()?.sorted()
                .orEmpty()
            val active = (if (o.has("activeDrop")) o.optLong("activeDrop") else null)
                ?.takeIf { it >= 0L }
            // An active mark is always one of the marks: an explicit one with no list is a list of one.
            val allDrops = if (active != null && active !in drops) (drops + active).sorted() else drops
            return ProjectMusic(
                uri = uri,
                name = o.optString("name"),
                beats = beats,
                drops = allDrops,
                activeDropMs = active ?: allDrops.firstOrNull(),
                dropsEdited = o.optBoolean("dropsEdited", false),
                lengthMs = o.optLong("length", 0L),
                gridVersion = o.optInt("gridVersion", 0),
                dropVersion = o.optInt("dropVersion", 0),
                gridConfidence = o.optDouble("gridConfidence", 0.0).takeIf { !it.isNaN() }?.coerceIn(0.0, 1.0) ?: 0.0,
                gridEdited = o.optBoolean("gridEdited", false),
                analysisMode = AudioAnalysisMode.entries.firstOrNull { it.name == o.optString("analysisMode") }
                    ?: AudioAnalysisMode.AUTO,
                detectedMode = AudioAnalysisMode.entries.firstOrNull { it.name == o.optString("detectedMode") },
                recordedAtMs = o.optLong("recordedAt").takeIf { it > 0L },
                tempoAnchors = o.optJSONArray("tempoAnchors")?.let { a -> (0 until a.length()).mapNotNull { i ->
                    val anchor = a.optJSONObject(i) ?: return@mapNotNull null
                    val at = anchor.optLong("at", -1)
                    TempoAnchor(at, anchor.optDouble("bpm").takeIf { it in 20.0..400.0 }).takeIf { at >= 0 }
                }.distinctBy { it.atMs }.sortedBy { it.atMs } }.orEmpty(),
                tempoBase = o.optJSONArray("tempoBase")?.let { a -> (0 until a.length()).map { a.optLong(it) } },
                deepTempo = o.optBoolean("deepTempo"),
            )
        }
    }
}

data class ProjectAudioClip(
    val id: String,
    val source: ProjectMusic,
    val startMs: Long = 0L,
    val fromMs: Long = 0L,
    val toMs: Long? = null,
    val volume: Double = 1.0,
    val crossfades: Map<String, Boolean> = emptyMap(),
    val voiceover: Boolean = false,
    val lane: Int? = null,
) {
    val sourceEndMs: Long get() = toMs?.coerceAtMost(source.lengthMs) ?: source.lengthMs
    val durationMs: Long get() = (sourceEndMs - fromMs).coerceAtLeast(0L)
    val endMs: Long get() = startMs + durationMs

    fun sourceAt(projectMs: Long): Long = projectMs - startMs + fromMs
    fun projectAt(sourceMs: Long): Long = sourceMs - fromMs + startMs
    fun contains(projectMs: Long): Boolean = projectMs >= startMs && projectMs < endMs

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("source", source.toJson())
        put("start", startMs)
        put("from", fromMs)
        toMs?.let { put("to", it) }
        put("volume", volume)
        if (crossfades.isNotEmpty()) put("crossfades", JSONObject(crossfades))
        if (voiceover) put("voiceover", true)
        lane?.let { put("lane", it) }
    }

    companion object {
        fun from(o: JSONObject): ProjectAudioClip? {
            val id = o.optString("id").takeIf { it.isNotEmpty() } ?: return null
            val source = o.optJSONObject("source")?.let(ProjectMusic::from) ?: return null
            val from = o.optLong("from").coerceAtLeast(0L)
            return ProjectAudioClip(
                id, source, o.optLong("start").coerceAtLeast(0L), from,
                o.optLong("to").takeIf { it > from },
                o.optDouble("volume", 1.0).takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 1.0,
                o.optJSONObject("crossfades")?.let { values ->
                    values.keys().asSequence().associateWith { values.optBoolean(it) }
                }.orEmpty(),
                o.optBoolean("voiceover"),
                o.optInt("lane", -1).takeIf { it in 0..1000 },
            )
        }
    }
}

/** A project: a montage of pieces of the camera's files. Media never moves — only these references do. */
data class MulticamGroup(
    val id: String,
    val name: String,
    val montage: Multicam,
    val scenario: Scenario = Scenario.CUSTOM,
    val dynamics: Dynamics = Dynamics.EVEN,
    val customMontage: Montage.Custom = Montage.Custom(),
    val cutawayMode: CutawayMode = CutawayMode.ACCENTS,
    val cameraPlans: Map<Int, CameraPlan> = emptyMap(),
) {
    val file: String get() = "${Multicam.GROUP_FILE}:$id"
    val masterId: String get() = "${Multicam.MASTER_ID}:$id"

    companion object {
        fun isCard(file: String): Boolean = file == Multicam.GROUP_FILE || file.startsWith("${Multicam.GROUP_FILE}:")
        fun isMaster(id: String): Boolean = id == Multicam.MASTER_ID || id.startsWith("${Multicam.MASTER_ID}:")
    }
}

data class Project(
    val id: String,
    val name: String,
    val createdMs: Long = System.currentTimeMillis(),
    val scenario: Scenario = Scenario.CUSTOM,
    val dynamics: Dynamics = Dynamics.EVEN,
    val clips: List<ProjectClip> = emptyList(),
    /**
     * The base file (see the plan «Основной файл и перебивки»): its picture and sound are the timeline itself, its
     * clips are never shifted, and the pieces of other files lie on it as cutaways ([ProjectClip.atMs]).
     * null = an ordinary montage, one clip after another.
     */
    val baseFile: String? = null,
    val audioClips: List<ProjectAudioClip> = emptyList(),
    /** The clip list before the last auto montage («отменить авто» in the UI); null when there was none. */
    val previous: List<ProjectClip>? = null,
    /** Clips taken out by hand: an edit of their file must not bring them back (see [resynced]). */
    val hidden: List<ProjectClip> = emptyList(),
    /**
     * The mix of the project itself: kept whether or not a track is picked, so removing music is not resetting the mix.
     * 0 is a real level (music only, or the clips silent), so these are plain values, never null.
     */
    val musicVolume: Double = 1.0,
    /** How loud the video's own sound stays under the music, 0…1 (0 — music only, 1 — as recorded). */
    val videoVolume: Double = ProjectMusic.UNDER_MUSIC,
    val clickVolume: Double = 1.0,
    val multicamGroups: List<MulticamGroup> = emptyList(),
    val customMontage: Montage.Custom = Montage.Custom(),
    val textCues: List<ProjectTextCue> = emptyList(),
    val backgroundColour: Int = 0xff000000.toInt(),
    val frame: ProjectFrame = ProjectFrame(),
    val independentClips: Boolean = false,
    val variantOf: String? = null,
    val videoOverlays: List<ProjectVideoOverlay> = emptyList(),
    val exportWatermark: Boolean = true,
    val endingOffered: Boolean = false,
    val workInMs: Long? = null,
    val workOutMs: Long? = null,
) {
    fun workRange(totalMs: Long): LongRange? {
        val start = workInMs?.coerceIn(0L, totalMs) ?: return null
        val end = workOutMs?.coerceIn(0L, totalMs) ?: return null
        return (start until end).takeUnless(LongRange::isEmpty)
    }

    val usesLocalPieceEdits: Boolean get() = independentClips || variantOf != null
    val audioEndMs: Long get() = audioClips.maxOfOrNull { it.endMs } ?: 0L
    val overlayEndMs: Long get() = videoOverlays.maxOfOrNull { it.endMs } ?: 0L

    fun group(id: String?): MulticamGroup? = multicamGroups.firstOrNull { it.id == id }
    fun groupForCard(file: String): MulticamGroup? = multicamGroups.firstOrNull { it.file == file }
    fun masterFor(group: MulticamGroup): ProjectAudioClip? = audioClips.firstOrNull { it.id == group.masterId }

    fun renderedClips(audition: String? = null): List<ProjectClip> {
        val pictures = clips.flatMap { renderCardFor(it, audition) }
        val base = pictures.flatMap(::splitAtLayerEdges)
        if (audition != null) return base
        return composeVideoOverlays(base, splitExitTransitions(pictures, frame, backgroundColour) + videoOverlays)
    }

    private fun renderCardFor(card: ProjectClip, audition: String?): List<ProjectClip> {
        val group = groupForCard(card.file) ?: return listOf(
            card.copy(videoLayers = card.videoLayers?.takeUnless { it.layout == VideoLayout.FULL }?.withMotion(card.durationMs)),
        )
        val master = masterFor(group) ?: return listOf(card)
        return if (audition == null) {
            var start = master.fromMs
            val sections = card.activeLayoutSections()
            val cameraEdges = group.montage.takes.filter { !it.cutaway && !it.needsReview && it.startMs != null }
                .groupBy { it.camera }.mapValues { (_, takes) -> takes.flatMap { listOfNotNull(it.startMs, it.endMs) } }
            val assignedAngles = (listOfNotNull(card.videoLayers) + sections.map { it.layers })
                .flatMap { it.visibleLayers().mapNotNull(VideoLayer::camera) }.distinct()
            val layoutEdges = (sections.flatMap { listOf(it.fromMs, it.untilMs) } +
                assignedAngles.flatMap { cameraEdges[it].orEmpty() }).distinct()
            val cropEdges = card.shotCrops.groupBy { it.file }.mapValues { (_, crops) ->
                crops.flatMap { listOf(it.fromMs, it.untilMs) }.distinct()
            }
            group.montage.clips(fromMs = master.fromMs, untilMs = master.sourceEndMs).flatMap { shot ->
                val origin = start
                start += shot.durationMs
                if (shot.file == Multicam.GAP_FILE && group.montage.takes.isEmpty()) return@flatMap listOf(shot)
                val edges = (listOf(origin, start) + (layoutEdges + cropEdges[shot.file].orEmpty())
                    .filter { it > origin && it < start }).distinct().sorted()
                edges.zipWithNext().map { (from, until) ->
                    val shotCrop = card.shotCrops.cropFor(shot.file, from, until)?.crop
                    val section = sections.lastOrNull { it.fromMs <= from && from < it.untilMs }
                    val styleStart = section?.fromMs ?: master.fromMs
                    // FULL can override a group layout on this section. The ordinary crop applies to the result.
                    val style = (section?.layers ?: card.videoLayers)?.takeUnless { it.layout == VideoLayout.FULL }
                    val input = if (shot.role == ProjectClip.Role.STILL) 0L else shot.fromMs + from - origin
                    val styleEnd = section?.untilMs ?: master.sourceEndMs
                    val resolved = style?.forMulticam(group.montage, styleStart, from - styleStart)
                        ?.withMotion(styleEnd - styleStart, from - styleStart)
                    shot.copy(muteSource = true, fromMs = input, toMs = input + until - from, montagePlanStart = from == origin,
                        framing = card.framing.copy(crop = shotCrop ?: card.framing.crop),
                        videoLayers = resolved?.let { layout ->
                            if (shotCrop == null || layout.baseFraming.crop != null) layout
                            else layout.copy(baseFraming = layout.baseFraming.copy(crop = shotCrop))
                        })
                }
            }
        } else group.montage.audition(audition, master.fromMs, master.sourceEndMs).map { it.copy(framing = card.framing) }
    }

    internal fun multicamEditingView(id: String): Project? {
        val group = group(id) ?: return null
        val master = masterFor(group) ?: return null
        val card = clips.firstOrNull { it.file == group.file } ?: return null
        return copy(clips = listOf(card), audioClips = listOf(master.copy(startMs = 0L)), multicamGroups = listOf(group), videoOverlays = emptyList(),
            scenario = group.scenario, dynamics = group.dynamics, customMontage = group.customMontage, previous = null)
    }

    fun withGroup(group: MulticamGroup, master: ProjectAudioClip? = null): Project {
        val cameras = group.montage.takes.filterNot { it.cutaway }.map { it.camera }.toSet()
        val updated = group.copy(cameraPlans = group.cameraPlans.filter { (camera, plan) ->
            camera in cameras && plan != CameraPlan()
        })
        val groups = if (group(group.id) == null) multicamGroups + updated
            else multicamGroups.map { if (it.id == group.id) updated else it }
        val audio = if (master == null) audioClips else audioClips.filterNot { it.id == group.masterId } + master
        val cards = if (clips.any { it.file == group.file }) {
            val wasEmpty = group(group.id)?.montage?.takes?.isEmpty() == true
            if (group.montage.takes.isEmpty() || wasEmpty) clips.map { clip ->
                if (clip.file == group.file) clip.copy(videoLayers = null, videoLayoutSections = emptyList(),
                    shotCrops = emptyList()) else clip
            } else clips
        } else clips + ProjectClip(group.file, 0L, master?.durationMs ?: group.montage.durationMs)
        val snapshot = previous.takeIf { cards == clips && (master == null || masterFor(group)?.durationMs == master.durationMs) }
        return copy(clips = cards, audioClips = audio, multicamGroups = groups, previous = snapshot).withMulticamAudio()
    }

    fun withMulticamAudio(): Project {
        if (multicamGroups.isEmpty()) return this
        val byFile = multicamGroups.associateBy { it.file }
        val starts = mutableMapOf<String, Long>()
        var at = 0L
        val arranged = clips.map { clip ->
            val group = byFile[clip.file]
            val master = group?.let(::masterFor)
            val next = if (master == null) clip else clip.copy(toMs = master.durationMs).also { starts[master.id] = at }
            at += next.durationMs
            next
        }
        val lengths = arranged.filter { it.file in byFile }.associate { it.file to it.durationMs }
        return copy(clips = arranged, previous = previous?.map { clip ->
            lengths[clip.file]?.let { clip.copy(toMs = it) } ?: clip
        }, audioClips = audioClips.map { clip ->
            starts[clip.id]?.let { clip.copy(startMs = it, lane = 0) } ?: clip
        })
    }
    /** The cutaways: clips pinned to a moment of the base's own time ([ProjectClip.atMs]). */
    val covers: List<ProjectClip> get() = clips.filter { it.atMs != null }

    /** The clips that run one after another: the timeline of a project without a base. */
    val sequence: List<ProjectClip> get() = clips.filter { it.atMs == null }

    /**
     * The project without that clip (the ✕ on its card). The base goes too when its last clip is gone: nothing would
     * hold the timeline then, and a base without clips is only a name.
     */
    fun without(clip: ProjectClip): Project {
        groupForCard(clip.file)?.let { group ->
            return copy(clips = clips.filterNot { it.file == group.file },
                audioClips = audioClips.filterNot { it.id == group.masterId },
                multicamGroups = multicamGroups.filterNot { it.id == group.id }, previous = null).withMulticamAudio()
        }
        val left = clips.toMutableList().also { it.remove(clip) }
        // The removal is remembered: an edit of that file's pieces must not bring the clip back (see [resynced]).
        return copy(
            clips = left,
            hidden = (hidden + clip).distinct(),
            baseFile = baseFile?.takeIf { base -> left.any { it.file == base } },
        )
    }

    /**
     * The project with [next] as the result of an auto montage: the list before it is kept in [previous] for «отменить
     * авто». The mix, the track and the scenario stay exactly as they are; only the pieces and their undo snapshot move.
     */
    fun autoMontaged(next: List<ProjectClip>): Project {
        if (next.isEmpty()) return this
        val base = montageBase()
        val result = next.filterNot { ProjectBranding.isSpecial(it) }
        val ending = clips.filter { ProjectBranding.isEnding(it) }
        // Keep the original material as the undo point. The generated ending is outside the montage.
        if (result == clips.filterNot { ProjectBranding.isSpecial(it) }) return this
        if (result == base) return copy(clips = base + ending, previous = null)
        return copy(previous = base, clips = result + ending)
    }

    /**
     * The material a new auto montage is built from. Once a montage exists, its result is not material: the snapshot
     * taken before it is. Otherwise every rerun would chop the previous montage's small pieces again and lose the
     * original ranges that undo promises to bring back.
     */
    fun montageBase(): List<ProjectClip> {
        val content = clips.filterNot { ProjectBranding.isSpecial(it) }
        return if (previous != null && content.isNotEmpty() && content.all { it.auto || MulticamGroup.isCard(it.file) })
            previous.filterNot { ProjectBranding.isSpecial(it) } else content
    }

    internal fun montageAroundGroups(track: Montage.Track, seed: Long): List<ProjectClip> = buildList {
        val pending = mutableListOf<ProjectClip>()
        var start = 0L
        fun flush() {
            if (pending.isEmpty()) return
            val length = pending.sumOf { it.durationMs }
            val result = Montage.montage(scenario, dynamics, pending.map { Montage.Source(it) },
                track.copy(offsetMs = start, lengthMs = start + length), seed xor start, preserveDuration = true,
                custom = customMontage)
            addAll(if (result.usedMs == length) result.clips else pending)
            pending.clear()
            start += length
        }
        for (clip in clips) {
            if (MulticamGroup.isCard(clip.file)) {
                flush()
                add(clip)
                start += clip.durationMs
            } else pending += clip
        }
        flush()
    }

    /** «Отменить авто»: the pieces as they were before the last auto montage; one undo, as the plan says. */
    fun undoAutoMontage(): Project = previous?.let { base ->
        val ending = clips.filter { ProjectBranding.isEnding(it) }
        copy(clips = base.filterNot { ProjectBranding.isSpecial(it) } + ending, previous = null)
    } ?: this

    /**
     * A change made by hand after an auto montage invalidates its undo snapshot: restoring the snapshot later would
     * silently throw that hand work away. The «Авто» badges stay, so the origin of the pieces is still visible.
     */
    fun editedByHand(): Project = if (previous == null) this else copy(previous = null)

    /**
     * The project with the clips of the files edited on the phone brought in line with their pieces (the plan §7): the
     * pieces of an edited file are what the project takes of it, put where that file's clips sit in the order. Files
     * nobody edited stay as they are — the camera's marks are not ours to re-read, and an unreachable camera says
     * nothing. A file edited down to nothing leaves the project; a clip taken out by hand stays out ([hidden]); the
     * base goes with its last clip, as everywhere.
     */
    fun resynced(edited: Map<String, List<Highlight>>): Project {
        var next = this
        for ((name, pieces) in edited) {
            val mine = next.clips.filter { it.file == name }
            if (mine.isEmpty()) continue
            // An auto montage is an editorial snapshot, not a live view of the file: replacing its several musical
            // pieces with the file's few marked ranges would silently undo the whole cut. Source edits instead show as
            // stale ranges, and «Авто» can be run again when the user wants the new material.
            if (mine.any { it.auto }) continue
            val wanted = pieces
                .filterNot { piece -> next.hidden.any { it.file == name && it.fromMs == piece.startMs && it.toMs == (piece.endMs ?: piece.startMs) } }
                .map { piece ->
                    val end = piece.endMs ?: piece.startMs
                    val prior = mine.filter { (it.captionId != null || it.videoLayers != null) && it.fromMs < end && it.toMs > piece.startMs }
                        .maxByOrNull { minOf(it.toMs, end) - maxOf(it.fromMs, piece.startMs) }
                    ProjectClip(name, piece.startMs, end, auto = mine.first().auto, role = mine.first().role,
                        captionId = prior?.captionId, framing = prior?.framing ?: ClipFraming(),
                        videoLayers = prior?.videoLayers?.shifted(piece.startMs - prior.fromMs))
                }
            if (mine == wanted) continue
            val at = next.clips.indexOfFirst { it.file == name }
            val left = next.clips.filter { it.file != name }.toMutableList()
            left.addAll(at, wanted)
            next = next.copy(clips = left, baseFile = next.baseFile?.takeIf { base -> left.any { it.file == base } })
        }
        return next
    }

    /**
     * The sequence with the clip at [from] moved to [to] (dragging a card along the strip); cutaways keep their
     * moment, so they stay where they are in [clips].
     */
    fun movedSequence(from: Int, to: Int): Project {
        val seq = sequence.toMutableList()
        if (from !in seq.indices || to !in seq.indices || from == to) return this
        seq.add(to, seq.removeAt(from))
        var i = 0
        return copy(clips = clips.map { if (it.atMs == null) seq[i++] else it })
    }

    /**
     * The clips whose range their file no longer has at all (the file was re-edited on the phone since the clip was
     * put in): the project screen marks them «кусок убран из файла» and drops them on one tap — see the plan §7.
     * A file [pieces] says nothing about is left alone: not knowing is not a reason to call a clip gone.
     */
    fun staleClips(pieces: Map<String, List<Highlight>>): List<ProjectClip> = clips.filter { clip ->
        // A photo is a still, not a range of a file's pieces: it can never be «gone from the file».
        if (clip.role == ProjectClip.Role.STILL || MulticamGroup.isCard(clip.file)) return@filter false
        pieces[clip.file]?.let { parts ->
            parts.none { part -> part.startMs <= clip.fromMs && clip.toMs <= (part.endMs ?: part.startMs) }
        } ?: false
    }

    companion object {
        /** The JSON format the app writes: a field added later is simply absent in older files. */
        const val VERSION = 4

        fun encode(p: Project): String = JSONObject().apply {
            put("version", VERSION)
            put("id", p.id)
            put("name", p.name)
            put("created", p.createdMs)
            if (!p.exportWatermark) put("exportWatermark", false)
            if (p.endingOffered) put("endingOffered", true)
            p.workInMs?.let { put("workIn", it) }
            p.workOutMs?.let { put("workOut", it) }
            if (p.scenario != Scenario.CUSTOM) put("scenario", p.scenario.name)
            if (p.dynamics != Dynamics.EVEN) put("dynamics", p.dynamics.name)
            if (p.customMontage != Montage.Custom()) put("customMontage", customJson(p.customMontage))
            p.baseFile?.let { put("base", it) }
            if (p.multicamGroups.isNotEmpty()) put("multicamGroups", JSONArray().apply {
                p.multicamGroups.forEach { group -> put(JSONObject().put("id", group.id)
                    .put("name", group.name).put("montage", group.montage.toJson())
                    .put("scenario", group.scenario.name).put("dynamics", group.dynamics.name)
                    .put("customMontage", customJson(group.customMontage)).put("cutawayMode", group.cutawayMode.name).apply {
                        if (group.cameraPlans.isNotEmpty()) put("cameraPlans", JSONObject().apply {
                            group.cameraPlans.toSortedMap().forEach { (camera, plan) ->
                                put(camera.toString(), JSONObject().put("role", plan.role.name).put("size", plan.size.name))
                            }
                        })
                    }) }
            })
            put("clips", JSONArray().apply { p.clips.forEach { put(it.toJson()) } })
            put("audioClips", JSONArray().apply { p.audioClips.forEach { put(it.toJson()) } })
            if (p.textCues.isNotEmpty()) put("text", JSONArray().apply { p.textCues.forEach { put(it.toJson()) } })
            if (p.videoOverlays.isNotEmpty()) put("videoOverlays", JSONArray().apply { p.videoOverlays.forEach { put(it.toJson()) } })
            if (p.backgroundColour != 0xff000000.toInt()) put("backgroundColour", p.backgroundColour)
            if (p.frame != ProjectFrame()) put("frame", p.frame.toJson())
            if (p.independentClips) put("independentClips", true)
            p.variantOf?.let { put("variantOf", it) }
            // The mix is the project's own, so it is written whether a track is picked or not.
            put("musicLevel", p.musicVolume)
            put("videoLevel", p.videoVolume)
            put("clickLevel", p.clickVolume)
            p.previous?.let { prev -> put("previous", JSONArray().apply { prev.forEach { put(it.toJson()) } }) }
            if (p.hidden.isNotEmpty()) put("hidden", JSONArray().apply { p.hidden.forEach { put(it.toJson()) } })
        }.toString()

        /** null when the text isn't a project (a broken file): the caller skips it rather than crashing. */
        fun decode(text: String): Project? {
            val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
            val id = o.optString("id").takeIf { it.isNotEmpty() } ?: return null
            val name = o.optString("name").takeIf { it.isNotEmpty() } ?: return null
            val audio = o.optJSONArray("audioClips")
            val decoded = Project(
                id = id,
                name = name,
                createdMs = o.optLong("created", 0L),
                exportWatermark = o.optBoolean("exportWatermark", true),
                endingOffered = o.optBoolean("endingOffered"),
                workInMs = o.optLong("workIn", -1L).takeIf { it >= 0L },
                workOutMs = o.optLong("workOut", -1L).takeIf { it >= 0L },
                scenario = enumOf(o.optString("scenario"), Scenario.CUSTOM),
                dynamics = enumOf(o.optString("dynamics"), Dynamics.EVEN),
                customMontage = readCustom(o.optJSONObject("customMontage")),
                clips = clipsOf(o.optJSONArray("clips")),
                baseFile = o.optString("base").takeIf { it.isNotEmpty() },
                audioClips = audio?.let { a ->
                    (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(ProjectAudioClip::from) }
                }.orEmpty(),
                textCues = o.optJSONArray("text")?.let { a ->
                    (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(ProjectTextCue::from) }
                }.orEmpty(),
                backgroundColour = o.optInt("backgroundColour", 0xff000000.toInt()) or 0xff000000.toInt(),
                frame = ProjectFrame.decode(o.optJSONObject("frame")),
                independentClips = o.optBoolean("independentClips"),
                variantOf = o.optString("variantOf").takeIf { it.isNotBlank() && it != id },
                videoOverlays = o.optJSONArray("videoOverlays")?.let { values ->
                    (0 until values.length()).mapNotNull { values.optJSONObject(it)?.let(ProjectVideoOverlay::from) }
                        .distinctBy { it.id }
                }.orEmpty(),
                previous = o.optJSONArray("previous")?.let(::clipsOf),
                hidden = clipsOf(o.optJSONArray("hidden")),
                musicVolume = levelOf(o, "musicLevel") ?: 1.0,
                videoVolume = levelOf(o, "videoLevel") ?: ProjectMusic.UNDER_MUSIC,
                clickVolume = levelOf(o, "clickLevel") ?: 1.0,
                multicamGroups = o.optJSONArray("multicamGroups")?.let { groups ->
                    (0 until groups.length()).mapNotNull { index ->
                        val item = groups.optJSONObject(index) ?: return@mapNotNull null
                        val key = item.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val montage = item.optJSONObject("montage")?.let(Multicam::from) ?: return@mapNotNull null
                        MulticamGroup(key, item.optString("name"), montage,
                            enumOf(item.optString("scenario"), Scenario.CUSTOM), enumOf(item.optString("dynamics"), Dynamics.EVEN),
                            readCustom(item.optJSONObject("customMontage")),
                            enumOf(item.optString("cutawayMode"), CutawayMode.ACCENTS),
                            item.optJSONObject("cameraPlans")?.let { plans ->
                                plans.keys().asSequence().mapNotNull { name ->
                                    val camera = name.toIntOrNull() ?: return@mapNotNull null
                                    val plan = plans.optJSONObject(name) ?: return@mapNotNull null
                                    camera to CameraPlan(enumOf(plan.optString("role"), CameraRole.AUTO),
                                        enumOf(plan.optString("size"), ShotSize.UNSPECIFIED))
                                }.toMap()
                            }.orEmpty())
                    }.distinctBy { it.id }
                }.orEmpty(),
            )
            val legacy = o.optJSONObject("multicam")?.let(Multicam::from)
            val oldMaster = decoded.audioClips.firstOrNull { it.id == Multicam.MASTER_ID }
            if (decoded.multicamGroups.isEmpty() && legacy != null && oldMaster != null) {
                val group = MulticamGroup("legacy", "", legacy, decoded.scenario, decoded.dynamics)
                val hasCard = decoded.clips.any { it.file == Multicam.GROUP_FILE }
                val clips = if (hasCard) decoded.clips.map { if (it.file == Multicam.GROUP_FILE) it.copy(file = group.file) else it }
                    else listOf(ProjectClip(group.file, 0L, oldMaster.durationMs))
                return decoded.copy(clips = clips,
                    audioClips = decoded.audioClips.map { if (it.id == oldMaster.id) it.copy(id = group.masterId) else
                        it.copy(crossfades = it.crossfades.mapKeys { (id, _) -> if (id == oldMaster.id) group.masterId else id }) },
                    multicamGroups = listOf(group), previous = null,
                    videoVolume = if (!hasCard && decoded.videoVolume == 0.0) ProjectMusic.UNDER_MUSIC
                        else decoded.videoVolume).withMulticamAudio()
            }
            return decoded.withMulticamAudio()
        }

        private fun customJson(custom: Montage.Custom) = JSONObject().put("shotMs", custom.shotMs)
            .put("snapToBeat", custom.snapToBeat).put("alternateOften", custom.alternateOften)

        private fun readCustom(o: JSONObject?) = if (o == null) Montage.Custom() else Montage.Custom(
            o.optLong("shotMs").coerceIn(0L, 10_000L), o.optBoolean("snapToBeat", true), o.optBoolean("alternateOften", true),
        )

        /** A 0…1 level under [key], or null when it is absent or broken (0 is a real level, so it must survive). */
        private fun levelOf(o: JSONObject?, key: String): Double? {
            if (o == null || !o.has(key)) return null
            return o.optDouble(key).takeIf { !it.isNaN() }?.coerceIn(0.0, 1.0)
        }


        private inline fun <reified T : Enum<T>> enumOf(value: String, fallback: T): T =
            enumValues<T>().firstOrNull { it.name == value } ?: fallback

        private fun clipsOf(a: JSONArray?): List<ProjectClip> =
            (0 until (a?.length() ?: 0)).mapNotNull { i -> a?.optJSONObject(i)?.let(ProjectClip::from) }
    }
}
