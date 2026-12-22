package app.dompetin.database

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import org.json.JSONException
import org.json.JSONObject

/**
 * v5, PRD §14 and §19.10. A saved entry to use again. [templateData] is a copy of what to pre-fill, so a bookmark
 * outlives its entry; it has no ledger effect. One per entry; editing the entry moves the bookmark to its replacement.
 */
@Entity(tableName = "bookmarks", indices = [Index("source_transaction_id", unique = true)])
data class BookmarkEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "source_transaction_id") val sourceTransactionId: String,
    @ColumnInfo(name = "template_data") val templateData: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** What a bookmark pre-fills. The amount is the stored integer; nothing here is computed. */
data class EntryTemplate(
    val type: String,
    val amountMinor: Long,
    val currencyCode: String,
    val currencyScale: Int,
    val accountId: String,
    val destinationAccountId: String?,
    val categoryId: String?,
    val merchant: String?,
    val counterparty: String?,
) {
    fun toJson(): String = JSONObject().put("type", type).put("amount_minor", amountMinor)
        .put("currency_code", currencyCode).put("currency_scale", currencyScale).put("account_id", accountId)
        .putOpt("destination_account_id", destinationAccountId).putOpt("category_id", categoryId)
        .putOpt("merchant", merchant).putOpt("counterparty", counterparty).toString()

    companion object {
        /** Null if [text] isn't a template. */
        fun fromJson(text: String): EntryTemplate? = try {
            val o = JSONObject(text)
            fun str(k: String) = if (o.isNull(k)) null else o.getString(k)
            EntryTemplate(
                o.getString("type"), o.getLong("amount_minor"), o.getString("currency_code"), o.getInt("currency_scale"),
                o.getString("account_id"), str("destination_account_id"), str("category_id"), str("merchant"), str("counterparty"),
            )
        } catch (_: JSONException) { null }

        fun of(t: TransactionEntity) = EntryTemplate(
            t.type, t.amountMinor, t.currencyCode, t.currencyScale, t.accountId, t.destinationAccountId, t.categoryId, t.merchant, t.counterparty,
        )
    }
}

data class Bookmark(val id: String, val sourceTransactionId: String, val template: EntryTemplate)

@Dao
interface BookmarkDao {
    @Insert suspend fun insert(b: BookmarkEntity)
    @Query("SELECT * FROM bookmarks WHERE source_transaction_id = :txId") suspend fun bySource(txId: String): BookmarkEntity?
    @Query("SELECT * FROM bookmarks WHERE id = :id") suspend fun byId(id: String): BookmarkEntity?
    @Query("SELECT * FROM bookmarks ORDER BY created_at DESC, id") suspend fun all(): List<BookmarkEntity>
    @Query("DELETE FROM bookmarks WHERE id = :id") suspend fun delete(id: String): Int
    @Query("UPDATE bookmarks SET source_transaction_id = :newTxId, template_data = :template WHERE source_transaction_id = :oldTxId")
    suspend fun follow(oldTxId: String, newTxId: String, template: String): Int
}
