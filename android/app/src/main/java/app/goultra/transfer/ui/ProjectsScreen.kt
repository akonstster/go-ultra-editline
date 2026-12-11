package app.goultra.transfer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.goultra.transfer.camera.Project

/**
 * The «Проекты» tab: the montage projects of this phone. A project is a small list of references to the camera's files
 * (see `memory-bank/projects-plan.md`), so this list is all there is to keep — the media stays where it was shot.
 * The project screen itself (pieces, music, the beat grid, export) arrives in P1.
 */
@Composable
fun ProjectsTab(vm: CameraController) {
    LaunchedEffect(Unit) { vm.reloadProjects() }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Project?>(null) }
    var deleting by remember { mutableStateOf<Project?>(null) }
    var settings by remember { mutableStateOf<Project?>(null) }
    var variants by remember { mutableStateOf<Project?>(null) }

    Box(Modifier.fillMaxSize()) {
        if (vm.rootProjects.isEmpty()) {
            Text(
                tr("Проектов пока нет", "No projects yet"),
                Modifier.align(Alignment.Center).padding(32.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(vm.rootProjects, key = { it.id }) { p ->
                    ProjectCard(p, onOpen = { vm.showProject(p) }, onRename = { renaming = p },
                        onSettings = { settings = p }, onVariants = { variants = p }, onDelete = { deleting = p })
                }
            }
        }
        FloatingActionButton({ creating = true }, Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            Icon(Icons.Filled.Add, tr("Новый проект", "New project"))
        }
    }
    settings?.let { project ->
        ProjectFrameDialog(project.frame, project.backgroundColour, project.exportWatermark, save = { frame, colour, watermark ->
            vm.setProjectFrame(frame, colour, watermark, project.id)
            settings = null
        }, close = { settings = null })
    }
    variants?.let { project -> ProjectVariantsDialog(vm, project) { variants = null } }

    // Creating and renaming share one dialog: only the title and the button differ.
    val editing = renaming
    if (creating || editing != null) {
        NameDialog(
            title = if (editing == null) tr("Новый проект", "New project") else tr("Переименовать", "Rename"),
            confirm = if (editing == null) tr("Создать", "Create") else tr("Готово", "Done"),
            initial = editing?.name.orEmpty(),
            onDismiss = { creating = false; renaming = null },
            onDone = { name ->
                if (editing == null) vm.showProject(vm.createProject(name)) else vm.renameProject(editing, name)
                creating = false
                renaming = null
            },
        )
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            icon = { Icon(Icons.Filled.Delete, null) },
            title = { Text(tr("Удалить проект?", "Delete the project?")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (vm.projectVariants(p).isNotEmpty()) Text(tr(
                        "Будут удалены основной монтаж и все его варианты.",
                        "The main edit and all its variants will be deleted.",
                    ))
                    Text(tr(
                        "Проект — это только список ссылок: сами файлы остаются на камере и на телефоне, ничего не удаляется.",
                        "A project is only a list of references: the files themselves stay on the camera and on the phone — nothing is deleted.",
                    ))
                }
            },
            confirmButton = {
                TextButton(
                    { vm.deleteProject(p); deleting = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(tr("Удалить", "Delete")) }
            },
            dismissButton = { TextButton({ deleting = null }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}

@Composable
internal fun ProjectVariantsDialog(vm: CameraController, current: Project, onClose: () -> Unit) {
    val root = vm.projectRoot(current)
    val variants = vm.projectVariants(root)
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Project?>(null) }
    var deleting by remember { mutableStateOf<Project?>(null) }
    val renamed = renaming
    val deleted = deleting
    when {
        creating || renamed != null -> {
            val firstFreeName = generateSequence(1) { it + 1 }.map { tr("Вариант %s", "Variant %s").format(it) }
                .first { name -> variants.none { it.name == name } }
            NameDialog(
                title = if (creating) tr("Новый вариант", "New variant") else tr("Переименовать", "Rename"),
                confirm = if (creating) tr("Создать", "Create") else tr("Готово", "Done"),
                initial = renamed?.name ?: firstFreeName,
                label = tr("Название варианта", "Variant name"),
                onDismiss = { creating = false; renaming = null },
                onDone = { name ->
                    if (renamed == null) {
                        onClose()
                        vm.createProjectVariant(current, name)
                    } else {
                        vm.renameProject(renamed, name)
                        renaming = null
                    }
                },
            )
        }
        deleted != null -> AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(tr("Удалить вариант?", "Delete variant?")) },
            text = { Text(deleted.name) },
            confirmButton = {
                TextButton({
                    deleting = null
                    if (deleted.id == current.id) onClose()
                    vm.deleteProject(deleted)
                }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text(tr("Удалить", "Delete"))
                }
            },
            dismissButton = { TextButton({ deleting = null }) { Text(tr("Отмена", "Cancel")) } },
        )
        else -> AlertDialog(
            onDismissRequest = onClose,
            title = { Text(tr("Варианты монтажа", "Edit variants")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Новый вариант начинается с открытого монтажа. Его правки сохраняются отдельно, исходные файлы общие.",
                        "A new variant starts from the open edit. Its changes are saved separately and source files are shared."))
                    LazyColumn(Modifier.heightIn(max = 300.dp)) {
                        items(listOf(root) + variants, key = { it.id }) { item ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton({
                                    onClose()
                                    if (item.id != current.id || vm.seenProject?.id != item.id) vm.showProject(item)
                                }, Modifier.weight(1f)) {
                                    if (item.id == current.id) Icon(Icons.Filled.Check, null, Modifier.padding(end = 6.dp))
                                    Text(if (item.id == root.id) tr("Основной монтаж", "Main edit") else item.name,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (item.id != root.id) {
                                    IconButton({ renaming = item }) { Icon(Icons.Filled.Edit, tr("Переименовать", "Rename")) }
                                    IconButton({ deleting = item }) { Icon(Icons.Filled.Delete, tr("Удалить", "Delete")) }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ creating = true }) { Text(tr("Новый вариант", "New variant")) } },
            dismissButton = { TextButton(onClose) { Text(tr("Закрыть", "Close")) } },
        )
    }
}

/** One project in the list: its name, what it holds today, and the two things that don't need the project screen. */
@Composable
private fun ProjectCard(p: Project, onOpen: () -> Unit, onRename: () -> Unit, onSettings: () -> Unit,
                        onVariants: () -> Unit, onDelete: () -> Unit) {
    val seconds = (p.clips.sumOf { it.durationMs } / 1000).toInt()
    var menu by remember { mutableStateOf(false) }
    Surface(
        tonalElevation = 2.dp,
        shape = MaterialTheme.shapes.medium,
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    tr("%s кусков", "%s clips").format(p.clips.size) + " · " + formatDuration(seconds),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Filled.Edit, tr("Редактировать проект", "Edit project")) }
                ProjectEditMenu(menu, { menu = false }, onRename, onSettings, onVariants)
            }
            IconButton(onDelete) { Icon(Icons.Filled.Delete, tr("Удалить проект?", "Delete the project?")) }
        }
    }
}

@Composable
internal fun ProjectEditMenu(open: Boolean, onClose: () -> Unit, onRename: () -> Unit,
                             onSettings: () -> Unit, onVariants: (() -> Unit)?) {
    DropdownMenu(open, onClose) {
        DropdownMenuItem(text = { Text(tr("Переименовать", "Rename")) }, onClick = { onClose(); onRename() })
        DropdownMenuItem(text = { Text(tr("Настройки проекта", "Project settings")) }, onClick = { onClose(); onSettings() })
        DropdownMenuItem(text = { Text(tr("Варианты монтажа", "Edit variants")) }, enabled = onVariants != null,
            onClick = { onClose(); onVariants?.invoke() })
    }
}

/** The name of a project, for creating and for renaming; an empty name keeps the buttons off. */
@Composable
internal fun NameDialog(title: String, confirm: String, initial: String,
                        label: String = tr("Название проекта", "Project name"), onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(label) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton({ if (name.isNotBlank()) onDone(name) }, enabled = name.isNotBlank()) { Text(confirm) }
        },
        dismissButton = { TextButton(onDismiss) { Text(tr("Отмена", "Cancel")) } },
    )
}
