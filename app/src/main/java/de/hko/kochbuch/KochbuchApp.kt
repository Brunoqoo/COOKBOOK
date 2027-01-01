package de.hko.kochbuch

import android.app.Application
import android.net.Uri
import de.hko.kochbuch.data.ImageStore
import de.hko.kochbuch.data.KochbuchDatabase
import de.hko.kochbuch.data.RecipeDraft
import de.hko.kochbuch.data.RecipeRepository
import de.hko.kochbuch.data.Settings
import de.hko.kochbuch.importer.BackupManager
import de.hko.kochbuch.importer.ClaudeClient
import de.hko.kochbuch.importer.BatchImporter
import de.hko.kochbuch.importer.OcrScanner
import de.hko.kochbuch.importer.PdfImporter
import de.hko.kochbuch.importer.WebImporter
import de.hko.kochbuch.importer.WebViewFetcher
import de.hko.kochbuch.sharing.PocketBaseClient
import de.hko.kochbuch.sharing.SharingManager
import de.hko.kochbuch.util.AppText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Etwas, das von außen in die App kommt (Teilen-Menü). */
sealed interface Incoming {
    data class Link(val url: String) : Incoming
    data class Images(val uris: List<Uri>) : Incoming
    data class Pdfs(val uris: List<Uri>) : Incoming
    /** Benachrichtigung "neue geteilte Rezepte" angetippt */
    data object OpenShared : Incoming
}

class AppContainer(app: Application) {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val db = KochbuchDatabase.create(app)
    val images = ImageStore(app, http)
    val repository = RecipeRepository(db, images)
    val settings = Settings(app)
    val claude = ClaudeClient(app, http, settings)
    val webImporter = WebImporter(http, claude, WebViewFetcher(app))
    val ocr = OcrScanner(app)
    val pdfImporter = PdfImporter(app, ocr, claude)
    val translator = de.hko.kochbuch.importer.RecipeTranslator(app, claude)

    /** Läuft unabhängig von Bildschirmen (z. B. Sammel-Import) */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val batch = BatchImporter(appScope, repository, webImporter, pdfImporter)
    val sharing = SharingManager(app, db, repository, PocketBaseClient(http), appScope)
    val backup = BackupManager(app, repository)

    /** Entwurf, der an den Editor übergeben wird (nach Import/Scan). */
    val pendingDraft = MutableStateFlow<RecipeDraft?>(null)

    /** Fotos, die an den Scan-Bildschirm übergeben werden. */
    val pendingScanImages = MutableStateFlow<List<Uri>>(emptyList())

    /** PDFs, die an den Sammel-Import übergeben werden. */
    val pendingBatchPdfs = MutableStateFlow<List<Uri>>(emptyList())

    /** Geteilter Link/Fotos, auf die die Navigation reagiert. */
    val incoming = MutableStateFlow<Incoming?>(null)
}

class KochbuchApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        AppText.init(this)
        container = AppContainer(this)
        // Offene Uploads geteilter Rezepte nachholen
        container.sharing.syncInBackground()
        container.sharing.checkUpdatesInBackground(force = true)
        // Gemeinsamer Claude-Key auf dem Server?
        container.claude.serverAccess = { container.sharing.serverAccess() }
        // Früher eingetragene eigene Keys werden nicht mehr gebraucht – vom Gerät löschen
        container.appScope.launch { runCatching { container.settings.setApiKey("") } }
        container.appScope.launch { runCatching { container.claude.refreshServer(force = true) } }
        // Regelmäßig nach neuen geteilten Rezepten schauen (Benachrichtigung)
        de.hko.kochbuch.sharing.SharedRecipesWorker.schedule(this)
    }
}
