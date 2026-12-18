package com.example.pkg

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class PackageEngine(
    private val context: Context,
    private val signer: ApkSignerEngine
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val workspaceDir: File = File(context.filesDir, "pkg_workspace").apply { mkdirs() }
    val outputDir: File = File(context.filesDir, "pkg_outputs").apply { mkdirs() }

    suspend fun inspectFromUris(uris: List<Uri>): Result<ParsedPackageInfo> = withContext(Dispatchers.IO) {
        try {
            if (uris.isEmpty()) error("No files selected")
            val jobDir = File(workspaceDir, "job_${System.currentTimeMillis()}").apply { mkdirs() }
            val copiedFiles = uris.mapIndexed { idx, uri ->
                val name = resolveDisplayName(uri) ?: "package_$idx.apk"
                val dest = File(jobDir, name)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Cannot read $name")
                dest
            }
            inspectLocalFiles(copiedFiles, jobDir)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun inspectFromUrl(url: String): Result<ParsedPackageInfo> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = url.trim()
            if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
                error("URL must start with http:// or https://")
            }
            val jobDir = File(workspaceDir, "url_${System.currentTimeMillis()}").apply { mkdirs() }
            val guessedName = cleanUrl.substringAfterLast('/').substringBefore('?').ifBlank { "downloaded.apk" }
            val dest = File(jobDir, guessedName)
            val req = Request.Builder().url(cleanUrl).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body ?: error("Empty response")
                body.byteStream().use { input ->
                    dest.outputStream().use { out -> input.copyTo(out) }
                }
            }
            inspectLocalFiles(listOf(dest), jobDir)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun inspectLocalFile(file: File): Result<ParsedPackageInfo> = withContext(Dispatchers.IO) {
        val jobDir = File(workspaceDir, "local_${System.currentTimeMillis()}").apply { mkdirs() }
        val copied = File(jobDir, file.name)
        file.copyTo(copied, overwrite = true)
        inspectLocalFiles(listOf(copied), jobDir)
    }

    private fun inspectLocalFiles(files: List<File>, jobDir: File): Result<ParsedPackageInfo> {
        return try {
            if (files.size > 1) {
                return Result.success(parseMultiApkSet(files, jobDir))
            }
            val file = files.first()
            val ext = file.extension.lowercase()
            ZipFile(file).use { zf ->
                val entries = zf.entries().toList().map { it.name }
                val format = when {
                    ext == "aab" || entries.any { it == "BundleConfig.pb" || it == "base/manifest/AndroidManifest.xml" } -> PackageFormat.AAB
                    ext == "xapk" || (entries.contains("manifest.json") && entries.any { it.endsWith(".apk") }) -> PackageFormat.XAPK
                    ext == "apkm" || (entries.contains("info.json") && entries.any { it.endsWith(".apk") }) -> PackageFormat.APKM
                    ext == "apks" || entries.contains("toc.pb") || entries.any { it.startsWith("splits/") && it.endsWith(".apk") } -> PackageFormat.APKS
                    entries.count { it.endsWith(".apk") } >= 2 -> PackageFormat.APKS
                    else -> PackageFormat.APK
                }

                when (format) {
                    PackageFormat.APK -> Result.success(parseSingleApk(file, jobDir, entries))
                    PackageFormat.AAB -> Result.success(parseAab(file, zf, jobDir, entries))
                    PackageFormat.APKS, PackageFormat.XAPK, PackageFormat.APKM ->
                        Result.success(parseBundleContainer(format, file, zf, jobDir, entries))
                    PackageFormat.MULTI_APK -> Result.success(parseMultiApkSet(files, jobDir))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseSingleApk(apk: File, jobDir: File, entries: List<String>): ParsedPackageInfo {
        ZipFile(apk).use { zf ->
            val manifestEntry = zf.getEntry("AndroidManifest.xml")
                ?: error("AndroidManifest.xml not found in APK")
            val axml = BinaryAxmlEngine.parse(zf.getInputStream(manifestEntry).readBytes())
            val abis = entries.filter { it.startsWith("lib/") }
                .mapNotNull { it.split("/").getOrNull(1) }.distinct()
            val dexCount = entries.count { it.matches(Regex("^classes\\d*\\.dex$")) }
            val certInfo = readCertFromZip(zf, entries)
            val pmLabel = readSystemApkLabel(apk)

            return ParsedPackageInfo(
                format = PackageFormat.APK,
                sourceLabel = apk.name,
                workingDirPath = jobDir.absolutePath,
                totalSizeBytes = apk.length(),
                packageName = axml.packageName,
                versionCode = axml.versionCode,
                versionName = axml.versionName,
                appLabel = axml.label.ifBlank { pmLabel ?: axml.packageName },
                minSdk = axml.minSdk,
                targetSdk = axml.targetSdk,
                appCategoryId = axml.appCategory,
                customCategoryTag = axml.metaData["klyvopkg.app.sub_category"].orEmpty(),
                debuggable = axml.debuggable,
                allowBackup = axml.allowBackup,
                testOnly = axml.testOnly,
                permissions = axml.permissions,
                activities = axml.activities,
                services = axml.services,
                receivers = axml.receivers,
                providers = axml.providers,
                nativeAbis = abis,
                dexCount = dexCount,
                splits = listOf(SplitEntryInfo(apk.name, apk.length(), "base")),
                signingSchemeSummary = certInfo.first,
                certSha256 = certInfo.second,
                certSubject = certInfo.third,
                metadataNotes = listOf("Binary AXML parsed directly", "DEX files: $dexCount"),
                archiveEntriesSample = entries.take(80)
            )
        }
    }

    private fun parseMultiApkSet(files: List<File>, jobDir: File): ParsedPackageInfo {
        val apks = files.filter { it.extension.equals("apk", ignoreCase = true) }
        if (apks.isEmpty()) error("No APK files in Multi-APK selection")
        val base = apks.firstOrNull { it.name.contains("base", ignoreCase = true) } ?: apks.maxBy { it.length() }
        val baseInfo = ZipFile(base).use { zf ->
            parseSingleApk(base, jobDir, zf.entries().toList().map { it.name })
        }
        val splitInfos = apks.map { f -> classifySplitApk(f.name, f.length()) }
        return baseInfo.copy(
            format = PackageFormat.MULTI_APK,
            sourceLabel = "${apks.size} APKs (${base.name})",
            totalSizeBytes = apks.sumOf { it.length() },
            splits = splitInfos,
            metadataNotes = baseInfo.metadataNotes + "Multi-APK set (${apks.size} files)"
        )
    }

    private fun parseBundleContainer(
        format: PackageFormat,
        archive: File,
        zf: ZipFile,
        jobDir: File,
        entries: List<String>
    ): ParsedPackageInfo {
        val extractDir = File(jobDir, "extracted").apply { mkdirs() }
        val extractedApks = mutableListOf<File>()
        val obbList = mutableListOf<String>()
        val notes = mutableListOf<String>()
        var jsonPkg = ""
        var jsonVerName = ""
        var jsonVerCode = -1L
        var jsonLabel = ""

        entries.forEach { name ->
            val ze = zf.getEntry(name) ?: return@forEach
            if (ze.isDirectory) return@forEach
            val out = File(extractDir, name.replace("..", "_"))
            out.parentFile?.mkdirs()
            zf.getInputStream(ze).use { inp -> out.outputStream().use { o -> inp.copyTo(o) } }
            if (name.endsWith(".apk", ignoreCase = true)) extractedApks.add(out)
            if (name.endsWith(".obb", ignoreCase = true)) obbList.add(name)
        }

        if (format == PackageFormat.XAPK) {
            val mf = File(extractDir, "manifest.json")
            if (mf.exists()) {
                val obj = JSONObject(mf.readText())
                jsonPkg = obj.optString("package_name")
                jsonVerName = obj.optString("version_name")
                jsonVerCode = obj.optLong("version_code", -1L)
                jsonLabel = obj.optString("name")
                notes.add("XAPK v${obj.optInt("xapk_version", 2)} manifest.json parsed")
            }
        } else if (format == PackageFormat.APKM) {
            val inf = File(extractDir, "info.json")
            if (inf.exists()) {
                val obj = JSONObject(inf.readText())
                jsonPkg = obj.optString("pname")
                jsonVerName = obj.optString("release_version")
                jsonVerCode = obj.optLong("versioncode", -1L)
                jsonLabel = obj.optString("app_name")
                notes.add("APKM v${obj.optInt("apkm_version", 1)} info.json parsed")
            }
        } else if (format == PackageFormat.APKS) {
            if (entries.contains("toc.pb")) notes.add("Bundletool toc.pb detected")
        }

        val baseApk = extractedApks.firstOrNull {
            it.name.equals("base.apk", ignoreCase = true) ||
                it.name.contains("base-master", ignoreCase = true) ||
                it.name == "${jsonPkg}.apk"
        } ?: extractedApks.maxByOrNull { it.length() }

        val baseInfo = if (baseApk != null) {
            ZipFile(baseApk).use { bzf ->
                parseSingleApk(baseApk, jobDir, bzf.entries().toList().map { it.name })
            }
        } else {
            error("No base APK found inside ${format.displayName}")
        }

        val splitInfos = extractedApks.map { classifySplitApk(it.name, it.length()) }
        return baseInfo.copy(
            format = format,
            sourceLabel = archive.name,
            workingDirPath = jobDir.absolutePath,
            totalSizeBytes = archive.length(),
            packageName = baseInfo.packageName.ifBlank { jsonPkg },
            versionCode = if (baseInfo.versionCode > 0) baseInfo.versionCode else jsonVerCode.coerceAtLeast(1L),
            versionName = baseInfo.versionName.ifBlank { jsonVerName },
            appLabel = baseInfo.appLabel.ifBlank { jsonLabel },
            splits = splitInfos,
            obbFiles = obbList,
            metadataNotes = notes + baseInfo.metadataNotes,
            archiveEntriesSample = entries.take(80)
        )
    }

    private fun parseAab(
        aabFile: File,
        zf: ZipFile,
        jobDir: File,
        entries: List<String>
    ): ParsedPackageInfo {
        val extractDir = File(jobDir, "extracted_aab").apply { mkdirs() }
        entries.forEach { name ->
            val ze = zf.getEntry(name) ?: return@forEach
            if (!ze.isDirectory) {
                val out = File(extractDir, name.replace("..", "_"))
                out.parentFile?.mkdirs()
                zf.getInputStream(ze).use { inp -> out.outputStream().use { o -> inp.copyTo(o) } }
            }
        }
        val protoManifest = zf.getEntry("base/manifest/AndroidManifest.xml")
            ?.let { zf.getInputStream(it).readBytes() } ?: ByteArray(0)
        val strings = extractAsciiUtf8TokensFromProto(protoManifest)
        val pkgGuess = strings.firstOrNull { it.contains('.') && it.matches(Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")) } ?: "com.unknown.aab"
        val perms = strings.filter { it.startsWith("android.permission.") }.distinct()
        val abis = entries.filter { it.startsWith("base/lib/") }.mapNotNull { it.split("/").getOrNull(2) }.distinct()
        val dexCount = entries.count { it.startsWith("base/dex/") && it.endsWith(".dex") }
        val modules = entries.map { it.substringBefore('/') }
            .filter { it.isNotBlank() && it != "META-INF" && it != "BundleConfig.pb" && it != "BUNDLE-METADATA" }
            .distinct()
        val certInfo = readCertFromZip(zf, entries)

        val metaOverrideFile = File(extractDir, "BUNDLE-METADATA/klyvopkg_meta.json")
        var overrideLabel = aabFile.nameWithoutExtension
        var overrideVerName = "1.0"
        var overrideVerCode = 1L
        var overrideCat = -1
        if (metaOverrideFile.exists()) {
            val o = JSONObject(metaOverrideFile.readText())
            overrideLabel = o.optString("appLabel", overrideLabel)
            overrideVerName = o.optString("versionName", overrideVerName)
            overrideVerCode = o.optLong("versionCode", overrideVerCode)
            overrideCat = o.optInt("appCategory", -1)
        }

        return ParsedPackageInfo(
            format = PackageFormat.AAB,
            sourceLabel = aabFile.name,
            workingDirPath = jobDir.absolutePath,
            totalSizeBytes = aabFile.length(),
            packageName = pkgGuess,
            versionCode = overrideVerCode,
            versionName = overrideVerName,
            appLabel = overrideLabel,
            minSdk = 21,
            targetSdk = 35,
            appCategoryId = overrideCat,
            permissions = perms,
            nativeAbis = abis,
            dexCount = dexCount,
            splits = modules.map { mod -> SplitEntryInfo("$mod/", 0L, "AAB module") },
            signingSchemeSummary = certInfo.first,
            certSha256 = certInfo.second,
            certSubject = certInfo.third,
            metadataNotes = listOf(
                "Protobuf AndroidManifest.xml (${protoManifest.size} bytes)",
                "Modules: ${modules.joinToString(", ")}"
            ),
            archiveEntriesSample = entries.take(80)
        )
    }

    /**
     * Rewrites manifest/metadata, repacks into the requested output format (APK, Multi-APK, AAB, APKS, XAPK, APKM),
     * and signs APK entries with ApkSignerEngine.
     */
    suspend fun editAndRepack(
        parsed: ParsedPackageInfo,
        edit: ManifestEditRequest
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val jobDir = File(parsed.workingDirPath)
            val stamp = System.currentTimeMillis()
            val safePkg = edit.packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")

            // Collect input APKs from working directory
            val extractedDir = File(jobDir, "extracted")
            val candidateApks = when {
                extractedDir.exists() -> extractedDir.walkTopDown().filter { it.isFile && it.extension.equals("apk", true) }.toList()
                else -> jobDir.listFiles()?.filter { it.isFile && it.extension.equals("apk", true) }.orEmpty()
            }

            if (parsed.format == PackageFormat.AAB && edit.outputFormat == PackageFormat.AAB) {
                val aabExtracted = File(jobDir, "extracted_aab")
                val metaFile = File(aabExtracted, "BUNDLE-METADATA/klyvopkg_meta.json").apply { parentFile?.mkdirs() }
                metaFile.writeText(
                    JSONObject().apply {
                        put("packageName", edit.packageName)
                        put("versionCode", edit.versionCode)
                        put("versionName", edit.versionName)
                        put("appLabel", edit.appLabel)
                        put("appCategory", edit.appCategoryId)
                        put("customCategoryTag", edit.customCategoryTag)
                        put("minSdk", edit.minSdk)
                        put("targetSdk", edit.targetSdk)
                    }.toString(2)
                )
                val outAab = File(outputDir, "${safePkg}_v${edit.versionName}_$stamp.aab")
                zipDirectory(aabExtracted, outAab)
                return@withContext Result.success(outAab)
            }

            // Prepare patched & signed APKs
            val stagedDir = File(jobDir, "staged_$stamp").apply { mkdirs() }
            val signedApks = mutableListOf<File>()

            if (candidateApks.isNotEmpty()) {
                for (srcApk in candidateApks) {
                    val patched = File(stagedDir, "${srcApk.nameWithoutExtension}_unsigned.apk")
                    patchSingleApk(srcApk, patched, edit)
                    val signed = File(stagedDir, srcApk.name)
                    signer.signApk(patched, signed)
                    patched.delete()
                    signedApks.add(signed)
                }
            } else {
                // Convert from AAB base/ directory into a standard APK if converting AAB -> APK/APKS/XAPK/APKM
                val aabBase = File(jobDir, "extracted_aab/base")
                if (!aabBase.exists()) error("No APK or AAB payload found to repack")
                val builtUnsigned = File(stagedDir, "base_unsigned.apk")
                buildMinimalApkFromAabBase(aabBase, builtUnsigned, edit)
                val signed = File(stagedDir, "base.apk")
                signer.signApk(builtUnsigned, signed)
                builtUnsigned.delete()
                signedApks.add(signed)
            }

            val obbDir = File(extractedDir, "Android/obb")
            val resultFile = packageFilesIntoFormat(
                targetFormat = edit.outputFormat,
                apks = signedApks,
                obbSourceDir = if (obbDir.exists()) obbDir else null,
                packageName = edit.packageName,
                versionCode = edit.versionCode,
                versionName = edit.versionName,
                appLabel = edit.appLabel,
                minSdk = edit.minSdk,
                stamp = stamp
            )
            Result.success(resultFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getInstalledApps(rootShell: com.example.core.RootShell, includeSystem: Boolean): List<InstalledAppSummary> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val flags = PackageManager.GET_META_DATA
            val pkgMap = linkedMapOf<String, PackageInfo>()
            try {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(flags).forEach { pkgMap[it.packageName] = it }
            } catch (_: Exception) {
            }

            // Also resolve via LAUNCHER query to maximize coverage without QUERY_ALL_PACKAGES
            val mainIntent = android.content.Intent(android.content.Intent.ACTION_MAIN)
            @Suppress("DEPRECATION")
            val resolved = pm.queryIntentActivities(mainIntent, 0)
            resolved.forEach { ri ->
                val p = ri.activityInfo?.packageName ?: return@forEach
                if (!pkgMap.containsKey(p)) {
                    try {
                        @Suppress("DEPRECATION")
                        pkgMap[p] = pm.getPackageInfo(p, flags)
                    } catch (_: Exception) {
                    }
                }
            }

            // If rooted, supplement with `pm list packages -f`
            if (rootShell.status.value.isRooted) {
                val res = rootShell.execSu("pm list packages -f")
                res.stdout.lines().forEach { line ->
                    val pkg = line.substringAfterLast('=', "").trim()
                    if (pkg.isNotBlank() && !pkgMap.containsKey(pkg)) {
                        try {
                            @Suppress("DEPRECATION")
                            pkgMap[pkg] = pm.getPackageInfo(pkg, flags)
                        } catch (_: Exception) {
                        }
                    }
                }
            }

            pkgMap.values.mapNotNull { pi ->
                val ai = pi.applicationInfo ?: return@mapNotNull null
                val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (!includeSystem && isSys) return@mapNotNull null
                val baseFile = ai.publicSourceDir?.let { File(it) }
                val splits = ai.splitPublicSourceDirs?.toList().orEmpty()
                val totalBytes = (baseFile?.length() ?: 0L) + splits.sumOf { File(it).length() }
                val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
                val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) ai.minSdkVersion else 21
                val catId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ai.category else -1

                InstalledAppSummary(
                    packageName = pi.packageName,
                    appName = ai.loadLabel(pm)?.toString().orEmpty().ifBlank { pi.packageName },
                    versionName = pi.versionName ?: "1.0",
                    versionCode = verCode,
                    minSdk = minSdk,
                    targetSdk = ai.targetSdkVersion,
                    categoryId = catId,
                    isSystemApp = isSys,
                    sourceDir = ai.publicSourceDir ?: "",
                    splitDirs = splits,
                    apkTotalBytes = totalBytes,
                    firstInstallTime = pi.firstInstallTime,
                    lastUpdateTime = pi.lastUpdateTime
                )
            }.sortedBy { it.appName.lowercase() }
        }

    suspend fun inspectInstalledApp(app: InstalledAppSummary): Result<ParsedPackageInfo> =
        withContext(Dispatchers.IO) {
            try {
                val jobDir = File(workspaceDir, "installed_${app.packageName}_${System.currentTimeMillis()}").apply { mkdirs() }
                val allPaths = listOf(app.sourceDir) + app.splitDirs
                val copied = allPaths.filter { it.isNotBlank() && File(it).exists() }.mapIndexed { idx, path ->
                    val src = File(path)
                    val destName = if (idx == 0) "base.apk" else src.name
                    val dest = File(jobDir, destName)
                    src.copyTo(dest, overwrite = true)
                    dest
                }
                if (copied.isEmpty()) error("APK source path is not readable")
                inspectLocalFiles(copied, jobDir)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun extractInstalledApp(
        app: InstalledAppSummary,
        targetFormat: PackageFormat
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val stamp = System.currentTimeMillis()
            val staging = File(workspaceDir, "extract_${app.packageName}_$stamp").apply { mkdirs() }
            val apks = mutableListOf<File>()
            val baseSrc = File(app.sourceDir)
            if (!baseSrc.exists()) error("Cannot read base APK at ${app.sourceDir}")
            val baseDest = File(staging, "base.apk")
            baseSrc.copyTo(baseDest, overwrite = true)
            apks.add(baseDest)

            app.splitDirs.forEachIndexed { i, splitPath ->
                val sf = File(splitPath)
                if (sf.exists()) {
                    val dest = File(staging, sf.name.ifBlank { "split_$i.apk" })
                    sf.copyTo(dest, overwrite = true)
                    apks.add(dest)
                }
            }

            val obbCandidate = File(Environment.getExternalStorageDirectory(), "Android/obb/${app.packageName}")
            val out = packageFilesIntoFormat(
                targetFormat = targetFormat,
                apks = apks,
                obbSourceDir = if (obbCandidate.exists() && obbCandidate.isDirectory) obbCandidate else null,
                packageName = app.packageName,
                versionCode = app.versionCode,
                versionName = app.versionName,
                appLabel = app.appName,
                minSdk = app.minSdk,
                stamp = stamp
            )
            Result.success(out)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun exportFromSourceFiles(
        sourceFiles: List<File>,
        targetFormat: PackageFormat,
        packageName: String,
        versionCode: Long,
        versionName: String,
        appLabel: String,
        minSdk: Int,
        obbSourceDir: File?,
        sandboxDataDir: File?
    ): File {
        val stamp = System.currentTimeMillis()
        val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val stageDir = File(workspaceDir, "export_stage_$stamp").apply { mkdirs() }
        try {
            val collectedApks = mutableListOf<File>()
            var resolvedObbDir = obbSourceDir
            var aabFileFound: File? = null

            sourceFiles.filter { it.exists() && it.isFile }.forEach { f ->
                when (f.extension.lowercase()) {
                    "apk" -> collectedApks.add(f)
                    "aab" -> aabFileFound = f
                    "zip", "apks", "xapk", "apkm" -> {
                        ZipFile(f).use { zf ->
                            zf.entries().toList().forEach { ze ->
                                if (ze.isDirectory) return@forEach
                                val cleanName = ze.name.replace("..", "_")
                                if (cleanName.endsWith(".apk", true)) {
                                    val outApk = File(stageDir, File(cleanName).name)
                                    zf.getInputStream(ze).use { inp ->
                                        outApk.outputStream().use { out -> inp.copyTo(out) }
                                    }
                                    collectedApks.add(outApk)
                                } else if (cleanName.endsWith(".obb", true)) {
                                    val obbOut = File(stageDir, "obb/${File(cleanName).name}").apply {
                                        parentFile?.mkdirs()
                                    }
                                    zf.getInputStream(ze).use { inp ->
                                        obbOut.outputStream().use { out -> inp.copyTo(out) }
                                    }
                                    if (resolvedObbDir == null) resolvedObbDir = obbOut.parentFile
                                }
                            }
                        }
                    }
                }
            }

            if (collectedApks.isEmpty() && aabFileFound != null) {
                val aab = aabFileFound!!
                if (targetFormat == PackageFormat.AAB) {
                    val out = File(outputDir, "${safePkg}_v${versionName}_$stamp.aab")
                    ZipFile(aab).use { zf ->
                        ZipOutputStream(out.outputStream().buffered()).use { zos ->
                            zf.entries().toList().forEach { ze ->
                                if (ze.isDirectory || ze.name.startsWith("BUNDLE-METADATA/klyvo_sandbox_data/")) return@forEach
                                zos.putNextEntry(ZipEntry(ze.name))
                                zf.getInputStream(ze).use { inp -> inp.copyTo(zos) }
                                zos.closeEntry()
                            }
                            writeSandboxDataEntries(zos, "BUNDLE-METADATA/klyvo_sandbox_data/", sandboxDataDir)
                        }
                    }
                    return out
                } else {
                    val aabExtract = File(stageDir, "aab_base").apply { mkdirs() }
                    ZipFile(aab).use { zf ->
                        zf.entries().toList().forEach { ze ->
                            if (!ze.isDirectory && ze.name.startsWith("base/")) {
                                val out = File(aabExtract, ze.name.removePrefix("base/").replace("..", "_"))
                                out.parentFile?.mkdirs()
                                zf.getInputStream(ze).use { inp -> out.outputStream().use { o -> inp.copyTo(o) } }
                            }
                        }
                    }
                    val unsignedApk = File(stageDir, "base_unsigned.apk")
                    val signedApk = File(stageDir, "base.apk")
                    buildMinimalApkFromAabBase(
                        aabExtract,
                        unsignedApk,
                        ManifestEditRequest(
                            packageName = packageName,
                            versionCode = versionCode,
                            versionName = versionName,
                            appLabel = appLabel,
                            appCategoryId = -1,
                            customCategoryTag = "",
                            minSdk = minSdk,
                            targetSdk = 35,
                            debuggable = false,
                            allowBackup = true,
                            testOnly = false,
                            addPermissions = emptyList(),
                            removePermissions = emptyList(),
                            customMetadata = emptyMap(),
                            outputFormat = targetFormat
                        )
                    )
                    signer.signApk(unsignedApk, signedApk)
                    collectedApks.add(signedApk)
                }
            }

            if (collectedApks.isEmpty()) error("No package payload files available for export")
            val dedupedApks = collectedApks.distinctBy { it.name }

            return packageFilesIntoFormat(
                targetFormat = targetFormat,
                apks = dedupedApks,
                obbSourceDir = resolvedObbDir,
                packageName = packageName,
                versionCode = versionCode,
                versionName = versionName,
                appLabel = appLabel,
                minSdk = minSdk,
                stamp = stamp,
                sandboxDataDir = sandboxDataDir
            )
        } finally {
            stageDir.deleteRecursively()
        }
    }

    internal fun packageFilesIntoFormat(
        targetFormat: PackageFormat,
        apks: List<File>,
        obbSourceDir: File?,
        packageName: String,
        versionCode: Long,
        versionName: String,
        appLabel: String,
        minSdk: Int,
        stamp: Long,
        sandboxDataDir: File? = null
    ): File {
        val safePkg = packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val baseApk = apks.firstOrNull { it.name.contains("base") } ?: apks.first()
        val hasSandboxData = sandboxDataDir != null && sandboxDataDir.exists()
        return when (targetFormat) {
            PackageFormat.APK -> {
                val out = File(outputDir, "${safePkg}_v${versionName}_$stamp.apk")
                if (!hasSandboxData) {
                    baseApk.copyTo(out, overwrite = true)
                } else {
                    val tempUnsigned = File(outputDir, ".tmp_${safePkg}_$stamp.apk")
                    ZipFile(baseApk).use { zf ->
                        ZipOutputStream(tempUnsigned.outputStream().buffered()).use { zos ->
                            zf.entries().toList().forEach { ze ->
                                if (ze.isDirectory || ze.name.startsWith("META-INF/") || ze.name.startsWith("assets/klyvo_sandbox_data/")) return@forEach
                                zos.putNextEntry(ZipEntry(ze.name))
                                zf.getInputStream(ze).use { inp -> inp.copyTo(zos) }
                                zos.closeEntry()
                            }
                            writeSandboxDataEntries(zos, "assets/klyvo_sandbox_data/", sandboxDataDir)
                        }
                    }
                    signer.signApk(tempUnsigned, out)
                    tempUnsigned.delete()
                }
                out
            }
            PackageFormat.MULTI_APK -> {
                val out = File(outputDir, "${safePkg}_v${versionName}_multiapk_$stamp.zip")
                ZipOutputStream(out.outputStream().buffered()).use { zos ->
                    apks.forEach { apk ->
                        zos.putNextEntry(ZipEntry(apk.name))
                        apk.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                    obbSourceDir?.listFiles()?.filter { it.isFile && it.extension.equals("obb", true) }?.forEach { obb ->
                        zos.putNextEntry(ZipEntry("obb/${obb.name}"))
                        obb.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                    writeSandboxDataEntries(zos, "klyvo_sandbox_data/", sandboxDataDir)
                }
                out
            }
            PackageFormat.APKS -> {
                val out = File(outputDir, "${safePkg}_v${versionName}_$stamp.apks")
                ZipOutputStream(out.outputStream().buffered()).use { zos ->
                    apks.forEachIndexed { idx, apk ->
                        val entryName = if (idx == 0) "splits/base-master.apk" else "splits/${apk.name}"
                        zos.putNextEntry(ZipEntry(entryName))
                        apk.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                    zos.putNextEntry(ZipEntry("toc.pb"))
                    zos.write("KLYVOPKG_APKS_TOC:$packageName:$versionCode".toByteArray())
                    zos.closeEntry()
                    writeSandboxDataEntries(zos, "klyvo_sandbox_data/", sandboxDataDir)
                }
                out
            }
            PackageFormat.XAPK -> {
                val out = File(outputDir, "${safePkg}_v${versionName}_$stamp.xapk")
                val splitsJson = JSONArray()
                val expansionsJson = JSONArray()
                ZipOutputStream(out.outputStream().buffered()).use { zos ->
                    apks.forEachIndexed { idx, apk ->
                        val fileEntryName = if (idx == 0) "$packageName.apk" else apk.name
                        splitsJson.put(JSONObject().apply {
                            put("id", if (idx == 0) "base" else apk.nameWithoutExtension)
                            put("file", fileEntryName)
                        })
                        zos.putNextEntry(ZipEntry(fileEntryName))
                        apk.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                    obbSourceDir?.listFiles()?.filter { it.isFile && it.extension.equals("obb", true) }?.forEach { obb ->
                        val rel = "Android/obb/$packageName/${obb.name}"
                        expansionsJson.put(JSONObject().apply {
                            put("file", rel)
                            put("install_location", "EXTERNAL_STORAGE")
                            put("install_path", rel)
                        })
                        zos.putNextEntry(ZipEntry(rel))
                        obb.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                    val manifestJson = JSONObject().apply {
                        put("xapk_version", 2)
                        put("package_name", packageName)
                        put("name", appLabel)
                        put("version_code", versionCode.toString())
                        put("version_name", versionName)
                        put("min_sdk_version", minSdk.toString())
                        put("split_apks", splitsJson)
                        if (expansionsJson.length() > 0) put("expansions", expansionsJson)
                        if (hasSandboxData) put("klyvo_sandbox_data", true)
                    }
                    zos.putNextEntry(ZipEntry("manifest.json"))
                    zos.write(manifestJson.toString(2).toByteArray())
                    zos.closeEntry()
                    writeSandboxDataEntries(zos, "klyvo_sandbox_data/", sandboxDataDir)
                }
                out
            }
            PackageFormat.APKM -> {
                val out = File(outputDir, "${safePkg}_v${versionName}_$stamp.apkm")
                val splitList = JSONArray()
                ZipOutputStream(out.outputStream().buffered()).use { zos ->
                    apks.forEach { apk ->
                        splitList.put(apk.name)
                        zos.putNextEntry(ZipEntry(apk.name))
                        apk.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                    val infoJson = JSONObject().apply {
                        put("apkm_version", 1)
                        put("pname", packageName)
                        put("app_name", appLabel)
                        put("release_version", versionName)
                        put("versioncode", versionCode.toString())
                        put("min_api", minSdk.toString())
                        put("split_apks", splitList)
                        if (hasSandboxData) put("klyvo_sandbox_data", true)
                    }
                    zos.putNextEntry(ZipEntry("info.json"))
                    zos.write(infoJson.toString(2).toByteArray())
                    zos.closeEntry()
                    writeSandboxDataEntries(zos, "klyvo_sandbox_data/", sandboxDataDir)
                }
                out
            }
            PackageFormat.AAB -> {
                val out = File(outputDir, "${safePkg}_v${versionName}_$stamp.aab")
                ZipOutputStream(out.outputStream().buffered()).use { zos ->
                    ZipFile(baseApk).use { zf ->
                        zf.entries().toList().forEach { ze ->
                            if (ze.isDirectory || ze.name.startsWith("META-INF/")) return@forEach
                            val mapped = when {
                                ze.name == "AndroidManifest.xml" -> "base/manifest/AndroidManifest.xml"
                                ze.name.endsWith(".dex") -> "base/dex/${ze.name}"
                                ze.name == "resources.arsc" -> "base/resources.pb"
                                else -> "base/root/${ze.name}"
                            }
                            zos.putNextEntry(ZipEntry(mapped))
                            zf.getInputStream(ze).use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    }
                    zos.putNextEntry(ZipEntry("BundleConfig.pb"))
                    zos.write("KLYVOPKG_AAB_BUNDLE:$packageName:$versionCode".toByteArray())
                    zos.closeEntry()
                    zos.putNextEntry(ZipEntry("BUNDLE-METADATA/klyvopkg_meta.json"))
                    zos.write(
                        JSONObject().apply {
                            put("packageName", packageName)
                            put("versionCode", versionCode)
                            put("versionName", versionName)
                            put("appLabel", appLabel)
                            put("hasSandboxData", hasSandboxData)
                        }.toString(2).toByteArray()
                    )
                    zos.closeEntry()
                    writeSandboxDataEntries(zos, "BUNDLE-METADATA/klyvo_sandbox_data/", sandboxDataDir)
                }
                out
            }
        }
    }

    private fun writeSandboxDataEntries(
        zos: ZipOutputStream,
        entryPrefix: String,
        sandboxDataDir: File?
    ) {
        if (sandboxDataDir == null || !sandboxDataDir.exists()) return
        val written = mutableSetOf<String>()
        val manifestEntry = "${entryPrefix}.klyvo_sandbox_manifest.json"
        zos.putNextEntry(ZipEntry(manifestEntry))
        zos.write(
            JSONObject().apply {
                put("klyvo_sandbox", 1)
                put("exportedAtMs", System.currentTimeMillis())
            }.toString(2).toByteArray()
        )
        zos.closeEntry()
        written.add(manifestEntry)

        sandboxDataDir.walkTopDown().filter { it.isFile }.forEach { f ->
            val rel = f.relativeTo(sandboxDataDir).path.replace(File.separatorChar, '/')
            val entryName = "${entryPrefix}$rel"
            if (written.add(entryName)) {
                zos.putNextEntry(ZipEntry(entryName))
                f.inputStream().use { inp -> inp.copyTo(zos) }
                zos.closeEntry()
            }
        }
    }

    private fun patchSingleApk(srcApk: File, dstApk: File, edit: ManifestEditRequest) {
        ZipFile(srcApk).use { zf ->
            ZipOutputStream(FileOutputStream(dstApk).buffered()).use { zos ->
                zf.entries().toList().forEach { entry ->
                    if (entry.isDirectory || entry.name.startsWith("META-INF/")) return@forEach
                    val rawBytes = zf.getInputStream(entry).readBytes()
                    val outBytes = if (entry.name == "AndroidManifest.xml") {
                        BinaryAxmlEngine.rewrite(rawBytes, edit)
                    } else {
                        rawBytes
                    }
                    zos.putNextEntry(ZipEntry(entry.name))
                    zos.write(outBytes)
                    zos.closeEntry()
                }
            }
        }
    }

    private fun buildMinimalApkFromAabBase(baseDir: File, outApk: File, edit: ManifestEditRequest) {
        ZipOutputStream(FileOutputStream(outApk).buffered()).use { zos ->
            baseDir.walkTopDown().filter { it.isFile }.forEach { f ->
                val rel = f.relativeTo(baseDir).path.replace(File.separatorChar, '/')
                val targetName = when {
                    rel.startsWith("dex/") -> rel.removePrefix("dex/")
                    rel.startsWith("root/") -> rel.removePrefix("root/")
                    rel == "manifest/AndroidManifest.xml" -> "AndroidManifest.xml"
                    else -> rel
                }
                zos.putNextEntry(ZipEntry(targetName))
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
            zos.putNextEntry(ZipEntry("assets/klyvopkg_aab_conversion.json"))
            zos.write(
                JSONObject().apply {
                    put("packageName", edit.packageName)
                    put("versionCode", edit.versionCode)
                    put("versionName", edit.versionName)
                    put("appLabel", edit.appLabel)
                    put("appCategory", edit.appCategoryId)
                }.toString(2).toByteArray()
            )
            zos.closeEntry()
        }
    }

    private fun zipDirectory(dir: File, outZip: File) {
        ZipOutputStream(FileOutputStream(outZip).buffered()).use { zos ->
            dir.walkTopDown().filter { it.isFile }.forEach { f ->
                val rel = f.relativeTo(dir).path.replace(File.separatorChar, '/')
                zos.putNextEntry(ZipEntry(rel))
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
    }

    private fun classifySplitApk(name: String, size: Long): SplitEntryInfo {
        val lower = name.lowercase()
        val abi = listOf("arm64-v8a", "arm64_v8a", "armeabi-v7a", "armeabi_v7a", "x86_64", "x86")
            .firstOrNull { lower.contains(it) }
        val dpi = listOf("ldpi", "mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi", "tvdpi")
            .firstOrNull { lower.contains(it) }
        val role = when {
            lower.contains("base") -> "base"
            abi != null -> "ABI split"
            dpi != null -> "Density split"
            lower.contains("config.") -> "Locale/Config split"
            else -> "Feature/Split APK"
        }
        return SplitEntryInfo(name, size, role, abi = abi, density = dpi)
    }

    private fun readCertFromZip(zf: ZipFile, entries: List<String>): Triple<String, String, String> {
        val sigFile = entries.firstOrNull {
            it.startsWith("META-INF/") && (it.endsWith(".RSA") || it.endsWith(".DSA") || it.endsWith(".EC"))
        } ?: return Triple("Unsigned / v2+ only", "N/A", "Unknown")
        return try {
            val bytes = zf.getInputStream(zf.getEntry(sigFile)).readBytes()
            val cf = CertificateFactory.getInstance("X.509")
            val certs = cf.generateCertificates(bytes.inputStream())
            val firstCert = certs.firstOrNull() as? X509Certificate
            if (firstCert != null) {
                val sha = MessageDigest.getInstance("SHA-256").digest(firstCert.encoded)
                    .joinToString(":") { "%02X".format(it) }
                Triple("JAR v1 (${sigFile.substringAfterLast('.')}) + v2/v3", sha, firstCert.subjectX500Principal.name)
            } else {
                Triple("JAR Signature ($sigFile)", "N/A", "PKCS7")
            }
        } catch (_: Exception) {
            Triple("JAR Signature ($sigFile)", "N/A", "Unparsed")
        }
    }

    private fun readSystemApkLabel(apk: File): String? = try {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(apk.absolutePath, 0)
        info?.applicationInfo?.apply {
            sourceDir = apk.absolutePath
            publicSourceDir = apk.absolutePath
        }?.loadLabel(pm)?.toString()
    } catch (_: Exception) {
        null
    }

    private fun extractAsciiUtf8TokensFromProto(bytes: ByteArray): List<String> {
        if (bytes.isEmpty()) return emptyList()
        val found = mutableListOf<String>()
        val sb = StringBuilder()
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c in 0x20..0x7E) {
                sb.append(c.toChar())
            } else {
                if (sb.length >= 4) found.add(sb.toString())
                sb.setLength(0)
            }
        }
        if (sb.length >= 4) found.add(sb.toString())
        return found.distinct()
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
