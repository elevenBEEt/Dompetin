//! IOUs per person (PRD §7.3, §27.4). Derived from Posted transactions only; nothing is stored.
//!
//! Lending and borrowing are tracked separately per person (they are different IOUs, never netted):
//! owed to me = lent − repayments received; I owe = borrowed − repayments paid.
//! A repayment may not exceed what is outstanding in its direction (PRD §7.3) — see [`check_repayment`].

use std::collections::BTreeMap;

use crate::{Currency, FinanceError, Money, Transaction, TxKind, TxStatus};

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct IouBalance {
    pub counterparty: String,
    pub lent: Money,
    pub repaid_to_me: Money,
    pub borrowed: Money,
    pub repaid_by_me: Money,
    /// lent − repaid_to_me (≥ 0 when every repayment went through [`check_repayment`]).
    pub owed_to_me: Money,
    /// borrowed − repaid_by_me.
    pub i_owe: Money,
    /// Day of the most recent IOU activity with this person.
    pub last_date: i64,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum IouStatus {
    Outstanding,
    PartiallyRepaid,
    Settled,
}

impl IouBalance {
    /// Status of the money lent to this person (PRD §7.3 statuses; Overdue needs a due date, not tracked yet).
    pub fn lent_status(&self) -> IouStatus {
        status(self.lent, self.owed_to_me)
    }
    pub fn borrowed_status(&self) -> IouStatus {
        status(self.borrowed, self.i_owe)
    }
}

fn status(original: Money, remaining: Money) -> IouStatus {
    if remaining.is_zero() {
        IouStatus::Settled
    } else if remaining == original {
        IouStatus::Outstanding
    } else {
        IouStatus::PartiallyRepaid
    }
}

fn is_iou(kind: TxKind) -> bool {
    matches!(
        kind,
        TxKind::MoneyLent
            | TxKind::MoneyBorrowed
            | TxKind::IouRepaymentReceived
            | TxKind::IouRepaymentPaid
    )
}

/// One entry per person with any IOU activity, ordered by name (settled people stay listed).
pub fn iou_balances(
    txs: &[Transaction],
    currency: Currency,
) -> Result<Vec<IouBalance>, FinanceError> {
    let zero = Money::new(0, currency);
    let mut map: BTreeMap<String, IouBalance> = BTreeMap::new();
    for t in txs.iter().filter(|t| {
        t.status == TxStatus::Posted && t.amount.currency() == currency && is_iou(t.kind)
    }) {
        let Some(who) = t.counterparty.as_deref() else {
            continue;
        };
        let slot = map.entry(who.to_owned()).or_insert_with(|| IouBalance {
            counterparty: who.to_owned(),
            lent: zero,
            repaid_to_me: zero,
            borrowed: zero,
            repaid_by_me: zero,
            owed_to_me: zero,
            i_owe: zero,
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
        b.owed_to_me = b.lent.checked_sub(b.repaid_to_me)?;
        b.i_owe = b.borrowed.checked_sub(b.repaid_by_me)?;
    }
    Ok(out)
}

/// Rejects a repayment larger than what is outstanding with that person in that direction
/// (`RepaymentExceedsOutstanding`). Other kinds pass. Call before posting, against the Posted history.
pub fn check_repayment(history: &[Transaction], new: &Transaction) -> Result<(), FinanceError> {
    if !matches!(
        new.kind,
        TxKind::IouRepaymentReceived | TxKind::IouRepaymentPaid
    ) {
        return Ok(());
    }
    let who = new
        .counterparty
        .as_deref()
        .ok_or(FinanceError::InvalidCounterparty)?;
    let cur = new.amount.currency();
    let b = iou_balances(history, cur)?;
    let outstanding = b
        .iter()
        .find(|x| x.counterparty == who)
        .map(|x| {
            if new.kind == TxKind::IouRepaymentReceived {
                x.owed_to_me
            } else {
                x.i_owe
            }
        })
        .unwrap_or(Money::new(0, cur));
    if new.amount.minor() > outstanding.minor() {
        return Err(FinanceError::RepaymentExceedsOutstanding);
    }
    Ok(())
}

/// Money other people owe me. Never counted as available cash (PRD §5.2).
pub fn total_owed_to_me(
    balances: &[IouBalance],
    currency: Currency,
) -> Result<Money, FinanceError> {
    balances.iter().try_fold(Money::new(0, currency), |acc, b| {
        acc.checked_add(b.owed_to_me)
    })
}

/// Money I owe other people (reserved in Safe-to-Spend, PRD §7.3 "include repayment obligations in planning").
pub fn total_i_owe(balances: &[IouBalance], currency: Currency) -> Result<Money, FinanceError> {
    balances
        .iter()
        .try_fold(Money::new(0, currency), |acc, b| acc.checked_add(b.i_owe))
}
