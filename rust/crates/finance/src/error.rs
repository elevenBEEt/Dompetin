/// Errors returned by the finance engine. Never panics on invalid input.
#[derive(Debug, Clone, PartialEq, Eq, thiserror::Error)]
pub enum FinanceError {
    /// Currency code was not three ASCII uppercase letters.
    #[error("invalid currency code")]
    InvalidCurrency,
    /// Two amounts with different currencies (or scales) were combined.
    #[error("currency mismatch")]
    CurrencyMismatch,
    /// The result does not fit in the supported range.
    #[error("amount overflow")]
    Overflow,
    /// Division by zero in a ratio.
    #[error("division by zero")]
    DivisionByZero,
    /// Amount must be > 0 (or non-zero for a balance adjustment).
    #[error("invalid amount")]
    InvalidAmount,
    /// An id or idempotency key was empty.
    #[error("empty identifier")]
    EmptyIdentifier,
    /// A transaction refers to an account that does not exist.
    #[error("unknown account")]
    UnknownAccount,
    /// Two accounts share an id.
    #[error("duplicate account")]
    DuplicateAccount,
    /// New postings may not touch an archived account.
    #[error("account is archived")]
    ArchivedAccount,
    /// A transfer has no destination account.
    #[error("transfer needs a destination")]
    TransferNeedsDestination,
    /// Transfer source and destination are the same account.
    #[error("transfer source and destination must differ")]
    TransferSameAccount,
    /// A non-transfer transaction carries a destination account.
    #[error("destination only allowed on transfers")]
    UnexpectedDestination,
    /// Two different transactions share an id.
    #[error("duplicate transaction id")]
    DuplicateTransaction,
    /// The idempotency key was already used by a transaction with different content.
    #[error("idempotency key reused with different content")]
    IdempotencyConflict,
    /// No transaction with that id.
    #[error("unknown transaction")]
    UnknownTransaction,
    /// IOU transactions need a non-empty counterparty; other kinds must not have one.
    #[error("invalid counterparty")]
    InvalidCounterparty,
    /// A date, period or day-of-month was out of range.
    #[error("invalid date")]
    InvalidDate,
    /// Text could not be understood as an amount.
    #[error("invalid amount text")]
    InvalidAmountText,
    /// An IOU repayment is larger than what is still outstanding with that person (PRD §7.3).
    #[error("repayment exceeds the outstanding amount")]
    RepaymentExceedsOutstanding,
    /// Removing or shrinking this loan would leave more paid back or forgiven than was ever lent.
    #[error("the loan was already partly paid back or forgiven")]
    LoanAlreadySettled,
}
