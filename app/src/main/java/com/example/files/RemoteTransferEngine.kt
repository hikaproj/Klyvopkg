package com.example.files

import android.content.Context
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPSClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Properties

enum class RemoteProtocol { SFTP, FTP, FTPS }

data class RemotePreset(
    val id: String,
    val name: String,
    val protocol: RemoteProtocol,
    val host: String,
    val port: Int,
    val username: String,
    val password: String,
    val privateKeyPem: String = "",
    val initialPath: String = "/",
    val isWindowsHost: Boolean = false
)

data class RemoteFavorite(
    val id: String,
    val presetId: String,
    val label: String,
    val remotePath: String
)

data class RemoteFileEntry(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val permissions: String
)

class RemoteTransferEngine(private val context: Context) {
    private val presetsFile = File(context.filesDir, "remote_presets.json")
    private val favoritesFile = File(context.filesDir, "remote_favorites.json")
    val downloadDir = File(context.filesDir, "remote_downloads").apply { mkdirs() }

    private var sftpSession: Session? = null
    private var sftpChannel: ChannelSftp? = null
    private var ftpClient: FTPClient? = null
    private var activePreset: RemotePreset? = null

    fun loadPresets(): List<RemotePreset> {
        if (!presetsFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(presetsFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                RemotePreset(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    protocol = RemoteProtocol.valueOf(o.optString("protocol", "SFTP")),
                    host = o.getString("host"),
                    port = o.optInt("port", 22),
                    username = o.optString("username"),
                    password = o.optString("password"),
                    privateKeyPem = o.optString("privateKeyPem"),
                    initialPath = o.optString("initialPath", "/"),
                    isWindowsHost = o.optBoolean("isWindowsHost", false)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun savePresets(list: List<RemotePreset>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("protocol", p.protocol.name)
                put("host", p.host)
                put("port", p.port)
                put("username", p.username)
                put("password", p.password)
                put("privateKeyPem", p.privateKeyPem)
                put("initialPath", p.initialPath)
                put("isWindowsHost", p.isWindowsHost)
            })
        }
        presetsFile.writeText(arr.toString(2))
    }

    fun loadFavorites(): List<RemoteFavorite> {
        if (!favoritesFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(favoritesFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                RemoteFavorite(
                    id = o.getString("id"),
                    presetId = o.getString("presetId"),
                    label = o.getString("label"),
                    remotePath = o.getString("remotePath")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveFavorites(list: List<RemoteFavorite>) {
        val arr = JSONArray()
        list.forEach { f ->
            arr.put(JSONObject().apply {
                put("id", f.id)
                put("presetId", f.presetId)
                put("label", f.label)
                put("remotePath", f.remotePath)
            })
        }
        favoritesFile.writeText(arr.toString(2))
    }

    suspend fun connect(preset: RemotePreset): Result<String> = withContext(Dispatchers.IO) {
        try {
            disconnect()
            activePreset = preset
            when (preset.protocol) {
                RemoteProtocol.SFTP -> {
                    val jsch = JSch()
                    if (preset.privateKeyPem.isNotBlank()) {
                        jsch.addIdentity("klyvo_key", preset.privateKeyPem.toByteArray(), null, null)
                    }
                    val session = jsch.getSession(preset.username, preset.host, preset.port)
                    if (preset.password.isNotBlank()) {
                        session.setPassword(preset.password)
                    }
                    val cfg = Properties().apply { put("StrictHostKeyChecking", "no") }
                    session.setConfig(cfg)
                    session.connect(12_000)
                    val ch = session.openChannel("sftp") as ChannelSftp
                    ch.connect(12_000)
                    sftpSession = session
                    sftpChannel = ch
                    val startDir = preset.initialPath.ifBlank { ch.pwd() }
                    Result.success(startDir)
                }
                RemoteProtocol.FTP, RemoteProtocol.FTPS -> {
                    val client = if (preset.protocol == RemoteProtocol.FTPS) FTPSClient(false) else FTPClient()
                    client.connectTimeout = 12_000
                    client.connect(preset.host, preset.port)
                    if (!client.login(preset.username, preset.password)) {
                        client.disconnect()
                        error("FTP login failed: ${client.replyString}")
                    }
                    client.enterLocalPassiveMode()
                    client.setFileType(FTP.BINARY_FILE_TYPE)
                    ftpClient = client
                    val startDir = preset.initialPath.ifBlank { client.printWorkingDirectory() ?: "/" }
                    Result.success(startDir)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        try { sftpChannel?.disconnect() } catch (_: Exception) {}
        try { sftpSession?.disconnect() } catch (_: Exception) {}
        try { if (ftpClient?.isConnected == true) ftpClient?.disconnect() } catch (_: Exception) {}
        sftpChannel = null
        sftpSession = null
        ftpClient = null
    }

    suspend fun list(path: String): Result<List<RemoteFileEntry>> = withContext(Dispatchers.IO) {
        try {
            val ch = sftpChannel
            if (ch != null && ch.isConnected) {
                val entries = ch.ls(path)
                val cleanBase = path.trimEnd('/')
                val list = mutableListOf<RemoteFileEntry>()
                for (item in entries) {
                    val lsEntry = item as? ChannelSftp.LsEntry ?: continue
                    val name = lsEntry.filename
                    if (name == "." || name == "..") continue
                    val attrs = lsEntry.attrs
                    val full = if (cleanBase.isEmpty()) "/$name" else "$cleanBase/$name"
                    list.add(
                        RemoteFileEntry(
                            name = name,
                            fullPath = full,
                            isDirectory = attrs.isDir,
                            sizeBytes = attrs.size,
                            permissions = attrs.permissionsString
                        )
                    )
                }
                return@withContext Result.success(
                    list.sortedWith(compareByDescending<RemoteFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
                )
            }

            val ftp = ftpClient
            if (ftp != null && ftp.isConnected) {
                ftp.changeWorkingDirectory(path)
                val files = ftp.listFiles(path)
                val cleanBase = path.trimEnd('/')
                val list = files.filter { it.name != "." && it.name != ".." }
                    .map { f ->
                        val full = if (cleanBase.isEmpty()) "/${f.name}" else "$cleanBase/${f.name}"
                        RemoteFileEntry(
                            name = f.name,
                            fullPath = full,
                            isDirectory = f.isDirectory,
                            sizeBytes = f.size,
                            permissions = if (f.isDirectory) "drwxr-xr-x" else "-rw-r--r--"
                        )
                    }
                    .sortedWith(compareByDescending<RemoteFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
                return@withContext Result.success(list)
            }

            error("Not connected")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Probes Windows OpenSSH SFTP drive letters (e.g. /C:/, /D:/, /E:/...) and returns available drives.
     */
    suspend fun detectWindowsDrives(): List<String> = withContext(Dispatchers.IO) {
        val ch = sftpChannel ?: return@withContext emptyList()
        val found = mutableListOf<String>()
        for (letter in 'C'..'Z') {
            val candidate = "/$letter:/"
            try {
                ch.lstat(candidate)
                found.add(candidate)
            } catch (_: Exception) {
            }
        }
        found
    }

    suspend fun downloadFile(remotePath: String, fileName: String): Result<File> =
        withContext(Dispatchers.IO) {
            try {
                val dest = File(downloadDir, fileName)
                val ch = sftpChannel
                if (ch != null && ch.isConnected) {
                    dest.outputStream().use { out -> ch.get(remotePath, out) }
                    return@withContext Result.success(dest)
                }
                val ftp = ftpClient
                if (ftp != null && ftp.isConnected) {
                    dest.outputStream().use { out ->
                        if (!ftp.retrieveFile(remotePath, out)) error("FTP download failed")
                    }
                    return@withContext Result.success(dest)
                }
                error("Not connected")
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun uploadFile(localFile: File, remoteDir: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val remotePath = "${remoteDir.trimEnd('/')}/${localFile.name}"
                val ch = sftpChannel
                if (ch != null && ch.isConnected) {
                    localFile.inputStream().use { inp -> ch.put(inp, remotePath) }
                    return@withContext Result.success(Unit)
                }
                val ftp = ftpClient
                if (ftp != null && ftp.isConnected) {
                    localFile.inputStream().use { inp ->
                        if (!ftp.storeFile(remotePath, inp)) error("FTP upload failed")
                    }
                    return@withContext Result.success(Unit)
                }
                error("Not connected")
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun mkdir(remoteDir: String, name: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val target = "${remoteDir.trimEnd('/')}/$name"
            sftpChannel?.let {
                it.mkdir(target)
                return@withContext Result.success(Unit)
            }
            ftpClient?.let {
                if (!it.makeDirectory(target)) error("FTP mkdir failed")
                return@withContext Result.success(Unit)
            }
            error("Not connected")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteRemote(remotePath: String, isDir: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            sftpChannel?.let {
                if (isDir) it.rmdir(remotePath) else it.rm(remotePath)
                return@withContext Result.success(Unit)
            }
            ftpClient?.let {
                val ok = if (isDir) it.removeDirectory(remotePath) else it.deleteFile(remotePath)
                if (!ok) error("FTP delete failed")
                return@withContext Result.success(Unit)
            }
            error("Not connected")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
