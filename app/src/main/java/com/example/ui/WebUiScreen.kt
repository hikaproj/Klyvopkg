package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Http
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Send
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.server.WebServerConfig
import com.example.ui.theme.JetBrainsMonoFamily
import java.io.File

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebUiScreen(
    vm: KlyvoViewModel,
    onInspectInboxPackage: (File) -> Unit
) {
    val context = LocalContext.current
    val state by vm.webServer.state.collectAsStateWithLifecycle()
    val langCode by vm.i18n.currentLanguageCode.collectAsStateWithLifecycle()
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
        PixelHeroCard(
            title = vm.t("webui_title"),
            subtitle = vm.t("webui_subtitle"),
            icon = Icons.Filled.Http,
            badgeText = if (state.isRunning) "LIVE :${state.config.port}" else "IDLE"
        )

        // Primary Start / Stop & URL Card
        PixelSectionCard {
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
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.activeUrl,
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Klyvopkg WebUI", state.activeUrl))
                            vm.showMessage("URL copied")
                        }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy URL")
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
                        .height(360.dp)
                        .clip(RoundedCornerShape(18.dp)),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            webViewClient = WebViewClient()
                            loadUrl(previewUrl)
                        }
                    }
                )
            }
        }

        // Configuration Card
        PixelSectionCard(title = "Server & Scope Configuration (${langCode.uppercase()})") {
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
            Spacer(Modifier.height(8.dp))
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
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = rootScope,
                onValueChange = { rootScope = it },
                label = { Text(vm.t("webui_scope")) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            ToggleRow("File Browse & Download", allowBrowse) { allowBrowse = it }
            ToggleRow("File Upload", allowUpload) { allowUpload = it }
            ToggleRow("Remote Package Push", allowPkg) { allowPkg = it }
            ToggleRow("Bidirectional Text Transfer", allowText) { allowText = it }
            ToggleRow("Installed Apps Read & APK Pull", allowApps) { allowApps = it }
        }

        if (state.uploadedPackagePaths.isNotEmpty()) {
            PixelSectionCard(title = "Uploaded Packages Inbox") {
                state.uploadedPackagePaths.take(6).forEach { p ->
                    val f = File(p)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(f.name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        AssistChip(onClick = { onInspectInboxPackage(f) }, label = { Text("Inspect") })
                    }
                }
            }
        }

        PixelSectionCard(title = vm.t("webui_text_transfer")) {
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
                    Icon(Icons.Filled.Send, contentDescription = "Send")
                }
            }
            state.receivedTexts.take(8).forEach { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
        }

        if (state.requestLogs.isNotEmpty()) {
            PixelSectionCard(title = vm.t("webui_logs")) {
                state.requestLogs.take(12).forEach { l ->
                    Text(l, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
