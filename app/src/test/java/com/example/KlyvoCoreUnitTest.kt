package com.example

import com.example.browser.PluginPermission
import com.example.browser.PluginRunAt
import com.example.browser.SearchEngineOption
import com.example.core.DataModuleId
import com.example.i18n.LanguageCatalog
import com.example.i18n.LocalizationEngine
import com.example.pkg.AppCategoryCatalog
import com.example.pkg.PackageFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KlyvoCoreUnitTest {
    @Test
    fun languageCatalog_hasOver100LanguagesWithJapaneseFirst() {
        assertTrue(LanguageCatalog.allLanguages.size >= 110)
        assertEquals("ja", LanguageCatalog.allLanguages.first().code)
    }

    @Test
    fun localization_allTwentyLanguagePacksHaveCompleteKeyParity() {
        val ja = LocalizationEngine.builtInTranslations["ja"]
            ?: error("Missing ja translations")
        assertTrue("Expected at least 200 keys in ja, got ${ja.size}", ja.size >= 200)
        val expectedCodes = listOf(
            "ja", "en", "zh-Hans", "zh-Hant", "ko",
            "es", "fr", "de", "pt", "ru", "it", "nl", "pl", "uk",
            "tr", "vi", "th", "id", "hi", "ar"
        )
        assertTrue(
            "Expected at least 20 built-in packs, got ${LocalizationEngine.builtInTranslations.size}",
            LocalizationEngine.builtInTranslations.size >= 20
        )
        for (code in expectedCodes) {
            val pack = LocalizationEngine.builtInTranslations[code]
                ?: error("Missing built-in translation pack: $code")
            assertEquals("Key parity mismatch in $code", ja.keys, pack.keys)
            assertTrue("Blank value in $code", pack.values.all { it.isNotBlank() })
        }
    }

    @Test
    fun categoryCatalog_includesAllAndroidCoreAndSubCategories() {
        val ids = AppCategoryCatalog.builtInCategories.map { it.id }.toSet()
        for (coreId in 0..8) {
            assertTrue("Missing core category $coreId", coreId in ids)
        }
        assertTrue(AppCategoryCatalog.builtInCategories.size >= 30)
    }

    @Test
    fun packageFormats_coverAllSixSpecifications() {
        assertEquals(6, PackageFormat.entries.size)
        assertTrue(PackageFormat.entries.all { it.containerSummary.isNotBlank() && it.manifestFormat.isNotBlank() })
    }

    @Test
    fun dataModuleDependencies_areDefined() {
        assertTrue(DataModuleId.SFTP_FAVORITES.dependsOn.contains(DataModuleId.SFTP_PRESETS))
        assertTrue(DataModuleId.PKG_WORKSPACE.dependsOn.contains(DataModuleId.SIGNING_KEYS))
        assertTrue(DataModuleId.CONTAINERS.dependsOn.contains(DataModuleId.PKG_WORKSPACE))
    }

    @Test
    fun browserDefaults_googleFirstAndPluginApiComplete() {
        assertEquals(SearchEngineOption.GOOGLE, SearchEngineOption.entries.first())
        assertEquals("https://www.google.com", SearchEngineOption.GOOGLE.homeUrl)
        assertTrue(PluginRunAt.entries.contains(PluginRunAt.DOCUMENT_START))
        assertTrue(PluginRunAt.entries.contains(PluginRunAt.DOCUMENT_END))
        assertTrue(PluginPermission.entries.size >= 6)
    }
}
