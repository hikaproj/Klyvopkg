package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.core.DataModuleId
import com.example.ui.theme.JetBrainsMonoFamily
import java.io.File

@Composable
fun SettingsAndDataScreen(vm: KlyvoViewModel) {
    val langCode by vm.i18n.currentLanguageCode.collectAsStateWithLifecycle()
    var subTab by remember { mutableIntStateOf(0) }
    if (subTab != 0) BackHandler { subTab = 0 }

    val tabs = buildList {
        add(vm.t("settings_lang"))
        if (BuildConfig.FEATURE_DATA_BACKUP) add(vm.t("settings_backup"))
        if (BuildConfig.FEATURE_ROOT_TOOLS) add(vm.t("settings_root"))
        add(vm.t("settings_about"))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        PixelHeroCard(
            title = vm.t("settings_title"),
            subtitle = vm.t("settings_subtitle"),
            icon = Icons.Filled.Settings,
            badgeText = langCode.uppercase()
        )
        Spacer(Modifier.height(12.dp))
        PixelPillTabs(
            tabs = tabs,
            selectedIndex = subTab.coerceIn(0, (tabs.size - 1).coerceAtLeast(0)),
            onSelect = { subTab = it }
        )
        Spacer(Modifier.height(12.dp))

        when (tabs.getOrNull(subTab) ?: "") {
            vm.t("settings_lang") -> LanguagesTab(vm)
            vm.t("settings_backup") -> DataDependencyTab(vm)
            vm.t("settings_root") -> RootConsoleTab(vm)
            else -> AboutLicenseTab()
        }
    }
}

@Composable
private fun LanguagesTab(vm: KlyvoViewModel) {
    val languages by vm.i18n.availableLanguages.collectAsStateWithLifecycle()
    val currentCode by vm.i18n.currentLanguageCode.collectAsStateWithLifecycle()
    val selectedPref by vm.i18n.selectedPreference.collectAsStateWithLifecycle()
    val customPacks by vm.i18n.customPacks.collectAsStateWithLifecycle()

    var search by remember { mutableStateOf("") }
    var customUrls by remember { mutableStateOf("") }

    val filtered = remember(languages, search) {
        if (search.isBlank()) languages
        else languages.filter {
            it.nativeName.contains(search, true) ||
                it.englishName.contains(search, true) ||
                it.japaneseName.contains(search, true) ||
                it.code.contains(search, true)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // System Auto Option Card
        PixelSectionCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { vm.i18n.setLanguage("auto") },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(vm.t("settings_lang_auto"), style = MaterialTheme.typography.titleSmall)
                    Text("System Locale -> ${vm.i18n.resolveSystemLanguageCode()} (Active: $currentCode)", style = MaterialTheme.typography.labelSmall)
                }
                if (selectedPref == "auto") {
                    Icon(Icons.Filled.Check, contentDescription = "Auto active", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        PixelSectionCard(title = "Custom Language Pack URLs (JSON)") {
            OutlinedTextField(
                value = customUrls,
                onValueChange = { customUrls = it },
                label = { Text("JSON language URLs (newline / comma separated)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.importCustomLanguageUrls(customUrls) }) {
                    Icon(Icons.Filled.Language, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Fetch & Apply")
                }
                if (customPacks.isNotEmpty()) {
                    OutlinedButton(onClick = { vm.i18n.clearCustomLanguagePacks() }) {
                        Text("Clear Custom (${customPacks.size})")
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Search ${languages.size} languages (日本語 / English / ISO)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(filtered, key = { it.code }) { lang ->
                val selected = selectedPref != "auto" && lang.code == currentCode
                PixelSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { vm.i18n.setLanguage(lang.code) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${lang.nativeName} (${lang.code})", style = MaterialTheme.typography.titleSmall)
                            Text("${lang.japaneseName} • ${lang.englishName}${if (lang.isRtl) " • RTL" else ""}", style = MaterialTheme.typography.labelSmall)
                        }
                        if (selected) {
                            Icon(Icons.Filled.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DataDependencyTab(vm: KlyvoViewModel) {
    val modules by vm.dataModules.collectAsStateWithLifecycle()
    val selected = remember { mutableStateListOf<DataModuleId>() }
    var pendingBackupFile by remember { mutableStateOf<File?>(null) }
    var deleteDialogInfo by remember { mutableStateOf<Pair<Set<DataModuleId>, Set<DataModuleId>>?>(null) }
    var overwriteImport by remember { mutableStateOf(true) }

    val saveBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val f = pendingBackupFile
        if (uri != null && f != null) vm.exportFileToUri(f, uri)
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importBackup(uri, overwrite = overwriteImport)
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PixelSectionCard(title = "Dependency-Safe Granular Actions") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = selected.isNotEmpty(),
                    onClick = {
                        vm.exportBackup(selected.toSet(), includeDeps = true) { file ->
                            pendingBackupFile = file
                            saveBackupLauncher.launch(file.name)
                        }
                    },
                    modifier = Modifier.weight(1f).testTag("export_backup_button")
                ) {
                    Icon(Icons.Filled.Backup, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Export (${selected.size})")
                }
                OutlinedButton(
                    onClick = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Restore, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Import")
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Overwrite existing on import", style = MaterialTheme.typography.bodySmall)
                Switch(checked = overwriteImport, onCheckedChange = { overwriteImport = it })
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    selected.clear()
                    selected.addAll(DataModuleId.entries)
                }) { Text("Select All") }
                OutlinedButton(
                    enabled = selected.isNotEmpty(),
                    onClick = {
                        val req = selected.toSet()
                        val impact = vm.resolveDeleteImpact(req)
                        deleteDialogInfo = req to impact.blockedOrCascaded
                    }
                ) {
                    Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(4.dp))
                    Text(vm.t("common_delete"))
                }
            }
        }

        modules.forEach { mod ->
            val checked = mod.id in selected
            PixelSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (checked) selected.remove(mod.id) else selected.add(mod.id)
                    },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = checked, onCheckedChange = {
                        if (it) selected.add(mod.id) else selected.remove(mod.id)
                    })
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${mod.id.titleJa} (${mod.id.titleEn})", style = MaterialTheme.typography.titleSmall)
                        Text(mod.id.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${formatBytes(mod.sizeBytes)} • ${mod.itemCountHint}", style = MaterialTheme.typography.labelSmall)
                        if (mod.id.dependsOn.isNotEmpty()) {
                            Text("Depends on: ${mod.id.dependsOn.joinToString { it.titleEn }}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        if (mod.dependents.isNotEmpty()) {
                            Text("Required by: ${mod.dependents.joinToString { it.titleEn }}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (deleteDialogInfo != null) {
        val (req, cascaded) = deleteDialogInfo!!
        AlertDialog(
            onDismissRequest = { deleteDialogInfo = null },
            title = { Text("Dependency Check") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Selected: ${req.joinToString { it.titleEn }}")
                    if (cascaded.isNotEmpty()) {
                        Text(
                            "Dependent modules will also be removed safely:\n• ${cascaded.joinToString("\n• ") { it.titleEn }}",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.deleteDataModules(req, cascade = true)
                    selected.clear()
                    deleteDialogInfo = null
                }) { Text(if (cascaded.isNotEmpty()) "Cascade Delete" else vm.t("common_delete")) }
            },
            dismissButton = { TextButton(onClick = { deleteDialogInfo = null }) { Text(vm.t("common_cancel")) } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RootConsoleTab(vm: KlyvoViewModel) {
    val rootStatus by vm.rootShell.status.collectAsStateWithLifecycle()
    val output by vm.rootOutput.collectAsStateWithLifecycle()
    var cmdInput by remember { mutableStateOf("id && getenforce") }
    var confirmRebootCmd by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PixelSectionCard(title = "Root Environment") {
            PixelKeyValueRow("Status", if (rootStatus.isRooted) "Root Granted" else "Not Rooted / Denied")
            PixelKeyValueRow("Solution", rootStatus.rootSolution)
            PixelKeyValueRow("su Path", rootStatus.suBinaryPath ?: "Not found")
            PixelKeyValueRow("SELinux", rootStatus.selinuxMode)
            Spacer(Modifier.height(8.dp))
            Button(onClick = { vm.refreshRootStatus() }) { Text(vm.t("common_refresh")) }
        }

        PixelSectionCard(title = "Root Shell (su -c)") {
            OutlinedTextField(value = cmdInput, onValueChange = { cmdInput = it }, label = { Text("Shell command") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { vm.runRootCommand(cmdInput) }) {
                    Icon(Icons.Filled.Terminal, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Execute")
                }
                OutlinedButton(onClick = { vm.runRootCommand("pm list packages -3") }) { Text("3rd-party pkgs") }
                OutlinedButton(onClick = { confirmRebootCmd = "svc power reboot" }) { Text("Reboot") }
                OutlinedButton(onClick = { confirmRebootCmd = "reboot recovery" }) { Text("Recovery") }
                OutlinedButton(onClick = { confirmRebootCmd = "reboot bootloader" }) { Text("Bootloader") }
            }
            if (output.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(output, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (confirmRebootCmd != null) {
        AlertDialog(
            onDismissRequest = { confirmRebootCmd = null },
            title = { Text("Confirm Root Power Action") },
            text = { Text("Execute: su -c \"${confirmRebootCmd}\"?") },
            confirmButton = {
                Button(onClick = {
                    vm.runRootCommand(confirmRebootCmd!!)
                    confirmRebootCmd = null
                }) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { confirmRebootCmd = null }) { Text(vm.t("common_cancel")) } }
        )
    }
}

@Composable
private fun AboutLicenseTab() {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PixelSectionCard(title = "Klyvopkg Build Info") {
            PixelKeyValueRow("App Name", "Klyvopkg")
            PixelKeyValueRow("Author", "Hikaproj")
            PixelKeyValueRow("License", "MIT License")
            PixelKeyValueRow("Bundle ID", BuildConfig.APPLICATION_ID)
            PixelKeyValueRow("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            PixelKeyValueRow("Channel", BuildConfig.BUILD_CHANNEL)
            PixelKeyValueRow("Included Languages", BuildConfig.INCLUDED_LANGUAGES)
        }
        PixelSectionCard(title = "MIT License") {
            Text(
                """
                MIT License

                Copyright (c) 2026 Hikaproj

                Permission is hereby granted, free of charge, to any person obtaining a copy
                of this software and associated documentation files (the "Software"), to deal
                in the Software without restriction, including without limitation the rights
                to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
                copies of the Software, and to permit persons to whom the Software is
                furnished to do so, subject to the following conditions:

                The above copyright notice and this permission notice shall be included in all
                copies or substantial portions of the Software.

                THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
                IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
                FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
                AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
                LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
                OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
                SOFTWARE.
                """.trimIndent(),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily)
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}
