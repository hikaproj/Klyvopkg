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
        val fallback = if (lang.startsWith("ja")) builtInTranslations["ja"] else builtInTranslations["en"]
        return langMap?.get(key)
            ?: fallback?.get(key)
            ?: builtInTranslations["en"]?.get(key)
            ?: key
    }

    fun isJapanese(): Boolean = _currentLanguageCode.value.startsWith("ja")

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

    companion object {
        private val baseTranslations: Map<String, Map<String, String>> =
            TranslationPacksEastAsia.packs +
                TranslationPacksEurope.packs +
                TranslationPacksGlobal.packs

        private val extendedTranslations: Map<String, Map<String, String>> =
            TranslationPacksExtendedPartA.packs +
                TranslationPacksExtendedPartB.packs

        val builtInTranslations: Map<String, Map<String, String>> =
            baseTranslations.mapValues { (code, base) ->
                base + (extendedTranslations[code] ?: emptyMap())
            }
    }
}
