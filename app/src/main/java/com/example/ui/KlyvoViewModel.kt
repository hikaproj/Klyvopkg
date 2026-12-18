package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.KlyvoApp
import com.example.MainActivity
import com.example.browser.BrowserBookmark
import com.example.browser.BrowserHistoryItem
import com.example.browser.BrowserPlugin
import com.example.browser.BrowserTabState
import com.example.browser.KlyvoPluginBridge
import com.example.browser.PluginPermission
import com.example.browser.PluginRunAt
import com.example.browser.SearchEngineOption
import com.example.container.ContainerAppRecord
import com.example.container.ContainerLaunchResult
import com.example.container.KlyvoContainer
import com.example.core.DataModuleId
import com.example.core.DataModuleStats
import com.example.core.RootExecResult
import com.example.ui.theme.ThemeMode
import com.example.files.FileBookmark
import com.example.files.FileChecksums
import com.example.files.FileNodeItem
import com.example.files.RemoteFavorite
import com.example.files.RemoteFileEntry
import com.example.files.RemotePreset
import com.example.files.StorageOverview
import com.example.hardware.BenchmarkRecord
import com.example.hardware.BenchmarkSuiteType
import com.example.hardware.HardwareSnapshot
import com.example.pkg.AppCategoryItem
import com.example.pkg.InstalledAppSummary
import com.example.pkg.ManifestEditRequest
import com.example.pkg.PackageFormat
import com.example.pkg.ParsedPackageInfo
import com.example.server.KlyvoWebForegroundService
import com.example.server.WebServerConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

class KlyvoViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as KlyvoApp

    val i18n = app.i18n
    val webServer = app.webServer
    val categoryCatalog = app.categoryCatalog
    val rootShell = app.rootShell

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    // --- Theme State ---
    private val themePrefFile = File(app.filesDir, "theme_pref.txt")
    private val _themeMode = MutableStateFlow(loadThemeMode())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _dynamicColor = MutableStateFlow(loadDynamicColor())
    val dynamicColor: StateFlow<Boolean> = _dynamicColor.asStateFlow()

    // --- Packages & Container State ---
    private val _parsedPackage = MutableStateFlow<ParsedPackageInfo?>(null)
    val parsedPackage: StateFlow<ParsedPackageInfo?> = _parsedPackage.asStateFlow()

    private val _isPackageBusy = MutableStateFlow(false)
    val isPackageBusy: StateFlow<Boolean> = _isPackageBusy.asStateFlow()

    private val _lastBuiltFile = MutableStateFlow<File?>(null)
    val lastBuiltFile: StateFlow<File?> = _lastBuiltFile.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppSummary>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppSummary>> = _installedApps.asStateFlow()

    private val _includeSystemApps = MutableStateFlow(false)
    val includeSystemApps: StateFlow<Boolean> = _includeSystemApps.asStateFlow()

    companion object {
        const val ACTION_LAUNCH_CONTAINER_APP = "com.hikaproj.app.klyvopkg.ACTION_LAUNCH_CONTAINER_APP"
        const val EXTRA_CONTAINER_ID = "extra_container_id"
        const val EXTRA_PACKAGE_NAME = "extra_package_name"
    }

    val containers: StateFlow<List<KlyvoContainer>> = app.containerEngine.containers
    private val _activeContainerId = MutableStateFlow("default")
    val activeContainerId: StateFlow<String> = _activeContainerId.asStateFlow()

    private val _launchRuntimeDialogState = MutableStateFlow<ContainerLaunchResult?>(null)
    val launchRuntimeDialogState: StateFlow<ContainerLaunchResult?> = _launchRuntimeDialogState.asStateFlow()

    private val _pendingPackagesSubTab = MutableStateFlow<Int?>(null)
    val pendingPackagesSubTab: StateFlow<Int?> = _pendingPackagesSubTab.asStateFlow()

    // --- Files & Remote State ---
    private val _leftPath = MutableStateFlow(app.fileManager.defaultStartPath())
    val leftPath: StateFlow<String> = _leftPath.asStateFlow()

    private val _rightPath = MutableStateFlow(File(app.filesDir, "pkg_outputs").absolutePath)
    val rightPath: StateFlow<String> = _rightPath.asStateFlow()

    private val _leftFiles = MutableStateFlow<List<FileNodeItem>>(emptyList())
    val leftFiles: StateFlow<List<FileNodeItem>> = _leftFiles.asStateFlow()

    private val _rightFiles = MutableStateFlow<List<FileNodeItem>>(emptyList())
    val rightFiles: StateFlow<List<FileNodeItem>> = _rightFiles.asStateFlow()

    private val _fileUseRoot = MutableStateFlow(false)
    val fileUseRoot: StateFlow<Boolean> = _fileUseRoot.asStateFlow()

    private val _fileShowHidden = MutableStateFlow(true)
    val fileShowHidden: StateFlow<Boolean> = _fileShowHidden.asStateFlow()

    private val _fileBookmarks = MutableStateFlow(app.fileManager.loadBookmarks())
    val fileBookmarks: StateFlow<List<FileBookmark>> = _fileBookmarks.asStateFlow()

    private val _storageOverview = MutableStateFlow(app.fileManager.getStorageOverview(app.filesDir.absolutePath))
    val storageOverview: StateFlow<StorageOverview> = _storageOverview.asStateFlow()

    private val _remotePresets = MutableStateFlow(app.remoteTransfer.loadPresets())
    val remotePresets: StateFlow<List<RemotePreset>> = _remotePresets.asStateFlow()

    private val _remoteFavorites = MutableStateFlow(app.remoteTransfer.loadFavorites())
    val remoteFavorites: StateFlow<List<RemoteFavorite>> = _remoteFavorites.asStateFlow()

    private val _activeRemotePreset = MutableStateFlow<RemotePreset?>(null)
    val activeRemotePreset: StateFlow<RemotePreset?> = _activeRemotePreset.asStateFlow()

    private val _remotePath = MutableStateFlow("/")
    val remotePath: StateFlow<String> = _remotePath.asStateFlow()

    private val _remoteEntries = MutableStateFlow<List<RemoteFileEntry>>(emptyList())
    val remoteEntries: StateFlow<List<RemoteFileEntry>> = _remoteEntries.asStateFlow()

    private val _windowsDrives = MutableStateFlow<List<String>>(emptyList())
    val windowsDrives: StateFlow<List<String>> = _windowsDrives.asStateFlow()

    // --- Hardware & Benchmark State ---
    private val _hardwareSnapshot = MutableStateFlow<HardwareSnapshot?>(null)
    val hardwareSnapshot: StateFlow<HardwareSnapshot?> = _hardwareSnapshot.asStateFlow()

    private val _benchmarkHistory = MutableStateFlow(app.benchmarkEngine.loadHistory())
    val benchmarkHistory: StateFlow<List<BenchmarkRecord>> = _benchmarkHistory.asStateFlow()

    private val _runningBenchmark = MutableStateFlow<BenchmarkSuiteType?>(null)
    val runningBenchmark: StateFlow<BenchmarkSuiteType?> = _runningBenchmark.asStateFlow()

    private val _benchmarkProgress = MutableStateFlow(0f)
    val benchmarkProgress: StateFlow<Float> = _benchmarkProgress.asStateFlow()

    // --- Browser State (Google default) ---
    private val _tabs = MutableStateFlow(
        listOf(BrowserTabState("tab_1", "Google", "https://www.google.com"))
    )
    val tabs: StateFlow<List<BrowserTabState>> = _tabs.asStateFlow()

    private val _activeTabIndex = MutableStateFlow(0)
    val activeTabIndex: StateFlow<Int> = _activeTabIndex.asStateFlow()

    private val _searchEngine = MutableStateFlow(SearchEngineOption.GOOGLE)
    val searchEngine: StateFlow<SearchEngineOption> = _searchEngine.asStateFlow()

    private val _browserBookmarks = MutableStateFlow(app.browserRepo.loadBookmarks())
    val browserBookmarks: StateFlow<List<BrowserBookmark>> = _browserBookmarks.asStateFlow()

    private val _browserHistory = MutableStateFlow(app.browserRepo.loadHistory())
    val browserHistory: StateFlow<List<BrowserHistoryItem>> = _browserHistory.asStateFlow()

    private val _browserPlugins = MutableStateFlow(app.browserRepo.loadPlugins())
    val browserPlugins: StateFlow<List<BrowserPlugin>> = _browserPlugins.asStateFlow()

    val pluginLogs: StateFlow<List<String>> = app.browserRepo.pluginLogs

    private val _lastDownloadedFile = MutableStateFlow<File?>(null)
    val lastDownloadedFile: StateFlow<File?> = _lastDownloadedFile.asStateFlow()

    // --- Data & Root State ---
    private val _dataModules = MutableStateFlow(app.dataManager.inspectAllModules())
    val dataModules: StateFlow<List<DataModuleStats>> = _dataModules.asStateFlow()

    private val _rootOutput = MutableStateFlow("")
    val rootOutput: StateFlow<String> = _rootOutput.asStateFlow()

    init {
        refreshFiles(isLeft = true)
        refreshFiles(isLeft = false)
        viewModelScope.launch {
            app.rootShell.refreshStatus()
            refreshInstalledApps()
            refreshHardware()
        }
    }

    fun t(key: String): String = app.i18n.t(key)

    private fun loadThemeMode(): ThemeMode {
        return runCatching {
            if (!themePrefFile.exists()) ThemeMode.AUTO
            else ThemeMode.valueOf(themePrefFile.readText().lines().firstOrNull()?.trim() ?: "AUTO")
        }.getOrDefault(ThemeMode.AUTO)
    }

    private fun loadDynamicColor(): Boolean {
        return runCatching {
            if (!themePrefFile.exists()) false
            else themePrefFile.readText().lines().getOrNull(1)?.trim()?.toBooleanStrictOrNull() ?: false
        }.getOrDefault(false)
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        runCatching { themePrefFile.writeText("${mode.name}\n${_dynamicColor.value}") }
    }

    fun setDynamicColor(enabled: Boolean) {
        _dynamicColor.value = enabled
        runCatching { themePrefFile.writeText("${_themeMode.value.name}\n$enabled") }
    }

    fun showMessage(msg: String) {
        _toastMessage.value = msg
    }

    fun clearMessage() {
        _toastMessage.value = null
    }

    // --- Clipboard Utilities ---
    fun readClipboardText(): String? {
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        val item = clip.getItemAt(0)
        return item.coerceToText(app)?.toString()?.trim()?.takeIf { it.isNotBlank() }
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        showMessage("${t("common_copy")}: ${text.take(40)}")
    }

    fun extractFirstUrl(raw: String): String? {
        val match = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE).find(raw)
        return match?.value?.trimEnd('.', ',', ')', ']')
    }

    fun inspectFromClipboard(onReady: () -> Unit = {}) {
        val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip
        val firstItem = if (clip != null && clip.itemCount > 0) clip.getItemAt(0) else null
        val clipUri = firstItem?.uri
        if (clipUri != null) {
            inspectUris(listOf(clipUri))
            onReady()
            return
        }
        val text = firstItem?.coerceToText(app)?.toString()?.trim().orEmpty()
        if (text.isBlank()) {
            showMessage(t("pkg_clipboard_empty"))
            return
        }
        val url = extractFirstUrl(text)
        if (url != null) {
            inspectUrl(url)
            onReady()
            return
        }
        if (text.startsWith("content://") || text.startsWith("file://")) {
            inspectUris(listOf(Uri.parse(text)))
            onReady()
            return
        }
        val candidateFile = File(text.removePrefix("file://"))
        if (candidateFile.exists() && candidateFile.isFile) {
            inspectLocalFile(candidateFile, onReady)
            return
        }
        val pkgMatch = _installedApps.value.firstOrNull {
            it.packageName.equals(text, ignoreCase = true)
        }
        if (pkgMatch != null) {
            inspectInstalledApp(pkgMatch, onReady)
            return
        }
        showMessage(t("pkg_clipboard_empty"))
    }

    fun sendClipboardToWebUi() {
        val text = readClipboardText()
        if (text.isNullOrBlank()) {
            showMessage(t("pkg_clipboard_empty"))
            return
        }
        webServer.pushDeviceText(text)
        showMessage("${t("webui_send_clipboard")}: ${text.take(36)}")
    }

    // --- Packages ---
    fun inspectUris(uris: List<Uri>) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.packageEngine.inspectFromUris(uris)
                .onSuccess { _parsedPackage.value = it }
                .onFailure { showMessage("${t("msg_inspect_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun inspectUrl(url: String) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.packageEngine.inspectFromUrl(url)
                .onSuccess { _parsedPackage.value = it }
                .onFailure { showMessage("${t("msg_url_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun inspectLocalFile(file: File, onReady: () -> Unit = {}) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.packageEngine.inspectLocalFile(file)
                .onSuccess {
                    _parsedPackage.value = it
                    onReady()
                }
                .onFailure { showMessage("${t("msg_inspect_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun editAndRepack(edit: ManifestEditRequest) {
        val current = _parsedPackage.value ?: return
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.packageEngine.editAndRepack(current, edit)
                .onSuccess { file ->
                    _lastBuiltFile.value = file
                    refreshFiles(isLeft = false)
                    refreshDataModules()
                    showMessage("${t("msg_built_signed")}: ${file.name}")
                }
                .onFailure { showMessage("${t("msg_repack_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun refreshInstalledApps(includeSystem: Boolean = _includeSystemApps.value) {
        _includeSystemApps.value = includeSystem
        viewModelScope.launch {
            _installedApps.value = app.packageEngine.getInstalledApps(app.rootShell, includeSystem)
        }
    }

    fun inspectInstalledApp(item: InstalledAppSummary, onReady: () -> Unit) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.packageEngine.inspectInstalledApp(item)
                .onSuccess {
                    _parsedPackage.value = it
                    onReady()
                }
                .onFailure { showMessage("${t("msg_inspect_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun extractInstalledApp(item: InstalledAppSummary, format: PackageFormat) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.packageEngine.extractInstalledApp(item, format)
                .onSuccess { f ->
                    _lastBuiltFile.value = f
                    refreshFiles(isLeft = false)
                    showMessage("${t("msg_extracted")} (${format.displayName}): ${f.name}")
                }
                .onFailure { showMessage("${t("msg_extract_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun fetchCategoriesFromUrl(url: String) {
        viewModelScope.launch {
            app.categoryCatalog.fetchFromUrl(url)
                .onSuccess { count -> showMessage("${t("msg_loaded_categories")}: $count") }
                .onFailure { showMessage("${t("msg_cat_failed")}: ${it.message}") }
        }
    }

    fun addCustomCategory(id: Int, code: String, labelJa: String, labelEn: String) {
        app.categoryCatalog.addCustomCategory(
            AppCategoryItem(id, code, labelEn, labelJa, 24, "Custom", "User added")
        )
        showMessage("${t("msg_added_category")}: $labelJa")
    }

    fun installBuiltPackageWithRoot(file: File) {
        viewModelScope.launch {
            if (!app.rootShell.status.value.isRooted) {
                showMessage("${t("settings_root_env")}: ${t("settings_root_not_rooted")}")
                return@launch
            }
            _isPackageBusy.value = true
            val res = if (file.extension.equals("apk", true)) {
                app.rootShell.installSingleApkWithRoot(file)
            } else {
                val tmpDir = File(app.cacheDir, "root_install_${System.currentTimeMillis()}").apply { mkdirs() }
                app.fileManager.extractArchive(file.absolutePath, tmpDir.absolutePath)
                val apks = tmpDir.walkTopDown().filter { it.isFile && it.extension.equals("apk", true) }.toList()
                val r = app.rootShell.installSplitApksWithRoot(apks)
                tmpDir.deleteRecursively()
                r
            }
            _isPackageBusy.value = false
            if (res.exitCode == 0) {
                showMessage(t("msg_root_install_ok"))
                refreshInstalledApps()
            } else {
                showMessage("${t("msg_root_install_failed")}: ${res.stderr.ifBlank { res.stdout }}")
            }
        }
    }

    fun uninstallInstalledApp(packageName: String) {
        try {
            val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(intent)
        } catch (e: Exception) {
            showMessage("Uninstall intent failed: ${e.message}")
        }
    }

    fun openPlayStoreListing(packageName: String) {
        try {
            val intent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=$packageName")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(intent)
        } catch (e: Exception) {
            showMessage("Open store failed: ${e.message}")
        }
    }

    // --- Klyvo Containers ---
    fun selectContainer(id: String) {
        _activeContainerId.value = id
    }

    fun dismissLaunchRuntimeDialog() {
        _launchRuntimeDialogState.value = null
    }

    fun consumePendingPackagesSubTab() {
        _pendingPackagesSubTab.value = null
    }

    fun handleIncomingShortcutIntent(intent: Intent?) {
        if (intent?.action != ACTION_LAUNCH_CONTAINER_APP) return
        val cid = intent.getStringExtra(EXTRA_CONTAINER_ID) ?: return
        val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: return
        _activeContainerId.value = cid
        _pendingPackagesSubTab.value = 1
        launchContainerApp(cid, pkg)
    }

    fun createContainer(name: String, desc: String) {
        viewModelScope.launch {
            app.containerEngine.createContainer(name, desc)
                .onSuccess { c ->
                    _activeContainerId.value = c.id
                    refreshDataModules()
                    showMessage("${t("msg_created_container")}: ${c.name}")
                }
                .onFailure { showMessage(it.message ?: t("msg_export_failed")) }
        }
    }

    fun cloneContainer(sourceId: String, newName: String) {
        viewModelScope.launch {
            app.containerEngine.cloneContainer(sourceId, newName)
                .onSuccess { c ->
                    _activeContainerId.value = c.id
                    refreshDataModules()
                    showMessage("${t("msg_cloned_container")}: ${c.name}")
                }
                .onFailure { showMessage(it.message ?: t("msg_export_failed")) }
        }
    }

    fun deleteContainer(containerId: String) {
        viewModelScope.launch {
            app.containerEngine.deleteContainer(containerId)
                .onSuccess {
                    if (_activeContainerId.value == containerId) _activeContainerId.value = "default"
                    refreshDataModules()
                    showMessage(t("msg_deleted_container"))
                }
                .onFailure { showMessage(it.message ?: t("msg_export_failed")) }
        }
    }

    fun exportContainerBundle(containerId: String, onDone: (File) -> Unit = {}) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.containerEngine.exportContainerBundle(containerId)
                .onSuccess { file ->
                    _lastBuiltFile.value = file
                    refreshFiles(isLeft = false)
                    showMessage("${t("msg_container_exported")}: ${file.name}")
                    onDone(file)
                }
                .onFailure { showMessage("${t("msg_export_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun importContainerBundle(uri: Uri) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.containerEngine.importContainerBundle(uri)
                .onSuccess { c ->
                    _activeContainerId.value = c.id
                    refreshDataModules()
                    showMessage("${t("msg_container_imported")}: ${c.name}")
                }
                .onFailure { showMessage("${t("msg_import_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun moveOrCopyContainerApp(
        sourceContainerId: String,
        targetContainerId: String,
        packageName: String,
        move: Boolean,
        includeData: Boolean
    ) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.containerEngine.moveOrCopyApp(sourceContainerId, targetContainerId, packageName, move, includeData)
                .onSuccess { rec ->
                    _activeContainerId.value = targetContainerId
                    refreshDataModules()
                    showMessage("${t("msg_migrated_app")}: ${rec.appLabel}")
                }
                .onFailure { showMessage("${t("msg_export_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun installParsedToContainer(containerId: String, keepData: Boolean = true) {
        val current = _parsedPackage.value ?: return
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.containerEngine.installOrReinstallPackage(containerId, current, _lastBuiltFile.value, keepData)
                .onSuccess { rec ->
                    _activeContainerId.value = containerId
                    refreshDataModules()
                    showMessage("${rec.appLabel} v${rec.versionName}")
                }
                .onFailure { showMessage("${t("msg_repack_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun stageFileToContainer(file: File, containerId: String, onReady: () -> Unit = {}) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.packageEngine.inspectLocalFile(file)
                .onSuccess { parsed ->
                    _parsedPackage.value = parsed
                    app.containerEngine.installOrReinstallPackage(containerId, parsed, file, keepDataOnReinstall = true)
                        .onSuccess { rec ->
                            _activeContainerId.value = containerId
                            refreshDataModules()
                            showMessage("${rec.appLabel} v${rec.versionName}")
                            onReady()
                        }
                        .onFailure { showMessage("${t("msg_repack_failed")}: ${it.message}") }
                }
                .onFailure { showMessage("${t("msg_inspect_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun installInstalledAppToContainer(appSummary: InstalledAppSummary, containerId: String) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.containerEngine.installFromInstalledApp(containerId, appSummary, keepDataOnReinstall = true)
                .onSuccess { rec ->
                    _activeContainerId.value = containerId
                    refreshDataModules()
                    showMessage("${rec.appLabel} v${rec.versionName}")
                }
                .onFailure { showMessage("${t("msg_repack_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun reinstallInContainer(containerId: String, packageName: String) {
        viewModelScope.launch {
            app.containerEngine.reinstallInContainer(containerId, packageName)
                .onSuccess { rec -> showMessage("${t("msg_reinstalled_count")} #${rec.reinstallCount}: ${rec.appLabel}") }
                .onFailure { showMessage("${t("msg_repack_failed")}: ${it.message}") }
        }
    }

    fun toggleContainerAppFreeze(containerId: String, packageName: String) {
        viewModelScope.launch {
            app.containerEngine.toggleFreeze(containerId, packageName)
                .onSuccess { frozen -> showMessage(if (frozen) t("msg_frozen") else t("msg_unfrozen")) }
                .onFailure { showMessage("${t("msg_export_failed")}: ${it.message}") }
        }
    }

    fun wipeContainerAppData(containerId: String, packageName: String) {
        viewModelScope.launch {
            app.containerEngine.wipeContainerAppData(containerId, packageName)
                .onSuccess {
                    refreshDataModules()
                    showMessage(t("msg_wiped_data"))
                }
                .onFailure { showMessage("${t("msg_export_failed")}: ${it.message}") }
        }
    }

    fun uninstallFromContainer(containerId: String, packageName: String) {
        viewModelScope.launch {
            app.containerEngine.uninstallFromContainer(containerId, packageName)
                .onSuccess {
                    refreshDataModules()
                    showMessage(t("msg_removed_container"))
                }
                .onFailure { showMessage("${t("msg_export_failed")}: ${it.message}") }
        }
    }

    fun exportContainerAppWithOptions(
        containerId: String,
        packageName: String,
        targetFormat: PackageFormat,
        includeData: Boolean,
        onDone: (File) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.containerEngine.exportContainerAppWithOptions(containerId, packageName, targetFormat, includeData)
                .onSuccess { f ->
                    _lastBuiltFile.value = f
                    refreshFiles(isLeft = false)
                    showMessage("${t("msg_exported")}: ${f.name}")
                    onDone(f)
                }
                .onFailure { showMessage("${t("msg_export_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun exportContainerApp(containerId: String, packageName: String, onDone: (File) -> Unit = {}) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.containerEngine.exportContainerAppArchive(containerId, packageName)
                .onSuccess { f ->
                    _lastBuiltFile.value = f
                    refreshFiles(isLeft = false)
                    showMessage("${t("msg_exported")}: ${f.name}")
                    onDone(f)
                }
                .onFailure { showMessage("${t("msg_export_failed")}: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun launchContainerApp(containerId: String, packageName: String) {
        viewModelScope.launch {
            app.containerEngine.launchAppInContainer(containerId, packageName)
                .onSuccess { res ->
                    if (res.launchedOnHost) {
                        showMessage("${t("cnt_launched_host")}: ${res.record.appLabel} (${res.isolatedTag})")
                    } else {
                        _launchRuntimeDialogState.value = res
                    }
                }
                .onFailure { err ->
                    if (err.message == "FROZEN_APP") {
                        showMessage(t("cnt_launch_blocked_frozen"))
                    } else {
                        showMessage("${t("msg_export_failed")}: ${err.message}")
                    }
                }
        }
    }

    fun installContainerAppWithRootAndLaunch(rec: ContainerAppRecord, containerId: String) {
        viewModelScope.launch {
            if (!app.rootShell.status.value.isRooted) {
                showMessage("${t("settings_root_env")}: ${t("settings_root_not_rooted")}")
                return@launch
            }
            _isPackageBusy.value = true
            val pkgDir = File(rec.appRootPath, "package")
            val apks = pkgDir.walkTopDown().filter { it.isFile && it.extension.equals("apk", true) }.toList()
            val installRes = when {
                apks.size == 1 -> app.rootShell.installSingleApkWithRoot(apks.first())
                apks.size > 1 -> app.rootShell.installSplitApksWithRoot(apks)
                else -> {
                    val primary = File(pkgDir, rec.primaryStagedFile)
                    if (primary.exists()) {
                        val tmpDir = File(app.cacheDir, "cnt_root_${System.currentTimeMillis()}").apply { mkdirs() }
                        app.fileManager.extractArchive(primary.absolutePath, tmpDir.absolutePath)
                        val extractedApks = tmpDir.walkTopDown().filter { it.isFile && it.extension.equals("apk", true) }.toList()
                        val r = if (extractedApks.size == 1) {
                            app.rootShell.installSingleApkWithRoot(extractedApks.first())
                        } else {
                            app.rootShell.installSplitApksWithRoot(extractedApks)
                        }
                        tmpDir.deleteRecursively()
                        r
                    } else RootExecResult(-1, "", "No APK payload found")
                }
            }
            _isPackageBusy.value = false
            if (installRes.exitCode == 0) {
                showMessage(t("msg_root_install_ok"))
                refreshInstalledApps()
                _launchRuntimeDialogState.value = null
                launchContainerApp(containerId, rec.packageName)
            } else {
                showMessage("${t("msg_root_install_failed")}: ${installRes.stderr.ifBlank { installRes.stdout }}")
            }
        }
    }

    fun pinContainerAppShortcut(container: KlyvoContainer, rec: ContainerAppRecord) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(app)) {
            showMessage(t("cnt_shortcut_unsupported"))
            return
        }
        val shortcutId = "klyvo_cnt_${container.id}_${rec.packageName}".take(64)
        val launchIntent = Intent(app, MainActivity::class.java).apply {
            action = ACTION_LAUNCH_CONTAINER_APP
            putExtra(EXTRA_CONTAINER_ID, container.id)
            putExtra(EXTRA_PACKAGE_NAME, rec.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val iconBitmap = buildContainerShortcutBitmap(rec, container.isolatedTag)
        val shortcut = ShortcutInfoCompat.Builder(app, shortcutId)
            .setShortLabel("${rec.appLabel} (${container.isolatedTag})".take(25))
            .setLongLabel("${rec.appLabel} • ${container.name}")
            .setIcon(IconCompat.createWithBitmap(iconBitmap))
            .setIntent(launchIntent)
            .build()
        val ok = ShortcutManagerCompat.requestPinShortcut(app, shortcut, null)
        showMessage(if (ok) t("cnt_shortcut_requested") else t("cnt_shortcut_unsupported"))
    }

    private fun buildContainerShortcutBitmap(rec: ContainerAppRecord, tag: String): Bitmap {
        val hostBmp = runCatching {
            app.packageManager.getApplicationIcon(rec.packageName).toBitmap(192, 192)
        }.getOrNull()
        val bmp = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (hostBmp != null) {
            canvas.drawBitmap(hostBmp, 0f, 0f, null)
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#141311") }
            canvas.drawRoundRect(RectF(0f, 0f, 192f, 192f), 40f, 40f, bgPaint)
            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D94E1F") }
            canvas.drawRect(0f, 0f, 20f, 192f, accentPaint)
            val letter = rec.appLabel.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "K"
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 84f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(letter, 102f, 118f, textPaint)
        }
        // Container tag pill badge in bottom-right
        val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D94E1F") }
        canvas.drawRoundRect(RectF(86f, 132f, 186f, 184f), 14f, 14f, badgeBg)
        val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(tag.take(7), 136f, 167f, badgeText)
        return bmp
    }

    fun listContainerFiles(rec: ContainerAppRecord): List<File> = app.containerEngine.listStagedFiles(rec)

    fun shareFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(app, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(Intent.createChooser(intent, file.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            showMessage("${t("msg_export_failed")}: ${e.message}")
        }
    }

    fun exportFileToUri(srcFile: File, destUri: Uri) {
        viewModelScope.launch {
            runCatching {
                app.contentResolver.openOutputStream(destUri)?.use { out ->
                    srcFile.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Cannot open output stream")
            }.onSuccess {
                showMessage("${t("msg_exported")}: ${srcFile.name}")
            }.onFailure {
                showMessage("${t("msg_export_failed")}: ${it.message}")
            }
        }
    }

    // --- Files & Remote ---
    fun refreshFiles(isLeft: Boolean, targetPath: String? = null) {
        val path = targetPath ?: if (isLeft) _leftPath.value else _rightPath.value
        viewModelScope.launch {
            app.fileManager.listDirectory(path, _fileUseRoot.value, _fileShowHidden.value)
                .onSuccess { items ->
                    if (isLeft) {
                        _leftPath.value = path
                        _leftFiles.value = items
                    } else {
                        _rightPath.value = path
                        _rightFiles.value = items
                    }
                    _storageOverview.value = app.fileManager.getStorageOverview(path)
                }
                .onFailure { showMessage(it.message ?: "Cannot open directory") }
        }
    }

    fun toggleFileRoot(enabled: Boolean) {
        _fileUseRoot.value = enabled
        refreshFiles(true)
        refreshFiles(false)
    }

    fun toggleFileHidden(enabled: Boolean) {
        _fileShowHidden.value = enabled
        refreshFiles(true)
        refreshFiles(false)
    }

    fun getQuickRoots() = app.fileManager.getQuickRoots()

    fun addFileBookmark(label: String, path: String) {
        val updated = _fileBookmarks.value + FileBookmark("bm_${System.currentTimeMillis()}", label, path)
        _fileBookmarks.value = updated
        app.fileManager.saveBookmarks(updated)
    }

    fun removeBookmark(id: String) {
        val updated = _fileBookmarks.value.filterNot { it.id == id }
        _fileBookmarks.value = updated
        app.fileManager.saveBookmarks(updated)
    }

    fun createFolder(parentPath: String, name: String, isLeft: Boolean) {
        viewModelScope.launch {
            app.fileManager.createFolder(parentPath, name, _fileUseRoot.value)
                .onSuccess { refreshFiles(isLeft) }
                .onFailure { showMessage("Mkdir failed: ${it.message}") }
        }
    }

    fun copyOrMoveAcrossPanes(srcPath: String, destDir: String, move: Boolean) {
        viewModelScope.launch {
            app.fileManager.copyOrMove(srcPath, destDir, move, _fileUseRoot.value)
                .onSuccess {
                    refreshFiles(true)
                    refreshFiles(false)
                    showMessage(if (move) t("msg_moved") else t("msg_copied"))
                }
                .onFailure { showMessage("${t("msg_export_failed")}: ${it.message}") }
        }
    }

    fun deleteFileNode(path: String, isLeft: Boolean) {
        viewModelScope.launch {
            app.fileManager.delete(path, _fileUseRoot.value)
                .onSuccess { refreshFiles(isLeft) }
                .onFailure { showMessage("${t("msg_export_failed")}: ${it.message}") }
        }
    }

    fun renameFileNode(path: String, newName: String, isLeft: Boolean) {
        viewModelScope.launch {
            app.fileManager.rename(path, newName, _fileUseRoot.value)
                .onSuccess { refreshFiles(isLeft) }
                .onFailure { showMessage("${t("msg_export_failed")}: ${it.message}") }
        }
    }

    fun compressFiles(paths: List<String>, outZip: String, isLeft: Boolean) {
        viewModelScope.launch {
            app.fileManager.compressToZip(paths, outZip)
                .onSuccess {
                    refreshFiles(isLeft)
                    showMessage("${t("msg_exported")}: ${it.name}")
                }
                .onFailure { showMessage("${t("msg_export_failed")}: ${it.message}") }
        }
    }

    fun extractArchive(zipPath: String, destDir: String, isLeft: Boolean) {
        viewModelScope.launch {
            app.fileManager.extractArchive(zipPath, destDir)
                .onSuccess {
                    refreshFiles(isLeft)
                    showMessage("${t("msg_extracted")}: ${it.name}")
                }
                .onFailure { showMessage("${t("msg_extract_failed")}: ${it.message}") }
        }
    }

    suspend fun readFileContent(path: String, hexMode: Boolean): Result<String> =
        app.fileManager.readTextOrHex(path, hexMode, _fileUseRoot.value)

    suspend fun computeFileChecksums(path: String): Result<FileChecksums> =
        app.fileManager.computeChecksums(path)

    // --- Remote SFTP / FTP ---
    fun saveRemotePreset(preset: RemotePreset) {
        val updated = (_remotePresets.value.filterNot { it.id == preset.id } + preset)
        _remotePresets.value = updated
        app.remoteTransfer.savePresets(updated)
    }

    fun deleteRemotePreset(presetId: String) {
        val updatedPresets = _remotePresets.value.filterNot { it.id == presetId }
        val updatedFavs = _remoteFavorites.value.filterNot { it.presetId == presetId }
        _remotePresets.value = updatedPresets
        _remoteFavorites.value = updatedFavs
        app.remoteTransfer.savePresets(updatedPresets)
        app.remoteTransfer.saveFavorites(updatedFavs)
    }

    fun addRemoteFavorite(presetId: String, label: String, path: String) {
        val updated = _remoteFavorites.value + RemoteFavorite("rf_${System.currentTimeMillis()}", presetId, label, path)
        _remoteFavorites.value = updated
        app.remoteTransfer.saveFavorites(updated)
    }

    fun connectRemote(preset: RemotePreset) {
        viewModelScope.launch {
            app.remoteTransfer.connect(preset)
                .onSuccess { startDir ->
                    _activeRemotePreset.value = preset
                    _remotePath.value = startDir
                    listRemoteDir(startDir)
                    if (preset.isWindowsHost) {
                        _windowsDrives.value = app.remoteTransfer.detectWindowsDrives()
                    } else {
                        _windowsDrives.value = emptyList()
                    }
                    showMessage("${t("msg_connected")}: ${preset.host}")
                }
                .onFailure { showMessage("${t("msg_connect_failed")}: ${it.message}") }
        }
    }

    fun probeWindowsDrives() {
        viewModelScope.launch {
            _windowsDrives.value = app.remoteTransfer.detectWindowsDrives()
            if (_windowsDrives.value.isEmpty()) {
                showMessage("${t("files_probe_drives")} -> /C:/")
            }
        }
    }

    fun listRemoteDir(path: String) {
        viewModelScope.launch {
            app.remoteTransfer.list(path)
                .onSuccess {
                    _remotePath.value = path
                    _remoteEntries.value = it
                }
                .onFailure { showMessage("${t("msg_connect_failed")}: ${it.message}") }
        }
    }

    fun disconnectRemote() {
        viewModelScope.launch {
            app.remoteTransfer.disconnect()
            _activeRemotePreset.value = null
            _remoteEntries.value = emptyList()
            _windowsDrives.value = emptyList()
        }
    }

    fun downloadRemoteFile(entry: RemoteFileEntry, inspectAfter: Boolean, onInspectReady: () -> Unit = {}) {
        viewModelScope.launch {
            app.remoteTransfer.downloadFile(entry.fullPath, entry.name)
                .onSuccess { file ->
                    showMessage("${t("msg_downloaded")}: ${file.name}")
                    if (inspectAfter) {
                        inspectLocalFile(file, onInspectReady)
                    }
                }
                .onFailure { showMessage("${t("msg_download_failed")}: ${it.message}") }
        }
    }

    fun uploadLocalToRemote(localFile: File) {
        viewModelScope.launch {
            app.remoteTransfer.uploadFile(localFile, _remotePath.value)
                .onSuccess {
                    listRemoteDir(_remotePath.value)
                    showMessage("${t("msg_uploaded")}: ${localFile.name}")
                }
                .onFailure { showMessage("${t("msg_upload_failed")}: ${it.message}") }
        }
    }

    // --- Web Server ---
    fun startWebServer(config: WebServerConfig) {
        webServer.start(config)
            .onSuccess { url ->
                val svcIntent = Intent(app, KlyvoWebForegroundService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    app.startForegroundService(svcIntent)
                } else {
                    app.startService(svcIntent)
                }
                showMessage("${t("msg_webserver_started")}: $url")
            }
            .onFailure { showMessage("${t("msg_webserver_error")}: ${it.message}") }
    }

    fun stopWebServer() {
        webServer.stop()
        val svcIntent = Intent(app, KlyvoWebForegroundService::class.java).apply {
            action = KlyvoWebForegroundService.ACTION_STOP
        }
        app.startService(svcIntent)
    }

    // --- Hardware & Benchmarks ---
    fun refreshHardware() {
        viewModelScope.launch {
            _hardwareSnapshot.value = app.hardwareInspector.collectSnapshot()
        }
    }

    fun runBenchmark(type: BenchmarkSuiteType, hasCameraPermission: Boolean) {
        if (_runningBenchmark.value != null) return
        viewModelScope.launch {
            _runningBenchmark.value = type
            _benchmarkProgress.value = 0f
            val onProg: (Float) -> Unit = { _benchmarkProgress.value = it }
            runCatching {
                when (type) {
                    BenchmarkSuiteType.CPU -> app.benchmarkEngine.runCpuBenchmark(onProg)
                    BenchmarkSuiteType.GPU -> app.benchmarkEngine.runGpuBenchmark(onProg)
                    BenchmarkSuiteType.STORAGE -> app.benchmarkEngine.runStorageBenchmark(onProg)
                    BenchmarkSuiteType.DISPLAY -> app.benchmarkEngine.runDisplayBenchmark(onProg)
                    BenchmarkSuiteType.CAMERA -> app.benchmarkEngine.runCameraBenchmark(hasCameraPermission, onProg)
                }
            }.onSuccess { rec ->
                _benchmarkHistory.value = app.benchmarkEngine.saveRecord(rec)
                refreshDataModules()
                showMessage("${t("bench_${type.name.lowercase()}_title")}: ${rec.score}")
            }.onFailure {
                showMessage("${t("msg_bench_failed")}: ${it.message}")
            }
            _runningBenchmark.value = null
            _benchmarkProgress.value = 0f
        }
    }

    // --- Browser & Plugin API ---
    fun createPluginBridge(onInspectPackageFromPlugin: (File) -> Unit): KlyvoPluginBridge {
        return KlyvoPluginBridge(
            context = app,
            repo = app.browserRepo,
            onToast = { msg -> viewModelScope.launch { showMessage(msg) } },
            onDownloadAndInspect = { url ->
                viewModelScope.launch {
                    val fileName = url.substringAfterLast('/').substringBefore('?').ifBlank { "plugin_pkg.apk" }
                    app.browserRepo.downloadToLocal(url, fileName)
                        .onSuccess { file -> onInspectPackageFromPlugin(file) }
                        .onFailure { showMessage("${t("msg_plugin_failed")}: ${it.message}") }
                }
            },
            onLog = { line -> app.browserRepo.appendPluginLog(line) }
        )
    }

    fun openNewTab(url: String = _searchEngine.value.homeUrl, incognito: Boolean = false) {
        val newTab = BrowserTabState(
            id = "tab_${System.currentTimeMillis()}",
            title = if (incognito) t("browser_tab_private") else _searchEngine.value.label,
            url = url,
            isIncognito = incognito
        )
        _tabs.value = _tabs.value + newTab
        _activeTabIndex.value = _tabs.value.lastIndex
    }

    fun selectTab(index: Int) {
        if (index in _tabs.value.indices) _activeTabIndex.value = index
    }

    fun closeTab(index: Int) {
        val list = _tabs.value.toMutableList()
        if (list.size <= 1) {
            list[0] = BrowserTabState("tab_1", _searchEngine.value.label, _searchEngine.value.homeUrl)
            _tabs.value = list
            _activeTabIndex.value = 0
            return
        }
        list.removeAt(index)
        _tabs.value = list
        _activeTabIndex.value = _activeTabIndex.value.coerceIn(0, list.lastIndex)
    }

    fun updateActiveTab(transform: (BrowserTabState) -> BrowserTabState) {
        val idx = _activeTabIndex.value
        val list = _tabs.value.toMutableList()
        if (idx in list.indices) {
            list[idx] = transform(list[idx])
            _tabs.value = list
        }
    }

    fun setSearchEngine(option: SearchEngineOption) {
        _searchEngine.value = option
    }

    fun addBrowserBookmark(title: String, url: String) {
        val updated = listOf(BrowserBookmark("bm_${System.currentTimeMillis()}", title.ifBlank { url }, url)) +
            _browserBookmarks.value.filterNot { it.url == url }
        _browserBookmarks.value = updated
        app.browserRepo.saveBookmarks(updated)
        showMessage(t("msg_bookmarked"))
    }

    fun recordHistory(title: String, url: String, isIncognito: Boolean) {
        if (isIncognito || url.isBlank() || url == "about:blank") return
        val updated = (listOf(BrowserHistoryItem("h_${System.currentTimeMillis()}", title.ifBlank { url }, url, System.currentTimeMillis())) +
            _browserHistory.value).take(200)
        _browserHistory.value = updated
        app.browserRepo.saveHistory(updated)
    }

    fun togglePlugin(id: String) {
        val updated = _browserPlugins.value.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }
        _browserPlugins.value = updated
        app.browserRepo.savePlugins(updated)
    }

    fun savePlugin(plugin: BrowserPlugin) {
        val exists = _browserPlugins.value.any { it.id == plugin.id }
        val updated = if (exists) {
            _browserPlugins.value.map { if (it.id == plugin.id) plugin else it }
        } else {
            _browserPlugins.value + plugin
        }
        _browserPlugins.value = updated
        app.browserRepo.savePlugins(updated)
        showMessage("${t("msg_plugin_saved")}: ${plugin.name}")
    }

    fun addCustomPlugin(
        name: String,
        matchPattern: String,
        runAt: PluginRunAt,
        permissions: Set<PluginPermission>,
        cssPayload: String,
        jsPayload: String
    ) {
        savePlugin(
            BrowserPlugin(
                id = "plg_${System.currentTimeMillis()}",
                name = name,
                description = "Custom plugin",
                matchPattern = matchPattern.ifBlank { "*" },
                runAt = runAt,
                permissions = permissions,
                cssPayload = cssPayload,
                jsPayload = jsPayload,
                enabled = true,
                isBuiltIn = false
            )
        )
    }

    fun importPluginFromUrl(url: String) {
        viewModelScope.launch {
            app.browserRepo.importPluginFromUrl(url)
                .onSuccess { plugin -> savePlugin(plugin) }
                .onFailure { showMessage("${t("msg_plugin_failed")}: ${it.message}") }
        }
    }

    fun deletePlugin(id: String) {
        val updated = _browserPlugins.value.filterNot { it.id == id }
        _browserPlugins.value = updated
        app.browserRepo.savePlugins(updated)
    }

    fun matchingPluginsForUrl(url: String, runAt: PluginRunAt): List<BrowserPlugin> =
        app.browserRepo.matchingPlugins(url, runAt, _browserPlugins.value)

    fun buildPluginScript(plugin: BrowserPlugin): String =
        app.browserRepo.buildPluginExecutionScript(plugin)

    fun downloadFromBrowser(url: String, fileName: String) {
        viewModelScope.launch {
            app.browserRepo.downloadToLocal(url, fileName)
                .onSuccess { file ->
                    _lastDownloadedFile.value = file
                    showMessage("${t("msg_downloaded")}: ${file.name}")
                }
                .onFailure { showMessage("${t("msg_download_failed")}: ${it.message}") }
        }
    }

    // --- Data & Dependency Manager ---
    fun refreshDataModules() {
        _dataModules.value = app.dataManager.inspectAllModules()
    }

    fun resolveDeleteImpact(selected: Set<DataModuleId>) =
        app.dataManager.resolveDeleteImpact(selected)

    fun deleteDataModules(selected: Set<DataModuleId>, cascade: Boolean) {
        viewModelScope.launch {
            app.dataManager.deleteModules(selected, cascade)
                .onSuccess { deleted ->
                    app.containerEngine.reload()
                    refreshDataModules()
                    _fileBookmarks.value = app.fileManager.loadBookmarks()
                    _remotePresets.value = app.remoteTransfer.loadPresets()
                    _remoteFavorites.value = app.remoteTransfer.loadFavorites()
                    _benchmarkHistory.value = app.benchmarkEngine.loadHistory()
                    _browserBookmarks.value = app.browserRepo.loadBookmarks()
                    _browserHistory.value = app.browserRepo.loadHistory()
                    _browserPlugins.value = app.browserRepo.loadPlugins()
                    showMessage("${t("msg_deleted_modules")}: ${deleted.size}")
                }
                .onFailure { showMessage(it.message ?: t("msg_export_failed")) }
        }
    }

    fun exportBackup(selected: Set<DataModuleId>, includeDeps: Boolean, onCreated: (File) -> Unit) {
        viewModelScope.launch {
            app.dataManager.exportBackupToJson(selected, includeDeps)
                .onSuccess { file ->
                    onCreated(file)
                    showMessage("${t("msg_backup_ready")}: ${file.name}")
                }
                .onFailure { showMessage("${t("msg_export_failed")}: ${it.message}") }
        }
    }

    fun importBackup(uri: Uri, overwrite: Boolean) {
        viewModelScope.launch {
            app.dataManager.importBackupFromUri(uri, null, overwrite)
                .onSuccess { list ->
                    app.containerEngine.reload()
                    refreshDataModules()
                    _fileBookmarks.value = app.fileManager.loadBookmarks()
                    _remotePresets.value = app.remoteTransfer.loadPresets()
                    _remoteFavorites.value = app.remoteTransfer.loadFavorites()
                    _benchmarkHistory.value = app.benchmarkEngine.loadHistory()
                    _browserBookmarks.value = app.browserRepo.loadBookmarks()
                    _browserHistory.value = app.browserRepo.loadHistory()
                    _browserPlugins.value = app.browserRepo.loadPlugins()
                    showMessage("${t("msg_restored_modules")}: ${list.size}")
                }
                .onFailure { showMessage("${t("msg_import_failed")}: ${it.message}") }
        }
    }

    // --- Root ---
    fun refreshRootStatus() {
        viewModelScope.launch { app.rootShell.refreshStatus() }
    }

    fun runRootCommand(cmd: String) {
        viewModelScope.launch {
            val res: RootExecResult = app.rootShell.execSu(cmd)
            _rootOutput.value = "$ su -c \"$cmd\"\n[exit ${res.exitCode}]\n${res.stdout}\n${res.stderr}".trim()
        }
    }

    fun importCustomLanguageUrls(urlsText: String) {
        viewModelScope.launch {
            app.i18n.importLanguageFromUrls(urlsText)
                .onSuccess { packs ->
                    if (packs.isNotEmpty()) {
                        app.i18n.setLanguage(packs.first().code)
                    }
                    refreshDataModules()
                    showMessage("${t("msg_imported_langs")}: ${packs.size}")
                }
                .onFailure { showMessage("${t("msg_import_failed")}: ${it.message}") }
        }
    }
}
