package app.dompetin.bridge

/** One OCR line with its box in image pixels (input to the Rust receipt parser). */
data class OcrLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

/** The text of one photo as it is, and of its cleaned copy (same size, so the same line has the same place). */
data class OcrReadings(val original: List<OcrLine>, val cleaned: List<OcrLine> = emptyList())

/** How sure the parser is about a field. Low and Medium fields are shown as "check this". */
enum class Confidence { Low, Medium, High }

data class Extracted<T>(val value: T, val row: Int, val confidence: Confidence)

sealed interface ReceiptWarning {
    data object NoTotal : ReceiptWarning
    data object NoTotalLabel : ReceiptWarning
    data object TotalsDisagree : ReceiptWarning
    data object CashChangeMismatch : ReceiptWarning
    data class AmbiguousDate(val text: String) : ReceiptWarning
    data object NoDate : ReceiptWarning
    data object NoMerchant : ReceiptWarning
}

/** Result of parsing one receipt. [date] is an epoch day. Never posted by itself: the user reviews it. */
/** A receipt that shows money moving. It only suggests the direction; what it was is the user's choice. */
data class MoneyMovement(val moneyIn: Boolean, val fee: Money?, val withdrawal: Boolean, val deposit: Boolean)

data class ReceiptExtraction(
    val parserVersion: Int,
    val rows: List<String>,
    val merchant: Extracted<String>?,
    val total: Extracted<Money>?,
    val date: Extracted<Long>?,
    val subtotal: Money?,
    val tax: Money?,
    val cash: Money?,
    val change: Money?,
    val categoryHint: String?,
    val warnings: List<ReceiptWarning>,
)
