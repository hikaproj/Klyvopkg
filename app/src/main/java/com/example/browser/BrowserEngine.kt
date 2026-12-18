package com.example.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

enum class SearchEngineOption(val label: String, val queryUrlPrefix: String, val homeUrl: String) {
    GOOGLE("Google", "https://www.google.com/search?q=", "https://www.google.com"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=", "https://duckduckgo.com"),
    BING("Bing", "https://www.bing.com/search?q=", "https://www.bing.com"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=", "https://search.brave.com"),
    STARTPAGE("Startpage", "https://www.startpage.com/sp/search?query=", "https://www.startpage.com"),
    WIKIPEDIA("Wikipedia (JA)", "https://ja.wikipedia.org/w/index.php?search=", "https://ja.wikipedia.org")
}

enum class PluginRunAt {
    DOCUMENT_START,
    DOCUMENT_END
}

enum class PluginPermission(val label: String) {
    DOM("DOM / CSS"),
    STORAGE("Plugin Storage"),
    CLIPBOARD("Clipboard"),
    NETWORK_FETCH("Native Fetch"),
    DOWNLOAD("Download / Inspect"),
    UI_TOAST("UI Toast")
}

data class BrowserTabState(
    val id: String,
    val title: String,
    val url: String,
    val isIncognito: Boolean = false,
    val desktopMode: Boolean = false,
    val forceDark: Boolean = false
)

data class BrowserBookmark(
    val id: String,
    val title: String,
    val url: String
)

data class BrowserHistoryItem(
    val id: String,
    val title: String,
    val url: String,
    val visitedAtMs: Long
)

data class BrowserPlugin(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val author: String = "User",
    val description: String,
    val matchPattern: String,
    val runAt: PluginRunAt = PluginRunAt.DOCUMENT_END,
    val permissions: Set<PluginPermission> = setOf(PluginPermission.DOM, PluginPermission.UI_TOAST),
    val cssPayload: String = "",
    val jsPayload: String,
    val enabled: Boolean,
    val isBuiltIn: Boolean = false
)

class KlyvoPluginBridge(
    private val context: Context,
    private val repo: BrowserRepository,
    private val onToast: (String) -> Unit,
    private val onDownloadAndInspect: (String) -> Unit,
    private val onLog: (String) -> Unit
) {
    private val syncHttp = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private fun hasPerm(pluginId: String, perm: PluginPermission): Boolean {
        val plg = repo.currentPluginsSnapshot().firstOrNull { it.id == pluginId && it.enabled } ?: return false
        return perm in plg.permissions
    }

    @JavascriptInterface
    fun toast(pluginId: String, message: String) {
        if (!hasPerm(pluginId, PluginPermission.UI_TOAST)) return
        onLog("[$pluginId] toast: $message")
        onToast("[$pluginId] $message")
    }

    @JavascriptInterface
    fun log(pluginId: String, message: String) {
        onLog("[$pluginId] $message")
    }

    @JavascriptInterface
    fun storageGet(pluginId: String, key: String): String {
        if (!hasPerm(pluginId, PluginPermission.STORAGE)) return ""
        return repo.pluginStorageGet(pluginId, key) ?: ""
    }

    @JavascriptInterface
    fun storageSet(pluginId: String, key: String, value: String) {
        if (!hasPerm(pluginId, PluginPermission.STORAGE)) return
        repo.pluginStorageSet(pluginId, key, value)
    }

    @JavascriptInterface
    fun storageRemove(pluginId: String, key: String) {
        if (!hasPerm(pluginId, PluginPermission.STORAGE)) return
        repo.pluginStorageRemove(pluginId, key)
    }

    @JavascriptInterface
    fun copyClipboard(pluginId: String, text: String) {
        if (!hasPerm(pluginId, PluginPermission.CLIPBOARD)) return
        Handler(Looper.getMainLooper()).post {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("KlyvoPlugin", text))
            onToast("Copied via plugin")
        }
    }

    @JavascriptInterface
    fun inspectPackageUrl(pluginId: String, url: String) {
        if (!hasPerm(pluginId, PluginPermission.DOWNLOAD)) return
        onLog("[$pluginId] inspectPackageUrl: $url")
        onDownloadAndInspect(url)
    }

    @JavascriptInterface
    fun fetchText(pluginId: String, url: String): String {
        if (!hasPerm(pluginId, PluginPermission.NETWORK_FETCH)) return "{\"error\":\"NETWORK_FETCH permission denied\"}"
        return try {
            val req = Request.Builder().url(url).build()
            syncHttp.newCall(req).execute().use { resp ->
                resp.body?.string().orEmpty().take(200_000)
            }
        } catch (e: Exception) {
            "{\"error\":\"${e.message}\"}"
        }
    }
}

class BrowserRepository(private val context: Context) {
    private val bookmarksFile = File(context.filesDir, "browser_bookmarks.json")
    private val historyFile = File(context.filesDir, "browser_history.json")
    private val pluginsFile = File(context.filesDir, "browser_plugins.json")
    private val pluginStorageDir = File(context.filesDir, "plugin_storage").apply { mkdirs() }
    val downloadsDir = File(context.filesDir, "browser_downloads").apply { mkdirs() }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _pluginLogs = MutableStateFlow<List<String>>(emptyList())
    val pluginLogs: StateFlow<List<String>> = _pluginLogs.asStateFlow()

    @Volatile
    private var cachedPlugins: List<BrowserPlugin> = emptyList()

    fun currentPluginsSnapshot(): List<BrowserPlugin> = cachedPlugins

    fun appendPluginLog(msg: String) {
        _pluginLogs.value = (listOf(msg) + _pluginLogs.value).take(80)
    }

    fun loadBookmarks(): List<BrowserBookmark> {
        if (!bookmarksFile.exists()) {
            return listOf(
                BrowserBookmark("bm_1", "Google", "https://www.google.com"),
                BrowserBookmark("bm_2", "GitHub", "https://github.com"),
                BrowserBookmark("bm_3", "Android Developers", "https://developer.android.com"),
                BrowserBookmark("bm_4", "F-Droid", "https://f-droid.org")
            )
        }
        return try {
            val arr = JSONArray(bookmarksFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                BrowserBookmark(o.getString("id"), o.getString("title"), o.getString("url"))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveBookmarks(list: List<BrowserBookmark>) {
        val arr = JSONArray()
        list.forEach { b ->
            arr.put(JSONObject().apply {
                put("id", b.id); put("title", b.title); put("url", b.url)
            })
        }
        bookmarksFile.writeText(arr.toString(2))
    }

    fun loadHistory(): List<BrowserHistoryItem> {
        if (!historyFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(historyFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                BrowserHistoryItem(o.getString("id"), o.getString("title"), o.getString("url"), o.getLong("visitedAtMs"))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveHistory(list: List<BrowserHistoryItem>) {
        val arr = JSONArray()
        list.take(200).forEach { h ->
            arr.put(JSONObject().apply {
                put("id", h.id); put("title", h.title); put("url", h.url); put("visitedAtMs", h.visitedAtMs)
            })
        }
        historyFile.writeText(arr.toString(2))
    }

    fun loadPlugins(): List<BrowserPlugin> {
        if (!pluginsFile.exists()) {
            val defaults = defaultPlugins()
            savePlugins(defaults)
            cachedPlugins = defaults
            return defaults
        }
        val list = try {
            val arr = JSONArray(pluginsFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val permsArr = o.optJSONArray("permissions")
                val perms = if (permsArr != null) {
                    (0 until permsArr.length()).mapNotNull { idx ->
                        runCatching { PluginPermission.valueOf(permsArr.getString(idx)) }.getOrNull()
                    }.toSet()
                } else {
                    setOf(PluginPermission.DOM, PluginPermission.UI_TOAST)
                }
                BrowserPlugin(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    version = o.optString("version", "1.0.0"),
                    author = o.optString("author", "User"),
                    description = o.optString("description"),
                    matchPattern = o.optString("matchPattern", "*"),
                    runAt = runCatching { PluginRunAt.valueOf(o.optString("runAt", "DOCUMENT_END")) }
                        .getOrDefault(PluginRunAt.DOCUMENT_END),
                    permissions = perms,
                    cssPayload = o.optString("cssPayload", ""),
                    jsPayload = o.getString("jsPayload"),
                    enabled = o.optBoolean("enabled", true),
                    isBuiltIn = o.optBoolean("isBuiltIn", false)
                )
            }
        } catch (_: Exception) {
            defaultPlugins()
        }
        cachedPlugins = list
        return list
    }

    fun savePlugins(list: List<BrowserPlugin>) {
        cachedPlugins = list
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("version", p.version)
                put("author", p.author)
                put("description", p.description)
                put("matchPattern", p.matchPattern)
                put("runAt", p.runAt.name)
                put("permissions", JSONArray(p.permissions.map { it.name }))
                put("cssPayload", p.cssPayload)
                put("jsPayload", p.jsPayload)
                put("enabled", p.enabled)
                put("isBuiltIn", p.isBuiltIn)
            })
        }
        pluginsFile.writeText(arr.toString(2))
    }

    fun matchingPlugins(url: String, runAt: PluginRunAt, plugins: List<BrowserPlugin>): List<BrowserPlugin> =
        plugins.filter { p ->
            p.enabled && p.runAt == runAt && matchesPattern(url, p.matchPattern)
        }

    private fun matchesPattern(url: String, pattern: String): Boolean {
        val clean = pattern.trim()
        if (clean.isEmpty() || clean == "*" || clean == "*://*/*") return true
        if (!clean.contains("*")) return url.contains(clean, ignoreCase = true)
        val regexStr = clean
            .replace(".", "\\.")
            .replace("*", ".*")
        return runCatching { Regex(regexStr, RegexOption.IGNORE_CASE).containsMatchIn(url) }
            .getOrDefault(false)
    }

    /**
     * Generates the full window.klyvo Plugin SDK wrapper script scoped to a specific plugin.
     */
    fun buildPluginExecutionScript(plugin: BrowserPlugin): String {
        val pidJson = JSONObject.quote(plugin.id)
        val cssJson = JSONObject.quote(plugin.cssPayload)
        return """
            (function(){
              var __pid = $pidJson;
              var __css = $cssJson;
              if (__css && !document.getElementById('klyvo-css-' + __pid)) {
                var st = document.createElement('style');
                st.id = 'klyvo-css-' + __pid;
                st.textContent = __css;
                (document.head || document.documentElement).appendChild(st);
              }
              var klyvo = {
                version: '2.0.0',
                pluginId: __pid,
                ui: {
                  toast: function(msg){ if(window.KlyvoNative) KlyvoNative.toast(__pid, String(msg)); },
                  log: function(msg){ if(window.KlyvoNative) KlyvoNative.log(__pid, String(msg)); },
                  injectCss: function(css){
                    var s = document.createElement('style');
                    s.textContent = css;
                    (document.head || document.documentElement).appendChild(s);
                  },
                  addFloatingButton: function(label, onClick){
                    if(!document.body) return;
                    var btn = document.createElement('button');
                    btn.textContent = label;
                    btn.style.cssText = 'position:fixed;right:14px;bottom:18px;z-index:2147483647;background:#0b57d0;color:#fff;border:none;border-radius:999px;padding:10px 16px;font-weight:600;box-shadow:0 4px 12px rgba(0,0,0,.25);';
                    btn.onclick = onClick;
                    document.body.appendChild(btn);
                  }
                },
                storage: {
                  get: function(k){ return window.KlyvoNative ? KlyvoNative.storageGet(__pid, String(k)) : ''; },
                  set: function(k, v){ if(window.KlyvoNative) KlyvoNative.storageSet(__pid, String(k), String(v)); },
                  remove: function(k){ if(window.KlyvoNative) KlyvoNative.storageRemove(__pid, String(k)); }
                },
                clipboard: {
                  copy: function(t){ if(window.KlyvoNative) KlyvoNative.copyClipboard(__pid, String(t)); }
                },
                pkg: {
                  inspectUrl: function(u){ if(window.KlyvoNative) KlyvoNative.inspectPackageUrl(__pid, String(u)); }
                },
                net: {
                  fetchText: function(u){ return window.KlyvoNative ? KlyvoNative.fetchText(__pid, String(u)) : ''; }
                },
                page: {
                  info: function(){
                    var links = Array.from(document.querySelectorAll('a[href]')).map(function(a){ return a.href; });
                    var pkgs = links.filter(function(h){ return /\.(apk|apks|xapk|apkm|aab)(\?|$)/i.test(h); });
                    return { url: location.href, title: document.title, linkCount: links.length, packageLinks: pkgs };
                  }
                }
              };
              window.klyvo = klyvo;
              try {
                ${plugin.jsPayload}
              } catch(err) {
                if(window.KlyvoNative) KlyvoNative.log(__pid, 'Error: ' + err);
              }
            })();
        """.trimIndent()
    }

    suspend fun importPluginFromUrl(url: String): Result<BrowserPlugin> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(url.trim()).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string() ?: error("Empty plugin response")
                val trimmed = body.trim()
                val plugin = if (trimmed.startsWith("{")) {
                    val o = JSONObject(trimmed)
                    val permsArr = o.optJSONArray("permissions")
                    val perms = if (permsArr != null) {
                        (0 until permsArr.length()).mapNotNull { i ->
                            runCatching { PluginPermission.valueOf(permsArr.getString(i)) }.getOrNull()
                        }.toSet()
                    } else setOf(PluginPermission.DOM, PluginPermission.UI_TOAST, PluginPermission.STORAGE)
                    BrowserPlugin(
                        id = o.optString("id").ifBlank { "plg_${System.currentTimeMillis()}" },
                        name = o.optString("name", "Imported Plugin"),
                        version = o.optString("version", "1.0.0"),
                        author = o.optString("author", "External"),
                        description = o.optString("description", url),
                        matchPattern = o.optString("matchPattern", "*"),
                        runAt = runCatching { PluginRunAt.valueOf(o.optString("runAt", "DOCUMENT_END")) }
                            .getOrDefault(PluginRunAt.DOCUMENT_END),
                        permissions = perms,
                        cssPayload = o.optString("cssPayload", ""),
                        jsPayload = o.optString("jsPayload", ""),
                        enabled = true,
                        isBuiltIn = false
                    )
                } else {
                    // Parse Tampermonkey / Userscript metadata block (==UserScript==)
                    val name = Regex("//\\s*@name\\s+(.+)").find(body)?.groupValues?.get(1)?.trim()
                        ?: url.substringAfterLast('/').ifBlank { "Userscript" }
                    val version = Regex("//\\s*@version\\s+(.+)").find(body)?.groupValues?.get(1)?.trim() ?: "1.0"
                    val desc = Regex("//\\s*@description\\s+(.+)").find(body)?.groupValues?.get(1)?.trim() ?: "Imported userscript"
                    val match = Regex("//\\s*@match\\s+(.+)").find(body)?.groupValues?.get(1)?.trim() ?: "*"
                    val runAt = if (body.contains("@run-at document-start", ignoreCase = true)) {
                        PluginRunAt.DOCUMENT_START
                    } else PluginRunAt.DOCUMENT_END
                    BrowserPlugin(
                        id = "us_${System.currentTimeMillis()}",
                        name = name,
                        version = version,
                        author = "Userscript",
                        description = desc,
                        matchPattern = match,
                        runAt = runAt,
                        permissions = setOf(PluginPermission.DOM, PluginPermission.STORAGE, PluginPermission.UI_TOAST),
                        jsPayload = body,
                        enabled = true,
                        isBuiltIn = false
                    )
                }
                Result.success(plugin)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun pluginStorageGet(pluginId: String, key: String): String? {
        val f = File(pluginStorageDir, "${pluginId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.json")
        if (!f.exists()) return null
        return runCatching {
            val obj = JSONObject(f.readText())
            if (obj.has(key) && !obj.isNull(key)) obj.optString(key, "") else null
        }.getOrNull()
    }

    fun pluginStorageSet(pluginId: String, key: String, value: String) {
        val f = File(pluginStorageDir, "${pluginId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.json")
        val obj = if (f.exists()) runCatching { JSONObject(f.readText()) }.getOrElse { JSONObject() } else JSONObject()
        obj.put(key, value)
        f.writeText(obj.toString())
    }

    fun pluginStorageRemove(pluginId: String, key: String) {
        val f = File(pluginStorageDir, "${pluginId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.json")
        if (!f.exists()) return
        val obj = runCatching { JSONObject(f.readText()) }.getOrElse { return }
        obj.remove(key)
        f.writeText(obj.toString())
    }

    suspend fun downloadToLocal(url: String, suggestedName: String): Result<File> =
        withContext(Dispatchers.IO) {
            try {
                val safeName = suggestedName.ifBlank {
                    url.substringAfterLast('/').substringBefore('?').ifBlank { "download.bin" }
                }
                val dest = File(downloadsDir, safeName)
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    resp.body?.byteStream()?.use { inp ->
                        dest.outputStream().use { out -> inp.copyTo(out) }
                    } ?: error("Empty body")
                }
                Result.success(dest)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun defaultPlugins(): List<BrowserPlugin> = listOf(
        BrowserPlugin(
            id = "plg_pkg_detector",
            name = "Package Link & Quick Inspect",
            version = "2.0.0",
            author = "Hikaproj",
            description = "Detects .apk/.apks/.xapk/.apkm/.aab links via window.klyvo.page.info() and adds a 1-tap inspect action",
            matchPattern = "*",
            runAt = PluginRunAt.DOCUMENT_END,
            permissions = setOf(PluginPermission.DOM, PluginPermission.DOWNLOAD, PluginPermission.UI_TOAST),
            cssPayload = "a.klyvo-pkg-hit{outline:2px solid #0b57d0!important;border-radius:6px!important;padding:2px 6px!important;}",
            jsPayload = """
                var info = klyvo.page.info();
                if (info.packageLinks.length > 0) {
                  document.querySelectorAll('a[href]').forEach(function(a){
                    if(/\.(apk|apks|xapk|apkm|aab)(\?|$)/i.test(a.href)){ a.classList.add('klyvo-pkg-hit'); }
                  });
                  klyvo.ui.addFloatingButton('Inspect (' + info.packageLinks.length + ')', function(){
                    klyvo.pkg.inspectUrl(info.packageLinks[0]);
                  });
                  klyvo.ui.log('Found ' + info.packageLinks.length + ' package link(s)');
                }
            """.trimIndent(),
            enabled = true,
            isBuiltIn = true
        ),
        BrowserPlugin(
            id = "plg_dark_css",
            name = "Dark Surface CSS",
            version = "1.2.0",
            author = "Hikaproj",
            description = "Applies dark surface styles using cssPayload",
            matchPattern = "*",
            runAt = PluginRunAt.DOCUMENT_END,
            permissions = setOf(PluginPermission.DOM),
            cssPayload = "html,body{background:#12151a!important;color:#e3e6eb!important}a{color:#8ab4f8!important}",
            jsPayload = "klyvo.ui.log('Dark CSS applied');",
            enabled = false,
            isBuiltIn = true
        ),
        BrowserPlugin(
            id = "plg_ad_clean",
            name = "Overlay & Banner Cleaner",
            version = "1.1.0",
            author = "Hikaproj",
            description = "Removes common sticky ad banners and tracking frames",
            matchPattern = "*",
            runAt = PluginRunAt.DOCUMENT_END,
            permissions = setOf(PluginPermission.DOM),
            cssPayload = "[class*='ad-banner'],[id*='ad-container'],iframe[src*='doubleclick']{display:none!important;}",
            jsPayload = "klyvo.ui.log('Banner cleaner active');",
            enabled = true,
            isBuiltIn = true
        ),
        BrowserPlugin(
            id = "plg_visit_counter",
            name = "Host Visit Tracker (Storage API)",
            version = "1.0.0",
            author = "Hikaproj",
            description = "Uses klyvo.storage.get/set to count visits per host",
            matchPattern = "*",
            runAt = PluginRunAt.DOCUMENT_END,
            permissions = setOf(PluginPermission.STORAGE, PluginPermission.UI_TOAST),
            jsPayload = """
                var host = location.hostname || 'local';
                var prev = parseInt(klyvo.storage.get(host) || '0', 10) + 1;
                klyvo.storage.set(host, String(prev));
                klyvo.ui.log(host + ' visits: ' + prev);
            """.trimIndent(),
            enabled = false,
            isBuiltIn = true
        )
    )
}
