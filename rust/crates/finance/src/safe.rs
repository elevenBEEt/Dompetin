//! Safe-to-Spend (PRD §5.2) with a transparent breakdown. Centralised here; nothing else computes it.
//!
//! Safe = Available funds − Reserved obligations − Savings reserve.
//! Available funds = balances of eligible accounts only (never receivables, expected income or credit limits).
//! Reserved obligations = UNPAID obligations due on or before the period end (overdue ones included);
//! a paid obligation is already out of the balance, so it is never subtracted again.
//! A negative result is returned as-is.

use crate::{Currency, FinanceError, Money, Period, remaining_days};

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Obligation {
    pub id: String,
    pub amount: Money,
    /// Day number the bill is due.
    pub due_date: i64,
    pub paid: bool,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SafeToSpend {
    pub available: Money,
    pub reserved_obligations: Money,
    pub savings_reserve: Money,
    pub safe: Money,
    pub remaining_days: i64,
    /// `safe / remaining_days`, rounded half away from zero by the single money rounding rule.
    pub daily: Money,
}

pub fn safe_to_spend(
    available: Money,
    obligations: &[Obligation],
    savings_reserve: Money,
    period: Period,
    today: i64,
) -> Result<SafeToSpend, FinanceError> {
    let currency: Currency = available.currency();
    if savings_reserve.minor() < 0 {
        return Err(FinanceError::InvalidAmount);
    }
    let mut reserved = Money::new(0, currency);
    for o in obligations {
        if !o.amount.is_positive() {
            return Err(FinanceError::InvalidAmount);
        }
        if !o.paid && o.due_date <= period.end {
            reserved = reserved.checked_add(o.amount)?;
        }
    }
    let safe = available
        .checked_sub(reserved)?
        .checked_sub(savings_reserve)?;
    let days = remaining_days(today, period);
    Ok(SafeToSpend {
        available,
        reserved_obligations: reserved,
        savings_reserve,
        safe,
        remaining_days: days,
        daily: safe.mul_div_round(1, days)?,
    })
}
