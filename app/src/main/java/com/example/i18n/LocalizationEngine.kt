package com.example.i18n

import android.content.Context
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

data class CustomLanguagePack(
    val code: String,
    val name: String,
    val sourceUrl: String,
    val strings: Map<String, String>
)

class LocalizationEngine(private val context: Context) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val prefFile = File(context.filesDir, "locale_pref.txt")
    private val customDir: File = File(context.filesDir, "custom_languages").apply { mkdirs() }

    private val _selectedPreference = MutableStateFlow(loadSavedPreference())
    val selectedPreference: StateFlow<String> = _selectedPreference.asStateFlow()

    private val _currentLanguageCode = MutableStateFlow(resolveEffectiveCode(_selectedPreference.value))
    val currentLanguageCode: StateFlow<String> = _currentLanguageCode.asStateFlow()

    private val _customPacks = MutableStateFlow<List<CustomLanguagePack>>(emptyList())
    val customPacks: StateFlow<List<CustomLanguagePack>> = _customPacks.asStateFlow()

    private val _availableLanguages = MutableStateFlow(computeAvailableLanguages())
    val availableLanguages: StateFlow<List<LanguageInfo>> = _availableLanguages.asStateFlow()

    init {
        loadBundledCustomLanguageAssets()
        loadSavedCustomLanguagePacks()
        _currentLanguageCode.value = resolveEffectiveCode(_selectedPreference.value)
    }

    private fun loadSavedPreference(): String {
        return try {
            if (prefFile.exists()) prefFile.readText().trim().ifBlank { "auto" } else "auto"
        } catch (_: Exception) {
            "auto"
        }
    }

    fun resolveSystemLanguageCode(): String {
        val loc = Locale.getDefault()
        val lang = loc.language.lowercase()
        val country = loc.country.uppercase()
        val script = loc.script
        val candidates = listOfNotNull(
            if (lang == "zh" && (script == "Hant" || country in listOf("TW", "HK", "MO"))) "zh-Hant" else null,
            if (lang == "zh") "zh-Hans" else null,
            if (lang == "pt" && country == "BR") "pt-BR" else null,
            if (country.isNotBlank()) "$lang-$country" else null,
            lang
        )
        val availableCodes = LanguageCatalog.allLanguages.map { it.code }.toSet()
        return candidates.firstOrNull { it in availableCodes } ?: "ja"
    }

    private fun resolveEffectiveCode(pref: String): String {
        val target = if (pref == "auto" || pref.isBlank()) resolveSystemLanguageCode() else pref
        val allowed = _availableLanguagesOrBase()
        return if (allowed.any { it.code == target }) target else allowed.first().code
    }

    private fun _availableLanguagesOrBase(): List<LanguageInfo> {
        val rawFilter = BuildConfig.INCLUDED_LANGUAGES.trim()
        return if (rawFilter.isBlank() || rawFilter.equals("all", ignoreCase = true)) {
            LanguageCatalog.allLanguages
        } else {
            val allowed = rawFilter.split(",").map { it.trim().lowercase() }.toSet()
            LanguageCatalog.allLanguages.filter { it.code.lowercase() in allowed }
                .ifEmpty { listOf(LanguageCatalog.allLanguages.first()) }
        }
    }

    private fun computeAvailableLanguages(): List<LanguageInfo> {
        val base = _availableLanguagesOrBase()
        val extra = _customPacks.value.map { pack ->
            LanguageInfo(
                code = pack.code,
                nativeName = pack.name,
                englishName = pack.name,
                japaneseName = pack.name
            )
        }
        return (base + extra).distinctBy { it.code }
    }

    fun setLanguage(codeOrAuto: String) {
        _selectedPreference.value = codeOrAuto
        runCatching { prefFile.writeText(codeOrAuto) }
        _currentLanguageCode.value = resolveEffectiveCode(codeOrAuto)
    }

    fun t(key: String): String {
        val lang = _currentLanguageCode.value
        val customPack = _customPacks.value.firstOrNull { it.code == lang }
        if (customPack != null && customPack.strings.containsKey(key)) {
            return customPack.strings[key] ?: key
        }
        val langMap = builtInTranslations[lang]
            ?: builtInTranslations[lang.substringBefore("-")]
        return langMap?.get(key)
            ?: builtInTranslations["ja"]?.get(key)
            ?: builtInTranslations["en"]?.get(key)
            ?: key
    }

    private fun loadBundledCustomLanguageAssets() {
        try {
            val assetFiles = context.assets.list("custom_languages") ?: emptyArray()
            val loaded = mutableListOf<CustomLanguagePack>()
            for (fileName in assetFiles) {
                if (fileName.endsWith(".json")) {
                    val jsonStr = context.assets.open("custom_languages/$fileName")
                        .bufferedReader().use { it.readText() }
                    parseCustomPackJson(jsonStr, "bundled://$fileName")?.let { loaded.add(it) }
                }
            }
            if (loaded.isNotEmpty()) {
                _customPacks.value = (_customPacks.value + loaded).distinctBy { it.code }
                _availableLanguages.value = computeAvailableLanguages()
            }
        } catch (_: Exception) {
        }
    }

    private fun loadSavedCustomLanguagePacks() {
        val loaded = mutableListOf<CustomLanguagePack>()
        customDir.listFiles()?.forEach { file ->
            if (file.extension == "json") {
                try {
                    val jsonStr = file.readText()
                    parseCustomPackJson(jsonStr, file.name)?.let { loaded.add(it) }
                } catch (_: Exception) {
                }
            }
        }
        if (loaded.isNotEmpty()) {
            _customPacks.value = (_customPacks.value + loaded).distinctBy { it.code }
            _availableLanguages.value = computeAvailableLanguages()
        }
    }

    suspend fun importLanguageFromUrls(urlsText: String): Result<List<CustomLanguagePack>> =
        withContext(Dispatchers.IO) {
            val urls = urlsText.lines()
                .flatMap { it.split(",") }
                .map { it.trim() }
                .filter { it.startsWith("http://") || it.startsWith("https://") }
            if (urls.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("No valid URLs provided"))
            }
            val imported = mutableListOf<CustomLanguagePack>()
            for (url in urls) {
                try {
                    val req = Request.Builder().url(url).build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        val body = resp.body?.string() ?: error("Empty response")
                        val pack = parseCustomPackJson(body, url)
                            ?: error("Invalid language JSON format")
                        val outFile = File(customDir, "${pack.code.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.json")
                        outFile.writeText(body)
                        imported.add(pack)
                    }
                } catch (e: Exception) {
                    return@withContext Result.failure(e)
                }
            }
            _customPacks.value = (_customPacks.value.filterNot { existing ->
                imported.any { it.code == existing.code }
            } + imported)
            _availableLanguages.value = computeAvailableLanguages()
            Result.success(imported)
        }

    fun clearCustomLanguagePacks() {
        customDir.listFiles()?.forEach { it.delete() }
        _customPacks.value = emptyList()
        loadBundledCustomLanguageAssets()
        _availableLanguages.value = computeAvailableLanguages()
        setLanguage("auto")
    }

    private fun parseCustomPackJson(jsonStr: String, sourceUrl: String): CustomLanguagePack? {
        val root = JSONObject(jsonStr)
        val stringsObj = root.optJSONObject("strings") ?: root
        val code = root.optString("code").ifBlank {
            "custom_${sourceUrl.hashCode().toUInt().toString(16)}"
        }
        val name = root.optString("name").ifBlank { code }
        val map = mutableMapOf<String, String>()
        val keys = stringsObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = stringsObj.optString(k)
            if (v.isNotEmpty() && k != "code" && k != "name") {
                map[k] = v
            }
        }
        return if (map.isEmpty()) null else CustomLanguagePack(code, name, sourceUrl, map)
    }

    private val builtInTranslations: Map<String, Map<String, String>> = mapOf(
        "ja" to mapOf(
            "nav_packages" to "パッケージ",
            "nav_webui" to "WebUI",
            "nav_tools" to "ツール",
            "nav_settings" to "設定",
            "common_close" to "閉じる",
            "common_cancel" to "キャンセル",
            "common_save" to "保存",
            "common_refresh" to "更新",
            "common_delete" to "削除",
            "common_open" to "開く",
            "common_back" to "戻る",
            "pkg_title" to "パッケージ管理・解析",
            "pkg_subtitle" to "APK / Multi-APK / AAB / APKS / XAPK / APKM の解析・編集・再署名",
            "pkg_tab_inspect" to "解析・編集",
            "pkg_installed_apps" to "導入済みアプリ",
            "pkg_specs_guide" to "6形式仕様",
            "pkg_pick_file" to "ファイル選択",
            "pkg_from_url" to "URLから取得",
            "pkg_edit_repack" to "マニフェスト・分類・再署名",
            "pkg_save_files" to "ファイルに保存",
            "pkg_share" to "共有",
            "pkg_root_install" to "Rootインストール",
            "pkg_extract" to "抽出",
            "pkg_search_apps" to "導入済みアプリを検索",
            "pkg_include_system" to "システムアプリを含める",
            "webui_title" to "WebUI & リモートサーバー",
            "webui_subtitle" to "LAN内やローカルからファイル転送・パッケージ送信・アプリ管理・テキスト共有を実行",
            "webui_start" to "Webサーバーを起動",
            "webui_stop" to "サーバーを停止",
            "webui_open_preview" to "内蔵プレビューを開く",
            "webui_hide_preview" to "プレビューを閉じる",
            "webui_bind_host" to "バインド範囲 / IP (0.0.0.0, LAN IP, 127.0.0.1)",
            "webui_port" to "ポート番号",
            "webui_pin" to "アクセスPIN (任意)",
            "webui_scope" to "共有フォルダ範囲",
            "webui_text_transfer" to "双方向テキスト・クリップボード転送",
            "webui_send_text" to "WebUIへ送信",
            "webui_logs" to "アクセスログ",
            "tools_title" to "システムツール",
            "tools_subtitle" to "ファイル管理・SFTP/FTP・ハードウェア情報・ベンチマーク・プラグイン対応ブラウザ",
            "tools_files_title" to "ファイル & SFTP / FTP",
            "tools_files_desc" to "全フォルダ閲覧・デュアルペイン・チェックサム・Windowsドライブ切替対応 SFTP/FTP",
            "tools_device_title" to "端末情報 & ベンチマーク",
            "tools_device_desc" to "CPU-Z 相当ハードウェア詳細・メーカーロゴ・5種ベンチマーク計測",
            "tools_browser_title" to "Webブラウザ & プラグイン",
            "tools_browser_desc" to "Google標準・マルチタブ・シークレット・完全版プラグインAPI (window.klyvo)",
            "files_explorer" to "ファイル",
            "files_sftp_ftp" to "SFTP / FTP",
            "device_cpuz" to "ハードウェア (CPU-Z)",
            "device_bench" to "ベンチマーク",
            "browser_title" to "ブラウザ & プラグイン",
            "browser_omnibox_hint" to "検索またはURLを入力 (Google)",
            "browser_plugins" to "プラグイン",
            "browser_bookmarks" to "ブックマーク",
            "browser_history" to "履歴",
            "settings_title" to "設定 & データ管理",
            "settings_subtitle" to "言語自動設定 (115+言語)・依存関係安全なバックアップ/削除・Root操作・ライセンス",
            "settings_lang" to "言語 (自動 / 115+)",
            "settings_lang_auto" to "システム自動設定",
            "settings_backup" to "データ・依存関係管理",
            "settings_root" to "Root 操作",
            "settings_about" to "ライセンス・情報"
        ),
        "en" to mapOf(
            "nav_packages" to "Packages",
            "nav_webui" to "WebUI",
            "nav_tools" to "Tools",
            "nav_settings" to "Settings",
            "common_close" to "Close",
            "common_cancel" to "Cancel",
            "common_save" to "Save",
            "common_refresh" to "Refresh",
            "common_delete" to "Delete",
            "common_open" to "Open",
            "common_back" to "Back",
            "pkg_title" to "Package Inspector & Builder",
            "pkg_subtitle" to "Inspect, edit manifest, repack, sign & extract APK / Multi-APK / AAB / APKS / XAPK / APKM",
            "pkg_tab_inspect" to "Inspect & Build",
            "pkg_installed_apps" to "Installed Apps",
            "pkg_specs_guide" to "Format Specs",
            "pkg_pick_file" to "Select File(s)",
            "pkg_from_url" to "Fetch URL",
            "pkg_edit_repack" to "Edit Manifest, Category & Repack",
            "pkg_save_files" to "Save via Files",
            "pkg_share" to "Share",
            "pkg_root_install" to "Root Install",
            "pkg_extract" to "Extract",
            "pkg_search_apps" to "Search installed apps",
            "pkg_include_system" to "Include system apps",
            "webui_title" to "WebUI & Remote Server",
            "webui_subtitle" to "Start configurable HTTP server for remote package push, file transfer, clipboard & app management",
            "webui_start" to "Start Web Server",
            "webui_stop" to "Stop Server",
            "webui_open_preview" to "Open WebUI Preview",
            "webui_hide_preview" to "Hide Preview",
            "webui_bind_host" to "Bind Interface / Scope (0.0.0.0, LAN IP, 127.0.0.1)",
            "webui_port" to "Port",
            "webui_pin" to "Optional PIN",
            "webui_scope" to "Shared Directory Scope",
            "webui_text_transfer" to "Bidirectional Text & Clipboard Transfer",
            "webui_send_text" to "Send to WebUI",
            "webui_logs" to "Request Log",
            "tools_title" to "System Tools",
            "tools_subtitle" to "File Explorer, SFTP/FTP, CPU-Z Hardware, Benchmarks, and Plugin Browser",
            "tools_files_title" to "Files & SFTP / FTP",
            "tools_files_desc" to "Dual-pane file manager, root browse, checksums, and Windows SFTP drive switcher",
            "tools_device_title" to "Hardware & Benchmarks",
            "tools_device_desc" to "CPU-Z hardware telemetry, brand logos, and 5-subsystem benchmarks",
            "tools_browser_title" to "Browser & Plugins",
            "tools_browser_desc" to "Google default, multi-tab, private tabs, and full window.klyvo plugin API",
            "files_explorer" to "Files",
            "files_sftp_ftp" to "SFTP / FTP",
            "device_cpuz" to "Hardware (CPU-Z)",
            "device_bench" to "Benchmarks",
            "browser_title" to "Browser & Plugins",
            "browser_omnibox_hint" to "Search Google or enter URL",
            "browser_plugins" to "Plugins",
            "browser_bookmarks" to "Bookmarks",
            "browser_history" to "History",
            "settings_title" to "Settings & Data",
            "settings_subtitle" to "Auto language (115+), dependency-safe backup/delete, root console & MIT license",
            "settings_lang" to "Languages (Auto / 115+)",
            "settings_lang_auto" to "System Auto",
            "settings_backup" to "Data & Dependencies",
            "settings_root" to "Root Tools",
            "settings_about" to "License & Info"
        ),
        "zh" to mapOf(
            "nav_packages" to "安装包",
            "nav_webui" to "WebUI",
            "nav_tools" to "工具",
            "nav_settings" to "设置",
            "pkg_title" to "安装包解析与构建",
            "pkg_tab_inspect" to "解析与构建",
            "pkg_installed_apps" to "已安装应用",
            "pkg_specs_guide" to "格式规范",
            "webui_title" to "WebUI 远程服务器",
            "webui_start" to "启动 Web 服务器",
            "webui_stop" to "停止服务器",
            "tools_title" to "系统工具",
            "tools_files_title" to "文件与 SFTP / FTP",
            "tools_device_title" to "硬件信息与基准测试",
            "tools_browser_title" to "浏览器与插件",
            "settings_title" to "设置与数据管理",
            "settings_lang" to "语言 (自动 / 115+)",
            "settings_lang_auto" to "跟随系统"
        ),
        "ko" to mapOf(
            "nav_packages" to "패키지",
            "nav_webui" to "WebUI",
            "nav_tools" to "도구",
            "nav_settings" to "설정",
            "pkg_title" to "패키지 분석 및 편집기",
            "webui_title" to "WebUI 및 원격 서버",
            "tools_title" to "시스템 도구",
            "settings_lang" to "언어 (자동 / 115+)",
            "settings_lang_auto" to "시스템 자동"
        ),
        "es" to mapOf(
            "nav_packages" to "Paquetes",
            "nav_webui" to "WebUI",
            "nav_tools" to "Herramientas",
            "nav_settings" to "Ajustes",
            "tools_title" to "Herramientas del sistema",
            "settings_lang" to "Idiomas (Auto / 115+)",
            "settings_lang_auto" to "Automático del sistema"
        ),
        "fr" to mapOf(
            "nav_packages" to "Paquets",
            "nav_webui" to "WebUI",
            "nav_tools" to "Outils",
            "nav_settings" to "Paramètres",
            "tools_title" to "Outils système",
            "settings_lang" to "Langues (Auto / 115+)",
            "settings_lang_auto" to "Automatique"
        ),
        "de" to mapOf(
            "nav_packages" to "Pakete",
            "nav_webui" to "WebUI",
            "nav_tools" to "Werkzeuge",
            "nav_settings" to "Einstellungen",
            "tools_title" to "Systemwerkzeuge",
            "settings_lang" to "Sprachen (Auto / 115+)",
            "settings_lang_auto" to "Systemstandard"
        ),
        "ar" to mapOf(
            "nav_packages" to "الحزم",
            "nav_webui" to "WebUI",
            "nav_tools" to "الأدوات",
            "nav_settings" to "الإعدادات",
            "tools_title" to "أدوات النظام",
            "settings_lang" to "اللغات (تلقائي / +115)",
            "settings_lang_auto" to "تلقائي"
        )
    )
}
