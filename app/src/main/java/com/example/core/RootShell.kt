package com.example.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

data class RootStatus(
    val isRooted: Boolean = false,
    val suBinaryPath: String? = null,
    val rootSolution: String = "None",
    val selinuxMode: String = "Unknown",
    val lastCheckMs: Long = 0L
)

data class RootExecResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String
)

class RootShell {
    private val _status = MutableStateFlow(RootStatus())
    val status: StateFlow<RootStatus> = _status.asStateFlow()

    suspend fun refreshStatus(): RootStatus = withContext(Dispatchers.IO) {
        val candidatePaths = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/vendor/bin/su",
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su",
            "/data/adb/magisk/magisk"
        )
        val foundPath = candidatePaths.firstOrNull { File(it).exists() }
        val solution = when {
            File("/data/adb/ksu").exists() || foundPath?.contains("ksu") == true -> "KernelSU"
            File("/data/adb/ap").exists() || foundPath?.contains("/ap/") == true -> "APatch"
            File("/data/adb/magisk").exists() || File("/sbin/.magisk").exists() -> "Magisk"
            foundPath != null -> "su binary"
            else -> "None"
        }
        val selinux = runNonRoot("getenforce").stdout.trim().ifBlank { "Enforcing / Restricted" }
        var confirmedRoot = false
        if (foundPath != null) {
            val test = execSu("id")
            confirmedRoot = test.exitCode == 0 && test.stdout.contains("uid=0")
        }
        val st = RootStatus(
            isRooted = confirmedRoot,
            suBinaryPath = foundPath,
            rootSolution = if (confirmedRoot) solution else if (foundPath != null) "$solution (Denied)" else "Unrooted",
            selinuxMode = selinux,
            lastCheckMs = System.currentTimeMillis()
        )
        _status.value = st
        st
    }

    suspend fun execSu(command: String): RootExecResult = withContext(Dispatchers.IO) {
        try {
            val proc = ProcessBuilder("su", "-c", command).start()
            val stdout = proc.inputStream.bufferedReader().readText()
            val stderr = proc.errorStream.bufferedReader().readText()
            val code = proc.waitFor()
            RootExecResult(code, stdout, stderr)
        } catch (e: Exception) {
            RootExecResult(-1, "", e.message ?: "su execution failed")
        }
    }

    suspend fun runNonRoot(command: String): RootExecResult = withContext(Dispatchers.IO) {
        try {
            val proc = ProcessBuilder("sh", "-c", command).start()
            val stdout = proc.inputStream.bufferedReader().readText()
            val stderr = proc.errorStream.bufferedReader().readText()
            val code = proc.waitFor()
            RootExecResult(code, stdout, stderr)
        } catch (e: Exception) {
            RootExecResult(-1, "", e.message ?: "sh failed")
        }
    }

    suspend fun installSingleApkWithRoot(apkFile: File): RootExecResult =
        execSu("pm install -r -d \"${apkFile.absolutePath}\"")

    suspend fun installSplitApksWithRoot(apkFiles: List<File>): RootExecResult = withContext(Dispatchers.IO) {
        if (apkFiles.isEmpty()) return@withContext RootExecResult(-1, "", "No APK files")
        if (apkFiles.size == 1) return@withContext installSingleApkWithRoot(apkFiles.first())
        val totalSize = apkFiles.sumOf { it.length() }
        val createRes = execSu("pm install-create -S $totalSize")
        val match = Regex("\\[(\\d+)]").find(createRes.stdout)
            ?: return@withContext createRes
        val sessionId = match.groupValues[1]
        for ((index, apk) in apkFiles.withIndex()) {
            val writeRes = execSu("pm install-write -S ${apk.length()} $sessionId $index \"${apk.absolutePath}\"")
            if (writeRes.exitCode != 0) {
                execSu("pm install-abandon $sessionId")
                return@withContext writeRes
            }
        }
        execSu("pm install-commit $sessionId")
    }
}
