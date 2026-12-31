package app.dompetin.data

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.dompetin.bridge.NativeDompetinEngine
import app.dompetin.bridge.OcrLine
import app.dompetin.bridge.OcrReadings
import app.dompetin.database.DompetinDatabase
import app.dompetin.database.LedgerRepository
import app.dompetin.database.ReceiptRepository
import app.dompetin.ui.AccountKindUi
import app.dompetin.ui.AppUi
import app.dompetin.ui.ReceiptDraft
import app.dompetin.ui.ReceiptKind
import app.dompetin.ui.ReceiptReviewUi
import app.dompetin.ui.ReceiptState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.MessageDigest
import java.time.ZoneOffset

/** Receipt queue end to end with a fake camera roll and fake OCR (synthetic receipt text only). Clock: 2024-01-20 10:00 UTC. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReceiptFlowTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "receipt-flow.db"
    private lateinit var db: DompetinDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var c: AppController
    private var now = 19_742L * 86_400_000L + 10 * 3_600_000L
    private var tick = now
    private val files = FakeFiles()
    private val ocr = FakeOcr()

    private val goodReceipt = listOf("KOPI NUSANTARA", "Mall Contoh Lt. 2", "Jakarta Utara", "Telp: 021-5551234", "Kasir: Dewi", "No: 00123", "20/01/2024 09:12", "Roti 15.000", "Susu 10.000", "TOTAL 25.000", "TUNAI 50.000", "KEMBALI 25.000")

    @Before
    fun setUp() {
        context.deleteDatabase(name)
        db = Room.databaseBuilder<DompetinDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()
        val engine = NativeDompetinEngine()
        val repo = LedgerRepository(db, engine, clock = { tick++ }, zone = { ZoneOffset.UTC })
        val receipts = ReceiptRepository(db, repo, clock = { tick++ }, zone = { ZoneOffset.UTC })
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        c = AppController(repo, engine, scope, clock = { now }, zone = { ZoneOffset.UTC }, receipts = receipts, receiptFiles = files, ocr = ocr)
        runBlocking { c.start().join() }
        assertNull(act { c.addAccount("Cash", AccountKindUi.Cash, "1000000", true, it) })
    }

    @After
    fun tearDown() { scope.cancel(); db.close(); context.deleteDatabase(name) }

    private val ui: AppUi get() = c.state.value!!

    private fun act(block: ((String?) -> Unit) -> Unit): String? = runBlocking {
        val d = CompletableDeferred<String?>()
        block { d.complete(it) }
        withTimeout(20_000) { d.await() }
    }

    private fun review(id: String): ReceiptReviewUi? = runBlocking {
        val d = CompletableDeferred<ReceiptReviewUi?>()
        c.openReceipt(id) { d.complete(it) }
        withTimeout(20_000) { d.await() }
    }

    private fun waitFor(what: String, cond: () -> Boolean) = runBlocking {
        withTimeout(20_000) { while (!cond()) delay(20) }
        assertTrue(what, cond())
    }

    private fun import(text: List<String>, bytes: ByteArray = text.joinToString().toByteArray()): String {
        ocr.next = text
        val before = ui.receipts!!.map { it.id }.toSet()
        assertNull(act { c.importReceipt({ bytes }, it) })
        val id = ui.receipts!!.map { it.id }.single { it !in before }
        waitFor("receipt read") { ui.receipts!!.first { it.id == id }.state.let { s -> s == ReceiptState.Review || s == ReceiptState.Failed } }
        return id
    }

    @Test
    fun aReadReceiptWaitsInTheInboxAndNeverMovesTheBalance() {
        val id = import(goodReceipt)
        val card = ui.receipts!!.single()
        assertEquals("Kopi Nusantara", card.title)
        assertEquals("Rp 25.000", card.amount)
        assertEquals("Rp 1.000.000", ui.home.safeToSpend)
        assertTrue(card.quickAccept)
        val r = review(id)!!
        assertEquals("25000", r.amount.text)
        assertEquals("20/01/2024", r.date)
        assertNull("the printed date is the same day", r.printedDate)
        assertFalse(r.amount.check)
        assertNull(r.duplicate)
    }

    /** The shop's name is torn off: the amount is right, but the receipt has to be opened first. */
    @Test
    fun aDoubtfulShopNameHasNoQuickAccept() {
        val id = import(listOf("JL Imam Bonjol No. 224", "Makassar", "Kasir RINA") + goodReceipt.drop(6))
        val card = ui.receipts!!.single()
        assertEquals("Rp 25.000", card.amount)
        assertFalse(card.quickAccept)
        assertTrue(review(id)!!.merchant.check)
        assertEquals("Rp 1.000.000", ui.home.safeToSpend)
    }

    /** 0.4.7 and 0.4.8 doubted this name, so a clear receipt had no quick accept button. */
    @Test
    fun aClearShopNameHasQuickAccept() {
        import(listOf("TOKO MAJU JAYA", "Jl. Kenanga No. 5 Bandung") + goodReceipt.drop(6))
        val card = ui.receipts!!.single()
        assertEquals("Toko Maju Jaya", card.title)
        assertTrue(card.quickAccept)
    }

    @Test
    fun acceptPostsOnceUndoReturnsItAndAcceptAgainWorks() {
        val id = import(goodReceipt)
        val r = review(id)!!
        val draft = ReceiptDraft(r.merchant.text, r.amount.text, r.date, "cat-groceries", r.accountId)
        assertNull(act { c.acceptReceipt(id, draft, it) })
        assertEquals("Rp 975.000", ui.home.safeToSpend)
        assertTrue(ui.receipts!!.isEmpty())
        // A repeated tap (double submit) is a no-op.
        act { c.acceptReceipt(id, draft, it) }
        assertEquals("Rp 975.000", ui.home.safeToSpend)
        c.undoAcceptReceipt(id)
        waitFor("back in inbox") { ui.receipts!!.size == 1 }
        assertEquals("Rp 1.000.000", ui.home.safeToSpend)
        assertNull(act { c.quickAcceptReceipt(id, it) })
        assertEquals("Rp 975.000", ui.home.safeToSpend)
    }

    @Test
    fun badInputIsRejectedWithASentence() {
        val id = import(goodReceipt)
        val r = review(id)!!
        assertEquals("Enter an amount, like 25.000.", act { c.acceptReceipt(id, ReceiptDraft("x", "", "", null, r.accountId), it) })
        assertEquals("Enter the date as day/month/year, like 21/12/2026.", act { c.acceptReceipt(id, ReceiptDraft("x", "25000", "31/02/2024", null, r.accountId), it) })
        assertEquals("That date is in the future.", act { c.acceptReceipt(id, ReceiptDraft("x", "25000", "21/01/2024", null, r.accountId), it) })
        assertEquals("Rp 1.000.000", ui.home.safeToSpend)
        assertEquals(1, ui.receipts!!.size)
    }

    @Test
    fun theSamePhotoTwiceIsFlagged() {
        import(goodReceipt, bytes = byteArrayOf(1, 2, 3))
        val second = import(goodReceipt, bytes = byteArrayOf(1, 2, 3))
        assertNotNull(review(second)!!.duplicate)
        assertFalse(ui.receipts!!.first { it.id == second }.quickAccept)
    }

    @Test
    fun unreadablePhotoFailsThenRetryAndDiscardWork() {
        ocr.fail = true
        val id = import(emptyList())
        val card = ui.receipts!!.single()
        assertEquals(ReceiptState.Failed, card.state)
        assertNotNull(review(id)!!.failure)
        ocr.fail = false
        ocr.next = goodReceipt
        c.retryReceipt(id)
        waitFor("read on retry") { ui.receipts!!.single().state == ReceiptState.Review }
        assertNull(act { c.discardReceipt(id, it) })
        assertTrue(ui.receipts!!.isEmpty())
        assertTrue(files.deleted.isNotEmpty())
        assertEquals("Rp 1.000.000", ui.home.safeToSpend)
    }

    @Test
    fun anUnsureReceiptIsNotOfferedForOneTapAccept() {
        val id = import(listOf("WARUNG", "20/01/2024", "Nasi 20.000", "Teh 5.000", "Sate 31.000")) // no total anywhere
        val card = ui.receipts!!.single()
        assertFalse(card.quickAccept)
        val r = review(id)!!
        assertTrue(r.amount.check)
        assertTrue(r.warnings.isNotEmpty())
        assertEquals("Open the receipt to check it first.", act { c.quickAcceptReceipt(id, it) })
    }

    private fun dated(printed: String) = goodReceipt.map { if (it.startsWith("20/01/2024")) printed else it }

    /** The user's Walmart case: a receipt printed months ago is dated by the phone; its own date is only offered. */
    @Test
    fun theDateComesFromThePhoneAndThePrintedOneIsOffered() {
        val id = import(dated("28/07/2023 09:12"))
        val card = ui.receipts!!.single()
        assertEquals("Today", card.meta.substringBefore(" ·"))
        assertTrue("an old printed date doesn't need checking", card.quickAccept)
        val r = review(id)!!
        assertEquals("20/01/2024", r.date); assertEquals("28/07/2023", r.printedDate)
        assertTrue(r.warnings.isEmpty())
        assertNull(act { c.quickAcceptReceipt(id, it) })
        assertEquals("Today, 10:00", ui.home.activity.single().whenText)
        assertEquals("1", ui.stats.entries)

        val other = import(dated("28/07/2023 09:12").map { it.replace("25.000", "24.000") }, byteArrayOf(9))
        val r2 = review(other)!!
        assertNull(act { c.acceptReceipt(other, ReceiptDraft("Lama", "24000", r2.printedDate!!, null, r2.accountId), it) })
        assertEquals("Jul 28, 2023", ui.home.activity.first { it.title == "Lama" }.whenText)
    }

    @Test
    fun missingUnclearOrFuturePrintedDatesAreNeitherOfferedNorABother() {
        val unclear = listOf("ACME STORE", "05/06/2023", "TOTAL 25.000") // nothing says day first or month first
        for ((i, text) in listOf(dated("Kasir 2"), unclear, dated("21/01/2024 09:12")).withIndex()) {
            val line = "case $i"
            val id = import(text, byteArrayOf(i.toByte()))
            val r = review(id)!!
            assertEquals(line, "20/01/2024", r.date); assertNull(line, r.printedDate); assertTrue(line, r.warnings.isEmpty())
            assertNull(act { c.discardReceipt(id, it) })
        }
    }

    /** Scanned in the evening, accepted days later: the day it was scanned counts. */
    @Test
    fun acceptingLaterKeepsTheDayItWasScanned() {
        val id = import(goodReceipt)
        now += 3 * 86_400_000L; tick = now
        assertEquals("20/01/2024", review(id)!!.date)
        assertNull(act { c.quickAcceptReceipt(id, it) })
        assertEquals("Jan 20", ui.home.activity.single().whenText)
    }

    /** The same purchase photographed again days later: its first entry carries the printed day. */
    @Test
    fun aSecondPhotoDaysLaterIsStillFlaggedByItsPrintedDate() {
        val first = import(goodReceipt, byteArrayOf(1))
        assertNull(act { c.quickAcceptReceipt(first, it) })
        now += 5 * 86_400_000L; tick = now
        val second = import(goodReceipt, byteArrayOf(2))
        assertNotNull(review(second)!!.duplicate)
        assertFalse(ui.receipts!!.single().quickAccept)
    }

    // ---- Money movements (transfer and money-received proofs) ------------------------------------------------

    private val transfer = listOf("m-Banking BCA", "Transfer Berhasil", "Rp 150.000", "Penerima  GoPay", "Biaya Admin Rp 2.500", "20/01/2024 09:00")
    private val received = listOf("Dana Masuk", "Rp 100.000", "Pengirim  Andi", "20/01/2024 09:00")

    /** Cash 1,000,000 (default) is already there. */
    private fun banks() {
        assertNull(act { c.addAccount("BCA", AccountKindUi.Bank, "500000", true, it) })
        assertNull(act { c.addAccount("GoPay", AccountKindUi.EWallet, "0", true, it) })
    }

    private fun account(name: String) = ui.settings!!.accounts.single { it.name == name }
    private val balances get() = listOf("Cash", "BCA", "GoPay").map { account(it).balance }

    private fun draft(r: ReceiptReviewUi, kind: ReceiptKind?, amount: String = r.amount.text, account: String? = r.movement?.accountId ?: r.accountId, other: String? = null, person: String = "", fee: String = "") =
        ReceiptDraft(r.merchant.text, amount, r.date, null, account, kind, other, person, fee)

    private fun accept(id: String, d: ReceiptDraft) = act { c.acceptReceipt(id, d, it) }

    @Test
    fun aShopReceiptIsNoMovement() {
        assertNull(review(import(goodReceipt))!!.movement)
    }

    @Test
    fun aTransferProofSuggestsTheAccountsAndFeeAndIsNeverSavedInOneTap() {
        banks()
        val id = import(transfer)
        assertFalse(ui.receipts!!.single().quickAccept)
        assertEquals("Open the receipt to check it first.", act { c.quickAcceptReceipt(id, it) })
        val r = review(id)!!
        val m = r.movement!!
        assertFalse(m.moneyIn)
        assertEquals("2500", m.fee)
        assertEquals(account("BCA").id, m.accountId)
        assertEquals(account("GoPay").id, m.otherAccountId)
        assertEquals("150000", r.amount.text)
        assertEquals("Choose what this was.", accept(id, draft(r, kind = null)))
        assertEquals(listOf("Rp 1.000.000", "Rp 500.000", "Rp 0"), balances)
    }

    @Test
    fun aTransferToMyOwnAccountMovesTheMoneyAndOnlyTheFeeIsSpentAndUndoRemovesBoth() {
        banks()
        val id = import(transfer)
        val r = review(id)!!
        val d = draft(r, ReceiptKind.OwnOut, other = r.movement!!.otherAccountId, fee = r.movement!!.fee)
        assertNull(accept(id, d))
        assertEquals(listOf("Rp 1.000.000", "Rp 347.500", "Rp 150.000"), balances)
        assertEquals("Rp 1.497.500", ui.home.safeToSpend)
        accept(id, d) // a double tap changes nothing
        assertEquals(listOf("Rp 1.000.000", "Rp 347.500", "Rp 150.000"), balances)
        c.undoAcceptReceipt(id)
        waitFor("back in inbox") { ui.receipts!!.size == 1 }
        assertEquals(listOf("Rp 1.000.000", "Rp 500.000", "Rp 0"), balances)
    }

    @Test
    fun anOwnTransferNeedsTwoDifferentAccounts() {
        banks()
        val id = import(transfer)
        val r = review(id)!!
        assertEquals("Choose the other account.", accept(id, draft(r, ReceiptKind.OwnOut, fee = "2500")))
        assertEquals("Choose two different accounts.", accept(id, draft(r, ReceiptKind.OwnOut, other = r.movement!!.accountId, fee = "2500")))
        assertEquals("nothing half-saved, not even the fee", listOf("Rp 1.000.000", "Rp 500.000", "Rp 0"), balances)
    }

    @Test
    fun moneyReceivedCanBeIncomeAndNamesTheSender() {
        banks()
        val id = import(received)
        val r = review(id)!!
        assertTrue(r.movement!!.moneyIn)
        assertEquals("Andi", r.merchant.text)
        assertNull(accept(id, draft(r, ReceiptKind.Income)))
        assertEquals("Rp 1.600.000", ui.home.safeToSpend)
    }

    @Test
    fun moneyReceivedFromMyOwnAccountMovesItIn() {
        banks()
        val id = import(received)
        val r = review(id)!!
        assertNull(accept(id, draft(r, ReceiptKind.OwnIn, account = account("GoPay").id, other = account("BCA").id)))
        assertEquals(listOf("Rp 1.000.000", "Rp 400.000", "Rp 100.000"), balances)
    }

    @Test
    fun lendingAndBeingPaidBackFromReceiptsKeepsTheLoanRight() {
        banks()
        val out = import(transfer)
        val r = review(out)!!
        assertEquals("Enter the person's name.", accept(out, draft(r, ReceiptKind.Lent, account = account("BCA").id)))
        assertNull(accept(out, draft(r, ReceiptKind.Lent, account = account("BCA").id, person = "Andi")))
        assertEquals("Rp 350.000", account("BCA").balance)
        assertEquals("Rp 150.000", ui.owed.total)

        val back = import(received)
        val r2 = review(back)!!
        assertEquals(listOf("Andi"), r2.owedToMe)
        assertEquals("Choose who this is.", accept(back, draft(r2, ReceiptKind.PaidBack)))
        assertEquals("That's more than what's outstanding.", accept(back, draft(r2, ReceiptKind.PaidBack, amount = "200000", person = "Andi")))
        assertNull(accept(back, draft(r2, ReceiptKind.PaidBack, person = "Andi")))
        assertEquals("Rp 50.000", ui.owed.total)
    }

    @Test
    fun borrowingAndPayingBackFromReceipts() {
        banks()
        val incoming = import(received)
        assertNull(accept(incoming, draft(review(incoming)!!, ReceiptKind.Borrowed, person = "Andi")))
        assertEquals("Rp 100.000", ui.owed.iOweTotal)
        val out = import(transfer)
        val r = review(out)!!
        assertEquals(listOf("Andi"), r.iOwe)
        val before = balances
        assertEquals("That's more than what's outstanding.", accept(out, draft(r, ReceiptKind.PayBack, person = "Andi", fee = "2500")))
        assertEquals("the fee isn't saved on its own", before, balances)
        assertNull(accept(out, draft(r, ReceiptKind.PayBack, amount = "100000", person = "Andi", fee = "2500")))
        assertEquals("Rp 0", ui.owed.iOweTotal)
    }

    @Test
    fun aCashWithdrawalSuggestsBankToCashAndADepositTheOtherWay() {
        banks()
        val w = review(import(listOf("ATM BCA", "TARIK TUNAI", "Rp 200.000", "20/01/2024 09:00")))!!.movement!!
        assertEquals(account("BCA").id to account("Cash").id, w.accountId to w.otherAccountId)
        val d = review(import(listOf("ATM BCA", "SETOR TUNAI", "Rp 200.000", "20/01/2024 09:00")))!!.movement!!
        assertEquals(account("Cash").id to account("BCA").id, d.accountId to d.otherAccountId)
    }

    private class FakeFiles : ReceiptFiles {
        val stored = mutableMapOf<String, ByteArray>()
        val deleted = mutableListOf<String>()
        override suspend fun store(id: String, bytes: ByteArray): StoredImage {
            val name = "$id.jpg"
            stored[name] = bytes
            val fp = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            return StoredImage(name, fp)
        }
        override fun path(fileName: String): String? = if (stored.containsKey(fileName)) "/fake/$fileName" else null
        override fun read(fileName: String) = stored[fileName]
        override fun size(fileName: String) = stored[fileName]?.size?.toLong()
        override fun put(fileName: String, bytes: ByteArray) { stored[fileName] = bytes }
        override fun delete(fileName: String) { stored.remove(fileName); deleted += fileName }
        override fun keepOnly(names: Set<String>) { stored.keys.retainAll(names) }
    }

    private class FakeOcr : ReceiptOcr {
        @Volatile var next: List<String> = emptyList()
        @Volatile var fail = false
        override suspend fun read(path: String): OcrReadings {
            if (fail) throw OcrFailed("no-text")
            return OcrReadings(next.mapIndexed { i, t -> OcrLine(t, 10, 20 + i * 30, 400, 40 + i * 30) })
        }
    }
}
