//! UniFFI boundary. Converts between FFI records and `finance` types; contains no business logic.

use finance::{
    Account, AccountKind, Currency, FinanceError, Money, Obligation, Period, PeriodKind, PostPlan,
    Transaction, TxKind, TxStatus,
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
    #[error("invalid counterparty")]
    InvalidCounterparty,
    #[error("invalid date")]
    InvalidDate,
    #[error("invalid amount text")]
    InvalidAmountText,
    #[error("repayment exceeds the outstanding amount")]
    RepaymentExceedsOutstanding,
    #[error("the loan was already partly paid back or forgiven")]
    LoanAlreadySettled,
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
            FinanceError::InvalidCounterparty => EngineError::InvalidCounterparty,
            FinanceError::InvalidDate => EngineError::InvalidDate,
            FinanceError::InvalidAmountText => EngineError::InvalidAmountText,
            FinanceError::RepaymentExceedsOutstanding => EngineError::RepaymentExceedsOutstanding,
            FinanceError::LoanAlreadySettled => EngineError::LoanAlreadySettled,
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
    LoanForgiven,
    DebtForgiven,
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
    pub date: i64,
    pub counterparty: Option<String>,
    pub category: Option<String>,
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
            TxKindRecord::LoanForgiven => TxKind::LoanForgiven,
            TxKindRecord::DebtForgiven => TxKind::DebtForgiven,
        },
        amount: to_money(&r.amount)?,
        account_id: r.account_id.clone(),
        destination_account_id: r.destination_account_id.clone(),
        status: match r.status {
            TxStatusRecord::Pending => TxStatus::Pending,
            TxStatusRecord::Posted => TxStatus::Posted,
            TxStatusRecord::Voided => TxStatus::Voided,
        },
        date: r.date,
        counterparty: r.counterparty.clone(),
        category: r.category.clone(),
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

// ---------- M3b ----------

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum PeriodKindRecord {
    Today,
    Week,
    Month,
}

fn to_period_kind(k: PeriodKindRecord) -> PeriodKind {
    match k {
        PeriodKindRecord::Today => PeriodKind::Today,
        PeriodKindRecord::Week => PeriodKind::Week,
        PeriodKindRecord::Month => PeriodKind::Month,
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Record)]
pub struct PeriodRecord {
    pub start_day: i64,
    pub end_day: i64,
}

impl From<Period> for PeriodRecord {
    fn from(p: Period) -> Self {
        PeriodRecord {
            start_day: p.start,
            end_day: p.end,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ObligationRecord {
    pub id: String,
    pub amount: MoneyRecord,
    pub due_day: i64,
    pub paid: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SafeToSpendRecord {
    pub available: MoneyRecord,
    pub reserved_obligations: MoneyRecord,
    pub reserved_bills: MoneyRecord,
    pub reserved_debts: MoneyRecord,
    pub savings_reserve: MoneyRecord,
    pub safe: MoneyRecord,
    pub remaining_days: i64,
    pub daily: MoneyRecord,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct LabelledAmountRecord {
    pub label: String,
    pub amount: MoneyRecord,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct PeriodReportRecord {
    pub income: MoneyRecord,
    pub spent: MoneyRecord,
    pub net: MoneyRecord,
    pub lent: MoneyRecord,
    pub transferred: MoneyRecord,
    pub spending_by_category: Vec<LabelledAmountRecord>,
    pub income_by_category: Vec<LabelledAmountRecord>,
    pub entries: u32,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct IouBalanceRecord {
    pub counterparty: String,
    pub lent: MoneyRecord,
    pub repaid_to_me: MoneyRecord,
    pub borrowed: MoneyRecord,
    pub repaid_by_me: MoneyRecord,
    pub forgiven_by_me: MoneyRecord,
    pub forgiven_to_me: MoneyRecord,
    pub owed_to_me: MoneyRecord,
    pub i_owe: MoneyRecord,
    pub lent_status: IouStatusRecord,
    pub borrowed_status: IouStatusRecord,
    pub last_day: i64,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum IouStatusRecord {
    Outstanding,
    PartiallyRepaid,
    Settled,
}

fn iou_status(s: finance::IouStatus) -> IouStatusRecord {
    match s {
        finance::IouStatus::Outstanding => IouStatusRecord::Outstanding,
        finance::IouStatus::PartiallyRepaid => IouStatusRecord::PartiallyRepaid,
        finance::IouStatus::Settled => IouStatusRecord::Settled,
    }
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct RuleRecord {
    pub id: String,
    pub merchant_contains: String,
    pub category: String,
    pub enabled: bool,
}

/// The id of the rule that applies to `merchant`, if any (most specific pattern wins).
#[uniffi::export]
pub fn match_rule(rules: Vec<RuleRecord>, merchant: String) -> Option<String> {
    let rs: Vec<finance::Rule> = rules
        .into_iter()
        .map(|r| finance::Rule {
            id: r.id,
            merchant_contains: r.merchant_contains,
            category: r.category,
            enabled: r.enabled,
        })
        .collect();
    finance::match_rule(&rs, &merchant).map(|r| r.id.clone())
}

/// Rejects an IOU repayment or forgiven amount larger than what is outstanding with that person (PRD §7.3).
#[uniffi::export]
pub fn check_repayment(
    history: Vec<TransactionRecord>,
    new: TransactionRecord,
) -> Result<(), EngineError> {
    Ok(finance::check_repayment(&to_txs(&history)?, &to_tx(&new)?)?)
}

/// Rejects removing or shrinking a loan below what was already paid back or forgiven of it.
#[uniffi::export]
pub fn check_loan_change(
    before: Vec<TransactionRecord>,
    after: Vec<TransactionRecord>,
) -> Result<(), EngineError> {
    Ok(finance::check_loan_change(
        &to_txs(&before)?,
        &to_txs(&after)?,
    )?)
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct DashboardRecord {
    pub balances: Vec<BalanceRecord>,
    pub total_balance: MoneyRecord,
    pub safe: SafeToSpendRecord,
    pub safe_period: PeriodRecord,
    pub month: PeriodRecord,
    pub month_report: PeriodReportRecord,
    pub iou: Vec<IouBalanceRecord>,
    pub owed_to_me: MoneyRecord,
    pub i_owe: MoneyRecord,
    pub incl_owed: MoneyRecord,
    /// Safe-to-Spend as permille of the total balance, clamped to 0..=1000 (progress bar only).
    pub safe_share_permille: i64,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct QuickAddRecord {
    pub amount: MoneyRecord,
    pub note: String,
    pub is_income: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Record)]
pub struct ShareRecord {
    pub percent: i64,
    pub bar_permille: i64,
}

fn labelled(v: Vec<(String, Money)>) -> Vec<LabelledAmountRecord> {
    v.into_iter()
        .map(|(label, m)| LabelledAmountRecord {
            label,
            amount: to_record(m),
        })
        .collect()
}

fn to_obligation(r: &ObligationRecord) -> Result<Obligation, EngineError> {
    Ok(Obligation {
        id: r.id.clone(),
        amount: to_money(&r.amount)?,
        due_date: r.due_day,
        paid: r.paid,
    })
}

#[allow(clippy::too_many_arguments)] // mirrors one FFI call; bundling into a record would add no safety
/// Everything Home, Owed and Stats need, from one ledger snapshot. `today_day` is the user's local day number.
#[uniffi::export]
pub fn compute_dashboard(
    accounts: Vec<AccountRecord>,
    transactions: Vec<TransactionRecord>,
    obligations: Vec<ObligationRecord>,
    savings_reserve: MoneyRecord,
    currency_code: String,
    scale: u8,
    today_day: i64,
    safe_period: PeriodKindRecord,
) -> Result<DashboardRecord, EngineError> {
    let cur = Currency::new(&currency_code, scale)?;
    let obs = obligations
        .iter()
        .map(to_obligation)
        .collect::<Result<Vec<_>, _>>()?;
    let d = finance::build_dashboard(
        &to_accounts(&accounts)?,
        &to_txs(&transactions)?,
        &obs,
        to_money(&savings_reserve)?,
        cur,
        today_day,
        to_period_kind(safe_period),
    )?;
    let r = &d.month_report;
    Ok(DashboardRecord {
        safe_share_permille: finance::permille(d.safe.safe, d.total_balance)?,
        balances: d
            .balances
            .iter()
            .map(|(id, m)| BalanceRecord {
                account_id: id.clone(),
                balance: to_record(*m),
            })
            .collect(),
        total_balance: to_record(d.total_balance),
        safe: SafeToSpendRecord {
            available: to_record(d.safe.available),
            reserved_obligations: to_record(d.safe.reserved_obligations),
            reserved_bills: to_record(d.safe.reserved_bills),
            reserved_debts: to_record(d.safe.reserved_debts),
            savings_reserve: to_record(d.safe.savings_reserve),
            safe: to_record(d.safe.safe),
            remaining_days: d.safe.remaining_days,
            daily: to_record(d.safe.daily),
        },
        safe_period: d.safe_period.into(),
        month: d.month.into(),
        month_report: PeriodReportRecord {
            income: to_record(r.income),
            spent: to_record(r.spent),
            net: to_record(r.net),
            lent: to_record(r.lent),
            transferred: to_record(r.transferred),
            spending_by_category: labelled(r.spending_by_category.clone()),
            income_by_category: labelled(r.income_by_category.clone()),
            entries: u32::try_from(r.entries).unwrap_or(u32::MAX),
        },
        iou: d
            .iou
            .iter()
            .map(|b| IouBalanceRecord {
                counterparty: b.counterparty.clone(),
                lent: to_record(b.lent),
                repaid_to_me: to_record(b.repaid_to_me),
                borrowed: to_record(b.borrowed),
                repaid_by_me: to_record(b.repaid_by_me),
                forgiven_by_me: to_record(b.forgiven_by_me),
                forgiven_to_me: to_record(b.forgiven_to_me),
                owed_to_me: to_record(b.owed_to_me),
                i_owe: to_record(b.i_owe),
                lent_status: iou_status(b.lent_status()),
                borrowed_status: iou_status(b.borrowed_status()),
                last_day: b.last_date,
            })
            .collect(),
        owed_to_me: to_record(d.owed_to_me),
        i_owe: to_record(d.i_owe),
        incl_owed: to_record(d.incl_owed),
    })
}

fn report_record(r: &finance::PeriodReport) -> PeriodReportRecord {
    PeriodReportRecord {
        income: to_record(r.income),
        spent: to_record(r.spent),
        net: to_record(r.net),
        lent: to_record(r.lent),
        transferred: to_record(r.transferred),
        spending_by_category: labelled(r.spending_by_category.clone()),
        income_by_category: labelled(r.income_by_category.clone()),
        entries: u32::try_from(r.entries).unwrap_or(u32::MAX),
    }
}

/// Income, net spending, transfers and category totals for any inclusive day range (Stats period selector).
#[uniffi::export]
pub fn compute_period_report(
    transactions: Vec<TransactionRecord>,
    currency_code: String,
    scale: u8,
    period: PeriodRecord,
) -> Result<PeriodReportRecord, EngineError> {
    let cur = Currency::new(&currency_code, scale)?;
    let p = Period {
        start: period.start_day,
        end: period.end_day,
    };
    Ok(report_record(&finance::period_report(
        &to_txs(&transactions)?,
        cur,
        p,
    )?))
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FlowTotalsRecord {
    pub money_in: MoneyRecord,
    pub money_out: MoneyRecord,
    pub net: MoneyRecord,
}

/// Money in, out and net over the given entries (history summary).
#[uniffi::export]
pub fn compute_flow_totals(
    transactions: Vec<TransactionRecord>,
    currency_code: String,
    scale: u8,
) -> Result<FlowTotalsRecord, EngineError> {
    let cur = Currency::new(&currency_code, scale)?;
    let t = finance::flow_totals(&to_txs(&transactions)?, cur)?;
    Ok(FlowTotalsRecord {
        money_in: to_record(t.money_in),
        money_out: to_record(t.money_out),
        net: to_record(t.net),
    })
}

/// Average per day of `total` over `days` (≥ 1).
#[uniffi::export]
pub fn daily_average(total: MoneyRecord, days: i64) -> Result<MoneyRecord, EngineError> {
    Ok(to_record(finance::daily_average(to_money(&total)?, days)?))
}

/// Signed whole percent of `part` in `whole`; `None` when `whole` ≤ 0.
#[uniffi::export]
pub fn signed_percent(part: MoneyRecord, whole: MoneyRecord) -> Result<Option<i64>, EngineError> {
    Ok(finance::signed_percent(
        to_money(&part)?,
        to_money(&whole)?,
    )?)
}

/// `part` as permille of `whole`, clamped to 0..=1000 (progress bars).
#[uniffi::export]
pub fn ratio_permille(part: MoneyRecord, whole: MoneyRecord) -> Result<i64, EngineError> {
    Ok(finance::permille(to_money(&part)?, to_money(&whole)?)?)
}

/// Parses text like "kopi 25k" / "gaji 1,5 juta" (IDR only in v1).
#[uniffi::export]
pub fn parse_quick_add(
    text: String,
    currency_code: String,
    scale: u8,
) -> Result<QuickAddRecord, EngineError> {
    let q = finance::parse_quick_add(&text, Currency::new(&currency_code, scale)?)?;
    Ok(QuickAddRecord {
        amount: to_record(q.amount),
        note: q.note,
        is_income: q.kind == TxKind::Income,
    })
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum QuickProblemRecord {
    NoAmount,
    SmallAmount,
    TwoAmounts,
    NoPerson,
    UnclearLoan,
    NoAccount,
    SameAccount,
    Repayment,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct QuickEntryRecord {
    pub text: String,
    pub amount: Option<MoneyRecord>,
    pub note: String,
    pub kind: TxKindRecord,
    pub person: Option<String>,
    pub account: Option<u32>,
    pub to_account: Option<u32>,
    pub category_hint: Option<String>,
    pub problem: Option<QuickProblemRecord>,
}

/// Everything typed in the quick-add box (PRD §9). `account`/`to_account` index into `account_names`.
#[uniffi::export]
pub fn parse_quick_entries(
    text: String,
    account_names: Vec<String>,
    currency_code: String,
    scale: u8,
) -> Result<Vec<QuickEntryRecord>, EngineError> {
    use finance::QuickProblem as P;
    let index = |i: Option<usize>| i.and_then(|i| u32::try_from(i).ok());
    let entries =
        finance::parse_entries(&text, &account_names, Currency::new(&currency_code, scale)?);
    Ok(entries
        .into_iter()
        .map(|e| QuickEntryRecord {
            text: e.text,
            amount: e.amount.map(to_record),
            note: e.note,
            kind: match e.kind {
                TxKind::Income => TxKindRecord::Income,
                TxKind::Transfer => TxKindRecord::Transfer,
                TxKind::MoneyLent => TxKindRecord::MoneyLent,
                TxKind::MoneyBorrowed => TxKindRecord::MoneyBorrowed,
                _ => TxKindRecord::Expense, // the parser returns only these five
            },
            person: e.person,
            account: index(e.account),
            to_account: index(e.to_account),
            category_hint: e.category_hint.map(str::to_owned),
            problem: e.problem.map(|p| match p {
                P::NoAmount => QuickProblemRecord::NoAmount,
                P::SmallAmount => QuickProblemRecord::SmallAmount,
                P::TwoAmounts => QuickProblemRecord::TwoAmounts,
                P::NoPerson => QuickProblemRecord::NoPerson,
                P::UnclearLoan => QuickProblemRecord::UnclearLoan,
                P::NoAccount => QuickProblemRecord::NoAccount,
                P::SameAccount => QuickProblemRecord::SameAccount,
                P::Repayment => QuickProblemRecord::Repayment,
            }),
        })
        .collect())
}

#[uniffi::export]
pub fn format_money(amount: MoneyRecord) -> Result<String, EngineError> {
    Ok(finance::format_money(to_money(&amount)?))
}

#[uniffi::export]
pub fn format_compact(amount: MoneyRecord, indonesian: bool) -> Result<String, EngineError> {
    Ok(finance::format_compact(to_money(&amount)?, indonesian))
}

/// Percent (sums to 100) and relative bar width of each non-negative amount.
#[uniffi::export]
pub fn compute_shares(amounts: Vec<MoneyRecord>) -> Result<Vec<ShareRecord>, EngineError> {
    let ms = amounts
        .iter()
        .map(to_money)
        .collect::<Result<Vec<_>, _>>()?;
    Ok(finance::shares(&ms)?
        .into_iter()
        .map(|s| ShareRecord {
            percent: s.percent,
            bar_permille: s.bar_permille,
        })
        .collect())
}

/// Day number for a civil date (validated, leap-year aware).
#[uniffi::export]
pub fn day_from_date(year: i64, month: u32, day: u32) -> Result<i64, EngineError> {
    Ok(finance::days_from_civil(year, month, day)?)
}

/// `(year, month, day)` for a day number.
#[uniffi::export]
pub fn date_from_day(day: i64) -> Result<Vec<i64>, EngineError> {
    let (y, m, d) = finance::civil_from_days(day)?;
    Ok(vec![y, i64::from(m), i64::from(d)])
}

/// Next due day of a monthly bill (keeps the original day of month; clamps short months).
#[uniffi::export]
pub fn next_monthly_due(prev_due_day: i64, day_of_month: u32) -> Result<i64, EngineError> {
    Ok(finance::next_monthly_due(prev_due_day, day_of_month)?)
}

/// The period of the given kind that contains `today_day`.
#[uniffi::export]
pub fn period_for(kind: PeriodKindRecord, today_day: i64) -> Result<PeriodRecord, EngineError> {
    Ok(finance::period_containing(to_period_kind(kind), today_day)?.into())
}

// ---- Receipts -------------------------------------------------------------------------------

/// One OCR line with its bounding box in image pixels.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct OcrLineRecord {
    pub text: String,
    pub left: i32,
    pub top: i32,
    pub right: i32,
    pub bottom: i32,
}

/// A visual row of the receipt (OCR lines joined left to right).
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ReceiptRowRecord {
    pub text: String,
    pub left: i32,
    pub top: i32,
    pub right: i32,
    pub bottom: i32,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum TierRecord {
    Low,
    Medium,
    High,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum ReceiptWarningRecord {
    NoTotal,
    NoTotalLabel,
    TotalsDisagree,
    CashChangeMismatch,
    AmbiguousDate { text: String },
    NoDate,
    NoMerchant,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct TextFieldRecord {
    pub value: String,
    pub row: u32,
    pub tier: TierRecord,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct AmountFieldRecord {
    pub value: MoneyRecord,
    pub row: u32,
    pub tier: TierRecord,
}

/// `value` is an epoch day (days since 1970-01-01).
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct DayFieldRecord {
    pub value: i64,
    pub row: u32,
    pub tier: TierRecord,
}

/// Versioned extraction result (`parser_version` bumps when its meaning changes). Amounts are IDR.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ReceiptExtractRecord {
    pub parser_version: u32,
    pub rows: Vec<ReceiptRowRecord>,
    pub merchant: Option<TextFieldRecord>,
    pub total: Option<AmountFieldRecord>,
    pub date: Option<DayFieldRecord>,
    pub subtotal: Option<MoneyRecord>,
    pub tax: Option<MoneyRecord>,
    pub cash: Option<MoneyRecord>,
    pub change: Option<MoneyRecord>,
    pub category_hint: Option<String>,
    pub warnings: Vec<ReceiptWarningRecord>,
}

/// Which way a money-movement proof reads, and the fee the sender paid on top.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct MovementRecord {
    pub money_in: bool,
    pub fee: Option<MoneyRecord>,
    /// Cash taken out at a bank or ATM.
    pub withdrawal: bool,
    /// Cash paid into a bank.
    pub deposit: bool,
}

/// Whether a receipt's text (its stored visual rows) shows money moving rather than a purchase.
#[uniffi::export]
pub fn money_movement(rows: Vec<String>) -> Option<MovementRecord> {
    receipt::money_movement(&rows).map(|m| MovementRecord {
        money_in: m.flow == receipt::Flow::In,
        fee: m.fee.map(idr_record),
        withdrawal: m.cash == Some(receipt::Cash::Withdrawal),
        deposit: m.cash == Some(receipt::Cash::Deposit),
    })
}

fn tier_record(t: receipt::Tier) -> TierRecord {
    match t {
        receipt::Tier::Low => TierRecord::Low,
        receipt::Tier::Medium => TierRecord::Medium,
        receipt::Tier::High => TierRecord::High,
    }
}

fn row_index(r: usize) -> u32 {
    u32::try_from(r).unwrap_or(u32::MAX)
}

fn idr_record(minor: i64) -> MoneyRecord {
    to_record(Money::new(minor, Currency::IDR))
}

fn ocr_lines(lines: Vec<OcrLineRecord>) -> Vec<receipt::OcrLine> {
    lines
        .into_iter()
        .map(|l| receipt::OcrLine {
            text: l.text,
            left: l.left,
            top: l.top,
            right: l.right,
            bottom: l.bottom,
        })
        .collect()
}

/// Reads merchant, total and date from the OCR lines of a photo as it is and of its cleaned copy (empty if there is
/// none). Never fails: missing fields come back empty with warnings.
#[uniffi::export]
pub fn parse_receipt(
    original: Vec<OcrLineRecord>,
    cleaned: Vec<OcrLineRecord>,
) -> ReceiptExtractRecord {
    let e = receipt::parse_readings(&ocr_lines(original), &ocr_lines(cleaned));
    ReceiptExtractRecord {
        parser_version: receipt::PARSER_VERSION,
        rows: e
            .rows
            .into_iter()
            .map(|r| ReceiptRowRecord {
                text: r.text,
                left: r.left,
                top: r.top,
                right: r.right,
                bottom: r.bottom,
            })
            .collect(),
        merchant: e.merchant.map(|f| TextFieldRecord {
            value: f.value,
            row: row_index(f.row),
            tier: tier_record(f.tier),
        }),
        total: e.total.map(|f| AmountFieldRecord {
            value: idr_record(f.value),
            row: row_index(f.row),
            tier: tier_record(f.tier),
        }),
        date: e.date.map(|f| DayFieldRecord {
            value: f.value,
            row: row_index(f.row),
            tier: tier_record(f.tier),
        }),
        subtotal: e.subtotal.map(idr_record),
        tax: e.tax.map(idr_record),
        cash: e.cash.map(idr_record),
        change: e.change.map(idr_record),
        category_hint: e.category_hint,
        warnings: e
            .warnings
            .into_iter()
            .map(|w| match w {
                receipt::Warning::NoTotal => ReceiptWarningRecord::NoTotal,
                receipt::Warning::NoTotalLabel => ReceiptWarningRecord::NoTotalLabel,
                receipt::Warning::TotalsDisagree => ReceiptWarningRecord::TotalsDisagree,
                receipt::Warning::CashChangeMismatch => ReceiptWarningRecord::CashChangeMismatch,
                receipt::Warning::AmbiguousDate(text) => {
                    ReceiptWarningRecord::AmbiguousDate { text }
                }
                receipt::Warning::NoDate => ReceiptWarningRecord::NoDate,
                receipt::Warning::NoMerchant => ReceiptWarningRecord::NoMerchant,
            })
            .collect(),
    }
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
            date: 0,
            counterparty: matches!(
                kind,
                TxKindRecord::MoneyLent
                    | TxKindRecord::MoneyBorrowed
                    | TxKindRecord::IouRepaymentReceived
                    | TxKindRecord::IouRepaymentPaid
                    | TxKindRecord::LoanForgiven
                    | TxKindRecord::DebtForgiven
            )
            .then(|| "Budi".to_owned()),
            category: None,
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

    #[test]
    fn dashboard_and_helpers_cross_the_boundary() {
        let accounts = vec![acct("cash", 1_000_000, true)];
        let txs = vec![
            tx("1", TxKindRecord::Expense, 100_000, "cash", None),
            tx("2", TxKindRecord::MoneyLent, 50_000, "cash", None),
        ];
        let bills = vec![ObligationRecord {
            id: "b".into(),
            amount: idr(200_000),
            due_day: 5,
            paid: false,
        }];
        let d = compute_dashboard(
            accounts,
            txs,
            bills,
            idr(100_000),
            "IDR".into(),
            0,
            0,
            PeriodKindRecord::Month,
        );
        let d = d.unwrap_or_else(|e| unreachable!("{e:?}"));
        assert_eq!(d.safe.available.minor, 850_000);
        assert_eq!(d.safe.safe.minor, 550_000);
        assert_eq!(d.owed_to_me.minor, 50_000);
        assert_eq!(d.iou.len(), 1);
        assert_eq!(d.safe_share_permille, 647); // 550000 / 850000
        assert_eq!(d.month.start_day, 0);
        assert_eq!(d.month.end_day, 30); // January 1970
        let q = parse_quick_add("kopi 25k".into(), "IDR".into(), 0);
        assert_eq!(
            q.map(|q| (q.amount.minor, q.note, q.is_income)),
            Ok((25_000, "kopi".to_owned(), false))
        );
        assert_eq!(
            parse_quick_add("kopi".into(), "IDR".into(), 0).map(|_| ()),
            Err(EngineError::InvalidAmountText)
        );
        assert_eq!(format_money(idr(2_262_000)), Ok("Rp 2.262.000".to_owned()));
        assert_eq!(
            format_compact(idr(238_000), false),
            Ok("Rp 238k".to_owned())
        );
        assert_eq!(
            compute_shares(vec![idr(3), idr(1)]).map(|v| v.iter().map(|s| s.percent).sum::<i64>()),
            Ok(100)
        );
        assert_eq!(
            day_from_date(2026, 12, 21).and_then(date_from_day),
            Ok(vec![2026, 12, 21])
        );
        assert_eq!(day_from_date(2026, 2, 29), Err(EngineError::InvalidDate));
        assert_eq!(
            period_for(PeriodKindRecord::Today, 7),
            Ok(PeriodRecord {
                start_day: 7,
                end_day: 7
            })
        );
    }
    #[test]
    fn receipt_parse_crosses_the_boundary() {
        let line = |t: &str, left: i32, top: i32| OcrLineRecord {
            text: t.into(),
            left,
            top,
            right: left.saturating_add(300),
            bottom: top.saturating_add(30),
        };
        let r = parse_receipt(
            vec![
                line("TOKO CONTOH", 0, 0),
                line("2026-08-12 10:15", 0, 40),
                line("TOTAL", 0, 80),
                line("25.000", 400, 82),
            ],
            vec![],
        );
        assert_eq!(r.parser_version, 8);
        assert_eq!(r.merchant.map(|m| m.value).as_deref(), Some("Toko Contoh"));
        assert_eq!(r.total.map(|t| t.value), Some(idr(25_000)));
        assert!(r.date.is_some());
    }

    #[test]
    fn money_movement_crosses_the_boundary() {
        let rows = |t: &str| t.lines().map(str::to_string).collect::<Vec<_>>();
        let m = money_movement(rows("Transfer Berhasil\nBiaya Admin  Rp 2.500"));
        assert_eq!(
            m.map(|m| (m.money_in, m.fee.map(|f| f.minor), m.withdrawal)),
            Some((false, Some(2_500), false))
        );
        assert_eq!(money_movement(rows("TOKO CONTOH\nTOTAL 25.000")), None);
    }
}
