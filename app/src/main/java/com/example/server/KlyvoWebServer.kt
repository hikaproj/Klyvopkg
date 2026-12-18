package com.example.server

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import com.example.container.ContainerEngine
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

class KlyvoWebServerController(
    private val context: Context,
    private val containerEngine: ContainerEngine
) {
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
            receivedTexts = (listOf("[Device] $text") + _state.value.receivedTexts).take(60)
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
                requestLogs = (listOf("Started on ${cfg.bindHost}:${cfg.port}") + _state.value.requestLogs).take(80)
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
            requestLogs = (listOf(msg) + _state.value.requestLogs).take(80)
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
                uri == "/api/status" -> handleStatus()
                uri == "/api/text" -> handleTextEndpoint(session)
                uri == "/api/files" -> handleFilesList(session)
                uri == "/api/files/download" -> handleFileDownload(session)
                uri == "/api/files/upload" && method == Method.POST -> handleUpload(session, isPackage = false)
                uri == "/api/packages/upload" && method == Method.POST -> handleUpload(session, isPackage = true)
                uri == "/api/packages/inbox" -> handleInboxList()
                uri == "/api/containers" -> handleContainersList()
                uri == "/api/apps" -> handleAppsList()
                uri == "/api/apps/download" -> handleAppApkDownload(session)
                else -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not Found")
            }
        }

        private fun handleStatus(): Response {
            val obj = JSONObject().apply {
                put("running", true)
                put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
                put("androidVersion", Build.VERSION.RELEASE)
                put("sdkInt", Build.VERSION.SDK_INT)
                put("bindHost", cfg.bindHost)
                put("port", cfg.port)
                put("sharedRoot", cfg.sharedRootPath)
                put("pinRequired", cfg.accessPin.isNotBlank())
                put("allowFileBrowse", cfg.allowFileBrowse)
                put("allowFileUpload", cfg.allowFileUpload)
                put("allowPackageUpload", cfg.allowPackageUpload)
                put("allowTextTransfer", cfg.allowTextTransfer)
                put("allowAppManagement", cfg.allowAppManagement)
                put("inboxCount", _state.value.uploadedPackagePaths.size)
                put("containerCount", containerEngine.containers.value.size)
            }
            return newFixedLengthResponse(Response.Status.OK, "application/json", obj.toString())
        }

        private fun handleInboxList(): Response {
            val arr = JSONArray()
            _state.value.uploadedPackagePaths.forEach { p ->
                val f = File(p)
                if (f.exists()) {
                    arr.put(JSONObject().apply {
                        put("name", f.name)
                        put("size", f.length())
                        put("path", f.absolutePath)
                    })
                }
            }
            return newFixedLengthResponse(Response.Status.OK, "application/json", JSONObject().put("items", arr).toString())
        }

        private fun handleContainersList(): Response {
            val arr = JSONArray()
            containerEngine.containers.value.forEach { c ->
                val appsArr = JSONArray()
                c.apps.forEach { a ->
                    appsArr.put(JSONObject().apply {
                        put("packageName", a.packageName)
                        put("appLabel", a.appLabel)
                        put("versionName", a.versionName)
                        put("versionCode", a.versionCode)
                        put("format", a.formatName)
                        put("isFrozen", a.isFrozen)
                        put("packageSize", a.packageSizeBytes)
                        put("dataSize", a.dataSizeBytes)
                    })
                }
                arr.put(JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("isolatedTag", c.isolatedTag)
                    put("apps", appsArr)
                })
            }
            return newFixedLengthResponse(Response.Status.OK, "application/json", JSONObject().put("containers", arr).toString())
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
                        receivedTexts = (listOf("[Web] $text") + _state.value.receivedTexts).take(60)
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
            target.listFiles()?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })?.forEach { f ->
                arr.put(JSONObject().apply {
                    put("name", f.name)
                    put("path", f.absolutePath)
                    put("isDir", f.isDirectory)
                    put("size", if (f.isDirectory) 0L else f.length())
                    put("modifiedMs", f.lastModified())
                })
            }
            val parent = if (target.path == root.path) null else target.parentFile?.absolutePath
            return newFixedLengthResponse(
                Response.Status.OK,
                "application/json",
                JSONObject()
                    .put("root", root.absolutePath)
                    .put("path", target.absolutePath)
                    .put("parent", parent ?: JSONObject.NULL)
                    .put("items", arr)
                    .toString()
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
            val targetDirParam = session.parms["dir"]?.takeIf { it.isNotBlank() }
            val root = File(cfg.sharedRootPath).canonicalFile
            val destDir = if (isPackage) {
                pkgInboxDir
            } else if (targetDirParam != null && File(targetDirParam).canonicalFile.path.startsWith(root.path)) {
                File(targetDirParam).canonicalFile
            } else {
                root
            }
            destDir.mkdirs()
            val destFile = File(destDir, File(originalName).name)
            File(tempPath).copyTo(destFile, overwrite = true)
            if (isPackage) {
                _state.value = _state.value.copy(
                    uploadedPackagePaths = (listOf(destFile.absolutePath) + _state.value.uploadedPackagePaths).take(30)
                )
            }
            return newFixedLengthResponse(
                Response.Status.OK,
                "application/json",
                JSONObject().put("saved", destFile.absolutePath).put("name", destFile.name).put("size", destFile.length()).toString()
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
                        put("versionCode", if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong())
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

        private fun buildDashboardHtml(): String = WEBUI_HTML
    }

    companion object {
        // Editorial Swiss Console WebUI — Zero glassmorphism, zero backdrop blur, zero gradients, 20 languages + RTL
        private val WEBUI_HTML = """
<!doctype html>
<html lang="ja" data-theme="light">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<title>Klyvopkg Console</title>
<style>
:root{
  --bg:#f6f4ee;
  --surface:#ffffff;
  --recessed:#eae6dc;
  --ink:#111214;
  --muted:#5a5d65;
  --rule:#ddd9ce;
  --rule-strong:#2b2e35;
  --accent:#0047ab;
  --accent-ink:#ffffff;
  --accent-wash:#dce7fa;
  --signal:#d94e28;
  --ok:#198754;
  --radius:10px;
  --mono:ui-monospace,"SFMono-Regular",Menlo,Consolas,monospace;
  --sans:system-ui,-apple-system,"Segoe UI",Roboto,"Noto Sans JP","Noto Sans SC","Noto Sans KR",sans-serif;
}
[data-theme="dark"]{
  --bg:#0d0e10;
  --surface:#15171a;
  --recessed:#1e2126;
  --ink:#f2efe9;
  --muted:#9ea2ac;
  --rule:#2b2e35;
  --rule-strong:#6d727d;
  --accent:#7fa8ff;
  --accent-ink:#051c42;
  --accent-wash:#172b4f;
  --signal:#f0714a;
  --ok:#2da46e;
}
*{box-sizing:border-box}
html,body{margin:0;padding:0;background:var(--bg);color:var(--ink);font-family:var(--sans);-webkit-font-smoothing:antialiased}
body{min-height:100vh;padding-bottom:72px}
.shell{max-width:1080px;margin:0 auto;padding:24px 20px}
.masthead{
  display:flex;flex-wrap:wrap;justify-content:space-between;align-items:flex-end;gap:16px;
  padding-bottom:18px;border-bottom:2px solid var(--ink);margin-bottom:18px;
}
.eyebrow{
  font-family:var(--mono);font-size:11px;font-weight:700;letter-spacing:.12em;
  color:var(--signal);text-transform:uppercase;margin-bottom:6px;
}
.masthead h1{
  margin:0;font-size:clamp(26px,4vw,36px);line-height:1.08;letter-spacing:-.03em;font-weight:800;
}
.masthead-sub{margin:6px 0 0;font-size:13px;color:var(--muted);font-family:var(--mono)}
.controls{display:flex;flex-wrap:wrap;gap:8px;align-items:center}
.chip{
  display:inline-flex;align-items:center;gap:7px;padding:7px 12px;border-radius:6px;
  border:1px solid var(--rule-strong);background:var(--surface);color:var(--ink);
  font-size:12px;font-weight:600;font-family:var(--mono);cursor:pointer;
}
select.chip{padding-right:10px}
.dot{width:8px;height:8px;border-radius:2px;background:var(--ok);display:inline-block}
.pin-strip{
  display:flex;gap:10px;align-items:center;padding:12px 14px;background:var(--recessed);
  border:1px solid var(--rule);border-radius:var(--radius);margin-bottom:16px;
}
.tabs{
  display:flex;gap:4px;overflow-x:auto;border-bottom:1px solid var(--rule);
  padding-bottom:8px;margin-bottom:20px;scrollbar-width:none;
}
.tabs::-webkit-scrollbar{display:none}
.tab{
  border:1px solid transparent;background:transparent;color:var(--muted);
  padding:8px 14px;border-radius:6px;font-size:13px;font-weight:700;cursor:pointer;white-space:nowrap;
}
.tab:hover{color:var(--ink);background:var(--recessed)}
.tab.active{background:var(--ink);color:var(--bg)}
.ticker{
  display:grid;grid-template-columns:repeat(4,1fr);border:1px solid var(--rule);
  border-radius:var(--radius);background:var(--surface);margin-bottom:20px;overflow:hidden;
}
@media(max-width:720px){.ticker{grid-template-columns:repeat(2,1fr)}}
.tick-cell{padding:14px 16px;border-inline-end:1px solid var(--rule);border-bottom:1px solid var(--rule)}
.tick-cell:last-child{border-inline-end:none}
.tick-k{font-family:var(--mono);font-size:11px;text-transform:uppercase;color:var(--muted);margin-bottom:6px}
.tick-v{font-size:19px;font-weight:800;letter-spacing:-.02em;font-family:var(--mono);word-break:break-word}
.band{
  background:var(--recessed);border-radius:var(--radius);padding:18px;margin-bottom:18px;
}
.panel{
  background:var(--surface);border:1px solid var(--rule);border-radius:var(--radius);
  padding:18px;margin-bottom:16px;
}
.panel-head{
  display:flex;justify-content:space-between;align-items:center;gap:10px;
  padding-bottom:10px;border-bottom:1px solid var(--rule);margin-bottom:14px;
}
.panel-title{margin:0;font-size:15px;font-weight:800;letter-spacing:-.01em}
.idx-tag{font-family:var(--mono);font-size:11px;color:var(--muted)}
.dropzone{
  display:block;border:1.5px dashed var(--rule-strong);border-radius:8px;
  padding:28px 18px;text-align:center;background:var(--surface);cursor:pointer;
}
.dropzone.dragover{border-color:var(--accent);background:var(--accent-wash)}
.dropzone input{display:none}
.prog{height:6px;background:var(--rule);border-radius:3px;overflow:hidden;margin-top:12px;display:none}
.prog-fill{height:100%;width:0%;background:var(--accent);transition:width .12s linear}
.btn{
  border:1px solid var(--accent);background:var(--accent);color:var(--accent-ink);
  border-radius:6px;padding:8px 15px;font-size:13px;font-weight:700;cursor:pointer;
  display:inline-flex;align-items:center;gap:6px;text-decoration:none;
}
.btn.outline{background:var(--surface);color:var(--ink);border-color:var(--rule-strong)}
.input{
  width:100%;background:var(--surface);color:var(--ink);border:1px solid var(--rule-strong);
  border-radius:6px;padding:10px 12px;font-size:14px;font-family:inherit;outline:none;
}
.input:focus{border-color:var(--accent)}
.ledger-row{
  display:flex;align-items:center;justify-content:space-between;gap:12px;
  padding:11px 4px;border-bottom:1px solid var(--rule);
}
.ledger-row:last-child{border-bottom:none}
.ledger-main{min-width:0;flex:1}
.ledger-title{font-weight:700;font-size:14px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.ledger-sub{font-size:12px;color:var(--muted);margin-top:2px;font-family:var(--mono);word-break:break-all}
.tag{
  font-family:var(--mono);font-size:11px;font-weight:700;padding:3px 8px;
  border:1px solid var(--rule);border-radius:4px;background:var(--recessed);color:var(--ink);
}
.crumbs{display:flex;flex-wrap:wrap;gap:6px;margin-bottom:12px;font-family:var(--mono);font-size:12px}
.crumb{
  padding:4px 8px;border:1px solid var(--rule);border-radius:4px;background:var(--surface);
  color:var(--ink);cursor:pointer;
}
.clip-list{display:flex;flex-direction:column;gap:8px;max-height:380px;overflow-y:auto;margin-top:14px}
.clip-item{
  padding:11px 12px;border:1px solid var(--rule);border-radius:8px;background:var(--surface);
  display:flex;justify-content:space-between;align-items:flex-start;gap:10px;
}
.clip-item.web{border-inline-start:4px solid var(--accent)}
.clip-item.dev{border-inline-start:4px solid var(--signal)}
.clip-actions{display:flex;gap:6px;flex-shrink:0}
.hidden{display:none!important}
.toast{
  position:fixed;bottom:20px;left:50%;transform:translateX(-50%);
  background:var(--ink);color:var(--bg);padding:9px 16px;border-radius:6px;
  font-family:var(--mono);font-size:12px;font-weight:700;z-index:99;
  opacity:0;pointer-events:none;transition:opacity .18s;
}
.toast.show{opacity:1}
</style>
</head>
<body>
<div class="shell">
  <header class="masthead">
    <div>
      <div class="eyebrow">KLYVOPKG // REMOTE WORKSTATION</div>
      <h1 data-i18n="consoleTitle">Klyvopkg Web Console</h1>
      <p class="masthead-sub" id="devInfo">Connecting...</p>
    </div>
    <div class="controls">
      <span class="chip"><span class="dot"></span><span id="liveBadge" data-i18n="live">LIVE</span></span>
      <select class="chip" id="langSelect" onchange="setLang(this.value)" aria-label="Language"></select>
      <button class="chip" onclick="toggleTheme()" id="themeBtn">Light</button>
    </div>
  </header>

  <div class="pin-strip hidden" id="pinBox">
    <input class="input" id="pinInput" type="password" placeholder="PIN" style="max-width:200px">
    <button class="btn" onclick="savePin()" data-i18n="unlock">Unlock</button>
  </div>

  <nav class="tabs">
    <button class="tab active" onclick="switchTab('overview',this)" data-i18n="tabOverview">Overview</button>
    <button class="tab" onclick="switchTab('packages',this)" data-i18n="tabPackages">Packages &amp; Containers</button>
    <button class="tab" onclick="switchTab('files',this)" data-i18n="tabFiles">Files</button>
    <button class="tab" onclick="switchTab('text',this)" data-i18n="tabText">Clipboard</button>
    <button class="tab" onclick="switchTab('apps',this)" data-i18n="tabApps">Apps</button>
  </nav>

  <section id="sec-overview">
    <div class="ticker">
      <div class="tick-cell"><div class="tick-k" data-i18n="statHost">Bind / Port</div><div class="tick-v" id="stHost">-</div></div>
      <div class="tick-cell"><div class="tick-k" data-i18n="statInbox">Inbox</div><div class="tick-v" id="stInbox">0</div></div>
      <div class="tick-cell"><div class="tick-k" data-i18n="statContainers">Containers</div><div class="tick-v" id="stCont">0</div></div>
      <div class="tick-cell"><div class="tick-k" data-i18n="statAndroid">Device / OS</div><div class="tick-v" id="stDev">-</div></div>
    </div>

    <div class="band">
      <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;margin-bottom:12px;flex-wrap:wrap">
        <strong data-i18n="quickPkg" style="font-size:15px">Package Intake</strong>
        <span class="tag">APK / APKS / XAPK / APKM / AAB</span>
      </div>
      <label class="dropzone" id="pkgDropQuick">
        <input type="file" id="pkgFileQuick" onchange="uploadPackage(this.files[0],'quickProg','quickBar','quickStat')">
        <div style="font-weight:700;font-size:15px" data-i18n="dropPkg">Drop package here or tap to browse</div>
        <div style="font-size:12px;color:var(--muted);margin-top:6px" data-i18n="dropPkgSub">Transfers directly to Klyvopkg Inbox on Android</div>
      </label>
      <div class="prog" id="quickProg"><div class="prog-fill" id="quickBar"></div></div>
      <div id="quickStat" class="ledger-sub" style="margin-top:8px"></div>
    </div>
  </section>

  <section id="sec-packages" class="hidden">
    <div class="panel">
      <div class="panel-head">
        <h2 class="panel-title" data-i18n="inboxTitle">Uploaded Packages Inbox</h2>
        <button class="btn outline" onclick="loadInbox()" data-i18n="refresh">Refresh</button>
      </div>
      <div id="inboxList"></div>
    </div>
    <div class="panel">
      <div class="panel-head">
        <h2 class="panel-title" data-i18n="containersTitle">Klyvo Containers</h2>
        <button class="btn outline" onclick="loadContainers()" data-i18n="refresh">Refresh</button>
      </div>
      <div id="containerList"></div>
    </div>
  </section>

  <section id="sec-files" class="hidden">
    <div class="panel">
      <div class="panel-head">
        <h2 class="panel-title" data-i18n="filesTitle">Shared Directory</h2>
        <div style="display:flex;gap:8px">
          <button class="btn outline" onclick="goUpDir()" data-i18n="up">Up</button>
          <button class="btn outline" onclick="loadFiles(curDir)" data-i18n="refresh">Refresh</button>
        </div>
      </div>
      <div class="crumbs" id="fileCrumbs"></div>
      <div style="display:flex;gap:8px;flex-wrap:wrap;margin-bottom:12px">
        <label class="btn" style="cursor:pointer">
          <span data-i18n="uploadHere">Upload File Here</span>
          <input type="file" id="rawFile" style="display:none" onchange="uploadRawFile(this.files[0])">
        </label>
      </div>
      <div class="prog" id="fileProg"><div class="prog-fill" id="fileBar"></div></div>
      <div id="fileList" style="margin-top:8px"></div>
    </div>
  </section>

  <section id="sec-text" class="hidden">
    <div class="panel">
      <div class="panel-head">
        <h2 class="panel-title" data-i18n="textTitle">Clipboard &amp; Text Bridge</h2>
        <button class="btn outline" onclick="loadTexts()" data-i18n="refresh">Refresh</button>
      </div>
      <textarea class="input" id="txtInput" rows="3" placeholder="URL / text (Ctrl+Enter)"></textarea>
      <div style="display:flex;justify-content:flex-end;margin-top:10px">
        <button class="btn" onclick="sendText()" data-i18n="send">Send to Device</button>
      </div>
      <div class="clip-list" id="txtLog"></div>
    </div>
  </section>

  <section id="sec-apps" class="hidden">
    <div class="panel">
      <div class="panel-head">
        <h2 class="panel-title" data-i18n="appsTitle">Installed Apps &amp; APK Pull</h2>
        <button class="btn outline" onclick="loadApps()" data-i18n="refresh">Refresh</button>
      </div>
      <input class="input" id="appSearch" placeholder="Filter app name or bundle ID..." oninput="renderApps()" style="margin-bottom:12px">
      <div id="appList"></div>
    </div>
  </section>
</div>
<div class="toast" id="toast"></div>

<script>
const LANGS = [
  ['ja','日本語'],['en','English'],['zh-Hans','简体中文'],['zh-Hant','繁體中文'],['ko','한국어'],
  ['es','Español'],['fr','Français'],['de','Deutsch'],['pt','Português'],['ru','Русский'],
  ['it','Italiano'],['nl','Nederlands'],['pl','Polski'],['uk','Українська'],['tr','Türkçe'],
  ['vi','Tiếng Việt'],['th','ไทย'],['id','Indonesia'],['hi','हिन्दी'],['ar','العربية']
];
const I18N = {
  ja:{consoleTitle:"Klyvopkg Web コンソール",live:"稼働中",tabOverview:"概要",tabPackages:"パッケージ・コンテナ",tabFiles:"ファイル",tabText:"クリップボード",tabApps:"アプリ一覧",statHost:"バインド / ポート",statInbox:"受信トレイ",statContainers:"コンテナ数",statAndroid:"端末 / API",quickPkg:"パッケージ高速送信",dropPkg:"ここにドラッグ＆ドロップ、またはタップして選択",dropPkgSub:"AndroidのKlyvopkg受信トレイへ直接送信して解析・コンテナ導入できます",inboxTitle:"受信パッケージ一覧",containersTitle:"Klyvo コンテナ仮想環境",filesTitle:"共有ディレクトリ",up:"上へ",uploadHere:"このフォルダへアップロード",textTitle:"双方向クリップボード・テキスト転送",send:"端末へ送信",appsTitle:"導入済みアプリ & APK取得",refresh:"更新",unlock:"解除",openDir:"開く",download:"取得",copy:"コピー",copied:"コピーしました",sent:"送信完了",empty:"データがありません",themeLight:"ライト",themeDark:"ダーク"},
  en:{consoleTitle:"Klyvopkg Web Console",live:"LIVE",tabOverview:"Overview",tabPackages:"Packages & Containers",tabFiles:"Files",tabText:"Clipboard",tabApps:"Apps",statHost:"Bind / Port",statInbox:"Inbox",statContainers:"Containers",statAndroid:"Device / API",quickPkg:"Quick Package Push",dropPkg:"Drop package here or tap to browse",dropPkgSub:"Transfers directly to Klyvopkg Inbox on Android for inspection or container staging",inboxTitle:"Uploaded Packages Inbox",containersTitle:"Klyvo Containers",filesTitle:"Shared Directory",up:"Up",uploadHere:"Upload File Here",textTitle:"Clipboard & Text Bridge",send:"Send to Device",appsTitle:"Installed Apps & APK Pull",refresh:"Refresh",unlock:"Unlock",openDir:"Open",download:"Download",copy:"Copy",copied:"Copied",sent:"Sent",empty:"No items yet",themeLight:"Light",themeDark:"Dark"},
  "zh-Hans":{consoleTitle:"Klyvopkg Web 控制台",live:"运行中",tabOverview:"概览",tabPackages:"安装包与容器",tabFiles:"文件",tabText:"剪贴板",tabApps:"应用",statHost:"监听 / 端口",statInbox:"收件箱",statContainers:"容器",statAndroid:"设备 / API",quickPkg:"快速发送安装包",dropPkg:"拖拽文件到此处或点击选择",dropPkgSub:"直接发送至 Android 端 Klyvopkg 收件箱进行解析或容器安装",inboxTitle:"已上传安装包",containersTitle:"Klyvo 容器环境",filesTitle:"共享目录",up:"上级",uploadHere:"上传到此目录",textTitle:"双向剪贴板与文本传输",send:"发送到设备",appsTitle:"已安装应用与 APK 提取",refresh:"刷新",unlock:"解锁",openDir:"打开",download:"下载",copy:"复制",copied:"已复制",sent:"已发送",empty:"暂无项目",themeLight:"浅色",themeDark:"深色"},
  "zh-Hant":{consoleTitle:"Klyvopkg Web 控制台",live:"運行中",tabOverview:"概覽",tabPackages:"套件與容器",tabFiles:"檔案",tabText:"剪貼簿",tabApps:"應用程式",statHost:"監聽 / 連接埠",statInbox:"收件匣",statContainers:"容器",statAndroid:"裝置 / API",quickPkg:"快速傳送套件",dropPkg:"拖曳檔案到此處或點擊選取",dropPkgSub:"直接傳送至 Android 端 Klyvopkg 收件匣以解析或安裝至容器",inboxTitle:"已上傳套件",containersTitle:"Klyvo 容器環境",filesTitle:"共用目錄",up:"上層",uploadHere:"上傳至此目錄",textTitle:"雙向剪貼簿與文字傳輸",send:"傳送到裝置",appsTitle:"已安裝應用與 APK 擷取",refresh:"重新整理",unlock:"解鎖",openDir:"開啟",download:"下載",copy:"複製",copied:"已複製",sent:"已傳送",empty:"尚無項目",themeLight:"淺色",themeDark:"深色"},
  ko:{consoleTitle:"Klyvopkg 웹 콘솔",live:"실행 중",tabOverview:"개요",tabPackages:"패키지 & 컨테이너",tabFiles:"파일",tabText:"클립보드",tabApps:"앱",statHost:"바인드 / 포트",statInbox:"수신함",statContainers:"컨테이너",statAndroid:"기기 / API",quickPkg:"패키지 빠른 전송",dropPkg:"여기에 드롭하거나 탭하여 선택",dropPkgSub:"Android의 Klyvopkg 수신함으로 바로 전송합니다",inboxTitle:"업로드된 패키지",containersTitle:"Klyvo 컨테이너",filesTitle:"공유 디렉터리",up:"상위",uploadHere:"여기에 업로드",textTitle:"양방향 클립보드 전송",send:"기기로 전송",appsTitle:"설치된 앱 & APK 추출",refresh:"새로고침",unlock:"잠금 해제",openDir:"열기",download:"다운로드",copy:"복사",copied:"복사됨",sent:"전송됨",empty:"항목이 없습니다",themeLight:"라이트",themeDark:"다크"},
  es:{consoleTitle:"Consola Web Klyvopkg",live:"ACTIVO",tabOverview:"Resumen",tabPackages:"Paquetes y Contenedores",tabFiles:"Archivos",tabText:"Portapapeles",tabApps:"Apps",statHost:"Host / Puerto",statInbox:"Bandeja",statContainers:"Contenedores",statAndroid:"Dispositivo / API",quickPkg:"Envío rápido",dropPkg:"Suelta el paquete aquí o toca para elegir",dropPkgSub:"Envía directo a la bandeja de Klyvopkg en Android",inboxTitle:"Paquetes recibidos",containersTitle:"Contenedores Klyvo",filesTitle:"Directorio compartido",up:"Subir",uploadHere:"Subir archivo aquí",textTitle:"Puente de portapapeles",send:"Enviar al dispositivo",appsTitle:"Apps instaladas y descarga APK",refresh:"Actualizar",unlock:"Desbloquear",openDir:"Abrir",download:"Descargar",copy:"Copiar",copied:"Copiado",sent:"Enviado",empty:"Sin elementos",themeLight:"Claro",themeDark:"Oscuro"},
  fr:{consoleTitle:"Console Web Klyvopkg",live:"EN LIGNE",tabOverview:"Aperçu",tabPackages:"Paquets & Conteneurs",tabFiles:"Fichiers",tabText:"Presse-papiers",tabApps:"Applications",statHost:"Hôte / Port",statInbox:"Boîte",statContainers:"Conteneurs",statAndroid:"Appareil / API",quickPkg:"Envoi rapide",dropPkg:"Déposez le paquet ici ou touchez",dropPkgSub:"Transfère directement vers la boîte de réception Klyvopkg",inboxTitle:"Paquets reçus",containersTitle:"Conteneurs Klyvo",filesTitle:"Dossier partagé",up:"Parent",uploadHere:"Envoyer ici",textTitle:"Presse-papiers bidirectionnel",send:"Envoyer à l'appareil",appsTitle:"Apps installées & APK",refresh:"Actualiser",unlock:"Déverrouiller",openDir:"Ouvrir",download:"Télécharger",copy:"Copier",copied:"Copié",sent:"Envoyé",empty:"Aucun élément",themeLight:"Clair",themeDark:"Sombre"},
  de:{consoleTitle:"Klyvopkg Webkonsole",live:"AKTIV",tabOverview:"Übersicht",tabPackages:"Pakete & Container",tabFiles:"Dateien",tabText:"Zwischenablage",tabApps:"Apps",statHost:"Bind / Port",statInbox:"Eingang",statContainers:"Container",statAndroid:"Gerät / API",quickPkg:"Paket-Schnellversand",dropPkg:"Paket hier ablegen oder tippen",dropPkgSub:"Sendet direkt an den Klyvopkg-Posteingang auf Android",inboxTitle:"Empfangene Pakete",containersTitle:"Klyvo-Container",filesTitle:"Freigabeordner",up:"Hoch",uploadHere:"Datei hier hochladen",textTitle:"Zwischenablage & Text",send:"An Gerät senden",appsTitle:"Installierte Apps & APK",refresh:"Aktualisieren",unlock:"Entsperren",openDir:"Öffnen",download:"Laden",copy:"Kopieren",copied:"Kopiert",sent:"Gesendet",empty:"Keine Einträge",themeLight:"Hell",themeDark:"Dunkel"},
  pt:{consoleTitle:"Console Web Klyvopkg",live:"ATIVO",tabOverview:"Visão geral",tabPackages:"Pacotes e Contêineres",tabFiles:"Arquivos",tabText:"Área de transferência",tabApps:"Apps",statHost:"Bind / Porta",statInbox:"Entrada",statContainers:"Contêineres",statAndroid:"Dispositivo / API",quickPkg:"Envio rápido",dropPkg:"Solte o pacote aqui ou toque",dropPkgSub:"Envia direto para a caixa de entrada do Klyvopkg",inboxTitle:"Pacotes recebidos",containersTitle:"Contêineres Klyvo",filesTitle:"Pasta compartilhada",up:"Acima",uploadHere:"Enviar arquivo aqui",textTitle:"Ponte de área de transferência",send:"Enviar ao aparelho",appsTitle:"Apps instalados e APK",refresh:"Atualizar",unlock:"Desbloquear",openDir:"Abrir",download:"Baixar",copy:"Copiar",copied:"Copiado",sent:"Enviado",empty:"Nenhum item",themeLight:"Claro",themeDark:"Escuro"},
  ru:{consoleTitle:"Веб-консоль Klyvopkg",live:"ОНЛАЙН",tabOverview:"Обзор",tabPackages:"Пакеты и контейнеры",tabFiles:"Файлы",tabText:"Буфер обмена",tabApps:"Приложения",statHost:"Хост / Порт",statInbox:"Входящие",statContainers:"Контейнеры",statAndroid:"Устройство / API",quickPkg:"Быстрая отправка",dropPkg:"Перетащите пакет сюда или выберите",dropPkgSub:"Отправляет напрямую во входящие Klyvopkg на Android",inboxTitle:"Загруженные пакеты",containersTitle:"Контейнеры Klyvo",filesTitle:"Общий каталог",up:"Вверх",uploadHere:"Загрузить сюда",textTitle:"Мост буфера обмена",send:"На устройство",appsTitle:"Приложения и выгрузка APK",refresh:"Обновить",unlock:"Открыть",openDir:"Открыть",download:"Скачать",copy:"Копия",copied:"Скопировано",sent:"Отправлено",empty:"Пусто",themeLight:"Светлая",themeDark:"Тёмная"},
  it:{consoleTitle:"Console Web Klyvopkg",live:"ATTIVO",tabOverview:"Panoramica",tabPackages:"Pacchetti e Container",tabFiles:"File",tabText:"Appunti",tabApps:"App",statHost:"Host / Porta",statInbox:"Posta",statContainers:"Container",statAndroid:"Dispositivo / API",quickPkg:"Invio rapido",dropPkg:"Trascina qui il pacchetto o tocca",dropPkgSub:"Invia direttamente alla posta di Klyvopkg su Android",inboxTitle:"Pacchetti ricevuti",containersTitle:"Container Klyvo",filesTitle:"Cartella condivisa",up:"Su",uploadHere:"Carica file qui",textTitle:"Ponte appunti e testo",send:"Invia al dispositivo",appsTitle:"App installate e APK",refresh:"Aggiorna",unlock:"Sblocca",openDir:"Apri",download:"Scarica",copy:"Copia",copied:"Copiato",sent:"Inviato",empty:"Nessun elemento",themeLight:"Chiaro",themeDark:"Scuro"},
  nl:{consoleTitle:"Klyvopkg Webconsole",live:"ACTIEF",tabOverview:"Overzicht",tabPackages:"Pakketten & Containers",tabFiles:"Bestanden",tabText:"Klembord",tabApps:"Apps",statHost:"Bind / Poort",statInbox:"Inbox",statContainers:"Containers",statAndroid:"Apparaat / API",quickPkg:"Snel pakket verzenden",dropPkg:"Sleep pakket hierheen of tik",dropPkgSub:"Stuurt direct naar de Klyvopkg-inbox op Android",inboxTitle:"Ontvangen pakketten",containersTitle:"Klyvo-containers",filesTitle:"Gedeelde map",up:"Omhoog",uploadHere:"Hier uploaden",textTitle:"Klembord & Tekstbrug",send:"Naar apparaat",appsTitle:"Geïnstalleerde apps & APK",refresh:"Vernieuwen",unlock:"Ontgrendelen",openDir:"Openen",download:"Downloaden",copy:"Kopiëren",copied:"Gekopieerd",sent:"Verzonden",empty:"Nog geen items",themeLight:"Licht",themeDark:"Donker"},
  pl:{consoleTitle:"Konsola Web Klyvopkg",live:"AKTYWNY",tabOverview:"Przegląd",tabPackages:"Pakiety i Kontenery",tabFiles:"Pliki",tabText:"Schowek",tabApps:"Aplikacje",statHost:"Host / Port",statInbox:"Odebrane",statContainers:"Kontenery",statAndroid:"Urządzenie / API",quickPkg:"Szybkie wysłanie",dropPkg:"Upuść pakiet tutaj lub kliknij",dropPkgSub:"Wysyła prosto do skrzynki Klyvopkg na Androidzie",inboxTitle:"Odebrane pakiety",containersTitle:"Kontenery Klyvo",filesTitle:"Katalog udostępniony",up:"W górę",uploadHere:"Prześlij tutaj",textTitle:"Most schowka i tekstu",send:"Wyślij na telefon",appsTitle:"Aplikacje i pobieranie APK",refresh:"Odśwież",unlock:"Odblokuj",openDir:"Otwórz",download:"Pobierz",copy:"Kopiuj",copied:"Skopiowano",sent:"Wysłano",empty:"Brak pozycji",themeLight:"Jasny",themeDark:"Ciemny"},
  uk:{consoleTitle:"Вебконсоль Klyvopkg",live:"АКТИВНО",tabOverview:"Огляд",tabPackages:"Пакети й Контейнери",tabFiles:"Файли",tabText:"Буфер обміну",tabApps:"Додатки",statHost:"Хост / Порт",statInbox:"Вхідні",statContainers:"Контейнери",statAndroid:"Пристрій / API",quickPkg:"Швидке надсилання",dropPkg:"Перетягніть пакет сюди або натисніть",dropPkgSub:"Надсилає прямо до вхідних Klyvopkg на Android",inboxTitle:"Отримані пакети",containersTitle:"Контейнери Klyvo",filesTitle:"Спільна тека",up:"Вгору",uploadHere:"Завантажити сюди",textTitle:"Двосторонній буфер обміну",send:"На пристрій",appsTitle:"Встановлені додатки й APK",refresh:"Оновити",unlock:"Розблокувати",openDir:"Відкрити",download:"Завантажити",copy:"Копіювати",copied:"Скопійовано",sent:"Надіслано",empty:"Порожньо",themeLight:"Світла",themeDark:"Темна"},
  tr:{consoleTitle:"Klyvopkg Web Konsolu",live:"CANLI",tabOverview:"Genel Bakış",tabPackages:"Paketler ve Konteynerler",tabFiles:"Dosyalar",tabText:"Pano",tabApps:"Uygulamalar",statHost:"Bağlantı / Port",statInbox:"Gelen",statContainers:"Konteyner",statAndroid:"Cihaz / API",quickPkg:"Hızlı Paket Gönder",dropPkg:"Paketi buraya bırakın veya seçin",dropPkgSub:"Android'deki Klyvopkg Gelen Kutusuna doğrudan gönderir",inboxTitle:"Yüklenen Paketler",containersTitle:"Klyvo Konteynerleri",filesTitle:"Paylaşılan Dizin",up:"Yukarı",uploadHere:"Buraya Yükle",textTitle:"Pano ve Metin Köprüsü",send:"Cihaza Gönder",appsTitle:"Yüklü Uygulamalar ve APK",refresh:"Yenile",unlock:"Kilidi Aç",openDir:"Aç",download:"İndir",copy:"Kopyala",copied:"Kopyalandı",sent:"Gönderildi",empty:"Henüz öğe yok",themeLight:"Açık",themeDark:"Koyu"},
  vi:{consoleTitle:"Bảng điều khiển Web Klyvopkg",live:"TRỰC TUYẾN",tabOverview:"Tổng quan",tabPackages:"Gói & Container",tabFiles:"Tệp",tabText:"Bảng nhớ tạm",tabApps:"Ứng dụng",statHost:"Host / Cổng",statInbox:"Hộp thư",statContainers:"Container",statAndroid:"Thiết bị / API",quickPkg:"Gửi gói nhanh",dropPkg:"Thả tệp gói vào đây hoặc chạm để chọn",dropPkgSub:"Gửi thẳng tới hộp thư Klyvopkg trên Android",inboxTitle:"Gói đã nhận",containersTitle:"Container Klyvo",filesTitle:"Thư mục chia sẻ",up:"Lên",uploadHere:"Tải lên đây",textTitle:"Cầu nối bảng nhớ tạm",send:"Gửi tới thiết bị",appsTitle:"Ứng dụng đã cài & APK",refresh:"Làm mới",unlock:"Mở khóa",openDir:"Mở",download:"Tải xuống",copy:"Sao chép",copied:"Đã sao chép",sent:"Đã gửi",empty:"Chưa có mục nào",themeLight:"Sáng",themeDark:"Tối"},
  th:{consoleTitle:"เว็บคอนโซล Klyvopkg",live:"ทำงานอยู่",tabOverview:"ภาพรวม",tabPackages:"แพ็กเกจและคอนเทนเนอร์",tabFiles:"ไฟล์",tabText:"คลิปบอร์ด",tabApps:"แอป",statHost:"โฮสต์ / พอร์ต",statInbox:"กล่องรับ",statContainers:"คอนเทนเนอร์",statAndroid:"อุปกรณ์ / API",quickPkg:"ส่งแพ็กเกจด่วน",dropPkg:"วางแพ็กเกจที่นี่หรือแตะเพื่อเลือก",dropPkgSub:"ส่งตรงไปยังกล่องรับ Klyvopkg บน Android",inboxTitle:"แพ็กเกจที่รับแล้ว",containersTitle:"คอนเทนเนอร์ Klyvo",filesTitle:"โฟลเดอร์ที่แชร์",up:"ขึ้น",uploadHere:"อัปโหลดที่นี่",textTitle:"คลิปบอร์ดและข้อความสองทาง",send:"ส่งไปยังอุปกรณ์",appsTitle:"แอปที่ติดตั้งและดึง APK",refresh:"รีเฟรช",unlock:"ปลดล็อก",openDir:"เปิด",download:"ดาวน์โหลด",copy:"คัดลอก",copied:"คัดลอกแล้ว",sent:"ส่งแล้ว",empty:"ยังไม่มีรายการ",themeLight:"สว่าง",themeDark:"มืด"},
  id:{consoleTitle:"Konsol Web Klyvopkg",live:"AKTIF",tabOverview:"Ringkasan",tabPackages:"Paket & Kontainer",tabFiles:"Berkas",tabText:"Papan Klip",tabApps:"Aplikasi",statHost:"Bind / Port",statInbox:"Kotak Masuk",statContainers:"Kontainer",statAndroid:"Perangkat / API",quickPkg:"Kirim Paket Cepat",dropPkg:"Letakkan paket di sini atau ketuk",dropPkgSub:"Dikirim langsung ke kotak masuk Klyvopkg di Android",inboxTitle:"Paket Diterima",containersTitle:"Kontainer Klyvo",filesTitle:"Direktori Bersama",up:"Naik",uploadHere:"Unggah ke Sini",textTitle:"Jembatan Papan Klip & Teks",send:"Kirim ke Perangkat",appsTitle:"Aplikasi Terpasang & APK",refresh:"Segarkan",unlock:"Buka Kunci",openDir:"Buka",download:"Unduh",copy:"Salin",copied:"Disalin",sent:"Terkirim",empty:"Belum ada item",themeLight:"Terang",themeDark:"Gelap"},
  hi:{consoleTitle:"Klyvopkg वेब कंसोल",live:"लाइव",tabOverview:"सारांश",tabPackages:"पैकेज व कंटेनर",tabFiles:"फ़ाइलें",tabText:"क्लिपबोर्ड",tabApps:"ऐप्स",statHost:"होस्ट / पोर्ट",statInbox:"इनबॉक्स",statContainers:"कंटेनर",statAndroid:"डिवाइस / API",quickPkg:"त्वरित पैकेज भेजें",dropPkg:"पैकेज यहाँ छोड़ें या चुनें",dropPkgSub:"सीधे Android पर Klyvopkg इनबॉक्स में भेजता है",inboxTitle:"प्राप्त पैकेज",containersTitle:"Klyvo कंटेनर",filesTitle:"साझा फ़ोल्डर",up:"ऊपर",uploadHere:"यहाँ अपलोड करें",textTitle:"क्लिपबोर्ड और टेक्स्ट ब्रिज",send:"डिवाइस पर भेजें",appsTitle:"इंस्टॉल ऐप्स व APK",refresh:"रीफ़्रेश",unlock:"अनलॉक",openDir:"खोलें",download:"डाउनलोड",copy:"कॉपी",copied:"कॉपी किया गया",sent:"भेजा गया",empty:"कोई आइटम नहीं",themeLight:"लाइट",themeDark:"डार्क"},
  ar:{consoleTitle:"وحدة تحكم Klyvopkg",live:"متصل",tabOverview:"نظرة عامة",tabPackages:"الحزم والحاويات",tabFiles:"الملفات",tabText:"الحافظة",tabApps:"التطبيقات",statHost:"المضيف / المنفذ",statInbox:"الوارد",statContainers:"الحاويات",statAndroid:"الجهاز / API",quickPkg:"إرسال حزمة سريع",dropPkg:"اسحب الحزمة هنا أو انقر للاختيار",dropPkgSub:"يرسل مباشرة إلى صندوق وارد Klyvopkg على Android",inboxTitle:"الحزم المرفوعة",containersTitle:"حاويات Klyvo",filesTitle:"المجلد المشترك",up:"أعلى",uploadHere:"رفع هنا",textTitle:"جسر الحافظة والنصوص",send:"إرسال للجهاز",appsTitle:"التطبيقات المثبتة و APK",refresh:"تحديث",unlock:"فتح القفل",openDir:"فتح",download:"تنزيل",copy:"نسخ",copied:"تم النسخ",sent:"تم الإرسال",empty:"لا توجد عناصر",themeLight:"فاتح",themeDark:"داكن"}
};
function detectLang(){
  const saved = localStorage.getItem('klyvo_lang');
  if(saved && I18N[saved]) return saved;
  const nav = (navigator.language || 'en').toLowerCase();
  if(nav.startsWith('zh-hant') || nav.includes('tw') || nav.includes('hk')) return 'zh-Hant';
  if(nav.startsWith('zh')) return 'zh-Hans';
  const short = nav.split('-')[0];
  return I18N[short] ? short : 'ja';
}
let lang = detectLang();
let theme = localStorage.getItem('klyvo_theme') || 'light';
let curDir = '';
let parentDir = null;
let cachedApps = [];

function initLangSelect(){
  const sel = document.getElementById('langSelect');
  sel.innerHTML = LANGS.map(p => '<option value="'+p[0]+'">'+p[1]+'</option>').join('');
  sel.value = lang;
}
function applyTheme(){
  document.documentElement.setAttribute('data-theme', theme);
  const d = I18N[lang] || I18N.en;
  document.getElementById('themeBtn').textContent = theme === 'dark' ? d.themeDark : d.themeLight;
}
function toggleTheme(){ theme = theme==='dark'?'light':'dark'; localStorage.setItem('klyvo_theme',theme); applyTheme(); }
function applyLang(){
  const d = I18N[lang] || I18N.en;
  document.documentElement.lang = lang;
  document.documentElement.dir = (lang === 'ar') ? 'rtl' : 'ltr';
  document.querySelectorAll('[data-i18n]').forEach(el => {
    const k = el.getAttribute('data-i18n');
    if(d[k]) el.textContent = d[k];
  });
  applyTheme();
}
function setLang(code){
  lang = I18N[code] ? code : 'en';
  localStorage.setItem('klyvo_lang', lang);
  applyLang();
  loadInbox();
  loadContainers();
  loadFiles(curDir);
  loadTexts();
  renderApps();
}
function toast(msg){
  const t = document.getElementById('toast');
  t.textContent = msg;
  t.classList.add('show');
  setTimeout(()=>t.classList.remove('show'), 2200);
}
const urlPin = new URLSearchParams(location.search).get('pin');
if(urlPin) sessionStorage.setItem('klyvo_pin', urlPin);
const getPin = () => sessionStorage.getItem('klyvo_pin') || '';
const hdr = () => getPin() ? {'x-klyvo-pin': getPin()} : {};
function savePin(){ sessionStorage.setItem('klyvo_pin', document.getElementById('pinInput').value.trim()); refreshAll(); }

async function apiJson(url, opts={}){
  opts.headers = Object.assign({}, hdr(), opts.headers||{});
  const r = await fetch(url, opts);
  if(r.status === 401){ document.getElementById('pinBox').classList.remove('hidden'); throw new Error('PIN required'); }
  document.getElementById('pinBox').classList.add('hidden');
  return r.json();
}
function switchTab(id, btn){
  ['overview','packages','files','text','apps'].forEach(s => document.getElementById('sec-'+s).classList.toggle('hidden', s!==id));
  document.querySelectorAll('.tab').forEach(b => b.classList.remove('active'));
  btn.classList.add('active');
  if(id==='packages'){ loadInbox(); loadContainers(); }
  if(id==='files') loadFiles(curDir);
  if(id==='text') loadTexts();
  if(id==='apps') loadApps();
}
function fmtBytes(b){
  if(b<1024) return b+' B';
  if(b<1048576) return (b/1024).toFixed(1)+' KB';
  if(b<1073741824) return (b/1048576).toFixed(2)+' MB';
  return (b/1073741824).toFixed(2)+' GB';
}
function esc(s){ return String(s).replace(/[&<>"']/g, m=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[m])); }
function firstUrl(s){ const m = String(s).match(/https?:\/\/[^\s<>"']+/i); return m ? m[0] : null; }

async function loadStatus(){
  try{
    const s = await apiJson('/api/status');
    document.getElementById('devInfo').textContent = s.device + ' • Android ' + s.androidVersion;
    document.getElementById('stHost').textContent = s.bindHost + ':' + s.port;
    document.getElementById('stInbox').textContent = s.inboxCount;
    document.getElementById('stCont').textContent = s.containerCount;
    document.getElementById('stDev').textContent = 'API ' + s.sdkInt;
    if(s.pinRequired && !getPin()) document.getElementById('pinBox').classList.remove('hidden');
  }catch(e){}
}
function uploadWithProgress(url, file, wrapId, barId, onDone){
  if(!file) return;
  const wrap = document.getElementById(wrapId), bar = document.getElementById(barId);
  wrap.style.display='block'; bar.style.width='0%';
  const xhr = new XMLHttpRequest();
  xhr.open('POST', url, true);
  if(getPin()) xhr.setRequestHeader('x-klyvo-pin', getPin());
  xhr.upload.onprogress = e => { if(e.lengthComputable) bar.style.width = Math.round((e.loaded/e.total)*100)+'%'; };
  xhr.onload = () => {
    bar.style.width='100%';
    setTimeout(()=>wrap.style.display='none', 800);
    onDone(xhr.responseText);
  };
  const fd = new FormData(); fd.append('file', file);
  xhr.send(fd);
}
function uploadPackage(file, wrapId, barId, statId){
  uploadWithProgress('/api/packages/upload', file, wrapId, barId, res => {
    document.getElementById(statId).textContent = res;
    toast((I18N[lang]||I18N.en).sent);
    loadStatus(); loadInbox();
  });
}
function uploadRawFile(file){
  const u = '/api/files/upload' + (curDir ? ('?dir='+encodeURIComponent(curDir)) : '');
  uploadWithProgress(u, file, 'fileProg', 'fileBar', () => { toast((I18N[lang]||I18N.en).sent); loadFiles(curDir); });
}
async function loadInbox(){
  try{
    const d = await apiJson('/api/packages/inbox');
    const items = d.items || [];
    document.getElementById('inboxList').innerHTML = items.length ? items.map(i=>
      '<div class="ledger-row"><div class="ledger-main"><div class="ledger-title">'+esc(i.name)+'</div><div class="ledger-sub">'+fmtBytes(i.size)+'</div></div><span class="tag">INBOX</span></div>'
    ).join('') : '<div class="ledger-sub">'+(I18N[lang]||I18N.en).empty+'</div>';
  }catch(e){}
}
async function loadContainers(){
  try{
    const d = await apiJson('/api/containers');
    const list = d.containers || [];
    document.getElementById('containerList').innerHTML = list.map(c =>
      '<div class="ledger-row" style="flex-direction:column;align-items:stretch"><div style="display:flex;justify-content:space-between;align-items:center"><strong>'+esc(c.name)+'</strong><span class="tag">'+esc(c.isolatedTag)+' • '+c.apps.length+' app(s)</span></div>'+
      (c.apps.length ? c.apps.map(a=>'<div class="ledger-sub" style="margin-top:6px">• '+esc(a.appLabel)+' ('+esc(a.packageName)+') v'+esc(a.versionName)+' ['+esc(a.format)+']'+(a.isFrozen?' [FROZEN]':'')+'</div>').join('') : '<div class="ledger-sub" style="margin-top:4px">'+(I18N[lang]||I18N.en).empty+'</div>')+
      '</div>'
    ).join('');
  }catch(e){}
}
function renderCrumbs(rootPath, pathStr){
  const el = document.getElementById('fileCrumbs');
  if(!pathStr){ el.innerHTML = ''; return; }
  const rel = pathStr.startsWith(rootPath) ? pathStr.slice(rootPath.length) : pathStr;
  const parts = rel.split('/').filter(Boolean);
  let acc = rootPath;
  let html = '<button class="crumb" onclick="loadFiles(\''+esc(rootPath).replace(/'/g,"\\'")+'\')">ROOT</button>';
  parts.forEach(p => {
    acc = (acc.endsWith('/') ? acc : acc + '/') + p;
    html += '<button class="crumb" onclick="loadFiles(\''+esc(acc).replace(/'/g,"\\'")+'\')">'+esc(p)+'</button>';
  });
  el.innerHTML = html;
}
async function loadFiles(path=''){
  try{
    const d = await apiJson('/api/files'+(path?('?path='+encodeURIComponent(path)):''));
    curDir = d.path || ''; parentDir = d.parent || null;
    renderCrumbs(d.root || '', curDir);
    const dict = I18N[lang] || I18N.en;
    const items = d.items || [];
    document.getElementById('fileList').innerHTML = items.length ? items.map(i =>
      '<div class="ledger-row"><div class="ledger-main"><div class="ledger-title">'+(i.isDir?'[DIR] ':'')+esc(i.name)+'</div><div class="ledger-sub">'+(i.isDir?'DIR':fmtBytes(i.size))+'</div></div>'+
      (i.isDir ? '<button class="btn outline" onclick="loadFiles(\''+esc(i.path).replace(/'/g,"\\'")+'\')">'+dict.openDir+'</button>'
               : '<a class="btn outline" href="/api/files/download?path='+encodeURIComponent(i.path)+'&pin='+encodeURIComponent(getPin())+'">'+dict.download+'</a>')+
      '</div>'
    ).join('') : '<div class="ledger-sub">'+dict.empty+'</div>';
  }catch(e){}
}
function goUpDir(){ if(parentDir) loadFiles(parentDir); }
async function sendText(){
  const el = document.getElementById('txtInput'); const t = el.value.trim(); if(!t) return;
  await fetch('/api/text?text='+encodeURIComponent(t), {method:'POST', headers:hdr()});
  el.value=''; toast((I18N[lang]||I18N.en).sent); loadTexts();
}
async function loadTexts(){
  try{
    const d = await apiJson('/api/text');
    const cp = (I18N[lang]||I18N.en).copy;
    document.getElementById('txtLog').innerHTML = (d.messages||[]).map(m => {
      const isWeb = m.startsWith('[Web]');
      const clean = m.replace(/^\[(Web|Device)\]\s*/,'');
      const u = firstUrl(clean);
      return '<div class="clip-item '+(isWeb?'web':'dev')+'"><span style="word-break:break-word;font-size:13px">'+esc(m)+'</span><div class="clip-actions">'+(u?'<a class="chip" style="text-decoration:none" target="_blank" rel="noopener" href="'+esc(u)+'">URL</a>':'')+'<button class="chip" onclick="copyTxt(this.dataset.v)" data-v="'+esc(clean)+'">'+cp+'</button></div></div>';
    }).join('');
  }catch(e){}
}
function copyTxt(v){ navigator.clipboard && navigator.clipboard.writeText(v); toast((I18N[lang]||I18N.en).copied); }
async function loadApps(){
  try{
    const d = await apiJson('/api/apps'); cachedApps = d.apps || []; renderApps();
  }catch(e){}
}
function renderApps(){
  const q = (document.getElementById('appSearch').value||'').toLowerCase();
  const list = cachedApps.filter(a => !q || a.appName.toLowerCase().includes(q) || a.packageName.toLowerCase().includes(q));
  document.getElementById('appList').innerHTML = list.map(a =>
    '<div class="ledger-row"><div class="ledger-main"><div class="ledger-title">'+esc(a.appName)+'</div><div class="ledger-sub">'+esc(a.packageName)+' • v'+esc(a.versionName)+' ('+a.versionCode+')</div></div>'+
    '<a class="btn outline" href="/api/apps/download?pkg='+encodeURIComponent(a.packageName)+'&pin='+encodeURIComponent(getPin())+'">APK</a></div>'
  ).join('');
}
const dz = document.getElementById('pkgDropQuick');
dz.addEventListener('dragover', e=>{e.preventDefault(); dz.classList.add('dragover');});
dz.addEventListener('dragleave', ()=>dz.classList.remove('dragover'));
dz.addEventListener('drop', e=>{e.preventDefault(); dz.classList.remove('dragover'); if(e.dataTransfer.files[0]) uploadPackage(e.dataTransfer.files[0],'quickProg','quickBar','quickStat');});
document.getElementById('txtInput').addEventListener('keydown', e=>{ if(e.key==='Enter' && (e.ctrlKey||e.metaKey)) sendText(); });

function refreshAll(){ loadStatus(); loadTexts(); loadFiles(curDir); }
initLangSelect(); applyLang(); refreshAll();
setInterval(loadStatus, 8000);
</script>
</body>
</html>
        """.trimIndent()
    }
}
