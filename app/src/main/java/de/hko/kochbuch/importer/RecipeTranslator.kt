package de.hko.kochbuch.importer

import android.content.Context
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import de.hko.kochbuch.R
import de.hko.kochbuch.data.RecipeEntity
import de.hko.kochbuch.util.AppText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

/** Texte eines Rezepts, die übersetzt werden. */
@Serializable
data class RecipeTexts(
    val title: String,
    val description: String,
    val servingsLabel: String,
    val ingredients: List<String>,
    val steps: List<String>,
    val notes: String,
) {
    fun applyTo(r: RecipeEntity) = r.copy(
        title = title.ifBlank { r.title },
        description = description,
        servingsLabel = servingsLabel.ifBlank { r.servingsLabel },
        ingredients = ingredients,
        steps = steps,
        notes = notes,
    )

    companion object {
        fun of(r: RecipeEntity) = RecipeTexts(r.title, r.description, r.servingsLabel, r.ingredients, r.steps, r.notes)
    }
}

@Serializable
data class Translated(val texts: RecipeTexts, val sourceLang: String, val engine: String)

/** Anzeige-Einstellungen pro Rezept (ändern das gespeicherte Rezept nicht). */
@Serializable
data class ViewOptions(val metric: Boolean = false, val translate: Boolean = false)

class AlreadyInLanguageException : IOException()

/**
 * Übersetzt Rezepte zur Anzeige. Mit Claude-Schlüssel über Claude (bessere Küchensprache),
 * sonst kostenlos auf dem Gerät mit ML Kit (Sprachpaket wird einmalig geladen, ca. 30 MB).
 * Ergebnisse werden zwischengespeichert, damit nichts doppelt übersetzt wird.
 */
class RecipeTranslator(private val context: Context, private val claude: ClaudeClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val cacheDir = File(context.filesDir, "translations")
    private val optionsFile = File(context.filesDir, "recipe_view.json")
    private val options = MutableStateFlow(loadOptions())

    fun options(recipeId: String): Flow<ViewOptions> =
        options.map { it[recipeId] ?: ViewOptions() }.distinctUntilChanged()

    suspend fun setOptions(recipeId: String, value: ViewOptions) {
        val map = options.value.toMutableMap()
        if (value == ViewOptions()) map.remove(recipeId) else map[recipeId] = value
        options.value = map
        withContext(Dispatchers.IO) {
            runCatching { optionsFile.writeText(json.encodeToString(map)) }
        }
    }

    private fun loadOptions(): Map<String, ViewOptions> = runCatching {
        json.decodeFromString<Map<String, ViewOptions>>(optionsFile.readText())
    }.getOrDefault(emptyMap())

    /** Sprache eines Rezepts erkennen (z. B. "en"), null wenn unklar. */
    suspend fun detectLanguage(r: RecipeEntity): String? {
        val sample = (listOf(r.title) + r.ingredients.take(8) + r.steps.take(3)).joinToString("\n").take(1000)
        if (sample.isBlank()) return null
        return runCatching {
            val client = LanguageIdentification.getClient()
            try {
                client.identifyLanguage(sample).await().takeIf { it != "und" }?.substringBefore('-')
            } finally {
                client.close()
            }
        }.getOrNull()
    }

    suspend fun translate(texts: RecipeTexts, target: String): Translated {
        val prepared = adjustUnits(texts, target)
        val hash = sha(json.encodeToString(prepared) + "|" + target)
        val cached = File(cacheDir, "$hash.json")
        withContext(Dispatchers.IO) {
            runCatching { json.decodeFromString<Translated>(cached.readText()) }.getOrNull()
        }?.let { return it }

        val result = if (claude.isConfigured()) viaClaude(prepared, target) else viaMlKit(prepared, target)
        withContext(Dispatchers.IO) {
            runCatching {
                cacheDir.mkdirs()
                cached.writeText(json.encodeToString(result))
            }
        }
        return result
    }

    // ---------- Claude ----------

    private suspend fun viaClaude(t: RecipeTexts, target: String): Translated {
        val language = Locale(target).getDisplayLanguage(Locale.ENGLISH)
        val system = """
            You translate cooking recipes into $language.
            Reply ONLY with one JSON object with exactly these keys:
            {"sourceLanguage": "ISO 639-1 code of the original", "title": "", "description": "",
             "servingsLabel": "", "ingredients": [], "steps": [], "notes": ""}
            Rules:
            - Translate naturally, the way a cookbook in $language would phrase it.
            - Keep every number and amount exactly as it is. Do NOT convert units.
            - Write unit abbreviations as usual in $language (e.g. German: EL, TL, Tasse, Prise).
            - Keep the number and order of entries in "ingredients" and "steps" exactly the same.
            - Empty strings stay empty.
        """.trimIndent()
        val answer = claude.complete(system, JsonPrimitive(json.encodeToString(t)), 8000)
        val start = answer.indexOf('{')
        val end = answer.lastIndexOf('}')
        if (start < 0 || end <= start) throw IOException(AppText.get(R.string.translate_failed))
        val obj = json.parseToJsonElement(answer.substring(start, end + 1))
        val o = obj as? kotlinx.serialization.json.JsonObject ?: throw IOException(AppText.get(R.string.translate_failed))
        fun str(k: String) = SchemaRecipe.text(o[k]).orEmpty().trim()
        fun list(k: String, fallback: List<String>) =
            SchemaRecipe.strings(o[k]).takeIf { it.size == fallback.size } ?: SchemaRecipe.strings(o[k]).ifEmpty { fallback }
        val texts = RecipeTexts(
            title = str("title").ifEmpty { t.title },
            description = str("description"),
            servingsLabel = str("servingsLabel").ifEmpty { t.servingsLabel },
            ingredients = list("ingredients", t.ingredients),
            steps = list("steps", t.steps),
            notes = str("notes"),
        )
        return Translated(texts, str("sourceLanguage").lowercase().take(2), "Claude")
    }

    // ---------- ML Kit (auf dem Gerät) ----------

    private suspend fun viaMlKit(t: RecipeTexts, target: String): Translated {
        val probe = RecipeEntity(id = "", title = t.title, ingredients = t.ingredients, steps = t.steps)
        val source = detectLanguage(probe) ?: "en"
        if (source == target) throw AlreadyInLanguageException()
        val src = TranslateLanguage.fromLanguageTag(source)
            ?: throw IOException(AppText.get(R.string.translate_unsupported, Locale(source).displayLanguage))
        val dst = TranslateLanguage.fromLanguageTag(target)
            ?: throw IOException(AppText.get(R.string.translate_unsupported, Locale(target).displayLanguage))
        val translator = Translation.getClient(
            TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(dst).build(),
        )
        try {
            try {
                translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
            } catch (e: Exception) {
                throw IOException(AppText.get(R.string.translate_download_failed))
            }
            suspend fun tr(s: String): String = if (s.isBlank()) s else translator.translate(s).await()
            val texts = RecipeTexts(
                title = tr(t.title),
                description = tr(t.description),
                servingsLabel = tr(t.servingsLabel),
                ingredients = t.ingredients.map { tr(it) },
                steps = t.steps.map { tr(it) },
                notes = t.notes.split("\n").map { tr(it) }.joinToString("\n"),
            )
            return Translated(adjustUnits(texts, target), source, "ML Kit")
        } finally {
            translator.close()
        }
    }

    /** Löffel-Abkürzungen in der Zielsprache – damit "2 tbsp" zu "2 EL" wird. */
    private fun adjustUnits(t: RecipeTexts, target: String): RecipeTexts {
        val rules: List<Pair<Regex, String>> = when (target) {
            "de" -> listOf(
                Regex("(?<=\\d|\\d )(?:tbsp?s?|tablespoons?|tbs)\\.?(?![a-zA-Z])", RegexOption.IGNORE_CASE) to "EL",
                Regex("(?<=\\d|\\d )(?:tsp?s?|teaspoons?)\\.?(?![a-zA-Z])", RegexOption.IGNORE_CASE) to "TL",
            )
            "en" -> listOf(
                Regex("(?<=\\d|\\d )(?:EL|Esslöffel)(?![a-zA-Zä])") to "tbsp",
                Regex("(?<=\\d|\\d )(?:TL|Teelöffel)(?![a-zA-Zä])") to "tsp",
            )
            else -> emptyList()
        }
        if (rules.isEmpty()) return t
        fun fix(s: String) = rules.fold(s) { acc, (re, rep) -> re.replace(acc, rep) }
        return t.copy(ingredients = t.ingredients.map(::fix), steps = t.steps.map(::fix))
    }

    private fun sha(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
}
