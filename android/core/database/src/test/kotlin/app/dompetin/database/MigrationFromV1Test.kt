package app.dompetin.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.dompetin.bridge.AccountKind
import app.dompetin.bridge.LedgerTransaction
import app.dompetin.bridge.Money
import app.dompetin.bridge.NativeDompetinEngine
import app.dompetin.bridge.TxKind
import app.dompetin.bridge.TxStatus
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Builds a genuine schema-v1 database from the committed, exported `schemas/…/1.json` (the same SQL Room
 * ran for v1), puts user data in it, then opens it with the current v2 database class. Room runs the
 * auto-migration and validates the resulting schema; the data must survive and the ledger must work.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationFromV1Test {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "migrate-v1.db"

    private fun schema(v: Int): JSONObject =
        JSONObject(File("schemas/app.dompetin.database.DompetinDatabase/$v.json").readText()).getJSONObject("database")

    private fun createV1(file: File) = create(file, 1) {}

    private fun create(file: File, version: Int, data: (SQLiteDatabase) -> Unit) {
        file.parentFile?.mkdirs()
        val schema = schema(version)
        SQLiteDatabase.openOrCreateDatabase(file, null).use { sql ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                sql.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName")))
                val indices = e.optJSONArray("indices")
                if (indices != null) for (j in 0 until indices.length()) {
                    sql.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", e.getString("tableName")))
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) sql.execSQL(setup.getString(i))
            sql.execSQL("INSERT INTO settings (`key`, `value`) VALUES ('currency', 'IDR')")
            sql.execSQL("INSERT INTO settings (`key`, `value`) VALUES ('theme', 'dark')")
            data(sql)
            sql.version = version
        }
    }

    @Test
    fun v1DataSurvivesAndTheLedgerWorksAfterUpgrade() {
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        createV1(file)
        assertEquals(1, SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version })

        val db = Room.databaseBuilder<DompetinDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()
        try {
            runBlocking {
                // v1 data intact
                assertEquals("IDR", db.settings().get("currency"))
                assertEquals("dark", db.settings().get("theme"))
                // v2 tables exist and are empty
                assertTrue(db.accounts().all().isEmpty())
                assertEquals(0, db.transactions().count())
                assertTrue(db.obligations().active().isEmpty())
                assertTrue(db.rules().all().isEmpty())
                // and the new ledger is usable on the migrated database
                val repo = LedgerRepository(db, NativeDompetinEngine())
                repo.createAccount(NewAccount("cash", "Cash", AccountKind.Cash, Money.idr(100)))
                repo.post(
                    TransactionInput(
                        LedgerTransaction("1", "k1", TxKind.Expense, Money.idr(30), "cash", null, TxStatus.Posted),
                        occurredAt = 1L,
                    ),
                )
                assertEquals(70L, repo.balances().single().balance.minor)
            }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
        assertEquals(2, 1 + 1) // guard: this file really ran (see test report counts)
    }

    @Test
    fun v2LedgerSurvivesTheUpgradeToV3() {
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        create(file, 2) { sql ->
            sql.execSQL("INSERT INTO accounts (id, name, type, currency_code, currency_scale, opening_balance_minor, include_in_safe_to_spend, archived, created_at, updated_at) VALUES ('cash','Cash','Cash','IDR',0,100,1,0,1,1)")
            sql.execSQL("INSERT INTO transactions (id, idempotency_key, type, amount_minor, currency_code, currency_scale, account_id, destination_account_id, category_id, merchant, description, transaction_date, status, created_at, updated_at, deleted_at) VALUES ('t1','k1','Expense',30,'IDR',0,'cash',NULL,NULL,NULL,NULL,1,'Posted',1,1,NULL)")
        }
        val db = Room.databaseBuilder<DompetinDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()
        try {
            runBlocking {
                val repo = LedgerRepository(db, NativeDompetinEngine())
                assertEquals(70L, repo.balances().single().balance.minor)
                assertEquals(null, db.transactions().byId("t1")?.counterparty)
                assertTrue(repo.bills().isEmpty())
            }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun v3LedgerSurvivesTheUpgradeToV4() {
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        create(file, 3) { sql ->
            sql.execSQL("INSERT INTO accounts (id, name, type, currency_code, currency_scale, opening_balance_minor, include_in_safe_to_spend, archived, created_at, updated_at) VALUES ('cash','Cash','Cash','IDR',0,100,1,0,1,1)")
            sql.execSQL("INSERT INTO transactions (id, idempotency_key, type, amount_minor, currency_code, currency_scale, account_id, destination_account_id, category_id, merchant, description, transaction_date, status, created_at, updated_at, deleted_at, counterparty) VALUES ('t1','k1','MoneyLent',30,'IDR',0,'cash',NULL,NULL,NULL,NULL,1,'Posted',1,1,NULL,'Sam')")
        }
        val db = Room.databaseBuilder<DompetinDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()
        try {
            runBlocking {
                val repo = LedgerRepository(db, NativeDompetinEngine())
                assertEquals(70L, repo.balances().single().balance.minor)
                assertEquals("Sam", db.transactions().byId("t1")?.counterparty)
                val receipts = ReceiptRepository(db, repo)
                assertTrue(receipts.open().isEmpty())
                receipts.add("r1", "r1.jpg", "abc")
                assertEquals(1, receipts.open().size)
            }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun v4ReceiptsSurviveTheUpgradeToV5AndBookmarksWork() {
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        create(file, 4) { sql ->
            sql.execSQL("INSERT INTO accounts (id, name, type, currency_code, currency_scale, opening_balance_minor, include_in_safe_to_spend, archived, created_at, updated_at) VALUES ('cash','Cash','Cash','IDR',0,100,1,0,1,1)")
            sql.execSQL("INSERT INTO transactions (id, idempotency_key, type, amount_minor, currency_code, currency_scale, account_id, destination_account_id, category_id, merchant, description, transaction_date, status, created_at, updated_at, deleted_at, counterparty) VALUES ('t1','k1','Expense',30,'IDR',0,'cash',NULL,NULL,'Internet',NULL,1,'Posted',1,1,NULL,NULL)")
            sql.execSQL("INSERT INTO receipts (id, local_file_reference, image_fingerprint, currency_code, currency_scale, processing_status, linked_transaction_id, created_at, updated_at) VALUES ('r1','r1.jpg','abc','IDR',0,'Accepted','t1',1,1)")
        }
        val db = Room.databaseBuilder<DompetinDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()
        try {
            runBlocking {
                val repo = LedgerRepository(db, NativeDompetinEngine())
                assertEquals(70L, repo.balances().single().balance.minor)
                assertEquals("t1", db.receipts().byId("r1")?.linkedTransactionId)
                assertTrue(repo.bookmarks().isEmpty())
                repo.bookmark("t1")
                assertEquals("Internet", repo.bookmarks().single().template.merchant)
            }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
