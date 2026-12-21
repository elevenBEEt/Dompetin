//! One coherent snapshot for the Home / Owed / Stats screens, computed in a single call so the numbers on
//! every screen come from the same ledger state.

use std::collections::BTreeMap;

use crate::{
    Account, Currency, FinanceError, IouBalance, Money, Obligation, Period, PeriodKind,
    PeriodReport, SafeToSpend, Transaction, balances, eligible_total, iou_balances,
    period_containing, period_report, safe_to_spend, total_i_owe, total_owed_to_me,
};

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Dashboard {
    pub balances: BTreeMap<String, Money>,
    /// Sum of every non-archived account (eligible or not; credit cards count negative).
    pub total_balance: Money,
    pub safe: SafeToSpend,
    /// Period the Safe-to-Spend figure is for (Today / Week / Month).
    pub safe_period: Period,
    /// Calendar month containing today, for Home's income / spent and Stats.
    pub month: Period,
    pub month_report: PeriodReport,
    pub iou: Vec<IouBalance>,
    pub owed_to_me: Money,
    pub i_owe: Money,
    /// Total balance plus what others owe me ("incl. owed"); informational, never spendable.
    pub incl_owed: Money,
}

#[allow(clippy::too_many_arguments)]
pub fn build_dashboard(
    accounts: &[Account],
    txs: &[Transaction],
    obligations: &[Obligation],
    savings_reserve: Money,
    currency: Currency,
    today: i64,
    safe_kind: PeriodKind,
) -> Result<Dashboard, FinanceError> {
    let bals = balances(accounts, txs)?;
    let mut total = Money::new(0, currency);
    for a in accounts
        .iter()
        .filter(|a| !a.archived && a.opening_balance.currency() == currency)
    {
        total = total.checked_add(*bals.get(&a.id).ok_or(FinanceError::UnknownAccount)?)?;
    }
    let available = eligible_total(accounts, &bals, currency)?;
    let safe_period = period_containing(safe_kind, today)?;
    let iou = iou_balances(txs, currency)?;
    let owed_to_me = total_owed_to_me(&iou, currency)?;
    let i_owe = total_i_owe(&iou, currency)?;
    let safe = safe_to_spend(
        available,
        obligations,
        i_owe,
        savings_reserve,
        safe_period,
        today,
    )?;
    let month = period_containing(PeriodKind::Month, today)?;
    Ok(Dashboard {
        balances: bals,
        total_balance: total,
        safe,
        safe_period,
        month,
        month_report: period_report(txs, currency, month)?,
        i_owe,
        incl_owed: total.checked_add(owed_to_me)?,
        iou,
        owed_to_me,
    })
}
