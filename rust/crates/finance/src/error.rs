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
}
