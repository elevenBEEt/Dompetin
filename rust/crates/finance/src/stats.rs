//! Presentation ratios computed from money, so the UI never divides amounts itself.

use crate::{FinanceError, Money, allocate};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Share {
    /// Whole percent of the total; all shares sum to exactly 100 (largest remainder).
    pub percent: i64,
    /// This amount relative to the largest amount, 0..=1000 (bar width).
    pub bar_permille: i64,
}

/// Shares for non-negative `amounts` (the all-zero case yields zeros).
pub fn shares(amounts: &[Money]) -> Result<Vec<Share>, FinanceError> {
    if amounts.iter().any(|a| a.minor() < 0) {
        return Err(FinanceError::InvalidAmount);
    }
    let Some(first) = amounts.first() else {
        return Ok(vec![]);
    };
    let max = amounts.iter().map(|a| a.minor()).max().unwrap_or(0);
    if max == 0 {
        return Ok(amounts
            .iter()
            .map(|_| Share {
                percent: 0,
                bar_permille: 0,
            })
            .collect());
    }
    let weights: Vec<i64> = amounts.iter().map(|a| a.minor()).collect();
    let pct = allocate(Money::new(100, first.currency()), &weights)?;
    amounts
        .iter()
        .zip(pct)
        .map(|(a, p)| {
            Ok(Share {
                percent: p.minor(),
                bar_permille: a.mul_div_round(1000, max)?.minor(),
            })
        })
        .collect()
}

/// `part` as permille of `whole`, clamped to 0..=1000 (for drawing a progress bar). 0 when `whole` ≤ 0.
pub fn permille(part: Money, whole: Money) -> Result<i64, FinanceError> {
    if whole.minor() <= 0 || part.minor() <= 0 {
        return Ok(0);
    }
    Ok(part.mul_div_round(1000, whole.minor())?.minor().min(1000))
}

/// Average per day over `days` (≥ 1) using the engine's single rounding rule.
pub fn daily_average(total: Money, days: i64) -> Result<Money, FinanceError> {
    if days < 1 {
        return Err(FinanceError::InvalidDate);
    }
    total.mul_div_round(1, days)
}

/// `part` as a signed whole percent of `whole` (e.g. share of income kept; negative when overspent).
/// `None` when `whole` ≤ 0, so the UI can say "no income" instead of inventing a number.
pub fn signed_percent(part: Money, whole: Money) -> Result<Option<i64>, FinanceError> {
    if whole.minor() <= 0 {
        return Ok(None);
    }
    Ok(Some(part.mul_div_round(100, whole.minor())?.minor()))
}

#[cfg(test)]
#[allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::arithmetic_side_effects
)]
mod tests {
    use super::*;
    use crate::Currency;

    fn idr(n: i64) -> Money {
        Money::new(n, Currency::IDR)
    }

    #[test]
    fn percentages_sum_to_one_hundred() {
        let s = shares(&[idr(1_500_000), idr(238_000), idr(235_000), idr(100_000)]).unwrap();
        assert_eq!(s.iter().map(|x| x.percent).sum::<i64>(), 100);
        assert_eq!(s[0].percent, 72);
        assert_eq!(s[0].bar_permille, 1000);
        assert_eq!(s[1].bar_permille, 159);
    }

    #[test]
    fn edge_cases() {
        assert!(shares(&[]).unwrap().is_empty());
        assert_eq!(shares(&[idr(0), idr(0)]).unwrap()[1].percent, 0);
        assert!(shares(&[idr(-1)]).is_err());
        assert_eq!(permille(idr(430), idr(1000)).unwrap(), 430);
        assert_eq!(permille(idr(5000), idr(1000)).unwrap(), 1000);
        assert_eq!(permille(idr(-5), idr(1000)).unwrap(), 0);
        assert_eq!(permille(idr(5), idr(0)).unwrap(), 0);
    }

    #[test]
    fn daily_average_and_signed_percent() {
        assert_eq!(daily_average(idr(238_000), 21).unwrap(), idr(11_333));
        assert_eq!(daily_average(idr(5), 2).unwrap(), idr(3)); // half away from zero
        assert!(daily_average(idr(1), 0).is_err());
        assert_eq!(
            signed_percent(idr(1_262_000), idr(1_500_000)).unwrap(),
            Some(84)
        );
        assert_eq!(signed_percent(idr(-150), idr(1_000)).unwrap(), Some(-15));
        assert_eq!(signed_percent(idr(1), idr(0)).unwrap(), None);
        assert!(daily_average(idr(i64::MAX), 1).is_ok());
    }

    proptest::proptest! {
        #[test]
        fn daily_average_times_days_is_close(total in 0i64..1_000_000_000_000, days in 1i64..400) {
            let avg = daily_average(idr(total), days).unwrap().minor();
            proptest::prop_assert!((avg * days - total).abs() <= days);
        }
    }
}
