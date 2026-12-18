package com.example.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.pkg.InstalledAppSummary
import com.example.pkg.ManifestEditRequest
import com.example.pkg.PackageFormat
import com.example.pkg.ParsedPackageInfo
import com.example.ui.theme.JetBrainsMonoFamily
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PackagesScreen(vm: KlyvoViewModel) {
    val context = LocalContext.current
    val langCode by vm.i18n.currentLanguageCode.collectAsStateWithLifecycle()
    val parsed by vm.parsedPackage.collectAsStateWithLifecycle()
    val isBusy by vm.isPackageBusy.collectAsStateWithLifecycle()
    val lastBuilt by vm.lastBuiltFile.collectAsStateWithLifecycle()
    val installedApps by vm.installedApps.collectAsStateWithLifecycle()
    val includeSystem by vm.includeSystemApps.collectAsStateWithLifecycle()
    val categories by vm.categoryCatalog.categories.collectAsStateWithLifecycle()
    val rootStatus by vm.rootShell.status.collectAsStateWithLifecycle()
    val webState by vm.webServer.state.collectAsStateWithLifecycle()
    val containers by vm.containers.collectAsStateWithLifecycle()
    val pendingSubTab by vm.pendingPackagesSubTab.collectAsStateWithLifecycle()

    var subTab by remember { mutableIntStateOf(0) }
    LaunchedEffect(pendingSubTab) {
        val target = pendingSubTab ?: return@LaunchedEffect
        subTab = target
        vm.consumePendingPackagesSubTab()
    }
    var showUrlDialog by remember { mutableStateOf(false) }
    var showEditorSheet by remember { mutableStateOf(false) }
    var extractTargetApp by remember { mutableStateOf<InstalledAppSummary?>(null) }
    var showContainerPickerForParsed by remember { mutableStateOf(false) }
    var containerTargetApp by remember { mutableStateOf<InstalledAppSummary?>(null) }

    val openMultipleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) vm.inspectUris(uris)
    }

    val saveSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val f = lastBuilt
        if (uri != null && f != null) vm.exportFileToUri(f, uri)
    }

    if (subTab != 0) BackHandler { subTab = 0 }

    val tabInspector = remember(langCode) { vm.t("pkg_tab_inspect") }
    val tabContainers = remember(langCode) { vm.t("pkg_tab_containers") }
    val tabApps = remember(langCode) { vm.t("pkg_installed_apps") }
    val tabSpecs = remember(langCode) { vm.t("pkg_specs_guide") }

    val tabs = remember(langCode) {
        buildList {
            add(tabInspector)
            add(tabContainers)
            if (BuildConfig.FEATURE_APP_MANAGER) add(tabApps)
            add(tabSpecs)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        EditorialMasthead(
            indexTag = "01 / PACKAGES",
            title = vm.t("pkg_title"),
            subtitle = vm.t("pkg_subtitle"),
            badgeText = if (rootStatus.isRooted) "ROOT" else langCode.uppercase()
        )
        Spacer(Modifier.height(6.dp))

        EditorialRuleTabs(
            tabs = tabs,
            selectedIndex = subTab.coerceIn(0, (tabs.size - 1).coerceAtLeast(0)),
            onSelect = { subTab = it }
        )
        Spacer(Modifier.height(10.dp))

        if (isBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
        }

        when (tabs.getOrNull(subTab)) {
            tabInspector -> PackageInspectorTab(
                vm = vm,
                parsed = parsed,
                lastBuilt = lastBuilt,
                webInboxPaths = webState.uploadedPackagePaths,
                isRooted = rootStatus.isRooted,
                categoryLookup = { id ->
                    vm.categoryCatalog.findById(id)?.let {
                        if (vm.i18n.isJapanese()) it.labelJa else it.labelEn
                    } ?: "($id)"
                },
                onPickFiles = { openMultipleLauncher.launch(arrayOf("*/*")) },
                onOpenUrl = { showUrlDialog = true },
                onFromClipboard = { vm.inspectFromClipboard() },
                onInspectLocalPath = { path -> vm.inspectLocalFile(File(path)) },
                onOpenEditor = { showEditorSheet = true },
                onInstallToContainer = { showContainerPickerForParsed = true },
                onSaveSaf = { f -> saveSafLauncher.launch(f.name) },
                onShareFile = { f -> vm.shareFile(f) },
                onRootInstall = { f -> vm.installBuiltPackageWithRoot(f) }
            )
            tabContainers -> ContainerTab(
                vm = vm,
                onGoToInspector = { subTab = 0 }
            )
            tabApps -> InstalledAppsTab(
                vm = vm,
                apps = installedApps,
                includeSystem = includeSystem,
                isRooted = rootStatus.isRooted,
                onToggleSystem = { vm.refreshInstalledApps(it) },
                onRefresh = { vm.refreshInstalledApps() },
                onInspectAndEdit = { app ->
                    vm.inspectInstalledApp(app) {
                        subTab = 0
                        showEditorSheet = true
                    }
                },
                onStageContainer = { app -> containerTargetApp = app },
                onExtractClick = { app -> extractTargetApp = app },
                onUninstallSystem = { app -> vm.uninstallInstalledApp(app.packageName) },
                onOpenSystemDetails = { app ->
                    val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${app.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(i)
                },
                onOpenStore = { app -> vm.openPlayStoreListing(app.packageName) },
                onRootUninstall = { pkg -> vm.runRootCommand("pm uninstall $pkg") }
            )
            else -> FormatSpecsGuideTab()
        }
    }

    if (showUrlDialog) {
        var urlInput by remember { mutableStateOf("https://") }
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text(vm.t("pkg_from_url")) },
            text = {
                Column {
                    Text(vm.t("pkg_url_prompt"), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showUrlDialog = false
                    vm.inspectUrl(urlInput)
                }) { Text(vm.t("common_open")) }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) { Text(vm.t("common_cancel")) }
            }
        )
    }

    if (showEditorSheet && parsed != null) {
        ManifestEditorBottomSheet(
            vm = vm,
            parsed = parsed!!,
            categories = categories,
            onFetchCategories = { url -> vm.fetchCategoriesFromUrl(url) },
            onAddCustomCategory = { id, code, ja, en -> vm.addCustomCategory(id, code, ja, en) },
            onBuild = { req ->
                showEditorSheet = false
                vm.editAndRepack(req)
            },
            onDismiss = { showEditorSheet = false }
        )
    }

    if (showContainerPickerForParsed && parsed != null) {
        ContainerTargetPickerDialog(
            vm = vm,
            containers = containers,
            showKeepDataToggle = true,
            onDismiss = { showContainerPickerForParsed = false },
            onSelect = { cid, keepData ->
                showContainerPickerForParsed = false
                vm.installParsedToContainer(cid, keepData)
                subTab = 1
            }
        )
    }

    if (containerTargetApp != null) {
        val target = containerTargetApp!!
        ContainerTargetPickerDialog(
            vm = vm,
            containers = containers,
            showKeepDataToggle = false,
            onDismiss = { containerTargetApp = null },
            onSelect = { cid, _ ->
                containerTargetApp = null
                vm.installInstalledAppToContainer(target, cid)
                subTab = 1
            }
        )
    }

    if (extractTargetApp != null) {
        val app = extractTargetApp!!
        AlertDialog(
            onDismissRequest = { extractTargetApp = null },
            title = { Text("${vm.t("pkg_extract")}: ${app.appName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(vm.t("pkg_extract_title"), style = MaterialTheme.typography.bodySmall)
                    PackageFormat.entries.forEach { fmt ->
                        OutlinedButton(
                            onClick = {
                                extractTargetApp = null
                                vm.extractInstalledApp(app, fmt)
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Archive, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("${fmt.displayName} (.${fmt.extension})")
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { extractTargetApp = null }) { Text(vm.t("common_close")) }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PackageInspectorTab(
    vm: KlyvoViewModel,
    parsed: ParsedPackageInfo?,
    lastBuilt: File?,
    webInboxPaths: List<String>,
    isRooted: Boolean,
    categoryLookup: (Int) -> String,
    onPickFiles: () -> Unit,
    onOpenUrl: () -> Unit,
    onFromClipboard: () -> Unit,
    onInspectLocalPath: (String) -> Unit,
    onOpenEditor: () -> Unit,
    onInstallToContainer: () -> Unit,
    onSaveSaf: (File) -> Unit,
    onShareFile: (File) -> Unit,
    onRootInstall: (File) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Asymmetric Source Deck (recessed warm stone/obsidian strip instead of repetitive card)
        EditorialBand {
            Text(
                text = vm.t("pkg_source_card").uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onPickFiles,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().testTag("pick_package_button")
            ) {
                Icon(Icons.Filled.FileOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(vm.t("pkg_pick_file"))
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenUrl,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).testTag("fetch_url_button")
                ) {
                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(vm.t("pkg_from_url"), maxLines = 1)
                }
                OutlinedButton(
                    onClick = onFromClipboard,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).testTag("fetch_clipboard_button")
                ) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(vm.t("pkg_from_clipboard"), maxLines = 1)
                }
            }
            if (webInboxPaths.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                Text("${vm.t("pkg_web_inbox")}:", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    webInboxPaths.take(4).forEach { p ->
                        AssistChip(
                            onClick = { onInspectLocalPath(p) },
                            label = { Text(File(p).name) }
                        )
                    }
                }
            }
        }

        if (lastBuilt != null && lastBuilt.exists()) {
            EditorialPanel(title = vm.t("pkg_signed_output"), indexLabel = "OUT", icon = Icons.Filled.Archive) {
                EditorialSpecRow(vm.t("pkg_file_label"), lastBuilt.name)
                EditorialSpecRow(vm.t("pkg_size_label"), formatBytes(lastBuilt.length()), showDivider = false)
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (parsed != null) {
                        Button(onClick = onInstallToContainer, shape = RoundedCornerShape(8.dp)) {
                            Icon(Icons.Filled.Inventory2, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(vm.t("pkg_install_container"))
                        }
                    }
                    OutlinedButton(onClick = { onSaveSaf(lastBuilt) }, shape = RoundedCornerShape(8.dp)) {
                        Icon(Icons.Filled.SaveAlt, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(vm.t("pkg_save_files"))
                    }
                    OutlinedButton(onClick = { onShareFile(lastBuilt) }, shape = RoundedCornerShape(8.dp)) {
                        Icon(Icons.Filled.Share, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(vm.t("pkg_share"))
                    }
                    if (isRooted) {
                        Button(onClick = { onRootInstall(lastBuilt) }, shape = RoundedCornerShape(8.dp)) {
                            Icon(Icons.Filled.Terminal, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(vm.t("pkg_reinstall_root"))
                        }
                    }
                }
            }
        }

        if (parsed == null) {
            EditorialEmptyState(
                icon = Icons.Filled.FolderZip,
                title = vm.t("pkg_empty_title"),
                subtitle = vm.t("pkg_empty_desc"),
                actionLabel = vm.t("pkg_pick_file"),
                onAction = onPickFiles
            )
        } else {
            EditorialPanel(title = parsed.appLabel, indexLabel = parsed.format.displayName, icon = Icons.Filled.FolderZip) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EditorialTag(text = parsed.format.displayName)
                    EditorialTag(text = "v${parsed.versionName} (${parsed.versionCode})")
                    EditorialTag(text = "SDK ${parsed.minSdk}->${parsed.targetSdk}")
                    EditorialTag(text = formatBytes(parsed.totalSizeBytes))
                }
                Spacer(Modifier.height(10.dp))
                EditorialSpecRow(
                    label = vm.t("pkg_bundle_id"),
                    value = parsed.packageName,
                    trailing = {
                        IconButton(onClick = { vm.copyToClipboard("Bundle ID", parsed.packageName) }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = vm.t("common_copy"), modifier = Modifier.size(16.dp))
                        }
                    }
                )
                EditorialSpecRow(vm.t("pkg_category"), categoryLookup(parsed.appCategoryId))
                if (parsed.customCategoryTag.isNotBlank()) {
                    EditorialSpecRow(vm.t("pkg_sub_category"), parsed.customCategoryTag)
                }
                EditorialSpecRow("ABIs", parsed.nativeAbis.joinToString(", ").ifBlank { "Universal" })
                EditorialSpecRow("DEX / Splits", "${parsed.dexCount} DEX / ${parsed.splits.size} split(s)", showDivider = false)
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpenEditor,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("open_manifest_editor")
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(vm.t("pkg_edit_repack"))
                    }
                    OutlinedButton(
                        onClick = onInstallToContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("install_to_container_button")
                    ) {
                        Icon(Icons.Filled.Inventory2, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(vm.t("pkg_install_container"))
                    }
                }
            }

            EditorialPanel(title = vm.t("pkg_sig_security"), indexLabel = "SIG", icon = Icons.Filled.Security) {
                EditorialSpecRow(vm.t("pkg_scheme_label"), parsed.signingSchemeSummary)
                EditorialSpecRow(vm.t("pkg_subject_label"), parsed.certSubject)
                EditorialSpecRow(
                    label = "SHA-256",
                    value = parsed.certSha256,
                    showDivider = false,
                    trailing = {
                        IconButton(onClick = { vm.copyToClipboard("SHA-256", parsed.certSha256) }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = vm.t("common_copy"), modifier = Modifier.size(16.dp))
                        }
                    }
                )
            }

            if (parsed.splits.isNotEmpty()) {
                EditorialPanel(title = "${vm.t("pkg_splits_modules")} (${parsed.splits.size})", indexLabel = "SPLIT") {
                    parsed.splits.forEachIndexed { i, sp ->
                        EditorialSpecRow(
                            "${sp.role}${sp.abi?.let { " [$it]" } ?: ""}",
                            "${sp.fileName} (${formatBytes(sp.sizeBytes)})",
                            showDivider = i < parsed.splits.lastIndex || parsed.obbFiles.isNotEmpty()
                        )
                    }
                    parsed.obbFiles.forEach { obb ->
                        Text("• OBB: $obb", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            EditorialPanel(title = "${vm.t("pkg_permissions")} (${parsed.permissions.size})", indexLabel = "PERM") {
                parsed.permissions.take(20).forEach { p ->
                    Text("• $p", style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(6.dp))
                EditorialSpecRow(vm.t("pkg_components_label"), "${parsed.activities.size} / ${parsed.services.size}", showDivider = false)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstalledAppsTab(
    vm: KlyvoViewModel,
    apps: List<InstalledAppSummary>,
    includeSystem: Boolean,
    isRooted: Boolean,
    onToggleSystem: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onInspectAndEdit: (InstalledAppSummary) -> Unit,
    onStageContainer: (InstalledAppSummary) -> Unit,
    onExtractClick: (InstalledAppSummary) -> Unit,
    onUninstallSystem: (InstalledAppSummary) -> Unit,
    onOpenSystemDetails: (InstalledAppSummary) -> Unit,
    onOpenStore: (InstalledAppSummary) -> Unit,
    onRootUninstall: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter {
            it.appName.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("${vm.t("pkg_search_apps")} (${filtered.size})") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRefresh) {
                Icon(Icons.Filled.Refresh, contentDescription = vm.t("common_refresh"))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(vm.t("pkg_include_system"), style = MaterialTheme.typography.bodySmall)
            Switch(checked = includeSystem, onCheckedChange = onToggleSystem)
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filtered, key = { it.packageName }) { app ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.appName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    app.packageName,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    "v${app.versionName} (${app.versionCode}) • ${1 + app.splitDirs.size} APK • ${formatBytes(app.apkTotalBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onOpenStore(app) }) {
                                Icon(Icons.Filled.ShoppingBag, contentDescription = vm.t("pkg_play_store"))
                            }
                            IconButton(onClick = { onOpenSystemDetails(app) }) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = vm.t("pkg_app_details"))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onInspectAndEdit(app) }, shape = RoundedCornerShape(8.dp)) {
                                Icon(Icons.Filled.Edit, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(vm.t("common_edit"))
                            }
                            OutlinedButton(onClick = { onStageContainer(app) }, shape = RoundedCornerShape(8.dp)) {
                                Icon(Icons.Filled.Inventory2, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(vm.t("pkg_copy_to_container"))
                            }
                            OutlinedButton(onClick = { onExtractClick(app) }, shape = RoundedCornerShape(8.dp)) {
                                Icon(Icons.Filled.Archive, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(vm.t("pkg_extract"))
                            }
                            OutlinedButton(
                                onClick = {
                                    if (isRooted) onRootUninstall(app.packageName) else onUninstallSystem(app)
                                },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.width(4.dp))
                                Text(vm.t("pkg_uninstall"), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun FormatSpecsGuideTab() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PackageFormat.entries.forEach { fmt ->
            EditorialPanel(title = "${fmt.displayName} (.${fmt.extension})", indexLabel = fmt.extension.uppercase()) {
                EditorialSpecRow("Container", fmt.containerSummary)
                EditorialSpecRow("Manifest", fmt.manifestFormat)
                EditorialSpecRow("Splits", fmt.splitSupport)
                EditorialSpecRow("Signing", fmt.signingSpec)
                EditorialSpecRow("OBB / Assets", fmt.obbSupport, showDivider = false)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ManifestEditorBottomSheet(
    vm: KlyvoViewModel,
    parsed: ParsedPackageInfo,
    categories: List<com.example.pkg.AppCategoryItem>,
    onFetchCategories: (String) -> Unit,
    onAddCustomCategory: (Int, String, String, String) -> Unit,
    onBuild: (ManifestEditRequest) -> Unit,
    onDismiss: () -> Unit
) {
    var packageName by remember { mutableStateOf(parsed.packageName) }
    var versionCodeStr by remember { mutableStateOf(parsed.versionCode.toString()) }
    var versionName by remember { mutableStateOf(parsed.versionName) }
    var appLabel by remember { mutableStateOf(parsed.appLabel) }
    var selectedCategoryId by remember { mutableIntStateOf(parsed.appCategoryId) }
    var customCategoryTag by remember { mutableStateOf(parsed.customCategoryTag) }
    var minSdkStr by remember { mutableStateOf(parsed.minSdk.toString()) }
    var targetSdkStr by remember { mutableStateOf(parsed.targetSdk.toString()) }
    var debuggable by remember { mutableStateOf(parsed.debuggable) }
    var allowBackup by remember { mutableStateOf(parsed.allowBackup) }
    var testOnly by remember { mutableStateOf(parsed.testOnly) }
    var newPermInput by remember { mutableStateOf("") }
    val addPermissions = remember { mutableStateListOf<String>() }
    val removePermissions = remember { mutableStateListOf<String>() }
    var metaKey by remember { mutableStateOf("") }
    var metaVal by remember { mutableStateOf("") }
    val customMetadata = remember { mutableMapOf<String, String>() }
    var outputFormat by remember { mutableStateOf(parsed.format) }
    var categoryExpanded by remember { mutableStateOf(false) }
    var catFetchUrl by remember { mutableStateOf("") }
    var showCatAddDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(vm.t("pkg_editor_title"), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(value = appLabel, onValueChange = { appLabel = it }, label = { Text(vm.t("pkg_app_name")) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = packageName, onValueChange = { packageName = it }, label = { Text(vm.t("pkg_bundle_id")) }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = versionCodeStr, onValueChange = { versionCodeStr = it.filter { ch -> ch.isDigit() } }, label = { Text(vm.t("pkg_version_code")) }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = versionName, onValueChange = { versionName = it }, label = { Text(vm.t("pkg_version_name")) }, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = minSdkStr, onValueChange = { minSdkStr = it.filter { ch -> ch.isDigit() } }, label = { Text("minSdk") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = targetSdkStr, onValueChange = { targetSdkStr = it.filter { ch -> ch.isDigit() } }, label = { Text("targetSdk") }, modifier = Modifier.weight(1f))
            }

            val currentCat = categories.firstOrNull { it.id == selectedCategoryId }
            ExposedDropdownMenuBox(expanded = categoryExpanded, onExpandedChange = { categoryExpanded = it }) {
                OutlinedTextField(
                    value = currentCat?.let { "${it.labelJa} / ${it.labelEn}" } ?: vm.t("pkg_category"),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(vm.t("pkg_category")) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth()
                )
                ExposedDropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                    categories.forEach { cat ->
                        DropdownMenuItem(
                            text = { Text("[${cat.group}] ${cat.labelJa} (${cat.labelEn})") },
                            onClick = {
                                if (cat.id in 0..8) selectedCategoryId = cat.id else customCategoryTag = cat.constantName
                                categoryExpanded = false
                            }
                        )
                    }
                }
            }
            OutlinedTextField(value = customCategoryTag, onValueChange = { customCategoryTag = it }, label = { Text(vm.t("pkg_sub_category")) }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = catFetchUrl, onValueChange = { catFetchUrl = it }, label = { Text(vm.t("pkg_category_url")) }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { if (catFetchUrl.isNotBlank()) onFetchCategories(catFetchUrl) }) { Text(vm.t("pkg_fetch")) }
                OutlinedButton(onClick = { showCatAddDialog = true }) { Icon(Icons.Filled.Add, contentDescription = vm.t("common_add")) }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("android:debuggable")
                Switch(checked = debuggable, onCheckedChange = { debuggable = it })
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("android:allowBackup")
                Switch(checked = allowBackup, onCheckedChange = { allowBackup = it })
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("android:testOnly")
                Switch(checked = testOnly, onCheckedChange = { testOnly = it })
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = newPermInput, onValueChange = { newPermInput = it }, label = { Text(vm.t("pkg_add_perm")) }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = {
                    if (newPermInput.isNotBlank()) { addPermissions.add(newPermInput.trim()); newPermInput = "" }
                }) { Text(vm.t("common_add")) }
            }
            if (parsed.permissions.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    parsed.permissions.take(12).forEach { p ->
                        val marked = p in removePermissions
                        FilterChip(
                            selected = marked,
                            onClick = { if (marked) removePermissions.remove(p) else removePermissions.add(p) },
                            label = { Text(p.substringAfterLast('.')) }
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = metaKey, onValueChange = { metaKey = it }, label = { Text("meta-data name") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = metaVal, onValueChange = { metaVal = it }, label = { Text("value") }, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = {
                    if (metaKey.isNotBlank()) { customMetadata[metaKey.trim()] = metaVal; metaKey = ""; metaVal = "" }
                }) { Text("+") }
            }

            Text(vm.t("pkg_output_fmt"), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PackageFormat.entries.forEach { fmt ->
                    FilterChip(selected = outputFormat == fmt, onClick = { outputFormat = fmt }, label = { Text(fmt.displayName) })
                }
            }

            Button(
                onClick = {
                    onBuild(
                        ManifestEditRequest(
                            packageName = packageName.trim(),
                            versionCode = versionCodeStr.toLongOrNull() ?: parsed.versionCode,
                            versionName = versionName.trim(),
                            appLabel = appLabel.trim(),
                            appCategoryId = selectedCategoryId,
                            customCategoryTag = customCategoryTag.trim(),
                            minSdk = minSdkStr.toIntOrNull() ?: parsed.minSdk,
                            targetSdk = targetSdkStr.toIntOrNull() ?: parsed.targetSdk,
                            debuggable = debuggable,
                            allowBackup = allowBackup,
                            testOnly = testOnly,
                            addPermissions = addPermissions.toList(),
                            removePermissions = removePermissions.toList(),
                            customMetadata = customMetadata.toMap(),
                            outputFormat = outputFormat
                        )
                    )
                },
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
            ) {
                Icon(Icons.Filled.Build, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("${vm.t("pkg_patch_repack")} (${outputFormat.displayName})")
            }
        }
    }

    if (showCatAddDialog) {
        var cCode by remember { mutableStateOf("CUSTOM_TAG") }
        var cJa by remember { mutableStateOf("") }
        var cEn by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCatAddDialog = false },
            title = { Text(vm.t("pkg_new_cat_title")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = cCode, onValueChange = { cCode = it }, label = { Text("Key") })
                    OutlinedTextField(value = cJa, onValueChange = { cJa = it }, label = { Text("Label (JA)") })
                    OutlinedTextField(value = cEn, onValueChange = { cEn = it }, label = { Text("Label (EN)") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    onAddCustomCategory(900 + categories.size, cCode, cJa.ifBlank { cCode }, cEn.ifBlank { cCode })
                    customCategoryTag = cCode
                    showCatAddDialog = false
                }) { Text(vm.t("common_save")) }
            },
            dismissButton = { TextButton(onClick = { showCatAddDialog = false }) { Text(vm.t("common_cancel")) } }
        )
    }
}
