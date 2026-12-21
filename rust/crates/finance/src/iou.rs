//! IOU (owed) balances per counterparty (PRD §8, §27.4). Derived from Posted transactions only.
//!
//! net = lent − repayments received − borrowed + repayments paid.
//! net > 0: they owe me. net < 0: I owe them. An overpayment is never clamped: it simply flips the sign
//! (ADR 0007), so the overpaid amount stays visible as money owed back.

use std::collections::BTreeMap;

use crate::{Currency, FinanceError, Money, Transaction, TxKind, TxStatus};

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct IouBalance {
    pub counterparty: String,
    pub lent: Money,
    pub repaid_to_me: Money,
    pub borrowed: Money,
    pub repaid_by_me: Money,
    pub net: Money,
    /// Day of the most recent IOU activity with this person.
    pub last_date: i64,
}

/// One entry per counterparty with any activity, ordered by name. Zero-net people stay listed (settled).
pub fn iou_balances(
    txs: &[Transaction],
    currency: Currency,
) -> Result<Vec<IouBalance>, FinanceError> {
    let zero = Money::new(0, currency);
    let mut map: BTreeMap<String, IouBalance> = BTreeMap::new();
    for t in txs
        .iter()
        .filter(|t| t.status == TxStatus::Posted && t.amount.currency() == currency)
    {
        let Some(who) = t.counterparty.as_deref() else {
            continue;
        };
        let slot = map.entry(who.to_owned()).or_insert_with(|| IouBalance {
            counterparty: who.to_owned(),
            lent: zero,
            repaid_to_me: zero,
            borrowed: zero,
            repaid_by_me: zero,
            net: zero,
            last_date: t.date,
        });
        slot.last_date = slot.last_date.max(t.date);
        match t.kind {
            TxKind::MoneyLent => slot.lent = slot.lent.checked_add(t.amount)?,
            TxKind::IouRepaymentReceived => {
                slot.repaid_to_me = slot.repaid_to_me.checked_add(t.amount)?
            }
            TxKind::MoneyBorrowed => slot.borrowed = slot.borrowed.checked_add(t.amount)?,
            TxKind::IouRepaymentPaid => {
                slot.repaid_by_me = slot.repaid_by_me.checked_add(t.amount)?
            }
            _ => {}
        }
    }
    let mut out: Vec<IouBalance> = map.into_values().collect();
    for b in &mut out {
        b.net = b
            .lent
            .checked_sub(b.repaid_to_me)?
            .checked_sub(b.borrowed)?
            .checked_add(b.repaid_by_me)?;
    }
    Ok(out)
}

/// Sum of positive nets: money other people owe me. Never counted as available cash (PRD §5.2).
pub fn total_owed_to_me(
    balances: &[IouBalance],
    currency: Currency,
) -> Result<Money, FinanceError> {
    balances.iter().try_fold(Money::new(0, currency), |acc, b| {
        if b.net.is_positive() {
            acc.checked_add(b.net)
        } else {
            Ok(acc)
        }
    })
}

/// Sum of negative nets as a positive amount: money I owe other people.
pub fn total_i_owe(balances: &[IouBalance], currency: Currency) -> Result<Money, FinanceError> {
    balances.iter().try_fold(Money::new(0, currency), |acc, b| {
        if b.net.minor() < 0 {
            acc.checked_sub(b.net)
        } else {
            Ok(acc)
        }
    })
}
