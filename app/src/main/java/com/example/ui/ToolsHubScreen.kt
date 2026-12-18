package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.ui.theme.JetBrainsMonoFamily
import java.io.File

enum class ActiveToolScreen {
    HUB,
    FILES_AND_REMOTE,
    DEVICE_AND_BENCH,
    BROWSER
}

@Composable
fun ToolsHubScreen(
    vm: KlyvoViewModel,
    activeTool: ActiveToolScreen,
    onSelectTool: (ActiveToolScreen) -> Unit,
    onInspectPackageFile: (File) -> Unit,
    onJumpToPackages: () -> Unit
) {
    val storage by vm.storageOverview.collectAsStateWithLifecycle()
    val snap by vm.hardwareSnapshot.collectAsStateWithLifecycle()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val plugins by vm.browserPlugins.collectAsStateWithLifecycle()
    val langCode by vm.i18n.currentLanguageCode.collectAsStateWithLifecycle()

    if (activeTool != ActiveToolScreen.HUB) {
        BackHandler { onSelectTool(ActiveToolScreen.HUB) }
    }

    AnimatedContent(targetState = activeTool, label = "tools_transition") { tool ->
        when (tool) {
            ActiveToolScreen.HUB -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    EditorialMasthead(
                        indexTag = "03 / WORKBENCH",
                        title = vm.t("tools_title"),
                        subtitle = vm.t("tools_subtitle"),
                        badgeText = langCode.uppercase()
                    )

                    if (BuildConfig.FEATURE_FILE_MANAGER || BuildConfig.FEATURE_SFTP_FTP) {
                        EditorialIndexModule(
                            indexNumber = "01",
                            title = vm.t("tools_files_title"),
                            description = vm.t("tools_files_desc"),
                            statusBadge = "${formatBytes(storage.freeBytes)} ${vm.t("files_free_of")}",
                            icon = Icons.Filled.FolderOpen,
                            accentColor = MaterialTheme.colorScheme.primary,
                            onClick = { onSelectTool(ActiveToolScreen.FILES_AND_REMOTE) },
                            testTag = "tool_card_files"
                        )
                    }

                    if (BuildConfig.FEATURE_HARDWARE || BuildConfig.FEATURE_BENCHMARK) {
                        val hwBadge = snap?.let { "${it.cpuCores} ${vm.t("device_cores")} • ${it.batteryLevelPct}%" } ?: "SoC"
                        EditorialIndexModule(
                            indexNumber = "02",
                            title = vm.t("tools_device_title"),
                            description = vm.t("tools_device_desc"),
                            statusBadge = hwBadge,
                            icon = Icons.Filled.Memory,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            onClick = { onSelectTool(ActiveToolScreen.DEVICE_AND_BENCH) },
                            testTag = "tool_card_device"
                        )
                    }

                    if (BuildConfig.FEATURE_BROWSER) {
                        EditorialIndexModule(
                            indexNumber = "03",
                            title = vm.t("tools_browser_title"),
                            description = vm.t("tools_browser_desc"),
                            statusBadge = "${tabs.size} • ${plugins.count { it.enabled }} ${vm.t("browser_plugins")}",
                            icon = Icons.Filled.Public,
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            onClick = { onSelectTool(ActiveToolScreen.BROWSER) },
                            testTag = "tool_card_browser"
                        )
                    }

                    Spacer(Modifier.height(16.dp))
                }
            }

            ActiveToolScreen.FILES_AND_REMOTE -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    ToolHeaderBar(
                        indexTag = "03.1",
                        title = vm.t("tools_files_title"),
                        onBack = { onSelectTool(ActiveToolScreen.HUB) }
                    )
                    FilesAndRemoteScreen(
                        vm = vm,
                        onJumpToPackages = onJumpToPackages
                    )
                }
            }

            ActiveToolScreen.DEVICE_AND_BENCH -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    ToolHeaderBar(
                        indexTag = "03.2",
                        title = vm.t("tools_device_title"),
                        onBack = { onSelectTool(ActiveToolScreen.HUB) }
                    )
                    DeviceAndBenchScreen(vm = vm)
                }
            }

            ActiveToolScreen.BROWSER -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    ToolHeaderBar(
                        indexTag = "03.3",
                        title = vm.t("tools_browser_title"),
                        onBack = { onSelectTool(ActiveToolScreen.HUB) }
                    )
                    BrowserScreen(
                        vm = vm,
                        onInspectDownloadedPackage = onInspectPackageFile
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolHeaderBar(indexTag: String, title: String, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("tool_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = title)
            }
            Text(
                text = indexTag,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
        }
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun EditorialIndexModule(
    indexNumber: String,
    title: String,
    description: String,
    statusBadge: String,
    icon: ImageVector,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(106.dp)
                    .background(accentColor)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = indexNumber,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            color = accentColor,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = icon,
                            contentDescription = title,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    EditorialTag(text = statusBadge)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
