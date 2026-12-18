package de.hko.kochbuch.ui

import de.hko.kochbuch.sharing.SharingManager
import de.hko.kochbuch.sharing.SharedRecipesWorker
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.TextButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.R
import de.hko.kochbuch.data.RecipeDraft
import de.hko.kochbuch.domain.IngredientParser
import de.hko.kochbuch.sharing.PocketBaseClient
import kotlinx.coroutines.launch

/** Status eines fremden Rezepts aus meiner Sicht. */
private enum class TakeoverState { NEW, TAKEN, UPDATE }

/** Alle Rezepte, die ein Mitglied teilt. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemberRecipesScreen(
    container: AppContainer,
    memberId: String,
    memberName: String,
    onBack: () -> Unit,
    onOpen: (remoteId: String) -> Unit,
) {
    val originsFlow = remember { container.sharing.origins }
    val origins by originsFlow.collectAsState(initial = emptyMap())
    var recipes by remember { mutableStateOf<List<PocketBaseClient.SharedSummary>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val seen by container.sharing.seen.collectAsState(initial = emptySet())

    LaunchedEffect(memberId) {
        runCatching { container.sharing.listShared(memberId) }
            .onSuccess { recipes = it }
            .onFailure { error = it.message }
    }

    val filtered = recipes.orEmpty().filter {
        query.isBlank() || it.title.contains(query.trim(), true) || it.categories.any { c -> c.contains(query.trim(), true) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(memberName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            if ((recipes?.size ?: 0) > 6) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search)) },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            when {
                error != null -> Box(Modifier.padding(16.dp)) { ErrorCard(error!!) }
                recipes == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                recipes!!.isEmpty() -> EmptyState(stringResource(R.string.share_none_title), stringResource(R.string.share_none_text))
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(165.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(filtered, key = { it.id }) { r ->
                        val origin = origins[r.id]
                        val state = when {
                            origin == null -> TakeoverState.NEW
                            origin.remoteUpdated != r.updated -> TakeoverState.UPDATE
                            else -> TakeoverState.TAKEN
                        }
                        SharedCard(r, state, isNew = r.id !in seen && origin == null) {
                            scope.launch { container.sharing.markSeen(listOf(r.id)) }
                            onOpen(r.id)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedCard(
    r: PocketBaseClient.SharedSummary,
    state: TakeoverState,
    isNew: Boolean = false,
    owner: String? = null,
    onClick: () -> Unit,
) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (r.thumbUrl != null) {
                AsyncImage(r.thumbUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.Default.Restaurant, null, Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
            }
            if (state != TakeoverState.NEW) {
                Surface(
                    color = if (state == TakeoverState.UPDATE) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                ) {
                    Text(
                        stringResource(if (state == TakeoverState.UPDATE) R.string.share_new_version else R.string.share_taken),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (isNew) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                ) {
                    Text(
                        stringResource(R.string.feed_new_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(r.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (owner != null) {
                Text(owner, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val sub = (r.categories + listOfNotNull(r.sourceName.ifBlank { null })).joinToString(" · ")
            if (sub.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Ein fremdes Rezept ansehen und übernehmen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedRecipeScreen(
    container: AppContainer,
    remoteId: String,
    ownerName: String,
    onBack: () -> Unit,
    onOpenLocal: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val account by container.sharing.account.collectAsState(initial = null)
    val originsFlow = remember { container.sharing.origins }
    val origins by originsFlow.collectAsState(initial = emptyMap())
    var loaded by remember { mutableStateOf<Pair<PocketBaseClient.SharedSummary, RecipeDraft>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var servings by remember { mutableStateOf(0) }

    LaunchedEffect(remoteId) {
        runCatching { container.sharing.getShared(remoteId) }
            .onSuccess { loaded = it; servings = it.second.servings }
            .onFailure { error = it.message }
    }

    val summary = loaded?.first
    val draft = loaded?.second
    val origin = origins[remoteId]
    val isMine = summary != null && summary.ownerId == account?.userId
    val state = when {
        origin == null -> TakeoverState.NEW
        summary != null && origin.remoteUpdated != summary.updated -> TakeoverState.UPDATE
        else -> TakeoverState.TAKEN
    }

    fun takeOver() {
        busy = true
        scope.launch {
            runCatching { container.sharing.importShared(remoteId, ownerName) }
                .onSuccess { snackbar.showSnackbar(context.getString(R.string.share_taken_done)) }
                .onFailure { error = it.message }
            busy = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(draft?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
        bottomBar = {
            if (draft != null && !isMine) {
                Surface(tonalElevation = 3.dp) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                        when (state) {
                            TakeoverState.NEW -> Button(onClick = { takeOver() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                if (busy) CircularProgressIndicator(Modifier.size(18.dp)) else Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.share_take_over))
                            }
                            TakeoverState.UPDATE -> {
                                Text(stringResource(R.string.share_update_info), style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = { takeOver() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                                    if (busy) CircularProgressIndicator(Modifier.size(18.dp)) else Icon(Icons.Default.NewReleases, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.share_update))
                                }
                                Spacer(Modifier.height(4.dp))
                                OutlinedButton(onClick = { origin?.let { onOpenLocal(it.recipeId) } }, modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.share_open_mine))
                                }
                            }
                            TakeoverState.TAKEN -> FilledTonalButton(
                                onClick = { origin?.let { onOpenLocal(it.recipeId) } },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Default.CheckCircle, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.share_taken_open))
                            }
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when {
            error != null && draft == null -> Box(Modifier.padding(padding).padding(16.dp)) { ErrorCard(error!!) }
            draft == null -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> {
                val ingredients = remember(draft) { IngredientParser.parseAll(draft.ingredients) }
                val numbers = remember(draft) { stepNumbers(draft.steps) }
                val current = if (servings > 0) servings else draft.servings
                val factor = current.toDouble() / draft.servings.coerceAtLeast(1)
                LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    summary?.imageUrl?.let { url ->
                        item {
                            AsyncImage(
                                url, null, contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            )
                        }
                    }
                    item {
                        Column(Modifier.padding(16.dp)) {
                            Text(draft.title, style = MaterialTheme.typography.headlineSmall)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                stringResource(R.string.share_from, ownerName),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (draft.description.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(draft.description, style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (summary != null && summary.categories.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                Text(summary.categories.joinToString(" · "), style = MaterialTheme.typography.labelMedium)
                            }
                            error?.let { Spacer(Modifier.height(8.dp)); ErrorCard(it) }
                        }
                    }
                    item {
                        SectionTitle(stringResource(R.string.ingredients))
                        ServingsStepper(current, draft.servingsLabel, { servings = it }, Modifier.padding(horizontal = 16.dp))
                        Spacer(Modifier.height(8.dp))
                    }
                    itemsIndexed(ingredients) { _, ing ->
                        Box(Modifier.padding(horizontal = 16.dp)) { IngredientRow(ing, factor) }
                    }
                    if (draft.steps.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.directions)) }
                        itemsIndexed(draft.steps) { index, step ->
                            Box(Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) { StepRow(numbers[index], step) }
                        }
                    }
                    if (draft.notes.isNotBlank()) {
                        item {
                            SectionTitle(stringResource(R.string.notes))
                            Text(draft.notes, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    draft.sourceUrl?.let { source ->
                        item {
                            Text(
                                stringResource(R.string.source_label, source),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}


/**
 * Alle geteilten Rezepte der anderen Mitglieder – mit Neu-Markierung,
 * Filter nach Mitglied und Sortierung.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedFeedScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onMembers: () -> Unit,
    onOpen: (remoteId: String, ownerName: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val feed by container.sharing.feed.collectAsState()
    val seen by container.sharing.seen.collectAsState(initial = emptySet())
    val originsFlow = remember { container.sharing.origins }
    val origins by originsFlow.collectAsState(initial = emptyMap())
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var member by rememberSaveable { mutableStateOf<String?>(null) }
    var onlyNew by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf("newest") }
    var menuOpen by remember { mutableStateOf(false) }

    fun load() {
        loading = true
        error = null
        scope.launch {
            runCatching { container.sharing.refreshFeed() }.onFailure { error = it.message }
            loading = false
        }
    }
    LaunchedEffect(Unit) {
        SharedRecipesWorker.cancelNotification(context)
        load()
    }

    val items = feed.orEmpty()
    fun isNew(i: SharingManager.FeedItem) = i.recipe.id !in seen && i.recipe.id !in origins
    val newCount = items.count { isNew(it) }
    val members = remember(items) {
        items.groupBy { it.recipe.ownerId }
            .map { (id, list) -> Triple(id, list.first().ownerName, list.size) }
            .sortedBy { it.second.lowercase() }
    }
    val q = query.trim()
    val filtered = items.filter { i ->
        (member == null || i.recipe.ownerId == member) &&
            (!onlyNew || isNew(i)) &&
            (q.isEmpty() || i.recipe.title.contains(q, true) || i.ownerName.contains(q, true) ||
                i.recipe.categories.any { it.contains(q, true) })
    }.let { list ->
        when (sort) {
            "newest" -> list.sortedByDescending { it.recipe.created }
            "name" -> list.sortedBy { it.recipe.title.lowercase() }
            else -> list.sortedWith(compareBy({ it.ownerName.lowercase() }, { it.recipe.title.lowercase() }))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.feed_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
                actions = {
                    IconButton(onClick = onMembers) { Icon(Icons.Default.Groups, stringResource(R.string.members)) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            listOf(
                                "member" to R.string.feed_sort_member,
                                "newest" to R.string.sort_newest,
                                "name" to R.string.sort_name,
                            ).forEach { (key, label) ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(label)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, null) },
                                    trailingIcon = if (sort == key) {
                                        { Icon(Icons.Default.Check, null) }
                                    } else null,
                                    onClick = { sort = key; menuOpen = false },
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.feed_mark_all)) },
                                leadingIcon = { Icon(Icons.Default.DoneAll, null) },
                                enabled = newCount > 0,
                                onClick = {
                                    menuOpen = false
                                    scope.launch { container.sharing.markAllSeen() }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.share_refresh)) },
                                leadingIcon = { Icon(Icons.Default.Refresh, null) },
                                onClick = { menuOpen = false; load() },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            when {
                error != null && feed == null -> Box(Modifier.padding(16.dp)) { ErrorCard(error!!) }
                feed == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                items.isEmpty() -> EmptyState(stringResource(R.string.feed_empty_title), stringResource(R.string.feed_empty_text))
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(165.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                        // Suche und Filter scrollen mit der Liste weg
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (newCount > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        ) {
                            Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.NewReleases, null, tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    if (newCount == 1) stringResource(R.string.feed_new_one) else stringResource(R.string.feed_new_many, newCount),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { scope.launch { container.sharing.markAllSeen() } }) {
                                    Text(stringResource(R.string.feed_mark_all_short))
                                }
                            }
                        }
                    }
                    if (items.size > 6) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it },
                            placeholder = { Text(stringResource(R.string.search)) },
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        )
                    }
                    if (items.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = member == null && !onlyNew,
                                onClick = { member = null; onlyNew = false },
                                label = { Text(stringResource(R.string.feed_all, items.size)) },
                            )
                            if (newCount > 0 || onlyNew) {
                                FilterChip(
                                    selected = onlyNew,
                                    onClick = { onlyNew = !onlyNew },
                                    label = { Text(stringResource(R.string.feed_only_new, newCount)) },
                                )
                            }
                            members.forEach { (id, name, count) ->
                                FilterChip(
                                    selected = member == id,
                                    onClick = { member = if (member == id) null else id },
                                    label = { Text("$name ($count)") },
                                )
                            }
                        }
                    }
                        }
                    }
                    error?.let { e -> item(span = { GridItemSpan(maxLineSpan) }) { ErrorCard(e) } }
                    val groups = if (sort == "member") filtered.groupBy { it.recipe.ownerId }.toList()
                    else listOf<Pair<String?, List<SharingManager.FeedItem>>>(null to filtered)
                    groups.forEach { (ownerId, list) ->
                        if (ownerId != null && member == null) {
                            item(key = "h_$ownerId", span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    "${list.first().ownerName} (${list.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                        items(list, key = { it.recipe.id }) { i ->
                            val r = i.recipe
                            val origin = origins[r.id]
                            val state = when {
                                origin == null -> TakeoverState.NEW
                                origin.remoteUpdated != r.updated -> TakeoverState.UPDATE
                                else -> TakeoverState.TAKEN
                            }
                            SharedCard(
                                r, state,
                                isNew = isNew(i),
                                owner = if (sort == "member" && member == null) null else i.ownerName,
                            ) {
                                scope.launch { container.sharing.markSeen(listOf(r.id)) }
                                onOpen(r.id, i.ownerName)
                            }
                        }
                    }
                }
            }
        }
    }
}
