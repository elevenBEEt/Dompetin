package app.dompetin.bridge

import app.dompetin.bridge.nativeengine.EngineException
import app.dompetin.bridge.nativeengine.MoneyRecord
import app.dompetin.bridge.nativeengine.addMoney
import app.dompetin.bridge.nativeengine.engineVersion
import app.dompetin.bridge.nativeengine.subtractMoney
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Amount in minor units with explicit currency. IDR has scale 0. Never a floating-point value. */
data class Money(val minor: Long, val currencyCode: String, val scale: Int) {
    init {
        // The native record carries scale as an unsigned byte; reject values that would silently truncate.
        require(scale in 0..MAX_SCALE) { "scale must be in 0..$MAX_SCALE" }
    }

    companion object {
        const val MAX_SCALE = 9
        fun idr(minor: Long) = Money(minor, "IDR", 0)
    }
}

/**
 * The only entry point from Kotlin into the Rust engine. All calls are suspend functions that
 * hop off the main thread; callers never touch generated native bindings directly.
 *
 * Failures surface as [EngineException] (typed: InvalidCurrency, CurrencyMismatch, Overflow).
 */
interface DompetinEngine {
    suspend fun version(): String

    @Throws(EngineException::class)
    suspend fun add(a: Money, b: Money): Money

    @Throws(EngineException::class)
    suspend fun subtract(a: Money, b: Money): Money
}

class NativeDompetinEngine(
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : DompetinEngine {
    override suspend fun version(): String = withContext(dispatcher) { engineVersion() }

    override suspend fun add(a: Money, b: Money): Money =
        withContext(dispatcher) { addMoney(a.toRecord(), b.toRecord()).toMoney() }

    override suspend fun subtract(a: Money, b: Money): Money =
        withContext(dispatcher) { subtractMoney(a.toRecord(), b.toRecord()).toMoney() }
}

private fun Money.toRecord() = MoneyRecord(minor, currencyCode, scale.toUByte())
private fun MoneyRecord.toMoney() = Money(minor, currencyCode, scale.toInt())
