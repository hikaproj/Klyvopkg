package com.example.core

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

enum class DataModuleId(
    val titleJa: String,
    val titleEn: String,
    val description: String,
    val dependsOn: List<DataModuleId>
) {
    SIGNING_KEYS(
        titleJa = "署名キーストア",
        titleEn = "APK Signing Keys",
        description = "RSA-2048 private key & X.509 certificate for signing repacked packages",
        dependsOn = emptyList()
    ),
    PKG_WORKSPACE(
        titleJa = "パッケージ作業領域・出力物",
        titleEn = "Package Workspace & Outputs",
        description = "Parsed workspaces, patched packages, and extracted APK/APKS/XAPK/APKM/AAB archives",
        dependsOn = listOf(SIGNING_KEYS)
    ),
    CONTAINERS(
        titleJa = "Klyvo コンテナ仮想環境",
        titleEn = "Klyvo Container Sandboxes",
        description = "Isolated virtual containers, staged apps, and per-container sandbox data",
        dependsOn = listOf(PKG_WORKSPACE)
    ),
    CATEGORY_CACHE(
        titleJa = "取得済みアプリ分類キャッシュ",
        titleEn = "Fetched Category Cache",
        description = "Downloaded remote app category definitions",
        dependsOn = emptyList()
    ),
    FILE_BOOKMARKS(
        titleJa = "ファイルお気に入り",
        titleEn = "File Bookmarks",
        description = "Saved local directory shortcuts",
        dependsOn = emptyList()
    ),
    SFTP_PRESETS(
        titleJa = "SFTP / FTP 接続プリセット",
        titleEn = "SFTP / FTP Presets",
        description = "Saved host, credential, and Windows drive profiles",
        dependsOn = emptyList()
    ),
    SFTP_FAVORITES(
        titleJa = "SFTP / FTP お気に入りパス",
        titleEn = "SFTP / FTP Favorites",
        description = "Remote folder shortcuts bound to SFTP/FTP presets",
        dependsOn = listOf(SFTP_PRESETS)
    ),
    WEB_SERVER_INBOX(
        titleJa = "Webサーバー共有 & 受信データ",
        titleEn = "Web Server Shared & Inbox",
        description = "Files uploaded or shared through the local HTTP console",
        dependsOn = emptyList()
    ),
    BENCHMARK_HISTORY(
        titleJa = "ベンチマーク計測履歴",
        titleEn = "Benchmark History",
        description = "Stored CPU, GPU, Storage, Display, and Camera benchmark logs",
        dependsOn = emptyList()
    ),
    BROWSER_BOOKMARKS(
        titleJa = "ブラウザ ブックマーク & 履歴",
        titleEn = "Browser Bookmarks & History",
        description = "Saved sites and navigation history",
        dependsOn = emptyList()
    ),
    BROWSER_PLUGINS(
        titleJa = "ブラウザ プラグイン & スクリプト",
        titleEn = "Browser Plugins & Scripts",
        description = "Enabled userscripts and CSS/JS extensions",
        dependsOn = listOf(BROWSER_BOOKMARKS)
    ),
    CUSTOM_LANGUAGES(
        titleJa = "カスタム言語パック",
        titleEn = "Custom Language Packs",
        description = "Imported external JSON translation files",
        dependsOn = emptyList()
    )
}

data class DataModuleStats(
    val id: DataModuleId,
    val sizeBytes: Long,
    val itemCountHint: String,
    val dependents: List<DataModuleId>
)

data class DependencyPlan(
    val requested: Set<DataModuleId>,
    val requiredExtras: Set<DataModuleId>,
    val blockedOrCascaded: Set<DataModuleId>
)

class DataDependencyManager(private val context: Context) {

    fun inspectAllModules(): List<DataModuleStats> {
        return DataModuleId.entries.map { id ->
            val paths = filesForModule(id)
            val total = paths.sumOf { dirOrFileSize(it) }
            val count = paths.sumOf { if (it.isDirectory) it.listFiles()?.size ?: 0 else if (it.exists()) 1 else 0 }
            val dependents = DataModuleId.entries.filter { id in it.dependsOn }
            DataModuleStats(
                id = id,
                sizeBytes = total,
                itemCountHint = "$count file(s)/entry",
                dependents = dependents
            )
        }
    }

    /**
     * When exporting/importing selected modules, automatically resolves upstream dependencies.
     */
    fun resolveExportDependencies(selected: Set<DataModuleId>): DependencyPlan {
        val extras = linkedSetOf<DataModuleId>()
        fun visit(id: DataModuleId) {
            id.dependsOn.forEach { dep ->
                if (dep !in selected && dep !in extras) {
                    extras.add(dep)
                    visit(dep)
                }
            }
        }
        selected.forEach { visit(it) }
        return DependencyPlan(requested = selected, requiredExtras = extras, blockedOrCascaded = emptySet())
    }

    /**
     * When deleting selected modules, detects downstream dependents so partial deletion cannot break references.
     */
    fun resolveDeleteImpact(selected: Set<DataModuleId>): DependencyPlan {
        val cascaded = linkedSetOf<DataModuleId>()
        fun visitDependents(id: DataModuleId) {
            DataModuleId.entries.filter { id in it.dependsOn }.forEach { child ->
                if (child !in selected && child !in cascaded) {
                    cascaded.add(child)
                    visitDependents(child)
                }
            }
        }
        selected.forEach { visitDependents(it) }
        return DependencyPlan(requested = selected, requiredExtras = emptySet(), blockedOrCascaded = cascaded)
    }

    suspend fun deleteModules(
        selected: Set<DataModuleId>,
        cascadeDependents: Boolean
    ): Result<Set<DataModuleId>> = withContext(Dispatchers.IO) {
        try {
            val impact = resolveDeleteImpact(selected)
            if (impact.blockedOrCascaded.isNotEmpty() && !cascadeDependents) {
                error("Cannot delete without dependents: ${impact.blockedOrCascaded.joinToString { it.titleEn }}")
            }
            val toDelete = if (cascadeDependents) selected + impact.blockedOrCascaded else selected
            toDelete.forEach { id ->
                filesForModule(id).forEach { f ->
                    if (f.exists()) f.deleteRecursively()
                    if (f.isDirectory) f.mkdirs()
                }
            }
            Result.success(toDelete)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportBackupToJson(selected: Set<DataModuleId>, includeDependencies: Boolean): Result<File> =
        withContext(Dispatchers.IO) {
            try {
                val plan = resolveExportDependencies(selected)
                val finalSet = if (includeDependencies) selected + plan.requiredExtras else selected
                val modulesJson = JSONObject()
                finalSet.forEach { id ->
                    val filesArr = JSONArray()
                    filesForModule(id).forEach { root ->
                        collectFilesRecursive(root).forEach { (relName, contentStr) ->
                            filesArr.put(JSONObject().apply {
                                put("path", relName)
                                put("content", contentStr)
                            })
                        }
                    }
                    modulesJson.put(id.name, filesArr)
                }
                val payloadStr = modulesJson.toString()
                val sha = MessageDigest.getInstance("SHA-256")
                    .digest(payloadStr.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }

                val rootObj = JSONObject().apply {
                    put("format", "klyvopkg_backup_v1")
                    put("createdAtMs", System.currentTimeMillis())
                    put("sha256", sha)
                    put("modules", modulesJson)
                }
                val backupDir = File(context.filesDir, "backups").apply { mkdirs() }
                val outFile = File(backupDir, "klyvopkg_backup_${System.currentTimeMillis()}.json")
                outFile.writeText(rootObj.toString(2))
                Result.success(outFile)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun importBackupFromUri(
        uri: Uri,
        selectedModulesOnly: Set<DataModuleId>?,
        overwriteExisting: Boolean
    ): Result<List<DataModuleId>> = withContext(Dispatchers.IO) {
        try {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Cannot read backup file")
            val root = JSONObject(raw)
            if (root.optString("format") != "klyvopkg_backup_v1") {
                error("Unsupported backup format")
            }
            val modulesObj = root.getJSONObject("modules")
            val keys = modulesObj.keys().asSequence().toList()
            val imported = mutableListOf<DataModuleId>()

            for (key in keys) {
                val id = runCatching { DataModuleId.valueOf(key) }.getOrNull() ?: continue
                if (selectedModulesOnly != null && id !in selectedModulesOnly) continue
                val arr = modulesObj.getJSONArray(key)
                if (overwriteExisting) {
                    filesForModule(id).forEach { if (it.exists()) it.deleteRecursively() }
                }
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val rel = item.getString("path").replace("..", "_")
                    val content = item.getString("content")
                    val target = File(context.filesDir, rel)
                    target.parentFile?.mkdirs()
                    if (overwriteExisting || !target.exists()) {
                        target.writeText(content)
                    }
                }
                imported.add(id)
            }
            Result.success(imported)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun filesForModule(id: DataModuleId): List<File> = when (id) {
        DataModuleId.SIGNING_KEYS -> listOf(File(context.filesDir, "signing_keys"))
        DataModuleId.PKG_WORKSPACE -> listOf(
            File(context.filesDir, "pkg_workspace"),
            File(context.filesDir, "pkg_outputs")
        )
        DataModuleId.CONTAINERS -> listOf(File(context.filesDir, "containers"))
        DataModuleId.CATEGORY_CACHE -> listOf(File(context.filesDir, "app_categories_cache.json"))
        DataModuleId.FILE_BOOKMARKS -> listOf(File(context.filesDir, "file_bookmarks.json"))
        DataModuleId.SFTP_PRESETS -> listOf(File(context.filesDir, "remote_presets.json"))
        DataModuleId.SFTP_FAVORITES -> listOf(File(context.filesDir, "remote_favorites.json"))
        DataModuleId.WEB_SERVER_INBOX -> listOf(
            File(context.filesDir, "web_shared"),
            File(context.filesDir, "web_pkg_inbox")
        )
        DataModuleId.BENCHMARK_HISTORY -> listOf(File(context.filesDir, "benchmark_history.json"))
        DataModuleId.BROWSER_BOOKMARKS -> listOf(
            File(context.filesDir, "browser_bookmarks.json"),
            File(context.filesDir, "browser_history.json")
        )
        DataModuleId.BROWSER_PLUGINS -> listOf(File(context.filesDir, "browser_plugins.json"))
        DataModuleId.CUSTOM_LANGUAGES -> listOf(File(context.filesDir, "custom_languages"))
    }

    private fun dirOrFileSize(file: File): Long {
        if (!file.exists()) return 0L
        return if (file.isFile) file.length() else file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun collectFilesRecursive(root: File): List<Pair<String, String>> {
        if (!root.exists()) return emptyList()
        val results = mutableListOf<Pair<String, String>>()
        val files = if (root.isFile) listOf(root) else root.walkTopDown().filter { it.isFile }.toList()
        files.forEach { f ->
            // Only serialize text/JSON/small config files directly into JSON backup (skip huge binary APKs in JSON backup)
            if (f.length() <= 512 * 1024 && (f.extension in listOf("json", "txt", "xml", "js", "css", "pk8", "der").map { it })) {
                val rel = f.relativeTo(context.filesDir).path.replace(File.separatorChar, '/')
                val content = runCatching { f.readText() }.getOrNull()
                if (content != null) results.add(rel to content)
            }
        }
        return results
    }
}
