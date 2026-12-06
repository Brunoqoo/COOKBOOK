package de.hko.kochbuch.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.R
import de.hko.kochbuch.domain.SourceGroups
import de.hko.kochbuch.util.Links
import kotlinx.coroutines.launch

/**
 * Selbst eingetragene Quellen (Kochbücher usw.) umbenennen und zusammenlegen.
 * Weblinks sind ausgenommen – die werden automatisch nach Webseite gruppiert.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcesScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val flow = remember { container.repository.observeRecipes() }
    val recipes by flow.collectAsState(initial = emptyList())

    // Name -> Anzahl Rezepte, meiste zuerst
    val sources = remember(recipes) {
        recipes.mapNotNull { it.recipe.sourceUrl }
            .filter { !Links.isWebUrl(it) }
            .map { Links.sourceName(it) }
            .filter { it.isNotEmpty() }
            .groupingBy { it }.eachCount()
            .entries.sortedWith(compareBy({ -it.value }, { it.key.lowercase() }))
            .map { it.key to it.value }
    }
    val counts = remember(sources) { sources.toMap() }
    val suggestions = remember(sources) { SourceGroups.groups(sources.map { it.first }) }

    val selected = remember { mutableStateListOf<String>() }
    var mergeNames by remember { mutableStateOf<List<String>?>(null) }
    var renameName by remember { mutableStateOf<String?>(null) }

    fun apply(oldNames: List<String>, newName: String) {
        scope.launch {
            val changed = container.repository.renameSources(oldNames, newName)
            selected.clear()
            snackbar.showSnackbar(context.getString(R.string.sources_changed, changed))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sources_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
        bottomBar = {
            if (selected.size >= 2) {
                Surface(tonalElevation = 3.dp) {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { selected.clear() }) { Text(stringResource(R.string.cancel)) }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { mergeNames = selected.toList() }) {
                            Icon(Icons.AutoMirrored.Filled.MergeType, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.sources_merge_n, selected.size))
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (sources.isEmpty()) {
            EmptyState(stringResource(R.string.sources_empty_title), stringResource(R.string.sources_empty_text))
            return@Scaffold
        }
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (suggestions.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.sources_similar),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                    )
                }
                items(suggestions) { group ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            group.forEach { name ->
                                Text(
                                    "$name  (${counts[name] ?: 0})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.size(8.dp))
                            FilledTonalButton(onClick = { mergeNames = group }) {
                                Icon(Icons.AutoMirrored.Filled.MergeType, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.sources_merge))
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.sources_all_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                )
            }
            items(sources, key = { it.first }) { (name, count) ->
                val checked = name in selected
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { if (checked) selected.remove(name) else selected.add(name) }
                        .padding(start = 4.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = { if (it) selected.add(name) else selected.remove(name) })
                    Column(Modifier.weight(1f)) {
                        Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (count == 1) stringResource(R.string.sources_count_one) else stringResource(R.string.sources_count, count),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { renameName = name }) {
                        Icon(Icons.Default.Edit, stringResource(R.string.rename))
                    }
                }
                HorizontalDivider(Modifier.padding(start = 56.dp))
            }
        }
    }

    mergeNames?.let { names ->
        MergeDialog(
            names = names,
            counts = counts,
            onDismiss = { mergeNames = null },
            onConfirm = { target ->
                mergeNames = null
                apply(names, target)
            },
        )
    }

    renameName?.let { name ->
        TextInputDialog(
            title = stringResource(R.string.sources_rename_title),
            initial = name,
            confirmLabel = stringResource(R.string.save),
            onDismiss = { renameName = null },
            onConfirm = { newName ->
                renameName = null
                if (newName.isNotBlank() && newName != name) apply(listOf(name), newName)
            },
        )
    }
}

@Composable
private fun MergeDialog(
    names: List<String>,
    counts: Map<String, Int>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    // Vorauswahl: die Schreibweise mit den meisten Rezepten
    val best = names.maxByOrNull { counts[it] ?: 0 } ?: names.first()
    var choice by remember { mutableStateOf(best) }
    var custom by remember { mutableStateOf("") }
    var useCustom by remember { mutableStateOf(false) }
    val total = names.sumOf { counts[it] ?: 0 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sources_merge_title)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.sources_merge_text, total),
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.size(8.dp))
                names.forEach { name ->
                    Row(
                        Modifier.fillMaxWidth().clickable { choice = name; useCustom = false },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = !useCustom && choice == name, onClick = { choice = name; useCustom = false })
                        Text("$name  (${counts[name] ?: 0})", maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clickable { useCustom = true },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = useCustom, onClick = { useCustom = true })
                    OutlinedTextField(
                        value = custom,
                        onValueChange = { custom = it; useCustom = true },
                        placeholder = { Text(stringResource(R.string.sources_other_name)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            val target = if (useCustom) custom.trim() else choice
            TextButton(onClick = { onConfirm(target) }, enabled = target.isNotEmpty()) {
                Text(stringResource(R.string.sources_merge))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
