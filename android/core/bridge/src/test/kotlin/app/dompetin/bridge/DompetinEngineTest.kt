package app.dompetin.bridge

import app.dompetin.bridge.nativeengine.EngineException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Exercises the real Rust library (host build) through UniFFI/JNA: no mocks. */
class DompetinEngineTest {
    private val engine = NativeDompetinEngine()

    @Test
    fun reportsEngineVersion() = runTest {
        assertTrue(engine.version().isNotBlank())
    }

    @Test
    fun addsAndSubtractsExactly() = runTest {
        assertEquals(Money.idr(1_000_000), engine.add(Money.idr(850_000), Money.idr(150_000)))
        assertEquals(Money.idr(-1), engine.subtract(Money.idr(0), Money.idr(1)))
    }

    @Test
    fun overflowSurfacesAsTypedError() = runTest {
        try {
            engine.add(Money.idr(Long.MAX_VALUE), Money.idr(1))
            fail("expected overflow")
        } catch (e: EngineException) {
            assertTrue(e is EngineException.Overflow)
        }
    }

    @Test
    fun scaleThatWouldTruncateIsRejectedBeforeCrossingTheBoundary() {
        // 256.toUByte() == 0: without this guard an out-of-range scale would silently become IDR's.
        for (bad in listOf(-1, 10, 256, 512)) {
            try {
                Money(1, "IDR", bad)
                fail("expected rejection of scale $bad")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun currencyMismatchSurfacesAsTypedError() = runTest {
        try {
            engine.add(Money.idr(1), Money(1, "USD", 2))
            fail("expected mismatch")
        } catch (e: EngineException) {
            assertTrue(e is EngineException.CurrencyMismatch)
        }
    }
}

/** Ledger calls through the real Rust engine (host build via JNA): no mocks. */
class LedgerBridgeTest {
    private val engine = NativeDompetinEngine()
    private val idr0 = Money.idr(0)

    private fun acct(id: String, opening: Long, eligible: Boolean = true, archived: Boolean = false) =
        LedgerAccount(id, AccountKind.EWallet, Money.idr(opening), eligible, archived)

    private fun tx(id: String, kind: TxKind, amount: Long, from: String, to: String? = null, status: TxStatus = TxStatus.Posted) =
        LedgerTransaction(id, "key-$id", kind, Money.idr(amount), from, to, status)

    @Test
    fun balancesIgnoreDraftsAndVoidedAndFollowTransfers() = kotlinx.coroutines.test.runTest {
        val accounts = listOf(acct("cash", 1_000), acct("wallet", 0), acct("savings", 500, eligible = false))
        val txs = listOf(
            tx("1", TxKind.Expense, 100, "cash"),
            tx("2", TxKind.Transfer, 300, "cash", "wallet"),
            tx("3", TxKind.Expense, 999, "cash", status = TxStatus.Pending),
            tx("4", TxKind.Expense, 999, "cash", status = TxStatus.Voided),
            tx("5", TxKind.Refund, 40, "cash"),
        )
        val b = engine.balances(accounts, txs).associate { it.accountId to it.balance.minor }
        assertEquals(mapOf("cash" to 640L, "wallet" to 300L, "savings" to 500L), b)
        assertEquals(Money.idr(940), engine.eligibleTotal(accounts, txs, idr0))
        assertEquals(Money.idr(60), engine.netSpending(txs, idr0))
    }

    @Test
    fun postPlanIsIdempotentAndRejectsKeyReuse() = kotlinx.coroutines.test.runTest {
        val accounts = listOf(acct("cash", 0))
        val t = tx("1", TxKind.Expense, 5, "cash")
        assertEquals(PostPlan.Insert, engine.planPost(accounts, null, t))
        assertEquals(PostPlan.AlreadyPosted, engine.planPost(accounts, t, t))
        try {
            engine.planPost(accounts, t, t.copy(amount = Money.idr(6)))
            fail("expected IdempotencyConflict")
        } catch (e: EngineException) {
            assertTrue(e is EngineException.IdempotencyConflict)
        }
    }

    @Test
    fun validationErrorsAreTyped() = kotlinx.coroutines.test.runTest {
        val accounts = listOf(acct("cash", 0), acct("old", 0, archived = true))
        suspend fun reason(t: LedgerTransaction): EngineException? =
            try { engine.validate(accounts, t); null } catch (e: EngineException) { e }
        assertTrue(reason(tx("a", TxKind.Expense, 0, "cash")) is EngineException.InvalidAmount)
        assertTrue(reason(tx("b", TxKind.Expense, 5, "ghost")) is EngineException.UnknownAccount)
        assertTrue(reason(tx("c", TxKind.Transfer, 5, "cash", "cash")) is EngineException.TransferSameAccount)
        assertTrue(reason(tx("d", TxKind.Expense, 5, "old")) is EngineException.ArchivedAccount)
        assertTrue(reason(tx("e", TxKind.Expense, 5, "cash")) == null)
    }

    @Test
    fun parsesSyntheticReceipt() = runTest {
        fun line(t: String, left: Int, top: Int) = OcrLine(t, left, top, left + 300, top + 30)
        val original = listOf(
            line("TOKO CONTOH", 0, 0),
            line("12/08/2026 10:15", 0, 40),
            line("TOTAL", 0, 80),
            line("25.000", 400, 82),
        )
        val r = engine.parseReceipt(OcrReadings(original))
        assertEquals(6, r.parserVersion)
        assertEquals("Toko Contoh", r.merchant?.value)
        assertEquals(Money.idr(25_000), r.total?.value)
        assertEquals(null, r.date)
        assertTrue(r.warnings.any { it is ReceiptWarning.AmbiguousDate })
    }

    /** Sure when read once; both copies must reach the engine, because it has to ask when they differ. */
    @Test
    fun bothReadingsReachTheEngine() = runTest {
        fun page(price: String) = listOf("Kedai Mie" to null, "21 Des 2026" to null, "Mie Ayam" to price, "Total" to price, "QRIS" to price)
            .flatMapIndexed { i, (label, amount) ->
                listOfNotNull(label to 0, amount?.let { it to 400 }).map { (t, left) -> OcrLine(t, left, i * 40, left + 300, i * 40 + 30) }
            }
        suspend fun total(r: OcrReadings) = engine.parseReceipt(r).total!!
        assertEquals(Confidence.High, total(OcrReadings(page("25.000"))).confidence)
        assertEquals(Confidence.High, total(OcrReadings(page("25.000"), page("25.000"))).confidence)
        assertEquals(Confidence.Low, total(OcrReadings(page("25.000"), page("26.000"))).confidence)
        assertEquals(Money.idr(26_000), total(OcrReadings(emptyList(), page("26.000"))).value)
    }
}
