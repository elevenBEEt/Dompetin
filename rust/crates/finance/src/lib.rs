//! Dompetin finance engine. Pure and deterministic: no I/O, no clock, no database.
//!
//! Money is a checked `i64` count of minor units plus an explicit [`Currency`].
//! Binary floating point is never used for monetary values (PRD §8.3, §37.3).

mod account;
mod error;
mod ledger;
mod money;
mod transaction;

pub use account::{Account, AccountKind};
pub use error::FinanceError;
pub use ledger::{Ledger, PostPlan, balances, eligible_total, net_spending, plan_post};
pub use money::{Currency, Money};
pub use transaction::{Effect, Transaction, TxKind, TxStatus};

/// Version of the engine crate, surfaced through the bridge for diagnostics.
pub const ENGINE_VERSION: &str = env!("CARGO_PKG_VERSION");
