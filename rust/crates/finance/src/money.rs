use crate::FinanceError;

/// ISO-4217-style currency: three uppercase ASCII letters and the number of
/// decimal places used by its minor unit (IDR = 0, USD = 2).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct Currency {
    code: [u8; 3],
    scale: u8,
}

impl Currency {
    /// Indonesian rupiah: no minor unit.
    pub const IDR: Currency = Currency {
        code: *b"IDR",
        scale: 0,
    };

    pub fn new(code: &str, scale: u8) -> Result<Self, FinanceError> {
        let bytes: [u8; 3] = code
            .as_bytes()
            .try_into()
            .map_err(|_| FinanceError::InvalidCurrency)?;
        if !bytes.iter().all(u8::is_ascii_uppercase) || scale > 9 {
            return Err(FinanceError::InvalidCurrency);
        }
        Ok(Currency { code: bytes, scale })
    }

    pub fn code(&self) -> &str {
        // Invariant: only ASCII uppercase bytes are ever stored.
        core::str::from_utf8(&self.code).unwrap_or("???")
    }

    pub fn scale(&self) -> u8 {
        self.scale
    }
}

/// A signed amount in minor units of a specific currency.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct Money {
    minor: i64,
    currency: Currency,
}

impl Money {
    pub fn new(minor: i64, currency: Currency) -> Self {
        Money { minor, currency }
    }

    pub fn minor(&self) -> i64 {
        self.minor
    }

    pub fn currency(&self) -> Currency {
        self.currency
    }

    pub fn checked_add(self, other: Money) -> Result<Money, FinanceError> {
        self.same_currency(other)?;
        let minor = self
            .minor
            .checked_add(other.minor)
            .ok_or(FinanceError::Overflow)?;
        Ok(Money { minor, ..self })
    }

    pub fn checked_sub(self, other: Money) -> Result<Money, FinanceError> {
        self.same_currency(other)?;
        let minor = self
            .minor
            .checked_sub(other.minor)
            .ok_or(FinanceError::Overflow)?;
        Ok(Money { minor, ..self })
    }

    pub fn checked_neg(self) -> Result<Money, FinanceError> {
        let minor = self.minor.checked_neg().ok_or(FinanceError::Overflow)?;
        Ok(Money { minor, ..self })
    }

    fn same_currency(&self, other: Money) -> Result<(), FinanceError> {
        if self.currency == other.currency {
            Ok(())
        } else {
            Err(FinanceError::CurrencyMismatch)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    fn idr(n: i64) -> Money {
        Money::new(n, Currency::IDR)
    }

    #[test]
    fn adds_and_subtracts_exactly() {
        assert_eq!(idr(850_000).checked_add(idr(150_000)), Ok(idr(1_000_000)));
        assert_eq!(idr(0).checked_sub(idr(1)), Ok(idr(-1))); // negatives stay visible
    }

    #[test]
    fn zero_is_zero() {
        assert_eq!(idr(0).checked_add(idr(0)), Ok(idr(0)));
        assert_eq!(idr(0).checked_neg(), Ok(idr(0)));
    }

    #[test]
    fn overflow_is_an_error_not_a_wrap() {
        assert_eq!(
            idr(i64::MAX).checked_add(idr(1)),
            Err(FinanceError::Overflow)
        );
        assert_eq!(
            idr(i64::MIN).checked_sub(idr(1)),
            Err(FinanceError::Overflow)
        );
        assert_eq!(idr(i64::MIN).checked_neg(), Err(FinanceError::Overflow));
    }

    #[test]
    fn currencies_never_mix() {
        let usd = Currency::new("USD", 2).unwrap_or(Currency::IDR);
        assert_ne!(usd, Currency::IDR);
        assert_eq!(
            idr(1).checked_add(Money::new(1, usd)),
            Err(FinanceError::CurrencyMismatch)
        );
        // Same code, different scale is a different currency definition.
        let odd = Currency::new("IDR", 2).unwrap_or(Currency::IDR);
        assert_eq!(
            idr(1).checked_add(Money::new(1, odd)),
            Err(FinanceError::CurrencyMismatch)
        );
    }

    #[test]
    fn rejects_invalid_currency_codes() {
        for bad in ["", "ID", "IDRR", "idr", "I1R", "ÍDR"] {
            assert_eq!(
                Currency::new(bad, 0),
                Err(FinanceError::InvalidCurrency),
                "{bad}"
            );
        }
        assert_eq!(Currency::new("IDR", 10), Err(FinanceError::InvalidCurrency));
        assert_eq!(Currency::IDR.code(), "IDR");
    }

    proptest! {
        #[test]
        fn add_is_commutative(a in any::<i64>(), b in any::<i64>()) {
            prop_assert_eq!(idr(a).checked_add(idr(b)), idr(b).checked_add(idr(a)));
        }

        #[test]
        fn add_then_sub_round_trips(a in any::<i64>(), b in any::<i64>()) {
            if let Ok(sum) = idr(a).checked_add(idr(b)) {
                prop_assert_eq!(sum.checked_sub(idr(b)), Ok(idr(a)));
            }
        }

        #[test]
        #[allow(clippy::arithmetic_side_effects)] // i128 sum of two i64 cannot overflow
        fn checked_add_matches_i128(a in any::<i64>(), b in any::<i64>()) {
            let wide = i128::from(a) + i128::from(b);
            match idr(a).checked_add(idr(b)) {
                Ok(m) => prop_assert_eq!(i128::from(m.minor()), wide),
                Err(e) => {
                    prop_assert_eq!(e, FinanceError::Overflow);
                    prop_assert!(wide > i128::from(i64::MAX) || wide < i128::from(i64::MIN));
                }
            }
        }
    }
}
