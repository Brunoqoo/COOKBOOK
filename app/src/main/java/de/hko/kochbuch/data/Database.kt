package de.hko.kochbuch.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
abstract class RecipeDao {
    @Transaction
    @Query("SELECT * FROM recipes ORDER BY title COLLATE NOCASE")
    abstract fun observeAll(): Flow<List<RecipeWithCategories>>

    @Transaction
    @Query("SELECT * FROM recipes ORDER BY title COLLATE NOCASE")
    abstract suspend fun getAll(): List<RecipeWithCategories>

    @Transaction
    @Query("SELECT * FROM recipes WHERE id = :id")
    abstract fun observe(id: String): Flow<RecipeWithCategories?>

    @Transaction
    @Query("SELECT * FROM recipes WHERE id = :id")
    abstract suspend fun get(id: String): RecipeWithCategories?

    @Upsert
    abstract suspend fun upsert(recipe: RecipeEntity)

    @Query("DELETE FROM recipes WHERE id = :id")
    abstract suspend fun delete(id: String)

    @Query("UPDATE recipes SET favorite = :favorite WHERE id = :id")
    abstract suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("DELETE FROM recipe_categories WHERE recipeId = :recipeId")
    abstract suspend fun clearCategories(recipeId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun addCategoryRefs(refs: List<RecipeCategoryCrossRef>)

    @Transaction
    open suspend fun save(recipe: RecipeEntity, categoryIds: Collection<Long>) {
        upsert(recipe)
        clearCategories(recipe.id)
        if (categoryIds.isNotEmpty()) {
            addCategoryRefs(categoryIds.map { RecipeCategoryCrossRef(recipe.id, it) })
        }
    }
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY position, name COLLATE NOCASE")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY position, name COLLATE NOCASE")
    suspend fun getAll(): List<CategoryEntity>

    @Insert
    suspend fun insert(category: CategoryEntity): Long

    @Update
    suspend fun update(categories: List<CategoryEntity>)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM categories")
    suspend fun nextPosition(): Int
}

@Database(
    entities = [RecipeEntity::class, CategoryEntity::class, RecipeCategoryCrossRef::class],
    version = 1,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class KochbuchDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao
    abstract fun categoryDao(): CategoryDao

    companion object {
        val DEFAULT_CATEGORIES = listOf("Salat", "Hauptgericht", "Süßes", "Soßen")

        fun create(context: Context): KochbuchDatabase =
            Room.databaseBuilder(context, KochbuchDatabase::class.java, "kochbuch.db")
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        DEFAULT_CATEGORIES.forEachIndexed { index, name ->
                            db.execSQL(
                                "INSERT INTO categories (name, position) VALUES (?, ?)",
                                arrayOf<Any>(name, index),
                            )
                        }
                    }
                })
                .build()
    }
}
