package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
                    PixelHeroCard(
                        title = vm.t("tools_title"),
                        subtitle = vm.t("tools_subtitle"),
                        icon = Icons.Filled.Build,
                        badgeText = langCode.uppercase()
                    )

                    if (BuildConfig.FEATURE_FILE_MANAGER || BuildConfig.FEATURE_SFTP_FTP) {
                        ToolBentoCard(
                            title = vm.t("tools_files_title"),
                            description = vm.t("tools_files_desc"),
                            statusBadge = "${formatBytes(storage.freeBytes)} free",
                            icon = Icons.Filled.FolderOpen,
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            iconContainerColor = MaterialTheme.colorScheme.primary,
                            onClick = { onSelectTool(ActiveToolScreen.FILES_AND_REMOTE) },
                            testTag = "tool_card_files"
                        )
                    }

                    if (BuildConfig.FEATURE_CPUZ || BuildConfig.FEATURE_BENCHMARK) {
                        val hwBadge = snap?.let { "${it.cpuCores} Cores • ${it.batteryLevelPct}%" } ?: "CPU-Z"
                        ToolBentoCard(
                            title = vm.t("tools_device_title"),
                            description = vm.t("tools_device_desc"),
                            statusBadge = hwBadge,
                            icon = Icons.Filled.Memory,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            iconContainerColor = MaterialTheme.colorScheme.secondary,
                            onClick = { onSelectTool(ActiveToolScreen.DEVICE_AND_BENCH) },
                            testTag = "tool_card_device"
                        )
                    }

                    if (BuildConfig.FEATURE_BROWSER) {
                        ToolBentoCard(
                            title = vm.t("tools_browser_title"),
                            description = vm.t("tools_browser_desc"),
                            statusBadge = "${tabs.size} Tab • ${plugins.count { it.enabled }} Plugins",
                            icon = Icons.Filled.Public,
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                            iconContainerColor = MaterialTheme.colorScheme.tertiary,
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
                        title = vm.t("tools_device_title"),
                        onBack = { onSelectTool(ActiveToolScreen.HUB) }
                    )
                    DeviceAndBenchScreen(vm = vm)
                }
            }

            ActiveToolScreen.BROWSER -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    ToolHeaderBar(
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
private fun ToolHeaderBar(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("tool_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ToolBentoCard(
    title: String,
    description: String,
    statusBadge: String,
    icon: ImageVector,
    containerColor: Color,
    iconContainerColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(iconContainerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                    ) {
                        Text(
                            text = statusBadge,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
