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
import androidx.room.migration.Migration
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

    @Query("UPDATE recipes SET sourceUrl = :source, updatedAt = :time WHERE id = :id")
    abstract suspend fun updateSource(id: String, source: String?, time: Long)

    @Query("SELECT id FROM recipes WHERE sourceUrl = :url LIMIT 1")
    abstract suspend fun findIdBySourceUrl(url: String): String?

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

@Dao
interface PlanDao {
    @Transaction
    @Query("SELECT * FROM plan_entries ORDER BY position, id")
    fun observeAll(): Flow<List<PlanItem>>

    @Transaction
    @Query("SELECT * FROM plan_entries ORDER BY position, id")
    suspend fun getAll(): List<PlanItem>

    @Query("SELECT recipeId FROM plan_entries WHERE recipeId IS NOT NULL")
    fun observePlannedIds(): Flow<List<String>>

    @Insert
    suspend fun insert(entry: PlanEntry): Long

    @Update
    suspend fun update(entries: List<PlanEntry>)

    @Query("DELETE FROM plan_entries WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM plan_entries WHERE recipeId = :recipeId")
    suspend fun deleteByRecipe(recipeId: String)

    @Query("DELETE FROM plan_entries")
    suspend fun clear()

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM plan_entries")
    suspend fun nextPosition(): Int
}

@Dao
interface SharedStateDao {
    @Query("SELECT * FROM shared_state")
    fun observeAll(): Flow<List<SharedState>>

    @Query("SELECT * FROM shared_state")
    suspend fun getAll(): List<SharedState>

    @Query("SELECT * FROM shared_state WHERE recipeId = :recipeId")
    suspend fun get(recipeId: String): SharedState?

    @Upsert
    suspend fun upsert(state: SharedState)

    @Query("DELETE FROM shared_state WHERE recipeId = :recipeId")
    suspend fun delete(recipeId: String)

    @Query("DELETE FROM shared_state")
    suspend fun clear()
}

@Dao
interface SharedOriginDao {
    @Query("SELECT * FROM shared_origin")
    fun observeAll(): Flow<List<SharedOrigin>>

    @Query("SELECT * FROM shared_origin WHERE recipeId = :recipeId")
    fun observe(recipeId: String): Flow<SharedOrigin?>

    @Query("SELECT * FROM shared_origin")
    suspend fun getAll(): List<SharedOrigin>

    @Query("SELECT * FROM shared_origin WHERE recipeId = :recipeId")
    suspend fun get(recipeId: String): SharedOrigin?

    @Query("SELECT * FROM shared_origin WHERE remoteId = :remoteId LIMIT 1")
    suspend fun findByRemote(remoteId: String): SharedOrigin?

    @Upsert
    suspend fun upsert(origin: SharedOrigin)
}

/** Version 3 -> 4: Herkunft übernommener Rezepte */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `shared_origin` (" +
                "`recipeId` TEXT NOT NULL, " +
                "`remoteId` TEXT NOT NULL, " +
                "`ownerId` TEXT NOT NULL, " +
                "`ownerName` TEXT NOT NULL, " +
                "`remoteUpdated` TEXT NOT NULL, " +
                "PRIMARY KEY(`recipeId`), " +
                "FOREIGN KEY(`recipeId`) REFERENCES `recipes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_shared_origin_remoteId` ON `shared_origin` (`remoteId`)")
    }
}

/** Version 2 -> 3: Teilen */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `shared_state` (" +
                "`recipeId` TEXT NOT NULL, " +
                "`remoteId` TEXT, " +
                "`pending` INTEGER NOT NULL, " +
                "`deleting` INTEGER NOT NULL, " +
                "`error` TEXT, " +
                "PRIMARY KEY(`recipeId`))",
        )
    }
}

/** Version 1 -> 2: Wochenplan */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `plan_entries` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`recipeId` TEXT, " +
                "`note` TEXT NOT NULL, " +
                "`position` INTEGER NOT NULL, " +
                "FOREIGN KEY(`recipeId`) REFERENCES `recipes`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_plan_entries_recipeId` ON `plan_entries` (`recipeId`)")
    }
}

@Database(
    entities = [
        RecipeEntity::class, CategoryEntity::class, RecipeCategoryCrossRef::class, PlanEntry::class, SharedState::class,
        SharedOrigin::class,
    ],
    version = 4,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class KochbuchDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao
    abstract fun categoryDao(): CategoryDao
    abstract fun planDao(): PlanDao
    abstract fun sharedStateDao(): SharedStateDao
    abstract fun sharedOriginDao(): SharedOriginDao

    companion object {
        val DEFAULT_CATEGORIES = listOf("Salat", "Hauptgericht", "Süßes", "Soßen")

        fun create(context: Context): KochbuchDatabase =
            Room.databaseBuilder(context, KochbuchDatabase::class.java, "kochbuch.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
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
