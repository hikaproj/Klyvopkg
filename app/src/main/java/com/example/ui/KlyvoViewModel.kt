package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.KlyvoApp
import com.example.browser.BrowserBookmark
import com.example.browser.BrowserHistoryItem
import com.example.browser.BrowserPlugin
import com.example.browser.BrowserTabState
import com.example.browser.KlyvoPluginBridge
import com.example.browser.PluginPermission
import com.example.browser.PluginRunAt
import com.example.browser.SearchEngineOption
import com.example.core.DataModuleId
import com.example.core.DataModuleStats
import com.example.core.RootExecResult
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

    // --- Packages State ---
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

    fun showMessage(msg: String) {
        _toastMessage.value = msg
    }

    fun clearMessage() {
        _toastMessage.value = null
    }

    // --- Packages ---
    fun inspectUris(uris: List<Uri>) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.packageEngine.inspectFromUris(uris)
                .onSuccess { _parsedPackage.value = it }
                .onFailure { showMessage("Inspect failed: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun inspectUrl(url: String) {
        viewModelScope.launch {
            _isPackageBusy.value = true
            app.packageEngine.inspectFromUrl(url)
                .onSuccess { _parsedPackage.value = it }
                .onFailure { showMessage("URL fetch failed: ${it.message}") }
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
                .onFailure { showMessage("Inspect failed: ${it.message}") }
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
                    showMessage("Built & signed: ${file.name}")
                }
                .onFailure { showMessage("Repack failed: ${it.message}") }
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
                .onFailure { showMessage("Inspect failed: ${it.message}") }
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
                    showMessage("Extracted (${format.displayName}): ${f.name}")
                }
                .onFailure { showMessage("Extract failed: ${it.message}") }
            _isPackageBusy.value = false
        }
    }

    fun fetchCategoriesFromUrl(url: String) {
        viewModelScope.launch {
            app.categoryCatalog.fetchFromUrl(url)
                .onSuccess { count -> showMessage("Loaded $count categories") }
                .onFailure { showMessage("Category fetch failed: ${it.message}") }
        }
    }

    fun addCustomCategory(id: Int, code: String, labelJa: String, labelEn: String) {
        app.categoryCatalog.addCustomCategory(
            AppCategoryItem(id, code, labelEn, labelJa, 24, "Custom", "User added")
        )
        showMessage("Added category: $labelJa")
    }

    fun installBuiltPackageWithRoot(file: File) {
        viewModelScope.launch {
            if (!app.rootShell.status.value.isRooted) {
                showMessage("Root access is not available")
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
                showMessage("Root install succeeded")
                refreshInstalledApps()
            } else {
                showMessage("Root install failed: ${res.stderr.ifBlank { res.stdout }}")
            }
        }
    }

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
            showMessage("Share error: ${e.message}")
        }
    }

    fun exportFileToUri(srcFile: File, destUri: Uri) {
        viewModelScope.launch {
            runCatching {
                app.contentResolver.openOutputStream(destUri)?.use { out ->
                    srcFile.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Cannot open output stream")
            }.onSuccess {
                showMessage("Exported: ${srcFile.name}")
            }.onFailure {
                showMessage("Export failed: ${it.message}")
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
                    showMessage(if (move) "Moved" else "Copied")
                }
                .onFailure { showMessage("Operation failed: ${it.message}") }
        }
    }

    fun deleteFileNode(path: String, isLeft: Boolean) {
        viewModelScope.launch {
            app.fileManager.delete(path, _fileUseRoot.value)
                .onSuccess { refreshFiles(isLeft) }
                .onFailure { showMessage("Delete failed: ${it.message}") }
        }
    }

    fun renameFileNode(path: String, newName: String, isLeft: Boolean) {
        viewModelScope.launch {
            app.fileManager.rename(path, newName, _fileUseRoot.value)
                .onSuccess { refreshFiles(isLeft) }
                .onFailure { showMessage("Rename failed: ${it.message}") }
        }
    }

    fun compressFiles(paths: List<String>, outZip: String, isLeft: Boolean) {
        viewModelScope.launch {
            app.fileManager.compressToZip(paths, outZip)
                .onSuccess {
                    refreshFiles(isLeft)
                    showMessage("Created ${it.name}")
                }
                .onFailure { showMessage("Zip failed: ${it.message}") }
        }
    }

    fun extractArchive(zipPath: String, destDir: String, isLeft: Boolean) {
        viewModelScope.launch {
            app.fileManager.extractArchive(zipPath, destDir)
                .onSuccess {
                    refreshFiles(isLeft)
                    showMessage("Extracted to ${it.name}")
                }
                .onFailure { showMessage("Extract failed: ${it.message}") }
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
                    showMessage("Connected to ${preset.host}")
                }
                .onFailure { showMessage("Connect failed: ${it.message}") }
        }
    }

    fun probeWindowsDrives() {
        viewModelScope.launch {
            _windowsDrives.value = app.remoteTransfer.detectWindowsDrives()
            if (_windowsDrives.value.isEmpty()) {
                showMessage("No Windows SFTP drives probed (try /C:/ manually)")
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
                .onFailure { showMessage("Remote ls failed: ${it.message}") }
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
                    showMessage("Downloaded: ${file.name}")
                    if (inspectAfter) {
                        inspectLocalFile(file, onInspectReady)
                    }
                }
                .onFailure { showMessage("Download failed: ${it.message}") }
        }
    }

    fun uploadLocalToRemote(localFile: File) {
        viewModelScope.launch {
            app.remoteTransfer.uploadFile(localFile, _remotePath.value)
                .onSuccess {
                    listRemoteDir(_remotePath.value)
                    showMessage("Uploaded ${localFile.name}")
                }
                .onFailure { showMessage("Upload failed: ${it.message}") }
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
                showMessage("Web server started: $url")
            }
            .onFailure { showMessage("Web server error: ${it.message}") }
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
                showMessage("${type.labelEn} Score: ${rec.score}")
            }.onFailure {
                showMessage("Benchmark failed: ${it.message}")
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
                        .onFailure { showMessage("Plugin fetch failed: ${it.message}") }
                }
            },
            onLog = { line -> app.browserRepo.appendPluginLog(line) }
        )
    }

    fun openNewTab(url: String = _searchEngine.value.homeUrl, incognito: Boolean = false) {
        val newTab = BrowserTabState(
            id = "tab_${System.currentTimeMillis()}",
            title = if (incognito) "Private" else "Google",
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
        showMessage("Bookmarked")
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
        showMessage("Saved plugin: ${plugin.name}")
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
                .onFailure { showMessage("Plugin import failed: ${it.message}") }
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
                    showMessage("Downloaded: ${file.name}")
                }
                .onFailure { showMessage("Download failed: ${it.message}") }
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
                    refreshDataModules()
                    _fileBookmarks.value = app.fileManager.loadBookmarks()
                    _remotePresets.value = app.remoteTransfer.loadPresets()
                    _remoteFavorites.value = app.remoteTransfer.loadFavorites()
                    _benchmarkHistory.value = app.benchmarkEngine.loadHistory()
                    _browserBookmarks.value = app.browserRepo.loadBookmarks()
                    _browserHistory.value = app.browserRepo.loadHistory()
                    _browserPlugins.value = app.browserRepo.loadPlugins()
                    showMessage("Deleted ${deleted.size} module(s)")
                }
                .onFailure { showMessage(it.message ?: "Delete blocked by dependencies") }
        }
    }

    fun exportBackup(selected: Set<DataModuleId>, includeDeps: Boolean, onCreated: (File) -> Unit) {
        viewModelScope.launch {
            app.dataManager.exportBackupToJson(selected, includeDeps)
                .onSuccess { file ->
                    onCreated(file)
                    showMessage("Backup prepared: ${file.name}")
                }
                .onFailure { showMessage("Export failed: ${it.message}") }
        }
    }

    fun importBackup(uri: Uri, overwrite: Boolean) {
        viewModelScope.launch {
            app.dataManager.importBackupFromUri(uri, null, overwrite)
                .onSuccess { list ->
                    refreshDataModules()
                    _fileBookmarks.value = app.fileManager.loadBookmarks()
                    _remotePresets.value = app.remoteTransfer.loadPresets()
                    _remoteFavorites.value = app.remoteTransfer.loadFavorites()
                    _benchmarkHistory.value = app.benchmarkEngine.loadHistory()
                    _browserBookmarks.value = app.browserRepo.loadBookmarks()
                    _browserHistory.value = app.browserRepo.loadHistory()
                    _browserPlugins.value = app.browserRepo.loadPlugins()
                    showMessage("Restored ${list.size} module(s)")
                }
                .onFailure { showMessage("Import failed: ${it.message}") }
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
                    showMessage("Imported ${packs.size} language pack(s)")
                }
                .onFailure { showMessage("Language import failed: ${it.message}") }
        }
    }
}
