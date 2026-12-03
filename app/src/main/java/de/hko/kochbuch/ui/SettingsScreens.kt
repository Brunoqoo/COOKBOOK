package de.hko.kochbuch.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.BuildConfig
import de.hko.kochbuch.data.CategoryEntity
import de.hko.kochbuch.data.Settings
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(container: AppContainer, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val flow = remember { container.repository.observeCategories() }
    val categories by flow.collectAsState(initial = emptyList())
    var newName by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<CategoryEntity?>(null) }
    var deleting by remember { mutableStateOf<CategoryEntity?>(null) }

    fun add() {
        val name = newName.trim()
        if (name.isEmpty()) return
        newName = ""
        scope.launch { container.repository.addCategory(name) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Kategorien") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Row(
                    Modifier.padding(16.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newName, onValueChange = { newName = it },
                        label = { Text("Neue Kategorie") }, singleLine = true,
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { add() }),
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(onClick = { add() }, enabled = newName.isNotBlank()) {
                        Icon(Icons.Default.Add, "Hinzufügen")
                    }
                }
            }
            itemsIndexed(categories, key = { _, c -> c.id }) { index, c ->
                ListItem(
                    headlineContent = { Text(c.name) },
                    trailingContent = {
                        Row {
                            IconButton(
                                onClick = { scope.launch { container.repository.moveCategory(c, -1) } },
                                enabled = index > 0,
                            ) { Icon(Icons.Default.KeyboardArrowUp, "Nach oben") }
                            IconButton(
                                onClick = { scope.launch { container.repository.moveCategory(c, 1) } },
                                enabled = index < categories.lastIndex,
                            ) { Icon(Icons.Default.KeyboardArrowDown, "Nach unten") }
                            IconButton(onClick = { renaming = c }) { Icon(Icons.Default.Edit, "Umbenennen") }
                            IconButton(onClick = { deleting = c }) { Icon(Icons.Default.Delete, "Löschen") }
                        }
                    },
                )
                HorizontalDivider()
            }
        }
    }

    renaming?.let { c ->
        TextInputDialog(
            title = "Kategorie umbenennen",
            initial = c.name,
            confirmLabel = "Speichern",
            onDismiss = { renaming = null },
            onConfirm = { name ->
                renaming = null
                if (name.isNotBlank()) scope.launch { container.repository.renameCategory(c, name) }
            },
        )
    }
    deleting?.let { c ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("„${c.name}“ löschen?") },
            text = { Text("Die Rezepte bleiben erhalten, sie verlieren nur diese Kategorie.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch { container.repository.deleteCategory(c.id) }
                }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Abbrechen") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onImportPdfs: () -> Unit,
    onImportBrowser: () -> Unit,
    onManageCategories: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val storedKey by container.settings.apiKey.collectAsState(initial = "")
    val storedModel by container.settings.model.collectAsState(initial = Settings.DEFAULT_MODEL)
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(storedKey) { key = storedKey }
    LaunchedEffect(storedModel) { model = storedModel }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val result = runCatching { container.backup.export(uri) }
                busy = false
                snackbar.showSnackbar(
                    result.fold({ "$it Rezepte gesichert" }, { "Export fehlgeschlagen: ${it.message}" }),
                )
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val result = runCatching { container.backup.import(uri) }
                busy = false
                snackbar.showSnackbar(
                    result.fold(
                        { "${it.added} neu, ${it.updated} aktualisiert, ${it.skipped} unverändert" },
                        { "Import fehlgeschlagen: ${it.message}" },
                    ),
                )
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Einstellungen") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = onManageCategories, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Category, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text("Kategorien verwalten")
            }

            HorizontalDivider()
            Text("Sicherung", style = MaterialTheme.typography.titleMedium)
            Text(
                "Exportiert alle Rezepte mit Fotos als ZIP-Datei (Rezepte im schema.org-Format). " +
                    "Speichere sie z. B. in der Cloud oder auf dem PC.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val date = SimpleDateFormat("yyyy-MM-dd", Locale.GERMANY).format(Date())
                    exportLauncher.launch("Kochbuch-$date.zip")
                }, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Upload, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Exportieren")
                }
                OutlinedButton(onClick = {
                    importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed"))
                }, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("ZIP einlesen")
                }
            }

            HorizontalDivider()
            Text("Import", style = MaterialTheme.typography.titleMedium)
            Text(
                "Viele Rezepte auf einmal übernehmen. Schon vorhandene Rezepte werden übersprungen.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(onClick = onImportPdfs, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.PictureAsPdf, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text("PDF-Rezepte einlesen (mehrere)")
            }
            OutlinedButton(onClick = onImportBrowser, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Public, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text("Chefkoch-Kochbuch / Webseite sammeln")
            }

            HorizontalDivider()
            Text("KI-Erkennung (optional)", style = MaterialTheme.typography.titleMedium)
            Text(
                "Mit einem eigenen Claude-API-Schlüssel (console.anthropic.com) liest die App fotografierte Rezepte " +
                    "deutlich genauer aus, auch Handschrift. Kostet pro Scan etwa 1–3 Cent. " +
                    "Der Schlüssel bleibt nur auf diesem Handy.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text("Claude-API-Schlüssel") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Anzeigen")
                    }
                },
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text("Modell") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Standard: ${Settings.DEFAULT_MODEL}") },
            )
            Button(
                onClick = {
                    scope.launch {
                        container.settings.setApiKey(key)
                        container.settings.setModel(model.ifBlank { Settings.DEFAULT_MODEL })
                        snackbar.showSnackbar("Gespeichert")
                    }
                },
                enabled = key != storedKey || model != storedModel,
            ) { Text("Speichern") }

            HorizontalDivider()
            Spacer(Modifier.height(4.dp))
            Text(
                "Kochbuch ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
