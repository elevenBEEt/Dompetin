package app.dompetin.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert

@Dao
interface AccountDao {
    @Insert
    suspend fun insert(account: AccountEntity)

    @Query("SELECT * FROM accounts ORDER BY created_at, id")
    suspend fun all(): List<AccountEntity>

    @Query("UPDATE accounts SET archived = :archived, updated_at = :now WHERE id = :id")
    suspend fun setArchived(id: String, archived: Boolean, now: Long): Int
}

@Dao
interface CategoryDao {
    @Upsert
    suspend fun upsert(category: CategoryEntity)

    @Query("SELECT * FROM categories WHERE archived = 0 ORDER BY name")
    suspend fun active(): List<CategoryEntity>
}

@Dao
interface TransactionDao {
    @Insert
    suspend fun insert(tx: TransactionEntity)

    @Query("SELECT * FROM transactions WHERE idempotency_key = :key")
    suspend fun byKey(key: String): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun byId(id: String): TransactionEntity?

    /** Only posted rows have ledger effects; this is what balances are derived from. */
    @Query("SELECT * FROM transactions WHERE status = 'Posted' ORDER BY transaction_date, id")
    suspend fun posted(): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun count(): Int

    @Query("UPDATE transactions SET status = 'Voided', deleted_at = :now, updated_at = :now WHERE id = :id AND status != 'Voided'")
    suspend fun markVoided(id: String, now: Long): Int
}
