package de.hko.kochbuch.importer

import de.hko.kochbuch.util.AppLanguage
import de.hko.kochbuch.util.AppText
import de.hko.kochbuch.R
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import de.hko.kochbuch.data.ImageStore
import de.hko.kochbuch.data.RecipeDraft
import de.hko.kochbuch.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Rezepterkennung mit der Claude-API (optional, braucht eigenen API-Schlüssel). */
class ClaudeClient(
    private val context: Context,
    private val http: OkHttpClient,
    private val settings: Settings,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun isConfigured() = settings.apiKeyNow().isNotBlank()

    suspend fun recipeFromImages(uris: List<Uri>, categories: List<String>): RecipeDraft {
        val images = withContext(Dispatchers.IO) {
            uris.map { uri ->
                val bmp = ImageStore.decodeScaled(context, uri, 1568)
                val out = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            }
        }
        val content = buildJsonObject {
            putJsonArray("content") {
                images.forEach { data ->
                    addJsonObject {
                        put("type", "image")
                        putJsonObject("source") {
                            put("type", "base64")
                            put("media_type", "image/jpeg")
                            put("data", data)
                        }
                    }
                }
                addJsonObject {
                    put("type", "text")
                    put(
                        "text",
                        if (images.size > 1) {
                            "Die Fotos zeigen zusammen EIN Rezept (z. B. mehrere Seiten). Lies es vollständig aus."
                        } else {
                            "Lies das Rezept auf dem Foto vollständig aus."
                        },
                    )
                }
            }
        }
        return ask(content, categories)
    }

    suspend fun recipeFromText(pageText: String, categories: List<String>): RecipeDraft {
        val content = buildJsonObject {
            putJsonArray("content") {
                addJsonObject {
                    put("type", "text")
                    put("text", "Hier ist der Text einer Webseite. Lies das Rezept daraus aus.\n\n$pageText")
                }
            }
        }
        return ask(content, categories)
    }

    /** Schickt eine Anfrage an Claude und gibt die Textantwort zurück. */
    suspend fun complete(system: String, content: JsonElement, maxTokens: Int): String {
        val key = settings.apiKeyNow()
        if (key.isBlank()) throw IOException(AppText.get(R.string.err_no_key))
        val model = settings.modelNow()

        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", maxTokens)
            put("system", system)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", content)
                }
            }
        }.toString()

        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", key)
            .header("anthropic-version", "2023-06-01")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

        val responseText = withContext(Dispatchers.IO) {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val message = runCatching {
                        json.parseToJsonElement(text).jsonObject["error"]!!.jsonObject["message"]!!.jsonPrimitive.content
                    }.getOrDefault(text.take(200))
                    throw IOException(
                        when (response.code) {
                            401 -> AppText.get(R.string.err_key_invalid)
                            404 -> AppText.get(R.string.err_model, model)
                            429 -> AppText.get(R.string.err_rate)
                            529, 503 -> AppText.get(R.string.err_overloaded)
                            else -> "Claude-Fehler ${response.code}: $message"
                        },
                    )
                }
                text
            }
        }

        val root = json.parseToJsonElement(responseText).jsonObject
        return root["content"]!!.jsonArray
            .map { it.jsonObject }
            .filter { it["type"]?.jsonPrimitive?.content == "text" }
            .joinToString("") { it["text"]!!.jsonPrimitive.content }
    }

    private suspend fun ask(userContent: JsonObject, categories: List<String>): RecipeDraft {
        val answer = complete(systemPrompt(categories), userContent["content"]!!, 8000)

        val start = answer.indexOf('{')
        val end = answer.lastIndexOf('}')
        if (start < 0 || end <= start) throw IOException(AppText.get(R.string.err_not_recipe))
        val obj = json.parseToJsonElement(answer.substring(start, end + 1)).jsonObject

        obj["error"]?.let { throw IOException(it.jsonPrimitive.content) }

        fun str(name: String) = SchemaRecipe.text(obj[name]).orEmpty().trim()
        return RecipeDraft(
            title = str("title"),
            description = str("description"),
            servings = obj["servings"]?.jsonPrimitive?.intOrNull ?: 4,
            servingsLabel = str("servingsLabel").ifEmpty { "Portionen" },
            prepTime = str("prepTime"),
            cookTime = str("cookTime"),
            totalTime = str("totalTime"),
            ingredients = SchemaRecipe.strings(obj["ingredients"]),
            steps = SchemaRecipe.strings(obj["steps"]),
            notes = str("notes"),
            categoryNames = SchemaRecipe.strings(obj["categories"]),
        )
    }

    private fun systemPrompt(categories: List<String>) = """
        Du liest Kochrezepte aus Fotos oder Texten aus und gibst sie strukturiert zurück.
        Antworte AUSSCHLIESSLICH mit einem JSON-Objekt, ohne weiteren Text, in diesem Format:
        {
          "title": "Name des Rezepts",
          "description": "kurze Beschreibung oder leer",
          "servings": 4,
          "servingsLabel": "Portionen",
          "prepTime": "z. B. 20 Min. oder leer",
          "cookTime": "",
          "totalTime": "",
          "ingredients": ["200 g Mehl", "1 ½ EL Olivenöl", "Für die Soße:", "1 Zwiebel"],
          "steps": ["Erster Arbeitsschritt.", "Zweiter Arbeitsschritt."],
          "notes": "Tipps oder leer",
          "categories": []
        }
        Regeln:
        - Jede Zutat ist ein eigener Eintrag im Format "Menge Einheit Zutat" (Menge zuerst!),
          damit Mengen später umgerechnet werden können. Mengen genau übernehmen, nicht umrechnen.
        - Zwischenüberschriften bei Zutaten als eigener Eintrag mit Doppelpunkt am Ende ("Für den Teig:").
        - "servings" ist die Anzahl Portionen/Stück, für die das Rezept geschrieben ist (Zahl). Wenn nicht angegeben: 4.
          "servingsLabel" ist die Einheit dazu (z. B. "Portionen", "Stück", "Personen").
        - Arbeitsschritte vollständig und sinngemäß wörtlich übernehmen, ein Schritt pro Eintrag, ohne Nummerierung.
          Offensichtliche Erkennungs- oder Tippfehler korrigieren.
        - Sprache: Deutsch (wenn das Rezept in einer anderen Sprache ist, ins Deutsche übersetzen).
        - "categories": wähle passende aus dieser Liste (oder leer lassen): ${categories.joinToString(", ") { "\"$it\"" }}
        - Wenn kein Rezept zu erkennen ist, antworte mit {"error": "kurze Begründung auf ${if (AppLanguage.effective(context) == "en") "Englisch" else "Deutsch"}"}.
    """.trimIndent()
}
