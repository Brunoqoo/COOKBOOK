package de.hko.kochbuch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.R
import de.hko.kochbuch.data.RecipeDraft
import de.hko.kochbuch.data.RecipeWithCategories
import de.hko.kochbuch.data.SharedOrigin
import de.hko.kochbuch.domain.LineDiff
import kotlinx.coroutines.launch

private val AddedBg = Color(0x332E7D32)
private val AddedFg = Color(0xFF2E7D32)
private val RemovedBg = Color(0x33C62828)
private val RemovedFg = Color(0xFFC62828)

/** Vergleich: meine Kopie ↔ neue Version des Erstellers. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeUpdateScreen(container: AppContainer, recipeId: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var local by remember { mutableStateOf<RecipeWithCategories?>(null) }
    var origin by remember { mutableStateOf<SharedOrigin?>(null) }
    var remote by remember { mutableStateOf<RecipeDraft?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(recipeId) {
        runCatching {
            local = container.repository.getRecipe(recipeId)
            val o = container.sharing.originFor(recipeId) ?: throw IllegalStateException("no origin")
            origin = o
            remote = container.sharing.getShared(o.remoteId).second
        }.onFailure { error = it.message }
    }

    fun act(action: suspend () -> Unit) {
        busy = true
        scope.launch {
            runCatching { action() }
                .onSuccess { onBack() }
                .onFailure { error = it.message }
            busy = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.update_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
        bottomBar = {
            val o = origin
            if (remote != null && o != null) {
                Surface(tonalElevation = 3.dp) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { act { container.sharing.importShared(o.remoteId, o.ownerName) } },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (busy) CircularProgressIndicator(Modifier.size(18.dp)) else Icon(Icons.Default.NewReleases, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.share_update))
                        }
                        OutlinedButton(
                            onClick = { act { container.sharing.ignoreUpdate(recipeId) } },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.update_ignore)) }
                    }
                }
            }
        },
    ) { padding ->
        val l = local?.recipe
        val r = remote
        when {
            error != null && r == null -> Box(Modifier.padding(padding).padding(16.dp)) { ErrorCard(error!!) }
            l == null || r == null -> Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> {
                val ingredients = remember(l, r) { LineDiff.diff(l.ingredients, r.ingredients) }
                val steps = remember(l, r) { LineDiff.diff(l.steps, r.steps) }
                val fields = buildList {
                    fun cmp(label: Int, old: String, new: String) {
                        if (old.trim() != new.trim()) add(Triple(label, old, new))
                    }
                    cmp(R.string.title, l.title, r.title)
                    cmp(R.string.amount_for, "${l.servings} ${l.servingsLabel}", "${r.servings} ${r.servingsLabel}")
                    cmp(R.string.prep, l.prepTime, r.prepTime)
                    cmp(R.string.cook, l.cookTime, r.cookTime)
                    cmp(R.string.total, l.totalTime, r.totalTime)
                    cmp(R.string.description, l.description, r.description)
                    cmp(R.string.notes, l.notes, r.notes)
                    cmp(R.string.filter_source, l.sourceUrl.orEmpty(), r.sourceUrl.orEmpty())
                }
                val nothing = fields.isEmpty() && !LineDiff.hasChanges(ingredients) && !LineDiff.hasChanges(steps)

                LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item {
                        Column(Modifier.padding(16.dp)) {
                            Text(l.title, style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                stringResource(R.string.update_intro, origin?.ownerName.orEmpty()),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Legend(stringResource(R.string.update_legend_new), AddedBg, AddedFg, false)
                                Legend(stringResource(R.string.update_legend_removed), RemovedBg, RemovedFg, true)
                            }
                            if (nothing) {
                                Spacer(Modifier.height(12.dp))
                                Text(stringResource(R.string.update_nothing), style = MaterialTheme.typography.bodyMedium)
                            }
                            error?.let { Spacer(Modifier.height(8.dp)); ErrorCard(it) }
                        }
                    }
                    if (fields.isNotEmpty()) {
                        item { SectionTitle(stringResource(R.string.update_details)) }
                        items(fields) { (label, old, new) ->
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                                Text(stringResource(label), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                if (old.isNotBlank()) DiffText(old, LineDiff.Type.REMOVED)
                                if (new.isNotBlank()) DiffText(new, LineDiff.Type.ADDED)
                            }
                        }
                    }
                    if (LineDiff.hasChanges(ingredients)) {
                        item { SectionTitle(stringResource(R.string.ingredients)) }
                        items(ingredients) { line -> Box(Modifier.padding(horizontal = 16.dp, vertical = 1.dp)) { DiffText(line.text, line.type) } }
                    }
                    if (LineDiff.hasChanges(steps)) {
                        item { SectionTitle(stringResource(R.string.directions)) }
                        items(steps) { line -> Box(Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) { DiffText(line.text, line.type) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffText(text: String, type: LineDiff.Type) {
    val (bg, fg) = when (type) {
        LineDiff.Type.ADDED -> AddedBg to AddedFg
        LineDiff.Type.REMOVED -> RemovedBg to RemovedFg
        LineDiff.Type.SAME -> Color.Transparent to MaterialTheme.colorScheme.onSurface
    }
    val prefix = when (type) {
        LineDiff.Type.ADDED -> "+ "
        LineDiff.Type.REMOVED -> "− "
        LineDiff.Type.SAME -> "   "
    }
    Text(
        prefix + text,
        style = MaterialTheme.typography.bodyMedium.copy(
            textDecoration = if (type == LineDiff.Type.REMOVED) TextDecoration.LineThrough else null,
        ),
        color = if (type == LineDiff.Type.SAME) fg.copy(alpha = 0.7f) else fg,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraSmall).background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun Legend(text: String, bg: Color, fg: Color, strike: Boolean) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium.copy(textDecoration = if (strike) TextDecoration.LineThrough else null),
        color = fg,
        modifier = Modifier.clip(MaterialTheme.shapes.extraSmall).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}
