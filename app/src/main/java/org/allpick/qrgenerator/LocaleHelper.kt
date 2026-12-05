package org.allpick.qrgenerator

import android.content.Context
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.ConfigurationCompat
import androidx.core.os.LocaleListCompat

data class AppLanguage(
    val tag: String,
    val shortLabel: String,
    val displayName: String
)

object LocaleHelper {

    val SUPPORTED_LANGUAGES: List<AppLanguage> = listOf(
        AppLanguage(tag = "en", shortLabel = "EN", displayName = "English"),
        AppLanguage(tag = "ko", shortLabel = "KO", displayName = "한국어"),
        AppLanguage(tag = "zh", shortLabel = "中文", displayName = "中文 (简体)"),
        AppLanguage(tag = "ja", shortLabel = "日本語", displayName = "日本語"),
        AppLanguage(tag = "hi", shortLabel = "हिन्दी", displayName = "हिन्दी")
    )

    fun normalizeTag(rawTag: String?): String {
        val lower = rawTag?.trim()?.lowercase().orEmpty()
        return when {
            lower.startsWith("ko") -> "ko"
            lower.startsWith("zh") -> "zh"
            lower.startsWith("ja") -> "ja"
            lower.startsWith("hi") -> "hi"
            else -> "en"
        }
    }

    fun getCurrentLanguage(context: Context): AppLanguage {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        val rawTag = if (!appLocales.isEmpty) {
            appLocales[0]?.language
        } else {
            ConfigurationCompat.getLocales(context.resources.configuration)[0]?.language
        }
        val tag = normalizeTag(rawTag)
        return SUPPORTED_LANGUAGES.firstOrNull { it.tag == tag } ?: SUPPORTED_LANGUAGES.first()
    }

    fun getButtonLabel(context: Context): String {
        val lang = getCurrentLanguage(context)
        return "🌐 ${lang.shortLabel}"
    }

    fun applyLanguage(tag: String) {
        val normalized = normalizeTag(tag)
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(normalized))
    }

    fun showLanguageDialog(activity: AppCompatActivity) {
        val current = getCurrentLanguage(activity)
        val labels = SUPPORTED_LANGUAGES.map { it.displayName }.toTypedArray()
        val checkedIndex = SUPPORTED_LANGUAGES.indexOfFirst { it.tag == current.tag }.coerceAtLeast(0)

        AlertDialog.Builder(activity)
            .setTitle(R.string.lang_dialog_title)
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                dialog.dismiss()
                val chosen = SUPPORTED_LANGUAGES.getOrNull(which) ?: return@setSingleChoiceItems
                if (chosen.tag != current.tag) {
                    applyLanguage(chosen.tag)
                }
            }
            .setNegativeButton(R.string.action_close, null)
            .show()
    }
}
