package de.hko.kochbuch.ui

import de.hko.kochbuch.R
import androidx.compose.ui.res.stringResource
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import de.hko.kochbuch.AppContainer
import de.hko.kochbuch.data.RecipeDraft
import de.hko.kochbuch.data.toDraft
import de.hko.kochbuch.util.Links
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditRecipeScreen(
    container: AppContainer,
    recipeId: String?,
    onDone: (String) -> Unit,
    onCancel: () -> Unit,
    onManageCategories: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val categoriesFlow = remember { container.repository.observeCategories() }
    val categories by categoriesFlow.collectAsState(initial = emptyList())
    val recipesFlow = remember { container.repository.observeRecipes() }
    val allRecipes by recipesFlow.collectAsState(initial = emptyList())
    val knownSources = remember(allRecipes) {
        allRecipes.mapNotNull { it.recipe.sourceUrl }.filter { !Links.isWebUrl(it) }
            .map { Links.sourceName(it) }.filter { it.isNotEmpty() }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    }

    var loaded by remember { mutableStateOf(false) }
    var base by remember { mutableStateOf(RecipeDraft()) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var servings by remember { mutableStateOf("4") }
    var servingsLabel by remember { mutableStateOf("Portionen") }
    var prepTime by remember { mutableStateOf("") }
    var cookTime by remember { mutableStateOf("") }
    var totalTime by remember { mutableStateOf("") }
    var ingredientsText by remember { mutableStateOf("") }
    var stepsText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var sourceUrl by remember { mutableStateOf("") }
    var selectedCategories by remember { mutableStateOf(setOf<Long>()) }

    // Bild: genau eins davon ist gesetzt (oder keins)
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var imageUrl by remember { mutableStateOf<String?>(null) }
    var imageFile by remember { mutableStateOf<String?>(null) }

    var dirty by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var newCategoryDialog by remember { mutableStateOf(false) }

    LaunchedEffect(recipeId) {
        val draft = if (recipeId != null) {
            container.repository.getRecipe(recipeId)?.toDraft() ?: RecipeDraft()
        } else {
            val pending = container.pendingDraft.value
            container.pendingDraft.value = null
            if (pending != null) dirty = true
            pending ?: RecipeDraft(servingsLabel = context.getString(R.string.default_servings_label))
        }
        base = draft
        title = draft.title
        description = draft.description
        servings = draft.servings.toString()
        servingsLabel = draft.servingsLabel
        prepTime = draft.prepTime
        cookTime = draft.cookTime
        totalTime = draft.totalTime
        ingredientsText = draft.ingredients.joinToString("\n")
        stepsText = draft.steps.joinToString("\n\n")
        notes = draft.notes
        sourceUrl = draft.sourceUrl.orEmpty()
        imageUri = draft.imageUri
        imageUrl = draft.imageUrl
        imageFile = draft.imageFile
        selectedCategories = if (draft.id == null) {
            container.repository.guessCategoryIds(draft)
        } else {
            container.repository.matchCategoryIds(draft.categoryNames)
        }
        loaded = true
    }

    fun save() {
        if (title.isBlank()) {
            scope.launch { snackbar.showSnackbar(context.getString(R.string.enter_title)) }
            return
        }
        saving = true
        scope.launch {
            val draft = base.copy(
                title = title,
                description = description,
                servings = servings.toIntOrNull() ?: base.servings,
                servingsLabel = servingsLabel,
                prepTime = prepTime,
                cookTime = cookTime,
                totalTime = totalTime,
                ingredients = ingredientsText.lines(),
                steps = splitSteps(stepsText),
                notes = notes,
                sourceUrl = sourceUrl,
                imageUri = imageUri,
                imageUrl = imageUrl,
                imageFile = imageFile,
            )
            val id = runCatching { container.repository.saveDraft(draft, selectedCategories) }
            saving = false
            id.onSuccess { onDone(it) }
                .onFailure { snackbar.showSnackbar(context.getString(R.string.save_failed, it.message ?: "")) }
        }
    }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            imageUri = uri; imageUrl = null; dirty = true
        }
    }
    var cameraTarget by remember { mutableStateOf<Uri?>(null) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok && cameraTarget != null) {
            imageUri = cameraTarget; imageUrl = null; dirty = true
        }
    }

    BackHandler(enabled = dirty && !saving) { confirmDiscard = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (recipeId == null) stringResource(R.string.new_recipe) else stringResource(R.string.edit)) },
                navigationIcon = {
                    IconButton(onClick = { if (dirty) confirmDiscard = true else onCancel() }) {
                        Icon(Icons.Default.Close, stringResource(R.string.cancel))
                    }
                },
                actions = {
                    if (saving) {
                        CircularProgressIndicator(Modifier.size(24.dp).padding(end = 4.dp))
                        Spacer(Modifier.width(16.dp))
                    } else {
                        TextButton(onClick = { save() }, enabled = loaded) {
                            Icon(Icons.Default.Check, null)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.save))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (!loaded) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Bild
            val imageModel: Any? = imageUri ?: imageUrl ?: imageFile?.let { container.images.file(it) }
            Box(
                Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center,
            ) {
                if (imageModel != null) {
                    AsyncImage(
                        model = imageModel,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(stringResource(R.string.no_image), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Icon(Icons.Default.Image, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.gallery))
                }
                OutlinedButton(onClick = {
                    val uri = newCameraUri(context)
                    cameraTarget = uri
                    takePhoto.launch(uri)
                }) {
                    Icon(Icons.Default.PhotoCamera, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.camera))
                }
                if (imageModel != null) {
                    IconButton(onClick = { imageUri = null; imageUrl = null; imageFile = null; dirty = true }) {
                        Icon(Icons.Default.Delete, stringResource(R.string.remove_image))
                    }
                }
            }

            OutlinedTextField(
                value = title, onValueChange = { title = it; dirty = true },
                label = { Text(stringResource(R.string.title)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )

            Text(stringResource(R.string.categories), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.forEach { c ->
                    FilterChip(
                        selected = c.id in selectedCategories,
                        onClick = {
                            selectedCategories = if (c.id in selectedCategories) selectedCategories - c.id
                            else selectedCategories + c.id
                            dirty = true
                        },
                        label = { Text(c.name) },
                    )
                }
                AssistChip(
                    onClick = { newCategoryDialog = true },
                    label = { Text(stringResource(R.string.new_item)) },
                    leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) },
                )
                AssistChip(
                    onClick = onManageCategories,
                    label = { Text(stringResource(R.string.manage)) },
                    leadingIcon = { Icon(Icons.Default.Settings, null, Modifier.size(18.dp)) },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = servings,
                    onValueChange = { v -> servings = v.filter { it.isDigit() }.take(3); dirty = true },
                    label = { Text(stringResource(R.string.amount_for)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = servingsLabel, onValueChange = { servingsLabel = it; dirty = true },
                    label = { Text(stringResource(R.string.unit)) }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.default_servings_label)) },
                    modifier = Modifier.weight(2f),
                )
            }

            OutlinedTextField(
                value = ingredientsText, onValueChange = { ingredientsText = it; dirty = true },
                label = { Text(stringResource(R.string.ingredients)) },
                supportingText = {
                    Text(stringResource(R.string.ingredients_help))
                },
                minLines = 6, modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = stepsText, onValueChange = { stepsText = it; dirty = true },
                label = { Text(stringResource(R.string.directions)) },
                supportingText = { Text(stringResource(R.string.steps_help)) },
                minLines = 6, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(prepTime, { prepTime = it; dirty = true }, Modifier.weight(1f),
                    label = { Text(stringResource(R.string.prep)) }, singleLine = true)
                OutlinedTextField(cookTime, { cookTime = it; dirty = true }, Modifier.weight(1f),
                    label = { Text(stringResource(R.string.cook)) }, singleLine = true)
                OutlinedTextField(totalTime, { totalTime = it; dirty = true }, Modifier.weight(1f),
                    label = { Text(stringResource(R.string.total)) }, singleLine = true)
            }

            OutlinedTextField(
                value = description, onValueChange = { description = it; dirty = true },
                label = { Text(stringResource(R.string.description)) }, minLines = 2, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = notes, onValueChange = { notes = it; dirty = true },
                label = { Text(stringResource(R.string.notes)) }, minLines = 2, modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = sourceUrl, onValueChange = { sourceUrl = it; dirty = true },
                label = { Text(stringResource(R.string.filter_source)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.source_hint)) },
                supportingText = { Text(stringResource(R.string.source_help)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            // Schon benutzte Kochbücher zum Antippen
            val suggestions = knownSources.filter {
                it.isNotEmpty() && !Links.isWebUrl(it) && it != Links.sourceName(sourceUrl) &&
                    (sourceUrl.isBlank() || it.contains(sourceUrl.trim(), ignoreCase = true))
            }.take(8)
            if (suggestions.isNotEmpty() && !Links.isWebUrl(sourceUrl)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    suggestions.forEach { name ->
                        AssistChip(onClick = { sourceUrl = name; dirty = true }, label = { Text(name) })
                    }
                }
            }
            Spacer(Modifier.height(48.dp))
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.discard_title)) },
            text = { Text(stringResource(R.string.discard_text)) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onCancel() }) { Text(stringResource(R.string.discard)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.keep_editing)) }
            },
        )
    }

    if (newCategoryDialog) {
        TextInputDialog(
            title = stringResource(R.string.new_category),
            initial = "",
            confirmLabel = stringResource(R.string.create),
            onDismiss = { newCategoryDialog = false },
            onConfirm = { name ->
                newCategoryDialog = false
                if (name.isNotBlank()) {
                    scope.launch {
                        val id = container.repository.addCategory(name)
                        selectedCategories = selectedCategories + id
                        dirty = true
                    }
                }
            },
        )
    }
}

/** Schritte: durch Leerzeilen getrennt; ohne Leerzeilen ist jede Zeile ein Schritt. */
fun splitSteps(text: String): List<String> {
    val normalized = text.replace("\r\n", "\n").trim()
    if (normalized.isEmpty()) return emptyList()
    val parts = if (Regex("\\n\\s*\\n").containsMatchIn(normalized)) {
        normalized.split(Regex("\\n\\s*\\n")).map { it.replace('\n', ' ') }
    } else {
        normalized.split('\n')
    }
    return parts.map { it.trim() }.filter { it.isNotEmpty() }
}

fun newCameraUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    val file = File(dir, "foto_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value, onValueChange = { value = it }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(value.trim()) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
