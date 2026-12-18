package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.server.WebServerConfig
import com.example.ui.theme.EditorialSuccessGreen
import com.example.ui.theme.JetBrainsMonoFamily
import java.io.File

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WebUiScreen(
    vm: KlyvoViewModel,
    onInspectInboxPackage: (File) -> Unit
) {
    val context = LocalContext.current
    val state by vm.webServer.state.collectAsStateWithLifecycle()
    val langCode by vm.i18n.currentLanguageCode.collectAsStateWithLifecycle()
    val containers by vm.containers.collectAsStateWithLifecycle()
    val hosts = remember(state.isRunning) { vm.webServer.getAvailableBindHosts() }

    var bindHost by remember { mutableStateOf(state.config.bindHost) }
    var portStr by remember { mutableStateOf(state.config.port.toString()) }
    var rootScope by remember { mutableStateOf(state.config.sharedRootPath) }
    var accessPin by remember { mutableStateOf(state.config.accessPin) }
    var allowBrowse by remember { mutableStateOf(state.config.allowFileBrowse) }
    var allowUpload by remember { mutableStateOf(state.config.allowFileUpload) }
    var allowPkg by remember { mutableStateOf(state.config.allowPackageUpload) }
    var allowText by remember { mutableStateOf(state.config.allowTextTransfer) }
    var allowApps by remember { mutableStateOf(state.config.allowAppManagement) }
    var hostExpanded by remember { mutableStateOf(false) }
    var sendTextInput by remember { mutableStateOf("") }
    var showInlinePreview by remember { mutableStateOf(false) }
    var showAdvancedConfig by remember { mutableStateOf(!state.isRunning) }
    var containerStageFile by remember { mutableStateOf<File?>(null) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        vm.startWebServer(
            WebServerConfig(
                bindHost = bindHost,
                port = portStr.toIntOrNull() ?: 8080,
                sharedRootPath = rootScope,
                allowFileBrowse = allowBrowse,
                allowFileUpload = allowUpload,
                allowPackageUpload = allowPkg,
                allowTextTransfer = allowText,
                allowAppManagement = allowApps,
                accessPin = accessPin
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        EditorialMasthead(
            indexTag = "02 / REMOTE CONSOLE",
            title = vm.t("webui_title"),
            subtitle = vm.t("webui_subtitle"),
            badgeText = if (state.isRunning) "${vm.t("webui_status_live")} :${state.config.port}" else vm.t("webui_status_idle")
        )

        // Primary Start / Stop & Live Status Console
        EditorialBand {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (state.isRunning) EditorialSuccessGreen else MaterialTheme.colorScheme.outline)
                )
                Text(
                    text = if (state.isRunning) "${vm.t("webui_status_live")} • ${state.config.bindHost}:${state.config.port}" else vm.t("webui_status_idle"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                EditorialTag(text = langCode.uppercase())
            }
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!state.isRunning) {
                    Button(
                        onClick = {
                            val cfg = WebServerConfig(
                                bindHost = bindHost.trim(),
                                port = portStr.toIntOrNull() ?: 8080,
                                sharedRootPath = rootScope.trim(),
                                allowFileBrowse = allowBrowse,
                                allowFileUpload = allowUpload,
                                allowPackageUpload = allowPkg,
                                allowTextTransfer = allowText,
                                allowAppManagement = allowApps,
                                accessPin = accessPin.trim()
                            )
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                vm.startWebServer(cfg)
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).testTag("start_webserver_button")
                    ) {
                        Icon(Icons.Filled.PowerSettingsNew, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(vm.t("webui_start"))
                    }
                } else {
                    Button(
                        onClick = {
                            showInlinePreview = false
                            vm.stopWebServer()
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        modifier = Modifier.weight(1f).testTag("stop_webserver_button")
                    ) {
                        Icon(Icons.Filled.PowerSettingsNew, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(vm.t("webui_stop"))
                    }
                    OutlinedButton(
                        onClick = { showInlinePreview = !showInlinePreview },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Language, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (showInlinePreview) vm.t("webui_hide_preview") else vm.t("webui_open_preview"))
                    }
                }
            }

            if (state.isRunning) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.activeUrl,
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { vm.copyToClipboard("Klyvopkg WebUI", state.activeUrl) }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = vm.t("common_copy"))
                        }
                    }
                }
            }

            if (showInlinePreview && state.isRunning) {
                Spacer(Modifier.height(12.dp))
                val previewUrl = if (state.config.accessPin.isNotBlank()) {
                    "http://127.0.0.1:${state.config.port}/?pin=${state.config.accessPin}"
                } else {
                    "http://127.0.0.1:${state.config.port}/"
                }
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(440.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = WebViewClient()
                            loadUrl(previewUrl)
                        }
                    }
                )
            }
        }

        // Collapsible Server Configuration
        EditorialPanel {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text(vm.t("webui_config_title"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = { showAdvancedConfig = !showAdvancedConfig }) {
                    Icon(
                        if (showAdvancedConfig) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null
                    )
                    Text(if (showAdvancedConfig) vm.t("common_close") else vm.t("common_edit"))
                }
            }

            AnimatedVisibility(visible = showAdvancedConfig) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    ExposedDropdownMenuBox(expanded = hostExpanded, onExpandedChange = { hostExpanded = it }) {
                        OutlinedTextField(
                            value = bindHost,
                            onValueChange = { bindHost = it },
                            label = { Text(vm.t("webui_bind_host")) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = hostExpanded) },
                            modifier = Modifier.menuAnchor().fillMaxWidth()
                        )
                        ExposedDropdownMenu(expanded = hostExpanded, onDismissRequest = { hostExpanded = false }) {
                            hosts.forEach { h ->
                                DropdownMenuItem(text = { Text(h) }, onClick = { bindHost = h; hostExpanded = false })
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = portStr,
                            onValueChange = { portStr = it.filter { c -> c.isDigit() } },
                            label = { Text(vm.t("webui_port")) },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = accessPin,
                            onValueChange = { accessPin = it },
                            label = { Text(vm.t("webui_pin")) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = rootScope,
                        onValueChange = { rootScope = it },
                        label = { Text(vm.t("webui_scope")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    ToggleRow(vm.t("webui_perm_browse"), allowBrowse) { allowBrowse = it }
                    ToggleRow(vm.t("webui_perm_upload"), allowUpload) { allowUpload = it }
                    ToggleRow(vm.t("webui_perm_pkg"), allowPkg) { allowPkg = it }
                    ToggleRow(vm.t("webui_perm_text"), allowText) { allowText = it }
                    ToggleRow(vm.t("webui_perm_apps"), allowApps) { allowApps = it }
                }
            }
        }

        if (state.uploadedPackagePaths.isNotEmpty()) {
            EditorialPanel(title = vm.t("webui_inbox_title"), indexLabel = "INBOX", icon = Icons.Filled.Inventory2) {
                state.uploadedPackagePaths.take(6).forEach { p ->
                    val f = File(p)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text(formatBytes(f.length()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AssistChip(onClick = { onInspectInboxPackage(f) }, label = { Text(vm.t("common_open")) })
                            AssistChip(onClick = { containerStageFile = f }, label = { Text(vm.t("pkg_install_container")) })
                        }
                    }
                }
            }
        }

        // Bidirectional Clipboard & Text Bridge
        EditorialPanel(title = vm.t("webui_text_transfer"), indexLabel = "CLIP") {
            OutlinedButton(
                onClick = { vm.sendClipboardToWebUi() },
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().testTag("push_clipboard_webui_button")
            ) {
                Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(vm.t("webui_send_clipboard"))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = sendTextInput,
                    onValueChange = { sendTextInput = it },
                    label = { Text(vm.t("webui_send_text")) },
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    vm.webServer.pushDeviceText(sendTextInput)
                    sendTextInput = ""
                }) {
                    Icon(Icons.Filled.Send, contentDescription = vm.t("webui_send_text"))
                }
            }
            state.receivedTexts.take(8).forEach { msg ->
                val cleanBody = msg.replace(Regex("^\\[(Web|Device)]\\s*"), "")
                val foundUrl = vm.extractFirstUrl(cleanBody)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            msg,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        if (foundUrl != null) {
                            IconButton(onClick = { vm.inspectUrl(foundUrl) }) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = vm.t("webui_inspect_url"), modifier = Modifier.size(18.dp))
                            }
                        }
                        IconButton(onClick = { vm.copyToClipboard("WebUI Bridge", cleanBody) }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = vm.t("common_copy"), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        if (state.requestLogs.isNotEmpty()) {
            EditorialPanel(title = vm.t("webui_logs"), indexLabel = "HTTP") {
                state.requestLogs.take(12).forEach { l ->
                    Text(l, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (containerStageFile != null) {
        val f = containerStageFile!!
        ContainerTargetPickerDialog(
            vm = vm,
            containers = containers,
            showKeepDataToggle = false,
            onDismiss = { containerStageFile = null },
            onSelect = { cid, _ ->
                containerStageFile = null
                vm.stageFileToContainer(f, cid)
            }
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
