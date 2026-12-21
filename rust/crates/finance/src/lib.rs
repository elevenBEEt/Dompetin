//! Dompetin finance engine. Pure and deterministic: no I/O, no clock, no database.
//!
//! Money is a checked `i64` count of minor units plus an explicit [`Currency`].
//! Binary floating point is never used for monetary values (PRD §8.3, §37.3).

mod error;
mod money;

pub use error::FinanceError;
pub use money::{Currency, Money};

/// Version of the engine crate, surfaced through the bridge for diagnostics.
pub const ENGINE_VERSION: &str = env!("CARGO_PKG_VERSION");
