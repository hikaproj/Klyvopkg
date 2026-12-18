package com.example

import android.app.Application
import com.example.browser.BrowserRepository
import com.example.container.ContainerEngine
import com.example.core.DataDependencyManager
import com.example.core.RootShell
import com.example.files.FileManagerEngine
import com.example.files.RemoteTransferEngine
import com.example.hardware.BenchmarkEngine
import com.example.hardware.HardwareInspector
import com.example.i18n.LocalizationEngine
import com.example.pkg.ApkSignerEngine
import com.example.pkg.AppCategoryCatalog
import com.example.pkg.PackageEngine
import com.example.server.KlyvoWebServerController

class KlyvoApp : Application() {
    lateinit var i18n: LocalizationEngine
        private set
    lateinit var rootShell: RootShell
        private set
    lateinit var categoryCatalog: AppCategoryCatalog
        private set
    lateinit var apkSigner: ApkSignerEngine
        private set
    lateinit var packageEngine: PackageEngine
        private set
    lateinit var containerEngine: ContainerEngine
        private set
    lateinit var fileManager: FileManagerEngine
        private set
    lateinit var remoteTransfer: RemoteTransferEngine
        private set
    lateinit var webServer: KlyvoWebServerController
        private set
    lateinit var hardwareInspector: HardwareInspector
        private set
    lateinit var benchmarkEngine: BenchmarkEngine
        private set
    lateinit var browserRepo: BrowserRepository
        private set
    lateinit var dataManager: DataDependencyManager
        private set

    override fun onCreate() {
        super.onCreate()
        i18n = LocalizationEngine(this)
        rootShell = RootShell()
        categoryCatalog = AppCategoryCatalog(this)
        apkSigner = ApkSignerEngine(this)
        packageEngine = PackageEngine(this, apkSigner)
        containerEngine = ContainerEngine(this, packageEngine)
        fileManager = FileManagerEngine(this, rootShell)
        remoteTransfer = RemoteTransferEngine(this)
        webServer = KlyvoWebServerController(this, containerEngine)
        hardwareInspector = HardwareInspector(this)
        benchmarkEngine = BenchmarkEngine(this)
        browserRepo = BrowserRepository(this)
        dataManager = DataDependencyManager(this)
    }
}
