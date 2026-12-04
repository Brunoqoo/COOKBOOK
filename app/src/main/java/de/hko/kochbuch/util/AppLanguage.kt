package de.hko.kochbuch.util

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

/**
 * App-Sprache (unabhängig von der Handy-Sprache).
 * "" = wie das System, "de" = Deutsch, "en" = Englisch.
 * AppCompat speichert die Wahl selbst und setzt sie beim nächsten Start wieder.
 */
object AppLanguage {
    val options = listOf("", "de", "en")

    fun current(): String = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        .substringBefore(',').substringBefore('-')

    fun set(tag: String) {
        val list = if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
        AppCompatDelegate.setApplicationLocales(list)
    }

    /** Effektive Sprache für Texte außerhalb der Oberfläche (z. B. KI-Anweisungen). */
    fun effective(context: Context): String =
        current().ifEmpty { context.resources.configuration.locales[0].language }
}

/**
 * Texte für Code ohne Bildschirm (Fehlermeldungen beim Import usw.) –
 * in der gewählten App-Sprache.
 */
object AppText {
    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
    }

    private fun localized(): Context {
        val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (tags.isEmpty()) return app
        val config = Configuration(app.resources.configuration)
        config.setLocales(LocaleList.forLanguageTags(tags))
        return app.createConfigurationContext(config)
    }

    fun get(@StringRes id: Int, vararg args: Any): String = localized().getString(id, *args)
}
