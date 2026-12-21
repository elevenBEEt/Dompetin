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
}
