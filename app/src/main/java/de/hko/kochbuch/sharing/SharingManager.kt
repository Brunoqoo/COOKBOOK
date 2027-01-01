package de.hko.kochbuch.sharing

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import de.hko.kochbuch.data.ImageStore
import de.hko.kochbuch.data.KochbuchDatabase
import de.hko.kochbuch.data.RecipeRepository
import de.hko.kochbuch.data.RecipeDraft
import de.hko.kochbuch.data.SharedOrigin
import de.hko.kochbuch.data.SharedState
import de.hko.kochbuch.importer.BackupManager
import de.hko.kochbuch.importer.SchemaRecipe
import de.hko.kochbuch.util.Links
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.security.SecureRandom
import java.util.UUID

private val Context.sharingStore by preferencesDataStore(name = "sharing")

/** Zugangsdaten zum Teilen-Server (bleiben nur auf diesem Handy). */
data class SharingAccount(
    val server: String,
    val userId: String,
    val email: String,
    val password: String,
    val name: String,
    val groupId: String,
    val groupName: String,
    val avatarUrl: String?,
)

/**
 * Rezepte mit der Gruppe teilen: Beitreten, Profil, Hochladen, Löschen, Mitglieder.
 * Uploads laufen im Hintergrund und werden wiederholt, wenn der Server nicht erreichbar war.
 */
class SharingManager(
    private val context: Context,
    private val db: KochbuchDatabase,
    private val repository: RecipeRepository,
    private val client: PocketBaseClient,
    private val scope: CoroutineScope,
) {
    private val states = db.sharedStateDao()
    private val originDao = db.sharedOriginDao()

    /** remoteId -> Herkunft (welche fremden Rezepte schon übernommen sind) */
    val origins: Flow<Map<String, SharedOrigin>> = originDao.observeAll().map { list -> list.associateBy { it.remoteId } }

    fun originOf(recipeId: String): Flow<SharedOrigin?> = originDao.observe(recipeId)

    /** Übernommene Rezepte mit neuer Version: lokale Rezept-ID -> neuer Versionsstand */
    private val _updates = MutableStateFlow<Map<String, String>>(emptyMap())
    val updates: StateFlow<Map<String, String>> = _updates
    private var lastUpdateCheck = 0L
    private val mutex = Mutex()
    private var token: String? = null
    private var tokenTime = 0L

    private object Keys {
        val server = stringPreferencesKey("server")
        val userId = stringPreferencesKey("userId")
        val email = stringPreferencesKey("email")
        val password = stringPreferencesKey("password")
        val name = stringPreferencesKey("name")
        val groupId = stringPreferencesKey("groupId")
        val groupName = stringPreferencesKey("groupName")
        val avatarUrl = stringPreferencesKey("avatarUrl")
        val seen = stringSetPreferencesKey("seenShared")
        val notified = stringSetPreferencesKey("notifiedShared")
        val seenInit = booleanPreferencesKey("seenInit")
    }

    /** Ein geteiltes Rezept eines anderen Mitglieds mit Namen des Erstellers. */
    data class FeedItem(val recipe: PocketBaseClient.SharedSummary, val ownerName: String, val ownerAvatar: String?)

    private val _feed = MutableStateFlow<List<FeedItem>?>(null)
    /** Rezepte der anderen Mitglieder (null = noch nicht geladen) */
    val feed: StateFlow<List<FeedItem>?> = _feed

    /** Bereits angesehene geteilte Rezepte (Server-IDs) */
    val seen: Flow<Set<String>> = context.sharingStore.data.map { it[Keys.seen].orEmpty() }

    /** Anzahl neuer, noch nicht angesehener Rezepte der anderen */
    val unseenCount: Flow<Int> = combine(_feed, seen, origins) { f, s, o ->
        f.orEmpty().count { it.recipe.id !in s && it.recipe.id !in o }
    }
    private var lastFeedRefresh = 0L

    val account: Flow<SharingAccount?> = context.sharingStore.data.map { it.toAccount() }

    /** recipeId -> Status */
    val sharedStates: Flow<Map<String, SharedState>> =
        states.observeAll().map { list -> list.filter { !it.deleting }.associateBy { it.recipeId } }

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing

    private fun Preferences.toAccount(): SharingAccount? {
        val server = this[Keys.server] ?: return null
        val userId = this[Keys.userId] ?: return null
        return SharingAccount(
            server = server,
            userId = userId,
            email = this[Keys.email].orEmpty(),
            password = this[Keys.password].orEmpty(),
            name = this[Keys.name].orEmpty(),
            groupId = this[Keys.groupId].orEmpty(),
            groupName = this[Keys.groupName].orEmpty(),
            avatarUrl = this[Keys.avatarUrl],
        )
    }

    suspend fun currentAccount(): SharingAccount? = account.first()

    init {
        repository.onRecipeSaved = { id -> scope.launch { onRecipeSaved(id) } }
        repository.onRecipeDeleted = { id -> scope.launch { onRecipeDeleted(id) } }
    }

    // ---- Beitreten / Profil ----

    suspend fun join(serverInput: String, name: String, inviteCode: String, avatar: Uri?) {
        val server = PocketBaseClient.normalizeServer(serverInput)
        val email = "u" + UUID.randomUUID().toString().replace("-", "").take(20) + "@users.kochbuch.local"
        val password = randomPassword()
        client.register(server, email, password, name.trim(), inviteCode.trim())
        val auth = client.login(server, email, password)
        val record = auth.record
        val userId = record["id"]!!.jsonPrimitive.content
        val groupId = record["shareGroups"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
        token = auth.token
        tokenTime = System.currentTimeMillis()
        val groupName = client.groupName(server, auth.token, groupId).orEmpty()

        context.sharingStore.edit {
            it[Keys.server] = server
            it[Keys.userId] = userId
            it[Keys.email] = email
            it[Keys.password] = password
            it[Keys.name] = name.trim()
            it[Keys.groupId] = groupId
            it[Keys.groupName] = groupName
        }
        if (avatar != null) runCatching { updateProfile(null, avatar) }
    }

    suspend fun updateProfile(name: String?, avatar: Uri?) {
        val acc = currentAccount() ?: return
        val file = avatar?.let { prepareAvatar(it) }
        val res = client.updateProfile(acc.server, ensureToken(acc), acc.userId, name?.trim(), file)
        val avatarName = res["avatar"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
        context.sharingStore.edit {
            if (name != null) it[Keys.name] = name.trim()
            if (avatarName != null) {
                it[Keys.avatarUrl] = "${acc.server}/api/files/users/${acc.userId}/$avatarName?thumb=200x200"
            }
        }
        file?.delete()
    }

    /** Neue Server-Adresse (z. B. nach Einrichtung des Cloudflare Tunnels) – gleiches Konto. */
    suspend fun changeServer(serverInput: String) {
        val acc = currentAccount() ?: return
        val server = PocketBaseClient.normalizeServer(serverInput)
        val auth = client.login(server, acc.email, acc.password) // prüft, ob es dort klappt
        token = auth.token
        tokenTime = System.currentTimeMillis()
        context.sharingStore.edit { prefs ->
            prefs[Keys.server] = server
            prefs[Keys.avatarUrl]?.let { prefs[Keys.avatarUrl] = it.replace(acc.server, server) }
        }
    }

    /** Gruppe verlassen: Konto und alle geteilten Rezepte auf dem Server löschen. */
    suspend fun leave() {
        val acc = currentAccount()
        if (acc != null) {
            runCatching { client.deleteUser(acc.server, ensureToken(acc), acc.userId) }.getOrElse { e ->
                // 404 = schon weg – dann trotzdem lokal abmelden
                if (e !is PocketBaseException || e.status != 404) throw e
            }
        }
        context.sharingStore.edit { it.clear() }
        states.clear()
        token = null
        _feed.value = null
    }

    suspend fun members(): List<Pair<PocketBaseClient.Member, Int>> {
        val acc = currentAccount() ?: return emptyList()
        val t = ensureToken(acc)
        val counts = client.sharedCounts(acc.server, t)
        return client.members(acc.server, t).map { it to (counts[it.id] ?: 0) }
    }

    // ---- Rezepte anderer ansehen und übernehmen ----

    suspend fun listShared(ownerId: String): List<PocketBaseClient.SharedSummary> {
        val acc = currentAccount() ?: return emptyList()
        return client.listShared(acc.server, ensureToken(acc), ownerId)
    }

    suspend fun getShared(remoteId: String): Pair<PocketBaseClient.SharedSummary, RecipeDraft> {
        val acc = currentAccount() ?: throw IllegalStateException("not joined")
        val (summary, data) = client.getShared(acc.server, ensureToken(acc), remoteId)
        return summary to draftFrom(summary, data)
    }

    /**
     * Übernimmt ein fremdes Rezept als eigene Kopie – oder aktualisiert eine schon
     * übernommene Kopie auf die neue Version. Gibt die lokale Rezept-ID zurück.
     */
    suspend fun importShared(remoteId: String, ownerName: String): String {
        val (summary, fresh) = getShared(remoteId)
        val existing = originDao.findByRemote(remoteId)?.let { repository.getRecipe(it.recipeId) }
        val draft = fresh.copy(
            id = existing?.recipe?.id,
            imageFile = existing?.recipe?.imageFile,
            favorite = existing?.recipe?.favorite ?: false,
            createdAt = existing?.recipe?.createdAt,
        )
        val categoryIds = existing?.categories?.map { it.id }?.toSet() ?: repository.guessCategoryIds(draft)
        val id = repository.saveDraft(draft, categoryIds)
        originDao.upsert(SharedOrigin(id, remoteId, summary.ownerId, ownerName, summary.updated))
        _updates.value = _updates.value - id
        return id
    }

    /** Prüft für alle übernommenen Rezepte, ob es beim Ersteller eine neue Version gibt. */
    suspend fun checkUpdates() {
        val acc = currentAccount() ?: return
        val all = originDao.getAll()
        if (all.isEmpty()) {
            _updates.value = emptyMap()
            return
        }
        val t = ensureToken(acc)
        val remoteVersions = HashMap<String, String>()
        for (owner in all.map { it.ownerId }.distinct()) {
            client.listShared(acc.server, t, owner).forEach { remoteVersions[it.id] = it.updated }
        }
        _updates.value = all.mapNotNull { o ->
            val v = remoteVersions[o.remoteId]
            if (v != null && v != o.remoteUpdated) o.recipeId to v else null
        }.toMap()
        lastUpdateCheck = System.currentTimeMillis()
    }

    /** Im Hintergrund prüfen – höchstens alle 2 Minuten (außer [force]). */
    fun checkUpdatesInBackground(force: Boolean = false) {
        if (!force && System.currentTimeMillis() - lastUpdateCheck < 120_000L) return
        lastUpdateCheck = System.currentTimeMillis()
        scope.launch { runCatching { checkUpdates() } }
        refreshFeedInBackground(force)
    }

    // ---- Alle geteilten Rezepte / Neu-Markierung ----

    /** Lädt alle geteilten Rezepte der anderen Mitglieder. */
    suspend fun refreshFeed(): List<FeedItem> {
        val acc = currentAccount() ?: return emptyList<FeedItem>().also { _feed.value = it }
        val t = ensureToken(acc)
        val members = client.members(acc.server, t).associateBy { it.id }
        val items = client.listAllShared(acc.server, t)
            .filter { it.ownerId != acc.userId }
            .map { FeedItem(it, members[it.ownerId]?.name ?: "?", members[it.ownerId]?.avatarUrl) }
        val ids = items.map { it.recipe.id }.toSet()
        context.sharingStore.edit { prefs ->
            if (prefs[Keys.seenInit] != true) {
                // Beim ersten Mal gilt alles Vorhandene als angesehen – sonst wäre alles "neu"
                prefs[Keys.seen] = ids
                prefs[Keys.notified] = ids
                prefs[Keys.seenInit] = true
            } else {
                // Gelöschte Rezepte aus den Listen entfernen
                prefs[Keys.seen] = prefs[Keys.seen].orEmpty() intersect ids
                prefs[Keys.notified] = prefs[Keys.notified].orEmpty() intersect ids
            }
        }
        _feed.value = items
        lastFeedRefresh = System.currentTimeMillis()
        return items
    }

    fun refreshFeedInBackground(force: Boolean = false) {
        if (!force && System.currentTimeMillis() - lastFeedRefresh < 120_000L) return
        lastFeedRefresh = System.currentTimeMillis()
        scope.launch { runCatching { refreshFeed() } }
    }

    suspend fun markSeen(ids: Collection<String>) {
        if (ids.isEmpty()) return
        context.sharingStore.edit {
            it[Keys.seen] = it[Keys.seen].orEmpty() + ids
            it[Keys.notified] = it[Keys.notified].orEmpty() + ids
        }
    }

    suspend fun markAllSeen() = markSeen(_feed.value.orEmpty().map { it.recipe.id })

    /**
     * Für die Benachrichtigung: neue Rezepte, die weder angesehen noch schon gemeldet sind.
     * Sie gelten danach als gemeldet.
     */
    suspend fun takeNewForNotification(): List<FeedItem> {
        val items = refreshFeed()
        val prefs = context.sharingStore.data.first()
        val seen = prefs[Keys.seen].orEmpty()
        val notified = prefs[Keys.notified].orEmpty()
        val taken = originDao.getAll().map { it.remoteId }.toSet()
        val fresh = items.filter { it.recipe.id !in seen && it.recipe.id !in notified && it.recipe.id !in taken }
        if (fresh.isNotEmpty()) {
            context.sharingStore.edit { it[Keys.notified] = it[Keys.notified].orEmpty() + fresh.map { f -> f.recipe.id } }
        }
        return fresh
    }

    /** Neue Version nicht übernehmen – Hinweis erst bei der nächsten Änderung wieder. */
    suspend fun ignoreUpdate(recipeId: String) {
        val newVersion = _updates.value[recipeId] ?: return
        val o = originDao.get(recipeId) ?: return
        originDao.upsert(o.copy(remoteUpdated = newVersion))
        _updates.value = _updates.value - recipeId
    }

    suspend fun originFor(recipeId: String): SharedOrigin? = originDao.get(recipeId)

    private fun draftFrom(summary: PocketBaseClient.SharedSummary, data: JsonObject): RecipeDraft {
        val base = SchemaRecipe.toDraft(data, null)
        val extra = data["x_kochbuch"]?.let { runCatching { it.jsonObject }.getOrNull() }
        fun raw(key: String) = SchemaRecipe.text(data[key]).orEmpty()
        return base.copy(
            title = base.title.ifBlank { summary.title },
            servings = extra?.get("servings")?.jsonPrimitive?.intOrNull ?: base.servings,
            servingsLabel = extra?.get("servingsLabel")?.jsonPrimitive?.contentOrNull ?: base.servingsLabel,
            prepTime = raw("prepTime"),
            cookTime = raw("cookTime"),
            totalTime = raw("totalTime"),
            ingredients = SchemaRecipe.strings(data["recipeIngredient"]),
            notes = extra?.get("notes")?.jsonPrimitive?.contentOrNull.orEmpty(),
            sourceUrl = SchemaRecipe.text(data["url"]),
            imageUrl = summary.imageUrl,
            categoryNames = summary.categories,
        )
    }

    // ---- Rezepte teilen ----

    suspend fun setShared(recipeId: String, shared: Boolean) {
        val existing = states.get(recipeId)
        if (shared) {
            states.upsert(SharedState(recipeId, remoteId = existing?.remoteId, pending = true, deleting = false))
        } else if (existing != null) {
            if (existing.remoteId == null) states.delete(recipeId)
            else states.upsert(existing.copy(deleting = true, pending = false, error = null))
        }
        sync()
    }

    private suspend fun onRecipeSaved(recipeId: String) {
        val s = states.get(recipeId) ?: return
        if (s.deleting) return
        states.upsert(s.copy(pending = true, error = null))
        sync()
    }

    private suspend fun onRecipeDeleted(recipeId: String) {
        val s = states.get(recipeId) ?: return
        if (s.remoteId == null) states.delete(recipeId)
        else states.upsert(s.copy(deleting = true, pending = false))
        sync()
    }

    /** Alles Offene zum Server bringen. Sicher mehrfach aufrufbar. */
    suspend fun sync() {
        val acc = currentAccount() ?: return
        mutex.withLock {
            _syncing.value = true
            try {
                for (s in states.getAll()) {
                    try {
                        when {
                            s.deleting -> {
                                s.remoteId?.let { client.deleteShared(acc.server, ensureToken(acc), it) }
                                states.delete(s.recipeId)
                            }
                            s.pending -> upload(acc, s)
                        }
                    } catch (e: Exception) {
                        states.upsert(s.copy(error = e.message ?: e.javaClass.simpleName))
                        // Server nicht erreichbar -> Rest später versuchen
                        if (e !is PocketBaseException) break
                    }
                }
            } finally {
                _syncing.value = false
            }
        }
    }

    fun syncInBackground() {
        scope.launch { runCatching { sync() } }
    }

    private suspend fun upload(acc: SharingAccount, s: SharedState) {
        val rc = repository.getRecipe(s.recipeId)
        if (rc == null) { // lokal gelöscht
            states.upsert(s.copy(deleting = true, pending = false))
            s.remoteId?.let { client.deleteShared(acc.server, ensureToken(acc), it) }
            states.delete(s.recipeId)
            return
        }
        val t = ensureToken(acc)
        val remoteId = s.remoteId ?: client.findShared(acc.server, t, acc.userId, s.recipeId)
        val categories = Json.encodeToString(ListSerializer(String.serializer()), rc.categories.map { it.name })
        val fields = mapOf(
            "owner" to acc.userId,
            "shareGroup" to acc.groupId,
            "localId" to rc.recipe.id,
            "title" to rc.recipe.title,
            "data" to BackupManager.recipeJson(rc).toString(),
            "categories" to categories,
            "sourceName" to Links.sourceName(rc.recipe.sourceUrl),
        )
        val image = rc.recipe.imageFile?.let { repository.images.file(it) }
        val id = client.upsertShared(acc.server, t, remoteId, fields, image)
        states.upsert(s.copy(remoteId = id, pending = false, error = null))
    }

    // ---- Hilfen ----

    /** Adresse und Anmelde-Token für Aufrufe am eigenen Server (z. B. Claude), null ohne Beitritt. */
    suspend fun serverAccess(): Pair<String, String>? {
        val acc = currentAccount() ?: return null
        return acc.server to ensureToken(acc)
    }

    private suspend fun ensureToken(acc: SharingAccount): String {
        val t = token
        // Token regelmäßig erneuern (abgelaufene Tokens würden still als "nicht angemeldet" gelten)
        if (t != null && System.currentTimeMillis() - tokenTime < 6 * 3600_000L) return t
        val auth = client.login(acc.server, acc.email, acc.password)
        token = auth.token
        tokenTime = System.currentTimeMillis()
        return auth.token
    }

    private fun randomPassword(): String {
        val chars = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val rnd = SecureRandom()
        return (1..32).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
    }

    /** Profilbild quadratisch zuschneiden und verkleinern. */
    private suspend fun prepareAvatar(uri: Uri): File = withContext(Dispatchers.IO) {
        val bmp = ImageStore.decodeScaled(context, uri, 800)
        val side = minOf(bmp.width, bmp.height)
        val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, minOf(side, 400), minOf(side, 400), true)
        val file = File(context.cacheDir, "avatar_${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { scaled.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        file
    }
}
