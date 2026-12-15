package de.hko.kochbuch.ui

import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material3.Switch
import androidx.compose.material.icons.filled.Groups
import de.hko.kochbuch.R
import androidx.compose.ui.res.stringResource
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.data.RecipeEntity
import de.hko.kochbuch.domain.IngredientParser
import de.hko.kochbuch.util.Bring
import de.hko.kochbuch.util.Links
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeDetailScreen(
    container: AppContainer,
    recipeId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onCook: (Int) -> Unit,
    onShowUpdate: () -> Unit,
) {
    val flow = remember(recipeId) { container.repository.observeRecipe(recipeId) }
    val loaded by flow.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val plannedFlow = remember { container.repository.observePlannedIds() }
    val plannedIds by plannedFlow.collectAsState(initial = emptyList())
    val snackbar = remember { SnackbarHostState() }
    val sharingAccount by container.sharing.account.collectAsState(initial = null)
    val sharedStatesFlow = remember { container.sharing.sharedStates }
    val sharedStates by sharedStatesFlow.collectAsState(initial = emptyMap())
    val originFlow = remember(recipeId) { container.sharing.originOf(recipeId) }
    val origin by originFlow.collectAsState(initial = null)
    val updates by container.sharing.updates.collectAsState()
    LaunchedEffect(recipeId) { container.sharing.checkUpdatesInBackground() }

    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmApply by remember { mutableStateOf(false) }
    var showBring by remember { mutableStateOf(false) }
    var servings by rememberSaveable(recipeId) { mutableStateOf(0) }

    val data = loaded ?: run {
        Scaffold(topBar = {
            TopAppBar(title = {}, navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            })
        }) { Box(Modifier.padding(it)) }
        return
    }
    val original = data.recipe
    val display = rememberDisplayRecipe(container, original)
    val r = display.recipe
    LaunchedEffect(r.id) { if (servings == 0) servings = r.servings }
    val current = if (servings == 0) r.servings else servings
    val factor = current.toDouble() / r.servings.coerceAtLeast(1)
    val ingredients = remember(r.ingredients) { IngredientParser.parseAll(r.ingredients) }
    val numbers = remember(r.steps) { stepNumbers(r.steps) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(r.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
                actions = {
                    IconButton(onClick = { scope.launch { container.repository.setFavorite(r.id, !r.favorite) } }) {
                        Icon(
                            if (r.favorite) Icons.Default.Star else Icons.Default.StarBorder,
                            stringResource(R.string.favorite),
                            tint = if (r.favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, stringResource(R.string.edit)) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.share_as_text)) },
                                onClick = {
                                    menuOpen = false
                                    shareRecipe(context, r, ingredients.map { it.format(factor) }, current)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.view_menu_metric)) },
                                leadingIcon = { Icon(Icons.Default.Straighten, null) },
                                trailingIcon = if (display.options.metric) {
                                    { Icon(Icons.Default.Check, null) }
                                } else null,
                                onClick = {
                                    menuOpen = false
                                    val on = !display.options.metric
                                    display.setOptions(display.options.copy(metric = on))
                                    if (on && !display.canMetric) {
                                        scope.launch { snackbar.showSnackbar(context.getString(R.string.view_no_imperial)) }
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.view_menu_translate, languageName(display.target, display.target))) },
                                leadingIcon = { Icon(Icons.Default.Translate, null) },
                                trailingIcon = if (display.options.translate) {
                                    { Icon(Icons.Default.Check, null) }
                                } else null,
                                onClick = {
                                    menuOpen = false
                                    display.setOptions(display.options.copy(translate = !display.options.translate))
                                },
                            )
                            if (display.changed) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.view_apply)) },
                                    leadingIcon = { Icon(Icons.Default.Save, null) },
                                    onClick = { menuOpen = false; confirmApply = true },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.delete)) },
                                leadingIcon = { Icon(Icons.Default.Delete, null) },
                                onClick = { menuOpen = false; confirmDelete = true },
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            if (r.imageFile != null) {
                item {
                    AsyncImage(
                        model = container.images.file(r.imageFile),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                }
            }
            item {
                Column(Modifier.padding(16.dp)) {
                    Text(r.title, style = MaterialTheme.typography.headlineSmall)
                    if (r.description.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(r.description, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    origin?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.share_origin, it.ownerName),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (r.id in updates) {
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.NewReleases, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        stringResource(R.string.update_banner, it.ownerName),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = onShowUpdate) { Text(stringResource(R.string.update_show)) }
                                }
                            }
                        }
                    }
                    if (display.canMetric || display.foreign || display.options.metric || display.options.translate) {
                        Spacer(Modifier.height(8.dp))
                        RecipeViewChips(display)
                    }
                    if (data.categories.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            data.categories.forEach { SuggestionChip(onClick = {}, label = { Text(it.name) }) }
                        }
                    }
                    val prepLabel = stringResource(R.string.time_prep, r.prepTime)
                    val cookLabel = stringResource(R.string.time_cook, r.cookTime)
                    val totalLabel = stringResource(R.string.time_total, r.totalTime)
                    val times = listOfNotNull(
                        prepLabel.takeIf { r.prepTime.isNotBlank() },
                        cookLabel.takeIf { r.cookTime.isNotBlank() },
                        totalLabel.takeIf { r.totalTime.isNotBlank() },
                    )
                    if (times.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Timer, null, Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(6.dp))
                            Text(times.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    if (sharingAccount != null) {
                        val state = sharedStates[r.id]
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Groups, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.share_with_group), style = MaterialTheme.typography.bodyLarge)
                                if (state != null) {
                                    Text(
                                        when {
                                            state.error != null -> stringResource(R.string.share_state_error, state.error)
                                            state.pending -> stringResource(R.string.share_state_pending)
                                            else -> stringResource(R.string.share_state_shared)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (state.error != null) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Switch(
                                checked = state != null,
                                onCheckedChange = { on -> scope.launch { container.sharing.setShared(r.id, on) } },
                            )
                        }
                    }
                    val onPlan = r.id in plannedIds
                    Button(onClick = { onCook(current) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.RestaurantMenu, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.cook_mode))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showBring = true }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.ShoppingCart, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.shop))
                        }
                        val planClick = {
                            scope.launch {
                                if (onPlan) {
                                    container.repository.removeRecipeFromPlan(r.id)
                                    snackbar.showSnackbar(context.getString(R.string.plan_removed))
                                } else {
                                    container.repository.addToPlan(r.id)
                                    snackbar.showSnackbar(context.getString(R.string.plan_added))
                                }
                            }
                            Unit
                        }
                        if (onPlan) {
                            FilledTonalButton(onClick = planClick, modifier = Modifier.weight(1f)) {
                                Icon(Icons.AutoMirrored.Filled.PlaylistAddCheck, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.planned))
                            }
                        } else {
                            OutlinedButton(onClick = planClick, modifier = Modifier.weight(1f)) {
                                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.plan_verb))
                            }
                        }
                    }
                }
            }
            item {
                SectionTitle(stringResource(R.string.ingredients))
                ServingsStepper(
                    servings = current,
                    label = r.servingsLabel,
                    onChange = { servings = it },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(8.dp))
            }
            itemsIndexed(ingredients) { _, ing ->
                Box(Modifier.padding(horizontal = 16.dp)) { IngredientRow(ing, factor) }
            }
            if (r.steps.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.directions)) }
                itemsIndexed(r.steps) { index, step ->
                    Box(Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
                        StepRow(numbers[index], step)
                    }
                }
            }
            if (r.notes.isNotBlank()) {
                item {
                    SectionTitle(stringResource(R.string.notes))
                    Text(r.notes, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
            r.sourceUrl?.let { source ->
                item {
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    if (Links.isWebUrl(source)) {
                        TextButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Links.webUrl(source))))
                                }
                            },
                            modifier = Modifier.padding(horizontal = 8.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(Links.sourceName(source), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.source_label, source), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_recipe_title)) },
            text = { Text(stringResource(R.string.delete_recipe_text, r.title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        container.repository.deleteRecipe(r.id)
                        onBack()
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (confirmApply) {
        AlertDialog(
            onDismissRequest = { confirmApply = false },
            title = { Text(stringResource(R.string.view_apply)) },
            text = { Text(stringResource(R.string.view_apply_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmApply = false
                    scope.launch {
                        container.repository.putRecipe(
                            r.copy(updatedAt = System.currentTimeMillis()),
                            data.categories.map { it.id }.toSet(),
                        )
                        container.translator.setOptions(r.id, de.hko.kochbuch.importer.ViewOptions())
                        snackbar.showSnackbar(context.getString(R.string.view_applied))
                    }
                }) { Text(stringResource(R.string.view_apply_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmApply = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (showBring) {
        BringDialog(
            recipe = r,
            lines = ingredients.filter { !it.isHeader }.map { it.format(factor) },
            servings = current,
            onDismiss = { showBring = false },
        )
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun BringDialog(recipe: RecipeEntity, lines: List<String>, servings: Int, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val selected = remember(lines) { mutableStateListOf(*lines.map { true }.toTypedArray()) }
    val installed = remember { Bring.isInstalled(context) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bring_title)) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                if (!installed) {
                    Text(
                        stringResource(R.string.bring_not_installed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                val webSource = recipe.sourceUrl?.takeIf { Links.isWebUrl(it) }?.let { Links.webUrl(it) }
                if (webSource != null) {
                    Text(
                        stringResource(R.string.bring_import_info, servings, recipe.servingsLabel),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            Bring.importFromUrl(context, webSource, recipe.servings, servings)
                            onDismiss()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.bring_import)) }
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))
                }
                Text(stringResource(R.string.bring_select), style = MaterialTheme.typography.bodySmall)
                lines.forEachIndexed { i, line ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = selected[i], onCheckedChange = { selected[i] = it })
                        Text(line, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                Bring.shareList(context, recipe.title, lines.filterIndexed { i, _ -> selected[i] })
                onDismiss()
            }) { Text(stringResource(R.string.share_list)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun shareRecipe(context: android.content.Context, r: RecipeEntity, ingredients: List<String>, servings: Int) {
    val text = buildString {
        appendLine(r.title)
        appendLine()
        appendLine(context.getString(R.string.share_ingredients_for, servings, r.servingsLabel))
        ingredients.forEach { appendLine("• $it") }
        if (r.steps.isNotEmpty()) {
            appendLine()
            appendLine(context.getString(R.string.share_directions))
            r.steps.forEachIndexed { i, s -> appendLine("${i + 1}. $s") }
        }
        r.sourceUrl?.let { appendLine(); appendLine(if (Links.isWebUrl(it)) it else context.getString(R.string.source_label, it)) }
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, r.title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, context.getString(R.string.share_recipe)))
}
