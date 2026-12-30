package app.dompetin.database

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.dompetin.bridge.AccountKind
import app.dompetin.bridge.Confidence
import app.dompetin.bridge.Extracted
import app.dompetin.bridge.LedgerTransaction
import app.dompetin.bridge.Money
import app.dompetin.bridge.NativeDompetinEngine
import app.dompetin.bridge.ReceiptExtraction
import app.dompetin.bridge.ReceiptWarning
import app.dompetin.bridge.TxKind
import app.dompetin.bridge.TxStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.ZoneOffset

/** Real SQLite + real Rust engine. Synthetic receipts and amounts only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReceiptRepositoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "receipt-test.db"
    private lateinit var db: DompetinDatabase
    private lateinit var ledger: LedgerRepository
    private lateinit var receipts: ReceiptRepository
    private var now = 20_000L * 86_400_000L // a fixed day

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        db = Room.databaseBuilder<DompetinDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()
        ledger = LedgerRepository(db, NativeDompetinEngine(), clock = { now }, zone = { ZoneOffset.UTC })
        receipts = ReceiptRepository(db, ledger, clock = { now }, zone = { ZoneOffset.UTC })
        runBlocking {
            ledger.seedCategories()
            ledger.createAccount(NewAccount("cash", "Cash", AccountKind.Cash, Money.idr(1_000_000)))
        }
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
    }

    private fun extraction(total: Long? = 25_000, merchant: String? = "Toko Contoh", day: Long? = 20_000) = ReceiptExtraction(
        parserVersion = 1, rows = listOf("TOKO CONTOH", "TOTAL 25.000"),
        merchant = merchant?.let { Extracted(it, 0, Confidence.High) },
        total = total?.let { Extracted(Money.idr(it), 1, Confidence.Medium) },
        date = day?.let { Extracted(it, 1, Confidence.High) },
        subtotal = null, tax = null, cash = null, change = null, categoryHint = "groceries",
        warnings = listOf(ReceiptWarning.AmbiguousDate("03/04/24")),
    )

    private fun acceptInput(id: String, amount: Long = 25_000, merchant: String = "Toko Contoh", category: String? = "cat-groceries") = TransactionInput(
        LedgerTransaction("rcpt-$id", ReceiptRepository.keyFor(id, "rcpt-$id"), TxKind.Expense, Money.idr(amount), "cash", null, TxStatus.Posted),
        occurredAt = now, categoryId = category, merchant = merchant,
    )

    private suspend fun ready(id: String, fingerprint: String = "fp-$id") {
        receipts.add(id, "$id.jpg", fingerprint)
        assertTrue(receipts.start(id))
        assertTrue(receipts.saveExtraction(id, "TOKO CONTOH\nTOTAL 25.000", extraction()))
    }

    private suspend fun cash() = ledger.balances().first { it.accountId == "cash" }.balance.minor

    /** The words in the database. A shrunk build renames classes, so they are fixed here and in the code. */
    @Test fun everyWarningIsStoredUnderItsOwnWordAndReadBack() {
        val all = listOf(
            ReceiptWarning.NoTotal, ReceiptWarning.NoTotalLabel, ReceiptWarning.TotalsDisagree, ReceiptWarning.CashChangeMismatch,
            ReceiptWarning.NoDate, ReceiptWarning.NoMerchant, ReceiptWarning.AmbiguousDate("03/04/24"),
        )
        val stored = ReceiptRepository.encodeWarnings(all)
        assertEquals("NoTotal\nNoTotalLabel\nTotalsDisagree\nCashChangeMismatch\nNoDate\nNoMerchant\nAmbiguousDate:03/04/24", stored)
        assertEquals(all, ReceiptRepository.decodeWarnings(stored))
    }

    @Test
    fun draftsNeverChangeBalances() = runBlocking {
        ready("r1")
        val r = receipts.get("r1")!!
        assertEquals(ReceiptStatus.NeedsReview.name, r.processingStatus)
        assertEquals(25_000L, r.extractedAmountMinor)
        assertEquals(mapOf("merchant" to Confidence.High, "total" to Confidence.Medium, "date" to Confidence.High), ReceiptRepository.decodeConfidence(r.confidence))
        assertEquals(listOf<ReceiptWarning>(ReceiptWarning.AmbiguousDate("03/04/24")), ReceiptRepository.decodeWarnings(r.warnings))
        assertEquals(1_000_000L, cash())
        assertEquals(0, db.transactions().count())
    }

    @Test
    fun acceptPostsExactlyOnceAndLeavesTheQueue() = runBlocking {
        ready("r1")
        // The user corrected the amount from 25.000 to 26.000.
        assertEquals(PostResult.Posted, receipts.accept("r1", acceptInput("r1", 26_000), "TOKO CONTOH"))
        assertEquals(PostResult.AlreadyPosted, receipts.accept("r1", acceptInput("r1", 26_000), "TOKO CONTOH"))
        assertEquals(974_000L, cash())
        assertEquals(1, db.transactions().count())
        val r = receipts.get("r1")!!
        assertEquals(ReceiptStatus.Accepted.name, r.processingStatus)
        assertEquals("rcpt-r1", r.linkedTransactionId)
        assertEquals(25_000L, r.extractedAmountMinor) // what OCR read is kept as evidence
        assertTrue(receipts.open().isEmpty())
    }

    @Test
    fun failedPostLeavesReceiptInQueue() = runBlocking {
        ready("r1")
        val bad = acceptInput("r1").let { it.copy(ledger = it.ledger.copy(accountId = "nope")) }
        try { receipts.accept("r1", bad, "TOKO CONTOH"); fail("expected failure") } catch (_: Exception) { }
        assertEquals(ReceiptStatus.NeedsReview.name, receipts.get("r1")!!.processingStatus)
        assertEquals(0, db.transactions().count())
        assertTrue(receipts.aliases().isEmpty())
    }

    @Test
    fun acceptRequiresTheReceiptKey() = runBlocking {
        ready("r1")
        val wrong = acceptInput("r1").let { it.copy(ledger = it.ledger.copy(idempotencyKey = "other")) }
        try { receipts.accept("r1", wrong, null); fail("expected failure") } catch (_: IllegalArgumentException) { }
        assertEquals(0, db.transactions().count())
    }

    @Test
    fun acceptRemembersMerchantAndCategory() = runBlocking {
        ready("r1")
        receipts.accept("r1", acceptInput("r1", merchant = "Toko Contoh Jaya", category = "cat-food"), "TOKO  CONTOH,")
        val alias = receipts.alias("toko contoh")
        assertEquals("Toko Contoh Jaya", alias?.name)
        assertEquals("cat-food", alias?.categoryId)
        // History beats the keyword hint; rules beat history.
        assertEquals("cat-food", receipts.suggestCategory("Toko Contoh Jaya", "TOKO CONTOH", "groceries"))
        ledger.saveRule(RuleEntity("rule1", "contoh", "Shopping", true, 1))
        assertEquals("cat-shopping", receipts.suggestCategory("Toko Contoh Jaya", "TOKO CONTOH", "groceries"))
        assertEquals("cat-groceries", receipts.suggestCategory("Pasar", "PASAR", "groceries"))
        assertNull(receipts.suggestCategory(null, null, "unknown"))
        receipts.clearAliases()
        assertNull(receipts.alias("TOKO CONTOH"))
    }

    @Test
    fun duplicatesAreFlaggedNotRemoved() = runBlocking {
        ready("r1", fingerprint = "same")
        receipts.accept("r1", acceptInput("r1"), null)
        ready("r2", fingerprint = "same")
        val d = receipts.duplicates("r2", 25_000, "IDR", 20_000)
        assertEquals(listOf("r1"), d.sameImage.map { it.id })
        assertEquals(listOf("rcpt-r1"), d.similarEntries.map { it.id })
        assertTrue(receipts.duplicates("r2", 25_000, "IDR", 19_990).similarEntries.isEmpty())
        assertTrue(receipts.duplicates("r2", 99_000, "IDR", 20_000).similarEntries.isEmpty())
        assertEquals(1, receipts.open().size) // r2 is still there for the user to decide
    }

    @Test
    fun failureKeepsReceiptAndRetryWorks() = runBlocking {
        receipts.add("r1", "r1.jpg", "fp")
        assertTrue(receipts.start("r1"))
        assertFalse(receipts.start("r1")) // already claimed
        receipts.fail("r1", "ocr")
        assertEquals(ReceiptStatus.Failed.name, receipts.get("r1")!!.processingStatus)
        assertEquals("ocr", receipts.get("r1")!!.failureReason)
        assertTrue(receipts.start("r1"))
        assertTrue(receipts.saveExtraction("r1", "", extraction(total = null, merchant = null, day = null)))
        val r = receipts.get("r1")!!
        assertEquals(ReceiptStatus.NeedsReview.name, r.processingStatus)
        assertNull(r.extractedAmountMinor) // missing stays missing
    }

    @Test
    fun interruptedProcessingReturnsToQueue() = runBlocking {
        receipts.add("r1", "r1.jpg", "fp")
        receipts.start("r1")
        assertEquals(1, receipts.resetInterrupted())
        assertEquals(ReceiptStatus.Imported.name, receipts.get("r1")!!.processingStatus)
        assertTrue(receipts.start("r1"))
    }

    @Test
    fun discardedReceiptCannotBeAccepted() = runBlocking {
        ready("r1")
        assertTrue(receipts.discard("r1"))
        assertTrue(receipts.open().isEmpty())
        try { receipts.accept("r1", acceptInput("r1"), null); fail("expected failure") } catch (_: IllegalStateException) { }
        assertEquals(0, db.transactions().count())
        assertFalse(receipts.saveExtraction("r1", "", extraction())) // late OCR result doesn't revive it
    }

    @Test
    fun undoAcceptVoidsTheEntryAndRequeues() = runBlocking {
        ready("r1")
        receipts.accept("r1", acceptInput("r1"), null)
        assertTrue(receipts.unaccept("r1"))
        assertFalse(receipts.unaccept("r1"))
        assertEquals(1_000_000L, cash())
        assertEquals(ReceiptStatus.NeedsReview.name, receipts.get("r1")!!.processingStatus)
        val again = TransactionInput(
            LedgerTransaction("rcpt-r1b", ReceiptRepository.keyFor("r1", "rcpt-r1b"), TxKind.Expense, Money.idr(25_000), "cash", null, TxStatus.Posted),
            occurredAt = now, merchant = "Toko Contoh",
        )
        assertEquals(PostResult.Posted, receipts.accept("r1", again, null))
        assertEquals(975_000L, cash())
    }

    @Test
    fun receiptDateIsNoonOrNow() {
        assertEquals(now, receipts.occurredAt(20_000))
        assertEquals(now, receipts.occurredAt(null))
        assertEquals(19_990L * 86_400_000L + 12 * 3_600_000L, receipts.occurredAt(19_990))
    }
}
