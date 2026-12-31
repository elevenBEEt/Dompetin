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

    @Query("UPDATE accounts SET name = :name, include_in_safe_to_spend = :include, updated_at = :now WHERE id = :id")
    suspend fun update(id: String, name: String, include: Boolean, now: Long): Int
}

@Dao
interface CategoryDao {
    @Upsert
    suspend fun upsert(category: CategoryEntity)

    @Query("SELECT * FROM categories WHERE archived = 0 ORDER BY name")
    suspend fun active(): List<CategoryEntity>

    @Query("SELECT * FROM categories")
    suspend fun all(): List<CategoryEntity>
}

@Dao
interface TransactionDao {
    @Insert
    suspend fun insert(tx: TransactionEntity)

    @Query("SELECT * FROM transactions WHERE idempotency_key = :key")
    suspend fun byKey(key: String): TransactionEntity?

    /** Posted entries whose key starts with [prefix] (no LIKE wildcards in it: receipt keys are UUIDs and colons). */
    @Query("SELECT id FROM transactions WHERE status = 'Posted' AND idempotency_key LIKE :prefix || '%'")
    suspend fun postedIdsByKeyPrefix(prefix: String): List<String>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun byId(id: String): TransactionEntity?

    /** Only posted rows have ledger effects; this is what balances are derived from. */
    @Query("SELECT * FROM transactions WHERE status = 'Posted' ORDER BY transaction_date, id")
    suspend fun posted(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE status = 'Posted' AND transaction_date >= :from ORDER BY transaction_date, id")
    suspend fun postedSince(from: Long): List<TransactionEntity>

    /** Possible duplicates of a receipt: posted entries with exactly this amount, dated within [from, to] (epoch ms). */
    @Query("SELECT * FROM transactions WHERE status = 'Posted' AND amount_minor = :minor AND currency_code = :currency AND transaction_date BETWEEN :from AND :to ORDER BY transaction_date DESC LIMIT 5")
    suspend fun postedLike(minor: Long, currency: String, from: Long, to: Long): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun count(): Int

    /** Newest first, for the activity list. Voided rows are history, not activity. */
    @Query("SELECT * FROM transactions WHERE status = 'Posted' ORDER BY transaction_date DESC, created_at DESC, id LIMIT :limit")
    suspend fun recent(limit: Int): List<TransactionEntity>

    /**
     * Transaction history (PRD §7.5), newest first; a null filter means "any". [from]/[to] are epoch ms, inclusive.
     * A transfer belongs to both of its accounts. Text search happens on the result, not here.
     */
    @Query(
        """SELECT * FROM transactions WHERE status = 'Posted'
        AND (:from IS NULL OR transaction_date >= :from) AND (:to IS NULL OR transaction_date <= :to)
        AND (:account IS NULL OR account_id = :account OR destination_account_id = :account)
        AND (:category IS NULL OR category_id = :category)
        AND (:minMinor IS NULL OR amount_minor >= :minMinor) AND (:maxMinor IS NULL OR amount_minor <= :maxMinor)
        AND (:bookmarked = 0 OR id IN (SELECT source_transaction_id FROM bookmarks))
        AND type IN (:types)
        ORDER BY transaction_date DESC, created_at DESC, id""",
    )
    suspend fun history(
        types: List<String>, from: Long?, to: Long?, account: String?, category: String?, minMinor: Long?, maxMinor: Long?, bookmarked: Boolean,
    ): List<TransactionEntity>

    /** Distinct people the user has had IOUs with, most recent first (for suggestions). */
    /**
     * What income and spending was called, each name once however it was capitalised, as it was logged last (SQLite takes the
     * other columns from the row that has the MAX). An edited entry is logged again, so a correction counts as the last one.
     */
    @Query(
        """SELECT merchant AS label, type, category_id, account_id, MAX(created_at) AS last_logged
        FROM transactions WHERE status = 'Posted' AND type IN ('Expense', 'Income') AND TRIM(COALESCE(merchant, '')) != ''
        GROUP BY LOWER(TRIM(merchant))
        ORDER BY SUM(created_at >= :since) DESC, last_logged DESC LIMIT :limit""",
    )
    suspend fun labels(since: Long, limit: Int): List<LoggedLabel>

    @Query("SELECT counterparty FROM transactions WHERE counterparty IS NOT NULL AND status = 'Posted' GROUP BY counterparty ORDER BY MAX(transaction_date) DESC")
    suspend fun counterparties(): List<String>

    @Query("UPDATE transactions SET status = 'Voided', deleted_at = :now, updated_at = :now WHERE id = :id AND status != 'Voided'")
    suspend fun markVoided(id: String, now: Long): Int

    @Query("UPDATE transactions SET status = 'Posted', deleted_at = NULL, updated_at = :now WHERE id = :id AND status = 'Voided'")
    suspend fun restore(id: String, now: Long): Int
}

@Dao
interface ObligationDao {
    @Insert
    suspend fun insert(o: ObligationEntity)

    @Query("SELECT * FROM obligations WHERE id = :id")
    suspend fun byId(id: String): ObligationEntity?

    /** Active instances (paid or not), soonest first. */
    @Query("SELECT * FROM obligations WHERE archived = 0 ORDER BY due_day, name")
    suspend fun active(): List<ObligationEntity>

    @Query("UPDATE obligations SET paid_transaction_id = :txId WHERE id = :id")
    suspend fun setPaid(id: String, txId: String?): Int

    @Query("UPDATE obligations SET archived = 1 WHERE series_id = :seriesId AND paid_transaction_id IS NULL")
    suspend fun archiveUnpaidInSeries(seriesId: String): Int

    @Query("UPDATE obligations SET archived = 1 WHERE id = :id")
    suspend fun archive(id: String): Int
}

@Dao
interface RuleDao {
    @Upsert
    suspend fun upsert(rule: RuleEntity)

    @Query("SELECT * FROM rules ORDER BY created_at, id")
    suspend fun all(): List<RuleEntity>

    @Query("DELETE FROM rules WHERE id = :id")
    suspend fun delete(id: String): Int
}

/** Whole-table reads and replacement for backup/restore (PRD §22). Only used inside one write transaction. */
@Dao
interface BackupDao {
    @Query("SELECT * FROM settings ORDER BY `key`") suspend fun settings(): List<SettingEntity>
    @Query("SELECT * FROM accounts ORDER BY created_at, id") suspend fun accounts(): List<AccountEntity>
    @Query("SELECT * FROM categories ORDER BY id") suspend fun categories(): List<CategoryEntity>
    @Query("SELECT * FROM transactions ORDER BY created_at, id") suspend fun transactions(): List<TransactionEntity>
    @Query("SELECT * FROM obligations ORDER BY created_at, id") suspend fun obligations(): List<ObligationEntity>
    @Query("SELECT * FROM rules ORDER BY created_at, id") suspend fun rules(): List<RuleEntity>
    @Query("SELECT * FROM receipts ORDER BY created_at, id") suspend fun receipts(): List<ReceiptEntity>
    @Query("SELECT * FROM merchant_aliases ORDER BY created_at, id") suspend fun aliases(): List<MerchantAliasEntity>

    @Query("SELECT * FROM bookmarks ORDER BY created_at, id") suspend fun bookmarks(): List<BookmarkEntity>

    @Query("DELETE FROM bookmarks") suspend fun clearBookmarks()
    @Query("DELETE FROM merchant_aliases") suspend fun clearAliases()
    @Query("DELETE FROM receipts") suspend fun clearReceipts()
    @Query("DELETE FROM obligations") suspend fun clearObligations()
    @Query("DELETE FROM transactions") suspend fun clearTransactions()
    @Query("DELETE FROM rules") suspend fun clearRules()
    @Query("DELETE FROM categories") suspend fun clearCategories()
    @Query("DELETE FROM accounts") suspend fun clearAccounts()
    @Query("DELETE FROM settings") suspend fun clearSettings()

    @Insert suspend fun insertSettings(rows: List<SettingEntity>)
    @Insert suspend fun insertAccounts(rows: List<AccountEntity>)
    @Insert suspend fun insertCategories(rows: List<CategoryEntity>)
    @Insert suspend fun insertTransactions(rows: List<TransactionEntity>)
    @Insert suspend fun insertObligations(rows: List<ObligationEntity>)
    @Insert suspend fun insertRules(rows: List<RuleEntity>)
    @Insert suspend fun insertReceipts(rows: List<ReceiptEntity>)
    @Insert suspend fun insertAliases(rows: List<MerchantAliasEntity>)
    @Insert suspend fun insertBookmarks(rows: List<BookmarkEntity>)
}
