package com.example.pkg

import android.content.Context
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

data class AppCategoryItem(
    val id: Int,
    val constantName: String,
    val labelEn: String,
    val labelJa: String,
    val minApi: Int,
    val group: String,
    val description: String
)

class AppCategoryCatalog(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val cacheFile = File(context.filesDir, "app_categories_cache.json")

    private val _categories = MutableStateFlow(builtInCategories)
    val categories: StateFlow<List<AppCategoryItem>> = _categories.asStateFlow()

    init {
        loadCachedRemoteCategories()
    }

    fun findById(id: Int?): AppCategoryItem? =
        if (id == null) null else _categories.value.firstOrNull { it.id == id }

    private fun loadCachedRemoteCategories() {
        if (!cacheFile.exists()) return
        try {
            val parsed = parseJsonArray(cacheFile.readText())
            if (parsed.isNotEmpty()) {
                _categories.value = mergeCategories(builtInCategories, parsed)
            }
        } catch (_: Exception) {
        }
    }

    suspend fun fetchFromUrl(url: String): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(url.trim()).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string() ?: error("Empty body")
                val parsed = parseJsonArray(body)
                if (parsed.isEmpty()) error("No valid category entries found")
                cacheFile.writeText(body)
                _categories.value = mergeCategories(builtInCategories, parsed)
                Result.success(parsed.size)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun addCustomCategory(item: AppCategoryItem) {
        _categories.value = mergeCategories(_categories.value, listOf(item))
    }

    private fun mergeCategories(
        base: List<AppCategoryItem>,
        extra: List<AppCategoryItem>
    ): List<AppCategoryItem> {
        val byKey = linkedMapOf<String, AppCategoryItem>()
        base.forEach { byKey["${it.id}:${it.constantName}"] = it }
        extra.forEach { byKey["${it.id}:${it.constantName}"] = it }
        return byKey.values.toList()
    }

    private fun parseJsonArray(raw: String): List<AppCategoryItem> {
        val trimmed = raw.trim()
        val arr = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val obj = JSONObject(trimmed)
            obj.optJSONArray("categories") ?: JSONArray()
        }
        val list = mutableListOf<AppCategoryItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(
                AppCategoryItem(
                    id = o.optInt("id", -1),
                    constantName = o.optString("constant", "CUSTOM_${i}"),
                    labelEn = o.optString("label_en", o.optString("name", "Custom")),
                    labelJa = o.optString("label_ja", o.optString("label_en", "カスタム")),
                    minApi = o.optInt("min_api", 24),
                    group = o.optString("group", "Custom"),
                    description = o.optString("description", "")
                )
            )
        }
        return list
    }

    companion object {
        // Complete Android android:appCategory constants (API 26–37) + Play/AOSP sub-classifications (API 24+)
        val builtInCategories: List<AppCategoryItem> = listOf(
            AppCategoryItem(-1, "CATEGORY_UNDEFINED", "Undefined", "未設定", 26, "Core AOSP", "Default unspecified category"),
            AppCategoryItem(0, "CATEGORY_GAME", "Games", "ゲーム", 26, "Core AOSP", "android:appCategory=\"game\" (API 26+)"),
            AppCategoryItem(1, "CATEGORY_AUDIO", "Audio & Music", "オーディオ・音楽", 26, "Core AOSP", "android:appCategory=\"audio\" (API 26+)"),
            AppCategoryItem(2, "CATEGORY_VIDEO", "Video & Streaming", "動画・ストリーミング", 26, "Core AOSP", "android:appCategory=\"video\" (API 26+)"),
            AppCategoryItem(3, "CATEGORY_IMAGE", "Images & Photo", "画像・写真", 26, "Core AOSP", "android:appCategory=\"image\" (API 26+)"),
            AppCategoryItem(4, "CATEGORY_SOCIAL", "Social & Communication", "ソーシャル・SNS", 26, "Core AOSP", "android:appCategory=\"social\" (API 26+)"),
            AppCategoryItem(5, "CATEGORY_NEWS", "News & Magazines", "ニュース・雑誌", 26, "Core AOSP", "android:appCategory=\"news\" (API 26+)"),
            AppCategoryItem(6, "CATEGORY_MAPS", "Maps & Navigation", "地図・ナビゲーション", 26, "Core AOSP", "android:appCategory=\"maps\" (API 26+)"),
            AppCategoryItem(7, "CATEGORY_PRODUCTIVITY", "Productivity & Tools", "仕事効率化・ツール", 26, "Core AOSP", "android:appCategory=\"productivity\" (API 26+)"),
            AppCategoryItem(8, "CATEGORY_ACCESSIBILITY", "Accessibility", "ユーザー補助", 31, "Core AOSP", "android:appCategory=\"accessibility\" (API 31+, Android 12+)"),
            // Detailed Android sub-categories stored in meta-data / manifest tags (API 24–37 compatible)
            AppCategoryItem(100, "SUB_GAME_ACTION", "Game: Action", "ゲーム: アクション", 24, "Game Genres", "Action & fast-paced combat"),
            AppCategoryItem(101, "SUB_GAME_ADVENTURE", "Game: Adventure", "ゲーム: アドベンチャー", 24, "Game Genres", "Story-driven adventure"),
            AppCategoryItem(102, "SUB_GAME_ARCADE", "Game: Arcade", "ゲーム: アーケード", 24, "Game Genres", "Arcade score-attack"),
            AppCategoryItem(103, "SUB_GAME_BOARD", "Game: Board", "ゲーム: ボード", 24, "Game Genres", "Tabletop & board games"),
            AppCategoryItem(104, "SUB_GAME_CARD", "Game: Card", "ゲーム: カード", 24, "Game Genres", "Card & deckbuilder"),
            AppCategoryItem(105, "SUB_GAME_CASUAL", "Game: Casual", "ゲーム: カジュアル", 24, "Game Genres", "Pick-up-and-play"),
            AppCategoryItem(106, "SUB_GAME_EDUCATIONAL", "Game: Educational", "ゲーム: 教育", 24, "Game Genres", "Learning games"),
            AppCategoryItem(107, "SUB_GAME_MUSIC", "Game: Music & Rhythm", "ゲーム: 音楽・リズム", 24, "Game Genres", "Rhythm games"),
            AppCategoryItem(108, "SUB_GAME_PUZZLE", "Game: Puzzle", "ゲーム: パズル", 24, "Game Genres", "Logic & puzzle"),
            AppCategoryItem(109, "SUB_GAME_RACING", "Game: Racing", "ゲーム: レーシング", 24, "Game Genres", "Driving & racing"),
            AppCategoryItem(110, "SUB_GAME_RPG", "Game: Role Playing", "ゲーム: RPG", 24, "Game Genres", "Role-playing games"),
            AppCategoryItem(111, "SUB_GAME_SIMULATION", "Game: Simulation", "ゲーム: シミュレーション", 24, "Game Genres", "Simulators"),
            AppCategoryItem(112, "SUB_GAME_SPORTS", "Game: Sports", "ゲーム: スポーツ", 24, "Game Genres", "Sports titles"),
            AppCategoryItem(113, "SUB_GAME_STRATEGY", "Game: Strategy", "ゲーム: ストラテジー", 24, "Game Genres", "Tactics & strategy"),
            AppCategoryItem(114, "SUB_GAME_TRIVIA", "Game: Trivia", "ゲーム: クイズ", 24, "Game Genres", "Trivia & quiz"),
            AppCategoryItem(115, "SUB_GAME_WORD", "Game: Word", "ゲーム: 言葉", 24, "Game Genres", "Word puzzles"),
            AppCategoryItem(200, "SUB_APP_TOOLS", "App: System & Utilities", "アプリ: ツール・ユーティリティ", 24, "App Genres", "System utilities & device tools"),
            AppCategoryItem(201, "SUB_APP_COMMUNICATION", "App: Communication", "アプリ: 通信・メッセージ", 24, "App Genres", "Messaging, VoIP, browsers"),
            AppCategoryItem(202, "SUB_APP_DEV_TOOLS", "App: Developer Tools", "アプリ: 開発者向け", 24, "App Genres", "Debugging, SDK, package tools"),
            AppCategoryItem(203, "SUB_APP_EDUCATION", "App: Education", "アプリ: 教育・学習", 24, "App Genres", "Study & reference"),
            AppCategoryItem(204, "SUB_APP_ENTERTAINMENT", "App: Entertainment", "アプリ: エンタメ", 24, "App Genres", "Media & entertainment"),
            AppCategoryItem(205, "SUB_APP_FINANCE", "App: Finance", "アプリ: ファイナンス", 24, "App Genres", "Accounting & budgeting"),
            AppCategoryItem(206, "SUB_APP_HEALTH", "App: Health & Fitness", "アプリ: 健康・フィットネス", 24, "App Genres", "Fitness & wellness"),
            AppCategoryItem(207, "SUB_APP_BOOKS", "App: Books & Reference", "アプリ: 書籍・参考書", 24, "App Genres", "E-books & dictionaries"),
            AppCategoryItem(208, "SUB_APP_PERSONALIZATION", "App: Personalization", "アプリ: カスタマイズ", 24, "App Genres", "Launchers, icons, wallpapers"),
            AppCategoryItem(209, "SUB_APP_PHOTOGRAPHY", "App: Photography", "アプリ: 写真・カメラ", 24, "App Genres", "Camera & photo editors"),
            AppCategoryItem(210, "SUB_APP_SHOPPING", "App: Shopping", "アプリ: ショッピング", 24, "App Genres", "E-commerce"),
            AppCategoryItem(211, "SUB_APP_TRAVEL", "App: Travel & Local", "アプリ: 旅行・地域", 24, "App Genres", "Transit & travel"),
            AppCategoryItem(212, "SUB_APP_WEATHER", "App: Weather", "アプリ: 天気", 24, "App Genres", "Weather forecast"),
            AppCategoryItem(213, "SUB_APP_BUSINESS", "App: Business", "アプリ: ビジネス", 24, "App Genres", "Enterprise & office"),
            AppCategoryItem(214, "SUB_APP_LIFESTYLE", "App: Lifestyle", "アプリ: ライフスタイル", 24, "App Genres", "Daily life utilities"),
            AppCategoryItem(300, "FORM_FACTOR_AUTO", "Platform: Android Auto", "プラットフォーム: Android Auto", 24, "Form Factors", "Car dashboard apps"),
            AppCategoryItem(301, "FORM_FACTOR_TV", "Platform: Android TV / Google TV", "プラットフォーム: Android TV", 24, "Form Factors", "Leanback TV interface"),
            AppCategoryItem(302, "FORM_FACTOR_WEAR", "Platform: Wear OS", "プラットフォーム: Wear OS", 24, "Form Factors", "Smartwatch apps"),
            AppCategoryItem(303, "FORM_FACTOR_XR", "Platform: Android XR / Large Screen", "プラットフォーム: 大画面 / XR", 34, "Form Factors", "Foldables, tablets & spatial UI")
        )
    }
}
