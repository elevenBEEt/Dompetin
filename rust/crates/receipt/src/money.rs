//! Receipts that show money moving (a transfer, money received, cash in or out, a top-up, a payslip) rather than a
//! purchase: which way it reads, and the fee. Phrases are bank-neutral, Indonesian and English. It only suggests:
//! what the movement was (spending, own account, loan, income) is always the user's choice.

use crate::amount::{marked_amount, rightmost_amount};
use crate::{Extraction, Field, Warning, labelled};

/// Which way the money reads. A friend's proof of *their* transfer reads as [`Flow::Out`], so the user can switch.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Flow {
    Out,
    In,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Movement {
    pub flow: Flow,
    /// Whole rupiah the sender paid on top. Only for money out, never zero.
    pub fee: Option<i64>,
    /// Set when cash changed hands at a bank: which way, so the right accounts are suggested.
    pub cash: Option<Cash>,
}

/// Cash at a bank or ATM: taken out of an account, or paid into one.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Cash {
    Withdrawal,
    Deposit,
}

const WITHDRAWAL: &[&str] = &["tarik tunai", "penarikan tunai", "cash withdrawal"];
const DEPOSIT: &[&str] = &["setor tunai", "setoran tunai"];

/// Longer rows are sentences (a shop's footer saying how to pay), not headings or labels.
const MAX_WORDS: usize = 8;

const IN: &[&str] = &[
    "dana masuk",
    "uang masuk",
    "transfer masuk",
    "kamu menerima",
    "anda menerima",
    "you received",
    "you ve received",
    "incoming transfer",
    "slip gaji",
    "payslip",
    "pay slip",
    "salary slip",
];

/// Enough on their own.
const OUT: &[&str] = &[
    "transfer berhasil",
    "transfer sukses",
    "bukti transfer",
    "transfer successful",
    "successful transfer",
    "transfer receipt",
    "transaksi transfer",
    "uang terkirim",
    "dana terkirim",
    "money sent",
    "top up berhasil",
    "isi saldo",
];

/// Without those, a receipt must name who got the money and, on another row, something only a bank would print.
const WHO: &[&str] = &[
    "penerima",
    "rekening tujuan",
    "recipient",
    "beneficiary",
    "transfer ke",
];
const BANK: &[&str] = &[
    "no rekening",
    "nomor rekening",
    "rekening tujuan",
    "sumber dana",
    "rekening sumber",
    "bi fast",
    "account number",
    "transfer",
];
/// Paying a shop by QRIS names a receiver and a source of funds too, and is spending.
const PURCHASE: &[&str] = &["qris", "nmid", "merchant", "pembayaran", "payment"];

const FEE: &[&str] = &[
    "biaya admin",
    "biaya administrasi",
    "biaya transfer",
    "biaya transaksi",
    "biaya layanan",
    "admin fee",
    "transfer fee",
    "service fee",
    "biaya",
];

const SENDER: &[&str] = &["nama pengirim", "pengirim", "sender", "dari", "from"];
const SENDER_GENERIC: &[&str] = &["dari", "from"];

/// " transfer berhasil ": lower-case words with one space around each, so phrases match whole words only.
fn words(text: &str) -> String {
    let lower = text.to_lowercase();
    let mut out = String::from(" ");
    for w in lower
        .split(|c: char| !c.is_alphanumeric())
        .filter(|w| !w.is_empty())
    {
        out.push_str(w);
        out.push(' ');
    }
    out
}

fn says(row: &str, phrases: &[&str]) -> bool {
    phrases.iter().any(|p| row.contains(&format!(" {p} ")))
}

fn amount_on(row: &str) -> Option<i64> {
    marked_amount(row).or_else(|| rightmost_amount(row))
}

fn fee(rows: &[String], short: &[String]) -> Option<i64> {
    let at = short.iter().position(|r| says(r, FEE))?;
    let amount = rows.get(at).and_then(|r| amount_on(r)).or_else(|| {
        // The value under its label.
        let next = rows.get(at.checked_add(1)?)?;
        let plain = words(next)
            .split_whitespace()
            .all(|w| w == "rp" || w == "idr" || w.chars().any(|c| c.is_ascii_digit()));
        amount_on(next).filter(|_| plain)
    })?;
    (amount > 0).then_some(amount)
}

/// Whether the text of a receipt (one string per visual row) shows money moving. `None` for a purchase.
pub fn money_movement(rows: &[String]) -> Option<Movement> {
    let short: Vec<String> = rows
        .iter()
        .map(|r| words(r))
        .map(|r| {
            if r.split_whitespace().count() > MAX_WORDS {
                String::new()
            } else {
                r
            }
        })
        .collect();
    let any = |phrases: &[&str]| short.iter().any(|r| says(r, phrases));
    if any(IN) {
        return Some(Movement {
            flow: Flow::In,
            fee: None,
            cash: None,
        });
    }
    let labelled_transfer = || {
        !any(PURCHASE)
            && short.iter().enumerate().any(|(i, who)| {
                says(who, WHO)
                    && short
                        .iter()
                        .enumerate()
                        .any(|(j, bank)| i != j && says(bank, BANK))
            })
    };
    let cash = if any(WITHDRAWAL) {
        Some(Cash::Withdrawal)
    } else if any(DEPOSIT) {
        Some(Cash::Deposit)
    } else {
        None
    };
    (cash.is_some() || any(OUT) || labelled_transfer()).then(|| Movement {
        flow: Flow::Out,
        fee: fee(rows, &short),
        cash,
    })
}

/// What a movement changes in the fields: the amount without its fee, and for money in, the sender as the name
/// (the "Penerima" on it is the user).
pub(crate) fn apply(out: &mut Extraction) {
    let rows: Vec<String> = out.rows.iter().map(|r| r.text.clone()).collect();
    let Some(movement) = money_movement(&rows) else {
        return;
    };
    match movement.flow {
        Flow::Out => {
            // "Total" with the fee in it, and the amount sent printed too.
            let (Some(fee), Some(total)) = (movement.fee, out.total.as_mut()) else {
                return;
            };
            let Some(sent) = total.value.checked_sub(fee).filter(|v| *v > 0) else {
                return;
            };
            if let Some(row) = rows.iter().position(|r| amount_on(r) == Some(sent)) {
                total.value = sent;
                total.row = row;
            }
        }
        Flow::In => {
            out.merchant = labelled(out, SENDER, SENDER_GENERIC).map(|(row, value)| Field {
                value,
                row,
                tier: crate::Tier::Medium,
            });
            out.warnings.retain(|w| *w != Warning::NoMerchant);
            if out.merchant.is_none() {
                out.warnings.push(Warning::NoMerchant);
            }
        }
    }
}
