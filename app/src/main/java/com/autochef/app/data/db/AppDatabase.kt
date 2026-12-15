package com.autochef.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [FoodItemEntity::class, ShoppingListEntity::class, ShoppingItemEntity::class, CookEventEntity::class, WasteEventEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun foodItemDao(): FoodItemDao
    abstract fun shoppingDao(): ShoppingDao
    abstract fun cookDao(): CookDao
    abstract fun wasteDao(): WasteDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null


        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS cook_events (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        recipeId TEXT NOT NULL,
                        recipeTitle TEXT NOT NULL,
                        emoji TEXT NOT NULL,
                        epochDay INTEGER NOT NULL,
                        kcalPerServing REAL NOT NULL,
                        proteinPerServingG REAL NOT NULL,
                        servings INTEGER NOT NULL,
                        usedExpiringSoon INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS waste_events (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        itemName TEXT NOT NULL,
                        emoji TEXT NOT NULL,
                        quantity REAL NOT NULL,
                        unit TEXT NOT NULL,
                        category TEXT NOT NULL,
                        epochDay INTEGER NOT NULL,
                        reason TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "auto-chef.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
    }
}
