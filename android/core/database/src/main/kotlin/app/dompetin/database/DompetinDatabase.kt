package app.dompetin.database

import android.content.Context
import androidx.room3.Dao
import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Upsert
import androidx.sqlite.driver.AndroidSQLiteDriver

/** Key/value application settings (PRD §19.11: theme, currency, locale, database_version, …). */
@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Dao
interface SettingsDao {
    @Upsert
    suspend fun put(setting: SettingEntity)

    @Query("SELECT value FROM settings WHERE `key` = :key")
    suspend fun get(key: String): String?
}

/**
 * Schema v5 (bookmarks) adds the bookmarks table; additive only.
 * Schema v4 (receipts) adds the receipts queue and merchant aliases; additive only.
 * Schema v3 (M3b) adds bills (obligations), category rules and the IOU counterparty column; additive only.
 * Schema v2 (M3a) adds the ledger: accounts, categories, transactions. Schema v1 (settings only) upgrades
 * through a Room auto-migration that only creates tables, so existing settings are untouched. The migration is
 * covered by `MigrationFromV1Test` (JVM); an on-device test is not written yet. Schemas are exported to
 * `schemas/` and committed: never edit a released schema JSON.
 */
@Database(
    entities = [
        SettingEntity::class, AccountEntity::class, CategoryEntity::class, TransactionEntity::class,
        ObligationEntity::class, RuleEntity::class, ReceiptEntity::class, MerchantAliasEntity::class,
        BookmarkEntity::class,
    ],
    version = 5,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5)],
)
abstract class DompetinDatabase : RoomDatabase() {
    abstract fun settings(): SettingsDao
    abstract fun accounts(): AccountDao
    abstract fun categories(): CategoryDao
    abstract fun transactions(): TransactionDao
    abstract fun obligations(): ObligationDao
    abstract fun rules(): RuleDao
    abstract fun backup(): BackupDao
    abstract fun receipts(): ReceiptDao
    abstract fun aliases(): MerchantAliasDao
    abstract fun bookmarks(): BookmarkDao

    companion object {
        const val FILE_NAME = "dompetin.db"
        /** Must equal `@Database(version)`; backups record it and refuse files from a newer schema. */
        const val SCHEMA_VERSION = 5

        fun build(context: Context): DompetinDatabase =
            Room.databaseBuilder<DompetinDatabase>(context.applicationContext, FILE_NAME)
                .setDriver(AndroidSQLiteDriver())
                .build()
    }
}
