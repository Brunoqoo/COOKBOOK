package de.hko.kochbuch.ui

import de.hko.kochbuch.R
import androidx.compose.ui.res.stringResource
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.importer.BatchImporter.Status
import de.hko.kochbuch.util.Links

/** Viele Links und/oder PDFs auf einmal einlesen – jedes wird ein eigenes Rezept. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchImportScreen(
    container: AppContainer,
    pickPdfOnStart: Boolean,
    onBack: () -> Unit,
    onOpenRecipe: (String) -> Unit,
    onSettings: () -> Unit,
    onBrowser: () -> Unit,
) {
    val context = LocalContext.current
    val batch = container.batch
    val items by batch.items.collectAsState()
    val running by batch.running.collectAsState()
    val aiAvailable by container.claude.available.collectAsState(initial = false)
    LaunchedEffect(Unit) { runCatching { container.claude.refreshServer() } }

    var linksText by remember { mutableStateOf("") }
    val pdfs = remember { mutableStateListOf<Pair<Uri, String>>() }
    var useAi by remember { mutableStateOf(false) }

    val pickPdfs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri ->
            if (pdfs.none { it.first == uri }) {
                pdfs += uri to (container.pdfImporter.fileName(uri) ?: "PDF")
            }
        }
    }

    var pickedOnStart by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val pending = container.pendingBatchPdfs.value
        container.pendingBatchPdfs.value = emptyList()
        if (pending.isNotEmpty()) {
            batch.clear()
            pending.forEach { pdfs += it to (container.pdfImporter.fileName(it) ?: "PDF") }
        } else if (pickPdfOnStart && !pickedOnStart && !running) {
            pickedOnStart = true
            batch.clear()
            pickPdfs.launch(arrayOf("application/pdf"))
        }
    }

    val links = Links.extractAll(linksText)
    val showForm = items.isEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.batch_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        if (showForm) {
            LazyColumn(
                Modifier.padding(padding).fillMaxSize().imePadding(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        stringResource(R.string.batch_help),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                item {
                    OutlinedTextField(
                        value = linksText,
                        onValueChange = { linksText = it },
                        label = { Text(stringResource(R.string.links)) },
                        placeholder = { Text(stringResource(R.string.links_hint)) },
                        minLines = 4,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = { Text(if (links.isEmpty()) stringResource(R.string.no_links) else stringResource(R.string.n_links, links.size)) },
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            Links.clipboardText(context)?.let { clip ->
                                linksText = if (linksText.isBlank()) clip else linksText + "\n" + clip
                            }
                        }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.ContentPaste, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.paste))
                        }
                        FilledTonalButton(onClick = { pickPdfs.launch(arrayOf("application/pdf")) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.PictureAsPdf, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.choose_pdfs))
                        }
                    }
                }
                item {
                    TextButton(onClick = onBrowser) {
                        Icon(Icons.Default.Public, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.collect_in_browser))
                    }
                }
                if (pdfs.isNotEmpty()) {
                    itemsIndexed(pdfs) { index, (_, name) ->
                        ListItem(
                            headlineContent = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingContent = { Icon(Icons.Default.PictureAsPdf, null) },
                            trailingContent = {
                                IconButton(onClick = { pdfs.removeAt(index) }) { Icon(Icons.Default.Close, stringResource(R.string.remove)) }
                            },
                        )
                    }
                }
                if (pdfs.isNotEmpty()) {
                    item {
                        Column {
                            Text(stringResource(R.string.pdf_recognition), style = MaterialTheme.typography.titleSmall)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { useAi = false }) {
                                RadioButton(selected = !useAi, onClick = { useAi = false })
                                Text(stringResource(R.string.on_phone_free))
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable(enabled = aiAvailable) { useAi = true },
                            ) {
                                RadioButton(selected = useAi, onClick = { useAi = true }, enabled = aiAvailable)
                                Text(if (aiAvailable) stringResource(R.string.with_ai) else stringResource(R.string.with_ai_needs_key))
                            }
                            if (!aiAvailable) {
                                TextButton(onClick = onSettings) { Text(stringResource(R.string.to_settings)) }
                            }
                        }
                    }
                }
                item {
                    val count = links.size + pdfs.size
                    Button(
                        onClick = { batch.start(links, pdfs.toList(), useAi) },
                        enabled = count > 0,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (count == 0) stringResource(R.string.import_plain) else stringResource(R.string.import_n, count)) }
                }
            }
        } else {
            val done = items.count { it.status == Status.DONE }
            val failed = items.count { it.status == Status.FAILED }
            val skipped = items.count { it.status == Status.SKIPPED }
            Column(Modifier.padding(padding).fillMaxSize()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (running) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(
                        stringResource(R.string.batch_progress, done, items.size) +
                            (if (skipped > 0) stringResource(R.string.batch_skipped, skipped) else "") +
                            (if (failed > 0) stringResource(R.string.batch_failed, failed) else ""),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (running) {
                        TextButton(onClick = { batch.cancel() }) { Text(stringResource(R.string.cancel)) }
                    } else {
                        TextButton(onClick = {
                            batch.clear()
                            linksText = ""
                            pdfs.clear()
                        }) { Text(stringResource(R.string.new_item)) }
                    }
                }
                HorizontalDivider()
                LazyColumn(Modifier.weight(1f)) {
                    items(items) { item ->
                        ListItem(
                            modifier = Modifier.clickable(enabled = item.recipeId != null) {
                                item.recipeId?.let(onOpenRecipe)
                            },
                            leadingContent = {
                                when (item.status) {
                                    Status.WAITING -> Icon(Icons.Default.HourglassEmpty, stringResource(R.string.st_waiting),
                                        tint = MaterialTheme.colorScheme.outline)
                                    Status.RUNNING -> CircularProgressIndicator(Modifier.size(22.dp))
                                    Status.DONE -> Icon(Icons.Default.CheckCircle, stringResource(R.string.st_done),
                                        tint = MaterialTheme.colorScheme.primary)
                                    Status.SKIPPED -> Icon(Icons.Default.Redo, stringResource(R.string.st_skipped),
                                        tint = MaterialTheme.colorScheme.outline)
                                    Status.FAILED -> Icon(Icons.Default.ErrorOutline, stringResource(R.string.st_error),
                                        tint = MaterialTheme.colorScheme.error)
                                }
                            },
                            headlineContent = {
                                Text(
                                    if (item.status == Status.DONE && item.message.isNotBlank()) item.message else item.label,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                )
                            },
                            supportingContent = {
                                val text = when (item.status) {
                                    Status.DONE -> item.label
                                    Status.FAILED, Status.SKIPPED -> item.message
                                    else -> ""
                                }
                                if (text.isNotEmpty()) {
                                    Text(
                                        text, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        color = if (item.status == Status.FAILED) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
