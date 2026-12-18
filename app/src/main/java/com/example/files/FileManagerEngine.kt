package com.example.files

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.example.core.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class FileNodeItem(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val permissions: String,
    val isRootRead: Boolean = false
)

data class FileBookmark(
    val id: String,
    val label: String,
    val path: String
)

data class FileChecksums(
    val md5: String,
    val sha1: String,
    val sha256: String,
    val crc32: String
)

data class StorageOverview(
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long
)

class FileManagerEngine(
    private val context: Context,
    private val rootShell: RootShell
) {
    private val bookmarksFile = File(context.filesDir, "file_bookmarks.json")

    fun defaultStartPath(): String {
        val ext = Environment.getExternalStorageDirectory()
        return if (ext.exists() && ext.canRead()) ext.absolutePath else context.filesDir.absolutePath
    }

    fun getQuickRoots(): List<Pair<String, String>> = listOf(
        "App Sandbox" to context.filesDir.absolutePath,
        "Built Packages" to File(context.filesDir, "pkg_outputs").absolutePath,
        "Internal Storage" to Environment.getExternalStorageDirectory().absolutePath,
        "Root (/)" to "/",
        "System (/system)" to "/system",
        "Proc (/proc)" to "/proc",
        "Sys (/sys)" to "/sys"
    )

    fun getStorageOverview(path: String): StorageOverview {
        return try {
            val sf = StatFs(path)
            val total = sf.totalBytes
            val free = sf.availableBytes
            StorageOverview(total, free, (total - free).coerceAtLeast(0L))
        } catch (_: Exception) {
            StorageOverview(0L, 0L, 0L)
        }
    }

    suspend fun listDirectory(
        path: String,
        useRoot: Boolean,
        showHidden: Boolean
    ): Result<List<FileNodeItem>> = withContext(Dispatchers.IO) {
        try {
            val dir = File(path)
            if (!useRoot) {
                val children = dir.listFiles()
                if (children != null) {
                    val items = children.filter { showHidden || !it.name.startsWith(".") }
                        .map { f ->
                            val perms = buildString {
                                append(if (f.isDirectory) 'd' else '-')
                                append(if (f.canRead()) 'r' else '-')
                                append(if (f.canWrite()) 'w' else '-')
                                append(if (f.canExecute()) 'x' else '-')
                            }
                            FileNodeItem(
                                name = f.name,
                                path = f.absolutePath,
                                isDirectory = f.isDirectory,
                                sizeBytes = if (f.isDirectory) 0L else f.length(),
                                lastModified = f.lastModified(),
                                permissions = perms,
                                isRootRead = false
                            )
                        }
                        .sortedWith(compareByDescending<FileNodeItem> { it.isDirectory }.thenBy { it.name.lowercase() })
                    return@withContext Result.success(items)
                }
            }

            if (useRoot && rootShell.status.value.isRooted) {
                val flag = if (showHidden) "-la" else "-l"
                val res = rootShell.execSu("ls $flag \"${path.replace("\"", "\\\"")}\"")
                if (res.exitCode != 0 && res.stdout.isBlank()) {
                    error(res.stderr.ifBlank { "Root ls failed" })
                }
                val parsed = parseLsOutput(path, res.stdout)
                    .filter { it.name != "." && it.name != ".." }
                    .sortedWith(compareByDescending<FileNodeItem> { it.isDirectory }.thenBy { it.name.lowercase() })
                return@withContext Result.success(parsed)
            }

            error("Directory not readable without SAF or Root: $path")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseLsOutput(parentPath: String, output: String): List<FileNodeItem> {
        val list = mutableListOf<FileNodeItem>()
        val cleanParent = if (parentPath == "/") "" else parentPath.trimEnd('/')
        for (line in output.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("total ")) continue
            val parts = trimmed.split(Regex("\\s+"), limit = 8)
            if (parts.size < 8) continue
            val perms = parts[0]
            val isDir = perms.startsWith("d") || perms.startsWith("l")
            val size = parts[4].toLongOrNull() ?: 0L
            val rawName = parts[7].substringBefore(" -> ").trim()
            if (rawName.isBlank()) continue
            list.add(
                FileNodeItem(
                    name = rawName,
                    path = "$cleanParent/$rawName",
                    isDirectory = isDir,
                    sizeBytes = size,
                    lastModified = 0L,
                    permissions = perms,
                    isRootRead = true
                )
            )
        }
        return list
    }

    suspend fun createFolder(parentPath: String, name: String, useRoot: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val target = File(parentPath, name.trim())
                if (useRoot && rootShell.status.value.isRooted) {
                    val res = rootShell.execSu("mkdir -p \"${target.absolutePath}\"")
                    if (res.exitCode != 0) error(res.stderr)
                } else {
                    if (!target.mkdirs()) error("Failed to create folder")
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun createFile(parentPath: String, name: String, content: String, useRoot: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val target = File(parentPath, name.trim())
                if (useRoot && rootShell.status.value.isRooted && !File(parentPath).canWrite()) {
                    val tmp = File(context.cacheDir, "root_tmp_${System.currentTimeMillis()}")
                    tmp.writeText(content)
                    val res = rootShell.execSu("cp \"${tmp.absolutePath}\" \"${target.absolutePath}\"")
                    tmp.delete()
                    if (res.exitCode != 0) error(res.stderr)
                } else {
                    target.writeText(content)
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun copyOrMove(srcPath: String, destDir: String, move: Boolean, useRoot: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val src = File(srcPath)
                val dst = File(destDir, src.name)
                if (useRoot && rootShell.status.value.isRooted && (!src.canRead() || !File(destDir).canWrite())) {
                    val cmd = if (move) "mv" else "cp -r"
                    val res = rootShell.execSu("$cmd \"${src.absolutePath}\" \"${dst.absolutePath}\"")
                    if (res.exitCode != 0) error(res.stderr)
                } else {
                    if (src.isDirectory) {
                        src.copyRecursively(dst, overwrite = true)
                    } else {
                        src.copyTo(dst, overwrite = true)
                    }
                    if (move) src.deleteRecursively()
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun rename(path: String, newName: String, useRoot: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val src = File(path)
                val dst = File(src.parentFile, newName.trim())
                if (useRoot && rootShell.status.value.isRooted && !src.canWrite()) {
                    val res = rootShell.execSu("mv \"${src.absolutePath}\" \"${dst.absolutePath}\"")
                    if (res.exitCode != 0) error(res.stderr)
                } else {
                    if (!src.renameTo(dst)) error("Rename failed")
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun delete(path: String, useRoot: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val f = File(path)
                if (useRoot && rootShell.status.value.isRooted && !f.canWrite()) {
                    val res = rootShell.execSu("rm -rf \"${f.absolutePath}\"")
                    if (res.exitCode != 0) error(res.stderr)
                } else {
                    if (!f.deleteRecursively()) error("Delete failed")
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun chmod(path: String, mode: String): Result<Unit> = withContext(Dispatchers.IO) {
        val res = rootShell.execSu("chmod $mode \"$path\"")
        if (res.exitCode == 0) Result.success(Unit) else Result.failure(IllegalStateException(res.stderr))
    }

    suspend fun readTextOrHex(path: String, hexMode: Boolean, useRoot: Boolean): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val f = File(path)
                val bytes = if (f.canRead()) {
                    f.inputStream().use { inp ->
                        val buf = ByteArray(minOf(65536, f.length().toInt().coerceAtLeast(0)))
                        val read = inp.read(buf)
                        if (read > 0) buf.copyOf(read) else ByteArray(0)
                    }
                } else if (useRoot && rootShell.status.value.isRooted) {
                    val tmp = File(context.cacheDir, "view_tmp_${System.currentTimeMillis()}")
                    rootShell.execSu("head -c 65536 \"$path\" > \"${tmp.absolutePath}\" && chmod 644 \"${tmp.absolutePath}\"")
                    val b = if (tmp.exists()) tmp.readBytes() else ByteArray(0)
                    tmp.delete()
                    b
                } else {
                    error("File is not readable")
                }
                if (!hexMode) {
                    Result.success(String(bytes, Charsets.UTF_8))
                } else {
                    val sb = StringBuilder()
                    var offset = 0
                    while (offset < bytes.size) {
                        val end = minOf(offset + 16, bytes.size)
                        sb.append("%08X  ".format(offset))
                        for (i in offset until offset + 16) {
                            if (i < end) sb.append("%02X ".format(bytes[i])) else sb.append("   ")
                        }
                        sb.append(" |")
                        for (i in offset until end) {
                            val c = bytes[i].toInt() and 0xFF
                            sb.append(if (c in 32..126) c.toChar() else '.')
                        }
                        sb.append("|\n")
                        offset += 16
                    }
                    Result.success(sb.toString())
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun computeChecksums(path: String): Result<FileChecksums> = withContext(Dispatchers.IO) {
        try {
            val f = File(path)
            val md5 = MessageDigest.getInstance("MD5")
            val sha1 = MessageDigest.getInstance("SHA-1")
            val sha256 = MessageDigest.getInstance("SHA-256")
            val crc = CRC32()
            f.inputStream().use { inp ->
                val buf = ByteArray(16384)
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    md5.update(buf, 0, n)
                    sha1.update(buf, 0, n)
                    sha256.update(buf, 0, n)
                    crc.update(buf, 0, n)
                }
            }
            Result.success(
                FileChecksums(
                    md5 = md5.digest().joinToString("") { "%02x".format(it) },
                    sha1 = sha1.digest().joinToString("") { "%02x".format(it) },
                    sha256 = sha256.digest().joinToString("") { "%02x".format(it) },
                    crc32 = "%08x".format(crc.value)
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun compressToZip(paths: List<String>, outZipPath: String): Result<File> =
        withContext(Dispatchers.IO) {
            try {
                val outFile = File(outZipPath)
                ZipOutputStream(FileOutputStream(outFile).buffered()).use { zos ->
                    paths.forEach { p ->
                        val f = File(p)
                        if (f.isDirectory) {
                            f.walkTopDown().filter { it.isFile }.forEach { child ->
                                val rel = "${f.name}/${child.relativeTo(f).path.replace(File.separatorChar, '/')}"
                                zos.putNextEntry(ZipEntry(rel))
                                child.inputStream().use { it.copyTo(zos) }
                                zos.closeEntry()
                            }
                        } else if (f.exists()) {
                            zos.putNextEntry(ZipEntry(f.name))
                            f.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    }
                }
                Result.success(outFile)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun extractArchive(zipPath: String, destDirPath: String): Result<File> =
        withContext(Dispatchers.IO) {
            try {
                val destDir = File(destDirPath).apply { mkdirs() }
                ZipFile(File(zipPath)).use { zf ->
                    zf.entries().toList().forEach { ze ->
                        val safeName = ze.name.replace("..", "_")
                        val out = File(destDir, safeName)
                        if (ze.isDirectory) {
                            out.mkdirs()
                        } else {
                            out.parentFile?.mkdirs()
                            zf.getInputStream(ze).use { inp -> out.outputStream().use { o -> inp.copyTo(o) } }
                        }
                    }
                }
                Result.success(destDir)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun loadBookmarks(): List<FileBookmark> {
        if (!bookmarksFile.exists()) {
            return listOf(
                FileBookmark("bm_pkg", "Built Packages", File(context.filesDir, "pkg_outputs").absolutePath),
                FileBookmark("bm_dl", "Downloads", Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath)
            )
        }
        return try {
            val arr = JSONArray(bookmarksFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                FileBookmark(o.getString("id"), o.getString("label"), o.getString("path"))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveBookmarks(list: List<FileBookmark>) {
        val arr = JSONArray()
        list.forEach { b ->
            arr.put(JSONObject().apply {
                put("id", b.id)
                put("label", b.label)
                put("path", b.path)
            })
        }
        bookmarksFile.writeText(arr.toString(2))
    }
}
