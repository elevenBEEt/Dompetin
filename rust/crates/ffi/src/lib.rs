//! UniFFI boundary. Converts between FFI records and `finance` types; contains no business logic.

use finance::{Currency, FinanceError, Money};

uniffi::setup_scaffolding!();

/// Amount in minor units with explicit currency (mirrors `finance::Money`).
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct MoneyRecord {
    pub minor: i64,
    pub currency_code: String,
    pub scale: u8,
}

#[derive(Debug, Clone, PartialEq, Eq, thiserror::Error, uniffi::Error)]
pub enum EngineError {
    #[error("invalid currency code")]
    InvalidCurrency,
    #[error("currency mismatch")]
    CurrencyMismatch,
    #[error("amount overflow")]
    Overflow,
}

impl From<FinanceError> for EngineError {
    fn from(e: FinanceError) -> Self {
        match e {
            FinanceError::InvalidCurrency => EngineError::InvalidCurrency,
            FinanceError::CurrencyMismatch => EngineError::CurrencyMismatch,
            FinanceError::Overflow => EngineError::Overflow,
        }
    }
}

fn to_money(r: &MoneyRecord) -> Result<Money, EngineError> {
    Ok(Money::new(
        r.minor,
        Currency::new(&r.currency_code, r.scale)?,
    ))
}

fn to_record(m: Money) -> MoneyRecord {
    MoneyRecord {
        minor: m.minor(),
        currency_code: m.currency().code().to_owned(),
        scale: m.currency().scale(),
    }
}

/// Engine version string, for diagnostics and the build-integrity check.
#[uniffi::export]
pub fn engine_version() -> String {
    finance::ENGINE_VERSION.to_owned()
}

/// Checked addition of two amounts of the same currency.
#[uniffi::export]
pub fn add_money(a: MoneyRecord, b: MoneyRecord) -> Result<MoneyRecord, EngineError> {
    Ok(to_record(to_money(&a)?.checked_add(to_money(&b)?)?))
}

/// Checked subtraction (`a - b`); a negative result is returned, never clamped.
#[uniffi::export]
pub fn subtract_money(a: MoneyRecord, b: MoneyRecord) -> Result<MoneyRecord, EngineError> {
    Ok(to_record(to_money(&a)?.checked_sub(to_money(&b)?)?))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn idr(n: i64) -> MoneyRecord {
        MoneyRecord {
            minor: n,
            currency_code: "IDR".into(),
            scale: 0,
        }
    }

    #[test]
    fn round_trips_through_records() {
        assert_eq!(add_money(idr(2), idr(3)), Ok(idr(5)));
        assert_eq!(subtract_money(idr(2), idr(3)), Ok(idr(-1)));
    }

    #[test]
    fn maps_errors() {
        assert_eq!(add_money(idr(i64::MAX), idr(1)), Err(EngineError::Overflow));
        let usd = MoneyRecord {
            minor: 1,
            currency_code: "USD".into(),
            scale: 2,
        };
        assert_eq!(add_money(idr(1), usd), Err(EngineError::CurrencyMismatch));
        let bad = MoneyRecord {
            minor: 1,
            currency_code: "xx".into(),
            scale: 0,
        };
        assert_eq!(add_money(bad, idr(1)), Err(EngineError::InvalidCurrency));
    }

    #[test]
    fn exposes_version() {
        assert!(!engine_version().is_empty());
    }
}
