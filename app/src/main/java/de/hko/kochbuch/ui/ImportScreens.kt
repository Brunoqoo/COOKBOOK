package de.hko.kochbuch.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.importer.PdfPages
import de.hko.kochbuch.util.Links
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportUrlScreen(
    container: AppContainer,
    initialUrl: String,
    onBack: () -> Unit,
    onImported: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var url by remember { mutableStateOf(Links.extract(initialUrl) ?: initialUrl) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun pasteFromClipboard(): Boolean {
        val text = Links.clipboardText(context) ?: return false
        url = Links.extract(text) ?: text.trim()
        error = null
        return true
    }

    fun start() {
        if (url.isBlank() || busy) return
        busy = true
        error = null
        scope.launch {
            val categories = container.repository.getCategories().map { it.name }
            runCatching { container.webImporter.import(url, categories) }
                .onSuccess {
                    container.pendingDraft.value = it
                    busy = false
                    onImported()
                }
                .onFailure {
                    busy = false
                    error = it.message ?: it.javaClass.simpleName
                }
        }
    }

    // Über "Teilen" gekommen: sofort loslegen
    var autoStarted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (initialUrl.isNotBlank() && !autoStarted) {
            autoStarted = true
            start()
        } else if (url.isBlank()) {
            // Link aus der Zwischenablage gleich übernehmen
            Links.clipboardText(context)?.let { Links.extract(it) }?.let { url = it }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Von Webseite importieren") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = url,
                onValueChange = { v ->
                    // Eingefügter Text mit Link drumherum ("Schau mal: https://…") -> nur den Link nehmen
                    url = if (v.length - url.length > 8) Links.extract(v) ?: v else v
                    error = null
                },
                label = { Text("Link zum Rezept") },
                placeholder = { Text("https://www.chefkoch.de/rezepte/…") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                maxLines = 3,
                keyboardActions = KeyboardActions(onGo = { start() }),
                trailingIcon = {
                    IconButton(onClick = {
                        if (!pasteFromClipboard()) error = "Die Zwischenablage ist leer"
                    }) {
                        Icon(Icons.Default.ContentPaste, "Einfügen")
                    }
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    if (!pasteFromClipboard()) error = "Die Zwischenablage ist leer"
                }, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.ContentPaste, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text("Einfügen")
                }
                Button(onClick = { start() }, enabled = !busy && url.isNotBlank(), modifier = Modifier.weight(1f)) {
                    Text("Importieren")
                }
            }
            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Rezept wird geladen …")
                }
            }
            error?.let { ErrorCard(it) }
            Spacer(Modifier.height(8.dp))
            Text(
                "Tipp: Im Browser oder in der Chefkoch-App auf „Teilen“ tippen und „Kochbuch“ wählen – " +
                    "dann wird das Rezept direkt importiert.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onScanned: () -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photos = remember { mutableStateListOf<Uri>() }
    var useAsImage by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val apiKey by container.settings.apiKey.collectAsState(initial = "")

    fun addPdf(uri: Uri) {
        busy = "PDF wird gelesen …"
        error = null
        scope.launch {
            runCatching { PdfPages.render(context, uri) }
                .onSuccess { pages ->
                    if (photos.isEmpty()) useAsImage = false // PDF-Seite ist meist kein schönes Rezeptbild
                    photos.addAll(pages)
                }
                .onFailure { error = it.message ?: "PDF konnte nicht gelesen werden" }
            busy = null
        }
    }

    LaunchedEffect(Unit) {
        photos.addAll(container.pendingScanImages.value)
        container.pendingScanImages.value = emptyList()
        container.pendingScanPdf.value?.let { pdf ->
            container.pendingScanPdf.value = null
            addPdf(pdf)
        }
    }

    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) addPdf(uri)
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(5)) { uris ->
        photos.addAll(uris)
        error = null
    }
    var cameraTarget by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        cameraTarget?.let { if (ok) photos.add(it) }
        error = null
    }

    fun run(useAi: Boolean) {
        if (photos.isEmpty()) return
        busy = if (useAi) "Claude liest das Rezept …" else "Text wird erkannt …"
        error = null
        scope.launch {
            val list = photos.toList()
            val result = runCatching {
                if (useAi) {
                    val categories = container.repository.getCategories().map { it.name }
                    container.claude.recipeFromImages(list, categories)
                } else {
                    container.ocr.scan(list)
                }
            }
            busy = null
            result.onSuccess { draft ->
                container.pendingDraft.value = draft.copy(imageUri = if (useAsImage) list.first() else null)
                onScanned()
            }.onFailure { error = it.message ?: it.javaClass.simpleName }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Foto oder PDF einlesen") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Fotografiere das Rezept (auch mehrere Seiten) oder wähle eine PDF. " +
                    "Danach kannst du alles im Editor prüfen und korrigieren.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = {
                    val uri = newCameraUri(context)
                    cameraTarget = uri
                    camera.launch(uri)
                }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.PhotoCamera, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Kamera")
                }
                FilledTonalButton(onClick = {
                    pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Image, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Galerie")
                }
                FilledTonalButton(onClick = { pickPdf.launch(arrayOf("application/pdf")) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.PictureAsPdf, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("PDF")
                }
            }
            if (photos.isEmpty() && busy != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(busy!!)
                }
            }

            if (photos.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(photos) { index, uri ->
                        Box(Modifier.size(110.dp, 150.dp).clip(MaterialTheme.shapes.medium)) {
                            AsyncImage(
                                model = uri, contentDescription = "Foto ${index + 1}",
                                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                            )
                            IconButton(
                                onClick = { photos.removeAt(index) },
                                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp)
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), MaterialTheme.shapes.small),
                            ) { Icon(Icons.Default.Close, "Entfernen", Modifier.size(18.dp)) }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = useAsImage, onCheckedChange = { useAsImage = it })
                    Text("Erstes Foto als Rezeptbild verwenden", style = MaterialTheme.typography.bodyMedium)
                }

                if (busy != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(busy!!)
                    }
                } else {
                    Button(onClick = { run(useAi = false) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.DocumentScanner, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Text("Auf dem Handy erkennen (kostenlos)")
                    }
                    if (apiKey.isNotBlank()) {
                        OutlinedButton(onClick = { run(useAi = true) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                            Text("Mit KI erkennen (genauer)")
                        }
                    } else {
                        TextButton(onClick = onSettings) {
                            Text("KI-Erkennung einrichten (Claude-API-Schlüssel) …")
                        }
                    }
                }
            }
            error?.let { ErrorCard(it) }
        }
    }
}

@Composable
fun ErrorCard(message: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(message, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
    }
}
