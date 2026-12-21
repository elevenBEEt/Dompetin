use crate::Money;

/// Account types (PRD §12.1).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum AccountKind {
    Cash,
    Bank,
    EWallet,
    Savings,
    CreditCard,
    Other,
}

/// A place money is held. Its currency is the currency of `opening_balance`.
/// The balance is never stored here: it is derived from the ledger (ADR 0006).
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Account {
    pub id: String,
    pub kind: AccountKind,
    pub opening_balance: Money,
    pub include_in_safe_to_spend: bool,
    pub archived: bool,
}
