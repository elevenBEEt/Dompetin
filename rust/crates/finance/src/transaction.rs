use crate::{Account, FinanceError, Money};

/// Transaction types (PRD §8.1).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum TxKind {
    Expense,
    Income,
    Transfer,
    MoneyLent,
    MoneyBorrowed,
    IouRepaymentReceived,
    IouRepaymentPaid,
    Refund,
    /// Signed, non-zero correction to one account.
    BalanceAdjustment,
    /// The user lets go of (part of) what someone owes them. Lowers that debt; no money moves.
    LoanForgiven,
    /// Someone lets go of (part of) what the user owes them. Lowers that debt; no money moves.
    DebtForgiven,
}

impl TxKind {
    /// Lowers a debt without touching any account.
    pub fn is_forgiven(self) -> bool {
        matches!(self, TxKind::LoanForgiven | TxKind::DebtForgiven)
    }
}

/// Only `Posted` transactions have effects. `Pending` drafts and `Voided`
/// (undone / soft-deleted) transactions never touch a balance.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum TxStatus {
    Pending,
    Posted,
    Voided,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Transaction {
    pub id: String,
    /// Client-generated key that makes posting retry-safe (ADR 0006 #8).
    pub idempotency_key: String,
    pub kind: TxKind,
    /// Strictly positive, except `BalanceAdjustment` (signed, non-zero).
    pub amount: Money,
    /// For a forgiven debt the account of the loan, only as a reference.
    pub account_id: String,
    /// Required for `Transfer`, forbidden otherwise.
    pub destination_account_id: Option<String>,
    pub status: TxStatus,
    /// Local calendar day as days since 1970-01-01 (the caller resolves the time zone; Rust has no clock).
    pub date: i64,
    /// The other person for IOU kinds (`MoneyLent`, `MoneyBorrowed`, repayments, forgiven debts); required there, forbidden elsewhere.
    pub counterparty: Option<String>,
    /// Free category label (display/grouping only; carries no money rule).
    pub category: Option<String>,
}

/// One signed change to one account.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Effect {
    pub account_id: String,
    pub delta: Money,
}

impl Transaction {
    /// Ledger effects of this transaction if it were posted (PRD §8.1).
    pub fn effects(&self) -> Result<Vec<Effect>, FinanceError> {
        let up = |account_id: &str, delta: Money| Effect {
            account_id: account_id.to_owned(),
            delta,
        };
        let a = self.amount;
        Ok(match self.kind {
            TxKind::Expense | TxKind::MoneyLent | TxKind::IouRepaymentPaid => {
                vec![up(&self.account_id, a.checked_neg()?)]
            }
            TxKind::Income
            | TxKind::MoneyBorrowed
            | TxKind::IouRepaymentReceived
            | TxKind::Refund
            | TxKind::BalanceAdjustment => vec![up(&self.account_id, a)],
            TxKind::Transfer => {
                let dest = self
                    .destination_account_id
                    .as_deref()
                    .ok_or(FinanceError::TransferNeedsDestination)?;
                vec![up(&self.account_id, a.checked_neg()?), up(dest, a)]
            }
            TxKind::LoanForgiven | TxKind::DebtForgiven => vec![],
        })
    }

    /// Validates shape and references against `accounts` (PRD §8.3).
    /// `for_posting` additionally rejects archived accounts (history may still reference them), unless no money moves.
    pub fn validate(&self, accounts: &[Account], for_posting: bool) -> Result<(), FinanceError> {
        if self.id.is_empty() || self.idempotency_key.is_empty() {
            return Err(FinanceError::EmptyIdentifier);
        }
        let amount_ok = match self.kind {
            TxKind::BalanceAdjustment => !self.amount.is_zero(),
            _ => self.amount.is_positive(),
        };
        if !amount_ok {
            return Err(FinanceError::InvalidAmount);
        }
        let find = |id: &str| -> Result<&Account, FinanceError> {
            let acc = accounts
                .iter()
                .find(|a| a.id == id)
                .ok_or(FinanceError::UnknownAccount)?;
            if acc.opening_balance.currency() != self.amount.currency() {
                return Err(FinanceError::CurrencyMismatch);
            }
            if for_posting && acc.archived && !self.kind.is_forgiven() {
                return Err(FinanceError::ArchivedAccount);
            }
            Ok(acc)
        };
        find(&self.account_id)?;
        let iou = matches!(
            self.kind,
            TxKind::MoneyLent
                | TxKind::MoneyBorrowed
                | TxKind::IouRepaymentReceived
                | TxKind::IouRepaymentPaid
                | TxKind::LoanForgiven
                | TxKind::DebtForgiven
        );
        match self.counterparty.as_deref() {
            Some(c) if !iou || c.trim().is_empty() => {
                return Err(FinanceError::InvalidCounterparty);
            }
            None if iou => return Err(FinanceError::InvalidCounterparty),
            _ => {}
        }
        match (self.kind, self.destination_account_id.as_deref()) {
            (TxKind::Transfer, None) => Err(FinanceError::TransferNeedsDestination),
            (TxKind::Transfer, Some(dest)) => {
                if dest == self.account_id {
                    return Err(FinanceError::TransferSameAccount);
                }
                find(dest).map(|_| ())
            }
            (_, Some(_)) => Err(FinanceError::UnexpectedDestination),
            (_, None) => Ok(()),
        }
    }
}
