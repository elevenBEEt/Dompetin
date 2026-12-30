package app.dompetin.database

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.dompetin.bridge.AccountKind
import app.dompetin.bridge.LedgerTransaction
import app.dompetin.bridge.Money
import app.dompetin.bridge.NativeDompetinEngine
import app.dompetin.bridge.TxKind
import app.dompetin.bridge.TxStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Backup/restore against real SQLite + the real Rust engine. Synthetic data only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val names = listOf("backup-a.db", "backup-b.db")
    private lateinit var a: DompetinDatabase
    private lateinit var b: DompetinDatabase
    private lateinit var repoA: LedgerRepository
    private lateinit var repoB: LedgerRepository
    private lateinit var storeA: BackupStore
    private lateinit var storeB: BackupStore
    private lateinit var safety: File
    private var now = 1_000L

    private fun open(n: String) = Room.databaseBuilder<DompetinDatabase>(context, n).setDriver(AndroidSQLiteDriver()).build()

    @Before
    fun setUp() {
        names.forEach { context.deleteDatabase(it) }
        a = open(names[0]); b = open(names[1])
        val engine = NativeDompetinEngine()
        repoA = LedgerRepository(a, engine, clock = { now++ }, zone = { java.time.ZoneOffset.UTC })
        repoB = LedgerRepository(b, engine, clock = { now++ }, zone = { java.time.ZoneOffset.UTC })
        safety = File(context.filesDir, "backup-test-safety").also { it.deleteRecursively() }
        storeA = BackupStore(a, repoA, File(safety, "a"), clock = { now++ })
        storeB = BackupStore(b, repoB, File(safety, "b"), clock = { now++ })
        runBlocking {
            repoA.seedCategories()
            repoA.createAccount(NewAccount("cash", "Cash", AccountKind.Cash, Money.idr(1_000_000)))
            repoA.createAccount(NewAccount("bank", "Bank, \"main\"", AccountKind.Bank, Money.idr(2_000_000)))
            repoA.post(TransactionInput(LedgerTransaction("t1", "k1", TxKind.Expense, Money.idr(35_000), "cash", null, TxStatus.Posted), 86_400_000L, categoryId = "cat-food", merchant = "=lunch, with \"friends\""))
            repoA.post(TransactionInput(LedgerTransaction("t2", "k2", TxKind.MoneyLent, Money.idr(100_000), "bank", null, TxStatus.Posted, counterparty = "Budi"), 86_400_000L))
            repoA.post(TransactionInput(LedgerTransaction("t3", "k3", TxKind.Expense, Money.idr(5_000), "cash", null, TxStatus.Posted), 86_400_000L))
            repoA.void("t3")
            repoA.addBill("bill-1", "Rent", Money.idr(500_000), 20L, recurring = true)
            repoA.setSavingsReserve(Money.idr(200_000))
            repoA.saveRule(RuleEntity("r1", "kopi", "Food", true, 1L))
            a.receipts().insert(receipt("rc1", "t1", ReceiptStatus.Accepted))
            a.receipts().insert(receipt("rc2", null, ReceiptStatus.NeedsReview))
            a.aliases().upsert(MerchantAliasEntity("al1", "warung contoh", "Warung Contoh", "cat-food", 1L, 1L))
            repoA.bookmark("t1")

            repoB.createAccount(NewAccount("other", "Other phone", AccountKind.Cash, Money.idr(7)))
        }
    }

    @After
    fun tearDown() {
        a.close(); b.close()
        names.forEach { context.deleteDatabase(it) }
        safety.deleteRecursively()
    }

    private fun receipt(id: String, tx: String?, status: ReceiptStatus, file: String = "$id.jpg") = ReceiptEntity(
        id, file, "fp-$id", "Warung Contoh", "WARUNG CONTOH\nTOTAL 35.000", 35_000, "IDR", 0, 1L, "total=High", "NoDate", "food", 1,
        status.name, null, tx, 1L, 1L,
    )

    @Test
    fun receiptsWithUnsafeFileNamesOrMissingEntriesAreRejected() = runBlocking {
        val good = storeA.snapshot()
        for (bad in listOf(receipt("x", null, ReceiptStatus.Imported, file = "../escape.jpg"), receipt("y", "missing", ReceiptStatus.Accepted))) {
            val file = BackupFormat.encode(good.copy(receipts = good.receipts + bad), null)
            try { storeB.restore(file, null); org.junit.Assert.fail("expected rejection") } catch (_: BackupException.Damaged) { }
        }
        assertEquals(1, b.backup().accounts().size) // untouched
        assertTrue(b.backup().receipts().isEmpty())
    }

    @Test
    fun aBookmarkWithoutItsEntryIsRejected() = runBlocking {
        val good = storeA.snapshot()
        val file = BackupFormat.encode(good.copy(bookmarks = good.bookmarks.map { it.copy(sourceTransactionId = "missing") }), null)
        expect<BackupException.Damaged> { storeB.restore(file, null) }
        assertEquals(1, b.backup().accounts().size)
    }

    @Test
    fun safetyCopiesStillNameTheirPhotos() = runBlocking {
        assertTrue(storeA.safetyPhotoNames().isEmpty())
        storeA.restore(storeB.export(null), null) // replaces everything, receipts included
        assertTrue(a.backup().receipts().isEmpty())
        assertEquals(setOf("rc1.jpg", "rc2.jpg"), storeA.safetyPhotoNames())
    }

    private fun tables(store: BackupStore) = runBlocking { store.snapshot().copy(createdAt = 0, schemaVersion = 0) }

    @Test
    fun plainBackupRestoresEveryTableExactly() = runBlocking {
        val file = storeA.export(null)
        assertFalse(BackupFormat.isEncrypted(file))
        storeB.restore(file, null)
        assertEquals(tables(storeA), tables(storeB))
        assertEquals("=lunch, with \"friends\"", repoB.bookmarks().single().template.merchant)
        assertEquals(repoA.balances(), repoB.balances())
        assertEquals(repoA.savingsReserve(), repoB.savingsReserve())
    }

    @Test
    fun passwordBackupNeedsTheRightPassword() = runBlocking {
        val file = storeA.export("correct horse")
        assertTrue(BackupFormat.isEncrypted(file))
        // The plain text of the data must not appear in the file.
        assertFalse(String(file, Charsets.ISO_8859_1).contains("Budi"))
        expect<BackupException.PasswordNeeded> { storeB.inspect(file, null) }
        expect<BackupException.WrongPassword> { storeB.inspect(file, "wrong") }
        val (_, preview) = storeB.inspect(file, "correct horse")
        assertEquals(2, preview.accounts); assertEquals(2, preview.entries); assertTrue(preview.encrypted)
        storeB.restore(file, "correct horse")
        assertEquals(tables(storeA), tables(storeB))
    }

    @Test
    fun damagedOrForeignFilesChangeNothing() = runBlocking {
        val before = tables(storeB)
        val file = storeA.export(null)
        val flipped = file.copyOf().also { it[it.size - 3] = (it[it.size - 3].toInt() xor 0x55).toByte() }
        expect<BackupException.Damaged> { storeB.restore(flipped, null) }
        expect<BackupException.Damaged> { storeB.restore(file.copyOf(file.size / 2), null) }
        expect<BackupException.NotABackup> { storeB.restore("hello, not a backup".toByteArray(), null) }
        val enc = storeA.export("pw")
        val flippedEnc = enc.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        expect<BackupException.WrongPassword> { storeB.restore(flippedEnc, "pw") }
        assertEquals(before, tables(storeB))
        assertTrue(storeB.safetyCopies().isEmpty()) // nothing was even attempted
    }

    @Test
    fun aBackupTheEngineRejectsRollsBackCompletely() = runBlocking {
        val before = tables(storeB)
        // Structurally valid, but the balance overflows: only the engine can tell, inside the transaction.
        val s = storeA.snapshot()
        val bad = s.copy(transactions = s.transactions.map { if (it.id == "t1") it.copy(type = "Income", amountMinor = Long.MAX_VALUE) else it })
        try { storeB.restore(BackupFormat.encode(bad, null), null); fail("expected rejection") } catch (_: Exception) {}
        assertEquals(before, tables(storeB))
        assertEquals(1, storeB.safetyCopies().size) // the safety copy was written before the attempt
        // …and it holds the data that was there.
        val saved = BackupFormat.decode(storeB.safetyCopies().first().readBytes(), null)
        assertEquals(listOf("Other phone"), saved.accounts.map { it.name })
    }

    @Test
    fun brokenReferencesAreRejectedBeforeAnyWrite() = runBlocking {
        val s = storeA.snapshot()
        val orphan = s.copy(transactions = s.transactions + s.transactions.first().copy(id = "x", idempotencyKey = "x", accountId = "missing"))
        expect<BackupException.Damaged> { storeB.restore(BackupFormat.encode(orphan, null), null) }
        val newer = s.copy(schemaVersion = DompetinDatabase.SCHEMA_VERSION + 1)
        expect<BackupException.TooNew> { storeB.restore(BackupFormat.encode(newer, null), null) }
        assertTrue(storeB.safetyCopies().isEmpty())
    }

    @Test
    fun onlyTheLastThreeSafetyCopiesAreKept() = runBlocking {
        val file = storeA.export(null)
        repeat(5) { storeB.restore(file, null) }
        assertEquals(BackupStore.KEEP, storeB.safetyCopies().size)
    }

    @Test
    fun csvHasPostedEntriesOnlyAndIsSpreadsheetSafe() = runBlocking {
        val csv = String(CsvExport.write(storeA.snapshot()) { "2026-01-02" }, Charsets.UTF_8).removePrefix("\uFEFF")
        val lines = csv.trimEnd().split("\r\n")
        assertEquals("date,type,amount,currency,account,to_account,category,person,note", lines[0])
        assertEquals(3, lines.size) // header + 2 posted (the voided one is left out)
        assertTrue(lines.any { it == "2026-01-02,Expense,35000,IDR,Cash,,Food,,\"'=lunch, with \"\"friends\"\"\"" })
        assertTrue(lines.any { it.startsWith("2026-01-02,MoneyLent,100000,IDR,\"Bank, \"\"main\"\"\",,,Budi,") })
        assertEquals("-5000", CsvExport.cell("-5000"))
        assertEquals("'-cmd", CsvExport.cell("-cmd"))
    }

    /** Forgiven debts travel in a backup, and the spreadsheet names no account for them: nothing left it. */
    @Test
    fun aForgivenLoanSurvivesABackupAndIsNotCashInTheSpreadsheet() = runBlocking {
        val repoA = LedgerRepository(a, NativeDompetinEngine())
        repoA.post(TransactionInput(LedgerTransaction("f1", "kf1", TxKind.LoanForgiven, Money.idr(30_000), "bank", null, TxStatus.Posted, counterparty = "Budi"), 86_400_000L))
        assertEquals(70_000L, repoA.dashboard().owedToMe.minor)
        storeB.restore(storeA.export("secret"), "secret")
        val d = LedgerRepository(b, NativeDompetinEngine()).dashboard()
        assertEquals(listOf(70_000L, 30_000L), listOf(d.owedToMe.minor, d.iou.single().forgivenByMe.minor))
        assertEquals(repoA.balances(), d.balances)
        val csv = String(CsvExport.write(storeA.snapshot()) { "2026-01-02" }, Charsets.UTF_8)
        assertTrue(csv, csv.lines().any { it.trimEnd() == "2026-01-02,LoanForgiven,30000,IDR,,,,Budi," })
    }

    @Test
    fun sameSnapshotEncodesToTheSamePlainBytes() = runBlocking {
        val s = storeA.snapshot()
        assertArrayEquals(BackupFormat.encode(s, null), BackupFormat.encode(s, null))
    }

    private inline fun <reified T : Throwable> expect(block: () -> Unit) {
        try { block(); fail("expected ${T::class.simpleName}") } catch (t: Throwable) {
            if (t !is T) throw AssertionError("expected ${T::class.simpleName}, got $t", t)
        }
    }
}
