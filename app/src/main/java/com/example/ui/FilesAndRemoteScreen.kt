package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.files.FileChecksums
import com.example.files.FileNodeItem
import com.example.files.RemotePreset
import com.example.files.RemoteProtocol
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun FilesAndRemoteScreen(
    vm: KlyvoViewModel,
    onJumpToPackages: () -> Unit
) {
    val langCode by vm.i18n.currentLanguageCode.collectAsStateWithLifecycle()
    var subTab by remember { mutableIntStateOf(0) }
    if (subTab != 0) BackHandler { subTab = 0 }

    val filesLabel = remember(langCode) { vm.t("files_explorer") }
    val remoteLabel = remember(langCode) { vm.t("files_sftp_ftp") }
    val availableTabs = buildList {
        if (BuildConfig.FEATURE_FILE_MANAGER) add(filesLabel)
        if (BuildConfig.FEATURE_SFTP_FTP) add(remoteLabel)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        PixelPillTabs(
            tabs = availableTabs,
            selectedIndex = subTab.coerceIn(0, (availableTabs.size - 1).coerceAtLeast(0)),
            onSelect = { subTab = it }
        )
        Spacer(Modifier.height(10.dp))

        val label = availableTabs.getOrNull(subTab) ?: ""
        when (label) {
            filesLabel -> FileExplorerTab(vm, onJumpToPackages)
            remoteLabel -> SftpFtpTab(vm, onJumpToPackages)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FileExplorerTab(vm: KlyvoViewModel, onJumpToPackages: () -> Unit) {
    val scope = rememberCoroutineScope()
    val leftPath by vm.leftPath.collectAsStateWithLifecycle()
    val rightPath by vm.rightPath.collectAsStateWithLifecycle()
    val leftFiles by vm.leftFiles.collectAsStateWithLifecycle()
    val rightFiles by vm.rightFiles.collectAsStateWithLifecycle()
    val useRoot by vm.fileUseRoot.collectAsStateWithLifecycle()
    val showHidden by vm.fileShowHidden.collectAsStateWithLifecycle()
    val bookmarks by vm.fileBookmarks.collectAsStateWithLifecycle()
    val storage by vm.storageOverview.collectAsStateWithLifecycle()

    var activePaneIsLeft by remember { mutableStateOf(true) }
    var dualPaneMode by remember { mutableStateOf(false) }
    var selectedNode by remember { mutableStateOf<FileNodeItem?>(null) }
    var previewText by remember { mutableStateOf<String?>(null) }
    var checksumResult by remember { mutableStateOf<FileChecksums?>(null) }
    var showMkdirDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf<FileNodeItem?>(null) }

    val currentPath = if (activePaneIsLeft) leftPath else rightPath
    val otherPath = if (activePaneIsLeft) rightPath else leftPath
    val currentList = if (activePaneIsLeft) leftFiles else rightFiles

    val safTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) vm.showMessage("SAF tree granted: $uri")
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PixelSectionCard {
            val usedFrac = if (storage.totalBytes > 0) (storage.usedBytes.toFloat() / storage.totalBytes).coerceIn(0f, 1f) else 0f
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${formatBytes(storage.freeBytes)} free / ${formatBytes(storage.totalBytes)}", style = MaterialTheme.typography.labelMedium)
                Text("${(usedFrac * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(progress = { usedFrac }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = activePaneIsLeft, onClick = { activePaneIsLeft = true }, label = { Text("Pane A") })
                FilterChip(selected = !activePaneIsLeft, onClick = { activePaneIsLeft = false }, label = { Text("Pane B") })
                FilterChip(selected = dualPaneMode, onClick = { dualPaneMode = !dualPaneMode }, label = { Text("Split View") })
                FilterChip(selected = useRoot, onClick = { vm.toggleFileRoot(!useRoot) }, label = { Text("Root su") })
                FilterChip(selected = showHidden, onClick = { vm.toggleFileHidden(!showHidden) }, label = { Text("Hidden") })
                AssistChip(onClick = { safTreeLauncher.launch(null) }, label = { Text("Mount SAF") })
                AssistChip(onClick = { showMkdirDialog = true }, label = { Text("+ Folder") })
                AssistChip(onClick = { vm.addFileBookmark(File(currentPath).name.ifBlank { "/" }, currentPath) }, label = { Text("Bookmark") })
            }
        }
        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            vm.getQuickRoots().forEach { (label, path) ->
                AssistChip(onClick = { vm.refreshFiles(activePaneIsLeft, path) }, label = { Text(label) })
            }
            bookmarks.forEach { bm ->
                AssistChip(
                    onClick = { vm.refreshFiles(activePaneIsLeft, bm.path) },
                    leadingIcon = { Icon(Icons.Filled.Bookmark, contentDescription = null) },
                    label = { Text(bm.label) }
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                val parent = File(currentPath).parent ?: "/"
                vm.refreshFiles(activePaneIsLeft, parent)
            }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Up")
            }
            Text(
                text = currentPath,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { vm.refreshFiles(activePaneIsLeft) }) {
                Icon(Icons.Filled.Refresh, contentDescription = vm.t("common_refresh"))
            }
        }

        Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(currentList, key = { it.path }) { node ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (node.isDirectory) vm.refreshFiles(activePaneIsLeft, node.path)
                                else selectedNode = node
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (node.isDirectory) Icons.Filled.Folder else Icons.Filled.Description,
                            contentDescription = null,
                            tint = if (node.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(node.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "${node.permissions} • ${if (node.isDirectory) "DIR" else formatBytes(node.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { selectedNode = node }) {
                            Icon(Icons.Filled.Add, contentDescription = "Actions")
                        }
                    }
                }
            }
            if (dualPaneMode) {
                val secondaryList = if (activePaneIsLeft) rightFiles else leftFiles
                LazyColumn(modifier = Modifier.weight(1f)) {
                    item { Text("Pane ${if (activePaneIsLeft) "B" else "A"}: $otherPath", style = MaterialTheme.typography.labelSmall) }
                    items(secondaryList, key = { "sec_${it.path}" }) { node ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { if (node.isDirectory) vm.refreshFiles(!activePaneIsLeft, node.path) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(if (node.isDirectory) Icons.Filled.Folder else Icons.Filled.Description, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(node.name, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    if (selectedNode != null) {
        val node = selectedNode!!
        val isPkg = node.name.substringAfterLast('.').lowercase() in listOf("apk", "apks", "xapk", "apkm", "aab", "zip")
        AlertDialog(
            onDismissRequest = { selectedNode = null },
            title = { Text(node.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(node.path, style = MaterialTheme.typography.labelSmall)
                    if (isPkg && !node.isDirectory) {
                        Button(onClick = {
                            selectedNode = null
                            vm.inspectLocalFile(File(node.path), onJumpToPackages)
                        }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.FolderZip, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Inspect / Edit in Klyvopkg")
                        }
                    }
                    if (!node.isDirectory) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                vm.readFileContent(node.path, hexMode = false)
                                    .onSuccess { previewText = it }
                                    .onFailure { vm.showMessage(it.message ?: "Read failed") }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("View Text") }
                        OutlinedButton(onClick = {
                            scope.launch {
                                vm.readFileContent(node.path, hexMode = true)
                                    .onSuccess { previewText = it }
                                    .onFailure { vm.showMessage(it.message ?: "Read failed") }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Hex Dump") }
                        OutlinedButton(onClick = {
                            scope.launch {
                                vm.computeFileChecksums(node.path)
                                    .onSuccess { checksumResult = it }
                                    .onFailure { vm.showMessage(it.message ?: "Hash failed") }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Checksums (MD5/SHA256/CRC32)") }
                    }
                    OutlinedButton(onClick = {
                        vm.copyOrMoveAcrossPanes(node.path, otherPath, move = false)
                        selectedNode = null
                    }, modifier = Modifier.fillMaxWidth()) { Text("Copy to Other Pane") }
                    OutlinedButton(onClick = {
                        vm.copyOrMoveAcrossPanes(node.path, otherPath, move = true)
                        selectedNode = null
                    }, modifier = Modifier.fillMaxWidth()) { Text("Move to Other Pane") }
                    OutlinedButton(onClick = {
                        vm.compressFiles(listOf(node.path), "${node.path}.zip", activePaneIsLeft)
                        selectedNode = null
                    }, modifier = Modifier.fillMaxWidth()) { Text("Compress to ZIP") }
                    if (node.name.endsWith(".zip", true) || node.name.endsWith(".apks", true) || node.name.endsWith(".xapk", true)) {
                        OutlinedButton(onClick = {
                            vm.extractArchive(node.path, "$currentPath/${File(node.name).nameWithoutExtension}_extracted", activePaneIsLeft)
                            selectedNode = null
                        }, modifier = Modifier.fillMaxWidth()) { Text("Extract Here") }
                    }
                    OutlinedButton(onClick = {
                        showRenameDialog = node
                        selectedNode = null
                    }, modifier = Modifier.fillMaxWidth()) { Text("Rename") }
                    TextButton(onClick = {
                        vm.deleteFileNode(node.path, activePaneIsLeft)
                        selectedNode = null
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(vm.t("common_delete"), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selectedNode = null }) { Text(vm.t("common_close")) } }
        )
    }

    if (previewText != null) {
        AlertDialog(
            onDismissRequest = { previewText = null },
            title = { Text("File Viewer") },
            text = {
                Text(
                    previewText!!.take(8000),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = { TextButton(onClick = { previewText = null }) { Text(vm.t("common_close")) } }
        )
    }

    if (checksumResult != null) {
        val c = checksumResult!!
        AlertDialog(
            onDismissRequest = { checksumResult = null },
            title = { Text("File Checksums") },
            text = {
                Column {
                    PixelKeyValueRow("MD5", c.md5)
                    PixelKeyValueRow("SHA-1", c.sha1)
                    PixelKeyValueRow("SHA-256", c.sha256)
                    PixelKeyValueRow("CRC32", c.crc32)
                }
            },
            confirmButton = { TextButton(onClick = { checksumResult = null }) { Text("OK") } }
        )
    }

    if (showMkdirDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showMkdirDialog = false },
            title = { Text("New Folder") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Folder name") }) },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) vm.createFolder(currentPath, name, activePaneIsLeft)
                    showMkdirDialog = false
                }) { Text(vm.t("common_save")) }
            },
            dismissButton = { TextButton(onClick = { showMkdirDialog = false }) { Text(vm.t("common_cancel")) } }
        )
    }

    if (showRenameDialog != null) {
        val node = showRenameDialog!!
        var newName by remember { mutableStateOf(node.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = null },
            title = { Text("Rename") },
            text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("New name") }) },
            confirmButton = {
                Button(onClick = {
                    if (newName.isNotBlank()) vm.renameFileNode(node.path, newName, activePaneIsLeft)
                    showRenameDialog = null
                }) { Text(vm.t("common_save")) }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = null }) { Text(vm.t("common_cancel")) } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SftpFtpTab(vm: KlyvoViewModel, onJumpToPackages: () -> Unit) {
    val presets by vm.remotePresets.collectAsStateWithLifecycle()
    val favorites by vm.remoteFavorites.collectAsStateWithLifecycle()
    val activePreset by vm.activeRemotePreset.collectAsStateWithLifecycle()
    val remotePath by vm.remotePath.collectAsStateWithLifecycle()
    val entries by vm.remoteEntries.collectAsStateWithLifecycle()
    val winDrives by vm.windowsDrives.collectAsStateWithLifecycle()
    val localOutputs by vm.rightFiles.collectAsStateWithLifecycle()

    var showPresetDialog by remember { mutableStateOf(false) }
    var showFavDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PixelSectionCard(title = "SFTP / FTP / FTPS Presets") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Button(onClick = { showPresetDialog = true }) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("New Server Preset")
                }
                if (activePreset != null) {
                    OutlinedButton(onClick = { vm.disconnectRemote() }) { Text("Disconnect") }
                }
            }
            Spacer(Modifier.height(8.dp))
            presets.forEach { p ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${p.name} (${p.protocol.name})", style = MaterialTheme.typography.titleSmall)
                        Text("${p.username}@${p.host}:${p.port} • ${if (p.isWindowsHost) "Windows SFTP" else "POSIX"}", style = MaterialTheme.typography.labelSmall)
                    }
                    Button(onClick = { vm.connectRemote(p) }) { Text("Connect") }
                    IconButton(onClick = { vm.deleteRemotePreset(p.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete preset")
                    }
                }
            }
        }

        if (activePreset != null) {
            PixelSectionCard(title = "Connected: ${activePreset!!.host} ($remotePath)") {
                if (activePreset!!.protocol == RemoteProtocol.SFTP) {
                    Text("Windows SFTP Drive Switcher:", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistChip(
                            onClick = { vm.probeWindowsDrives() },
                            leadingIcon = { Icon(Icons.Filled.Storage, contentDescription = null) },
                            label = { Text("Probe Drives") }
                        )
                        val drivesToShow = winDrives.ifEmpty { listOf("/C:/", "/D:/", "/E:/") }
                        drivesToShow.forEach { drv ->
                            FilterChip(
                                selected = remotePath.startsWith(drv, ignoreCase = true),
                                onClick = { vm.listRemoteDir(drv) },
                                label = { Text(drv.trim('/')) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AssistChip(
                        onClick = { showFavDialog = true },
                        leadingIcon = { Icon(Icons.Filled.Star, contentDescription = null) },
                        label = { Text("+ Favorite") }
                    )
                    favorites.filter { it.presetId == activePreset!!.id }.forEach { fav ->
                        AssistChip(onClick = { vm.listRemoteDir(fav.remotePath) }, label = { Text(fav.label) })
                    }
                }
                Spacer(Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val parent = remotePath.trimEnd('/').substringBeforeLast('/', "").ifBlank { "/" }
                        vm.listRemoteDir(parent)
                    }) { Text("Up") }
                    OutlinedButton(onClick = { vm.listRemoteDir(remotePath) }) { Text(vm.t("common_refresh")) }
                    localOutputs.firstOrNull { !it.isDirectory }?.let { sample ->
                        OutlinedButton(onClick = { vm.uploadLocalToRemote(File(sample.path)) }) {
                            Icon(Icons.Filled.Upload, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Upload ${sample.name.take(12)}")
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                entries.forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { if (entry.isDirectory) vm.listRemoteDir(entry.fullPath) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(if (entry.isDirectory) Icons.Filled.Folder else Icons.Filled.Cloud, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.name, style = MaterialTheme.typography.bodyMedium)
                            Text("${entry.permissions} • ${formatBytes(entry.sizeBytes)}", style = MaterialTheme.typography.labelSmall)
                        }
                        if (!entry.isDirectory) {
                            IconButton(onClick = { vm.downloadRemoteFile(entry, inspectAfter = false) }) {
                                Icon(Icons.Filled.Download, contentDescription = "Download")
                            }
                            if (entry.name.substringAfterLast('.').lowercase() in listOf("apk", "apks", "xapk", "apkm", "aab")) {
                                AssistChip(
                                    onClick = { vm.downloadRemoteFile(entry, inspectAfter = true, onJumpToPackages) },
                                    label = { Text("Inspect") }
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showPresetDialog) {
        var name by remember { mutableStateOf("My Windows PC") }
        var protocol by remember { mutableStateOf(RemoteProtocol.SFTP) }
        var host by remember { mutableStateOf("192.168.1.10") }
        var portStr by remember { mutableStateOf("22") }
        var user by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        var initPath by remember { mutableStateOf("/C:/") }
        var isWin by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { showPresetDialog = false },
            title = { Text("Add SFTP / FTP Preset") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RemoteProtocol.entries.forEach { p ->
                            FilterChip(
                                selected = protocol == p,
                                onClick = {
                                    protocol = p
                                    portStr = if (p == RemoteProtocol.SFTP) "22" else "21"
                                },
                                label = { Text(p.name) }
                            )
                        }
                    }
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Preset Name") })
                    OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Host / IP") })
                    OutlinedTextField(value = portStr, onValueChange = { portStr = it.filter { c -> c.isDigit() } }, label = { Text("Port") })
                    OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text("Username") })
                    OutlinedTextField(value = pass, onValueChange = { pass = it }, label = { Text("Password") })
                    OutlinedTextField(value = initPath, onValueChange = { initPath = it }, label = { Text("Initial Path (e.g. /C:/ or /)") })
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Windows SFTP Host", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = isWin, onCheckedChange = { isWin = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.saveRemotePreset(
                        RemotePreset(
                            id = "preset_${System.currentTimeMillis()}",
                            name = name.ifBlank { host },
                            protocol = protocol,
                            host = host.trim(),
                            port = portStr.toIntOrNull() ?: 22,
                            username = user.trim(),
                            password = pass,
                            initialPath = initPath.trim(),
                            isWindowsHost = isWin
                        )
                    )
                    showPresetDialog = false
                }) { Text(vm.t("common_save")) }
            },
            dismissButton = { TextButton(onClick = { showPresetDialog = false }) { Text(vm.t("common_cancel")) } }
        )
    }

    if (showFavDialog && activePreset != null) {
        var label by remember { mutableStateOf(remotePath) }
        AlertDialog(
            onDismissRequest = { showFavDialog = false },
            title = { Text("Save Remote Favorite") },
            text = { OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Label") }) },
            confirmButton = {
                Button(onClick = {
                    vm.addRemoteFavorite(activePreset!!.id, label, remotePath)
                    showFavDialog = false
                }) { Text(vm.t("common_save")) }
            },
            dismissButton = { TextButton(onClick = { showFavDialog = false }) { Text(vm.t("common_cancel")) } }
        )
    }
}
