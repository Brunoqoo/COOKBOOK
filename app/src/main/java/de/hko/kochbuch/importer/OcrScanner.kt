package de.hko.kochbuch.importer

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import de.hko.kochbuch.data.ImageStore
import de.hko.kochbuch.data.RecipeDraft
import de.hko.kochbuch.domain.OcrRecipeParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.IOException

/** Texterkennung direkt auf dem Handy (Google ML Kit, offline). */
class OcrScanner(private val context: Context) {

    suspend fun scan(uris: List<Uri>): RecipeDraft {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val blocks = mutableListOf<List<String>>()
            for (uri in uris) {
                val bitmap = withContext(Dispatchers.IO) { ImageStore.decodeScaled(context, uri, 2400) }
                val result = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
                result.textBlocks.forEach { block -> blocks += block.lines.map { it.text } }
            }
            if (blocks.isEmpty()) throw IOException("Auf dem Foto wurde kein Text erkannt")
            val parsed = OcrRecipeParser.parse(blocks)
            return RecipeDraft(
                title = parsed.title,
                servings = parsed.servings ?: 4,
                servingsLabel = parsed.servingsLabel,
                ingredients = parsed.ingredients,
                steps = parsed.steps,
            )
        } finally {
            recognizer.close()
        }
    }
}
