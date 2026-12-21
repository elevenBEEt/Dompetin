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

    pub fn is_zero(&self) -> bool {
        self.minor == 0
    }

    pub fn is_positive(&self) -> bool {
        self.minor > 0
    }

    /// `self * num / den`, the engine's **only** rounding rule: round half away from zero,
    /// exact `i128` intermediate, checked `i64` result (PRD §37.3, ADR 0006).
    pub fn mul_div_round(self, num: i64, den: i64) -> Result<Money, FinanceError> {
        if den == 0 {
            return Err(FinanceError::DivisionByZero);
        }
        let n = i128::from(self.minor)
            .checked_mul(i128::from(num))
            .ok_or(FinanceError::Overflow)?;
        let d = i128::from(den);
        let q = n.checked_div(d).ok_or(FinanceError::Overflow)?;
        let r = n.checked_rem(d).ok_or(FinanceError::Overflow)?;
        let twice = r.checked_abs().and_then(|a| a.checked_mul(2));
        let half_or_more = twice.ok_or(FinanceError::Overflow)?
            >= d.checked_abs().ok_or(FinanceError::Overflow)?;
        let q = if half_or_more {
            let away = if (n < 0) == (d < 0) { 1 } else { -1 };
            q.checked_add(away).ok_or(FinanceError::Overflow)?
        } else {
            q
        };
        let minor = i64::try_from(q).map_err(|_| FinanceError::Overflow)?;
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

    #[test]
    fn rounds_half_away_from_zero_exactly() {
        let r = |m: i64, n: i64, d: i64| idr(m).mul_div_round(n, d).map(|x| x.minor());
        assert_eq!(r(1, 1, 2), Ok(1)); // 0.5 -> 1
        assert_eq!(r(-1, 1, 2), Ok(-1)); // -0.5 -> -1
        assert_eq!(r(1, -1, 2), Ok(-1));
        assert_eq!(r(10, 1, 3), Ok(3)); // 3.33 -> 3
        assert_eq!(r(20, 1, 3), Ok(7)); // 6.67 -> 7
        assert_eq!(r(100, 15, 100), Ok(15));
        assert_eq!(r(5, 1, 0), Err(FinanceError::DivisionByZero));
        assert_eq!(r(i64::MAX, 2, 1), Err(FinanceError::Overflow));
        // i64::MAX * i64::MAX fits in i128 and divides back exactly.
        assert_eq!(r(i64::MAX, i64::MAX, i64::MAX), Ok(i64::MAX));
    }

    proptest! {
        #[test]
        fn ratio_one_is_identity(a in any::<i64>(), d in 1i64..1_000_000) {
            prop_assert_eq!(idr(a).mul_div_round(d, d), Ok(idr(a)));
        }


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
