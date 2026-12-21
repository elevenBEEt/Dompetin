#![allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::panic,
    clippy::arithmetic_side_effects
)]

use finance::*;
use proptest::prelude::*;

fn idr(n: i64) -> Money {
    Money::new(n, Currency::IDR)
}

fn acct(id: &str, kind: AccountKind, opening: i64, eligible: bool) -> Account {
    Account {
        id: id.into(),
        kind,
        opening_balance: idr(opening),
        include_in_safe_to_spend: eligible,
        archived: false,
    }
}

fn accounts() -> Vec<Account> {
    vec![
        acct("cash", AccountKind::Cash, 1_000_000, true),
        acct("bank", AccountKind::Bank, 5_000_000, true),
        acct("wallet", AccountKind::EWallet, 0, true),
        acct("savings", AccountKind::Savings, 2_000_000, false),
    ]
}

fn tx(n: u32, kind: TxKind, amount: i64, from: &str, to: Option<&str>) -> Transaction {
    Transaction {
        id: format!("t{n}"),
        idempotency_key: format!("k{n}"),
        kind,
        amount: idr(amount),
        account_id: from.into(),
        destination_account_id: to.map(str::to_owned),
        status: TxStatus::Posted,
    }
}

fn bal(l: &Ledger, id: &str) -> i64 {
    l.balances().unwrap()[id].minor()
}

#[test]
fn each_type_has_the_effect_in_prd_8_1() {
    let mut l = Ledger::new(accounts()).unwrap();
    let cases = [
        (TxKind::Expense, -100),
        (TxKind::Income, 100),
        (TxKind::MoneyLent, -100),
        (TxKind::MoneyBorrowed, 100),
        (TxKind::IouRepaymentReceived, 100),
        (TxKind::IouRepaymentPaid, -100),
        (TxKind::Refund, 100),
    ];
    let mut expected = 1_000_000;
    for (i, (kind, delta)) in cases.into_iter().enumerate() {
        l.post(tx(i as u32, kind, 100, "cash", None)).unwrap();
        expected += delta;
        assert_eq!(bal(&l, "cash"), expected, "{kind:?}");
    }
    l.post(tx(99, TxKind::BalanceAdjustment, -250, "cash", None))
        .unwrap();
    assert_eq!(bal(&l, "cash"), expected - 250);
}

#[test]
fn transfer_moves_money_and_is_never_spending() {
    let mut l = Ledger::new(accounts()).unwrap();
    let before = eligible_total(&accounts(), &l.balances().unwrap(), Currency::IDR).unwrap();
    l.post(tx(1, TxKind::Transfer, 100_000, "cash", Some("wallet")))
        .unwrap();
    assert_eq!(bal(&l, "cash"), 900_000);
    assert_eq!(bal(&l, "wallet"), 100_000);
    let after = eligible_total(&accounts(), &l.balances().unwrap(), Currency::IDR).unwrap();
    assert_eq!(
        before, after,
        "eligible -> eligible transfer is exactly net-zero"
    );
    assert_eq!(
        net_spending(l.transactions(), Currency::IDR).unwrap(),
        idr(0)
    );
}

#[test]
fn transfer_to_excluded_account_changes_eligible_total_visibly() {
    let mut l = Ledger::new(accounts()).unwrap();
    l.post(tx(1, TxKind::Transfer, 300_000, "bank", Some("savings")))
        .unwrap();
    let total = eligible_total(&accounts(), &l.balances().unwrap(), Currency::IDR).unwrap();
    assert_eq!(total, idr(1_000_000 + 5_000_000 - 300_000));
    assert_eq!(
        net_spending(l.transactions(), Currency::IDR).unwrap(),
        idr(0)
    );
}

#[test]
fn spending_is_expense_minus_refund_and_may_go_negative() {
    let mut l = Ledger::new(accounts()).unwrap();
    l.post(tx(1, TxKind::Expense, 50_000, "cash", None))
        .unwrap();
    l.post(tx(2, TxKind::Income, 900_000, "cash", None))
        .unwrap();
    l.post(tx(3, TxKind::MoneyLent, 70_000, "cash", None))
        .unwrap();
    assert_eq!(
        net_spending(l.transactions(), Currency::IDR).unwrap(),
        idr(50_000)
    );
    l.post(tx(4, TxKind::Refund, 80_000, "cash", None)).unwrap();
    assert_eq!(
        net_spending(l.transactions(), Currency::IDR).unwrap(),
        idr(-30_000)
    );
}

#[test]
fn drafts_and_voided_transactions_never_affect_balances() {
    let mut l = Ledger::new(accounts()).unwrap();
    let before = l.balances().unwrap();
    // A pending draft handed straight to the pure function:
    let mut draft = tx(1, TxKind::Expense, 10_000, "cash", None);
    draft.status = TxStatus::Pending;
    assert_eq!(balances(&accounts(), &[draft]).unwrap(), before);
    // Posted then voided returns to the starting point.
    l.post(tx(2, TxKind::Expense, 10_000, "cash", None))
        .unwrap();
    assert_ne!(l.balances().unwrap(), before);
    assert_eq!(l.void("t2"), Ok(true));
    assert_eq!(l.void("t2"), Ok(false));
    assert_eq!(l.balances().unwrap(), before);
    assert_eq!(
        net_spending(l.transactions(), Currency::IDR).unwrap(),
        idr(0)
    );
    assert_eq!(l.void("nope"), Err(FinanceError::UnknownTransaction));
}

#[test]
fn posting_is_idempotent_and_detects_key_reuse() {
    let mut l = Ledger::new(accounts()).unwrap();
    let t = tx(1, TxKind::Expense, 10_000, "cash", None);
    assert_eq!(l.post(t.clone()), Ok(PostPlan::Insert));
    let once = l.balances().unwrap();
    assert_eq!(l.post(t.clone()), Ok(PostPlan::AlreadyPosted));
    assert_eq!(l.post(t.clone()), Ok(PostPlan::AlreadyPosted));
    assert_eq!(l.balances().unwrap(), once);
    assert_eq!(l.transactions().len(), 1);
    // Same key, different amount: refused, state unchanged.
    let mut other = t.clone();
    other.amount = idr(99);
    assert_eq!(l.post(other), Err(FinanceError::IdempotencyConflict));
    assert_eq!(l.balances().unwrap(), once);
    // Same id, different key: refused.
    let mut dup = tx(2, TxKind::Expense, 1, "cash", None);
    dup.id = "t1".into();
    assert_eq!(l.post(dup), Err(FinanceError::DuplicateTransaction));
    // A voided transaction's key cannot be replayed to resurrect it.
    l.void("t1").unwrap();
    assert_eq!(l.post(t), Err(FinanceError::IdempotencyConflict));
}

#[test]
fn validation_rules_prd_8_3() {
    let mut l = Ledger::new(accounts()).unwrap();
    let mut n = 0;
    let mut p = |kind, amount, from: &str, to: Option<&str>| {
        n += 1;
        l.post(tx(n, kind, amount, from, to))
    };
    assert_eq!(
        p(TxKind::Expense, 0, "cash", None),
        Err(FinanceError::InvalidAmount)
    );
    assert_eq!(
        p(TxKind::Expense, -5, "cash", None),
        Err(FinanceError::InvalidAmount)
    );
    assert_eq!(
        p(TxKind::BalanceAdjustment, 0, "cash", None),
        Err(FinanceError::InvalidAmount)
    );
    assert_eq!(
        p(TxKind::Expense, 5, "ghost", None),
        Err(FinanceError::UnknownAccount)
    );
    assert_eq!(
        p(TxKind::Transfer, 5, "cash", None),
        Err(FinanceError::TransferNeedsDestination)
    );
    assert_eq!(
        p(TxKind::Transfer, 5, "cash", Some("cash")),
        Err(FinanceError::TransferSameAccount)
    );
    assert_eq!(
        p(TxKind::Transfer, 5, "cash", Some("ghost")),
        Err(FinanceError::UnknownAccount)
    );
    assert_eq!(
        p(TxKind::Expense, 5, "cash", Some("bank")),
        Err(FinanceError::UnexpectedDestination)
    );
    assert!(
        l.transactions().is_empty(),
        "failed posts leave nothing behind"
    );
}

#[test]
fn currency_must_match_the_accounts() {
    let usd = Currency::new("USD", 2).unwrap();
    let mut l = Ledger::new(accounts()).unwrap();
    let mut t = tx(1, TxKind::Expense, 5, "cash", None);
    t.amount = Money::new(5, usd);
    assert_eq!(l.post(t), Err(FinanceError::CurrencyMismatch));
    let mixed = vec![
        acct("cash", AccountKind::Cash, 0, true),
        Account {
            opening_balance: Money::new(0, usd),
            ..acct("usd", AccountKind::Bank, 0, true)
        },
    ];
    let mut l = Ledger::new(mixed).unwrap();
    assert_eq!(
        l.post(tx(1, TxKind::Transfer, 5, "cash", Some("usd"))),
        Err(FinanceError::CurrencyMismatch)
    );
}

#[test]
fn archived_accounts_reject_new_postings_but_keep_history() {
    let mut accs = accounts();
    let mut l = Ledger::new(accs.clone()).unwrap();
    l.post(tx(1, TxKind::Expense, 10, "cash", None)).unwrap();
    accs[0].archived = true;
    let mut l2 = Ledger::new(accs.clone()).unwrap();
    assert_eq!(
        l2.post(tx(2, TxKind::Expense, 10, "cash", None)),
        Err(FinanceError::ArchivedAccount)
    );
    // History is still counted when recomputing.
    let hist = balances(&accs, l.transactions()).unwrap();
    assert_eq!(hist["cash"], idr(999_990));
    // ...but an archived account is not eligible for Safe-to-Spend.
    let total = eligible_total(&accs, &hist, Currency::IDR).unwrap();
    assert_eq!(total, idr(5_000_000));
}

#[test]
fn overflow_is_an_error_and_leaves_the_ledger_untouched() {
    let mut l = Ledger::new(vec![acct("a", AccountKind::Cash, i64::MAX - 5, true)]).unwrap();
    let before = l.balances().unwrap();
    assert_eq!(
        l.post(tx(1, TxKind::Income, 10, "a", None)),
        Err(FinanceError::Overflow)
    );
    assert_eq!(l.balances().unwrap(), before);
    assert!(l.transactions().is_empty());
}

#[test]
fn replace_is_atomic_both_ways() {
    let mut l = Ledger::new(accounts()).unwrap();
    l.post(tx(1, TxKind::Transfer, 100_000, "cash", Some("wallet")))
        .unwrap();
    // Valid edit: both sides of the transfer follow.
    l.replace(
        "t1",
        tx(2, TxKind::Transfer, 40_000, "cash", Some("wallet")),
    )
    .unwrap();
    assert_eq!((bal(&l, "cash"), bal(&l, "wallet")), (960_000, 40_000));
    // Invalid edit (unknown destination): original untouched.
    let snapshot = l.balances().unwrap();
    assert_eq!(
        l.replace("t2", tx(3, TxKind::Transfer, 1, "cash", Some("ghost"))),
        Err(FinanceError::UnknownAccount)
    );
    assert_eq!(l.balances().unwrap(), snapshot);
    assert_eq!(
        l.transactions()
            .iter()
            .filter(|t| t.status == TxStatus::Posted)
            .count(),
        1
    );
}

#[test]
fn duplicate_accounts_are_rejected() {
    let dup = vec![
        acct("a", AccountKind::Cash, 0, true),
        acct("a", AccountKind::Bank, 0, true),
    ];
    assert!(matches!(
        Ledger::new(dup),
        Err(FinanceError::DuplicateAccount)
    ));
}

// ---- property tests -------------------------------------------------------

fn arb_kind() -> impl Strategy<Value = TxKind> {
    prop_oneof![
        Just(TxKind::Expense),
        Just(TxKind::Income),
        Just(TxKind::Transfer),
        Just(TxKind::MoneyLent),
        Just(TxKind::MoneyBorrowed),
        Just(TxKind::IouRepaymentReceived),
        Just(TxKind::IouRepaymentPaid),
        Just(TxKind::Refund),
        Just(TxKind::BalanceAdjustment),
    ]
}

fn arb_tx() -> impl Strategy<Value = (TxKind, i64, usize, usize)> {
    (arb_kind(), 1i64..5_000_000, 0usize..4, 0usize..4)
}

const IDS: [&str; 4] = ["cash", "bank", "wallet", "savings"];

fn build(raw: &[(TxKind, i64, usize, usize)]) -> Vec<Transaction> {
    raw.iter()
        .enumerate()
        .map(|(i, (kind, amount, a, b))| {
            let to = (*kind == TxKind::Transfer).then(|| IDS[*b]);
            let amount = if *kind == TxKind::BalanceAdjustment && i % 2 == 0 {
                -amount
            } else {
                *amount
            };
            tx(i as u32, *kind, amount, IDS[*a], to)
        })
        .collect()
}

proptest! {
    /// Money is conserved: total of all balances = total openings + external flows.
    /// Transfers (and nothing else) are net-zero across the whole ledger.
    #[test]
    fn conservation(raw in proptest::collection::vec(arb_tx(), 0..60)) {
        let mut l = Ledger::new(accounts()).unwrap();
        let mut external: i64 = 0;
        for t in build(&raw) {
            let ok = l.post(t.clone()).is_ok();
            if ok {
                external += match t.kind {
                    TxKind::Expense | TxKind::MoneyLent | TxKind::IouRepaymentPaid => -t.amount.minor(),
                    TxKind::Transfer => 0,
                    _ => t.amount.minor(),
                };
            }
        }
        let total: i64 = l.balances().unwrap().values().map(|m| m.minor()).sum();
        prop_assert_eq!(total, 8_000_000 + external);
    }

    /// Posting order does not change the result (balances are a pure function of the set).
    #[test]
    fn order_independent(raw in proptest::collection::vec(arb_tx(), 0..40), seed in any::<u64>()) {
        let txs: Vec<Transaction> = build(&raw).into_iter().filter(|t| t.validate(&accounts(), true).is_ok()).collect();
        let mut shuffled = txs.clone();
        let mut s = seed | 1;
        for i in (1..shuffled.len()).rev() {
            s ^= s << 13; s ^= s >> 7; s ^= s << 17;
            shuffled.swap(i, (s % (i as u64 + 1)) as usize);
        }
        prop_assert_eq!(balances(&accounts(), &txs).unwrap(), balances(&accounts(), &shuffled).unwrap());
    }

    /// Replaying every post any number of times changes nothing.
    #[test]
    fn retries_are_idempotent(raw in proptest::collection::vec(arb_tx(), 0..40), repeats in 1usize..4) {
        let mut once = Ledger::new(accounts()).unwrap();
        let mut many = Ledger::new(accounts()).unwrap();
        for t in build(&raw) {
            let _ = once.post(t.clone());
            for _ in 0..repeats { let _ = many.post(t.clone()); }
        }
        prop_assert_eq!(once.balances().unwrap(), many.balances().unwrap());
        prop_assert_eq!(once.transactions().len(), many.transactions().len());
    }

    /// Eligible -> eligible transfers never change the combined eligible balance or spending.
    #[test]
    fn eligible_transfers_are_net_zero(moves in proptest::collection::vec((1i64..1_000_000, 0usize..3, 0usize..3), 0..40)) {
        let accs = accounts();
        let mut l = Ledger::new(accs.clone()).unwrap();
        let start = eligible_total(&accs, &l.balances().unwrap(), Currency::IDR).unwrap();
        for (i, (amt, a, b)) in moves.iter().enumerate() {
            let _ = l.post(tx(i as u32, TxKind::Transfer, *amt, IDS[*a], Some(IDS[*b])));
        }
        let end = eligible_total(&accs, &l.balances().unwrap(), Currency::IDR).unwrap();
        prop_assert_eq!(start, end);
        prop_assert_eq!(net_spending(l.transactions(), Currency::IDR).unwrap(), idr(0));
    }

    /// Voiding every posted transaction restores the opening balances.
    #[test]
    fn void_all_restores_openings(raw in proptest::collection::vec(arb_tx(), 0..40)) {
        let mut l = Ledger::new(accounts()).unwrap();
        let opening = l.balances().unwrap();
        for t in build(&raw) { let _ = l.post(t); }
        let ids: Vec<String> = l.transactions().iter().map(|t| t.id.clone()).collect();
        for id in ids { l.void(&id).unwrap(); }
        prop_assert_eq!(l.balances().unwrap(), opening);
    }
}

/// 10k-transaction recompute timing (PRD/plan M3a exit). Run with:
/// `cargo test -p finance --release --test invariants bench -- --ignored --nocapture`
#[test]
#[ignore = "benchmark; run explicitly"]
fn bench_recompute_10k() {
    let accs = accounts();
    let txs: Vec<Transaction> = (0..10_000u32)
        .map(|i| {
            let kind = [TxKind::Expense, TxKind::Income, TxKind::Transfer][(i % 3) as usize];
            let to = (kind == TxKind::Transfer).then_some("wallet");
            tx(
                i,
                kind,
                1_000 + i64::from(i % 97),
                IDS[(i % 2) as usize],
                to,
            )
        })
        .collect();
    assert_eq!(txs.len(), 10_000);
    let mut samples = Vec::new();
    for _ in 0..20 {
        let t = std::time::Instant::now();
        let b = balances(&accs, &txs).unwrap();
        samples.push(t.elapsed());
        std::hint::black_box(b);
    }
    samples.sort();
    println!(
        "recompute of {} tx: min {:?}, median {:?}, max {:?}",
        txs.len(),
        samples[0],
        samples[samples.len() / 2],
        samples[samples.len() - 1]
    );
}
