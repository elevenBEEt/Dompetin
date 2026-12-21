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
