package de.hko.kochbuch.util

import android.content.ClipboardManager
import android.content.Context

object Links {
    private val urlRegex = Regex("https?://[^\\s\"'<>]+", RegexOption.IGNORE_CASE)
    private val bareDomain = Regex("^(www\\.)?[a-z0-9-]+(\\.[a-z0-9-]+)+(/\\S*)?$", RegexOption.IGNORE_CASE)

    /** Holt den ersten Link aus beliebigem Text ("Schau mal: https://… "), sonst null. */
    fun extract(text: String?): String? {
        if (text.isNullOrBlank()) return null
        urlRegex.find(text)?.let { return it.value.trimEnd('.', ',', ')', ']') }
        val t = text.trim()
        return if (bareDomain.matches(t)) t else null
    }

    /** Alle Links aus einem Text (z. B. eine eingefügte Liste). */
    fun extractAll(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        return urlRegex.findAll(text).map { it.value.trimEnd('.', ',', ')', ']') }.distinct().toList()
    }

    /**
     * Liest die Zwischenablage – auch wenn dort ein Link als URI statt als Text liegt
     * (so kopieren manche Apps, z. B. „Link kopieren“).
     */
    fun clipboardText(context: Context): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip ?: return null
        val parts = (0 until clip.itemCount).mapNotNull { i ->
            val item = clip.getItemAt(i)
            item.text?.toString() ?: item.uri?.toString() ?: item.coerceToText(context)?.toString()
        }
        return parts.joinToString("\n").ifBlank { null }
    }
}
