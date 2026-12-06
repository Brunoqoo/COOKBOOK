package de.hko.kochbuch.ui

import de.hko.kochbuch.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.domain.ShoppingList
import de.hko.kochbuch.util.Bring

/** Gesammelte Einkaufsliste aus allen Rezepten im Wochenplan. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShoppingListScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val planFlow = remember { container.repository.observePlan() }
    val plan by planFlow.collectAsState(initial = null)
    val recipes = plan.orEmpty().mapNotNull { it.recipe }.distinctBy { it.id }

    // Portionen je Rezept (Standard: wie im Rezept)
    val servings = remember { mutableStateMapOf<String, Int>() }
    // Zutaten, die man schon zu Hause hat
    val have = remember { mutableStateMapOf<String, Boolean>() }
    var showServings by remember { mutableStateOf(false) }

    val items = remember(recipes, servings.toMap()) {
        ShoppingList.build(
            recipes.map { r ->
                val wanted = servings[r.id] ?: r.servings
                ShoppingList.Source(r.title, r.ingredients, wanted.toDouble() / r.servings.coerceAtLeast(1))
            },
        )
    }
    val toBuy = items.filter { have[it.text] != true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.shopping_list)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
        bottomBar = {
            if (items.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                    Button(
                        onClick = {
                            val title = context.getString(R.string.shopping_title, recipes.joinToString(", ") { it.title })
                            Bring.shareList(context, title, toBuy.map { it.text })
                        },
                        enabled = toBuy.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.ShoppingCart, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.shopping_share, toBuy.size))
                    }
                }
            }
        },
    ) { padding ->
        if (plan != null && recipes.isEmpty()) {
            EmptyState(stringResource(R.string.shopping_empty_title), stringResource(R.string.shopping_empty_text))
            return@Scaffold
        }
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().clickable { showServings = !showServings }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (recipes.size == 1) stringResource(R.string.shopping_dish_one) else stringResource(R.string.shopping_dishes, recipes.size),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(if (showServings) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                }
            }
            if (showServings) {
                items(recipes, key = { "s_" + it.id }) { r ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(r.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium)
                        ServingsStepper(
                            servings = servings[r.id] ?: r.servings,
                            label = "",
                            onChange = { servings[r.id] = it },
                        )
                    }
                }
            }
            item {
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.shopping_have),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (have.values.any { it }) {
                        TextButton(onClick = { have.clear() }) { Text(stringResource(R.string.reset)) }
                    }
                }
            }
            items(items) { item ->
                val owned = have[item.text] == true
                Row(
                    Modifier.fillMaxWidth().clickable { have[item.text] = !owned }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = owned, onCheckedChange = { have[item.text] = it })
                    Column(Modifier.weight(1f).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            item.text,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                textDecoration = if (owned) TextDecoration.LineThrough else null,
                            ),
                            color = if (owned) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
                        )
                        if (recipes.size > 1) {
                            Text(
                                item.recipes.joinToString(", "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
