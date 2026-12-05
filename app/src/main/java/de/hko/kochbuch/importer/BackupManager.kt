package de.hko.kochbuch.importer

import de.hko.kochbuch.util.AppText
import de.hko.kochbuch.R
import android.content.Context
import android.net.Uri
import de.hko.kochbuch.data.RecipeEntity
import de.hko.kochbuch.data.RecipeWithCategories
import de.hko.kochbuch.data.RecipeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Sicherung als ZIP:
 *   recipes.json  – alle Rezepte im schema.org/Recipe-Format (+ App-eigene Zusatzfelder)
 *   images/…      – die Rezeptfotos
 */
class BackupManager(
    private val context: Context,
    private val repository: RecipeRepository,
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    data class ImportResult(val added: Int, val updated: Int, val skipped: Int)

    suspend fun export(target: Uri): Int = withContext(Dispatchers.IO) {
        val recipes = repository.getAllRecipes()
        val categories = repository.getCategories()
        val plan = repository.getPlan()
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT)

        val root = buildJsonObject {
            put("format", FORMAT)
            put("version", 1)
            put("exportedAt", iso.format(Date()))
            putJsonArray("categories") { categories.forEach { add(kotlinx.serialization.json.JsonPrimitive(it.name)) } }
            putJsonArray("plan") {
                plan.forEach { p ->
                    addJsonObject {
                        p.entry.recipeId?.let { put("recipeId", it) }
                        put("note", p.entry.note)
                    }
                }
            }
            putJsonArray("recipes") {
                recipes.forEach { rc -> add(recipeJson(rc)) }
            }
        }

        val out = context.contentResolver.openOutputStream(target)
            ?: throw IOException(AppText.get(R.string.err_write_file))
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("recipes.json"))
            zip.write(json.encodeToString(JsonObject.serializer(), root).toByteArray())
            zip.closeEntry()
            recipes.mapNotNull { it.recipe.imageFile }.forEach { name ->
                val file = repository.images.file(name)
                if (file.exists()) {
                    zip.putNextEntry(ZipEntry("images/$name"))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        recipes.size
    }

    suspend fun import(source: Uri): ImportResult = withContext(Dispatchers.IO) {
        var recipesJson: String? = null
        val input = context.contentResolver.openInputStream(source)
            ?: throw IOException(AppText.get(R.string.err_open_file))
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                when {
                    name == "recipes.json" -> recipesJson = zip.readBytes().decodeToString()
                    name.startsWith("images/") && !entry.isDirectory -> {
                        val fileName = name.removePrefix("images/")
                        // Nur einfache Dateinamen zulassen
                        if (fileName.isNotEmpty() && !fileName.contains('/') && !fileName.contains("..")) {
                            repository.images.saveBytes(fileName, zip.readBytes())
                        }
                    }
                }
                entry = zip.nextEntry
            }
        }
        val text = recipesJson ?: throw IOException(AppText.get(R.string.err_no_backup))
        val root = json.parseToJsonElement(text).jsonObject
        if (root["format"]?.jsonPrimitive?.content != FORMAT) throw IOException(AppText.get(R.string.err_unknown_format))

        (root["categories"] as? JsonArray)?.forEach { repository.addCategory(it.jsonPrimitive.content) }

        var added = 0
        var updated = 0
        var skipped = 0
        root["recipes"]!!.jsonArray.forEach { element ->
            val obj = element.jsonObject
            val extra = obj["x_kochbuch"]?.jsonObject
            val draft = SchemaRecipe.toDraft(obj, null)
            val id = SchemaRecipe.text(obj["identifier"]) ?: UUID.randomUUID().toString()
            val updatedAt = extra?.get("updatedAt")?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis()

            val existing = repository.getRecipe(id)
            if (existing != null && existing.recipe.updatedAt >= updatedAt) {
                skipped++
                return@forEach
            }
            val image = SchemaRecipe.text(obj["image"])?.removePrefix("images/")
                ?.takeIf { repository.images.file(it).exists() }

            val entity = RecipeEntity(
                id = id,
                title = draft.title,
                description = draft.description,
                servings = extra?.get("servings")?.jsonPrimitive?.intOrNull ?: draft.servings,
                servingsLabel = extra?.get("servingsLabel")?.jsonPrimitive?.content ?: draft.servingsLabel,
                // Zeiten wurden als Klartext exportiert
                prepTime = SchemaRecipe.text(obj["prepTime"]).orEmpty(),
                cookTime = SchemaRecipe.text(obj["cookTime"]).orEmpty(),
                totalTime = SchemaRecipe.text(obj["totalTime"]).orEmpty(),
                ingredients = SchemaRecipe.strings(obj["recipeIngredient"]),
                steps = draft.steps,
                notes = extra?.get("notes")?.jsonPrimitive?.content.orEmpty(),
                sourceUrl = SchemaRecipe.text(obj["url"]),
                imageFile = image,
                favorite = extra?.get("favorite")?.jsonPrimitive?.booleanOrNull ?: false,
                createdAt = extra?.get("createdAt")?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis(),
                updatedAt = updatedAt,
            )
            val categoryIds = SchemaRecipe.strings(obj["recipeCategory"])
                .map { repository.addCategory(it) }.toSet()
            repository.putRecipe(entity, categoryIds)
            if (existing != null) updated++ else added++
        }
        // Wochenplan: fehlende Einträge ergänzen
        val existingPlan = repository.getPlan()
        (root["plan"] as? JsonArray)?.forEach { element ->
            val obj = element.jsonObject
            val recipeId = SchemaRecipe.text(obj["recipeId"])
            val note = SchemaRecipe.text(obj["note"]).orEmpty()
            val already = existingPlan.any {
                (recipeId != null && it.entry.recipeId == recipeId) ||
                    (recipeId == null && it.entry.recipeId == null && it.entry.note == note)
            }
            val recipeExists = recipeId == null || repository.getRecipe(recipeId) != null
            if (!already && recipeExists && (recipeId != null || note.isNotBlank())) {
                repository.addToPlan(recipeId, note)
            }
        }

        ImportResult(added, updated, skipped)
    }

    companion object {
        const val FORMAT = "kochbuch-backup"

        /** Ein Rezept im schema.org-Format (für ZIP-Export und Teilen). */
        fun recipeJson(rc: RecipeWithCategories): JsonObject {
            val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT)
            val r = rc.recipe
            return buildJsonObject {
                put("@context", "https://schema.org")
                put("@type", "Recipe")
                put("identifier", r.id)
                put("name", r.title)
                put("description", r.description)
                put("recipeYield", "${r.servings} ${r.servingsLabel}")
                put("prepTime", r.prepTime)
                put("cookTime", r.cookTime)
                put("totalTime", r.totalTime)
                putJsonArray("recipeIngredient") { r.ingredients.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
                putJsonArray("recipeInstructions") {
                    r.steps.forEach { step ->
                        addJsonObject {
                            put("@type", "HowToStep")
                            put("text", step)
                        }
                    }
                }
                putJsonArray("recipeCategory") { rc.categories.forEach { add(kotlinx.serialization.json.JsonPrimitive(it.name)) } }
                r.sourceUrl?.let { put("url", it) }
                r.imageFile?.let { put("image", "images/$it") }
                put("dateCreated", iso.format(Date(r.createdAt)))
                put("dateModified", iso.format(Date(r.updatedAt)))
                putJsonObject("x_kochbuch") {
                    put("servings", r.servings)
                    put("servingsLabel", r.servingsLabel)
                    put("notes", r.notes)
                    put("favorite", r.favorite)
                    put("createdAt", r.createdAt)
                    put("updatedAt", r.updatedAt)
                }
            }
        }
    }
}
