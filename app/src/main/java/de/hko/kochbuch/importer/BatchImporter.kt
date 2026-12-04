package de.hko.kochbuch.importer

import de.hko.kochbuch.util.AppText
import de.hko.kochbuch.R
import android.net.Uri
import de.hko.kochbuch.data.RecipeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Liest viele Links und/oder PDFs nacheinander ein und speichert sie direkt.
 * Läuft im App-Bereich weiter, auch wenn man den Bildschirm verlässt.
 */
class BatchImporter(
    private val scope: CoroutineScope,
    private val repository: RecipeRepository,
    private val web: WebImporter,
    private val pdf: PdfImporter,
) {
    enum class Status { WAITING, RUNNING, DONE, SKIPPED, FAILED }

    data class Item(
        val label: String,
        val url: String? = null,
        val pdf: Uri? = null,
        val status: Status = Status.WAITING,
        val message: String = "",
        val recipeId: String? = null,
    )

    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = _items
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running
    private var job: Job? = null

    /** Startet den Import; false, wenn gerade schon einer läuft. */
    fun start(links: List<String>, pdfs: List<Pair<Uri, String>>, useAi: Boolean): Boolean {
        if (_running.value) return false
        val list = links.distinct().map { Item(label = it, url = it) } +
            pdfs.map { (uri, name) -> Item(label = name, pdf = uri) }
        if (list.isEmpty()) return false
        _items.value = list
        _running.value = true
        job = scope.launch {
            try {
                val categories = repository.getCategories().map { it.name }
                for (index in list.indices) {
                    update(index) { it.copy(status = Status.RUNNING) }
                    val item = list[index]
                    try {
                        if (item.url != null) {
                            val url = web.normalize(item.url)
                            val existing = repository.findBySourceUrl(url)
                            if (existing != null) {
                                update(index) {
                                    it.copy(status = Status.SKIPPED, message = AppText.get(R.string.already_there), recipeId = existing)
                                }
                                continue
                            }
                            if (index > 0) delay(700) // Webseite nicht überlasten
                            val draft = web.import(url, categories)
                            val id = repository.saveDraft(draft, repository.guessCategoryIds(draft))
                            update(index) { it.copy(status = Status.DONE, message = draft.title, recipeId = id) }
                        } else if (item.pdf != null) {
                            val draft = pdf.import(item.pdf, useAi, categories)
                            val id = repository.saveDraft(draft, repository.guessCategoryIds(draft))
                            update(index) { it.copy(status = Status.DONE, message = draft.title, recipeId = id) }
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        update(index) { it.copy(status = Status.FAILED, message = e.message ?: e.javaClass.simpleName) }
                    }
                }
            } finally {
                _running.value = false
            }
        }
        return true
    }

    fun cancel() {
        job?.cancel()
        _items.update { items -> items.map { if (it.status == Status.WAITING || it.status == Status.RUNNING) it.copy(status = Status.FAILED, message = AppText.get(R.string.cancelled)) else it } }
    }

    fun clear() {
        if (!_running.value) _items.value = emptyList()
    }

    private fun update(index: Int, change: (Item) -> Item) {
        _items.update { items -> items.mapIndexed { i, it -> if (i == index) change(it) else it } }
    }
}
