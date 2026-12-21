//! Split allocation (PRD §8). One rounding rule, exact conservation: the parts always sum to the total.

// All intermediate maths is i128 over i64 inputs: |total·weight| < 2^126 and the weight sum of at most
// usize::MAX i64 values cannot reach i128::MAX in practice; the result is converted back with a checked cast.
#![allow(clippy::arithmetic_side_effects)]

use crate::{FinanceError, Money};

/// Splits `total` across `weights` by the largest-remainder method. Ties go to the earlier index.
/// Every weight must be ≥ 0 and at least one > 0; `total` must be ≥ 0. Parts sum to `total` exactly.
pub fn allocate(total: Money, weights: &[i64]) -> Result<Vec<Money>, FinanceError> {
    if total.minor() < 0 || weights.is_empty() || weights.iter().any(|w| *w < 0) {
        return Err(FinanceError::InvalidAmount);
    }
    let sum: i128 = weights.iter().map(|w| i128::from(*w)).sum();
    if sum == 0 {
        return Err(FinanceError::DivisionByZero);
    }
    let t = i128::from(total.minor());
    let mut parts: Vec<i128> = weights.iter().map(|w| t * i128::from(*w) / sum).collect();
    let mut rems: Vec<(usize, i128)> = weights
        .iter()
        .enumerate()
        .map(|(i, w)| (i, t * i128::from(*w) % sum))
        .collect();
    let mut left = t - parts.iter().sum::<i128>();
    rems.sort_by(|a, b| b.1.cmp(&a.1).then(a.0.cmp(&b.0)));
    for (i, _) in rems {
        if left == 0 {
            break;
        }
        parts[i] += 1;
        left -= 1;
    }
    parts
        .into_iter()
        .map(|p| {
            i64::try_from(p)
                .map(|m| Money::new(m, total.currency()))
                .map_err(|_| FinanceError::Overflow)
        })
        .collect()
}

/// Checks user-entered split parts against the total: every part > 0 and the sum equals `total` exactly.
pub fn validate_parts(total: Money, parts: &[Money]) -> Result<(), FinanceError> {
    if parts.is_empty() || parts.iter().any(|p| !p.is_positive()) {
        return Err(FinanceError::InvalidAmount);
    }
    let mut sum = Money::new(0, total.currency());
    for p in parts {
        sum = sum.checked_add(*p)?;
    }
    if sum == total {
        Ok(())
    } else {
        Err(FinanceError::InvalidAmount)
    }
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
    use proptest::prelude::*;

    fn idr(n: i64) -> Money {
        Money::new(n, Currency::new("IDR", 0).unwrap())
    }

    #[test]
    fn thirds_conserve_and_extra_goes_first() {
        let p = allocate(idr(100), &[1, 1, 1]).unwrap();
        assert_eq!(
            p.iter().map(|m| m.minor()).collect::<Vec<_>>(),
            vec![34, 33, 33]
        );
    }

    #[test]
    fn weights_respected() {
        let p = allocate(idr(1000), &[1, 3]).unwrap();
        assert_eq!((p[0].minor(), p[1].minor()), (250, 750));
    }

    #[test]
    fn rejects_bad_input() {
        assert!(allocate(idr(10), &[]).is_err());
        assert!(allocate(idr(10), &[0, 0]).is_err());
        assert!(allocate(idr(10), &[-1, 2]).is_err());
        assert!(allocate(idr(-1), &[1]).is_err());
        assert!(validate_parts(idr(10), &[idr(4), idr(5)]).is_err());
        assert!(validate_parts(idr(10), &[idr(4), idr(6)]).is_ok());
        assert!(validate_parts(idr(10), &[idr(10), idr(0)]).is_err());
    }

    #[test]
    fn huge_totals_do_not_overflow() {
        let p = allocate(idr(i64::MAX), &[1, 1, 1]).unwrap();
        assert_eq!(
            p.iter().map(|m| i128::from(m.minor())).sum::<i128>(),
            i128::from(i64::MAX)
        );
    }

    proptest! {
        #[test]
        fn parts_always_sum_to_total(total in 0i64..i64::MAX, w in proptest::collection::vec(0i64..1_000_000, 1..12)) {
            prop_assume!(w.iter().any(|x| *x > 0));
            let parts = allocate(idr(total), &w).unwrap();
            prop_assert_eq!(parts.iter().map(|m| i128::from(m.minor())).sum::<i128>(), i128::from(total));
            // no part is more than one unit away from its exact share
            let sum: i128 = w.iter().map(|x| i128::from(*x)).sum();
            for (p, wi) in parts.iter().zip(&w) {
                let exact = i128::from(total) * i128::from(*wi);
                let lo = exact / sum;
                prop_assert!(i128::from(p.minor()) == lo || i128::from(p.minor()) == lo + 1);
            }
        }
    }
}
