package app.goultra.transfer.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.goultra.transfer.camera.BeatGrid
import app.goultra.transfer.camera.CutawayMode
import app.goultra.transfer.camera.CameraPlan
import app.goultra.transfer.camera.CameraRole
import app.goultra.transfer.camera.ShotSize
import app.goultra.transfer.camera.Dynamics
import app.goultra.transfer.camera.Project
import app.goultra.transfer.camera.MulticamGroup
import app.goultra.transfer.camera.Montage
import app.goultra.transfer.camera.Scenario

@Composable
private fun CustomMontageDialog(initial: Montage.Custom, multicam: Boolean, onDismiss: () -> Unit,
                                onApply: (Montage.Custom) -> Unit) {
    var draft by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Настроить свой монтаж", "Custom montage settings")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("Длина плана", "Shot length"))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (seconds in listOf(0, 1, 2, 3, 5, 8)) {
                        FilterChip(draft.shotMs == seconds * 1_000L, { draft = draft.copy(shotMs = seconds * 1_000L) },
                            label = { Text(if (seconds == 0) tr("Авто", "Auto") else tr("%s с", "%s s").format(seconds)) })
                    }
                }
                Text(tr("Привязка склеек", "Cut alignment"))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(draft.snapToBeat, { draft = draft.copy(snapToBeat = true) },
                        label = { Text(tr("По битам", "By beat")) })
                    FilterChip(!draft.snapToBeat, { draft = draft.copy(snapToBeat = false) },
                        label = { Text(tr("По времени", "By time")) })
                }
                if (multicam) {
                    Text(tr("Смена ракурсов", "Angle changes"))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(draft.alternateOften, { draft = draft.copy(alternateOften = true) },
                            label = { Text(tr("Чаще", "More often")) })
                        FilterChip(!draft.alternateOften, { draft = draft.copy(alternateOften = false) },
                            label = { Text(tr("Реже", "Less often")) })
                    }
                }
            }
        },
        confirmButton = { TextButton({ onApply(draft) }) { Text(tr("Применить", "Apply")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Отмена", "Cancel")) } },
    )
}

/** The auto montage's own sheet: what kind of film it is, how it is paced, and one button that cuts the material. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MontageSheet(vm: CameraController, project: Project, groupId: String?, onDismiss: () -> Unit) {
    val blocked = project.baseFile != null || project.covers.isNotEmpty()
    val empty = if (groupId == null) project.clips.none { !MulticamGroup.isCard(it.file) } else project.clips.isEmpty()
    val running = vm.montageRunning
    val soundtrack = project.audioClips.filter { groupId != null || !MulticamGroup.isMaster(it.id) }
    val music = soundtrack.map { it.source }
    val gridReady = music.any { it.beats.isNotEmpty() }
    val unsure = music.any { it.beats.isNotEmpty() && it.gridConfidence < 0.20 && it.gridVersion >= BeatGrid.ANALYSIS_VERSION }
    val usesAnalysis = Montage.usesMusicalTiming(project.scenario, project.customMontage)
    val musicFailed = music.any { it.uri in vm.musicFailed && (usesAnalysis || it.lengthMs <= 0L) }
    val musicPending = music.any { it.lengthMs <= 0L || usesAnalysis && it.uri in vm.musicAnalysing } || musicFailed
    val targetMs = soundtrack.maxOfOrNull { it.endMs } ?: 0L
    val musicTooShort = music.isNotEmpty() && targetMs == 0L
    val group = project.group(groupId)
    val master = group?.let(project::masterFor)
    var confirmBuild by remember { mutableStateOf(false) }
    var confirmUndo by remember { mutableStateOf(false) }
    var customOpen by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 26.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.ContentCut, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Автомонтаж", "Auto montage"), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                tr("Сценарий", "Scenario"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Scenario.entries.forEach { scenario ->
                    FilterChip(
                        selected = project.scenario == scenario,
                        onClick = { vm.setProjectStyle(scenario, project.dynamics, groupId) },
                        label = { Text(scenarioLabel(scenario)) },
                    )
                }
            }
            Text(
                scenarioHint(project.scenario),
                Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (project.scenario == Scenario.CUSTOM) TextButton({ customOpen = true }) {
                Text(tr("Настроить свой монтаж", "Custom montage settings"))
            }
            Text(
                tr("Динамика", "Dynamics"),
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Dynamics.entries.forEach { dynamics ->
                    FilterChip(
                        selected = project.dynamics == dynamics,
                        onClick = { vm.setProjectStyle(project.scenario, dynamics, groupId) },
                        label = { Text(dynamicsLabel(dynamics)) },
                    )
                }
            }
            if (group != null) {
                CameraPlanPicker(group) { camera, plan -> vm.setCameraPlan(group.id, camera, plan) }
                CutawayModePicker(group.cutawayMode) { vm.setCutawayMode(group.id, it) }
            }
            Text(
                when {
                    blocked -> tr(
                        "Для проекта с основой АВТО будет отдельным шагом",
                        "For a project with a base file the auto montage is a separate step",
                    )
                    empty -> tr("Сначала добавьте файлы в проект", "Add files to the project first")
                    musicPending -> if (musicFailed) {
                        tr("Не удалось определить длительность трека", "The track's length could not be read")
                    } else {
                        tr("Анализируем трек — монтаж начнётся после", "Analysing the track — the montage waits")
                    }
                    musicTooShort -> tr(
                        "В выбранной части трека нет длительности",
                        "The chosen part of the track has no length",
                    )
                    !gridReady && music.isNotEmpty() -> tr(
                        "Сетка не найдена — нарежем ровными слотами",
                        "No grid was found — the pieces will be even",
                    )
                    music.isEmpty() -> tr(
                        "Без музыки нарезка переставит и укоротит куски, но не изменит их содержимое",
                        "Without music the montage regroups and trims the pieces but does not change what they show",
                    )
                    unsure -> tr(
                        "Бит найден неуверенно — проверьте сетку в «Темпе»",
                        "The beat is unsure — check the grid in Tempo",
                    )
                    else -> tr(
                        "Длинные файлы будут нарезаны по музыке",
                        "The long files will be cut into musical pieces",
                    )
                },
                Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = if (blocked || empty || musicPending || musicTooShort) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (targetMs > 0L && !musicPending && !musicTooShort) {
                Text(
                    tr(
                        "Длительность ролика: по музыке — %s",
                        "Film length: the music — %s",
                    ).format(formatDuration((targetMs / 1000L).toInt())),
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                dynamicsHint(project.dynamics),
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (group != null && master != null) {
                val montage = group.montage
                val angleCount = remember(montage.takes, master.fromMs, master.sourceEndMs) {
                    montage.takes.filter { take ->
                        !take.cutaway && !take.needsReview && take.lengthMs > 0L &&
                            take.startMs?.let { it < master.sourceEndMs && it + take.lengthMs > master.fromMs } == true
                    }.distinctBy { it.camera }.size
                }
                val libraryCount = remember(montage.takes) { montage.takes.filter { it.cutaway }.distinctBy { it.file }.size }
                val unfilled = remember(montage, master.fromMs, master.sourceEndMs) {
                    montage.unfilledVideoMs(master.fromMs, master.sourceEndMs, manualOnly = true)
                }
                Text(tr("Доступно ракурсов: %s · Файлов перебивок: %s", "Available angles: %s · Cutaway files: %s")
                    .format(angleCount, libraryCount), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                if (unfilled > 0L) Text(tr("Без ракурса или ручной вставки: %s", "Without an angle or manual insert: %s")
                    .format(cutawayTime(unfilled)), style = MaterialTheme.typography.bodySmall)
            } else if (groupId == null && !empty && !blocked) {
                val sources = remember(project.clips, project.previous) {
                    project.montageBase().filterNot { MulticamGroup.isCard(it.file) }
                }
                Text(tr("Исходные фрагменты: %s · %s", "Source pieces: %s · %s")
                    .format(sources.size, formatDuration((sources.sumOf { it.durationMs } / 1000L).toInt())),
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(
                onClick = { confirmBuild = true },
                enabled = !running && !blocked && !empty && !musicPending && !musicTooShort,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (running) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Читаем кадры…", "Reading frames…"))
                } else {
                    Icon(Icons.Filled.ContentCut, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Собрать монтаж", "Build the montage"))
                }
            }
            if (project.previous != null && !running) {
                TextButton({ confirmUndo = true }, Modifier.fillMaxWidth().padding(top = 2.dp)) {
                    Text(tr("Вернуть куски до автомонтажа", "Restore pre-montage clips"))
                }
            }
            vm.montageNote?.let { note ->
                Text(
                    note.text,
                    Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
    if (customOpen) CustomMontageDialog(project.customMontage, groupId != null, onDismiss = { customOpen = false }) {
        vm.setCustomMontage(it, groupId)
        customOpen = false
    }
    if (confirmBuild) {
        AlertDialog(
            onDismissRequest = { confirmBuild = false },
            title = {
                Text(
                    if (groupId != null) {
                        tr("Пересобрать мультикам?", "Rebuild the multicam montage?")
                    } else if (project.previous != null) {
                        tr("Пересобрать монтаж?", "Rebuild the montage?")
                    } else {
                        tr("Собрать монтаж?", "Build the montage?")
                    },
                )
            },
            text = {
                Text(
                    if (groupId != null) {
                        tr(
                            "Автомонтаж обновит выбор ракурсов внутри мультикама. Ручные склейки и клипы вокруг него сохранятся.",
                            "Auto montage updates angles inside the multicam group and keeps manual cuts and surrounding clips.",
                        )
                    } else if (project.previous != null) {
                        tr(
                            "Текущий автомонтаж будет заменён. Можно будет вернуть куски, которые были до первого автомонтажа.",
                            "This replaces the current montage. You can restore the clips from before the first auto montage.",
                        )
                    } else {
                        tr(
                            "Текущая последовательность будет заменена. Куски можно будет вернуть в состояние до автомонтажа.",
                            "This replaces the current sequence. You can restore the clips as they were before auto montage.",
                        )
                    },
                )
            },
            confirmButton = {
                TextButton({
                    confirmBuild = false
                    vm.autoMontage(groupId)
                }) { Text(tr("Собрать", "Build")) }
            },
            dismissButton = {
                TextButton({ confirmBuild = false }) { Text(tr("Не сейчас", "Not now")) }
            },
        )
    }
    if (confirmUndo) {
        AlertDialog(
            onDismissRequest = { confirmUndo = false },
            title = { Text(tr("Вернуть куски до автомонтажа?", "Restore pre-montage clips?")) },
            text = {
                Text(
                    tr(
                        "Вернуть куски, которые были до автомонтажа?",
                        "Restore the pieces that were there before the auto montage?",
                    ),
                )
            },
            confirmButton = {
                TextButton({
                    confirmUndo = false
                    vm.undoAutoMontage()
                }) { Text(tr("Вернуть", "Restore")) }
            },
            dismissButton = {
                TextButton({ confirmUndo = false }) { Text(tr("Оставить", "Keep it")) }
            },
        )
    }
}

@Composable
private fun CameraPlanPicker(group: MulticamGroup, onSelect: (Int, CameraPlan) -> Unit) {
    val cameras = remember(group.montage.takes) {
        group.montage.takes.filterNot { it.cutaway }.map { it.camera }.distinct().sorted()
    }
    if (cameras.isEmpty()) return
    var expanded by remember(group.id) { mutableStateOf(false) }
    val primary = cameras.firstOrNull { group.cameraPlans[it]?.role == CameraRole.PRIMARY }
    TextButton({ expanded = !expanded }) {
        Text(if (primary == null) tr("Роли камер", "Camera roles")
            else tr("Роли камер · основная %s", "Camera roles · main %s").format(primary))
    }
    if (expanded) {
        for (camera in cameras) androidx.compose.runtime.key(camera) {
            val plan = group.cameraPlans[camera] ?: CameraPlan()
            Text(tr("Камера %s", "Camera %s").format(camera), style = MaterialTheme.typography.labelLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CameraPlanMenu(plan.role, CameraRole.entries, ::cameraRoleLabel, ::cameraRoleHint, Modifier.weight(1f)) {
                    onSelect(camera, plan.copy(role = it))
                }
                CameraPlanMenu(plan.size, ShotSize.entries, ::shotSizeLabel, ::shotSizeHint, Modifier.weight(1f)) {
                    onSelect(camera, plan.copy(size = it))
                }
            }
        }
        Text(tr("Роль определяет, когда включать камеру. Крупность помогает выбрать подходящий кадр среди доступных.",
            "The role controls when an angle is used. Shot size helps pick among the available angles."),
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun <T> CameraPlanMenu(current: T, options: List<T>, label: (T) -> String, hint: (T) -> String, modifier: Modifier,
                               onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton({ open = true }) { Text(label(current) + " ▾") }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            for (option in options) DropdownMenuItem(text = {
                Column(Modifier.width(232.dp).padding(vertical = 4.dp)) {
                    Text(label(option), style = MaterialTheme.typography.bodyMedium)
                    Text(hint(option), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }, onClick = {
                onSelect(option)
                open = false
            })
        }
    }
}

private fun cameraRoleLabel(role: CameraRole): String = when (role) {
    CameraRole.AUTO -> tr("Авто", "Auto")
    CameraRole.PRIMARY -> tr("Основная", "Main")
    CameraRole.BACKUP -> tr("Подстраховка", "Backup")
    CameraRole.ACCENT -> tr("Для акцентов", "For accents")
}

private fun cameraRoleHint(role: CameraRole): String = when (role) {
    CameraRole.AUTO -> tr("Обычный ракурс. Уступает основной камере.", "A regular angle. The main camera takes priority.")
    CameraRole.PRIMARY -> tr("Держит длинный план, пока есть запись с этой камеры.", "Holds the shot while this angle has footage.")
    CameraRole.BACKUP -> tr("Подхватывает, когда основные и обычные ракурсы недоступны.", "Takes over when main and regular angles are unavailable.")
    CameraRole.ACCENT -> tr("Коротко включается на дропе, если есть синхронный кадр.", "Briefly takes the shot at a drop when synced footage is available.")
}

private fun shotSizeLabel(size: ShotSize): String = when (size) {
    ShotSize.UNSPECIFIED -> tr("Любой план", "Any shot size")
    ShotSize.WIDE -> tr("Общий", "Wide")
    ShotSize.MEDIUM -> tr("Средний", "Medium")
    ShotSize.CLOSE -> tr("Крупный", "Close-up")
}

private fun shotSizeHint(size: ShotSize): String = when (size) {
    ShotSize.UNSPECIFIED -> tr("Крупность этой камеры неизвестна.", "This angle has no specified shot size.")
    ShotSize.WIDE -> tr("Вся сцена или группа. Помогает показать, где всё происходит.", "The whole stage or group. Helps establish the space.")
    ShotSize.MEDIUM -> tr("Исполнитель или часть сцены. Видны движение и окружение.", "A performer or part of the stage. Shows action and context.")
    ShotSize.CLOSE -> tr("Лицо, руки или инструмент. Приоритет среди акцентных ракурсов на дропе.",
        "A face, hands, or an instrument. Preferred among accent angles at a drop.")
}

@Composable
private fun CutawayModePicker(mode: CutawayMode, onSelect: (CutawayMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Перебивки", "Cutaways"), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Box {
            TextButton({ expanded = true }) { Text(cutawayModeLabel(mode) + " ▾") }
            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                CutawayMode.entries.forEach { option ->
                    DropdownMenuItem(text = { Text(cutawayModeLabel(option)) }, onClick = {
                        expanded = false
                        onSelect(option)
                    })
                }
            }
        }
    }
}

@Composable
private fun cutawayModeLabel(mode: CutawayMode): String = when (mode) {
    CutawayMode.ACCENTS -> tr("Акценты", "Accents")
    CutawayMode.FILL_GAPS -> tr("Заполнять пропуски", "Fill gaps")
    CutawayMode.MANUAL -> tr("Только вручную", "Manual only")
}

/** The six scenarios as the phone's interface names them. */
@Composable
private fun scenarioLabel(scenario: Scenario): String = when (scenario) {
    Scenario.TRAVEL -> tr("Путешествие", "Travel")
    Scenario.MUSIC -> tr("Музыкальный клип", "Music video")
    Scenario.ACTION -> tr("Экшн", "Action")
    Scenario.VLOG -> tr("Влог", "Vlog")
    Scenario.SLIDESHOW -> tr("Слайдшоу", "Slideshow")
    Scenario.TIMELAPSE -> tr("Таймлапс", "Timelapse")
    Scenario.CUSTOM -> tr("Свой", "Custom")
}

/** The five dynamics ([Dynamics.SHUFFLE] is the plan's «шаффл»). */
@Composable
private fun dynamicsLabel(dynamics: Dynamics): String = when (dynamics) {
    Dynamics.EVEN -> tr("Ровный", "Even")
    Dynamics.RHYTHMIC -> tr("Ритмичный", "Rhythmic")
    Dynamics.DYNAMIC -> tr("Динамичный", "Dynamic")
    Dynamics.MOOD -> tr("Настроение", "Mood")
    Dynamics.SHUFFLE -> tr("Шаффл", "Shuffle")
}

/** What each scenario does to the cutting, in the words of this build rather than a promise about the footage. */
@Composable
private fun scenarioHint(scenario: Scenario): String = when (scenario) {
    Scenario.TRAVEL -> tr(
        "Средние и длинные планы: спокойная смена мест без частых склеек",
        "Medium and long shots: calm changes of place without rapid cuts",
    )
    Scenario.MUSIC -> tr(
        "Ритм трека и его громкие места ведут нарезку и выбор кусков",
        "The track's rhythm and loud passages lead the cutting and the choice of pieces",
    )
    Scenario.ACTION -> tr(
        "Короткие серии в энергичных местах и передышки между ними",
        "Short bursts where the track is energetic, with breathing room between them",
    )
    Scenario.VLOG -> tr(
        "Длинные фрагменты и редкие склейки: видно, что происходит",
        "Longer fragments and rarer cuts: you can see what is happening",
    )
    Scenario.SLIDESHOW -> tr(
        "Фотографии и кадры держатся дольше, чтобы их успели рассмотреть",
        "Photos and shots stay longer so they can be looked at",
    )
    Scenario.TIMELAPSE -> tr(
        "Подвижная нарезка с короткими планами, но без сплошного мелькания",
        "A lively cut with short shots, but not a solid flicker",
    )
    Scenario.CUSTOM -> tr(
        "Сбалансированный вариант без сильного уклона в короткие или длинные планы",
        "A balanced cut without a strong bias towards short or long shots",
    )
}

/** The per-value explanation under the dynamics chips. */
@Composable
private fun dynamicsHint(dynamics: Dynamics): String = when (dynamics) {
    Dynamics.EVEN -> tr(
        "Спокойный шаг из 8–12 долей с небольшим разнообразием",
        "A steady 8–12-beat step with a little variety",
    )
    Dynamics.RHYTHMIC -> tr(
        "Чаще 4–8 долей; две доли только как редкий акцент",
        "Mostly 4–8 beats; two beats only as an occasional accent",
    )
    Dynamics.DYNAMIC -> tr(
        "Длиннее в спокойных местах, короче перед дропом и длинная передышка после",
        "Longer in quiet places, shorter before a drop, then a long breath after it",
    )
    Dynamics.MOOD -> tr(
        "Длинные планы по 8–16 долей: важнее настроение, чем частый ритм",
        "Long 8–16-beat shots: mood matters more than a quick rhythm",
    )
    Dynamics.SHUFFLE -> tr(
        "Меняет порядок и длину от запуска к запуску, сохраняя передышки",
        "Changes order and length from run to run while keeping breathing room",
    )
}
