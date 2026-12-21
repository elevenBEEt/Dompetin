package app.dompetin.database

import android.content.Context
import androidx.room3.Dao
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
 * Schema v1 is intentionally minimal (milestone 1 foundation). The ledger, accounts, receipts
 * and IOU tables from PRD §19 arrive in milestone 3a as explicit, migration-tested versions.
 */
@Database(entities = [SettingEntity::class], version = 1, exportSchema = true)
abstract class DompetinDatabase : RoomDatabase() {
    abstract fun settings(): SettingsDao

    companion object {
        const val FILE_NAME = "dompetin.db"

        fun build(context: Context): DompetinDatabase =
            Room.databaseBuilder<DompetinDatabase>(context.applicationContext, FILE_NAME)
                .setDriver(AndroidSQLiteDriver())
                .build()
    }
}
