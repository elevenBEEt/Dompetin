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
