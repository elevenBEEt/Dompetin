use std::collections::BTreeMap;

use crate::{Account, Currency, FinanceError, Money, Transaction, TxKind, TxStatus};

/// Derived balance of every account: `opening + Σ effects of Posted transactions`.
/// Pending drafts and voided transactions are ignored. Order-independent and exact.
pub fn balances(
    accounts: &[Account],
    txs: &[Transaction],
) -> Result<BTreeMap<String, Money>, FinanceError> {
    let mut out: BTreeMap<String, Money> = BTreeMap::new();
    for a in accounts {
        if a.id.is_empty() {
            return Err(FinanceError::EmptyIdentifier);
        }
        if out.insert(a.id.clone(), a.opening_balance).is_some() {
            return Err(FinanceError::DuplicateAccount);
        }
    }
    for tx in txs.iter().filter(|t| t.status == TxStatus::Posted) {
        tx.validate(accounts, false)?;
        for e in tx.effects()? {
            let slot = out
                .get_mut(&e.account_id)
                .ok_or(FinanceError::UnknownAccount)?;
            *slot = slot.checked_add(e.delta)?;
        }
    }
    Ok(out)
}

/// Sum of balances of accounts that count toward Safe-to-Spend (included, not archived).
pub fn eligible_total(
    accounts: &[Account],
    balances: &BTreeMap<String, Money>,
    currency: Currency,
) -> Result<Money, FinanceError> {
    let mut total = Money::new(0, currency);
    for a in accounts
        .iter()
        .filter(|a| a.include_in_safe_to_spend && !a.archived)
    {
        if a.opening_balance.currency() != currency {
            continue;
        }
        let b = balances.get(&a.id).ok_or(FinanceError::UnknownAccount)?;
        total = total.checked_add(*b)?;
    }
    Ok(total)
}

/// Net spending in `currency`: Expense − Refund over Posted transactions. May be negative; never clamped.
pub fn net_spending(txs: &[Transaction], currency: Currency) -> Result<Money, FinanceError> {
    let mut total = Money::new(0, currency);
    for tx in txs
        .iter()
        .filter(|t| t.status == TxStatus::Posted && t.amount.currency() == currency)
    {
        total = match tx.kind {
            TxKind::Expense => total.checked_add(tx.amount)?,
            TxKind::Refund => total.checked_sub(tx.amount)?,
            _ => total,
        };
    }
    Ok(total)
}

/// What storing a new transaction should do.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum PostPlan {
    /// Validated; insert it (as `Posted`).
    Insert,
    /// Same key and identical content already stored: do nothing (retry-safe).
    AlreadyPosted,
}

/// Decides how to post `new` given the stored row with the same idempotency key, if any.
/// Pure: the caller does the lookup and the insert inside one database transaction.
pub fn plan_post(
    accounts: &[Account],
    existing_with_same_key: Option<&Transaction>,
    new: &Transaction,
) -> Result<PostPlan, FinanceError> {
    if let Some(old) = existing_with_same_key {
        let same = old.idempotency_key == new.idempotency_key
            && Transaction {
                status: new.status,
                ..old.clone()
            } == *new;
        return if same && old.status == TxStatus::Posted {
            Ok(PostPlan::AlreadyPosted)
        } else {
            Err(FinanceError::IdempotencyConflict)
        };
    }
    new.validate(accounts, true)?;
    Ok(PostPlan::Insert)
}

/// In-memory reference ledger. It is the executable specification for the invariants (tests,
/// benchmarks); the app persists the same rules through Room using the pure functions above.
#[derive(Debug, Clone)]
pub struct Ledger {
    accounts: Vec<Account>,
    txs: Vec<Transaction>,
}

impl Ledger {
    pub fn new(accounts: Vec<Account>) -> Result<Self, FinanceError> {
        balances(&accounts, &[])?; // rejects duplicate/empty account ids
        Ok(Ledger {
            accounts,
            txs: Vec::new(),
        })
    }

    pub fn transactions(&self) -> &[Transaction] {
        &self.txs
    }

    pub fn balances(&self) -> Result<BTreeMap<String, Money>, FinanceError> {
        balances(&self.accounts, &self.txs)
    }

    /// Posts `tx` (forced to `Posted`). Idempotent by key; atomic: on error nothing changes.
    pub fn post(&mut self, tx: Transaction) -> Result<PostPlan, FinanceError> {
        let tx = Transaction {
            status: TxStatus::Posted,
            ..tx
        };
        let same_key = self
            .txs
            .iter()
            .find(|t| t.idempotency_key == tx.idempotency_key);
        if same_key.is_none() && self.txs.iter().any(|t| t.id == tx.id) {
            return Err(FinanceError::DuplicateTransaction);
        }
        let plan = plan_post(&self.accounts, same_key, &tx)?;
        if plan == PostPlan::Insert {
            let mut next = self.txs.clone();
            next.push(tx);
            balances(&self.accounts, &next)?; // overflow etc. must not leave a half-applied state
            self.txs = next;
        }
        Ok(plan)
    }

    /// Voids (undoes / soft-deletes) a transaction. Returns `false` if it was already void.
    pub fn void(&mut self, id: &str) -> Result<bool, FinanceError> {
        let t = self
            .txs
            .iter_mut()
            .find(|t| t.id == id)
            .ok_or(FinanceError::UnknownTransaction)?;
        if t.status == TxStatus::Voided {
            return Ok(false);
        }
        t.status = TxStatus::Voided;
        Ok(true)
    }

    /// Edit = validate the replacement first, then void the old and post the new as one unit.
    pub fn replace(&mut self, old_id: &str, new: Transaction) -> Result<(), FinanceError> {
        let idx = self
            .txs
            .iter()
            .position(|t| t.id == old_id)
            .ok_or(FinanceError::UnknownTransaction)?;
        let mut next = self.txs.clone();
        if let Some(t) = next.get_mut(idx) {
            t.status = TxStatus::Voided;
        }
        if next
            .iter()
            .any(|t| t.idempotency_key == new.idempotency_key || t.id == new.id)
        {
            return Err(FinanceError::DuplicateTransaction);
        }
        new.validate(&self.accounts, true)?;
        next.push(Transaction {
            status: TxStatus::Posted,
            ..new
        });
        balances(&self.accounts, &next)?;
        self.txs = next;
        Ok(())
    }
}

/// Totals for one period over Posted transactions (PRD §5, §9). Transfers, IOU movements and balance
/// adjustments are never income or spending.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PeriodReport {
    pub income: Money,
    /// Expense − Refund. May be negative; never clamped.
    pub spent: Money,
    /// Income − spent.
    pub net: Money,
    /// Money lent out in the period (not spending).
    pub lent: Money,
    /// Volume moved between own accounts (shown in Stats; never income or spending).
    pub transferred: Money,
    /// `(category label, amount)` for spending, largest first; refunds reduce their category.
    pub spending_by_category: Vec<(String, Money)>,
    /// `(label, amount)` for income, largest first.
    pub income_by_category: Vec<(String, Money)>,
    /// Number of Posted transactions in the period (every kind).
    pub entries: usize,
}

/// Money in, out and net over a list of entries (the history summary line). This is cash movement, so lending counts
/// as out and being repaid as in, unlike [`PeriodReport`]. Moves between own accounts and corrections are neither.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct FlowTotals {
    pub money_in: Money,
    pub money_out: Money,
    /// In − out; may be negative.
    pub net: Money,
}

pub fn flow_totals(txs: &[Transaction], currency: Currency) -> Result<FlowTotals, FinanceError> {
    let zero = Money::new(0, currency);
    let (mut money_in, mut money_out) = (zero, zero);
    for t in txs
        .iter()
        .filter(|t| t.status == TxStatus::Posted && t.amount.currency() == currency)
    {
        match t.kind {
            TxKind::Income
            | TxKind::Refund
            | TxKind::MoneyBorrowed
            | TxKind::IouRepaymentReceived => money_in = money_in.checked_add(t.amount)?,
            TxKind::Expense | TxKind::MoneyLent | TxKind::IouRepaymentPaid => {
                money_out = money_out.checked_add(t.amount)?;
            }
            TxKind::Transfer
            | TxKind::BalanceAdjustment
            | TxKind::LoanForgiven
            | TxKind::DebtForgiven => {}
        }
    }
    Ok(FlowTotals {
        money_in,
        money_out,
        net: money_in.checked_sub(money_out)?,
    })
}

const UNCATEGORISED: &str = "Other";

fn bump(map: &mut BTreeMap<String, Money>, label: &str, delta: Money) -> Result<(), FinanceError> {
    let cur = map
        .get(label)
        .copied()
        .unwrap_or(Money::new(0, delta.currency()));
    map.insert(label.to_owned(), cur.checked_add(delta)?);
    Ok(())
}

fn ranked(map: BTreeMap<String, Money>) -> Vec<(String, Money)> {
    let mut v: Vec<_> = map.into_iter().filter(|(_, m)| m.minor() != 0).collect();
    v.sort_by(|a, b| b.1.minor().cmp(&a.1.minor()).then(a.0.cmp(&b.0)));
    v
}

pub fn period_report(
    txs: &[Transaction],
    currency: Currency,
    period: crate::Period,
) -> Result<PeriodReport, FinanceError> {
    let zero = Money::new(0, currency);
    let (mut income, mut spent, mut lent, mut transferred) = (zero, zero, zero, zero);
    let (mut spend_map, mut income_map) = (BTreeMap::new(), BTreeMap::new());
    let mut entries: usize = 0;
    for t in txs.iter().filter(|t| {
        t.status == TxStatus::Posted && t.amount.currency() == currency && period.contains(t.date)
    }) {
        entries = entries.saturating_add(1); // a count, not money
        let label = t.category.as_deref().unwrap_or(UNCATEGORISED);
        match t.kind {
            TxKind::Income => {
                income = income.checked_add(t.amount)?;
                bump(&mut income_map, label, t.amount)?;
            }
            TxKind::Expense => {
                spent = spent.checked_add(t.amount)?;
                bump(&mut spend_map, label, t.amount)?;
            }
            TxKind::Refund => {
                spent = spent.checked_sub(t.amount)?;
                bump(&mut spend_map, label, t.amount.checked_neg()?)?;
            }
            TxKind::MoneyLent => lent = lent.checked_add(t.amount)?,
            TxKind::Transfer => transferred = transferred.checked_add(t.amount)?,
            _ => {}
        }
    }
    Ok(PeriodReport {
        income,
        spent,
        net: income.checked_sub(spent)?,
        lent,
        transferred,
        spending_by_category: ranked(spend_map),
        income_by_category: ranked(income_map),
        entries,
    })
}
