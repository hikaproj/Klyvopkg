package com.example.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.example.BuildConfig
import com.example.browser.PluginPermission
import com.example.browser.PluginRunAt
import com.example.browser.SearchEngineOption
import com.example.ui.theme.JetBrainsMonoFamily
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    vm: KlyvoViewModel,
    onInspectDownloadedPackage: (File) -> Unit
) {
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val activeIdx by vm.activeTabIndex.collectAsStateWithLifecycle()
    val searchEngine by vm.searchEngine.collectAsStateWithLifecycle()
    val bookmarks by vm.browserBookmarks.collectAsStateWithLifecycle()
    val history by vm.browserHistory.collectAsStateWithLifecycle()
    val plugins by vm.browserPlugins.collectAsStateWithLifecycle()
    val pluginLogs by vm.pluginLogs.collectAsStateWithLifecycle()
    val lastDownloaded by vm.lastDownloadedFile.collectAsStateWithLifecycle()
    val langCode by vm.i18n.currentLanguageCode.collectAsStateWithLifecycle()

    val activeTab = tabs.getOrElse(activeIdx) { tabs.first() }
    var omniboxText by remember(activeTab.id, activeTab.url) { mutableStateOf(activeTab.url) }
    var progress by remember { mutableIntStateOf(100) }
    var findQuery by remember { mutableStateOf("") }
    var showFindBar by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var showPluginsDialog by remember { mutableStateOf(false) }
    var showBookmarksDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showSearchEngineDialog by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val pluginBridge = remember {
        vm.createPluginBridge(onInspectPackageFromPlugin = onInspectDownloadedPackage)
    }

    fun navigateToInput(input: String) {
        val trimmed = input.trim()
        val url = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> searchEngine.queryUrlPrefix + java.net.URLEncoder.encode(trimmed, "UTF-8")
        }
        vm.updateActiveTab { it.copy(url = url) }
        webViewRef?.loadUrl(url)
    }

    BackHandler(enabled = webViewRef?.canGoBack() == true) {
        webViewRef?.goBack()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Editorial Architectural Tab Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { idx, tab ->
                val isSelected = idx == activeIdx
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { vm.selectTab(idx) }
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (tab.isIncognito) {
                            Icon(
                                Icons.Filled.VisibilityOff,
                                contentDescription = vm.t("browser_tab_private"),
                                modifier = Modifier.size(14.dp).padding(end = 2.dp),
                                tint = if (isSelected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = tab.title.take(16).ifBlank { "Tab ${idx + 1}" },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { vm.closeTab(idx) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = vm.t("common_close"),
                                tint = if (isSelected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
            IconButton(onClick = { vm.openNewTab(incognito = false) }) {
                Icon(Icons.Filled.Add, contentDescription = vm.t("browser_new_tab"))
            }
            IconButton(onClick = { vm.openNewTab(url = searchEngine.homeUrl, incognito = true) }) {
                Icon(Icons.Filled.VisibilityOff, contentDescription = vm.t("browser_new_private_tab"))
            }
        }

        // Crisp Editorial Omnibox + Paste & Go + Reload
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (activeTab.url.startsWith("https://")) Icons.Filled.Lock else Icons.Filled.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (omniboxText.isEmpty()) {
                        Text(
                            vm.t("browser_omnibox_hint"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BasicTextField(
                        value = omniboxText,
                        onValueChange = { omniboxText = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { navigateToInput(omniboxText) }),
                        modifier = Modifier.fillMaxWidth().testTag("browser_omnibox")
                    )
                }
                IconButton(onClick = {
                    val clip = vm.readClipboardText()
                    if (!clip.isNullOrBlank()) {
                        omniboxText = clip
                        navigateToInput(clip)
                    } else {
                        vm.showMessage(vm.t("pkg_clipboard_empty"))
                    }
                }) {
                    Icon(Icons.Filled.ContentPaste, contentDescription = vm.t("browser_paste_go"), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { webViewRef?.reload() }) {
                    Icon(Icons.Filled.Refresh, contentDescription = vm.t("browser_reload"), modifier = Modifier.size(20.dp))
                }
            }
        }

        // Clean single-row Browser Controls + Overflow Menu
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { webViewRef?.goBack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = vm.t("common_back"))
                }
                IconButton(onClick = { webViewRef?.goForward() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = vm.t("browser_forward"))
                }
                IconButton(onClick = { navigateToInput(searchEngine.homeUrl) }) {
                    Icon(Icons.Filled.Home, contentDescription = vm.t("browser_home"))
                }
                val isBookmarked = bookmarks.any { it.url == activeTab.url }
                IconButton(onClick = { vm.addBrowserBookmark(activeTab.title, activeTab.url) }) {
                    Icon(
                        if (isBookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = vm.t("files_bookmark")
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (BuildConfig.FEATURE_BROWSER_PLUGINS) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { showPluginsDialog = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Extension, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "${vm.t("browser_plugins")} (${plugins.count { it.enabled }})",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }

                Box {
                    IconButton(onClick = { showOverflow = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Browser menu")
                    }
                    DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                        DropdownMenuItem(
                            text = { Text(vm.t("browser_bookmarks")) },
                            leadingIcon = { Icon(Icons.Filled.Bookmark, contentDescription = null) },
                            onClick = { showOverflow = false; showBookmarksDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text(vm.t("browser_history")) },
                            leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) },
                            onClick = { showOverflow = false; showHistoryDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text(vm.t("browser_find_page")) },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            onClick = { showOverflow = false; showFindBar = !showFindBar }
                        )
                        DropdownMenuItem(
                            text = { Text("${vm.t("browser_desktop_site")}: ${if (activeTab.desktopMode) "ON" else "OFF"}") },
                            leadingIcon = { Icon(Icons.Filled.DesktopWindows, contentDescription = null) },
                            onClick = {
                                showOverflow = false
                                vm.updateActiveTab { it.copy(desktopMode = !it.desktopMode) }
                                webViewRef?.reload()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("${vm.t("browser_force_dark")}: ${if (activeTab.forceDark) "ON" else "OFF"}") },
                            leadingIcon = { Icon(Icons.Filled.DarkMode, contentDescription = null) },
                            onClick = {
                                showOverflow = false
                                vm.updateActiveTab { it.copy(forceDark = !it.forceDark) }
                                webViewRef?.reload()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("${vm.t("browser_search_engine")} (${searchEngine.label})") },
                            onClick = { showOverflow = false; showSearchEngineDialog = true }
                        )
                    }
                }
            }
        }

        if (showFindBar) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = findQuery,
                    onValueChange = {
                        findQuery = it
                        webViewRef?.findAllAsync(it)
                    },
                    label = { Text(vm.t("browser_find_page")) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { webViewRef?.findNext(true) }) { Text(vm.t("browser_next")) }
                TextButton(onClick = { showFindBar = false; webViewRef?.clearMatches() }) { Text(vm.t("common_close")) }
            }
        }

        if (lastDownloaded != null && lastDownloaded!!.exists()) {
            val f = lastDownloaded!!
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(f.name, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    Button(onClick = { onInspectDownloadedPackage(f) }) { Text(vm.t("files_inspect_short")) }
                }
            }
        }

        if (progress in 1..99) {
            LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = !activeTab.isIncognito
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

                        if (BuildConfig.FEATURE_BROWSER_PLUGINS) {
                            addJavascriptInterface(pluginBridge, "KlyvoNative")
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                            override fun onReceivedTitle(view: WebView?, title: String?) {
                                if (!title.isNullOrBlank()) {
                                    vm.updateActiveTab { it.copy(title = title) }
                                }
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val u = request?.url?.toString() ?: return false
                                if (u.matches(Regex(".*\\.(apk|apks|xapk|apkm|aab)(\\?.*)?$", RegexOption.IGNORE_CASE))) {
                                    val name = u.substringAfterLast('/').substringBefore('?')
                                    vm.downloadFromBrowser(u, name)
                                    return true
                                }
                                return false
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                val u = url ?: return
                                if (BuildConfig.FEATURE_BROWSER_PLUGINS) {
                                    vm.matchingPluginsForUrl(u, PluginRunAt.DOCUMENT_START).forEach { plg ->
                                        view?.evaluateJavascript(vm.buildPluginScript(plg), null)
                                    }
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                val finalUrl = url ?: return
                                omniboxText = finalUrl
                                vm.updateActiveTab { it.copy(url = finalUrl) }
                                vm.recordHistory(view?.title ?: finalUrl, finalUrl, activeTab.isIncognito)
                                if (BuildConfig.FEATURE_BROWSER_PLUGINS) {
                                    vm.matchingPluginsForUrl(finalUrl, PluginRunAt.DOCUMENT_END).forEach { plg ->
                                        view?.evaluateJavascript(vm.buildPluginScript(plg), null)
                                    }
                                }
                            }
                        }

                        setDownloadListener { url, _, contentDisposition, _, _ ->
                            val name = contentDisposition
                                ?.substringAfter("filename=", "")
                                ?.trim('"', ' ')
                                ?.ifBlank { url.substringAfterLast('/').substringBefore('?') }
                                ?: "download.apk"
                            vm.downloadFromBrowser(url, name)
                        }

                        tag = activeTab.id
                        loadUrl(activeTab.url)
                        webViewRef = this
                    }
                },
                update = { wv ->
                    webViewRef = wv
                    wv.settings.userAgentString = if (activeTab.desktopMode) {
                        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
                    } else null
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                        WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, activeTab.forceDark)
                    }
                    if (wv.tag != activeTab.id) {
                        wv.tag = activeTab.id
                        wv.loadUrl(activeTab.url)
                    }
                }
            )
        }
    }

    if (showPluginsDialog) {
        var newName by remember { mutableStateOf("") }
        var newMatch by remember { mutableStateOf("*") }
        var newCss by remember { mutableStateOf("") }
        var newJs by remember { mutableStateOf("") }
        var runAt by remember { mutableStateOf(PluginRunAt.DOCUMENT_END) }
        val selectedPerms = remember {
            mutableStateListOf(PluginPermission.DOM, PluginPermission.UI_TOAST, PluginPermission.STORAGE)
        }
        var importUrl by remember { mutableStateOf("") }
        var pluginTab by remember { mutableIntStateOf(0) }

        AlertDialog(
            onDismissRequest = { showPluginsDialog = false },
            title = { Text("Klyvo Plugin SDK (window.klyvo v2.0)") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EditorialRuleTabs(
                        tabs = listOf(
                            vm.t("browser_plugin_installed"),
                            vm.t("browser_plugin_create"),
                            vm.t("browser_plugin_sdk")
                        ),
                        selectedIndex = pluginTab,
                        onSelect = { pluginTab = it }
                    )
                    when (pluginTab) {
                        0 -> {
                            plugins.forEach { p ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${p.name} v${p.version}", style = MaterialTheme.typography.titleSmall)
                                            Text(p.description, style = MaterialTheme.typography.bodySmall)
                                            Text(
                                                "Match: ${p.matchPattern} • ${p.runAt.name} • Perms: ${p.permissions.joinToString { it.name }}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Switch(checked = p.enabled, onCheckedChange = { vm.togglePlugin(p.id) })
                                        if (!p.isBuiltIn) {
                                            IconButton(onClick = { vm.deletePlugin(p.id) }) {
                                                Icon(Icons.Filled.Delete, contentDescription = vm.t("common_delete"))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        1 -> {
                            Text(vm.t("browser_plugin_import"), style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = importUrl,
                                    onValueChange = { importUrl = it },
                                    label = { Text("URL (.js / .json)") },
                                    modifier = Modifier.weight(1f)
                                )
                                Button(onClick = {
                                    if (importUrl.isNotBlank()) vm.importPluginFromUrl(importUrl)
                                }) { Text(vm.t("settings_import")) }
                            }
                            Text(vm.t("common_create"), style = MaterialTheme.typography.titleSmall)
                            OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text(vm.t("common_name")) }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = newMatch, onValueChange = { newMatch = it }, label = { Text("Match (* / *github*)") }, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PluginRunAt.entries.forEach { ra ->
                                    FilterChip(selected = runAt == ra, onClick = { runAt = ra }, label = { Text(ra.name) })
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                PluginPermission.entries.forEach { perm ->
                                    val on = perm in selectedPerms
                                    FilterChip(
                                        selected = on,
                                        onClick = { if (on) selectedPerms.remove(perm) else selectedPerms.add(perm) },
                                        label = { Text(perm.label) }
                                    )
                                }
                            }
                            OutlinedTextField(value = newCss, onValueChange = { newCss = it }, label = { Text("CSS") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = newJs, onValueChange = { newJs = it }, label = { Text("JS (window.klyvo)") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                            Button(onClick = {
                                if (newName.isNotBlank() && (newJs.isNotBlank() || newCss.isNotBlank())) {
                                    vm.addCustomPlugin(newName, newMatch, runAt, selectedPerms.toSet(), newCss, newJs)
                                    newName = ""; newCss = ""; newJs = ""
                                }
                            }) { Text(vm.t("common_save")) }
                        }
                        else -> {
                            Text(
                                """
                                window.klyvo API Reference:
                                • klyvo.ui.toast(msg)
                                • klyvo.ui.injectCss(css)
                                • klyvo.ui.addFloatingButton(label, fn)
                                • klyvo.storage.get(k) / set(k,v) / remove(k)
                                • klyvo.clipboard.copy(text)
                                • klyvo.pkg.inspectUrl(url)
                                • klyvo.net.fetchText(url)
                                • klyvo.page.info()
                                """.trimIndent(),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                            )
                            Text("${vm.t("browser_logs_label")} (${pluginLogs.size}):", style = MaterialTheme.typography.titleSmall)
                            pluginLogs.take(15).forEach { log ->
                                Text(log, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showPluginsDialog = false
                    webViewRef?.reload()
                }) { Text(vm.t("browser_plugin_apply")) }
            }
        )
    }

    if (showBookmarksDialog) {
        AlertDialog(
            onDismissRequest = { showBookmarksDialog = false },
            title = { Text(vm.t("browser_bookmarks")) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    bookmarks.forEach { b ->
                        Column(
                            modifier = Modifier.fillMaxWidth().clickable {
                                showBookmarksDialog = false
                                navigateToInput(b.url)
                            }.padding(vertical = 4.dp)
                        ) {
                            Text(b.title, style = MaterialTheme.typography.titleSmall)
                            Text(b.url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBookmarksDialog = false }) { Text(vm.t("common_close")) } }
        )
    }

    if (showHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = { Text(vm.t("browser_history")) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (history.isEmpty()) Text(vm.t("browser_no_history"))
                    history.take(30).forEach { h ->
                        Column(
                            modifier = Modifier.fillMaxWidth().clickable {
                                showHistoryDialog = false
                                navigateToInput(h.url)
                            }.padding(vertical = 4.dp)
                        ) {
                            Text(h.title, style = MaterialTheme.typography.bodySmall)
                            Text(h.url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHistoryDialog = false }) { Text(vm.t("common_close")) } }
        )
    }

    if (showSearchEngineDialog) {
        AlertDialog(
            onDismissRequest = { showSearchEngineDialog = false },
            title = { Text(vm.t("browser_search_engine")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SearchEngineOption.entries.forEach { opt ->
                        OutlinedButton(
                            onClick = {
                                vm.setSearchEngine(opt)
                                showSearchEngineDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(opt.label) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSearchEngineDialog = false }) { Text(vm.t("common_close")) } }
        )
    }
}
