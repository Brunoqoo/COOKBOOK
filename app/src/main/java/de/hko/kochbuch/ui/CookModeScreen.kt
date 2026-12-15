package de.hko.kochbuch.ui

import de.hko.kochbuch.R
import androidx.compose.ui.res.stringResource
import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.domain.Ingredient
import de.hko.kochbuch.domain.IngredientParser

/**
 * Kochmodus: Display bleibt an, große Schrift.
 * Querformat: links Zutaten, rechts Zubereitung. Hochformat: untereinander.
 * Antippen hakt Zutaten ab bzw. markiert den aktuellen Schritt.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookModeScreen(
    container: AppContainer,
    recipeId: String,
    initialServings: Int,
    onBack: () -> Unit,
) {
    // Bildschirm bleibt an, solange der Kochmodus offen ist
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val flow = remember(recipeId) { container.repository.observeRecipe(recipeId) }
    val data by flow.collectAsState(initial = null)
    val r = data?.recipe?.let { rememberDisplayRecipe(container, it).recipe }

    var servings by rememberSaveable { mutableIntStateOf(initialServings) }
    var checked by remember { mutableStateOf(setOf<Int>()) }
    var activeStep by rememberSaveable { mutableIntStateOf(0) }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(r?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cook_exit)) }
                },
                actions = {
                    if (r != null) {
                        ServingsStepper(
                            servings = if (servings > 0) servings else r.servings,
                            label = r.servingsLabel,
                            onChange = { servings = it },
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                },
            )
        },
    ) { padding ->
        if (r == null) {
            Box(Modifier.padding(padding))
            return@Scaffold
        }
        val current = if (servings > 0) servings else r.servings
        val factor = current.toDouble() / r.servings.coerceAtLeast(1)
        val ingredients = remember(r.ingredients) { IngredientParser.parseAll(r.ingredients) }
        val numbers = remember(r.steps) { stepNumbers(r.steps) }
        val textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp, lineHeight = 28.sp)

        val toggleIngredient: (Int) -> Unit = { i -> checked = if (i in checked) checked - i else checked + i }
        val selectStep: (Int) -> Unit = { i -> activeStep = i }

        if (landscape) {
            Row(Modifier.padding(padding).fillMaxSize()) {
                LazyColumn(
                    Modifier.weight(0.4f).fillMaxHeight(),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    ingredientItems(ingredients, factor, checked, textStyle, toggleIngredient)
                }
                VerticalDivider()
                LazyColumn(
                    Modifier.weight(0.6f).fillMaxHeight(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    stepItems(r.steps, numbers, activeStep, textStyle, selectStep)
                    notesItem(r.notes, textStyle)
                }
            }
        } else {
            LazyColumn(
                Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ingredientItems(ingredients, factor, checked, textStyle, toggleIngredient)
                item { Spacer(Modifier.height(16.dp)) }
                stepItems(r.steps, numbers, activeStep, textStyle, selectStep)
                notesItem(r.notes, textStyle)
                item { Spacer(Modifier.height(48.dp)) }
            }
        }
    }
}

private fun LazyListScope.ingredientItems(
    ingredients: List<Ingredient>,
    factor: Double,
    checked: Set<Int>,
    style: androidx.compose.ui.text.TextStyle,
    onToggle: (Int) -> Unit,
) {
    item {
        Text(stringResource(R.string.ingredients), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
    }
    itemsIndexed(ingredients) { i, ing ->
        IngredientRow(
            ingredient = ing,
            factor = factor,
            style = style,
            quantityWidth = 96.dp,
            checked = i in checked,
            onClick = { onToggle(i) },
        )
    }
}

private fun LazyListScope.stepItems(
    steps: List<String>,
    numbers: List<Int>,
    active: Int,
    style: androidx.compose.ui.text.TextStyle,
    onSelect: (Int) -> Unit,
) {
    item {
        Text(
            stringResource(R.string.directions),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
    }
    itemsIndexed(steps) { i, step ->
        StepRow(
            number = numbers[i],
            text = step,
            style = style,
            active = i == active,
            onClick = { onSelect(i) },
        )
    }
    item { Spacer(Modifier.width(1.dp)) }
}

/** Tipps/Notizen des Rezepts am Ende der Zubereitung. */
private fun LazyListScope.notesItem(notes: String, style: androidx.compose.ui.text.TextStyle) {
    if (notes.isBlank()) return
    item {
        Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 8.dp)) {
            Text(
                stringResource(R.string.notes),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    notes,
                    style = style,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
}
