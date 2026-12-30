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
        date: 0,
        counterparty: matches!(
            kind,
            TxKind::MoneyLent
                | TxKind::MoneyBorrowed
                | TxKind::IouRepaymentReceived
                | TxKind::IouRepaymentPaid
                | TxKind::LoanForgiven
                | TxKind::DebtForgiven
        )
        .then(|| "Budi".to_owned()),
        category: None,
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
        (TxKind::LoanForgiven, 0),
        (TxKind::DebtForgiven, 0),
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
        Just(TxKind::LoanForgiven),
        Just(TxKind::DebtForgiven),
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

#[test]
fn flow_totals_count_cash_in_and_out() {
    let mut txs = vec![
        tx(1, TxKind::Income, 1_000, "cash", None),
        tx(2, TxKind::Expense, 300, "cash", None),
        tx(3, TxKind::Refund, 50, "cash", None),
        tx(4, TxKind::MoneyLent, 200, "cash", None),
        tx(5, TxKind::IouRepaymentReceived, 80, "cash", None),
        tx(6, TxKind::MoneyBorrowed, 40, "cash", None),
        tx(7, TxKind::IouRepaymentPaid, 10, "cash", None),
        tx(8, TxKind::Transfer, 9_999, "cash", Some("bank")),
        tx(9, TxKind::BalanceAdjustment, -777, "cash", None),
        tx(10, TxKind::Expense, 5_000, "cash", None),
        tx(11, TxKind::LoanForgiven, 120, "cash", None),
        tx(12, TxKind::DebtForgiven, 30, "cash", None),
    ];
    txs[9].status = TxStatus::Voided;
    let t = flow_totals(&txs, Currency::IDR).unwrap();
    assert_eq!(
        (t.money_in, t.money_out, t.net),
        (idr(1_170), idr(510), idr(660))
    );
    let empty = flow_totals(&[], Currency::IDR).unwrap();
    assert_eq!(empty.net, idr(0));
    let huge = [
        tx(1, TxKind::Income, i64::MAX, "cash", None),
        tx(2, TxKind::Income, 1, "cash", None),
    ];
    assert!(flow_totals(&huge, Currency::IDR).is_err());
}

proptest! {
    /// In − out equals what the entries did to all balances together, except corrections (neither in nor out).
    #[test]
    fn flow_net_matches_ledger_effects(raw in proptest::collection::vec(arb_tx(), 0..60)) {
        let mut txs = build(&raw);
        for t in &mut txs { t.status = TxStatus::Posted; }
        let effect: i64 = txs.iter().filter(|t| t.kind != TxKind::BalanceAdjustment)
            .flat_map(|t| t.effects().unwrap()).map(|e| e.delta.minor()).sum();
        prop_assert_eq!(flow_totals(&txs, Currency::IDR).unwrap().net.minor(), effect);
    }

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
                    TxKind::Transfer | TxKind::LoanForgiven | TxKind::DebtForgiven => 0,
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

    /// Whatever is lent, borrowed, paid back, forgiven or taken away: what passes the checks never leaves less than nothing owed.
    #[test]
    fn debts_never_go_below_zero(raw in proptest::collection::vec((arb_kind(), 1i64..1_000, any::<bool>(), 0usize..40), 0..60)) {
        let mut txs: Vec<Transaction> = Vec::new();
        for (i, (kind, amount, remove, at)) in raw.into_iter().enumerate() {
            if remove && !txs.is_empty() {
                let mut after = txs.clone();
                after.remove(at % txs.len());
                if check_loan_change(&txs, &after).is_ok() { txs = after; }
            } else if kind != TxKind::Transfer {
                let t = tx(i as u32, kind, amount, "cash", None);
                if check_repayment(&txs, &t).is_ok() { txs.push(t); }
            }
            for b in iou_balances(&txs, Currency::IDR).unwrap() {
                prop_assert!(b.owed_to_me.minor() >= 0 && b.i_owe.minor() >= 0);
            }
        }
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

// ---------- M3b: IOU, period report, Safe-to-Spend ----------

fn dated(mut t: Transaction, date: i64, who: Option<&str>, cat: Option<&str>) -> Transaction {
    t.date = date;
    if let Some(w) = who {
        t.counterparty = Some(w.to_owned());
    }
    t.category = cat.map(str::to_owned);
    t
}

#[test]
fn iou_partial_full_and_no_overpayment() {
    let cur = idr(0).currency();
    let txs = vec![
        dated(
            tx(1, TxKind::MoneyLent, 150_000, "cash", None),
            10,
            Some("Father"),
            None,
        ),
        dated(
            tx(2, TxKind::IouRepaymentReceived, 50_000, "cash", None),
            12,
            Some("Father"),
            None,
        ),
        dated(
            tx(3, TxKind::MoneyLent, 85_000, "cash", None),
            11,
            Some("Budi"),
            None,
        ),
        dated(
            tx(4, TxKind::IouRepaymentReceived, 85_000, "cash", None),
            13,
            Some("Budi"),
            None,
        ),
        dated(
            tx(5, TxKind::MoneyBorrowed, 40_000, "cash", None),
            14,
            Some("Sari"),
            None,
        ),
        // lending to someone I also borrowed from: two separate IOUs, never netted
        dated(
            tx(6, TxKind::MoneyLent, 10_000, "cash", None),
            15,
            Some("Sari"),
            None,
        ),
    ];
    let b = iou_balances(&txs, cur).unwrap();
    let get = |n: &str| b.iter().find(|x| x.counterparty == n).unwrap().clone();
    assert_eq!(get("Father").owed_to_me.minor(), 100_000);
    assert_eq!(get("Father").lent_status(), IouStatus::PartiallyRepaid);
    assert_eq!(get("Budi").owed_to_me.minor(), 0);
    assert_eq!(get("Budi").lent_status(), IouStatus::Settled);
    assert_eq!(
        (get("Sari").i_owe.minor(), get("Sari").owed_to_me.minor()),
        (40_000, 10_000)
    );
    assert_eq!(get("Sari").borrowed_status(), IouStatus::Outstanding);
    assert_eq!(total_owed_to_me(&b, cur).unwrap().minor(), 110_000);
    assert_eq!(total_i_owe(&b, cur).unwrap().minor(), 40_000);
    assert_eq!(get("Father").last_date, 12);

    // PRD §7.3: a repayment may not exceed what is outstanding in that direction
    let over = dated(
        tx(7, TxKind::IouRepaymentReceived, 100_001, "cash", None),
        16,
        Some("Father"),
        None,
    );
    assert_eq!(
        check_repayment(&txs, &over),
        Err(FinanceError::RepaymentExceedsOutstanding)
    );
    let exact = dated(
        tx(8, TxKind::IouRepaymentReceived, 100_000, "cash", None),
        16,
        Some("Father"),
        None,
    );
    assert_eq!(check_repayment(&txs, &exact), Ok(()));
    let stranger = dated(
        tx(9, TxKind::IouRepaymentPaid, 1, "cash", None),
        16,
        Some("Nobody"),
        None,
    );
    assert_eq!(
        check_repayment(&txs, &stranger),
        Err(FinanceError::RepaymentExceedsOutstanding)
    );
    let pay_sari = dated(
        tx(10, TxKind::IouRepaymentPaid, 40_000, "cash", None),
        16,
        Some("Sari"),
        None,
    );
    assert_eq!(check_repayment(&txs, &pay_sari), Ok(()));
    assert_eq!(
        check_repayment(&txs, &tx(11, TxKind::Expense, 5, "cash", None)),
        Ok(())
    );
}

fn with(n: u32, kind: TxKind, amount: i64, who: &str) -> Transaction {
    dated(tx(n, kind, amount, "cash", None), 10, Some(who), None)
}

/// Forgiving lowers what is owed and nothing else: no balance, income, spending or cash flow.
#[test]
fn forgiving_lowers_the_debt_and_moves_no_money() {
    let cur = Currency::IDR;
    let mut txs = vec![
        with(1, TxKind::MoneyLent, 100_000, "Budi"),
        with(2, TxKind::IouRepaymentReceived, 30_000, "Budi"),
        with(3, TxKind::MoneyBorrowed, 50_000, "Budi"),
    ];
    let see = |txs: &[Transaction]| {
        let d = build_dashboard(&accounts(), txs, &[], idr(0), cur, 10, PeriodKind::Month).unwrap();
        (
            d.balances,
            d.month_report.income,
            d.month_report.spent,
            flow_totals(txs, cur).unwrap(),
        )
    };
    let before = see(&txs);
    let safe = |txs: &[Transaction]| {
        build_dashboard(&accounts(), txs, &[], idr(0), cur, 10, PeriodKind::Month)
            .unwrap()
            .safe
            .safe
            .minor()
    };
    let safe_before = safe(&txs);

    txs.push(with(4, TxKind::LoanForgiven, 45_000, "Budi"));
    let b = &iou_balances(&txs, cur).unwrap()[0];
    assert_eq!(
        (
            b.forgiven_by_me.minor(),
            b.owed_to_me.minor(),
            b.i_owe.minor()
        ),
        (45_000, 25_000, 50_000)
    );
    assert_eq!(b.repaid_to_me.minor(), 30_000, "forgiven is not paid back");
    assert_eq!(
        safe(&txs),
        safe_before,
        "money others owe was never spendable"
    );

    txs.push(with(5, TxKind::DebtForgiven, 50_000, "Budi"));
    let b = &iou_balances(&txs, cur).unwrap()[0];
    assert_eq!(
        (
            b.forgiven_to_me.minor(),
            b.owed_to_me.minor(),
            b.i_owe.minor()
        ),
        (50_000, 25_000, 0)
    );
    assert_eq!(b.borrowed_status(), IouStatus::Settled);
    assert_eq!(
        safe(&txs),
        safe_before + 50_000,
        "nothing has to be kept for that debt any more"
    );
    assert_eq!(see(&txs), before);
}

#[test]
fn no_more_can_be_forgiven_than_is_owed_in_that_direction() {
    let txs = [
        with(1, TxKind::MoneyLent, 100_000, "Budi"),
        with(2, TxKind::IouRepaymentReceived, 30_000, "Budi"),
        with(3, TxKind::MoneyBorrowed, 5_000, "Budi"),
    ];
    let try_it = |kind, amount, who| check_repayment(&txs, &with(9, kind, amount, who));
    let too_much = Err(FinanceError::RepaymentExceedsOutstanding);
    assert_eq!(try_it(TxKind::LoanForgiven, 70_000, "Budi"), Ok(()));
    assert_eq!(try_it(TxKind::LoanForgiven, 70_001, "Budi"), too_much);
    assert_eq!(try_it(TxKind::DebtForgiven, 5_000, "Budi"), Ok(()));
    assert_eq!(try_it(TxKind::DebtForgiven, 5_001, "Budi"), too_much);
    assert_eq!(try_it(TxKind::LoanForgiven, 1, "Nobody"), too_much);
    // What was forgiven can't be paid back as well.
    let mut after = txs.to_vec();
    after.push(with(4, TxKind::LoanForgiven, 70_000, "Budi"));
    assert_eq!(
        check_repayment(&after, &with(9, TxKind::IouRepaymentReceived, 1, "Budi")),
        too_much
    );
}

/// The account of the loan may be archived by now: no money moves, so that is no reason to refuse.
#[test]
fn forgiving_works_after_the_account_was_archived() {
    let mut accs = accounts();
    accs[0].archived = true;
    assert_eq!(
        with(1, TxKind::LoanForgiven, 5, "Budi").validate(&accs, true),
        Ok(())
    );
    assert_eq!(
        with(1, TxKind::IouRepaymentReceived, 5, "Budi").validate(&accs, true),
        Err(FinanceError::ArchivedAccount)
    );
    let mut nobody = with(1, TxKind::LoanForgiven, 5, "Budi");
    nobody.counterparty = None;
    assert_eq!(
        nobody.validate(&accs, true),
        Err(FinanceError::InvalidCounterparty)
    );
    assert_eq!(
        with(1, TxKind::DebtForgiven, 0, "Budi").validate(&accs, true),
        Err(FinanceError::InvalidAmount)
    );
}

/// Taking away or shrinking a loan that was (partly) paid back or forgiven would leave less than nothing owed.
#[test]
fn a_loan_cannot_shrink_below_what_was_paid_back_or_forgiven() {
    let loan = with(1, TxKind::MoneyLent, 100_000, "Budi");
    let paid = with(2, TxKind::IouRepaymentReceived, 30_000, "Budi");
    let forgiven = with(3, TxKind::LoanForgiven, 20_000, "Budi");
    let other = with(4, TxKind::MoneyBorrowed, 7_000, "Sari");
    let all = [loan.clone(), paid.clone(), forgiven.clone(), other.clone()];
    let refused = Err(FinanceError::LoanAlreadySettled);
    assert_eq!(
        check_loan_change(&all, &[paid.clone(), forgiven.clone(), other.clone()]),
        refused
    );
    let sized = |n| {
        [
            with(9, TxKind::MoneyLent, n, "Budi"),
            paid.clone(),
            forgiven.clone(),
            other.clone(),
        ]
    };
    assert_eq!(check_loan_change(&all, &sized(50_000)), Ok(()));
    assert_eq!(check_loan_change(&all, &sized(49_999)), refused);
    // Moved to another person: Budi would be left with a payment for nothing.
    let moved = [
        with(9, TxKind::MoneyLent, 100_000, "Sari"),
        paid.clone(),
        forgiven.clone(),
        other.clone(),
    ];
    assert_eq!(check_loan_change(&all, &moved), refused);
    assert_eq!(
        check_loan_change(&all, &[loan.clone(), forgiven.clone(), other.clone()]),
        Ok(())
    );
    assert_eq!(check_loan_change(&all, &all[..3]), Ok(()));
    // Data that is already wrong doesn't block anything else, nor making it better.
    let wrong = [paid.clone(), other.clone()];
    assert_eq!(check_loan_change(&wrong, &wrong[..1]), Ok(()));
    assert_eq!(check_loan_change(&wrong, &[]), Ok(()));
}

/// Up to 0.9.3 a loan could be deleted after it was paid back. Such data must not stop the dashboard.
#[test]
fn a_debt_below_zero_counts_as_nothing_owed() {
    let txs = [
        with(1, TxKind::IouRepaymentPaid, 40_000, "Sari"),
        with(2, TxKind::MoneyBorrowed, 10_000, "Budi"),
        with(3, TxKind::IouRepaymentReceived, 5_000, "Sari"),
        with(4, TxKind::MoneyLent, 9_000, "Budi"),
    ];
    let d = build_dashboard(
        &accounts(),
        &txs,
        &[],
        idr(0),
        Currency::IDR,
        10,
        PeriodKind::Month,
    )
    .unwrap();
    assert_eq!((d.i_owe.minor(), d.owed_to_me.minor()), (10_000, 9_000));
}

#[test]
fn debts_are_reserved_in_safe_to_spend() {
    let p = Period { start: 0, end: 30 };
    let s = safe_to_spend(idr(1_000_000), &[], idr(400_000), idr(100_000), p, 0).unwrap();
    assert_eq!(
        (
            s.reserved_debts.minor(),
            s.reserved_bills.minor(),
            s.reserved_obligations.minor()
        ),
        (400_000, 0, 400_000)
    );
    assert_eq!(s.safe.minor(), 500_000);
    assert!(safe_to_spend(idr(1), &[], idr(-1), idr(0), p, 0).is_err());
}

#[test]
fn iou_ignores_drafts_and_voided_and_needs_a_person() {
    let cur = idr(0).currency();
    let mut draft = dated(
        tx(1, TxKind::MoneyLent, 9_999, "cash", None),
        1,
        Some("Budi"),
        None,
    );
    draft.status = TxStatus::Pending;
    let mut gone = dated(
        tx(2, TxKind::MoneyLent, 7_777, "cash", None),
        1,
        Some("Budi"),
        None,
    );
    gone.status = TxStatus::Voided;
    assert!(iou_balances(&[draft, gone], cur).unwrap().is_empty());

    let mut no_person = tx(3, TxKind::MoneyLent, 5, "cash", None);
    no_person.counterparty = None;
    assert_eq!(
        no_person.validate(&accounts(), true),
        Err(FinanceError::InvalidCounterparty)
    );
    let mut stray = tx(4, TxKind::Expense, 5, "cash", None);
    stray.counterparty = Some("x".into());
    assert_eq!(
        stray.validate(&accounts(), true),
        Err(FinanceError::InvalidCounterparty)
    );
}

#[test]
fn lending_lowers_the_account_but_is_not_spending_and_owed_money_is_not_cash() {
    let p = Period { start: 0, end: 30 };
    let cur = idr(0).currency();
    let txs = vec![
        dated(
            tx(1, TxKind::Income, 1_500_000, "cash", None),
            5,
            None,
            Some("Freelance Client"),
        ),
        dated(
            tx(2, TxKind::Expense, 28_000, "cash", None),
            6,
            None,
            Some("Food"),
        ),
        dated(
            tx(3, TxKind::Expense, 210_000, "cash", None),
            7,
            None,
            Some("Bills"),
        ),
        dated(
            tx(4, TxKind::Refund, 8_000, "cash", None),
            8,
            None,
            Some("Food"),
        ),
        dated(
            tx(5, TxKind::MoneyLent, 150_000, "cash", None),
            9,
            Some("Father"),
            None,
        ),
        dated(
            tx(6, TxKind::Transfer, 100_000, "cash", Some("wallet")),
            9,
            None,
            None,
        ),
        dated(
            tx(7, TxKind::Expense, 1, "cash", None),
            99,
            None,
            Some("Food"),
        ), // outside the period
    ];
    let r = period_report(&txs, cur, p).unwrap();
    assert_eq!(r.income.minor(), 1_500_000);
    assert_eq!(r.spent.minor(), 230_000, "28k + 210k - 8k refund");
    assert_eq!(r.net.minor(), 1_270_000);
    assert_eq!(r.lent.minor(), 150_000);
    assert_eq!(r.entries, 6);
    let cats: Vec<_> = r
        .spending_by_category
        .iter()
        .map(|(n, m)| (n.as_str(), m.minor()))
        .collect();
    assert_eq!(cats, vec![("Bills", 210_000), ("Food", 20_000)]);
    // balances: lending reduced cash, the receivable is not available money
    let mut l = Ledger::new(accounts()).unwrap();
    for t in txs.into_iter().take(6) {
        l.post(t).unwrap();
    }
    let b = l.balances().unwrap();
    assert_eq!(
        b["cash"].minor(),
        1_000_000 + 1_500_000 - 28_000 - 210_000 + 8_000 - 150_000 - 100_000
    );
}

#[test]
fn safe_to_spend_follows_the_prd_example_and_never_clamps() {
    let cur = idr(0).currency();
    let p = Period { start: 0, end: 30 };
    let ob = |id: &str, amt: i64, due: i64, paid: bool| Obligation {
        id: id.into(),
        amount: idr(amt),
        due_date: due,
        paid,
    };
    // PRD §5.2: 2,000,000 - 650,000 - 500,000 = 850,000
    let s = safe_to_spend(
        idr(2_000_000),
        &[ob("a", 400_000, 10, false), ob("b", 250_000, 20, false)],
        idr(0),
        idr(500_000),
        p,
        0,
    )
    .unwrap();
    assert_eq!(
        (s.reserved_obligations.minor(), s.safe.minor()),
        (650_000, 850_000)
    );
    assert_eq!(s.remaining_days, 31);
    assert_eq!(s.daily.minor(), 27_419); // 850000/31 = 27419.35
    // paid bills and bills after the period are not reserved; overdue unpaid ones are
    let s = safe_to_spend(
        idr(1_000_000),
        &[
            ob("paid", 300_000, 5, true),
            ob("later", 300_000, 31, false),
            ob("overdue", 100_000, -3, false),
        ],
        idr(0),
        idr(0),
        p,
        0,
    )
    .unwrap();
    assert_eq!(s.reserved_obligations.minor(), 100_000);
    // negative stays negative; final day divides by one
    let s = safe_to_spend(
        idr(100_000),
        &[ob("x", 250_000, 30, false)],
        idr(0),
        idr(0),
        p,
        30,
    )
    .unwrap();
    assert_eq!(
        (s.safe.minor(), s.remaining_days, s.daily.minor()),
        (-150_000, 1, -150_000)
    );
    assert_eq!(s.available.currency(), cur);
    assert!(safe_to_spend(idr(1), &[], idr(0), idr(-1), p, 0).is_err());
    assert!(safe_to_spend(idr(1), &[ob("z", 0, 1, false)], idr(0), idr(0), p, 0).is_err());
}

#[test]
fn safe_to_spend_overflow_is_an_error() {
    let p = Period { start: 0, end: 1 };
    let o = Obligation {
        id: "o".into(),
        amount: idr(i64::MAX),
        due_date: 0,
        paid: false,
    };
    assert!(safe_to_spend(idr(i64::MIN + 1), &[o], idr(0), idr(5), p, 0).is_err());
}

#[test]
fn dashboard_is_one_coherent_snapshot() {
    let cur = idr(0).currency();
    let today = 10;
    let txs = vec![
        dated(
            tx(1, TxKind::Income, 500_000, "cash", None),
            5,
            None,
            Some("Gig"),
        ),
        dated(
            tx(2, TxKind::Expense, 100_000, "bank", None),
            6,
            None,
            Some("Food"),
        ),
        dated(
            tx(3, TxKind::MoneyLent, 50_000, "cash", None),
            7,
            Some("Budi"),
            None,
        ),
        dated(
            tx(4, TxKind::Transfer, 200_000, "bank", Some("savings")),
            8,
            None,
            None,
        ),
    ];
    let d = build_dashboard(
        &accounts(),
        &txs,
        &[],
        idr(100_000),
        cur,
        today,
        PeriodKind::Month,
    )
    .unwrap();
    // cash 1,000,000+500,000-50,000 ; bank 5,000,000-100,000-200,000 ; wallet 0 ; savings 2,000,000+200,000 (excluded)
    assert_eq!(d.balances["cash"].minor(), 1_450_000);
    assert_eq!(d.balances["bank"].minor(), 4_700_000);
    assert_eq!(d.safe.available.minor(), 6_150_000);
    assert_eq!(d.safe.safe.minor(), 6_050_000);
    assert_eq!(d.total_balance.minor(), 1_450_000 + 4_700_000 + 2_200_000);
    assert_eq!(d.owed_to_me.minor(), 50_000);
    assert_eq!(d.incl_owed.minor(), d.total_balance.minor() + 50_000);
    assert_eq!(d.month_report.spent.minor(), 100_000);
    assert_eq!(d.month_report.transferred.minor(), 200_000);
}

proptest! {
    #[test]
    fn quick_add_never_panics_and_amounts_are_positive(s in ".{0,40}") {
        if let Ok(q) = parse_quick_add(&s, Currency::IDR) {
            prop_assert!(q.amount.minor() > 0);
        }
    }

    #[test]
    fn quick_add_reads_back_formatted_amounts(n in 1i64..1_000_000_000_000) {
        // "Rp 1.234.567" produced by the formatter must parse to the same amount.
        let text = format!("kopi {}", format_money(idr(n)));
        prop_assert_eq!(parse_quick_add(&text, Currency::IDR).unwrap().amount.minor(), n);
    }

    #[test]
    fn calendar_round_trips_and_periods_contain_today(day in -1_000_000i64..1_000_000) {
        let (y, m, d) = civil_from_days(day).unwrap();
        prop_assert_eq!(days_from_civil(y, m, d).unwrap(), day);
        for k in [PeriodKind::Today, PeriodKind::Week, PeriodKind::Month] {
            let p = period_containing(k, day).unwrap();
            prop_assert!(p.contains(day));
            prop_assert!(remaining_days(day, p) >= 1);
        }
    }

    #[test]
    fn card_cycle_is_ordered(day in -100_000i64..100_000, close in 1u32..=31, due in 1u32..=31) {
        let c = card_cycle(day, close, due).unwrap();
        prop_assert!(c.start <= day && day <= c.close && c.close < c.due);
        prop_assert!(c.close - c.start < 31 && c.due - c.close <= 31);
    }
}

proptest! {
    /// Whatever is typed: no panic, no amount ≤ 0, no account that doesn't exist, and every word ends up somewhere.
    #[test]
    fn quick_entries_never_invent_or_lose_anything(s in "([a-zA-Z]{1,6}|[0-9]{1,7}|lent|transfer|pinjam|topup|to|from|cash|gopay|25k|rp|\\+|,|;| ){0,14}") {
        let accounts = vec!["Cash".to_owned(), "GoPay".to_owned()];
        for e in parse_entries(&s, &accounts, Currency::IDR) {
            prop_assert!(s.contains(&e.text));
            prop_assert!(e.amount.is_none_or(|a| a.minor() > 0));
            prop_assert!(e.account.is_none_or(|a| a < 2) && e.to_account.is_none_or(|a| a < 2));
            if e.problem.is_none() {
                prop_assert!(e.amount.is_some());
                prop_assert_eq!(e.kind == TxKind::Transfer, e.to_account.is_some());
                prop_assert_eq!(matches!(e.kind, TxKind::MoneyLent | TxKind::MoneyBorrowed), e.person.is_some());
            }
        }
    }

    /// Joining clear entries with commas gives the same entries back.
    #[test]
    fn quick_entries_in_one_line_equal_the_same_entries_apart(ns in prop::collection::vec(1_000i64..100_000_000, 1..6)) {
        let parts: Vec<String> = ns.iter().map(|n| format!("item {}", format_money(idr(*n)))).collect();
        let got = parse_entries(&parts.join(", "), &[], Currency::IDR);
        prop_assert_eq!(got.iter().map(|e| e.amount.unwrap().minor()).collect::<Vec<_>>(), ns);
    }
}
