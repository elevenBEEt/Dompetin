package app.dompetin.database

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Upsert

/** PRD §7.2 receipt states. Only [Accepted] is linked to a transaction; nothing else touches balances. */
enum class ReceiptStatus { Imported, Processing, NeedsReview, Accepted, Failed, Archived }

/**
 * v4, PRD §19.4. A draft: it never affects balances until accepted (PRD §20.3). Extracted values are kept as the
 * parser read them; the user's corrections go into the transaction, not over this row. `confidence` holds the
 * per-field tiers ("merchant=High;total=Low;date=Medium"), `warnings` the parser's warnings, one per line.
 */
@Entity(
    tableName = "receipts",
    indices = [Index("image_fingerprint"), Index("processing_status"), Index("linked_transaction_id")],
)
data class ReceiptEntity(
    @PrimaryKey val id: String,
    /** File name inside the app's private receipts folder (never a path outside the app). */
    @ColumnInfo(name = "local_file_reference") val localFileReference: String,
    /** SHA-256 of the original image bytes (hex). */
    @ColumnInfo(name = "image_fingerprint") val imageFingerprint: String,
    val merchant: String?,
    @ColumnInfo(name = "extracted_text") val extractedText: String?,
    @ColumnInfo(name = "extracted_amount_minor") val extractedAmountMinor: Long?,
    @ColumnInfo(name = "currency_code") val currencyCode: String,
    @ColumnInfo(name = "currency_scale") val currencyScale: Int,
    /** Local day number (days since 1970-01-01). */
    @ColumnInfo(name = "extracted_date") val extractedDate: Long?,
    val confidence: String?,
    val warnings: String?,
    @ColumnInfo(name = "category_hint") val categoryHint: String?,
    @ColumnInfo(name = "parser_version") val parserVersion: Int?,
    @ColumnInfo(name = "processing_status") val processingStatus: String,
    /** Why the last attempt failed, as a short code ("ocr", "unreadable"); never receipt text. */
    @ColumnInfo(name = "failure_reason") val failureReason: String?,
    @ColumnInfo(name = "linked_transaction_id") val linkedTransactionId: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/**
 * v4, PRD §20.2 step 5. What the user confirmed a merchant as: the raw header text (normalised) maps to their
 * name and category. Exact match only, so similar stores are never merged. Created only on an explicit accept;
 * the user can clear them.
 */
@Entity(tableName = "merchant_aliases", indices = [Index("raw_key", unique = true)])
data class MerchantAliasEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "raw_key") val rawKey: String,
    val name: String,
    @ColumnInfo(name = "category_id") val categoryId: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Dao
interface ReceiptDao {
    @Insert suspend fun insert(r: ReceiptEntity)
    @Upsert suspend fun upsert(r: ReceiptEntity)

    @Query("SELECT * FROM receipts WHERE id = :id") suspend fun byId(id: String): ReceiptEntity?

    /** The Inbox queue: everything not accepted or discarded, newest first. */
    @Query("SELECT * FROM receipts WHERE processing_status IN ('Imported','Processing','NeedsReview','Failed') ORDER BY created_at DESC, id")
    suspend fun open(): List<ReceiptEntity>

    @Query("SELECT * FROM receipts WHERE image_fingerprint = :fingerprint AND id != :exceptId AND processing_status != 'Archived'")
    suspend fun sameImage(fingerprint: String, exceptId: String): List<ReceiptEntity>

    @Query("UPDATE receipts SET processing_status = :status, failure_reason = :reason, updated_at = :now WHERE id = :id")
    suspend fun setStatus(id: String, status: String, reason: String?, now: Long): Int

    /** After process death a receipt can be left mid-OCR; it goes back to the start of the queue. */
    @Query("UPDATE receipts SET processing_status = 'Imported', updated_at = :now WHERE processing_status = 'Processing'")
    suspend fun resetInterrupted(now: Long): Int

    @Query("UPDATE receipts SET processing_status = 'Accepted', linked_transaction_id = :txId, failure_reason = NULL, updated_at = :now WHERE id = :id")
    suspend fun markAccepted(id: String, txId: String, now: Long): Int

    /** An edited entry is a new row; its receipt goes with it. */
    @Query("UPDATE receipts SET linked_transaction_id = :newTxId WHERE linked_transaction_id = :oldTxId")
    suspend fun follow(oldTxId: String, newTxId: String): Int

    /** Receipts whose photo should be on this phone (a discarded receipt's photo is deleted). */
    @Query("SELECT * FROM receipts WHERE processing_status != 'Archived' ORDER BY created_at, id") suspend fun withPhoto(): List<ReceiptEntity>

    @Query("SELECT local_file_reference FROM receipts WHERE processing_status != 'Archived'") suspend fun photoNames(): List<String>

    @Query("SELECT local_file_reference FROM receipts") suspend fun files(): List<String>
}

@Dao
interface MerchantAliasDao {
    @Upsert suspend fun upsert(a: MerchantAliasEntity)
    @Query("SELECT * FROM merchant_aliases WHERE raw_key = :key") suspend fun byKey(key: String): MerchantAliasEntity?
    @Query("SELECT * FROM merchant_aliases ORDER BY name") suspend fun all(): List<MerchantAliasEntity>
    @Query("DELETE FROM merchant_aliases WHERE id = :id") suspend fun delete(id: String): Int
    @Query("DELETE FROM merchant_aliases") suspend fun clear()
}
