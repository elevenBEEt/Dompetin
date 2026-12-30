package app.dompetin.database

import androidx.room3.withWriteTransaction
import app.dompetin.bridge.AccountKind
import app.dompetin.bridge.TxKind
import app.dompetin.bridge.isForgiven
import app.dompetin.bridge.TxStatus
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Everything in the database, as stored rows (PRD §22.1: full backup, nothing derived). */
data class BackupSnapshot(
    val schemaVersion: Int,
    val createdAt: Long,
    val settings: List<SettingEntity>,
    val accounts: List<AccountEntity>,
    val categories: List<CategoryEntity>,
    val transactions: List<TransactionEntity>,
    val obligations: List<ObligationEntity>,
    val rules: List<RuleEntity>,
    /** v4. Receipt rows; the photos are separate files next to the backup ([PhotoVault], ADR 0012). */
    val receipts: List<ReceiptEntity> = emptyList(),
    val aliases: List<MerchantAliasEntity> = emptyList(),
    /** v5. */
    val bookmarks: List<BookmarkEntity> = emptyList(),
)

/** Why a file can't be restored, in terms the UI turns into one plain sentence. */
sealed class BackupException(message: String) : Exception(message) {
    class NotABackup : BackupException("not a Dompetin backup")
    class PasswordNeeded : BackupException("password needed")
    class WrongPassword : BackupException("wrong password or damaged file")
    class Damaged(detail: String) : BackupException("damaged: $detail")
    class TooNew(val schema: Int) : BackupException("made by a newer version (schema $schema)")
}

/** What the user sees before confirming a restore. */
data class BackupPreview(val createdAt: Long, val accounts: Int, val entries: Int, val encrypted: Boolean)

/**
 * The backup file (ADR 0008):
 * `DOMPETIN` (8 bytes) · format version (1) · mode (1: 0 = plain, 1 = password) · body.
 * Plain body: SHA-256 of the payload (32) · payload. Password body: salt (16) · PBKDF2 iterations (int) · IV (12) ·
 * AES-256-GCM(payload) with the header as associated data. Payload = gzip(JSON of [BackupSnapshot]).
 * Built-in javax.crypto only; nothing leaves the device unless the user picks a destination for the file.
 */
object BackupFormat {
    private val MAGIC = "DOMPETIN".toByteArray(Charsets.US_ASCII)
    private const val VERSION: Byte = 1
    private const val PLAIN: Byte = 0
    private const val ENCRYPTED: Byte = 1
    private const val ITERATIONS = 310_000
    const val FILE_EXTENSION = "dompetin"

    fun encode(snapshot: BackupSnapshot, password: String?, random: SecureRandom = SecureRandom()): ByteArray {
        val payload = gzip(BackupJson.write(snapshot).toByteArray(Charsets.UTF_8))
        val out = ByteArrayOutputStream()
        val header = MAGIC + byteArrayOf(VERSION, if (password.isNullOrEmpty()) PLAIN else ENCRYPTED)
        out.write(header)
        if (password.isNullOrEmpty()) {
            out.write(sha256(payload)); out.write(payload)
        } else {
            val salt = ByteArray(16).also(random::nextBytes)
            val iv = ByteArray(12).also(random::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, ITERATIONS), GCMParameterSpec(128, iv))
            cipher.updateAAD(header)
            out.write(salt); out.write(ByteBuffer.allocate(4).putInt(ITERATIONS).array()); out.write(iv)
            out.write(cipher.doFinal(payload))
        }
        return out.toByteArray()
    }

    fun isEncrypted(bytes: ByteArray): Boolean {
        checkHeader(bytes)
        return bytes[MAGIC.size + 1] == ENCRYPTED
    }

    fun decode(bytes: ByteArray, password: String?): BackupSnapshot {
        val encrypted = isEncrypted(bytes)
        val headerSize = MAGIC.size + 2
        val header = bytes.copyOfRange(0, headerSize)
        val payload = if (!encrypted) {
            if (bytes.size < headerSize + 32) throw BackupException.Damaged("truncated")
            val sum = bytes.copyOfRange(headerSize, headerSize + 32)
            val body = bytes.copyOfRange(headerSize + 32, bytes.size)
            if (!MessageDigest.isEqual(sum, sha256(body))) throw BackupException.Damaged("checksum")
            body
        } else {
            if (password.isNullOrEmpty()) throw BackupException.PasswordNeeded()
            if (bytes.size < headerSize + 16 + 4 + 12 + 16) throw BackupException.Damaged("truncated")
            val buf = ByteBuffer.wrap(bytes, headerSize, bytes.size - headerSize)
            val salt = ByteArray(16).also { buf.get(it) }
            val iterations = buf.int
            if (iterations !in 10_000..10_000_000) throw BackupException.Damaged("iterations")
            val iv = ByteArray(12).also { buf.get(it) }
            val body = ByteArray(buf.remaining()).also { buf.get(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, iv))
            cipher.updateAAD(header)
            try { cipher.doFinal(body) } catch (_: AEADBadTagException) { throw BackupException.WrongPassword() }
        }
        val json = try { String(gunzip(payload), Charsets.UTF_8) } catch (e: java.io.IOException) { throw BackupException.Damaged("gzip") }
        return BackupJson.read(json)
    }

    private fun checkHeader(bytes: ByteArray) {
        if (bytes.size < MAGIC.size + 2 || !bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw BackupException.NotABackup()
        if (bytes[MAGIC.size] != VERSION) throw BackupException.TooNew(-1)
        val mode = bytes[MAGIC.size + 1]
        if (mode != PLAIN && mode != ENCRYPTED) throw BackupException.Damaged("mode")
    }

    private fun key(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        try {
            val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(raw, "AES")
        } finally { spec.clearPassword() }
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)
    private fun gzip(b: ByteArray) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()
    private fun gunzip(b: ByteArray) = GZIPInputStream(ByteArrayInputStream(b)).use { it.readBytes() }
}

/** JSON mapping of the stored rows. Field names are the database column names, so old files stay readable. */
internal object BackupJson {
    fun write(s: BackupSnapshot): String = JSONObject().apply {
        put("app", "dompetin"); put("schema", s.schemaVersion); put("created_at", s.createdAt)
        put("settings", arr(s.settings) { JSONObject().put("key", it.key).put("value", it.value) })
        put("accounts", arr(s.accounts) {
            JSONObject().put("id", it.id).put("name", it.name).put("type", it.type).put("currency_code", it.currencyCode)
                .put("currency_scale", it.currencyScale).put("opening_balance_minor", it.openingBalanceMinor)
                .put("include_in_safe_to_spend", it.includeInSafeToSpend).put("archived", it.archived)
                .put("created_at", it.createdAt).put("updated_at", it.updatedAt)
        })
        put("categories", arr(s.categories) {
            JSONObject().put("id", it.id).put("name", it.name).put("icon", it.icon ?: JSONObject.NULL)
                .put("semantic_color", it.semanticColor ?: JSONObject.NULL).put("parent_id", it.parentId ?: JSONObject.NULL)
                .put("transaction_type", it.transactionType ?: JSONObject.NULL).put("archived", it.archived)
        })
        put("transactions", arr(s.transactions) {
            JSONObject().put("id", it.id).put("idempotency_key", it.idempotencyKey).put("type", it.type)
                .put("amount_minor", it.amountMinor).put("currency_code", it.currencyCode).put("currency_scale", it.currencyScale)
                .put("account_id", it.accountId).put("destination_account_id", it.destinationAccountId ?: JSONObject.NULL)
                .put("category_id", it.categoryId ?: JSONObject.NULL).put("merchant", it.merchant ?: JSONObject.NULL)
                .put("description", it.description ?: JSONObject.NULL).put("transaction_date", it.transactionDate)
                .put("status", it.status).put("created_at", it.createdAt).put("updated_at", it.updatedAt)
                .put("deleted_at", it.deletedAt ?: JSONObject.NULL).put("counterparty", it.counterparty ?: JSONObject.NULL)
        })
        put("obligations", arr(s.obligations) {
            JSONObject().put("id", it.id).put("series_id", it.seriesId).put("name", it.name).put("amount_minor", it.amountMinor)
                .put("currency_code", it.currencyCode).put("currency_scale", it.currencyScale).put("due_day", it.dueDay)
                .put("day_of_month", it.dayOfMonth).put("recurring", it.recurring)
                .put("paid_transaction_id", it.paidTransactionId ?: JSONObject.NULL).put("archived", it.archived)
                .put("created_at", it.createdAt)
        })
        put("rules", arr(s.rules) {
            JSONObject().put("id", it.id).put("merchant_contains", it.merchantContains).put("category", it.category)
                .put("enabled", it.enabled).put("created_at", it.createdAt)
        })
        put("receipts", arr(s.receipts) {
            JSONObject().put("id", it.id).put("local_file_reference", it.localFileReference)
                .put("image_fingerprint", it.imageFingerprint).put("merchant", it.merchant ?: JSONObject.NULL)
                .put("extracted_text", it.extractedText ?: JSONObject.NULL)
                .put("extracted_amount_minor", it.extractedAmountMinor ?: JSONObject.NULL)
                .put("currency_code", it.currencyCode).put("currency_scale", it.currencyScale)
                .put("extracted_date", it.extractedDate ?: JSONObject.NULL).put("confidence", it.confidence ?: JSONObject.NULL)
                .put("warnings", it.warnings ?: JSONObject.NULL).put("category_hint", it.categoryHint ?: JSONObject.NULL)
                .put("parser_version", it.parserVersion ?: JSONObject.NULL).put("processing_status", it.processingStatus)
                .put("failure_reason", it.failureReason ?: JSONObject.NULL)
                .put("linked_transaction_id", it.linkedTransactionId ?: JSONObject.NULL)
                .put("created_at", it.createdAt).put("updated_at", it.updatedAt)
        })
        put("merchant_aliases", arr(s.aliases) {
            JSONObject().put("id", it.id).put("raw_key", it.rawKey).put("name", it.name)
                .put("category_id", it.categoryId ?: JSONObject.NULL).put("created_at", it.createdAt).put("updated_at", it.updatedAt)
        })
        put("bookmarks", arr(s.bookmarks) {
            JSONObject().put("id", it.id).put("source_transaction_id", it.sourceTransactionId)
                .put("template_data", it.templateData).put("created_at", it.createdAt)
        })
    }.toString()

    fun read(text: String): BackupSnapshot = try {
        val o = JSONObject(text)
        if (o.optString("app") != "dompetin") throw BackupException.NotABackup()
        val schema = o.getInt("schema")
        if (schema > DompetinDatabase.SCHEMA_VERSION) throw BackupException.TooNew(schema)
        BackupSnapshot(
            schemaVersion = schema,
            createdAt = o.getLong("created_at"),
            settings = list(o, "settings") { SettingEntity(it.getString("key"), it.getString("value")) },
            accounts = list(o, "accounts") {
                AccountEntity(
                    it.getString("id"), it.getString("name"), it.getString("type"), it.getString("currency_code"),
                    it.getInt("currency_scale"), it.getLong("opening_balance_minor"), it.getBoolean("include_in_safe_to_spend"),
                    it.getBoolean("archived"), it.getLong("created_at"), it.getLong("updated_at"),
                )
            },
            categories = list(o, "categories") {
                CategoryEntity(
                    it.getString("id"), it.getString("name"), it.str("icon"), it.str("semantic_color"), it.str("parent_id"),
                    it.str("transaction_type"), it.getBoolean("archived"),
                )
            },
            transactions = list(o, "transactions") {
                TransactionEntity(
                    id = it.getString("id"), idempotencyKey = it.getString("idempotency_key"), type = it.getString("type"),
                    amountMinor = it.getLong("amount_minor"), currencyCode = it.getString("currency_code"),
                    currencyScale = it.getInt("currency_scale"), accountId = it.getString("account_id"),
                    destinationAccountId = it.str("destination_account_id"), categoryId = it.str("category_id"),
                    merchant = it.str("merchant"), description = it.str("description"),
                    transactionDate = it.getLong("transaction_date"), status = it.getString("status"),
                    createdAt = it.getLong("created_at"), updatedAt = it.getLong("updated_at"),
                    deletedAt = if (it.isNull("deleted_at")) null else it.getLong("deleted_at"),
                    counterparty = it.str("counterparty"),
                )
            },
            obligations = list(o, "obligations") {
                ObligationEntity(
                    it.getString("id"), it.getString("series_id"), it.getString("name"), it.getLong("amount_minor"),
                    it.getString("currency_code"), it.getInt("currency_scale"), it.getLong("due_day"), it.getInt("day_of_month"),
                    it.getBoolean("recurring"), it.str("paid_transaction_id"), it.getBoolean("archived"), it.getLong("created_at"),
                )
            },
            rules = list(o, "rules") {
                RuleEntity(it.getString("id"), it.getString("merchant_contains"), it.getString("category"), it.getBoolean("enabled"), it.getLong("created_at"))
            },
            receipts = list(o, "receipts") {
                ReceiptEntity(
                    id = it.getString("id"), localFileReference = it.getString("local_file_reference"),
                    imageFingerprint = it.getString("image_fingerprint"), merchant = it.str("merchant"),
                    extractedText = it.str("extracted_text"), extractedAmountMinor = it.long("extracted_amount_minor"),
                    currencyCode = it.getString("currency_code"), currencyScale = it.getInt("currency_scale"),
                    extractedDate = it.long("extracted_date"), confidence = it.str("confidence"), warnings = it.str("warnings"),
                    categoryHint = it.str("category_hint"), parserVersion = it.long("parser_version")?.toInt(),
                    processingStatus = it.getString("processing_status"), failureReason = it.str("failure_reason"),
                    linkedTransactionId = it.str("linked_transaction_id"),
                    createdAt = it.getLong("created_at"), updatedAt = it.getLong("updated_at"),
                )
            },
            aliases = list(o, "merchant_aliases") {
                MerchantAliasEntity(it.getString("id"), it.getString("raw_key"), it.getString("name"), it.str("category_id"), it.getLong("created_at"), it.getLong("updated_at"))
            },
            bookmarks = list(o, "bookmarks") {
                BookmarkEntity(it.getString("id"), it.getString("source_transaction_id"), it.getString("template_data"), it.getLong("created_at"))
            },
        )
    } catch (e: org.json.JSONException) {
        throw BackupException.Damaged("json")
    }

    private fun JSONObject.str(name: String): String? = if (isNull(name)) null else getString(name)
    private fun JSONObject.long(name: String): Long? = if (isNull(name)) null else getLong(name)
    private fun <T> arr(items: List<T>, f: (T) -> JSONObject) = JSONArray().also { a -> items.forEach { a.put(f(it)) } }
    /** Missing array = table didn't exist in that schema (e.g. no bills before v3). */
    private fun <T> list(o: JSONObject, name: String, f: (JSONObject) -> T): List<T> {
        val a = o.optJSONArray(name) ?: return emptyList()
        return List(a.length()) { f(a.getJSONObject(it)) }
    }
}

/**
 * Backup and restore (PRD §22). Restore never touches current data until the whole file has been read, checked
 * and a safety copy of the current data has been written; the replacement then happens in **one** write
 * transaction that the engine re-verifies, so a failure at any point leaves the database exactly as it was.
 */
class BackupStore(
    private val db: DompetinDatabase,
    private val repository: LedgerRepository,
    private val safetyDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun snapshot(): BackupSnapshot = db.withWriteTransaction {
        // A write transaction gives a consistent read of every table at once.
        val d = db.backup()
        BackupSnapshot(DompetinDatabase.SCHEMA_VERSION, clock(), d.settings(), d.accounts(), d.categories(), d.transactions(), d.obligations(), d.rules(), d.receipts(), d.aliases(), d.bookmarks())
    }

    suspend fun export(password: String?): ByteArray = BackupFormat.encode(snapshot(), password)

    /** A backup file, the [fingerprint] of what it contains and its receipt rows, all from one consistent read. */
    class Exported(val bytes: ByteArray, val fingerprint: String, val receipts: List<ReceiptEntity>)

    suspend fun exportWithFingerprint(password: String?): Exported {
        val s = snapshot()
        return Exported(BackupFormat.encode(s, password), fingerprint(s), s.receipts)
    }

    /** Fingerprint of the current data, to tell whether anything changed since the last backup. */
    suspend fun fingerprint(): String = fingerprint(snapshot())

    private fun fingerprint(s: BackupSnapshot): String {
        // Ignore the backup bookkeeping itself, or every backup would "change" the data.
        val content = s.copy(createdAt = 0, settings = s.settings.filter { it.key != LAST_BACKUP_KEY })
        return MessageDigest.getInstance("SHA-256").digest(BackupJson.write(content).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    /** Reads and checks [bytes] without changing anything. */
    fun inspect(bytes: ByteArray, password: String?): Pair<BackupSnapshot, BackupPreview> {
        val s = BackupFormat.decode(bytes, password)
        validate(s)
        return s to BackupPreview(s.createdAt, s.accounts.size, s.transactions.count { it.status == TxStatus.Posted.name }, BackupFormat.isEncrypted(bytes))
    }

    suspend fun restore(bytes: ByteArray, password: String?) {
        val (incoming, _) = inspect(bytes, password)
        writeSafetyCopy()
        db.withWriteTransaction<Unit> {
            val d = db.backup()
            d.clearBookmarks(); d.clearAliases(); d.clearReceipts()
            d.clearObligations(); d.clearTransactions(); d.clearRules(); d.clearCategories(); d.clearAccounts(); d.clearSettings()
            d.insertSettings(incoming.settings)
            d.insertAccounts(incoming.accounts)
            d.insertCategories(incoming.categories)
            d.insertTransactions(incoming.transactions)
            d.insertObligations(incoming.obligations)
            d.insertRules(incoming.rules)
            d.insertReceipts(incoming.receipts)
            d.insertAliases(incoming.aliases)
            d.insertBookmarks(incoming.bookmarks)
            repository.verifyLedger() // the engine must accept the restored ledger, or everything rolls back
        }
    }

    /** Photo files the safety copies still refer to: kept, or a safety copy would lose its receipts. */
    fun safetyPhotoNames(): Set<String> = safetyCopies().flatMap { f ->
        runCatching { BackupFormat.decode(f.readBytes(), null).receipts.map { it.localFileReference } }.getOrDefault(emptyList())
    }.toSet()

    /** The most recent safety copy, if any (kept on this phone only; the last [KEEP] are kept). */
    fun safetyCopies(): List<File> =
        safetyDir.listFiles { f -> f.name.startsWith("before-restore-") }?.sortedByDescending { it.name }.orEmpty()

    private suspend fun writeSafetyCopy() {
        safetyDir.mkdirs()
        val target = File(safetyDir, "before-restore-${clock()}.${BackupFormat.FILE_EXTENSION}")
        val tmp = File(safetyDir, target.name + ".tmp")
        tmp.writeBytes(BackupFormat.encode(snapshot(), null))
        if (!tmp.renameTo(target)) { tmp.delete(); throw java.io.IOException("could not write safety copy") }
        safetyCopies().drop(KEEP).forEach { it.delete() }
    }

    /** Structural checks the database would otherwise only catch half-way (all before any write). */
    private fun validate(s: BackupSnapshot) {
        fun fail(what: String): Nothing = throw BackupException.Damaged(what)
        fun <T> unique(items: List<T>, key: (T) -> String, what: String) { if (items.map(key).toSet().size != items.size) fail("duplicate $what") }
        unique(s.accounts, { it.id }, "account"); unique(s.categories, { it.id }, "category")
        unique(s.transactions, { it.id }, "entry"); unique(s.transactions, { it.idempotencyKey }, "entry key")
        unique(s.obligations, { it.id }, "bill"); unique(s.rules, { it.id }, "rule"); unique(s.settings, { it.key }, "setting")
        val accounts = s.accounts.map { it.id }.toSet()
        val categories = s.categories.map { it.id }.toSet()
        val txIds = s.transactions.map { it.id }.toSet()
        val kinds = AccountKind.entries.map { it.name }.toSet()
        val txKinds = TxKind.entries.map { it.name }.toSet()
        val statuses = TxStatus.entries.map { it.name }.toSet()
        s.accounts.forEach { if (it.type !in kinds || it.currencyScale !in 0..4) fail("account") }
        s.categories.forEach { if (it.parentId != null && it.parentId !in categories) fail("category parent") }
        s.transactions.forEach {
            if (it.type !in txKinds || it.status !in statuses) fail("entry type")
            if (it.accountId !in accounts) fail("entry account")
            if (it.destinationAccountId != null && it.destinationAccountId !in accounts) fail("entry account")
            if (it.categoryId != null && it.categoryId !in categories) fail("entry category")
        }
        s.obligations.forEach { if (it.paidTransactionId != null && it.paidTransactionId !in txIds) fail("bill payment") }
        unique(s.receipts, { it.id }, "receipt"); unique(s.aliases, { it.rawKey }, "merchant name")
        val receiptStates = ReceiptStatus.entries.map { it.name }.toSet()
        s.receipts.forEach {
            if (it.processingStatus !in receiptStates) fail("receipt state")
            if (it.linkedTransactionId != null && it.linkedTransactionId !in txIds) fail("receipt entry")
            // Only a plain file name inside the receipts folder, never a path.
            if (it.localFileReference.isEmpty() || it.localFileReference.contains('/') || it.localFileReference.contains('\\') || it.localFileReference.startsWith(".")) fail("receipt file")
        }
        unique(s.bookmarks, { it.id }, "bookmark"); unique(s.bookmarks, { it.sourceTransactionId }, "bookmark entry")
        s.bookmarks.forEach { if (it.sourceTransactionId !in txIds || EntryTemplate.fromJson(it.templateData) == null) fail("bookmark") }
        s.aliases.forEach { if (it.categoryId != null && it.categoryId !in categories) fail("merchant category") }
    }

    companion object {
        const val KEEP = 3
        /** Setting holding the time of the last successful backup (epoch ms). */
        const val LAST_BACKUP_KEY = "last_backup_at"
    }
}

/**
 * Spreadsheet export of entries (PRD §22.2). **Not encrypted** – the UI says so. Amounts are written exactly from the
 * stored integer (no rounding, no floats); cells that a spreadsheet would run as a formula are prefixed with '.
 */
object CsvExport {
    /** Their account is only a reference: naming it would make sums per account wrong. */
    private val noMoneyMoved = TxKind.entries.filter { it.isForgiven }.map { it.name }.toSet()

    fun write(s: BackupSnapshot, dateOf: (Long) -> String): ByteArray {
        val accounts = s.accounts.associate { it.id to it.name }
        val categories = s.categories.associate { it.id to it.name }
        val sb = StringBuilder("date,type,amount,currency,account,to_account,category,person,note\r\n")
        s.transactions.filter { it.status == TxStatus.Posted.name }.sortedWith(compareBy({ it.transactionDate }, { it.createdAt })).forEach { t ->
            val amount = java.math.BigDecimal.valueOf(t.amountMinor, t.currencyScale).toPlainString()
            listOf(
                dateOf(t.transactionDate), t.type, amount, t.currencyCode, if (t.type in noMoneyMoved) "" else accounts[t.accountId].orEmpty(),
                t.destinationAccountId?.let { accounts[it] }.orEmpty(), t.categoryId?.let { categories[it] }.orEmpty(),
                t.counterparty.orEmpty(), listOfNotNull(t.merchant, t.description).joinToString(" – "),
            ).joinTo(sb, ",") { cell(it) }
            sb.append("\r\n")
        }
        return ("\uFEFF" + sb).toByteArray(Charsets.UTF_8) // BOM so spreadsheet apps read UTF-8 (names with accents)
    }

    internal fun cell(v: String): String {
        val number = Regex("-?\\d+(\\.\\d+)?").matches(v) // amounts (a balance adjustment may be negative) stay numbers
        val safe = if (!number && v.isNotEmpty() && v[0] in "=+-@\t\r") "'$v" else v
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}
