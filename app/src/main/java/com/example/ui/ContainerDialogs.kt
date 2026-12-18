package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.container.ContainerAppRecord
import com.example.container.ContainerLaunchResult
import com.example.container.KlyvoContainer
import com.example.pkg.PackageFormat
import com.example.ui.theme.JetBrainsMonoFamily
import java.io.File

@Composable
fun ContainerTargetPickerDialog(
    vm: KlyvoViewModel,
    containers: List<KlyvoContainer>,
    showKeepDataToggle: Boolean,
    onDismiss: () -> Unit,
    onSelect: (containerId: String, keepData: Boolean) -> Unit
) {
    var keepData by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(vm.t("cnt_pick_target")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showKeepDataToggle) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { keepData = !keepData },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = keepData, onCheckedChange = { keepData = it })
                        Text(vm.t("cnt_keep_data"), style = MaterialTheme.typography.bodySmall)
                    }
                }
                containers.forEach { c ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(c.id, keepData) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(c.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("${c.isolatedTag} • ${c.apps.size}", style = MaterialTheme.typography.labelSmall)
                            }
                            Icon(Icons.Filled.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(vm.t("common_cancel")) }
        }
    )
}

@Composable
fun ContainerMoveCopyDialog(
    vm: KlyvoViewModel,
    sourceContainer: KlyvoContainer,
    app: ContainerAppRecord,
    targetContainers: List<KlyvoContainer>,
    onDismiss: () -> Unit,
    onConfirm: (targetContainerId: String, move: Boolean, includeData: Boolean) -> Unit
) {
    var moveMode by remember { mutableStateOf(true) }
    var includeData by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${vm.t("cnt_move_app_title")} • ${app.appLabel}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "${sourceContainer.name} (${sourceContainer.isolatedTag})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = moveMode,
                        onClick = { moveMode = true },
                        label = { Text(vm.t("cnt_move_mode")) }
                    )
                    FilterChip(
                        selected = !moveMode,
                        onClick = { moveMode = false },
                        label = { Text(vm.t("cnt_copy_mode")) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(vm.t("cnt_include_data"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = includeData, onCheckedChange = { includeData = it })
                }
                Spacer(Modifier.height(4.dp))
                targetContainers.forEach { target ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onConfirm(target.id, moveMode, includeData) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(target.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("${target.isolatedTag} • ${target.apps.size}", style = MaterialTheme.typography.labelSmall)
                            }
                            Icon(Icons.Filled.DriveFileMove, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(vm.t("common_cancel")) } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContainerExportAppDialog(
    vm: KlyvoViewModel,
    container: KlyvoContainer,
    app: ContainerAppRecord,
    onDismiss: () -> Unit,
    onSaveToSaf: (File) -> Unit,
    onShare: (File) -> Unit
) {
    val defaultFmt = remember(app) {
        PackageFormat.entries.firstOrNull {
            it.displayName.equals(app.formatName, ignoreCase = true) ||
                app.primaryStagedFile.endsWith(".${it.extension}", ignoreCase = true)
        } ?: PackageFormat.APKS
    }
    var selectedFmt by remember { mutableStateOf(defaultFmt) }
    var includeData by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${vm.t("cnt_export_app_title")} • ${app.appLabel}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(vm.t("cnt_export_format"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PackageFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = selectedFmt == fmt,
                            onClick = { selectedFmt = fmt },
                            label = { Text("${fmt.displayName} (.${fmt.extension})") }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (includeData) vm.t("cnt_export_include_data") else vm.t("cnt_export_exclude_data"),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Switch(checked = includeData, onCheckedChange = { includeData = it })
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        vm.exportContainerAppWithOptions(container.id, app.packageName, selectedFmt, includeData, onShare)
                    },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(vm.t("pkg_share"))
                }
                Button(
                    onClick = {
                        onDismiss()
                        vm.exportContainerAppWithOptions(container.id, app.packageName, selectedFmt, includeData, onSaveToSaf)
                    },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Filled.SaveAlt, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(vm.t("pkg_save_files"))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(vm.t("common_cancel")) } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContainerRuntimeDialog(
    vm: KlyvoViewModel,
    result: ContainerLaunchResult,
    container: KlyvoContainer?,
    isRooted: Boolean,
    onDismiss: () -> Unit,
    onOpenExport: (ContainerAppRecord) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${vm.t("cnt_runtime_title")} • ${result.record.appLabel}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EditorialSpecRow(vm.t("pkg_bundle_id"), result.record.packageName)
                EditorialSpecRow(vm.t("cnt_title"), "${result.containerName} (${result.isolatedTag})")
                EditorialSpecRow(vm.t("cnt_launch_count"), "${result.launchCount}")
                EditorialSpecRow(
                    vm.t("cnt_host_installed"),
                    if (result.hostInstalled) vm.t("cnt_host_yes") else vm.t("cnt_host_no")
                )
                EditorialSpecRow(
                    vm.t("cnt_sandbox_dirs"),
                    result.sandboxSubdirs.entries.joinToString(" • ") { "${it.key}:${it.value}" },
                    showDivider = false
                )
                Spacer(Modifier.height(4.dp))
                result.launchEnvSummary.forEach { (k, v) ->
                    Text(
                        "$k=$v",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (container != null) {
                        OutlinedButton(
                            onClick = { vm.pinContainerAppShortcut(container, result.record) },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Filled.AddToHomeScreen, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(vm.t("cnt_shortcut"))
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenExport(result.record)
                        },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Filled.Archive, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(vm.t("cnt_export_pkg"))
                    }
                    if (isRooted && container != null) {
                        Button(
                            onClick = { vm.installContainerAppWithRootAndLaunch(result.record, container.id) },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Filled.Terminal, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(vm.t("cnt_root_install_launch"))
                        }
                    } else if (result.hostInstalled && container != null) {
                        Button(
                            onClick = { vm.launchContainerApp(container.id, result.record.packageName) },
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(vm.t("cnt_launch"))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(vm.t("common_close")) } }
    )
}
