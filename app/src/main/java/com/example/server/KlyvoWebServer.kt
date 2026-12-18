package com.example.server

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.Inet4Address
import java.net.NetworkInterface

data class WebServerConfig(
    val bindHost: String = "0.0.0.0",
    val port: Int = 8080,
    val sharedRootPath: String = "",
    val allowFileBrowse: Boolean = true,
    val allowFileUpload: Boolean = true,
    val allowPackageUpload: Boolean = true,
    val allowTextTransfer: Boolean = true,
    val allowAppManagement: Boolean = true,
    val accessPin: String = ""
)

data class WebServerState(
    val isRunning: Boolean = false,
    val activeUrl: String = "",
    val config: WebServerConfig = WebServerConfig(),
    val receivedTexts: List<String> = emptyList(),
    val uploadedPackagePaths: List<String> = emptyList(),
    val requestLogs: List<String> = emptyList(),
    val lastError: String? = null
)

class KlyvoWebServerController(private val context: Context) {
    private var server: InternalNanoServer? = null

    private val defaultRoot = File(context.filesDir, "web_shared").apply { mkdirs() }
    private val pkgInboxDir = File(context.filesDir, "web_pkg_inbox").apply { mkdirs() }

    private val _state = MutableStateFlow(
        WebServerState(config = WebServerConfig(sharedRootPath = defaultRoot.absolutePath))
    )
    val state: StateFlow<WebServerState> = _state.asStateFlow()

    fun getAvailableBindHosts(): List<String> {
        val hosts = linkedSetOf("0.0.0.0", "127.0.0.1")
        try {
            NetworkInterface.getNetworkInterfaces()?.toList()?.forEach { ni ->
                ni.inetAddresses?.toList()?.forEach { addr ->
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        addr.hostAddress?.let { hosts.add(it) }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return hosts.toList()
    }

    fun updateConfig(config: WebServerConfig) {
        _state.value = _state.value.copy(config = config)
    }

    fun pushDeviceText(text: String) {
        if (text.isBlank()) return
        _state.value = _state.value.copy(
            receivedTexts = (listOf("[Device] $text") + _state.value.receivedTexts).take(50)
        )
    }

    fun start(config: WebServerConfig): Result<String> {
        return try {
            stop()
            val effectiveRoot = config.sharedRootPath.ifBlank { defaultRoot.absolutePath }
            val cfg = config.copy(sharedRootPath = effectiveRoot)
            val srv = InternalNanoServer(cfg)
            srv.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            server = srv
            val displayHost = if (cfg.bindHost == "0.0.0.0") {
                getAvailableBindHosts().firstOrNull { it != "0.0.0.0" && it != "127.0.0.1" } ?: "127.0.0.1"
            } else {
                cfg.bindHost
            }
            val url = "http://$displayHost:${cfg.port}"
            _state.value = _state.value.copy(
                isRunning = true,
                activeUrl = url,
                config = cfg,
                lastError = null,
                requestLogs = (listOf("Started on ${cfg.bindHost}:${cfg.port}") + _state.value.requestLogs).take(60)
            )
            Result.success(url)
        } catch (e: Exception) {
            _state.value = _state.value.copy(isRunning = false, lastError = e.message)
            Result.failure(e)
        }
    }

    fun stop() {
        try {
            server?.stop()
        } catch (_: Exception) {
        }
        server = null
        _state.value = _state.value.copy(isRunning = false, activeUrl = "")
    }

    private fun logReq(msg: String) {
        _state.value = _state.value.copy(
            requestLogs = (listOf(msg) + _state.value.requestLogs).take(60)
        )
    }

    private inner class InternalNanoServer(
        private val cfg: WebServerConfig
    ) : NanoHTTPD(cfg.bindHost, cfg.port) {

        override fun serve(session: IHTTPSession): Response {
            val uri = session.uri ?: "/"
            val method = session.method
            logReq("${method.name} $uri")

            if (cfg.accessPin.isNotBlank() && uri.startsWith("/api/")) {
                val supplied = session.headers["x-klyvo-pin"] ?: session.parms["pin"]
                if (supplied != cfg.accessPin) {
                    return newFixedLengthResponse(Response.Status.UNAUTHORIZED, "application/json", """{"error":"Invalid PIN"}""")
                }
            }

            return when {
                uri == "/" || uri == "/index.html" -> {
                    newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", buildDashboardHtml())
                }
                uri == "/api/status" -> {
                    val obj = JSONObject().apply {
                        put("running", true)
                        put("bindHost", cfg.bindHost)
                        put("port", cfg.port)
                        put("allowFileBrowse", cfg.allowFileBrowse)
                        put("allowFileUpload", cfg.allowFileUpload)
                        put("allowPackageUpload", cfg.allowPackageUpload)
                        put("allowTextTransfer", cfg.allowTextTransfer)
                        put("allowAppManagement", cfg.allowAppManagement)
                    }
                    newFixedLengthResponse(Response.Status.OK, "application/json", obj.toString())
                }
                uri == "/api/text" -> handleTextEndpoint(session)
                uri == "/api/files" -> handleFilesList(session)
                uri == "/api/files/download" -> handleFileDownload(session)
                uri == "/api/files/upload" && method == Method.POST -> handleUpload(session, isPackage = false)
                uri == "/api/packages/upload" && method == Method.POST -> handleUpload(session, isPackage = true)
                uri == "/api/apps" -> handleAppsList()
                uri == "/api/apps/download" -> handleAppApkDownload(session)
                else -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not Found")
            }
        }

        private fun handleTextEndpoint(session: IHTTPSession): Response {
            if (!cfg.allowTextTransfer) {
                return newFixedLengthResponse(Response.Status.FORBIDDEN, "application/json", """{"error":"Text transfer disabled"}""")
            }
            if (session.method == Method.POST) {
                val files = mutableMapOf<String, String>()
                try {
                    session.parseBody(files)
                } catch (_: Exception) {
                }
                val text = session.parms["text"] ?: files["postData"]?.let {
                    try { JSONObject(it).optString("text", it) } catch (_: Exception) { it }
                } ?: ""
                if (text.isNotBlank()) {
                    _state.value = _state.value.copy(
                        receivedTexts = (listOf("[Web] $text") + _state.value.receivedTexts).take(50)
                    )
                }
            }
            val arr = JSONArray(_state.value.receivedTexts)
            return newFixedLengthResponse(Response.Status.OK, "application/json", JSONObject().put("messages", arr).toString())
        }

        private fun handleFilesList(session: IHTTPSession): Response {
            if (!cfg.allowFileBrowse) {
                return newFixedLengthResponse(Response.Status.FORBIDDEN, "application/json", """{"error":"File browse disabled"}""")
            }
            val reqPath = session.parms["path"]?.takeIf { it.isNotBlank() } ?: cfg.sharedRootPath
            val root = File(cfg.sharedRootPath).canonicalFile
            val target = File(reqPath).canonicalFile
            if (!target.path.startsWith(root.path)) {
                return newFixedLengthResponse(Response.Status.FORBIDDEN, "application/json", """{"error":"Outside configured scope"}""")
            }
            val arr = JSONArray()
            target.listFiles()?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name })?.forEach { f ->
                arr.put(JSONObject().apply {
                    put("name", f.name)
                    put("path", f.absolutePath)
                    put("isDir", f.isDirectory)
                    put("size", if (f.isDirectory) 0L else f.length())
                })
            }
            return newFixedLengthResponse(
                Response.Status.OK,
                "application/json",
                JSONObject().put("path", target.absolutePath).put("items", arr).toString()
            )
        }

        private fun handleFileDownload(session: IHTTPSession): Response {
            if (!cfg.allowFileBrowse) return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "Disabled")
            val reqPath = session.parms["path"] ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, "text/plain", "Missing path")
            val f = File(reqPath).canonicalFile
            val root = File(cfg.sharedRootPath).canonicalFile
            if (!f.path.startsWith(root.path) || !f.exists() || f.isDirectory) {
                return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "File unavailable")
            }
            val resp = newChunkedResponse(Response.Status.OK, "application/octet-stream", FileInputStream(f))
            resp.addHeader("Content-Disposition", "attachment; filename=\"${f.name}\"")
            return resp
        }

        private fun handleUpload(session: IHTTPSession, isPackage: Boolean): Response {
            if ((isPackage && !cfg.allowPackageUpload) || (!isPackage && !cfg.allowFileUpload)) {
                return newFixedLengthResponse(Response.Status.FORBIDDEN, "application/json", """{"error":"Upload disabled"}""")
            }
            val files = mutableMapOf<String, String>()
            try {
                session.parseBody(files)
            } catch (e: Exception) {
                return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "application/json", """{"error":"${e.message}"}""")
            }
            val tempPath = files["file"] ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, "application/json", """{"error":"No file field"}""")
            val originalName = session.parms["file"]?.ifBlank { "upload.bin" } ?: "upload.bin"
            val destDir = if (isPackage) pkgInboxDir else File(cfg.sharedRootPath)
            destDir.mkdirs()
            val destFile = File(destDir, File(originalName).name)
            File(tempPath).copyTo(destFile, overwrite = true)
            if (isPackage) {
                _state.value = _state.value.copy(
                    uploadedPackagePaths = (listOf(destFile.absolutePath) + _state.value.uploadedPackagePaths).take(20)
                )
            }
            return newFixedLengthResponse(
                Response.Status.OK,
                "application/json",
                JSONObject().put("saved", destFile.absolutePath).put("name", destFile.name).toString()
            )
        }

        private fun handleAppsList(): Response {
            if (!cfg.allowAppManagement) {
                return newFixedLengthResponse(Response.Status.FORBIDDEN, "application/json", """{"error":"App management disabled"}""")
            }
            val pm = context.packageManager
            val arr = JSONArray()
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(0).forEach { pi ->
                val ai = pi.applicationInfo ?: return@forEach
                val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (!isSys) {
                    arr.put(JSONObject().apply {
                        put("packageName", pi.packageName)
                        put("appName", ai.loadLabel(pm).toString())
                        put("versionName", pi.versionName ?: "")
                    })
                }
            }
            return newFixedLengthResponse(Response.Status.OK, "application/json", JSONObject().put("apps", arr).toString())
        }

        private fun handleAppApkDownload(session: IHTTPSession): Response {
            if (!cfg.allowAppManagement) return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain", "Disabled")
            val pkg = session.parms["pkg"] ?: return newFixedLengthResponse(Response.Status.BAD_REQUEST, "text/plain", "Missing pkg")
            return try {
                val ai = context.packageManager.getApplicationInfo(pkg, 0)
                val f = File(ai.publicSourceDir)
                val resp = newChunkedResponse(Response.Status.OK, "application/vnd.android.package-archive", FileInputStream(f))
                resp.addHeader("Content-Disposition", "attachment; filename=\"${pkg}.apk\"")
                resp
            } catch (e: Exception) {
                newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", e.message ?: "Not found")
            }
        }

        private fun buildDashboardHtml(): String = """
            <!doctype html>
            <html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Klyvopkg Remote Console</title>
            <style>
            body{font-family:system-ui,-apple-system,sans-serif;background:#f6f9fe;color:#181c22;margin:0;padding:20px;max-width:920px;margin:auto}
            .card{background:#fff;border-radius:20px;padding:18px;margin-bottom:16px;box-shadow:0 2px 10px rgba(11,87,208,.08)}
            h1{color:#0b57d0;margin-top:0} h2{font-size:17px;margin-top:0}
            button{background:#0b57d0;color:#fff;border:none;border-radius:999px;padding:9px 16px;cursor:pointer;font-weight:600}
            input,textarea{width:100%;padding:10px;border-radius:12px;border:1px solid #c3c6cf;box-sizing:border-box;margin:6px 0}
            .row{display:flex;gap:8px;align-items:center;justify-content:space-between;padding:6px 0;border-bottom:1px solid #edf2fa}
            </style></head><body>
            <h1>Klyvopkg Web Console</h1>
            <div class="card"><h2>Remote Package Push (APK / APKS / XAPK / APKM / AAB)</h2>
            <input type="file" id="pkgFile"><button onclick="uploadPkg()">Send Package to Klyvopkg</button>
            <div id="pkgStatus"></div></div>
            <div class="card"><h2>Text & Clipboard Transfer</h2>
            <textarea id="txt" rows="2" placeholder="Send text to device..."></textarea>
            <button onclick="sendText()">Send Text</button> <button onclick="loadTexts()">Refresh</button>
            <pre id="txtLog"></pre></div>
            <div class="card"><h2>Shared Files</h2>
            <input type="file" id="rawFile"><button onclick="uploadFile()">Upload File</button>
            <div id="fileList"></div></div>
            <div class="card"><h2>Installed Apps</h2><button onclick="loadApps()">Load Apps</button><div id="appList"></div></div>
            <script>
            const pin = () => new URLSearchParams(location.search).get('pin') || '';
            const hdr = () => pin() ? {'x-klyvo-pin': pin()} : {};
            async function uploadPkg(){
              const fd = new FormData(); fd.append('file', document.getElementById('pkgFile').files[0]);
              const r = await fetch('/api/packages/upload', {method:'POST', body:fd, headers:hdr()});
              document.getElementById('pkgStatus').textContent = await r.text();
            }
            async function uploadFile(){
              const fd = new FormData(); fd.append('file', document.getElementById('rawFile').files[0]);
              await fetch('/api/files/upload', {method:'POST', body:fd, headers:hdr()}); loadFiles();
            }
            async function sendText(){
              const t = document.getElementById('txt').value;
              await fetch('/api/text?text='+encodeURIComponent(t), {method:'POST', headers:hdr()});
              document.getElementById('txt').value=''; loadTexts();
            }
            async function loadTexts(){
              const r = await (await fetch('/api/text', {headers:hdr()})).json();
              document.getElementById('txtLog').textContent = (r.messages||[]).join('\n');
            }
            async function loadFiles(){
              const r = await (await fetch('/api/files', {headers:hdr()})).json();
              document.getElementById('fileList').innerHTML = (r.items||[]).map(i =>
                '<div class="row"><span>'+i.name+' ('+i.size+' B)</span>'+(i.isDir?'':'<a href="/api/files/download?path='+encodeURIComponent(i.path)+'&pin='+encodeURIComponent(pin())+'">Download</a>')+'</div>').join('');
            }
            async function loadApps(){
              const r = await (await fetch('/api/apps', {headers:hdr()})).json();
              document.getElementById('appList').innerHTML = (r.apps||[]).map(a =>
                '<div class="row"><span><b>'+a.appName+'</b> ('+a.packageName+')</span><a href="/api/apps/download?pkg='+encodeURIComponent(a.packageName)+'&pin='+encodeURIComponent(pin())+'">APK</a></div>').join('');
            }
            loadTexts(); loadFiles();
            </script></body></html>
        """.trimIndent()
    }
}
