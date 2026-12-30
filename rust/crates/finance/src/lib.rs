//! Dompetin finance engine. Pure and deterministic: no I/O, no clock, no database.
//!
//! Money is a checked `i64` count of minor units plus an explicit [`Currency`].
//! Binary floating point is never used for monetary values (PRD §8.3, §37.3).

mod account;
mod calendar;
mod dashboard;
mod error;
mod format;
mod iou;
mod ledger;
mod money;
mod quickadd;
mod quickentry;
mod rules;
mod safe;
mod split;
mod stats;
mod transaction;

pub use account::{Account, AccountKind};
pub use calendar::{
    CardCycle, Period, PeriodKind, card_cycle, civil_from_days, days_from_civil, days_in_month,
    is_leap, next_monthly_due, period_containing, remaining_days,
};
pub use dashboard::{Dashboard, build_dashboard};
pub use error::FinanceError;
pub use format::{format_compact, format_money};
pub use iou::{
    IouBalance, IouStatus, check_loan_change, check_repayment, iou_balances, total_i_owe,
    total_owed_to_me,
};
pub use ledger::{
    FlowTotals, Ledger, PeriodReport, PostPlan, balances, eligible_total, flow_totals,
    net_spending, period_report, plan_post,
};
pub use money::{Currency, Money};
pub use quickadd::{QuickAdd, parse_quick_add};
pub use quickentry::{QuickEntry, QuickProblem, parse_entries};
pub use rules::{Rule, match_rule};
pub use safe::{Obligation, SafeToSpend, safe_to_spend};
pub use split::{allocate, validate_parts};
pub use stats::{Share, daily_average, permille, shares, signed_percent};
pub use transaction::{Effect, Transaction, TxKind, TxStatus};

/// Version of the engine crate, surfaced through the bridge for diagnostics.
pub const ENGINE_VERSION: &str = env!("CARGO_PKG_VERSION");
