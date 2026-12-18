package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.container.ContainerAppRecord
import com.example.ui.theme.JetBrainsMonoFamily
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContainerTab(
    vm: KlyvoViewModel,
    onGoToInspector: () -> Unit
) {
    val containers by vm.containers.collectAsStateWithLifecycle()
    val activeId by vm.activeContainerId.collectAsStateWithLifecycle()
    val langCode by vm.i18n.currentLanguageCode.collectAsStateWithLifecycle()
    val rootStatus by vm.rootShell.status.collectAsStateWithLifecycle()
    val launchRuntimeState by vm.launchRuntimeDialogState.collectAsStateWithLifecycle()

    val active = remember(containers, activeId) {
        containers.firstOrNull { it.id == activeId } ?: containers.firstOrNull()
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var showCloneDialog by remember { mutableStateOf(false) }
    var inspectFilesTarget by remember { mutableStateOf<ContainerAppRecord?>(null) }
    var moveCopyTarget by remember { mutableStateOf<ContainerAppRecord?>(null) }
    var exportAppTarget by remember { mutableStateOf<ContainerAppRecord?>(null) }
    var pendingSaveFile by remember { mutableStateOf<File?>(null) }

    val saveArchiveSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val f = pendingSaveFile
        if (uri != null && f != null) vm.exportFileToUri(f, uri)
    }

    val importContainerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importContainerBundle(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        EditorialBand {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${vm.t("cnt_title")} (${containers.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Icon(Icons.Filled.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = vm.t("cnt_subtitle"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                containers.forEach { c ->
                    FilterChip(
                        selected = c.id == active?.id,
                        onClick = { vm.selectContainer(c.id) },
                        label = { Text("${c.name} (${c.apps.size})") }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { showCreateDialog = true },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("create_container_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(vm.t("cnt_new"))
                }
                OutlinedButton(
                    onClick = { importContainerLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("import_container_button")
                ) {
                    Icon(Icons.Filled.FileDownload, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(vm.t("cnt_import_container"))
                }
                if (active != null) {
                    OutlinedButton(onClick = { showCloneDialog = true }, shape = RoundedCornerShape(8.dp)) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(vm.t("cnt_clone"))
                    }
                    OutlinedButton(
                        onClick = {
                            vm.exportContainerBundle(active.id) { file ->
                                pendingSaveFile = file
                                saveArchiveSafLauncher.launch(file.name)
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("export_container_button")
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(vm.t("cnt_export_container"))
                    }
                    if (active.id != "default") {
                        OutlinedButton(onClick = { vm.deleteContainer(active.id) }, shape = RoundedCornerShape(8.dp)) {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(6.dp))
                            Text(vm.t("cnt_delete"))
                        }
                    }
                }
            }
        }

        if (active != null) {
            EditorialPanel(indexLabel = active.isolatedTag) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(active.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(active.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    EditorialTag(text = "${active.isolatedTag} • ${langCode.uppercase()}")
                }
            }

            if (active.apps.isEmpty()) {
                EditorialEmptyState(
                    icon = Icons.Filled.Inventory2,
                    title = vm.t("cnt_empty_apps"),
                    subtitle = vm.t("cnt_empty_tip"),
                    actionLabel = vm.t("pkg_tab_inspect"),
                    onAction = onGoToInspector
                )
            } else {
                active.apps.forEach { app ->
                    val barColor = if (app.isFrozen) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                            Box(
                                modifier = Modifier
                                    .width(5.dp)
                                    .fillMaxHeight()
                                    .background(barColor)
                            )
                            Column(modifier = Modifier.weight(1f).padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(app.appLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            if (app.isFrozen) {
                                                EditorialTag(
                                                    text = vm.t("cnt_frozen_badge"),
                                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                                )
                                            }
                                        }
                                        Text(
                                            app.packageName,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    EditorialTag(text = app.formatName)
                                }
                                Spacer(Modifier.height(8.dp))
                                EditorialSpecRow(
                                    vm.t("pkg_version_name"),
                                    "v${app.versionName} (${app.versionCode}) • #${app.reinstallCount}x"
                                )
                                EditorialSpecRow(
                                    "Pkg / Data",
                                    "${formatBytes(app.packageSizeBytes)} / ${formatBytes(app.dataSizeBytes)}",
                                    showDivider = app.nativeAbis.isNotEmpty()
                                )
                                if (app.nativeAbis.isNotEmpty()) {
                                    EditorialSpecRow("ABIs", app.nativeAbis.joinToString(", "), showDivider = false)
                                }
                                Spacer(Modifier.height(10.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { vm.launchContainerApp(active.id, app.packageName) },
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.testTag("launch_container_app_${app.packageName}")
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text(vm.t("cnt_launch"))
                                    }
                                    OutlinedButton(
                                        onClick = { vm.pinContainerAppShortcut(active, app) },
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Icon(Icons.Filled.AddToHomeScreen, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(vm.t("cnt_shortcut"))
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val others = containers.filter { it.id != active.id }
                                            if (others.isEmpty()) vm.showMessage(vm.t("cnt_no_other_containers"))
                                            else moveCopyTarget = app
                                        },
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Icon(Icons.Filled.DriveFileMove, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(vm.t("cnt_move_copy"))
                                    }
                                    OutlinedButton(
                                        onClick = { exportAppTarget = app },
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Icon(Icons.Filled.Archive, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(vm.t("cnt_export_pkg"))
                                    }
                                    OutlinedButton(onClick = { vm.reinstallInContainer(active.id, app.packageName) }, shape = RoundedCornerShape(8.dp)) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(vm.t("cnt_reinstall_keep"))
                                    }
                                    OutlinedButton(onClick = { vm.toggleContainerAppFreeze(active.id, app.packageName) }, shape = RoundedCornerShape(8.dp)) {
                                        Icon(Icons.Filled.AcUnit, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (app.isFrozen) vm.t("cnt_unfreeze") else vm.t("cnt_freeze"))
                                    }
                                    OutlinedButton(onClick = { inspectFilesTarget = app }, shape = RoundedCornerShape(8.dp)) {
                                        Icon(Icons.Filled.FolderOpen, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(vm.t("cnt_browse_files"))
                                    }
                                    OutlinedButton(onClick = { vm.wipeContainerAppData(active.id, app.packageName) }, shape = RoundedCornerShape(8.dp)) {
                                        Icon(Icons.Filled.CleaningServices, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(vm.t("cnt_wipe_data"))
                                    }
                                    TextButton(onClick = { vm.uninstallFromContainer(active.id, app.packageName) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                        Spacer(Modifier.width(4.dp))
                                        Text(vm.t("cnt_remove"), color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        EditorialBand {
            Text(vm.t("cnt_notice_title"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                vm.t("cnt_notice_body"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(vm.t("cnt_new")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(vm.t("common_name")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text(vm.t("common_description")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.createContainer(name, desc)
                    showCreateDialog = false
                }) { Text(vm.t("common_create")) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text(vm.t("common_cancel")) }
            }
        )
    }

    if (showCloneDialog && active != null) {
        var name by remember { mutableStateOf("${active.name} (2)") }
        AlertDialog(
            onDismissRequest = { showCloneDialog = false },
            title = { Text(vm.t("cnt_clone")) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(vm.t("common_name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.cloneContainer(active.id, name)
                    showCloneDialog = false
                }) { Text(vm.t("common_confirm")) }
            },
            dismissButton = {
                TextButton(onClick = { showCloneDialog = false }) { Text(vm.t("common_cancel")) }
            }
        )
    }

    if (inspectFilesTarget != null) {
        val rec = inspectFilesTarget!!
        val files = remember(rec.appRootPath, rec.updatedAtMs) { vm.listContainerFiles(rec) }
        AlertDialog(
            onDismissRequest = { inspectFilesTarget = null },
            title = { Text("${rec.appLabel} • ${vm.t("cnt_browse_files")}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        rec.appRootPath,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                    files.forEach { f ->
                        val rel = f.relativeToOrNull(File(rec.appRootPath))?.path ?: f.name
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(rel, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                            Text(formatBytes(f.length()), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectFilesTarget = null }) { Text(vm.t("common_close")) }
            }
        )
    }

    if (moveCopyTarget != null && active != null) {
        val others = containers.filter { it.id != active.id }
        ContainerMoveCopyDialog(
            vm = vm,
            sourceContainer = active,
            app = moveCopyTarget!!,
            targetContainers = others,
            onDismiss = { moveCopyTarget = null },
            onConfirm = { targetId, move, includeData ->
                val pkg = moveCopyTarget!!.packageName
                moveCopyTarget = null
                vm.moveOrCopyContainerApp(active.id, targetId, pkg, move, includeData)
            }
        )
    }

    if (exportAppTarget != null && active != null) {
        ContainerExportAppDialog(
            vm = vm,
            container = active,
            app = exportAppTarget!!,
            onDismiss = { exportAppTarget = null },
            onSaveToSaf = { file ->
                pendingSaveFile = file
                saveArchiveSafLauncher.launch(file.name)
            },
            onShare = { file -> vm.shareFile(file) }
        )
    }

    if (launchRuntimeState != null) {
        val res = launchRuntimeState!!
        val matchedContainer = containers.firstOrNull { c -> c.apps.any { it.packageName == res.record.packageName } } ?: active
        ContainerRuntimeDialog(
            vm = vm,
            result = res,
            container = matchedContainer,
            isRooted = rootStatus.isRooted,
            onDismiss = { vm.dismissLaunchRuntimeDialog() },
            onOpenExport = { rec -> exportAppTarget = rec }
        )
    }
}
