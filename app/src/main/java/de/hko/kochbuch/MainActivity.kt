package de.hko.kochbuch

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import de.hko.kochbuch.ui.AppNavigation
import de.hko.kochbuch.ui.KochbuchTheme
import de.hko.kochbuch.util.Links

class MainActivity : AppCompatActivity() {

    private val container get() = (application as KochbuchApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            KochbuchTheme {
                AppNavigation(container)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            de.hko.kochbuch.sharing.SharedRecipesWorker.ACTION_OPEN_SHARED ->
                container.incoming.value = Incoming.OpenShared
            Intent.ACTION_SEND -> {
                when {
                    intent.type?.startsWith("image/") == true ->
                        streamUri(intent)?.let { container.incoming.value = Incoming.Images(listOf(it)) }
                    intent.type == "application/pdf" ->
                        streamUri(intent)?.let { container.incoming.value = Incoming.Pdfs(listOf(it)) }
                    else -> {
                        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                            ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                        Links.extract(text)?.let { container.incoming.value = Incoming.Link(it) }
                    }
                }
            }
            Intent.ACTION_VIEW -> {
                val data = intent.data
                if (data != null && (intent.type ?: contentResolver.getType(data)) == "application/pdf") {
                    container.incoming.value = Incoming.Pdfs(listOf(data))
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = streamUris(intent)
                if (uris.isNotEmpty()) {
                    container.incoming.value =
                        if (intent.type == "application/pdf") Incoming.Pdfs(uris) else Incoming.Images(uris)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun streamUri(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

    @Suppress("DEPRECATION")
    private fun streamUris(intent: Intent): List<Uri> =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }
}
