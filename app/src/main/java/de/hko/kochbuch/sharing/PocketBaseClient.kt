package de.hko.kochbuch.sharing

import de.hko.kochbuch.R
import de.hko.kochbuch.util.AppText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException

/** Fehler vom Server, mit lesbarer Meldung. */
class PocketBaseException(val status: Int, message: String) : IOException(message)

/**
 * Schlanker Zugriff auf die PocketBase-REST-API (nur was die App braucht).
 * Doku: https://pocketbase.io/docs/api-records/
 */
class PocketBaseClient(private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    data class Member(val id: String, val name: String, val avatarUrl: String?)

    /** Geteiltes Rezept (Übersicht). */
    data class SharedSummary(
        val id: String,
        val ownerId: String,
        val title: String,
        val thumbUrl: String?,
        val imageUrl: String?,
        val categories: List<String>,
        val sourceName: String,
        val updated: String,
        val created: String = "",
    )
    data class Auth(val token: String, val record: JsonObject)

    companion object {
        /** Adresse vereinheitlichen und prüfen. Unverschlüsselt (http) nur im Heimnetz. */
        fun normalizeServer(input: String): String {
            var s = input.trim().trimEnd('/')
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) {
                s = (if (isLocalHost(s.substringBefore('/').substringBefore(':'))) "http://" else "https://") + s
            }
            val url = s.toHttpUrlOrNull() ?: throw IOException(AppText.get(R.string.share_err_address))
            if (!url.isHttps && !isLocalHost(url.host)) throw IOException(AppText.get(R.string.share_err_https))
            return s
        }

        private fun isLocalHost(host: String): Boolean {
            val h = host.lowercase()
            if (h == "localhost" || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".fritz.box")) return true
            val parts = h.split('.').mapNotNull { it.toIntOrNull() }
            if (parts.size != 4) return false
            return parts[0] == 10 || (parts[0] == 192 && parts[1] == 168) ||
                (parts[0] == 172 && parts[1] in 16..31) || parts[0] == 127
        }
    }

    // ---- Benutzer ----

    suspend fun register(server: String, email: String, password: String, name: String, inviteCode: String): JsonObject {
        val body = buildJsonObject {
            put("email", email)
            put("password", password)
            put("passwordConfirm", password)
            put("name", name)
            put("inviteCode", inviteCode)
        }
        return call(post(server, "/api/collections/users/records", body.toString().toJsonBody()), null)
    }

    suspend fun login(server: String, email: String, password: String): Auth {
        val body = buildJsonObject {
            put("identity", email)
            put("password", password)
        }
        val res = call(post(server, "/api/collections/users/auth-with-password", body.toString().toJsonBody()), null)
        return Auth(res["token"]!!.jsonPrimitive.content, res["record"]!!.jsonObject)
    }

    suspend fun updateProfile(server: String, token: String, userId: String, name: String?, avatar: File?): JsonObject {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
        name?.let { form.addFormDataPart("name", it) }
        avatar?.let { form.addFormDataPart("avatar", "avatar.jpg", it.asRequestBody("image/jpeg".toMediaType())) }
        val request = Request.Builder().url(server + "/api/collections/users/records/$userId")
            .patch(form.build()).build()
        return call(request, token)
    }

    suspend fun deleteUser(server: String, token: String, userId: String) {
        call(Request.Builder().url(server + "/api/collections/users/records/$userId").delete().build(), token)
    }

    suspend fun groupName(server: String, token: String, groupId: String): String? = runCatching {
        call(Request.Builder().url(server + "/api/collections/share_groups/records/$groupId").get().build(), token)["name"]
            ?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    suspend fun members(server: String, token: String): List<Member> {
        val items = listAll(server, token, "users", fields = "id,name,avatar,collectionId", sort = "name")
        return items.map { o ->
            val id = o["id"]!!.jsonPrimitive.content
            val avatar = o["avatar"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
            Member(
                id = id,
                name = o["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                avatarUrl = avatar?.let { "$server/api/files/users/$id/$it?thumb=200x200" },
            )
        }
    }

    // ---- Geteilte Rezepte ----

    /** Anzahl geteilter Rezepte je Besitzer. */
    suspend fun sharedCounts(server: String, token: String): Map<String, Int> =
        listAll(server, token, "shared_recipes", fields = "id,owner")
            .groupingBy { it["owner"]?.jsonPrimitive?.contentOrNull.orEmpty() }.eachCount()

    suspend fun findShared(server: String, token: String, ownerId: String, localId: String): String? {
        val filter = "owner = \"$ownerId\" && localId = \"${localId.replace("\"", "")}\""
        return listAll(server, token, "shared_recipes", fields = "id", filter = filter)
            .firstOrNull()?.get("id")?.jsonPrimitive?.content
    }

    /** Legt ein geteiltes Rezept an oder aktualisiert es. Gibt die Server-ID zurück. */
    suspend fun upsertShared(
        server: String,
        token: String,
        remoteId: String?,
        fields: Map<String, String>,
        image: File?,
    ): String {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
        fields.forEach { (k, v) -> form.addFormDataPart(k, v) }
        if (image != null && image.exists()) {
            form.addFormDataPart("image", "image.jpg", image.asRequestBody("image/jpeg".toMediaType()))
        } else {
            form.addFormDataPart("image", "") // vorhandenes Bild entfernen
        }
        val body = form.build()
        if (remoteId != null) {
            try {
                val res = call(
                    Request.Builder().url(server + "/api/collections/shared_recipes/records/$remoteId").patch(body).build(),
                    token,
                )
                return res["id"]!!.jsonPrimitive.content
            } catch (e: PocketBaseException) {
                if (e.status != 404) throw e // 404: auf dem Server gelöscht -> neu anlegen
            }
        }
        val res = call(Request.Builder().url(server + "/api/collections/shared_recipes/records").post(body).build(), token)
        return res["id"]!!.jsonPrimitive.content
    }

    suspend fun listShared(server: String, token: String, ownerId: String): List<SharedSummary> =
        listAll(
            server, token, "shared_recipes",
            fields = "id,owner,title,image,categories,sourceName,updated",
            filter = "owner = \"${ownerId.replace("\"", "")}\"",
            sort = "title",
        ).map { summary(server, it) }

    /** Alle geteilten Rezepte der Gruppe (die API-Regeln begrenzen auf die eigene Gruppe). */
    suspend fun listAllShared(server: String, token: String): List<SharedSummary> =
        listAll(
            server, token, "shared_recipes",
            fields = "id,owner,title,image,categories,sourceName,updated,created",
            sort = "-created",
        ).map { summary(server, it) }

    /** Ein geteiltes Rezept komplett (Übersicht + Rezeptdaten). */
    suspend fun getShared(server: String, token: String, id: String): Pair<SharedSummary, JsonObject> {
        val o = call(Request.Builder().url(server + "/api/collections/shared_recipes/records/$id").get().build(), token)
        val data = o["data"]?.let { runCatching { it.jsonObject }.getOrNull() } ?: JsonObject(emptyMap())
        return summary(server, o) to data
    }

    private fun summary(server: String, o: JsonObject): SharedSummary {
        val id = o["id"]!!.jsonPrimitive.content
        val image = o["image"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
        val base = image?.let { "$server/api/files/shared_recipes/$id/$it" }
        return SharedSummary(
            id = id,
            ownerId = o["owner"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            title = o["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            thumbUrl = base?.let { "$it?thumb=400x300" },
            imageUrl = base,
            categories = runCatching { o["categories"]!!.jsonArray.map { it.jsonPrimitive.content } }.getOrDefault(emptyList()),
            sourceName = o["sourceName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            updated = o["updated"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            created = o["created"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        )
    }

    suspend fun deleteShared(server: String, token: String, remoteId: String) {
        try {
            call(Request.Builder().url(server + "/api/collections/shared_recipes/records/$remoteId").delete().build(), token)
        } catch (e: PocketBaseException) {
            if (e.status != 404) throw e // schon weg
        }
    }

    // ---- Technik ----

    private suspend fun listAll(
        server: String,
        token: String,
        collection: String,
        fields: String,
        filter: String? = null,
        sort: String? = null,
    ): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        var page = 1
        while (true) {
            val url = (server + "/api/collections/$collection/records").toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("page", page.toString())
                .addQueryParameter("perPage", "500")
                .addQueryParameter("fields", fields)
                .addQueryParameter("skipTotal", "false")
                .apply {
                    filter?.let { addQueryParameter("filter", it) }
                    sort?.let { addQueryParameter("sort", it) }
                }.build()
            val res = call(Request.Builder().url(url).get().build(), token)
            out += res["items"]!!.jsonArray.map { it.jsonObject }
            val totalPages = res["totalPages"]?.jsonPrimitive?.intOrNull ?: 1
            if (page >= totalPages) break
            page++
        }
        return out
    }

    private fun post(server: String, path: String, body: RequestBody) =
        Request.Builder().url(server + path).post(body).build()

    private fun String.toJsonBody() = toRequestBody("application/json".toMediaType())

    private suspend fun call(request: Request, token: String?): JsonObject = withContext(Dispatchers.IO) {
        val req = if (token != null) request.newBuilder().header("Authorization", token).build() else request
        try {
            http.newCall(req).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val parsed = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
                    // Feldfehler bevorzugen ("data": {"name": {"message": …}}), sonst allgemeine Meldung
                    val fieldMessage = parsed?.get("data")?.let { d ->
                        runCatching {
                            d.jsonObject.values.firstOrNull()?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                        }.getOrNull()
                    }
                    val message = fieldMessage ?: parsed?.get("message")?.jsonPrimitive?.contentOrNull
                        ?: "HTTP ${response.code}"
                    throw PocketBaseException(response.code, message)
                }
                if (text.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(text).jsonObject
            }
        } catch (e: PocketBaseException) {
            throw e
        } catch (e: IOException) {
            throw IOException(AppText.get(R.string.share_err_offline, e.message ?: ""), e)
        }
    }
}
