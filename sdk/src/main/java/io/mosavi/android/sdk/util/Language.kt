package io.mosavi.android.sdk.util

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.util.Language.Companion.MS_LANGUAGE_TAG
import io.mosavi.android.sdk.util.Language.Companion.RU_LANGUAGE_TAG
import io.mosavi.android.sdk.util.Language.Companion.TH_LANGUAGE_TAG
import java.util.Locale


data class Language(val name: String, val value: String) {

    companion object {
        internal const val RU_LANGUAGE_TAG = "ru"
        internal const val TH_LANGUAGE_TAG = "th"
        internal const val MS_LANGUAGE_TAG = "ms"

        private val language by lazy {
            val languages = mutableListOf<Language>()
            languages.add(LanguageType.ENGLISH.lan)
            languages.add(LanguageType.SIMPLIFIED_CHINESE.lan)
            languages.add(LanguageType.TRADITIONAL_CHINESE.lan)
            languages.add(LanguageType.JAPANESE.lan)
            languages.add(LanguageType.RUSSIAN.lan)
            languages.add(LanguageType.THAI.lan)
            languages.add(LanguageType.MALAY.lan)
            return@lazy languages
        }

        fun getLanguages(): List<Language> {
            return language
        }

        fun getCurrentLanguage(): Language {
            val local = Locale.getDefault()
            val systemLanguage = local.language
            val languageTag = if (systemLanguage.startsWith("zh")) {
                when (local.country) {
                    "CN" -> Locale.SIMPLIFIED_CHINESE.toLanguageTag()
                    "SG", "MO", "TW", "HK" -> Locale.TRADITIONAL_CHINESE.toLanguageTag()
                    else -> Locale.SIMPLIFIED_CHINESE.toLanguageTag()
                }
            } else if (systemLanguage.startsWith("en")) {
                Locale.US.toLanguageTag()
            } else if (systemLanguage.startsWith("ja")) {
                Locale.JAPAN.toLanguageTag()
            } else if (systemLanguage.startsWith("ru")) {
                RU_LANGUAGE_TAG
            } else if (systemLanguage.startsWith("th")) {
                TH_LANGUAGE_TAG
            }  else if (systemLanguage.startsWith("ms")) {
                MS_LANGUAGE_TAG
            } else {
                Locale.US.toLanguageTag()
            }
            getLanguages().forEach {
                if (it.value == languageTag) {
                    return it
                }
            }
            return Language("English", Locale.US.toLanguageTag())
        }

        fun find(value: String?): Language? {
            return getLanguages().find { it.value == value }
        }

        fun getExportLanguage(): String {
            val l = getCurrentLanguage().value
            var suffix = "en"
            when (l) {
                Locale.US.toLanguageTag() -> {
                    suffix = "en"
                }

                Locale.SIMPLIFIED_CHINESE.toLanguageTag() -> {
                    suffix = "zh-Hans"
                }

                Locale.TRADITIONAL_CHINESE.toLanguageTag() -> {
                    suffix = "zh-Hant"
                }

                Locale.JAPAN.toLanguageTag() -> {
                    suffix = "ja"
                }

                "ru" -> {
                    suffix = RU_LANGUAGE_TAG
                }

                "th" -> {
                    suffix = TH_LANGUAGE_TAG
                }

                "ms" -> {
                    suffix = MS_LANGUAGE_TAG
                }
            }
            return suffix
        }

        fun getTermsOfServiceUrl(): String {
            return "${MossSDK.BASE_URL}/termsofservice/${getExportLanguage()}"
        }
    }
}

enum class LanguageType(val lan: Language) {
    ENGLISH(Language("English", Locale.US.toLanguageTag())),
    SIMPLIFIED_CHINESE(Language("简体中文", Locale.SIMPLIFIED_CHINESE.toLanguageTag())),
    TRADITIONAL_CHINESE(Language("繁體中文", Locale.TRADITIONAL_CHINESE.toLanguageTag())),
    JAPANESE(Language("日本語", Locale.JAPAN.toLanguageTag())),
    RUSSIAN(Language("Русский", RU_LANGUAGE_TAG)),
    THAI(Language("ไทย", TH_LANGUAGE_TAG)),
    MALAY(Language("Bahasa Melayu", MS_LANGUAGE_TAG))
}