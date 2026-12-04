package io.github.evgenark.condicalc.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.UUID

@Database(
    entities = [
        ProductEntity::class,
        RecipeEntity::class,
        RecipeItemEntity::class,
        UnitConversionEntity::class,
        UnitConversionRefEntity::class,
        ArchivedRecipeEntity::class,
        ArchivedItemEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun recipeDao(): RecipeDao
    abstract fun itemDao(): RecipeItemDao
    abstract fun conversionDao(): UnitConversionDao
    abstract fun refDao(): UnitConversionRefDao
    abstract fun archiveDao(): ArchiveDao
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE recipe_items ADD COLUMN measure TEXT NOT NULL DEFAULT ''")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE recipes ADD COLUMN createdAt INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS index_recipe_items_recipeId ON recipe_items(recipeId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_recipe_items_productId ON recipe_items(productId)")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS archived_recipes (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "name TEXT NOT NULL, " +
                "comment TEXT NOT NULL DEFAULT '', " +
                "createdAt INTEGER NOT NULL, " +
                "archivedAt INTEGER NOT NULL, " +
                "totalCost REAL NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS archived_items (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "archiveId INTEGER NOT NULL, " +
                "productName TEXT NOT NULL, " +
                "amount REAL NOT NULL, " +
                "measure TEXT NOT NULL DEFAULT '', " +
                "unitLabel TEXT NOT NULL DEFAULT '', " +
                "grams REAL, " +
                "cost REAL NOT NULL, " +
                "FOREIGN KEY(archiveId) REFERENCES archived_recipes(id) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_archived_items_archiveId ON archived_items(archiveId)")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            ALTER TABLE unit_conversions
            ADD COLUMN ownerProductId INTEGER
            REFERENCES products(id) ON DELETE CASCADE
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE INDEX index_unit_conversions_ownerProductId
            ON unit_conversions(ownerProductId)
            """.trimIndent()
        )

        db.execSQL(
            """
            UPDATE unit_conversions
            SET ownerProductId = (
                SELECT MIN(productId)
                FROM unit_conversion_refs
                WHERE conversionId = unit_conversions.id
            )
            WHERE lower(trim(name)) NOT IN (
                'грамм',
                'килограмм',
                'литр',
                'миллилитр',
                'штук.',
                'стакан',
                'столовая ложка',
                'чайная ложка'
            )
            AND (
                SELECT COUNT(DISTINCT productId)
                FROM unit_conversion_refs
                WHERE conversionId = unit_conversions.id
            ) = 1
            """.trimIndent()
        )
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE archived_recipes ADD COLUMN uuid TEXT NOT NULL DEFAULT ''"
        )

        val cursor = db.query("SELECT id FROM archived_recipes")

        cursor.use {
            val statement = db.compileStatement(
                "UPDATE archived_recipes SET uuid = ? WHERE id = ?"
            )

            val idIndex = it.getColumnIndexOrThrow("id")

            while (it.moveToNext()) {
                statement.clearBindings()
                statement.bindString(1, UUID.randomUUID().toString())
                statement.bindLong(2, it.getLong(idIndex))
                statement.executeUpdateDelete()
            }
        }

        db.execSQL(
            "CREATE UNIQUE INDEX index_archived_recipes_uuid ON archived_recipes(uuid)"
        )
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "ALTER TABLE unit_conversions " +
                "ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0"
        )
    }
}
