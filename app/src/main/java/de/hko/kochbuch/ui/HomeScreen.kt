package de.hko.kochbuch.ui

import android.Manifest
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.Groups
import de.hko.kochbuch.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.data.RecipeWithCategories
import de.hko.kochbuch.util.Links
import kotlinx.coroutines.launch

private const val FAVORITES = -1L
private const val SOURCE_SHARED = "\u0001shared"
private const val SOURCE_TAKEN = "\u0001taken"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    onImportUrl: () -> Unit,
    onScan: () -> Unit,
    onSettings: () -> Unit,
    onPlan: () -> Unit,
    onBatch: () -> Unit,
    onPdf: () -> Unit,
    onMembers: () -> Unit,
    onDuplicates: () -> Unit,
) {
    val recipesFlow = remember { container.repository.observeRecipes() }
    val categoriesFlow = remember { container.repository.observeCategories() }
    val recipes by recipesFlow.collectAsState(initial = null)
    val categories by categoriesFlow.collectAsState(initial = emptyList())
    val plannedFlow = remember { container.repository.observePlan() }
    val planned by plannedFlow.collectAsState(initial = emptyList())
    val plannedIds = remember(planned) { planned.mapNotNull { it.entry.recipeId }.toSet() }
    val scope = rememberCoroutineScope()
    val sharingAccount by container.sharing.account.collectAsState(initial = null)
    val sharedStatesFlow = remember { container.sharing.sharedStates }
    val sharedStates by sharedStatesFlow.collectAsState(initial = emptyMap())
    val updates by container.sharing.updates.collectAsState()
    LaunchedEffect(Unit) { container.sharing.checkUpdatesInBackground() }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    // null = alle Quellen, "" = ohne Link, sonst Webseite (z. B. "chefkoch.de")
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    var sourceMenu by remember { mutableStateOf(false) }
    val sources = remember(recipes) {
        recipes.orEmpty().groupingBy { Links.sourceName(it.recipe.sourceUrl) }.eachCount()
            .toList().sortedWith(compareBy({ it.first.isEmpty() }, { -it.second }, { it.first }))
    }
    var menuOpen by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    val unseenShared by container.sharing.unseenCount.collectAsState(initial = 0)
    val notifyAsked by container.settings.notifyAsked.collectAsState(initial = true)
    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(sharingAccount, notifyAsked) {
        if (sharingAccount != null && !notifyAsked && Build.VERSION.SDK_INT >= 33) {
            container.settings.setNotifyAsked()
            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val sort by container.settings.sort.collectAsState(initial = "name")
    val originsFlow = remember { container.sharing.origins }
    val origins by originsFlow.collectAsState(initial = emptyMap())
    val takenIds = remember(origins) { origins.values.map { it.recipeId }.toSet() }
    val ignoredDuplicates by container.settings.ignoredDuplicates.collectAsState(initial = null)
    val duplicateCount by produceState(0, recipes, ignoredDuplicates) {
        val list = recipes
        val ign = ignoredDuplicates
        value = if (list == null || ign == null) 0
        else withContext(Dispatchers.Default) { container.repository.findDuplicates(list, ign).size }
    }

    val filtered = remember(recipes, query, selected, source, sort, sharedStates, takenIds) {
        val q = query.trim()
        recipes.orEmpty().filter { r ->
            val matchesCategory = when (selected) {
                null -> true
                FAVORITES -> r.recipe.favorite
                else -> r.categories.any { it.id == selected }
            }
            val matchesQuery = q.isEmpty() ||
                r.recipe.title.contains(q, ignoreCase = true) ||
                r.recipe.ingredients.any { it.contains(q, ignoreCase = true) }
            val matchesSource = when (source) {
                null -> true
                SOURCE_SHARED -> r.recipe.id in sharedStates
                SOURCE_TAKEN -> r.recipe.id in takenIds
                else -> Links.sourceName(r.recipe.sourceUrl) == source
            }
            matchesCategory && matchesQuery && matchesSource
        }.let { list ->
            when (sort) {
                "newest" -> list.sortedByDescending { it.recipe.createdAt }
                "updated" -> list.sortedByDescending { it.recipe.updatedAt }
                "favorites" -> list.sortedWith(compareBy({ !it.recipe.favorite }, { it.recipe.title.lowercase() }))
                else -> list // Datenbank liefert schon nach Name
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name_title), fontWeight = FontWeight.SemiBold) },
                actions = {
                    Box {
                        IconButton(onClick = { sortMenu = true }) {
                            Icon(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.sort))
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            listOf(
                                "name" to R.string.sort_name,
                                "newest" to R.string.sort_newest,
                                "updated" to R.string.sort_updated,
                                "favorites" to R.string.sort_favorites,
                            ).forEach { (key, label) ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(label)) },
                                    onClick = {
                                        sortMenu = false
                                        scope.launch { container.settings.setSort(key) }
                                    },
                                    trailingIcon = if (sort == key) {
                                        { Icon(Icons.Default.Check, null) }
                                    } else null,
                                )
                            }
                        }
                    }
                    if (sharingAccount != null) {
                        IconButton(onClick = onMembers) {
                            BadgedBox(badge = { if (unseenShared > 0) Badge { Text("$unseenShared") } }) {
                                Icon(Icons.Default.Groups, stringResource(R.string.feed_title))
                            }
                        }
                    }
                    IconButton(onClick = onPlan) {
                        BadgedBox(badge = {
                            if (planned.isNotEmpty()) Badge { Text("${planned.size}") }
                        }) {
                            Icon(Icons.AutoMirrored.Filled.ListAlt, stringResource(R.string.weekly_plan))
                        }
                    }
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, stringResource(R.string.settings)) }
                },
            )
        },
        floatingActionButton = {
            Box {
                ExtendedFloatingActionButton(
                    onClick = { menuOpen = true },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text(stringResource(R.string.fab_recipe)) },
                )
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_scan_photo)) },
                        leadingIcon = { Icon(Icons.Default.PhotoCamera, null) },
                        onClick = { menuOpen = false; onScan() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_from_link)) },
                        leadingIcon = { Icon(Icons.Default.Link, null) },
                        onClick = { menuOpen = false; onImportUrl() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_import_pdfs)) },
                        leadingIcon = { Icon(Icons.Default.PictureAsPdf, null) },
                        onClick = { menuOpen = false; onPdf() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_many_links)) },
                        leadingIcon = { Icon(Icons.Default.Link, null) },
                        onClick = { menuOpen = false; onBatch() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_type_in)) },
                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                        onClick = { menuOpen = false; onNew() },
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, stringResource(R.string.clear)) }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = selected == null && source == null,
                        onClick = { selected = null; source = null },
                        label = { Text(stringResource(R.string.filter_all)) },
                    )
                }
                if (sources.size > 1 || sharingAccount != null) {
                    item {
                        Box {
                            FilterChip(
                                selected = source != null,
                                onClick = { sourceMenu = true },
                                label = {
                                    Text(
                                        when (source) {
                                            null -> stringResource(R.string.filter_source)
                                            "" -> stringResource(R.string.no_source)
                                            SOURCE_SHARED -> stringResource(R.string.filter_shared_mine)
                                            SOURCE_TAKEN -> stringResource(R.string.filter_taken)
                                            else -> source!!
                                        },
                                    )
                                },
                                leadingIcon = { Icon(Icons.Default.Public, null, Modifier.size(18.dp)) },
                                trailingIcon = { Icon(Icons.Default.ArrowDropDown, null, Modifier.size(18.dp)) },
                            )
                            DropdownMenu(expanded = sourceMenu, onDismissRequest = { sourceMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.all_sources)) },
                                    onClick = { source = null; sourceMenu = false },
                                )
                                if (sharingAccount != null) {
                                    DropdownMenuItem(
                                        text = { Text("${stringResource(R.string.filter_shared_mine)}  (${sharedStates.size})") },
                                        leadingIcon = { Icon(Icons.Default.Groups, null) },
                                        onClick = { source = SOURCE_SHARED; sourceMenu = false },
                                        trailingIcon = if (source == SOURCE_SHARED) {
                                            { Icon(Icons.Default.Check, null) }
                                        } else null,
                                    )
                                    DropdownMenuItem(
                                        text = { Text("${stringResource(R.string.filter_taken)}  (${takenIds.size})") },
                                        leadingIcon = { Icon(Icons.Default.Download, null) },
                                        onClick = { source = SOURCE_TAKEN; sourceMenu = false },
                                        trailingIcon = if (source == SOURCE_TAKEN) {
                                            { Icon(Icons.Default.Check, null) }
                                        } else null,
                                    )
                                    HorizontalDivider()
                                }
                                sources.forEach { (name, count) ->
                                    DropdownMenuItem(
                                        text = { Text("${if (name.isEmpty()) stringResource(R.string.no_source) else name}  ($count)") },
                                        onClick = { source = name; sourceMenu = false },
                                        trailingIcon = if (source == name) {
                                            { Icon(Icons.Default.Check, null) }
                                        } else null,
                                    )
                                }
                            }
                        }
                    }
                }
                item {
                    FilterChip(
                        selected = selected == FAVORITES,
                        onClick = { selected = if (selected == FAVORITES) null else FAVORITES },
                        label = { Text(stringResource(R.string.favorites)) },
                        leadingIcon = { Icon(Icons.Default.Star, null, Modifier.size(18.dp)) },
                    )
                }
                items(categories, key = { it.id }) { c ->
                    FilterChip(
                        selected = selected == c.id,
                        onClick = { selected = if (selected == c.id) null else c.id },
                        label = { Text(c.name) },
                    )
                }
            }

            if (duplicateCount > 0) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ContentCopy, null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (duplicateCount == 1) stringResource(R.string.dup_banner_one)
                            else stringResource(R.string.dup_banner, duplicateCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDuplicates) { Text(stringResource(R.string.dup_check)) }
                    }
                }
            }
            when {
                recipes == null -> Unit
                recipes!!.isEmpty() -> EmptyState(
                    stringResource(R.string.empty_title),
                    stringResource(R.string.empty_text),
                )
                filtered.isEmpty() -> EmptyState(stringResource(R.string.nothing_found), stringResource(R.string.nothing_found_text))
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(165.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(filtered, key = { it.recipe.id }) { r ->
                        val isPlanned = r.recipe.id in plannedIds
                        RecipeCard(
                            container, r,
                            planned = isPlanned,
                            shared = r.recipe.id in sharedStates,
                            hasUpdate = r.recipe.id in updates,
                            onTogglePlan = {
                                scope.launch {
                                    if (isPlanned) container.repository.removeRecipeFromPlan(r.recipe.id)
                                    else container.repository.addToPlan(r.recipe.id)
                                }
                            },
                            onClick = { onOpen(r.recipe.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipeCard(
    container: AppContainer,
    item: RecipeWithCategories,
    planned: Boolean,
    shared: Boolean,
    hasUpdate: Boolean,
    onTogglePlan: () -> Unit,
    onClick: () -> Unit,
) {
    val r = item.recipe
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (r.imageFile != null) {
                AsyncImage(
                    model = container.images.file(r.imageFile),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Default.Restaurant, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(40.dp),
                )
            }
            if (hasUpdate) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                ) {
                    Text(
                        stringResource(R.string.share_new_version),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (shared) {
                Icon(
                    Icons.Default.Groups, stringResource(R.string.share_state_shared),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                        .padding(3.dp).size(18.dp),
                )
            }
            // Zum Wochenplan
            IconButton(
                onClick = onTogglePlan,
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(36.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(
                        if (planned) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    ),
            ) {
                Icon(
                    if (planned) Icons.AutoMirrored.Filled.PlaylistAddCheck else Icons.AutoMirrored.Filled.PlaylistAdd,
                    if (planned) stringResource(R.string.plan_remove) else stringResource(R.string.plan_add),
                    tint = if (planned) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (r.favorite) {
                Icon(
                    Icons.Default.Star, stringResource(R.string.favorite),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                        .padding(3.dp).size(18.dp),
                )
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                r.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.categories.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    item.categories.joinToString(" · ") { it.name },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun EmptyState(title: String, text: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Default.Restaurant, null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
        )
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

