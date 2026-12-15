package de.hko.kochbuch.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.R
import de.hko.kochbuch.data.RecipeEntity
import de.hko.kochbuch.domain.UnitConverter
import de.hko.kochbuch.importer.AlreadyInLanguageException
import de.hko.kochbuch.importer.RecipeTexts
import de.hko.kochbuch.importer.Translated
import de.hko.kochbuch.importer.ViewOptions
import de.hko.kochbuch.util.AppLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

sealed interface TranslationState {
    data object Off : TranslationState
    data object Loading : TranslationState
    data class Done(val result: Translated) : TranslationState
    data object Already : TranslationState
    data class Failed(val message: String) : TranslationState
}

/** Rezept so, wie es angezeigt wird: evtl. metrisch umgerechnet und/oder übersetzt. */
class DisplayRecipe(
    val recipe: RecipeEntity,
    val options: ViewOptions,
    val canMetric: Boolean,
    val detectedLang: String?,
    val target: String,
    val translation: TranslationState,
    val setOptions: (ViewOptions) -> Unit,
    val retry: () -> Unit,
) {
    val foreign get() = detectedLang != null && detectedLang != target
    val changed get() = (options.metric && canMetric) || translation is TranslationState.Done
}

@Composable
fun rememberDisplayRecipe(container: AppContainer, original: RecipeEntity): DisplayRecipe {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val target = remember { AppLanguage.effective(context) }
    val optionsFlow = remember(original.id) { container.translator.options(original.id) }
    val options by optionsFlow.collectAsState(initial = ViewOptions())

    val fields = remember(original) {
        UnitConverter.Fields(original.ingredients, original.steps, original.notes, original.description)
    }
    val converted = remember(fields, target) { UnitConverter.convert(fields, target) }
    val canMetric = converted != fields
    val base = if (options.metric && canMetric) {
        original.copy(
            ingredients = converted.ingredients, steps = converted.steps,
            notes = converted.notes, description = converted.description,
        )
    } else original

    val detected by produceState<String?>(null, original.title, original.ingredients, original.steps) {
        value = container.translator.detectLanguage(original)
    }
    var attempt by remember { mutableIntStateOf(0) }
    val translation by produceState<TranslationState>(TranslationState.Off, base, options.translate, target, attempt) {
        if (!options.translate) {
            value = TranslationState.Off
            return@produceState
        }
        value = TranslationState.Loading
        value = try {
            TranslationState.Done(container.translator.translate(RecipeTexts.of(base), target))
        } catch (e: CancellationException) {
            throw e
        } catch (e: AlreadyInLanguageException) {
            TranslationState.Already
        } catch (e: Exception) {
            TranslationState.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
    val shown = (translation as? TranslationState.Done)?.result?.texts?.applyTo(base) ?: base

    return DisplayRecipe(
        recipe = shown,
        options = options,
        canMetric = canMetric,
        detectedLang = detected,
        target = target,
        translation = translation,
        setOptions = { scope.launch { container.translator.setOptions(original.id, it) } },
        retry = { attempt++ },
    )
}

fun languageName(code: String, inLanguage: String): String =
    Locale(code).getDisplayLanguage(Locale(inLanguage)).replaceFirstChar { it.uppercase() }

/** Schalter "Metrisch" und "Auf Deutsch" unter dem Rezepttitel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecipeViewChips(d: DisplayRecipe, modifier: Modifier = Modifier) {
    val showMetric = d.canMetric || d.options.metric
    val showTranslate = d.foreign || d.options.translate
    if (!showMetric && !showTranslate) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showMetric) {
            FilterChip(
                selected = d.options.metric,
                onClick = { d.setOptions(d.options.copy(metric = !d.options.metric)) },
                label = { Text(stringResource(R.string.view_metric)) },
                leadingIcon = { Icon(Icons.Default.Straighten, null, Modifier.size(18.dp)) },
            )
        }
        if (showTranslate) {
            FilterChip(
                selected = d.options.translate,
                onClick = { d.setOptions(d.options.copy(translate = !d.options.translate)) },
                label = { Text(stringResource(R.string.view_translate, languageName(d.target, d.target))) },
                leadingIcon = {
                    if (d.translation is TranslationState.Loading) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Translate, null, Modifier.size(18.dp))
                    }
                },
            )
        }
    }
    when (val t = d.translation) {
        is TranslationState.Done -> {
            val from = t.result.sourceLang.ifBlank { d.detectedLang.orEmpty() }
            Text(
                if (from.isNotBlank()) stringResource(R.string.view_translated_from, languageName(from, d.target), t.result.engine)
                else stringResource(R.string.view_translated, t.result.engine),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TranslationState.Already -> Text(
            stringResource(R.string.view_already, languageName(d.target, d.target)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        is TranslationState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                t.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = d.retry) { Text(stringResource(R.string.retry)) }
        }
        else -> Unit
    }
}
