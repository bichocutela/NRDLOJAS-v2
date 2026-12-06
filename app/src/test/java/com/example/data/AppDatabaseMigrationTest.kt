package com.example.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class AppDatabaseMigrationTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun upgradeFromReleasedVersion5PreservesLocalRows() = runBlocking {
        val name = "catalog-v5-upgrade-test.db"
        context.deleteDatabase(name)
        try {
            createVersion5(name)
            val expected = Product(41, "00123", "Água", "agua", "Bebidas", true, 8, 1234L, "un", null)
            withDatabase(name) { db ->
                assertEquals(expected, db.productDao().getProductByCodeSync("00123"))
                assertEquals(listOf(expected), db.productDao().getFavorites().first())
                assertEquals(listOf(expected), db.productDao().getHistory().first())
                assertEquals(listOf(DynamicTab(7, "Avisos", "text", "Texto local", 2)), db.dynamicTabDao().getAllTabs().first())
            }
            withDatabase(name) { db ->
                assertEquals(expected, db.productDao().getProductByCodeSync("00123"))
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun updatingWithoutSchemaChangePreservesFavoriteAndHistory() = runBlocking {
        val name = "catalog-same-schema-update-test.db"
        context.deleteDatabase(name)
        try {
            val product = Product(41, "00123", "Água", "agua", "Bebidas", true, 8, 1234L, "un", null,
                encodeProductCategories(listOf("Bebidas", "Mercearia")))
            withDatabase(name) { db -> db.productDao().insertProducts(listOf(product)) }
            withDatabase(name) { db ->
                assertEquals(listOf(product), db.productDao().getFavorites().first())
                assertEquals(listOf(product), db.productDao().getHistory().first())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun unknownSchemaDoesNotDeleteTheDatabase() {
        val name = "catalog-unknown-schema-test.db"
        context.deleteDatabase(name)
        try {
            createVersion5(name)
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { it.version = 7 }
            withDatabase(name) { db ->
                assertThrows(IllegalStateException::class.java) { db.openHelper.writableDatabase }
            }
            SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                assertEquals(7, db.version)
                db.rawQuery("SELECT isFavorite, lastSearchedAt FROM products WHERE code = '00123'", null).use { row ->
                    assertTrue(row.moveToFirst())
                    assertEquals(1, row.getInt(0))
                    assertEquals(1234L, row.getLong(1))
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private inline fun withDatabase(name: String, block: (AppDatabase) -> Unit) {
        val db = AppDatabase.open(context, name)
        try {
            block(db)
        } finally {
            db.close()
        }
    }

    /** Matches the Product and DynamicTab entities at the last version-5 tag, v1.0.409. */
    private fun createVersion5(name: String) {
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL(
                """CREATE TABLE products (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, code TEXT NOT NULL, name TEXT NOT NULL,
                    searchName TEXT NOT NULL, category TEXT NOT NULL, isFavorite INTEGER NOT NULL,
                    searchCount INTEGER NOT NULL, lastSearchedAt INTEGER NOT NULL, unit TEXT NOT NULL, imageUrl TEXT
                )"""
            )
            db.execSQL("CREATE INDEX index_products_searchName ON products(searchName)")
            db.execSQL("CREATE UNIQUE INDEX index_products_code ON products(code)")
            db.execSQL("CREATE INDEX index_products_category ON products(category)")
            db.execSQL(
                """CREATE TABLE dynamic_tabs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, type TEXT NOT NULL,
                    content TEXT NOT NULL, displayOrder INTEGER NOT NULL
                )"""
            )
            db.execSQL("INSERT INTO products VALUES (41, '00123', 'Água', 'agua', 'Bebidas', 1, 8, 1234, 'un', NULL)")
            db.execSQL("INSERT INTO dynamic_tabs VALUES (7, 'Avisos', 'text', 'Texto local', 2)")
            db.version = 5
        }
    }
}
