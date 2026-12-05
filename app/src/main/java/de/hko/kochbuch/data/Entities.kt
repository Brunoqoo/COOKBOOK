package de.hko.kochbuch.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation
import androidx.room.TypeConverter
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Entity(tableName = "recipes")
data class RecipeEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String = "",
    /** Anzahl Portionen, für die das Rezept geschrieben ist */
    val servings: Int = 4,
    /** z. B. "Portionen", "Stück", "Kuchen" */
    val servingsLabel: String = "Portionen",
    val prepTime: String = "",
    val cookTime: String = "",
    val totalTime: String = "",
    /** Eine Zutat pro Eintrag, z. B. "200 g Mehl" */
    val ingredients: List<String> = emptyList(),
    /** Ein Arbeitsschritt pro Eintrag */
    val steps: List<String> = emptyList(),
    val notes: String = "",
    val sourceUrl: String? = null,
    /** Dateiname im App-Ordner images/ */
    val imageFile: String? = null,
    val favorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int = 0,
)

@Entity(
    tableName = "recipe_categories",
    primaryKeys = ["recipeId", "categoryId"],
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("categoryId")],
)
data class RecipeCategoryCrossRef(
    val recipeId: String,
    @ColumnInfo(name = "categoryId") val categoryId: Long,
)

data class RecipeWithCategories(
    @Embedded val recipe: RecipeEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = RecipeCategoryCrossRef::class,
            parentColumn = "recipeId",
            entityColumn = "categoryId",
        ),
    )
    val categories: List<CategoryEntity>,
)

class Converters {
    private val listSerializer = ListSerializer(String.serializer())

    @TypeConverter
    fun fromList(list: List<String>): String = Json.encodeToString(listSerializer, list)

    @TypeConverter
    fun toList(json: String): List<String> =
        if (json.isBlank()) emptyList() else Json.decodeFromString(listSerializer, json)
}

/** Eintrag im Wochenplan: ein Rezept oder ein freier Text ("Pizza bestellen"). */
@Entity(
    tableName = "plan_entries",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("recipeId")],
)
data class PlanEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recipeId: String?,
    val note: String = "",
    val position: Int = 0,
)

data class PlanItem(
    @Embedded val entry: PlanEntry,
    @Relation(parentColumn = "recipeId", entityColumn = "id")
    val recipe: RecipeEntity?,
)

/**
 * Teilen-Status eines eigenen Rezepts (bewusst ohne Fremdschlüssel:
 * wird ein geteiltes Rezept gelöscht, muss es auf dem Server noch entfernt werden).
 */
@Entity(tableName = "shared_state")
data class SharedState(
    @PrimaryKey val recipeId: String,
    /** ID des Datensatzes auf dem Server, sobald hochgeladen */
    val remoteId: String? = null,
    /** Muss (erneut) hochgeladen werden */
    val pending: Boolean = true,
    /** Soll auf dem Server gelöscht werden */
    val deleting: Boolean = false,
    /** Letzte Fehlermeldung beim Hochladen */
    val error: String? = null,
)

/** Herkunft eines übernommenen Rezepts (von wem, welche Version). */
@Entity(
    tableName = "shared_origin",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("remoteId")],
)
data class SharedOrigin(
    @PrimaryKey val recipeId: String,
    val remoteId: String,
    val ownerId: String,
    val ownerName: String,
    /** Zeitstempel "updated" des Server-Eintrags zum Zeitpunkt der Übernahme */
    val remoteUpdated: String,
)
