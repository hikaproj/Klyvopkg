package com.example.container

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.pkg.InstalledAppSummary
import com.example.pkg.PackageEngine
import com.example.pkg.PackageFormat
import com.example.pkg.ParsedPackageInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ContainerAppRecord(
    val packageName: String,
    val appLabel: String,
    val versionCode: Long,
    val versionName: String,
    val formatName: String,
    val appCategoryId: Int,
    val installedAtMs: Long,
    val updatedAtMs: Long,
    val reinstallCount: Int,
    val packageSizeBytes: Long,
    val dataSizeBytes: Long,
    val permissions: List<String>,
    val nativeAbis: List<String>,
    val splitCount: Int,
    val dexCount: Int,
    val isFrozen: Boolean,
    val primaryStagedFile: String,
    val appRootPath: String,
    val dataRootPath: String
)

data class KlyvoContainer(
    val id: String,
    val name: String,
    val description: String,
    val isolatedTag: String,
    val createdAtMs: Long,
    val apps: List<ContainerAppRecord>
)

data class ContainerLaunchResult(
    val record: ContainerAppRecord,
    val containerName: String,
    val isolatedTag: String,
    val launchedOnHost: Boolean,
    val hostInstalled: Boolean,
    val launchCount: Int,
    val launchEnvSummary: Map<String, String>,
    val sandboxSubdirs: Map<String, Int>
)

class ContainerEngine(
    private val context: Context,
    private val packageEngine: PackageEngine
) {
    val containersRoot: File = File(context.filesDir, "containers").apply { mkdirs() }

    private val _containers = MutableStateFlow<List<KlyvoContainer>>(emptyList())
    val containers: StateFlow<List<KlyvoContainer>> = _containers.asStateFlow()

    init {
        ensureDefaultContainer()
        reload()
    }

    private fun ensureDefaultContainer() {
        val defaultMeta = File(File(containersRoot, "default").apply { mkdirs() }, "container.json")
        if (!defaultMeta.exists()) {
            writeContainerMeta(
                id = "default",
                name = "Default Sandbox",
                description = "Isolated virtual container for staging, reinstalling & testing packages",
                isolatedTag = "env-01",
                createdAtMs = System.currentTimeMillis(),
                apps = emptyList()
            )
        }
    }

    fun reload() {
        ensureDefaultContainer()
        val list = containersRoot.listFiles()
            ?.filter { it.isDirectory && File(it, "container.json").exists() }
            ?.mapNotNull { dir -> parseContainerDir(dir) }
            ?.sortedBy { if (it.id == "default") 0L else it.createdAtMs }
            ?: emptyList()
        _containers.value = list
    }

    suspend fun createContainer(name: String, description: String): Result<KlyvoContainer> =
        withContext(Dispatchers.IO) {
            try {
                val id = "cnt_${System.currentTimeMillis()}"
                val dir = File(containersRoot, id).apply { mkdirs() }
                File(dir, "apps").mkdirs()
                val tag = "env-${(_containers.value.size + 1).toString().padStart(2, '0')}"
                writeContainerMeta(
                    id = id,
                    name = name.ifBlank { "Container $tag" },
                    description = description.ifBlank { "Isolated app sandbox" },
                    isolatedTag = tag,
                    createdAtMs = System.currentTimeMillis(),
                    apps = emptyList()
                )
                reload()
                Result.success(_containers.value.first { it.id == id })
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun deleteContainer(containerId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (containerId == "default") error("Default Sandbox cannot be deleted")
            val dir = File(containersRoot, containerId)
            if (dir.exists()) dir.deleteRecursively()
            reload()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun cloneContainer(sourceId: String, newName: String): Result<KlyvoContainer> =
        withContext(Dispatchers.IO) {
            try {
                val srcDir = File(containersRoot, sourceId)
                if (!srcDir.exists()) error("Source container not found")
                val src = parseContainerDir(srcDir) ?: error("Invalid container metadata")
                val newId = "cnt_${System.currentTimeMillis()}"
                val destDir = File(containersRoot, newId)
                srcDir.copyRecursively(destDir, overwrite = true)
                val updatedApps = src.apps.map { app ->
                    val newAppRoot = File(destDir, "apps/${app.packageName}").absolutePath
                    val newDataRoot = File(newAppRoot, "sandbox_data").absolutePath
                    app.copy(appRootPath = newAppRoot, dataRootPath = newDataRoot)
                }
                writeContainerMeta(
                    id = newId,
                    name = newName.ifBlank { "${src.name} (Clone)" },
                    description = src.description,
                    isolatedTag = "clone-${(_containers.value.size + 1).toString().padStart(2, '0')}",
                    createdAtMs = System.currentTimeMillis(),
                    apps = updatedApps
                )
                reload()
                Result.success(_containers.value.first { it.id == newId })
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun installOrReinstallPackage(
        containerId: String,
        parsed: ParsedPackageInfo,
        preferredFile: File?,
        keepDataOnReinstall: Boolean = true
    ): Result<ContainerAppRecord> = withContext(Dispatchers.IO) {
        try {
            val containerDir = File(containersRoot, containerId)
            val existingContainer = parseContainerDir(containerDir) ?: error("Container not found")
            val pkgSafe = parsed.packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val appDir = File(containerDir, "apps/$pkgSafe").apply { mkdirs() }
            val pkgDir = File(appDir, "package").apply {
                if (exists()) deleteRecursively()
                mkdirs()
            }
            val dataDir = File(appDir, "sandbox_data").apply {
                if (!keepDataOnReinstall && exists()) deleteRecursively()
                mkdirs()
            }
            File(dataDir, "files").mkdirs()
            File(dataDir, "shared_prefs").mkdirs()
            File(dataDir, "cache").mkdirs()
            File(dataDir, "obb").mkdirs()

            if (preferredFile != null && preferredFile.exists()) {
                preferredFile.copyTo(File(pkgDir, preferredFile.name), overwrite = true)
                if (keepDataOnReinstall) {
                    restoreSandboxDataFromArchiveIfPresent(preferredFile, dataDir)
                }
            } else {
                val workDir = File(parsed.workingDirPath)
                if (workDir.exists()) {
                    workDir.listFiles()?.forEach { child ->
                        if (child.isFile) {
                            child.copyTo(File(pkgDir, child.name), overwrite = true)
                            if (keepDataOnReinstall) {
                                restoreSandboxDataFromArchiveIfPresent(child, dataDir)
                            }
                        } else if (child.isDirectory && child.name in listOf("splits", "obb", "Android")) {
                            child.copyRecursively(File(pkgDir, child.name), overwrite = true)
                        }
                    }
                }
            }

            // Write isolated container environment manifest
            val primaryFile = pkgDir.listFiles()?.firstOrNull { it.isFile }?.name ?: "base.${parsed.format.extension}"
            File(appDir, "sandbox_env.json").writeText(
                JSONObject().apply {
                    put("containerId", containerId)
                    put("isolatedTag", existingContainer.isolatedTag)
                    put("packageName", parsed.packageName)
                    put("versionCode", parsed.versionCode)
                    put("versionName", parsed.versionName)
                    put("format", parsed.format.name)
                    put("stagedAtMs", System.currentTimeMillis())
                }.toString(2)
            )

            val prev = existingContainer.apps.firstOrNull { it.packageName == parsed.packageName }
            val now = System.currentTimeMillis()
            val record = ContainerAppRecord(
                packageName = parsed.packageName,
                appLabel = parsed.appLabel,
                versionCode = parsed.versionCode,
                versionName = parsed.versionName,
                formatName = parsed.format.displayName,
                appCategoryId = parsed.appCategoryId,
                installedAtMs = prev?.installedAtMs ?: now,
                updatedAtMs = now,
                reinstallCount = if (prev != null) prev.reinstallCount + 1 else 0,
                packageSizeBytes = dirSize(pkgDir),
                dataSizeBytes = dirSize(dataDir),
                permissions = parsed.permissions,
                nativeAbis = parsed.nativeAbis,
                splitCount = parsed.splits.size,
                dexCount = parsed.dexCount,
                isFrozen = prev?.isFrozen ?: false,
                primaryStagedFile = primaryFile,
                appRootPath = appDir.absolutePath,
                dataRootPath = dataDir.absolutePath
            )

            val updatedApps = existingContainer.apps.filterNot { it.packageName == parsed.packageName } + record
            writeContainerMeta(
                id = existingContainer.id,
                name = existingContainer.name,
                description = existingContainer.description,
                isolatedTag = existingContainer.isolatedTag,
                createdAtMs = existingContainer.createdAtMs,
                apps = updatedApps
            )
            reload()
            Result.success(record)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun installFromInstalledApp(
        containerId: String,
        appSummary: InstalledAppSummary,
        keepDataOnReinstall: Boolean = true
    ): Result<ContainerAppRecord> = withContext(Dispatchers.IO) {
        try {
            val containerDir = File(containersRoot, containerId)
            val existingContainer = parseContainerDir(containerDir) ?: error("Container not found")
            val pkgSafe = appSummary.packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val appDir = File(containerDir, "apps/$pkgSafe").apply { mkdirs() }
            val pkgDir = File(appDir, "package").apply {
                if (exists()) deleteRecursively()
                mkdirs()
            }
            val dataDir = File(appDir, "sandbox_data").apply {
                if (!keepDataOnReinstall && exists()) deleteRecursively()
                mkdirs()
            }
            File(dataDir, "files").mkdirs()
            File(dataDir, "shared_prefs").mkdirs()
            File(dataDir, "cache").mkdirs()
            File(dataDir, "obb").mkdirs()

            val baseSrc = File(appSummary.sourceDir)
            if (baseSrc.exists()) {
                baseSrc.copyTo(File(pkgDir, "base.apk"), overwrite = true)
            }
            appSummary.splitDirs.forEachIndexed { idx, splitPath ->
                val sf = File(splitPath)
                if (sf.exists()) {
                    sf.copyTo(File(pkgDir, sf.name.ifBlank { "split_$idx.apk" }), overwrite = true)
                }
            }

            val prev = existingContainer.apps.firstOrNull { it.packageName == appSummary.packageName }
            val now = System.currentTimeMillis()
            val fmt = if (appSummary.splitDirs.isEmpty()) PackageFormat.APK.displayName else PackageFormat.MULTI_APK.displayName
            val record = ContainerAppRecord(
                packageName = appSummary.packageName,
                appLabel = appSummary.appName,
                versionCode = appSummary.versionCode,
                versionName = appSummary.versionName,
                formatName = fmt,
                appCategoryId = appSummary.categoryId,
                installedAtMs = prev?.installedAtMs ?: now,
                updatedAtMs = now,
                reinstallCount = if (prev != null) prev.reinstallCount + 1 else 0,
                packageSizeBytes = dirSize(pkgDir),
                dataSizeBytes = dirSize(dataDir),
                permissions = emptyList(),
                nativeAbis = emptyList(),
                splitCount = appSummary.splitDirs.size,
                dexCount = 1,
                isFrozen = prev?.isFrozen ?: false,
                primaryStagedFile = "base.apk",
                appRootPath = appDir.absolutePath,
                dataRootPath = dataDir.absolutePath
            )

            val updatedApps = existingContainer.apps.filterNot { it.packageName == appSummary.packageName } + record
            writeContainerMeta(
                id = existingContainer.id,
                name = existingContainer.name,
                description = existingContainer.description,
                isolatedTag = existingContainer.isolatedTag,
                createdAtMs = existingContainer.createdAtMs,
                apps = updatedApps
            )
            reload()
            Result.success(record)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun toggleFreeze(containerId: String, packageName: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            try {
                val container = parseContainerDir(File(containersRoot, containerId)) ?: error("Container not found")
                var nextFrozen = false
                val updated = container.apps.map { app ->
                    if (app.packageName == packageName) {
                        nextFrozen = !app.isFrozen
                        app.copy(isFrozen = nextFrozen, updatedAtMs = System.currentTimeMillis())
                    } else app
                }
                writeContainerMeta(
                    container.id, container.name, container.description,
                    container.isolatedTag, container.createdAtMs, updated
                )
                reload()
                Result.success(nextFrozen)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun reinstallInContainer(containerId: String, packageName: String): Result<ContainerAppRecord> =
        withContext(Dispatchers.IO) {
            try {
                val container = parseContainerDir(File(containersRoot, containerId)) ?: error("Container not found")
                val target = container.apps.firstOrNull { it.packageName == packageName }
                    ?: error("App not found in container")
                val appDir = File(target.appRootPath)
                val dataDir = File(target.dataRootPath)
                File(dataDir, "cache").apply {
                    if (exists()) deleteRecursively()
                    mkdirs()
                }
                val updatedRec = target.copy(
                    updatedAtMs = System.currentTimeMillis(),
                    reinstallCount = target.reinstallCount + 1,
                    packageSizeBytes = dirSize(File(appDir, "package")),
                    dataSizeBytes = dirSize(dataDir)
                )
                val updated = container.apps.map { if (it.packageName == packageName) updatedRec else it }
                writeContainerMeta(
                    container.id, container.name, container.description,
                    container.isolatedTag, container.createdAtMs, updated
                )
                reload()
                Result.success(updatedRec)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun wipeContainerAppData(containerId: String, packageName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val container = parseContainerDir(File(containersRoot, containerId)) ?: error("Container not found")
                val target = container.apps.firstOrNull { it.packageName == packageName }
                    ?: error("App not found in container")
                val dataDir = File(target.dataRootPath)
                if (dataDir.exists()) dataDir.deleteRecursively()
                File(dataDir, "files").mkdirs()
                File(dataDir, "shared_prefs").mkdirs()
                File(dataDir, "cache").mkdirs()
                File(dataDir, "obb").mkdirs()

                val updated = container.apps.map {
                    if (it.packageName == packageName) it.copy(dataSizeBytes = 0L, updatedAtMs = System.currentTimeMillis()) else it
                }
                writeContainerMeta(
                    container.id, container.name, container.description,
                    container.isolatedTag, container.createdAtMs, updated
                )
                reload()
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun uninstallFromContainer(containerId: String, packageName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val container = parseContainerDir(File(containersRoot, containerId)) ?: error("Container not found")
                val target = container.apps.firstOrNull { it.packageName == packageName }
                if (target != null) {
                    val dir = File(target.appRootPath)
                    if (dir.exists()) dir.deleteRecursively()
                }
                val updated = container.apps.filterNot { it.packageName == packageName }
                writeContainerMeta(
                    container.id, container.name, container.description,
                    container.isolatedTag, container.createdAtMs, updated
                )
                reload()
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun moveOrCopyApp(
        sourceContainerId: String,
        targetContainerId: String,
        packageName: String,
        move: Boolean,
        includeData: Boolean
    ): Result<ContainerAppRecord> = withContext(Dispatchers.IO) {
        try {
            if (sourceContainerId == targetContainerId) error("Source and target containers are identical")
            val srcContainer = parseContainerDir(File(containersRoot, sourceContainerId)) ?: error("Source container not found")
            val destContainer = parseContainerDir(File(containersRoot, targetContainerId)) ?: error("Target container not found")
            val srcApp = srcContainer.apps.firstOrNull { it.packageName == packageName }
                ?: error("App not found in source container")

            val pkgSafe = packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val destAppDir = File(containersRoot, "$targetContainerId/apps/$pkgSafe").apply { mkdirs() }
            val destPkgDir = File(destAppDir, "package").apply {
                if (exists()) deleteRecursively()
                mkdirs()
            }
            val srcPkgDir = File(srcApp.appRootPath, "package")
            if (srcPkgDir.exists()) {
                srcPkgDir.copyRecursively(destPkgDir, overwrite = true)
            }

            val destDataDir = File(destAppDir, "sandbox_data")
            if (destDataDir.exists()) destDataDir.deleteRecursively()
            if (includeData) {
                val srcDataDir = File(srcApp.dataRootPath)
                if (srcDataDir.exists()) {
                    srcDataDir.copyRecursively(destDataDir, overwrite = true)
                }
            }
            destDataDir.mkdirs()
            File(destDataDir, "files").mkdirs()
            File(destDataDir, "shared_prefs").mkdirs()
            File(destDataDir, "cache").mkdirs()
            File(destDataDir, "obb").mkdirs()

            File(destAppDir, "sandbox_env.json").writeText(
                JSONObject().apply {
                    put("containerId", destContainer.id)
                    put("isolatedTag", destContainer.isolatedTag)
                    put("packageName", srcApp.packageName)
                    put("versionCode", srcApp.versionCode)
                    put("versionName", srcApp.versionName)
                    put("migratedFromContainer", srcContainer.id)
                    put("migratedAtMs", System.currentTimeMillis())
                }.toString(2)
            )

            val prevDest = destContainer.apps.firstOrNull { it.packageName == packageName }
            val now = System.currentTimeMillis()
            val newRec = srcApp.copy(
                updatedAtMs = now,
                reinstallCount = if (prevDest != null) prevDest.reinstallCount + 1 else srcApp.reinstallCount,
                packageSizeBytes = dirSize(destPkgDir),
                dataSizeBytes = dirSize(destDataDir),
                appRootPath = destAppDir.absolutePath,
                dataRootPath = destDataDir.absolutePath
            )
            val updatedDestApps = destContainer.apps.filterNot { it.packageName == packageName } + newRec
            writeContainerMeta(
                destContainer.id, destContainer.name, destContainer.description,
                destContainer.isolatedTag, destContainer.createdAtMs, updatedDestApps
            )

            if (move) {
                val srcAppRoot = File(srcApp.appRootPath)
                if (srcAppRoot.exists()) srcAppRoot.deleteRecursively()
                val remainingSrcApps = srcContainer.apps.filterNot { it.packageName == packageName }
                writeContainerMeta(
                    srcContainer.id, srcContainer.name, srcContainer.description,
                    srcContainer.isolatedTag, srcContainer.createdAtMs, remainingSrcApps
                )
            }

            reload()
            Result.success(newRec)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportContainerBundle(containerId: String): Result<File> =
        withContext(Dispatchers.IO) {
            try {
                val containerDir = File(containersRoot, containerId)
                val container = parseContainerDir(containerDir) ?: error("Container not found")
                val safeName = container.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { container.id }
                val stamp = System.currentTimeMillis()
                val outDir = File(context.filesDir, "pkg_outputs").apply { mkdirs() }
                val dest = File(outDir, "container_${safeName}_$stamp.klyvo.zip")

                ZipOutputStream(dest.outputStream().buffered()).use { zos ->
                    zos.putNextEntry(ZipEntry("klyvo_container_export.json"))
                    zos.write(
                        JSONObject().apply {
                            put("format", "klyvo_container_archive_v1")
                            put("sourceId", container.id)
                            put("name", container.name)
                            put("appCount", container.apps.size)
                            put("exportedAtMs", stamp)
                        }.toString(2).toByteArray()
                    )
                    zos.closeEntry()

                    containerDir.walkTopDown().filter { it.isFile }.forEach { f ->
                        val rel = f.relativeTo(containerDir).path.replace(File.separatorChar, '/')
                        zos.putNextEntry(ZipEntry(rel))
                        f.inputStream().use { inp -> inp.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                Result.success(dest)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun importContainerBundle(uri: Uri): Result<KlyvoContainer> =
        withContext(Dispatchers.IO) {
            val stamp = System.currentTimeMillis()
            val tempDir = File(context.cacheDir, "cnt_import_$stamp").apply { mkdirs() }
            try {
                context.contentResolver.openInputStream(uri)?.use { rawIn ->
                    ZipInputStream(rawIn.buffered()).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val rel = entry.name.replace("..", "_").trimStart('/')
                                val outFile = File(tempDir, rel)
                                outFile.parentFile?.mkdirs()
                                outFile.outputStream().use { out -> zis.copyTo(out) }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                } ?: error("Cannot open container archive")

                val sourceDir = if (File(tempDir, "container.json").exists()) {
                    tempDir
                } else {
                    tempDir.walkTopDown().firstOrNull { it.isDirectory && File(it, "container.json").exists() }
                        ?: error("Invalid container archive: container.json missing")
                }

                val importedMeta = parseContainerDir(sourceDir) ?: error("Failed to parse container.json")
                val newId = "cnt_$stamp"
                val destDir = File(containersRoot, newId).apply { mkdirs() }
                sourceDir.copyRecursively(destDir, overwrite = true)
                File(destDir, "klyvo_container_export.json").delete()

                val newTag = "imp-${(_containers.value.size + 1).toString().padStart(2, '0')}"
                val rewrittenApps = importedMeta.apps.map { app ->
                    val pkgSafe = app.packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val candidateDir = File(destDir, "apps/$pkgSafe")
                    val fallbackDir = File(destDir, "apps/${app.packageName}")
                    val actualAppDir = when {
                        candidateDir.exists() -> candidateDir
                        fallbackDir.exists() -> fallbackDir
                        else -> candidateDir.apply { mkdirs() }
                    }
                    val actualDataDir = File(actualAppDir, "sandbox_data").apply { mkdirs() }
                    File(actualDataDir, "files").mkdirs()
                    File(actualDataDir, "shared_prefs").mkdirs()
                    File(actualDataDir, "cache").mkdirs()
                    File(actualDataDir, "obb").mkdirs()
                    app.copy(
                        appRootPath = actualAppDir.absolutePath,
                        dataRootPath = actualDataDir.absolutePath,
                        packageSizeBytes = dirSize(File(actualAppDir, "package")),
                        dataSizeBytes = dirSize(actualDataDir)
                    )
                }

                val existingNames = _containers.value.map { it.name }.toSet()
                val finalName = if (importedMeta.name in existingNames) {
                    "${importedMeta.name} (Imported)"
                } else {
                    importedMeta.name
                }

                writeContainerMeta(
                    id = newId,
                    name = finalName,
                    description = importedMeta.description,
                    isolatedTag = newTag,
                    createdAtMs = stamp,
                    apps = rewrittenApps
                )
                reload()
                Result.success(_containers.value.first { it.id == newId })
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                tempDir.deleteRecursively()
            }
        }

    suspend fun exportContainerAppWithOptions(
        containerId: String,
        packageName: String,
        targetFormat: PackageFormat,
        includeData: Boolean
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val container = parseContainerDir(File(containersRoot, containerId)) ?: error("Container not found")
            val app = container.apps.firstOrNull { it.packageName == packageName }
                ?: error("App not found in container")
            val pkgDir = File(app.appRootPath, "package")
            val files = pkgDir.walkTopDown().filter { it.isFile }.toList()
            if (files.isEmpty()) error("No staged package files found")

            val dataDir = File(app.dataRootPath)
            val obbDir = File(dataDir, "obb").takeIf { includeData && it.exists() }
            val exported = packageEngine.exportFromSourceFiles(
                sourceFiles = files,
                targetFormat = targetFormat,
                packageName = app.packageName,
                versionCode = app.versionCode,
                versionName = app.versionName,
                appLabel = app.appLabel,
                minSdk = 24,
                obbSourceDir = obbDir,
                sandboxDataDir = if (includeData) dataDir else null
            )
            Result.success(exported)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportContainerAppArchive(containerId: String, packageName: String): Result<File> {
        val container = parseContainerDir(File(containersRoot, containerId))
            ?: return Result.failure(IllegalStateException("Container not found"))
        val app = container.apps.firstOrNull { it.packageName == packageName }
            ?: return Result.failure(IllegalStateException("App not found"))
        val fmt = PackageFormat.entries.firstOrNull {
            it.displayName.equals(app.formatName, ignoreCase = true) ||
                app.primaryStagedFile.endsWith(".${it.extension}", ignoreCase = true)
        } ?: PackageFormat.APKS
        return exportContainerAppWithOptions(containerId, packageName, fmt, includeData = true)
    }

    suspend fun launchAppInContainer(containerId: String, packageName: String): Result<ContainerLaunchResult> =
        withContext(Dispatchers.IO) {
            try {
                val container = parseContainerDir(File(containersRoot, containerId)) ?: error("Container not found")
                val app = container.apps.firstOrNull { it.packageName == packageName }
                    ?: error("App not found in container")
                if (app.isFrozen) error("FROZEN_APP")

                val appDir = File(app.appRootPath)
                val dataDir = File(app.dataRootPath).apply { mkdirs() }
                val subDirs = listOf("files", "shared_prefs", "cache", "obb").associateWith { sub ->
                    val dir = File(dataDir, sub).apply { mkdirs() }
                    dir.walkTopDown().count { it.isFile }
                }

                val envFile = File(appDir, "sandbox_env.json")
                val envJson = runCatching {
                    if (envFile.exists()) JSONObject(envFile.readText()) else JSONObject()
                }.getOrDefault(JSONObject())
                val nextLaunchCount = envJson.optInt("launchCount", 0) + 1
                val envMap = linkedMapOf(
                    "KLYVO_CONTAINER_ID" to container.id,
                    "KLYVO_ISOLATED_TAG" to container.isolatedTag,
                    "KLYVO_SANDBOX_DATA" to dataDir.absolutePath,
                    "HOME" to File(dataDir, "files").absolutePath,
                    "TMPDIR" to File(dataDir, "cache").absolutePath
                )
                envJson.apply {
                    put("containerId", container.id)
                    put("isolatedTag", container.isolatedTag)
                    put("packageName", app.packageName)
                    put("launchCount", nextLaunchCount)
                    put("lastLaunchedAtMs", System.currentTimeMillis())
                    envMap.forEach { (k, v) -> put(k, v) }
                }
                envFile.writeText(envJson.toString(2))

                // Attempt host Activity launch if package is installed on device
                val hostIntent = context.packageManager.getLaunchIntentForPackage(app.packageName)
                var launchedHost = false
                if (hostIntent != null) {
                    runCatching {
                        hostIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        hostIntent.putExtra("klyvo_container_id", container.id)
                        hostIntent.putExtra("klyvo_isolated_tag", container.isolatedTag)
                        context.startActivity(hostIntent)
                        launchedHost = true
                    }
                }

                Result.success(
                    ContainerLaunchResult(
                        record = app,
                        containerName = container.name,
                        isolatedTag = container.isolatedTag,
                        launchedOnHost = launchedHost,
                        hostInstalled = hostIntent != null,
                        launchCount = nextLaunchCount,
                        launchEnvSummary = envMap,
                        sandboxSubdirs = subDirs
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun listStagedFiles(app: ContainerAppRecord): List<File> {
        val root = File(app.appRootPath)
        return if (!root.exists()) emptyList() else root.walkTopDown().filter { it.isFile }.take(60).toList()
    }

    private fun restoreSandboxDataFromArchiveIfPresent(archiveFile: File, dataDir: File) {
        if (!archiveFile.exists() || archiveFile.isDirectory) return
        val prefixes = listOf(
            "klyvo_sandbox_data/",
            "assets/klyvo_sandbox_data/",
            "BUNDLE-METADATA/klyvo_sandbox_data/"
        )
        runCatching {
            ZipFile(archiveFile).use { zf ->
                zf.entries().toList().forEach { ze ->
                    if (ze.isDirectory) return@forEach
                    val matchedPrefix = prefixes.firstOrNull { ze.name.startsWith(it) } ?: return@forEach
                    val rel = ze.name.removePrefix(matchedPrefix).replace("..", "_")
                    if (rel.isBlank() || rel == ".klyvo_sandbox_manifest.json") return@forEach
                    val out = File(dataDir, rel)
                    out.parentFile?.mkdirs()
                    zf.getInputStream(ze).use { inp -> out.outputStream().use { o -> inp.copyTo(o) } }
                }
            }
        }
    }

    private fun parseContainerDir(dir: File): KlyvoContainer? {
        val meta = File(dir, "container.json")
        if (!meta.exists()) return null
        return runCatching {
            val o = JSONObject(meta.readText())
            val arr = o.optJSONArray("apps") ?: JSONArray()
            val apps = (0 until arr.length()).mapNotNull { idx ->
                val a = arr.optJSONObject(idx) ?: return@mapNotNull null
                val permsArr = a.optJSONArray("permissions") ?: JSONArray()
                val perms = (0 until permsArr.length()).map { permsArr.getString(it) }
                val abiArr = a.optJSONArray("nativeAbis") ?: JSONArray()
                val abis = (0 until abiArr.length()).map { abiArr.getString(it) }
                ContainerAppRecord(
                    packageName = a.getString("packageName"),
                    appLabel = a.optString("appLabel", a.getString("packageName")),
                    versionCode = a.optLong("versionCode", 1L),
                    versionName = a.optString("versionName", "1.0"),
                    formatName = a.optString("formatName", "APK"),
                    appCategoryId = a.optInt("appCategoryId", -1),
                    installedAtMs = a.optLong("installedAtMs", 0L),
                    updatedAtMs = a.optLong("updatedAtMs", 0L),
                    reinstallCount = a.optInt("reinstallCount", 0),
                    packageSizeBytes = a.optLong("packageSizeBytes", 0L),
                    dataSizeBytes = a.optLong("dataSizeBytes", 0L),
                    permissions = perms,
                    nativeAbis = abis,
                    splitCount = a.optInt("splitCount", 0),
                    dexCount = a.optInt("dexCount", 1),
                    isFrozen = a.optBoolean("isFrozen", false),
                    primaryStagedFile = a.optString("primaryStagedFile", "base.apk"),
                    appRootPath = a.getString("appRootPath"),
                    dataRootPath = a.getString("dataRootPath")
                )
            }
            KlyvoContainer(
                id = o.getString("id"),
                name = o.getString("name"),
                description = o.optString("description", ""),
                isolatedTag = o.optString("isolatedTag", "env-01"),
                createdAtMs = o.optLong("createdAtMs", 0L),
                apps = apps
            )
        }.getOrNull()
    }

    private fun writeContainerMeta(
        id: String,
        name: String,
        description: String,
        isolatedTag: String,
        createdAtMs: Long,
        apps: List<ContainerAppRecord>
    ) {
        val dir = File(containersRoot, id).apply { mkdirs() }
        val arr = JSONArray()
        apps.forEach { a ->
            arr.put(JSONObject().apply {
                put("packageName", a.packageName)
                put("appLabel", a.appLabel)
                put("versionCode", a.versionCode)
                put("versionName", a.versionName)
                put("formatName", a.formatName)
                put("appCategoryId", a.appCategoryId)
                put("installedAtMs", a.installedAtMs)
                put("updatedAtMs", a.updatedAtMs)
                put("reinstallCount", a.reinstallCount)
                put("packageSizeBytes", a.packageSizeBytes)
                put("dataSizeBytes", a.dataSizeBytes)
                put("permissions", JSONArray(a.permissions))
                put("nativeAbis", JSONArray(a.nativeAbis))
                put("splitCount", a.splitCount)
                put("dexCount", a.dexCount)
                put("isFrozen", a.isFrozen)
                put("primaryStagedFile", a.primaryStagedFile)
                put("appRootPath", a.appRootPath)
                put("dataRootPath", a.dataRootPath)
            })
        }
        val obj = JSONObject().apply {
            put("id", id)
            put("name", name)
            put("description", description)
            put("isolatedTag", isolatedTag)
            put("createdAtMs", createdAtMs)
            put("apps", arr)
        }
        File(dir, "container.json").writeText(obj.toString(2))
    }

    private fun dirSize(f: File): Long {
        if (!f.exists()) return 0L
        return if (f.isFile) f.length() else f.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
