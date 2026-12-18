package com.example.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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

    var subTab by remember { mutableIntStateOf(0) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var showEditorSheet by remember { mutableStateOf(false) }
    var extractTargetApp by remember { mutableStateOf<InstalledAppSummary?>(null) }

    val openMultipleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) vm.inspectUris(uris)
    }

    val saveSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val f = lastBuilt
        if (uri != null && f != null) {
            vm.exportFileToUri(f, uri)
        }
    }

    if (subTab != 0) {
        BackHandler { subTab = 0 }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        PixelHeroCard(
            title = vm.t("pkg_title"),
            subtitle = vm.t("pkg_subtitle"),
            icon = Icons.Filled.FolderZip,
            badgeText = if (rootStatus.isRooted) "ROOT" else langCode.uppercase()
        )
        Spacer(Modifier.height(12.dp))

        PixelPillTabs(
            tabs = buildList {
                add(vm.t("pkg_tab_inspect"))
                if (BuildConfig.FEATURE_APP_MANAGER) add(vm.t("pkg_installed_apps"))
                add(vm.t("pkg_specs_guide"))
            },
            selectedIndex = subTab,
            onSelect = { subTab = it }
        )
        Spacer(Modifier.height(12.dp))

        if (isBusy) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.width(12.dp))
                Text("Processing...", style = MaterialTheme.typography.bodyMedium)
            }
        }

        when (subTab) {
            0 -> PackageInspectorTab(
                vm = vm,
                parsed = parsed,
                lastBuilt = lastBuilt,
                webInboxPaths = webState.uploadedPackagePaths,
                isRooted = rootStatus.isRooted,
                categoryLookup = { id -> vm.categoryCatalog.findById(id)?.let { "${it.labelJa} (${it.labelEn})" } ?: "Undefined ($id)" },
                onPickFiles = { openMultipleLauncher.launch(arrayOf("*/*")) },
                onOpenUrl = { showUrlDialog = true },
                onInspectLocalPath = { path -> vm.inspectLocalFile(File(path)) },
                onOpenEditor = { showEditorSheet = true },
                onSaveSaf = { f -> saveSafLauncher.launch(f.name) },
                onShareFile = { f -> vm.shareFile(f) },
                onRootInstall = { f -> vm.installBuiltPackageWithRoot(f) }
            )
            1 -> if (BuildConfig.FEATURE_APP_MANAGER) {
                InstalledAppsTab(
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
                    onExtractClick = { app -> extractTargetApp = app },
                    onOpenSystemDetails = { app ->
                        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.parse("package:${app.packageName}")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(i)
                    },
                    onRootUninstall = { pkg -> vm.runRootCommand("pm uninstall $pkg") }
                )
            } else {
                FormatSpecsGuideTab()
            }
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
                    Text(
                        "APK / APKS / XAPK / APKM / AAB URL:",
                        style = MaterialTheme.typography.bodySmall
                    )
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

    if (extractTargetApp != null) {
        val app = extractTargetApp!!
        AlertDialog(
            onDismissRequest = { extractTargetApp = null },
            title = { Text("${vm.t("pkg_extract")}: ${app.appName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${1 + app.splitDirs.size} APK(s):",
                        style = MaterialTheme.typography.bodySmall
                    )
                    PackageFormat.entries.forEach { fmt ->
                        OutlinedButton(
                            onClick = {
                                extractTargetApp = null
                                vm.extractInstalledApp(app, fmt)
                            },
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
    onInspectLocalPath: (String) -> Unit,
    onOpenEditor: () -> Unit,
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
        PixelSectionCard(title = "APK / Multi-APK / AAB / APKS / XAPK / APKM") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onPickFiles,
                    modifier = Modifier.weight(1f).testTag("pick_package_button")
                ) {
                    Icon(Icons.Filled.FileOpen, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(vm.t("pkg_pick_file"))
                }
                OutlinedButton(
                    onClick = onOpenUrl,
                    modifier = Modifier.weight(1f).testTag("fetch_url_button")
                ) {
                    Icon(Icons.Filled.CloudDownload, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(vm.t("pkg_from_url"))
                }
            }
            if (webInboxPaths.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text("WebUI Inbox:", style = MaterialTheme.typography.labelMedium)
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
            PixelSectionCard(title = "Signed Output") {
                PixelKeyValueRow("File", lastBuilt.name)
                PixelKeyValueRow("Size", formatBytes(lastBuilt.length()))
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onSaveSaf(lastBuilt) }) {
                        Icon(Icons.Filled.SaveAlt, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(vm.t("pkg_save_files"))
                    }
                    OutlinedButton(onClick = { onShareFile(lastBuilt) }) {
                        Icon(Icons.Filled.Share, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(vm.t("pkg_share"))
                    }
                    if (isRooted) {
                        Button(onClick = { onRootInstall(lastBuilt) }) {
                            Icon(Icons.Filled.Terminal, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(vm.t("pkg_root_install"))
                        }
                    }
                }
            }
        }

        if (parsed == null) {
            PixelSectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        vm.t("pkg_subtitle"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            PixelSectionCard(title = "${parsed.appLabel} (${parsed.format.displayName})") {
                PixelKeyValueRow("Bundle ID", parsed.packageName)
                PixelKeyValueRow("Version", "${parsed.versionName} (${parsed.versionCode})")
                PixelKeyValueRow("SDK", "minSdk ${parsed.minSdk} / targetSdk ${parsed.targetSdk}")
                PixelKeyValueRow("Category", categoryLookup(parsed.appCategoryId))
                if (parsed.customCategoryTag.isNotBlank()) {
                    PixelKeyValueRow("Sub-Category", parsed.customCategoryTag)
                }
                PixelKeyValueRow("Size", formatBytes(parsed.totalSizeBytes))
                PixelKeyValueRow("ABIs", parsed.nativeAbis.joinToString(", ").ifBlank { "Universal" })
                PixelKeyValueRow("DEX / Splits", "${parsed.dexCount} DEX / ${parsed.splits.size} split(s)")
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onOpenEditor,
                    modifier = Modifier.fillMaxWidth().testTag("open_manifest_editor")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(vm.t("pkg_edit_repack"))
                }
            }

            PixelSectionCard(title = "Signature & Security") {
                PixelKeyValueRow("Scheme", parsed.signingSchemeSummary)
                PixelKeyValueRow("Subject", parsed.certSubject)
                PixelKeyValueRow("SHA-256", parsed.certSha256)
            }

            if (parsed.splits.isNotEmpty()) {
                PixelSectionCard(title = "Splits & Modules (${parsed.splits.size})") {
                    parsed.splits.forEach { sp ->
                        PixelKeyValueRow(
                            "${sp.role}${sp.abi?.let { " [$it]" } ?: ""}",
                            "${sp.fileName} (${formatBytes(sp.sizeBytes)})"
                        )
                    }
                    parsed.obbFiles.forEach { obb ->
                        Text("• OBB: $obb", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            PixelSectionCard(title = "Permissions (${parsed.permissions.size})") {
                parsed.permissions.take(20).forEach { p ->
                    Text("• $p", style = MaterialTheme.typography.labelSmall)
                }
                PixelKeyValueRow("Activities / Services", "${parsed.activities.size} / ${parsed.services.size}")
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun InstalledAppsTab(
    vm: KlyvoViewModel,
    apps: List<InstalledAppSummary>,
    includeSystem: Boolean,
    isRooted: Boolean,
    onToggleSystem: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onInspectAndEdit: (InstalledAppSummary) -> Unit,
    onExtractClick: (InstalledAppSummary) -> Unit,
    onOpenSystemDetails: (InstalledAppSummary) -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.packageName }) { app ->
                PixelSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.appName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(
                                "v${app.versionName} (${app.versionCode}) • ${1 + app.splitDirs.size} APK • ${formatBytes(app.apkTotalBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onOpenSystemDetails(app) }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "System App Info")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onInspectAndEdit(app) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Edit, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Edit")
                        }
                        OutlinedButton(onClick = { onExtractClick(app) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Archive, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(vm.t("pkg_extract"))
                        }
                        if (isRooted) {
                            OutlinedButton(onClick = { onRootUninstall(app.packageName) }) {
                                Text(vm.t("common_delete"))
                            }
                        }
                    }
                }
            }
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
            PixelSectionCard(title = "${fmt.displayName} (.${fmt.extension})") {
                PixelKeyValueRow("Container", fmt.containerSummary)
                PixelKeyValueRow("Manifest", fmt.manifestFormat)
                PixelKeyValueRow("Splits", fmt.splitSupport)
                PixelKeyValueRow("Signing", fmt.signingSpec)
                PixelKeyValueRow("OBB / Assets", fmt.obbSupport)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ManifestEditorBottomSheet(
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
            Text("Manifest & Metadata Editor", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(value = appLabel, onValueChange = { appLabel = it }, label = { Text("App Name") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = packageName, onValueChange = { packageName = it }, label = { Text("Bundle / Package Name") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = versionCodeStr, onValueChange = { versionCodeStr = it.filter { ch -> ch.isDigit() } }, label = { Text("Version Code") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = versionName, onValueChange = { versionName = it }, label = { Text("Version Name") }, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = minSdkStr, onValueChange = { minSdkStr = it.filter { ch -> ch.isDigit() } }, label = { Text("minSdk") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = targetSdkStr, onValueChange = { targetSdkStr = it.filter { ch -> ch.isDigit() } }, label = { Text("targetSdk") }, modifier = Modifier.weight(1f))
            }

            val currentCat = categories.firstOrNull { it.id == selectedCategoryId }
            ExposedDropdownMenuBox(expanded = categoryExpanded, onExpandedChange = { categoryExpanded = it }) {
                OutlinedTextField(
                    value = currentCat?.let { "${it.labelJa} / ${it.labelEn}" } ?: "Select Category",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("App Category") },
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
            OutlinedTextField(value = customCategoryTag, onValueChange = { customCategoryTag = it }, label = { Text("Sub-Category / Custom Classification") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = catFetchUrl, onValueChange = { catFetchUrl = it }, label = { Text("Category JSON URL") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { if (catFetchUrl.isNotBlank()) onFetchCategories(catFetchUrl) }) { Text("Fetch") }
                OutlinedButton(onClick = { showCatAddDialog = true }) { Icon(Icons.Filled.Add, contentDescription = "Add category") }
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
                OutlinedTextField(value = newPermInput, onValueChange = { newPermInput = it }, label = { Text("Add Permission") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = {
                    if (newPermInput.isNotBlank()) { addPermissions.add(newPermInput.trim()); newPermInput = "" }
                }) { Text("Add") }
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

            Text("Output Package Format", style = MaterialTheme.typography.titleSmall)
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
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
            ) {
                Icon(Icons.Filled.Build, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Patch, Repack & Sign (${outputFormat.displayName})")
            }
        }
    }

    if (showCatAddDialog) {
        var cCode by remember { mutableStateOf("CUSTOM_TAG") }
        var cJa by remember { mutableStateOf("") }
        var cEn by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCatAddDialog = false },
            title = { Text("Add Custom Category") },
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
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showCatAddDialog = false }) { Text("Cancel") } }
        )
    }
}
