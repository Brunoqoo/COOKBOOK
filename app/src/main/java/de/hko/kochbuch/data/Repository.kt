package de.hko.kochbuch.data

import de.hko.kochbuch.util.AppText
import de.hko.kochbuch.R
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max

/** Ein noch nicht gespeichertes Rezept, z. B. frisch importiert oder gescannt. */
data class RecipeDraft(
    val id: String? = null,
    val title: String = "",
    val description: String = "",
    val servings: Int = 4,
    val servingsLabel: String = "Portionen",
    val prepTime: String = "",
    val cookTime: String = "",
    val totalTime: String = "",
    val ingredients: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
    val notes: String = "",
    val sourceUrl: String? = null,
    /** Bild aus dem Internet (Import) */
    val imageUrl: String? = null,
    /** Bild vom Handy (Kamera/Galerie) */
    val imageUri: Uri? = null,
    /** Bereits gespeichertes Bild */
    val imageFile: String? = null,
    val categoryNames: List<String> = emptyList(),
    val favorite: Boolean = false,
    val createdAt: Long? = null,
)

fun RecipeWithCategories.toDraft() = RecipeDraft(
    id = recipe.id,
    title = recipe.title,
    description = recipe.description,
    servings = recipe.servings,
    servingsLabel = recipe.servingsLabel,
    prepTime = recipe.prepTime,
    cookTime = recipe.cookTime,
    totalTime = recipe.totalTime,
    ingredients = recipe.ingredients,
    steps = recipe.steps,
    notes = recipe.notes,
    sourceUrl = recipe.sourceUrl,
    imageFile = recipe.imageFile,
    categoryNames = categories.map { it.name },
    favorite = recipe.favorite,
    createdAt = recipe.createdAt,
)

/** Speichert Rezeptbilder verkleinert im App-Ordner. */
class ImageStore(private val context: Context, private val http: OkHttpClient) {
    val dir: File = File(context.filesDir, "images").apply { mkdirs() }

    fun file(name: String) = File(dir, name)

    suspend fun saveFromUri(uri: Uri): String = withContext(Dispatchers.IO) {
        val bitmap = decodeScaled(context, uri, 1600)
        writeJpeg(bitmap)
    }

    suspend fun saveFromUrl(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val bytes = response.body?.bytes() ?: return@use null
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                val sample = sampleSize(opts.outWidth, opts.outHeight, 1600)
                val bmp = BitmapFactory.decodeByteArray(
                    bytes, 0, bytes.size,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                ) ?: return@use null
                writeJpeg(bmp)
            }
        }.getOrNull()
    }

    fun saveBytes(name: String, bytes: ByteArray) {
        file(name).writeBytes(bytes)
    }

    fun delete(name: String?) {
        if (name != null) file(name).delete()
    }

    private fun writeJpeg(bitmap: Bitmap): String {
        val name = "${UUID.randomUUID()}.jpg"
        FileOutputStream(file(name)).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        return name
    }

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0 Mobile Safari/537.36"

        fun sampleSize(w: Int, h: Int, maxSide: Int): Int {
            var sample = 1
            while (max(w, h) / (sample * 2) >= maxSide) sample *= 2
            return sample
        }

        /** Lädt ein Bild verkleinert und richtig gedreht. */
        fun decodeScaled(context: Context, uri: Uri, maxSide: Int): Bitmap {
            return if (Build.VERSION.SDK_INT >= 28) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val w = info.size.width
                    val h = info.size.height
                    val longest = max(w, h)
                    if (longest > maxSide) {
                        val scale = maxSide.toFloat() / longest
                        decoder.setTargetSize((w * scale).toInt(), (h * scale).toInt())
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, opts) }
                val sample = sampleSize(opts.outWidth, opts.outHeight, maxSide)
                context.contentResolver.openInputStream(uri).use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: error(AppText.get(R.string.err_image))
            }
        }
    }
}

private val Context.settingsStore by preferencesDataStore(name = "settings")

class Settings(private val context: Context) {
    private val keyApi = stringPreferencesKey("claude_api_key")
    private val keyModel = stringPreferencesKey("claude_model")
    private val keySort = stringPreferencesKey("sort")
    private val keyNotifyShared = booleanPreferencesKey("notify_shared")
    private val keyNotifyAsked = booleanPreferencesKey("notify_asked")

    /** Benachrichtigung bei neuen geteilten Rezepten */
    val notifyShared: Flow<Boolean> = context.settingsStore.data.map { it[keyNotifyShared] ?: true }

    suspend fun setNotifyShared(value: Boolean) {
        context.settingsStore.edit { it[keyNotifyShared] = value }
    }

    /** Wurde schon einmal nach der Benachrichtigungs-Erlaubnis gefragt? */
    val notifyAsked: Flow<Boolean> = context.settingsStore.data.map { it[keyNotifyAsked] ?: false }

    suspend fun setNotifyAsked() {
        context.settingsStore.edit { it[keyNotifyAsked] = true }
    }
    private val keyIgnoredDuplicates = stringSetPreferencesKey("ignored_duplicates")

    /** Sortierung der Rezeptliste: name, newest, updated, favorites */
    val sort: Flow<String> = context.settingsStore.data.map { it[keySort] ?: "name" }

    suspend fun setSort(value: String) {
        context.settingsStore.edit { it[keySort] = value }
    }

    /** Paare, die bewusst keine Dopplung sind (DuplicateFinder.pairKey) */
    val ignoredDuplicates: Flow<Set<String>> = context.settingsStore.data.map { it[keyIgnoredDuplicates].orEmpty() }

    suspend fun ignoreDuplicate(key: String) {
        context.settingsStore.edit { it[keyIgnoredDuplicates] = it[keyIgnoredDuplicates].orEmpty() + key }
    }

    val apiKey: Flow<String> = context.settingsStore.data.map { it[keyApi].orEmpty() }
    val model: Flow<String> = context.settingsStore.data.map { it[keyModel] ?: DEFAULT_MODEL }

    suspend fun apiKeyNow() = apiKey.first()
    suspend fun modelNow() = model.first().ifBlank { DEFAULT_MODEL }

    suspend fun setApiKey(value: String) {
        context.settingsStore.edit { it[keyApi] = value.trim() }
    }

    suspend fun setModel(value: String) {
        context.settingsStore.edit { it[keyModel] = value.trim() }
    }

    companion object {
        const val DEFAULT_MODEL = "claude-sonnet-5-5"
    }
}

class RecipeRepository(
    private val db: KochbuchDatabase,
    val images: ImageStore,
) {
    private val recipes = db.recipeDao()
    private val categories = db.categoryDao()
    private val plan = db.planDao()

    fun observeRecipes() = recipes.observeAll()
    fun observeRecipe(id: String) = recipes.observe(id)
    fun observeCategories() = categories.observeAll()

    suspend fun getRecipe(id: String) = recipes.get(id)
    suspend fun getAllRecipes() = recipes.getAll()
    suspend fun getCategories() = categories.getAll()

    suspend fun setFavorite(id: String, favorite: Boolean) = recipes.setFavorite(id, favorite)

    /** Speichert einen Entwurf (neu oder geändert) und gibt die Rezept-ID zurück. */
    suspend fun saveDraft(draft: RecipeDraft, categoryIds: Set<Long>): String {
        val id = draft.id ?: UUID.randomUUID().toString()
        val old = draft.id?.let { recipes.get(it) }?.recipe

        var imageFile = draft.imageFile
        when {
            draft.imageUri != null -> imageFile = images.saveFromUri(draft.imageUri)
            draft.imageUrl != null -> imageFile = images.saveFromUrl(draft.imageUrl) ?: imageFile
        }
        if (old?.imageFile != null && old.imageFile != imageFile) images.delete(old.imageFile)

        val now = System.currentTimeMillis()
        val entity = RecipeEntity(
            id = id,
            title = draft.title.trim().ifEmpty { AppText.get(R.string.untitled) },
            description = draft.description.trim(),
            servings = draft.servings.coerceAtLeast(1),
            servingsLabel = draft.servingsLabel.trim().ifEmpty { "Portionen" },
            prepTime = draft.prepTime.trim(),
            cookTime = draft.cookTime.trim(),
            totalTime = draft.totalTime.trim(),
            ingredients = draft.ingredients.map { it.trim() }.filter { it.isNotEmpty() },
            steps = draft.steps.map { it.trim() }.filter { it.isNotEmpty() },
            notes = draft.notes.trim(),
            sourceUrl = draft.sourceUrl?.trim()?.ifEmpty { null },
            imageFile = imageFile,
            favorite = draft.favorite,
            createdAt = old?.createdAt ?: draft.createdAt ?: now,
            updatedAt = now,
        )
        recipes.save(entity, categoryIds)
        onRecipeSaved?.invoke(id)
        return id
    }

    /** Wird nach dem Speichern/Löschen aufgerufen (z. B. zum Hochladen geteilter Rezepte). */
    var onRecipeSaved: ((String) -> Unit)? = null
    var onRecipeDeleted: ((String) -> Unit)? = null

    /** Für den Backup-Import: Rezept 1:1 übernehmen. */
    suspend fun putRecipe(entity: RecipeEntity, categoryIds: Set<Long>) = recipes.save(entity, categoryIds)

    suspend fun deleteRecipe(id: String) {
        val r = recipes.get(id)
        recipes.delete(id)
        images.delete(r?.recipe?.imageFile)
        onRecipeDeleted?.invoke(id)
    }

    suspend fun addCategory(name: String): Long {
        val clean = name.trim()
        categories.getAll().firstOrNull { it.name.equals(clean, ignoreCase = true) }?.let { return it.id }
        return categories.insert(CategoryEntity(name = clean, position = categories.nextPosition()))
    }

    suspend fun renameCategory(category: CategoryEntity, name: String) =
        categories.update(listOf(category.copy(name = name.trim())))

    suspend fun deleteCategory(id: Long) = categories.delete(id)

    suspend fun moveCategory(category: CategoryEntity, delta: Int) {
        val list = categories.getAll().toMutableList()
        val index = list.indexOfFirst { it.id == category.id }
        val target = index + delta
        if (index < 0 || target !in list.indices) return
        val item = list.removeAt(index)
        list.add(target, item)
        categories.update(list.mapIndexed { i, c -> c.copy(position = i) })
    }

    // ---- Wochenplan ----

    fun observePlan() = plan.observeAll()
    fun observePlannedIds() = plan.observePlannedIds()
    suspend fun getPlan() = plan.getAll()

    suspend fun addToPlan(recipeId: String?, note: String = "") {
        plan.insert(PlanEntry(recipeId = recipeId, note = note.trim(), position = plan.nextPosition()))
    }

    suspend fun removeFromPlan(entryId: Long) = plan.delete(entryId)
    suspend fun removeRecipeFromPlan(recipeId: String) = plan.deleteByRecipe(recipeId)
    suspend fun clearPlan() = plan.clear()

    suspend fun movePlanEntry(entryId: Long, delta: Int) {
        val list = plan.getAll().map { it.entry }.toMutableList()
        val index = list.indexOfFirst { it.id == entryId }
        val target = index + delta
        if (index < 0 || target !in list.indices) return
        val item = list.removeAt(index)
        list.add(target, item)
        plan.update(list.mapIndexed { i, e -> e.copy(position = i) })
    }

    suspend fun findBySourceUrl(url: String) = recipes.findIdBySourceUrl(url)

    /** Vermutliche Dopplungen (ohne die bewusst ignorierten Paare). */
    fun findDuplicates(list: List<RecipeWithCategories>, ignored: Set<String>) =
        de.hko.kochbuch.domain.DuplicateFinder.find(
            list.map { de.hko.kochbuch.domain.DuplicateFinder.Item(it.recipe.id, it.recipe.title, it.recipe.sourceUrl, it.recipe.ingredients) },
            ignored,
        )

    /**
     * Benennt selbst eingetragene Quellen um bzw. legt sie zusammen.
     * Seitenangaben bleiben erhalten: "Omas Backbuch, S. 12" -> "Omas Backbuch (2. Auflage), S. 12".
     * Gibt die Anzahl geänderter Rezepte zurück.
     */
    suspend fun renameSources(oldNames: Collection<String>, newName: String): Int {
        val target = newName.trim()
        if (target.isEmpty()) return 0
        val now = System.currentTimeMillis()
        var changed = 0
        for (rc in recipes.getAll()) {
            val source = rc.recipe.sourceUrl ?: continue
            if (de.hko.kochbuch.util.Links.isWebUrl(source)) continue
            val name = de.hko.kochbuch.util.Links.sourceName(source)
            if (name !in oldNames || name == target) continue
            val suffix = if (source.startsWith(name)) source.substring(name.length) else ""
            recipes.updateSource(rc.recipe.id, target + suffix, now)
            changed++
        }
        return changed
    }

    /** Kategorie-Vorschlag für einen neuen Entwurf (Quelle + Stichworte im Titel). */
    suspend fun guessCategoryIds(draft: RecipeDraft): Set<Long> {
        val existing = categories.getAll()
        val names = de.hko.kochbuch.domain.CategoryGuesser.guess(
            draft.title, draft.categoryNames, existing.map { it.name },
        )
        return existing.filter { c -> names.any { it.equals(c.name, ignoreCase = true) } }.map { it.id }.toSet()
    }

    /** Ordnet Kategorienamen (z. B. aus Import/KI) bestehenden Kategorien zu. */
    suspend fun matchCategoryIds(names: List<String>): Set<Long> {
        val all = categories.getAll()
        return names.mapNotNull { n ->
            all.firstOrNull { it.name.equals(n.trim(), ignoreCase = true) }?.id
        }.toSet()
    }
}
