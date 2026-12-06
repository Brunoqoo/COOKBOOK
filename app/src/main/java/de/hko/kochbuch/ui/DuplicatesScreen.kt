package de.hko.kochbuch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.R
import de.hko.kochbuch.data.RecipeWithCategories
import de.hko.kochbuch.domain.DuplicateFinder
import de.hko.kochbuch.util.Links
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Vermutliche Dopplungen nacheinander prüfen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesScreen(container: AppContainer, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val recipesFlow = remember { container.repository.observeRecipes() }
    val recipes by recipesFlow.collectAsState(initial = null)
    val ignored by container.settings.ignoredDuplicates.collectAsState(initial = null)
    val pairs by produceState<List<DuplicateFinder.Pair>?>(null, recipes, ignored) {
        val list = recipes
        val ign = ignored
        value = if (list == null || ign == null) null
        else withContext(Dispatchers.Default) { container.repository.findDuplicates(list, ign) }
    }
    var confirmDelete by remember { mutableStateOf<RecipeWithCategories?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.dup_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        val byId = remember(recipes) { recipes.orEmpty().associateBy { it.recipe.id } }
        val current = pairs?.firstOrNull { it.a in byId && it.b in byId }
        when {
            pairs == null -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            current == null -> Box(Modifier.padding(padding)) {
                EmptyState(stringResource(R.string.dup_none_title), stringResource(R.string.dup_none_text))
            }
            else -> {
                val a = byId.getValue(current.a)
                val b = byId.getValue(current.b)
                Column(
                    Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())
                        .navigationBarsPadding().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(R.string.dup_count, pairs!!.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.medium) {
                        Text(
                            when (current.reason) {
                                DuplicateFinder.Reason.SAME_LINK -> stringResource(R.string.dup_reason_link)
                                DuplicateFinder.Reason.SAME_TITLE -> stringResource(R.string.dup_reason_title)
                                DuplicateFinder.Reason.SIMILAR -> stringResource(R.string.dup_reason_similar, current.ingredientOverlap)
                            },
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DuplicateCard(container, a, Modifier.weight(1f), onOpen = { onOpen(a.recipe.id) }, onKeep = { confirmDelete = b })
                        DuplicateCard(container, b, Modifier.weight(1f), onOpen = { onOpen(b.recipe.id) }, onKeep = { confirmDelete = a })
                    }
                    OutlinedButton(
                        onClick = { scope.launch { container.settings.ignoreDuplicate(current.key) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.dup_keep_both)) }
                    Text(
                        stringResource(R.string.dup_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    confirmDelete?.let { victim ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.delete_recipe_title)) },
            text = { Text(stringResource(R.string.dup_delete_text, victim.recipe.title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    scope.launch { container.repository.deleteRecipe(victim.recipe.id) }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun DuplicateCard(
    container: AppContainer,
    item: RecipeWithCategories,
    modifier: Modifier,
    onOpen: () -> Unit,
    onKeep: () -> Unit,
) {
    val r = item.recipe
    Card(modifier) {
        Column {
            Box(
                Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(onClick = onOpen),
                contentAlignment = Alignment.Center,
            ) {
                if (r.imageFile != null) {
                    AsyncImage(container.images.file(r.imageFile), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(Icons.Default.Restaurant, null, Modifier.size(36.dp))
                }
            }
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val source = Links.sourceName(r.sourceUrl)
                if (source.isNotEmpty()) Info(source)
                if (item.categories.isNotEmpty()) Info(item.categories.joinToString(" · ") { it.name })
                Info(stringResource(R.string.dup_stats, r.ingredients.size, r.steps.size))
                Info(stringResource(R.string.dup_created, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(r.createdAt))))
                if (r.favorite) Info("★ " + stringResource(R.string.favorite))
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                TextButton(onClick = onOpen, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.dup_open)) }
                Button(onClick = onKeep, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.dup_keep_this), maxLines = 2)
                }
            }
        }
    }
}

@Composable
private fun Info(text: String) {
    Text(
        text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}
