//! Quick-add text parsing (PRD §10): "kopi 25k", "gaji 1,5 juta", "Rp25.000 makan siang".
//! Integer-only arithmetic; no floating point. Indonesian conventions: "." groups thousands, "," is the decimal mark.

// Index arithmetic (i + 1) is bounded by the token count; money arithmetic below is checked.
#![allow(clippy::arithmetic_side_effects)]

use crate::{Currency, FinanceError, Money, TxKind};

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct QuickAdd {
    pub amount: Money,
    /// Everything except the amount, trimmed (used as merchant/description).
    pub note: String,
    /// `Income` when an income word is present, otherwise `Expense`. The user can always change it.
    pub kind: TxKind,
}

const INCOME_WORDS: &[&str] = &[
    "gaji",
    "salary",
    "income",
    "pemasukan",
    "bonus",
    "thr",
    "allowance",
    "scholarship",
    "sangu",
    "beasiswa",
];

fn multiplier(word: &str) -> Option<i128> {
    match word {
        "k" | "rb" | "ribu" => Some(1_000),
        "jt" | "juta" => Some(1_000_000),
        _ => None,
    }
}

/// Parses one number such as `25.000`, `1,5`, `25000`, `1.5`. With a multiplier suffix a single separator is
/// a decimal mark ("1,5 juta" = 1.5 million); without one, separators are thousands groups ("25.000").
fn parse_number(s: &str, has_suffix: bool) -> Result<(i128, u32), FinanceError> {
    // returns (digits as integer, number of fractional digits)
    let seps: Vec<usize> = s
        .char_indices()
        .filter(|(_, c)| *c == '.' || *c == ',')
        .map(|(i, _)| i)
        .collect();
    if s.is_empty()
        || !s
            .chars()
            .all(|c| c.is_ascii_digit() || c == '.' || c == ',')
    {
        return Err(FinanceError::InvalidAmountText);
    }
    let digits = |t: &str| -> Result<i128, FinanceError> {
        if t.is_empty() {
            return Ok(0);
        }
        t.parse::<i128>()
            .map_err(|_| FinanceError::InvalidAmountText)
    };
    match seps.len() {
        0 => Ok((digits(s)?, 0)),
        1 if has_suffix => {
            let (a, b) = s.split_at(seps[0]);
            let frac = &b[1..];
            if a.is_empty() || frac.is_empty() || frac.len() > 6 {
                return Err(FinanceError::InvalidAmountText);
            }
            Ok((digits(&format!("{a}{frac}"))?, frac.len() as u32))
        }
        _ => {
            // grouping: first group 1-3 digits, every later group exactly 3 digits
            let groups: Vec<&str> = s.split(['.', ',']).collect();
            let ok = !groups[0].is_empty()
                && groups[0].len() <= 3
                && groups[1..].iter().all(|g| g.len() == 3);
            if !ok {
                return Err(FinanceError::InvalidAmountText);
            }
            Ok((digits(&groups.concat())?, 0))
        }
    }
}

fn to_money(
    num: i128,
    frac_digits: u32,
    mult: i128,
    currency: Currency,
) -> Result<Money, FinanceError> {
    let den = 10i128
        .checked_pow(frac_digits)
        .ok_or(FinanceError::Overflow)?;
    let scaled = num.checked_mul(mult).ok_or(FinanceError::Overflow)?;
    // IDR has scale 0: whole rupiah; a fractional remainder is rounded half away from zero (the one rule).
    let twice = scaled
        .checked_mul(2)
        .and_then(|v| v.checked_add(den))
        .ok_or(FinanceError::Overflow)?;
    let minor = twice / (den * 2);
    let minor = i64::try_from(minor).map_err(|_| FinanceError::Overflow)?;
    if minor <= 0 {
        return Err(FinanceError::InvalidAmount);
    }
    Ok(Money::new(minor, currency))
}

/// Where an amount sits in a list of words.
#[derive(Debug, Clone, Copy)]
pub(crate) struct FoundAmount {
    pub start: usize,
    pub count: usize,
    pub amount: Money,
    /// Written like money (Rp, k/rb/jt, or thousands dots), not just a bare number.
    pub strong: bool,
    /// Written with a leading `+`.
    pub plus: bool,
}

/// The first amount in `tokens`. Pass 1 only accepts amounts that look like money (Rp, a unit word, or thousands
/// dots); pass 2 accepts a bare number. So "beli 2 galon 20k" reads 20.000, while "bensin 25000" reads 25.000.
pub(crate) fn find_amount(
    tokens: &[&str],
    currency: Currency,
) -> Result<Option<FoundAmount>, FinanceError> {
    let lower: Vec<String> = tokens.iter().map(|t| t.to_lowercase()).collect();
    for strong_only in [true, false] {
        for i in 0..tokens.len() {
            let raw = lower[i].as_str();
            let plus = raw.starts_with('+');
            let mut t = raw.strip_prefix('+').unwrap_or(raw);
            let rp = t.strip_prefix("rp").map(|r| r.trim_start_matches('.'));
            let had_rp = rp.is_some();
            if let Some(r) = rp {
                t = r;
            }
            // "rp" (or "+") alone followed by a number token
            if (had_rp || plus) && t.is_empty() && i + 1 < tokens.len() {
                let next = lower[i + 1].as_str();
                if next.starts_with(|c: char| c.is_ascii_digit())
                    && let Some((amount, used, strong)) = amount_at(&lower, i + 1, currency)?
                    && (strong || had_rp || !strong_only)
                {
                    return Ok(Some(FoundAmount {
                        start: i,
                        count: 1 + used,
                        amount,
                        strong: strong || had_rp,
                        plus,
                    }));
                }
            }
            if t.starts_with(|c: char| c.is_ascii_digit()) {
                // rebuild a view with the "rp" stripped for this token
                let mut view = lower.clone();
                view[i] = t.to_owned();
                if let Some((amount, used, strong)) = amount_at(&view, i, currency)?
                    && (strong || had_rp || !strong_only)
                {
                    return Ok(Some(FoundAmount {
                        start: i,
                        count: used,
                        amount,
                        strong: strong || had_rp,
                        plus,
                    }));
                }
            }
        }
    }
    Ok(None)
}

pub(crate) fn is_income_word(word: &str) -> bool {
    INCOME_WORDS.contains(&word)
}

/// Parses the first amount in `text`. Only scale-0 currencies are supported in v1 (IDR).
pub fn parse_quick_add(text: &str, currency: Currency) -> Result<QuickAdd, FinanceError> {
    if currency.scale() != 0 {
        return Err(FinanceError::InvalidAmountText);
    }
    let tokens: Vec<&str> = text.split_whitespace().collect();
    let found = find_amount(&tokens, currency)?.ok_or(FinanceError::InvalidAmountText)?;
    let note = tokens
        .iter()
        .enumerate()
        .filter(|(i, _)| *i < found.start || *i >= found.start + found.count)
        .map(|(_, t)| *t)
        .collect::<Vec<_>>()
        .join(" ");
    let income = found.plus || tokens.iter().any(|t| is_income_word(&t.to_lowercase()));
    let kind = if income {
        TxKind::Income
    } else {
        TxKind::Expense
    };
    Ok(QuickAdd {
        amount: found.amount,
        note,
        kind,
    })
}

/// Amount starting at token `i` (a number, optionally with an attached or following multiplier word).
/// Returns the amount and how many tokens it used (1 or 2).
fn amount_at(
    lower: &[String],
    i: usize,
    currency: Currency,
) -> Result<Option<(Money, usize, bool)>, FinanceError> {
    let tok = lower[i].as_str();
    let split = tok
        .find(|c: char| !(c.is_ascii_digit() || c == '.' || c == ','))
        .unwrap_or(tok.len());
    let (num, suffix) = tok.split_at(split);
    if num.is_empty() {
        return Ok(None);
    }
    if !suffix.is_empty() {
        return match multiplier(suffix) {
            Some(m) => {
                let (n, f) = parse_number(num, true)?;
                Ok(Some((to_money(n, f, m, currency)?, 1, true)))
            }
            None => Ok(None), // a word glued to digits ("3x") is not an amount
        };
    }
    if let Some(m) = lower.get(i + 1).and_then(|w| multiplier(w)) {
        let (n, f) = parse_number(num, true)?;
        return Ok(Some((to_money(n, f, m, currency)?, 2, true)));
    }
    // A bare number: only accept it if it parses as a plain/grouped integer.
    match parse_number(num, false) {
        Ok((n, f)) => Ok(Some((
            to_money(n, f, 1, currency)?,
            1,
            num.contains(['.', ',']),
        ))),
        Err(_) => Ok(None),
    }
}

#[cfg(test)]
#[allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::arithmetic_side_effects
)]
mod tests {
    use super::*;

    fn idr() -> Currency {
        Currency::new("IDR", 0).unwrap()
    }
    fn p(s: &str) -> QuickAdd {
        parse_quick_add(s, idr()).unwrap()
    }

    #[test]
    fn common_forms() {
        assert_eq!(p("kopi 25k").amount.minor(), 25_000);
        assert_eq!(p("kopi 25k").note, "kopi");
        assert_eq!(p("25rb kopi").amount.minor(), 25_000);
        assert_eq!(p("Rp25.000 makan siang").amount.minor(), 25_000);
        assert_eq!(p("Rp 25.000 makan").amount.minor(), 25_000);
        assert_eq!(p("rp. 25.000 makan").amount.minor(), 25_000);
        assert_eq!(p("bensin 25000").amount.minor(), 25_000);
        assert_eq!(p("sewa 1.250.000").amount.minor(), 1_250_000);
        assert_eq!(p("laptop 12 juta").amount.minor(), 12_000_000);
    }

    #[test]
    fn decimals_with_multiplier() {
        assert_eq!(p("gaji 1,5 juta").amount.minor(), 1_500_000);
        assert_eq!(p("gaji 1.5jt").amount.minor(), 1_500_000);
        assert_eq!(p("2,75jt").amount.minor(), 2_750_000);
        assert_eq!(p("1,5k").amount.minor(), 1_500);
        assert_eq!(p("0,0004 juta").amount.minor(), 400);
    }

    #[test]
    fn income_words_set_the_kind() {
        assert_eq!(p("gaji 5jt").kind, TxKind::Income);
        assert_eq!(p("kopi 5k").kind, TxKind::Expense);
        assert_eq!(p("gaji 5jt").note, "gaji");
    }

    #[test]
    fn amounts_that_look_like_money_beat_bare_counts() {
        let q = p("beli 2 galon 20k");
        assert_eq!(q.amount.minor(), 20_000);
        assert_eq!(q.note, "beli 2 galon");
        assert_eq!(p("bensin 25000 2 liter").amount.minor(), 25_000);
    }

    #[test]
    fn rejects_garbage_zero_and_overflow() {
        for bad in [
            "",
            "kopi",
            "0",
            "0k",
            "1,2,3k",
            "1..5",
            "abc 3x",
            "9999999999999999999999 jt",
        ] {
            assert!(
                parse_quick_add(bad, idr()).is_err(),
                "{bad:?} should be rejected"
            );
        }
        assert!(parse_quick_add("5k", Currency::new("USD", 2).unwrap()).is_err());
    }
}
