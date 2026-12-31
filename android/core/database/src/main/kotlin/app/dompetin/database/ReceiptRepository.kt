package app.dompetin.database

import androidx.room3.withWriteTransaction
import app.dompetin.bridge.Confidence
import app.dompetin.bridge.ReceiptExtraction
import app.dompetin.bridge.ReceiptWarning
import app.dompetin.bridge.TxKind
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

/** What could make a receipt a duplicate (PRD §7.2): the same image, or an entry with the same amount and date. */
data class ReceiptDuplicates(val sameImage: List<ReceiptEntity>, val similarEntries: List<TransactionEntity>) {
    val any: Boolean get() = sameImage.isNotEmpty() || similarEntries.isNotEmpty()
}

/**
 * The receipt queue (PRD §7.2, §20). Rows are drafts and never touch balances: only [accept] posts, through
 * [LedgerRepository.post], in the same write transaction that links the receipt, so a receipt is either still in the
 * queue with no entry or accepted with exactly one (key `receipt:<id>:<entry id>`; the receipt's state, checked inside
 * the same transaction, is what makes a repeated accept a no-op). Never logs receipt text or amounts.
 */
class ReceiptRepository(
    private val db: DompetinDatabase,
    private val ledger: LedgerRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    suspend fun add(id: String, fileName: String, fingerprint: String): ReceiptEntity {
        val now = clock()
        val row = ReceiptEntity(
            id, fileName, fingerprint, null, null, null, "IDR", 0, null, null, null, null, null,
            ReceiptStatus.Imported.name, null, null, now, now,
        )
        db.receipts().insert(row)
        return row
    }

    suspend fun get(id: String): ReceiptEntity? = db.receipts().byId(id)

    suspend fun open(): List<ReceiptEntity> = db.receipts().open()

    /** All file names still referenced (anything else in the receipts folder is an orphan). */
    suspend fun fileNames(): Set<String> = db.receipts().files().toSet()

    /** Every receipt that isn't discarded, and just their photo file names. */
    suspend fun withPhoto(): List<ReceiptEntity> = db.receipts().withPhoto()
    suspend fun photoNames(): List<String> = db.receipts().photoNames()

    /** Call once at start: receipts left mid-OCR by a killed process go back to the queue. */
    suspend fun resetInterrupted(): Int = db.receipts().resetInterrupted(clock())

    /** Claims a receipt for OCR. False if it isn't waiting (already done, accepted, discarded). */
    suspend fun start(id: String): Boolean = db.withWriteTransaction {
        val r = db.receipts().byId(id) ?: return@withWriteTransaction false
        if (r.processingStatus != ReceiptStatus.Imported.name && r.processingStatus != ReceiptStatus.Failed.name) return@withWriteTransaction false
        db.receipts().setStatus(id, ReceiptStatus.Processing.name, null, clock()) > 0
    }

    /** Retry: a failed (or already read) receipt goes back to the queue to be read again. */
    suspend fun requeue(id: String): Boolean = db.withWriteTransaction {
        val r = db.receipts().byId(id) ?: return@withWriteTransaction false
        if (r.processingStatus != ReceiptStatus.Failed.name && r.processingStatus != ReceiptStatus.NeedsReview.name) return@withWriteTransaction false
        db.receipts().setStatus(id, ReceiptStatus.Imported.name, null, clock()) > 0
    }

    /** Stores what OCR and the parser found and puts the receipt up for review. Only a receipt being processed. */
    suspend fun saveExtraction(id: String, text: String, e: ReceiptExtraction): Boolean = db.withWriteTransaction {
        val r = db.receipts().byId(id) ?: return@withWriteTransaction false
        if (r.processingStatus != ReceiptStatus.Processing.name) return@withWriteTransaction false
        val total = e.total?.value
        db.receipts().upsert(
            r.copy(
                merchant = e.merchant?.value, extractedText = text,
                extractedAmountMinor = total?.minor, currencyCode = total?.currencyCode ?: r.currencyCode,
                currencyScale = total?.scale ?: r.currencyScale, extractedDate = e.date?.value,
                confidence = encodeConfidence(e), warnings = encodeWarnings(e.warnings), categoryHint = e.categoryHint,
                parserVersion = e.parserVersion, processingStatus = ReceiptStatus.NeedsReview.name, failureReason = null,
                updatedAt = clock(),
            ),
        )
        true
    }

    /** OCR failed: the image and row stay (PRD §7.2 error handling); the user can retry or type it in. */
    suspend fun fail(id: String, reason: String) {
        db.withWriteTransaction<Unit> {
            val r = db.receipts().byId(id) ?: return@withWriteTransaction
            if (r.processingStatus == ReceiptStatus.Processing.name) db.receipts().setStatus(id, ReceiptStatus.Failed.name, reason, clock())
        }
    }

    /**
     * Posts the reviewed receipt and links it, atomically and idempotently. [input] must use [keyFor].
     * Accepting an already-accepted receipt changes nothing. [rawMerchant] (what the parser read) is remembered as
     * the user's merchant name and category, so the next receipt from that store is pre-filled (purchases only).
     * [fee] is a transfer's fee, its own entry saved with [input] or not at all.
     */
    suspend fun accept(id: String, input: TransactionInput, rawMerchant: String?, fee: TransactionInput? = null): PostResult = db.withWriteTransaction {
        listOfNotNull(input, fee).forEach { require(it.ledger.idempotencyKey == keyFor(id, it.ledger.id)) { "receipt entries use the receipt key" } }
        val r = db.receipts().byId(id) ?: throw NoSuchElementException("unknown receipt")
        when (r.processingStatus) {
            ReceiptStatus.Accepted.name -> return@withWriteTransaction PostResult.AlreadyPosted
            ReceiptStatus.Archived.name -> throw IllegalStateException("receipt was discarded")
        }
        val result = ledger.post(input)
        fee?.let { ledger.post(it) }
        db.receipts().markAccepted(id, input.ledger.id, clock())
        val name = input.merchant?.trim()?.takeIf { it.isNotEmpty() }
        val key = rawMerchant?.let(::aliasKey)?.takeIf { it.isNotEmpty() && input.ledger.kind == TxKind.Expense }
        if (name != null && key != null) {
            val now = clock()
            val existing = db.aliases().byKey(key)
            db.aliases().upsert(MerchantAliasEntity(existing?.id ?: UUID.randomUUID().toString(), key, name, input.categoryId, existing?.createdAt ?: now, now))
        }
        result
    }

    /** Undo of [accept]: deletes (voids) the entry, and the fee if there was one, and puts the receipt back in the queue. */
    suspend fun unaccept(id: String): Boolean = db.withWriteTransaction {
        val r = db.receipts().byId(id) ?: return@withWriteTransaction false
        val tx = r.linkedTransactionId ?: return@withWriteTransaction false
        if (r.processingStatus != ReceiptStatus.Accepted.name) return@withWriteTransaction false
        // The fee carries the receipt's key; the entry itself may have been edited since, which [linkedTransactionId] follows.
        ledger.voidAll((db.transactions().postedIdsByKeyPrefix(keyFor(id, "")) + tx).distinct())
        db.receipts().upsert(r.copy(processingStatus = ReceiptStatus.NeedsReview.name, linkedTransactionId = null, updatedAt = clock()))
        true
    }

    /** The user discards a receipt. Accepted receipts stay (their entry is deleted from the entry itself). */
    suspend fun discard(id: String): Boolean = db.withWriteTransaction {
        val r = db.receipts().byId(id) ?: return@withWriteTransaction false
        if (r.processingStatus == ReceiptStatus.Accepted.name || r.processingStatus == ReceiptStatus.Archived.name) return@withWriteTransaction false
        db.receipts().setStatus(id, ReceiptStatus.Archived.name, null, clock()) > 0
    }

    /** Same image, or a posted entry with exactly [amountMinor] within a day of [day]. Flags only; never deletes. */
    suspend fun duplicates(id: String, amountMinor: Long?, currency: String, day: Long?): ReceiptDuplicates {
        val r = db.receipts().byId(id) ?: return ReceiptDuplicates(emptyList(), emptyList())
        val same = db.receipts().sameImage(r.imageFingerprint, id)
        val similar = if (amountMinor != null && day != null) {
            val from = java.time.LocalDate.ofEpochDay(day - 1).atStartOfDay(zone()).toInstant().toEpochMilli()
            val to = java.time.LocalDate.ofEpochDay(day + 2).atStartOfDay(zone()).toInstant().toEpochMilli() - 1
            db.transactions().postedLike(amountMinor, currency, from, to).filter { !it.idempotencyKey.startsWith(keyFor(id, "")) }
        } else emptyList()
        return ReceiptDuplicates(same, similar)
    }

    suspend fun alias(rawMerchant: String): MerchantAliasEntity? = aliasKey(rawMerchant).takeIf { it.isNotEmpty() }?.let { db.aliases().byKey(it) }

    suspend fun aliases(): List<MerchantAliasEntity> = db.aliases().all()

    suspend fun deleteAlias(id: String) = db.aliases().delete(id)

    suspend fun clearAliases() = db.aliases().clear()

    /**
     * Category for a receipt (PRD §20.2 step 8): the user's rules first, then what they chose for this merchant before,
     * then the parser's keyword hint if such a category exists. Null = leave it for the user.
     */
    suspend fun suggestCategory(merchant: String?, rawMerchant: String?, hint: String?): String? {
        val categories = ledger.categories()
        merchant?.takeIf { it.isNotBlank() }?.let { m ->
            ledger.suggestCategory(m)?.let { name -> categories.firstOrNull { it.name == name }?.let { return it.id } }
        }
        rawMerchant?.let { alias(it) }?.categoryId?.let { id -> if (categories.any { it.id == id }) return id }
        return hint?.let { h -> categories.firstOrNull { it.id == "cat-$h" }?.id }
    }

    /** When the receipt was: its date at noon local time (or now, for today), so day boundaries never shift it. */
    fun occurredAt(day: Long?): Long {
        val today = ledger.today()
        if (day == null || day == today) return clock()
        return java.time.LocalDate.ofEpochDay(day).atTime(LocalTime.NOON).atZone(zone()).toInstant().toEpochMilli()
    }

    companion object {
        fun keyFor(receiptId: String, transactionId: String) = "receipt:$receiptId:$transactionId"

        /** Exact-match key: lower case, letters and digits only, single spaces. "TOKO  CONTOH," → "toko contoh". */
        fun aliasKey(raw: String): String = raw.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

        fun encodeConfidence(e: ReceiptExtraction): String = listOfNotNull(
            e.merchant?.let { "merchant=${it.confidence.name}" },
            e.total?.let { "total=${it.confidence.name}" },
            e.date?.let { "date=${it.confidence.name}" },
        ).joinToString(";")

        fun decodeConfidence(s: String?): Map<String, Confidence> = s.orEmpty().split(';').mapNotNull { part ->
            val (k, v) = part.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
            runCatching { k to Confidence.valueOf(v) }.getOrNull()
        }.toMap()

        // Stored words, spelled out: they must not follow class names, which a shrunk build may change.
        fun encodeWarnings(ws: List<ReceiptWarning>): String = ws.joinToString("\n") {
            when (it) {
                is ReceiptWarning.AmbiguousDate -> "AmbiguousDate:" + it.text.replace('\n', ' ')
                ReceiptWarning.NoTotal -> "NoTotal"
                ReceiptWarning.NoTotalLabel -> "NoTotalLabel"
                ReceiptWarning.TotalsDisagree -> "TotalsDisagree"
                ReceiptWarning.CashChangeMismatch -> "CashChangeMismatch"
                ReceiptWarning.NoDate -> "NoDate"
                ReceiptWarning.NoMerchant -> "NoMerchant"
            }
        }

        fun decodeWarnings(s: String?): List<ReceiptWarning> = s.orEmpty().lines().filter { it.isNotBlank() }.mapNotNull {
            when {
                it.startsWith("AmbiguousDate:") -> ReceiptWarning.AmbiguousDate(it.removePrefix("AmbiguousDate:"))
                it == "NoTotal" -> ReceiptWarning.NoTotal
                it == "NoTotalLabel" -> ReceiptWarning.NoTotalLabel
                it == "TotalsDisagree" -> ReceiptWarning.TotalsDisagree
                it == "CashChangeMismatch" -> ReceiptWarning.CashChangeMismatch
                it == "NoDate" -> ReceiptWarning.NoDate
                it == "NoMerchant" -> ReceiptWarning.NoMerchant
                else -> null
            }
        }
    }
}
