//! UniFFI boundary. Converts between FFI records and `finance` types; contains no business logic.

use finance::{
    Account, AccountKind, Currency, FinanceError, Money, PostPlan, Transaction, TxKind, TxStatus,
};

uniffi::setup_scaffolding!();

/// Amount in minor units with explicit currency (mirrors `finance::Money`).
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct MoneyRecord {
    pub minor: i64,
    pub currency_code: String,
    pub scale: u8,
}

/// Mirrors `finance::FinanceError` one-to-one so Kotlin can branch on the exact reason.
#[derive(Debug, Clone, PartialEq, Eq, thiserror::Error, uniffi::Error)]
pub enum EngineError {
    #[error("invalid currency code")]
    InvalidCurrency,
    #[error("currency mismatch")]
    CurrencyMismatch,
    #[error("amount overflow")]
    Overflow,
    #[error("division by zero")]
    DivisionByZero,
    #[error("invalid amount")]
    InvalidAmount,
    #[error("empty identifier")]
    EmptyIdentifier,
    #[error("unknown account")]
    UnknownAccount,
    #[error("duplicate account")]
    DuplicateAccount,
    #[error("account is archived")]
    ArchivedAccount,
    #[error("transfer needs a destination")]
    TransferNeedsDestination,
    #[error("transfer source and destination must differ")]
    TransferSameAccount,
    #[error("destination only allowed on transfers")]
    UnexpectedDestination,
    #[error("duplicate transaction id")]
    DuplicateTransaction,
    #[error("idempotency key reused with different content")]
    IdempotencyConflict,
    #[error("unknown transaction")]
    UnknownTransaction,
}

impl From<FinanceError> for EngineError {
    fn from(e: FinanceError) -> Self {
        match e {
            FinanceError::InvalidCurrency => EngineError::InvalidCurrency,
            FinanceError::CurrencyMismatch => EngineError::CurrencyMismatch,
            FinanceError::Overflow => EngineError::Overflow,
            FinanceError::DivisionByZero => EngineError::DivisionByZero,
            FinanceError::InvalidAmount => EngineError::InvalidAmount,
            FinanceError::EmptyIdentifier => EngineError::EmptyIdentifier,
            FinanceError::UnknownAccount => EngineError::UnknownAccount,
            FinanceError::DuplicateAccount => EngineError::DuplicateAccount,
            FinanceError::ArchivedAccount => EngineError::ArchivedAccount,
            FinanceError::TransferNeedsDestination => EngineError::TransferNeedsDestination,
            FinanceError::TransferSameAccount => EngineError::TransferSameAccount,
            FinanceError::UnexpectedDestination => EngineError::UnexpectedDestination,
            FinanceError::DuplicateTransaction => EngineError::DuplicateTransaction,
            FinanceError::IdempotencyConflict => EngineError::IdempotencyConflict,
            FinanceError::UnknownTransaction => EngineError::UnknownTransaction,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum AccountKindRecord {
    Cash,
    Bank,
    EWallet,
    Savings,
    CreditCard,
    Other,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct AccountRecord {
    pub id: String,
    pub kind: AccountKindRecord,
    pub opening_balance: MoneyRecord,
    pub include_in_safe_to_spend: bool,
    pub archived: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum TxKindRecord {
    Expense,
    Income,
    Transfer,
    MoneyLent,
    MoneyBorrowed,
    IouRepaymentReceived,
    IouRepaymentPaid,
    Refund,
    BalanceAdjustment,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum TxStatusRecord {
    Pending,
    Posted,
    Voided,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TransactionRecord {
    pub id: String,
    pub idempotency_key: String,
    pub kind: TxKindRecord,
    pub amount: MoneyRecord,
    pub account_id: String,
    pub destination_account_id: Option<String>,
    pub status: TxStatusRecord,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct BalanceRecord {
    pub account_id: String,
    pub balance: MoneyRecord,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum PostPlanRecord {
    Insert,
    AlreadyPosted,
}

fn to_money(r: &MoneyRecord) -> Result<Money, EngineError> {
    Ok(Money::new(
        r.minor,
        Currency::new(&r.currency_code, r.scale)?,
    ))
}

fn to_record(m: Money) -> MoneyRecord {
    MoneyRecord {
        minor: m.minor(),
        currency_code: m.currency().code().to_owned(),
        scale: m.currency().scale(),
    }
}

/// Engine version string, for diagnostics and the build-integrity check.
#[uniffi::export]
pub fn engine_version() -> String {
    finance::ENGINE_VERSION.to_owned()
}

/// Checked addition of two amounts of the same currency.
#[uniffi::export]
pub fn add_money(a: MoneyRecord, b: MoneyRecord) -> Result<MoneyRecord, EngineError> {
    Ok(to_record(to_money(&a)?.checked_add(to_money(&b)?)?))
}

/// Checked subtraction (`a - b`); a negative result is returned, never clamped.
#[uniffi::export]
pub fn subtract_money(a: MoneyRecord, b: MoneyRecord) -> Result<MoneyRecord, EngineError> {
    Ok(to_record(to_money(&a)?.checked_sub(to_money(&b)?)?))
}

fn to_account(r: &AccountRecord) -> Result<Account, EngineError> {
    Ok(Account {
        id: r.id.clone(),
        kind: match r.kind {
            AccountKindRecord::Cash => AccountKind::Cash,
            AccountKindRecord::Bank => AccountKind::Bank,
            AccountKindRecord::EWallet => AccountKind::EWallet,
            AccountKindRecord::Savings => AccountKind::Savings,
            AccountKindRecord::CreditCard => AccountKind::CreditCard,
            AccountKindRecord::Other => AccountKind::Other,
        },
        opening_balance: to_money(&r.opening_balance)?,
        include_in_safe_to_spend: r.include_in_safe_to_spend,
        archived: r.archived,
    })
}

fn to_tx(r: &TransactionRecord) -> Result<Transaction, EngineError> {
    Ok(Transaction {
        id: r.id.clone(),
        idempotency_key: r.idempotency_key.clone(),
        kind: match r.kind {
            TxKindRecord::Expense => TxKind::Expense,
            TxKindRecord::Income => TxKind::Income,
            TxKindRecord::Transfer => TxKind::Transfer,
            TxKindRecord::MoneyLent => TxKind::MoneyLent,
            TxKindRecord::MoneyBorrowed => TxKind::MoneyBorrowed,
            TxKindRecord::IouRepaymentReceived => TxKind::IouRepaymentReceived,
            TxKindRecord::IouRepaymentPaid => TxKind::IouRepaymentPaid,
            TxKindRecord::Refund => TxKind::Refund,
            TxKindRecord::BalanceAdjustment => TxKind::BalanceAdjustment,
        },
        amount: to_money(&r.amount)?,
        account_id: r.account_id.clone(),
        destination_account_id: r.destination_account_id.clone(),
        status: match r.status {
            TxStatusRecord::Pending => TxStatus::Pending,
            TxStatusRecord::Posted => TxStatus::Posted,
            TxStatusRecord::Voided => TxStatus::Voided,
        },
    })
}

fn to_accounts(rs: &[AccountRecord]) -> Result<Vec<Account>, EngineError> {
    rs.iter().map(to_account).collect()
}

fn to_txs(rs: &[TransactionRecord]) -> Result<Vec<Transaction>, EngineError> {
    rs.iter().map(to_tx).collect()
}

/// Checks a transaction for posting (PRD §8.3): amount, accounts, currency, transfer shape, archived.
#[uniffi::export]
pub fn validate_transaction(
    accounts: Vec<AccountRecord>,
    tx: TransactionRecord,
) -> Result<(), EngineError> {
    Ok(to_tx(&tx)?.validate(&to_accounts(&accounts)?, true)?)
}

/// Decides how to store `new`, given the stored row with the same idempotency key (if any).
/// Call inside the same database transaction as the lookup and the insert.
#[uniffi::export]
pub fn plan_post(
    accounts: Vec<AccountRecord>,
    existing_with_same_key: Option<TransactionRecord>,
    new: TransactionRecord,
) -> Result<PostPlanRecord, EngineError> {
    let existing = existing_with_same_key.as_ref().map(to_tx).transpose()?;
    Ok(
        match finance::plan_post(&to_accounts(&accounts)?, existing.as_ref(), &to_tx(&new)?)? {
            PostPlan::Insert => PostPlanRecord::Insert,
            PostPlan::AlreadyPosted => PostPlanRecord::AlreadyPosted,
        },
    )
}

/// Balance of every account derived from the ledger (opening + posted effects). Sorted by account id.
#[uniffi::export]
pub fn compute_balances(
    accounts: Vec<AccountRecord>,
    transactions: Vec<TransactionRecord>,
) -> Result<Vec<BalanceRecord>, EngineError> {
    let balances = finance::balances(&to_accounts(&accounts)?, &to_txs(&transactions)?)?;
    Ok(balances
        .into_iter()
        .map(|(account_id, m)| BalanceRecord {
            account_id,
            balance: to_record(m),
        })
        .collect())
}

/// Sum of balances of accounts counted toward Safe-to-Spend, in the given currency.
#[uniffi::export]
pub fn compute_eligible_total(
    accounts: Vec<AccountRecord>,
    transactions: Vec<TransactionRecord>,
    currency_code: String,
    scale: u8,
) -> Result<MoneyRecord, EngineError> {
    let accs = to_accounts(&accounts)?;
    let bals = finance::balances(&accs, &to_txs(&transactions)?)?;
    let cur = Currency::new(&currency_code, scale)?;
    Ok(to_record(finance::eligible_total(&accs, &bals, cur)?))
}

/// Net spending (expenses minus refunds) in the given currency; may be negative.
#[uniffi::export]
pub fn compute_net_spending(
    transactions: Vec<TransactionRecord>,
    currency_code: String,
    scale: u8,
) -> Result<MoneyRecord, EngineError> {
    let cur = Currency::new(&currency_code, scale)?;
    Ok(to_record(finance::net_spending(
        &to_txs(&transactions)?,
        cur,
    )?))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn idr(n: i64) -> MoneyRecord {
        MoneyRecord {
            minor: n,
            currency_code: "IDR".into(),
            scale: 0,
        }
    }

    #[test]
    fn round_trips_through_records() {
        assert_eq!(add_money(idr(2), idr(3)), Ok(idr(5)));
        assert_eq!(subtract_money(idr(2), idr(3)), Ok(idr(-1)));
    }

    #[test]
    fn maps_errors() {
        assert_eq!(add_money(idr(i64::MAX), idr(1)), Err(EngineError::Overflow));
        let usd = MoneyRecord {
            minor: 1,
            currency_code: "USD".into(),
            scale: 2,
        };
        assert_eq!(add_money(idr(1), usd), Err(EngineError::CurrencyMismatch));
        let bad = MoneyRecord {
            minor: 1,
            currency_code: "xx".into(),
            scale: 0,
        };
        assert_eq!(add_money(bad, idr(1)), Err(EngineError::InvalidCurrency));
    }

    #[test]
    fn exposes_version() {
        assert!(!engine_version().is_empty());
    }

    fn acct(id: &str, opening: i64, eligible: bool) -> AccountRecord {
        AccountRecord {
            id: id.into(),
            kind: AccountKindRecord::Cash,
            opening_balance: idr(opening),
            include_in_safe_to_spend: eligible,
            archived: false,
        }
    }

    fn tx(
        id: &str,
        kind: TxKindRecord,
        amount: i64,
        from: &str,
        to: Option<&str>,
    ) -> TransactionRecord {
        TransactionRecord {
            id: id.into(),
            idempotency_key: format!("key-{id}"),
            kind,
            amount: idr(amount),
            account_id: from.into(),
            destination_account_id: to.map(str::to_owned),
            status: TxStatusRecord::Posted,
        }
    }

    #[test]
    fn ledger_calls_round_trip_through_records() {
        let accounts = vec![
            acct("cash", 1_000, true),
            acct("wallet", 0, true),
            acct("sav", 500, false),
        ];
        let txs = vec![
            tx("1", TxKindRecord::Expense, 100, "cash", None),
            tx("2", TxKindRecord::Transfer, 300, "cash", Some("wallet")),
            tx("3", TxKindRecord::Refund, 40, "cash", None),
        ];
        let b = compute_balances(accounts.clone(), txs.clone());
        let b = b.unwrap_or_default();
        let get = |id: &str| {
            b.iter()
                .find(|r| r.account_id == id)
                .map(|r| r.balance.minor)
        };
        assert_eq!(get("cash"), Some(640));
        assert_eq!(get("wallet"), Some(300));
        assert_eq!(get("sav"), Some(500));
        assert_eq!(
            compute_eligible_total(accounts.clone(), txs.clone(), "IDR".into(), 0).map(|m| m.minor),
            Ok(940)
        );
        assert_eq!(
            compute_net_spending(txs, "IDR".into(), 0).map(|m| m.minor),
            Ok(60)
        );
    }

    #[test]
    fn validation_and_idempotency_cross_the_boundary() {
        let accounts = vec![acct("cash", 0, true)];
        let t = tx("1", TxKindRecord::Expense, 5, "cash", None);
        assert_eq!(validate_transaction(accounts.clone(), t.clone()), Ok(()));
        assert_eq!(
            plan_post(accounts.clone(), None, t.clone()),
            Ok(PostPlanRecord::Insert)
        );
        assert_eq!(
            plan_post(accounts.clone(), Some(t.clone()), t.clone()),
            Ok(PostPlanRecord::AlreadyPosted)
        );
        let mut changed = t.clone();
        changed.amount = idr(6);
        assert_eq!(
            plan_post(accounts.clone(), Some(t.clone()), changed),
            Err(EngineError::IdempotencyConflict)
        );
        let bad = tx("2", TxKindRecord::Transfer, 5, "cash", Some("cash"));
        assert_eq!(
            validate_transaction(accounts, bad),
            Err(EngineError::TransferSameAccount)
        );
    }
}
