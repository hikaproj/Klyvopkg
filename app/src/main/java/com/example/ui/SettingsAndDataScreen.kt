package com.example.ui

import android.os.Build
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
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import com.example.ui.theme.ThemeMode
import java.io.File

@Composable
fun SettingsAndDataScreen(vm: KlyvoViewModel) {
    val langCode by vm.i18n.currentLanguageCode.collectAsStateWithLifecycle()
    var subTab by remember { mutableIntStateOf(0) }
    if (subTab != 0) BackHandler { subTab = 0 }

    val tabLang = remember(langCode) { vm.t("settings_lang") }
    val tabData = remember(langCode) { vm.t("settings_backup") }
    val tabRoot = remember(langCode) { vm.t("settings_root") }
    val tabAbout = remember(langCode) { vm.t("settings_about") }

    val tabs = remember(langCode) {
        buildList {
            add(tabLang)
            if (BuildConfig.FEATURE_DATA_BACKUP) add(tabData)
            if (BuildConfig.FEATURE_ROOT_TOOLS) add(tabRoot)
            add(tabAbout)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        EditorialMasthead(
            indexTag = "04 / PREFERENCES",
            title = vm.t("settings_title"),
            subtitle = vm.t("settings_subtitle"),
            badgeText = langCode.uppercase()
        )
        Spacer(Modifier.height(6.dp))
        EditorialRuleTabs(
            tabs = tabs,
            selectedIndex = subTab.coerceIn(0, (tabs.size - 1).coerceAtLeast(0)),
            onSelect = { subTab = it }
        )
        Spacer(Modifier.height(10.dp))

        when (tabs.getOrNull(subTab) ?: "") {
            tabLang -> LanguagesTab(vm)
            tabData -> DataDependencyTab(vm)
            tabRoot -> RootConsoleTab(vm)
            else -> AboutLicenseTab(vm)
        }
    }
}

@Composable
private fun LanguagesTab(vm: KlyvoViewModel) {
    val languages by vm.i18n.availableLanguages.collectAsStateWithLifecycle()
    val currentCode by vm.i18n.currentLanguageCode.collectAsStateWithLifecycle()
    val selectedPref by vm.i18n.selectedPreference.collectAsStateWithLifecycle()
    val customPacks by vm.i18n.customPacks.collectAsStateWithLifecycle()
    val themeMode by vm.themeMode.collectAsStateWithLifecycle()
    val dynamicColor by vm.dynamicColor.collectAsStateWithLifecycle()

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
        EditorialPanel(title = vm.t("settings_theme"), indexLabel = "THEME", icon = Icons.Filled.Palette) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = themeMode == ThemeMode.AUTO,
                    onClick = { vm.setThemeMode(ThemeMode.AUTO) },
                    label = { Text(vm.t("settings_theme_auto")) }
                )
                FilterChip(
                    selected = themeMode == ThemeMode.LIGHT,
                    onClick = { vm.setThemeMode(ThemeMode.LIGHT) },
                    label = { Text(vm.t("settings_theme_light")) }
                )
                FilterChip(
                    selected = themeMode == ThemeMode.DARK,
                    onClick = { vm.setThemeMode(ThemeMode.DARK) },
                    label = { Text(vm.t("settings_theme_dark")) }
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(vm.t("settings_dynamic_color"), style = MaterialTheme.typography.bodySmall)
                    Switch(checked = dynamicColor, onCheckedChange = { vm.setDynamicColor(it) })
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        // System Auto Option Band
        EditorialBand {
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
                    Text("System -> ${vm.i18n.resolveSystemLanguageCode()} (${currentCode.uppercase()})", style = MaterialTheme.typography.labelSmall)
                }
                if (selectedPref == "auto") {
                    Icon(Icons.Filled.Check, contentDescription = "Auto active", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        EditorialPanel(title = vm.t("settings_lang_custom"), indexLabel = "JSON") {
            OutlinedTextField(
                value = customUrls,
                onValueChange = { customUrls = it },
                label = { Text("JSON URL (comma / newline)") },
                minLines = 1,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.importCustomLanguageUrls(customUrls) }) {
                    Icon(Icons.Filled.Language, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(vm.t("settings_lang_fetch"))
                }
                if (customPacks.isNotEmpty()) {
                    OutlinedButton(onClick = { vm.i18n.clearCustomLanguagePacks() }) {
                        Text("${vm.t("common_delete")} (${customPacks.size})")
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("${vm.t("settings_lang_search")} (${languages.size})") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(filtered, key = { it.code }) { lang ->
                val selected = selectedPref != "auto" && lang.code == currentCode
                EditorialPanel {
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
        EditorialPanel(title = vm.t("settings_backup"), indexLabel = "DATA") {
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
                    Text("${vm.t("settings_export")} (${selected.size})")
                }
                OutlinedButton(
                    onClick = { importBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Restore, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(vm.t("settings_import"))
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(vm.t("settings_overwrite"), style = MaterialTheme.typography.bodySmall)
                Switch(checked = overwriteImport, onCheckedChange = { overwriteImport = it })
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    selected.clear()
                    selected.addAll(DataModuleId.entries)
                }) { Text(vm.t("settings_select_all")) }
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
            val keySuffix = mod.id.name.lowercase()
            val title = vm.t("mod_title_$keySuffix")
            val desc = vm.t("mod_desc_$keySuffix")
            EditorialPanel {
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
                        Text(title, style = MaterialTheme.typography.titleSmall)
                        Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${formatBytes(mod.sizeBytes)} • ${mod.itemCountHint}", style = MaterialTheme.typography.labelSmall)
                        if (mod.id.dependsOn.isNotEmpty()) {
                            Text(
                                "${vm.t("settings_depends")}: ${mod.id.dependsOn.joinToString { vm.t("mod_title_${it.name.lowercase()}") }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (mod.dependents.isNotEmpty()) {
                            Text(
                                "${vm.t("settings_required_by")}: ${mod.dependents.joinToString { vm.t("mod_title_${it.name.lowercase()}") }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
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
            title = { Text(vm.t("common_delete")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(req.joinToString { vm.t("mod_title_${it.name.lowercase()}") })
                    if (cascaded.isNotEmpty()) {
                        Text(
                            "+ ${cascaded.joinToString(", ") { vm.t("mod_title_${it.name.lowercase()}") }}",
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
                }) { Text(vm.t("common_delete")) }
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
        EditorialPanel(title = vm.t("settings_root_env"), indexLabel = "SU") {
            EditorialSpecRow(
                vm.t("settings_root_status"),
                if (rootStatus.isRooted) vm.t("settings_root_granted") else vm.t("settings_root_not_rooted")
            )
            EditorialSpecRow(vm.t("settings_root_solution"), rootStatus.rootSolution)
            EditorialSpecRow("su Path", rootStatus.suBinaryPath ?: "-")
            EditorialSpecRow("SELinux", rootStatus.selinuxMode, showDivider = false)
            Spacer(Modifier.height(8.dp))
            Button(onClick = { vm.refreshRootStatus() }) { Text(vm.t("common_refresh")) }
        }

        EditorialPanel(title = vm.t("settings_root_shell"), indexLabel = "SH") {
            OutlinedTextField(value = cmdInput, onValueChange = { cmdInput = it }, label = { Text(vm.t("settings_root_cmd")) }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { vm.runRootCommand(cmdInput) }) {
                    Icon(Icons.Filled.Terminal, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(vm.t("settings_exec"))
                }
                OutlinedButton(onClick = { vm.runRootCommand("pm list packages -3") }) { Text("pm list -3") }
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
            title = { Text(vm.t("common_confirm")) },
            text = { Text("su -c \"${confirmRebootCmd}\"?") },
            confirmButton = {
                Button(onClick = {
                    vm.runRootCommand(confirmRebootCmd!!)
                    confirmRebootCmd = null
                }) { Text(vm.t("common_confirm")) }
            },
            dismissButton = { TextButton(onClick = { confirmRebootCmd = null }) { Text(vm.t("common_cancel")) } }
        )
    }
}

@Composable
private fun AboutLicenseTab(vm: KlyvoViewModel) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        EditorialPanel(title = vm.t("settings_about"), indexLabel = "INFO") {
            EditorialSpecRow(vm.t("settings_app_name"), "Klyvopkg")
            EditorialSpecRow(vm.t("settings_author"), "Hikaproj")
            EditorialSpecRow(vm.t("settings_license"), "MIT License")
            EditorialSpecRow(vm.t("pkg_bundle_id"), BuildConfig.APPLICATION_ID)
            EditorialSpecRow(vm.t("settings_version_label"), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            EditorialSpecRow(vm.t("settings_channel_label"), BuildConfig.BUILD_CHANNEL)
            EditorialSpecRow(vm.t("settings_langs_label"), BuildConfig.INCLUDED_LANGUAGES, showDivider = false)
        }
        EditorialPanel(title = "MIT License", indexLabel = "LEGAL") {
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
