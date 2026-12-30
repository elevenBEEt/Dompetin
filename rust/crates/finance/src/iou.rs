//! IOUs per person (PRD §7.3, §27.4). Derived from Posted transactions only; nothing is stored.
//!
//! Lending and borrowing are tracked separately per person (they are different IOUs, never netted):
//! owed to me = lent − repayments received − forgiven by me; I owe = borrowed − repayments paid − forgiven to me.
//! A repayment or forgiven amount may not exceed what is outstanding in its direction (PRD §7.3) — see
//! [`check_repayment`]; a loan may not shrink below what was paid back or forgiven — see [`check_loan_change`].

use std::collections::BTreeMap;

use crate::{Currency, FinanceError, Money, Transaction, TxKind, TxStatus};

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct IouBalance {
    pub counterparty: String,
    pub lent: Money,
    pub repaid_to_me: Money,
    pub borrowed: Money,
    pub repaid_by_me: Money,
    /// What I let go of from the money lent.
    pub forgiven_by_me: Money,
    /// What they let go of from the money borrowed.
    pub forgiven_to_me: Money,
    /// lent − repaid_to_me − forgiven_by_me (≥ 0 when every repayment went through [`check_repayment`]).
    pub owed_to_me: Money,
    /// borrowed − repaid_by_me − forgiven_to_me.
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
            | TxKind::LoanForgiven
            | TxKind::DebtForgiven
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
            forgiven_by_me: zero,
            forgiven_to_me: zero,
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
            TxKind::LoanForgiven => {
                slot.forgiven_by_me = slot.forgiven_by_me.checked_add(t.amount)?
            }
            TxKind::DebtForgiven => {
                slot.forgiven_to_me = slot.forgiven_to_me.checked_add(t.amount)?
            }
            _ => {}
        }
    }
    let mut out: Vec<IouBalance> = map.into_values().collect();
    for b in &mut out {
        b.owed_to_me = b
            .lent
            .checked_sub(b.repaid_to_me)?
            .checked_sub(b.forgiven_by_me)?;
        b.i_owe = b
            .borrowed
            .checked_sub(b.repaid_by_me)?
            .checked_sub(b.forgiven_to_me)?;
    }
    Ok(out)
}

/// Rejects a repayment or forgiven amount larger than what is outstanding with that person in that direction
/// (`RepaymentExceedsOutstanding`). Other kinds pass. Call before posting, against the Posted history.
pub fn check_repayment(history: &[Transaction], new: &Transaction) -> Result<(), FinanceError> {
    let to_me = match new.kind {
        TxKind::IouRepaymentReceived | TxKind::LoanForgiven => true,
        TxKind::IouRepaymentPaid | TxKind::DebtForgiven => false,
        _ => return Ok(()),
    };
    let who = new
        .counterparty
        .as_deref()
        .ok_or(FinanceError::InvalidCounterparty)?;
    let cur = new.amount.currency();
    let b = iou_balances(history, cur)?;
    let outstanding = b
        .iter()
        .find(|x| x.counterparty == who)
        .map(|x| if to_me { x.owed_to_me } else { x.i_owe })
        .unwrap_or(Money::new(0, cur));
    if new.amount.minor() > outstanding.minor() {
        return Err(FinanceError::RepaymentExceedsOutstanding);
    }
    Ok(())
}

/// Compares the Posted history before and after an entry is removed or replaced. Fails with `LoanAlreadySettled` if someone's
/// loan would then be smaller than what was paid back or forgiven of it. What was already below zero may stay or improve.
pub fn check_loan_change(
    before: &[Transaction],
    after: &[Transaction],
) -> Result<(), FinanceError> {
    let mut currencies: Vec<Currency> = Vec::new();
    for t in after {
        if !currencies.contains(&t.amount.currency()) {
            currencies.push(t.amount.currency());
        }
    }
    for cur in currencies {
        let old = iou_balances(before, cur)?;
        for b in iou_balances(after, cur)? {
            let was = old.iter().find(|o| o.counterparty == b.counterparty);
            let (owed, owe) = was.map_or((0, 0), |o| (o.owed_to_me.minor(), o.i_owe.minor()));
            let worse = |now: i64, then: i64| now < 0 && now < then;
            if worse(b.owed_to_me.minor(), owed) || worse(b.i_owe.minor(), owe) {
                return Err(FinanceError::LoanAlreadySettled);
            }
        }
    }
    Ok(())
}

fn at_least_zero(m: Money) -> Money {
    Money::new(m.minor().max(0), m.currency())
}

/// Money other people owe me. Entries that leave someone below zero (possible before [`check_loan_change`]) count as nothing
/// owed: they must not hide what others owe, nor make Safe-to-Spend fail. Never counted as available cash (PRD §5.2).
pub fn total_owed_to_me(
    balances: &[IouBalance],
    currency: Currency,
) -> Result<Money, FinanceError> {
    balances.iter().try_fold(Money::new(0, currency), |acc, b| {
        acc.checked_add(at_least_zero(b.owed_to_me))
    })
}

/// Money I owe other people (reserved in Safe-to-Spend, PRD §7.3 "include repayment obligations in planning").
pub fn total_i_owe(balances: &[IouBalance], currency: Currency) -> Result<Money, FinanceError> {
    balances.iter().try_fold(Money::new(0, currency), |acc, b| {
        acc.checked_add(at_least_zero(b.i_owe))
    })
}
