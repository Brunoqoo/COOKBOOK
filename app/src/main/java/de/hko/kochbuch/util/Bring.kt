package de.hko.kochbuch.util

import de.hko.kochbuch.util.AppText
import de.hko.kochbuch.R
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

object Bring {
    const val PACKAGE = "ch.publisheria.bring"

    fun isInstalled(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    }.getOrDefault(false)

    /**
     * Offizieller Bring-Import: Bring liest das Rezept selbst von der Webseite
     * und rechnet die Mengen auf die gewünschte Portionenzahl um.
     */
    fun importFromUrl(context: Context, recipeUrl: String, baseServings: Int, wantedServings: Int) {
        val uri = Uri.parse("https://api.getbring.com/rest/bringrecipes/deeplink").buildUpon()
            .appendQueryParameter("url", recipeUrl)
            .appendQueryParameter("source", "web")
            .appendQueryParameter("baseQuantity", baseServings.toString())
            .appendQueryParameter("requestedQuantity", wantedServings.toString())
            .build()
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Zutatenliste als Text an Bring (oder eine andere App) teilen. */
    fun shareList(context: Context, title: String, items: List<String>) {
        val text = items.joinToString("\n")
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(AppText.get(R.string.shopping_list), text))

        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(send, AppText.get(R.string.shopping_share_title)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
        Toast.makeText(context, AppText.get(R.string.list_in_clipboard), Toast.LENGTH_SHORT).show()
    }
}
