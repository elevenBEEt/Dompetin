//! Two readings of the same photo, as it is and after the gentle clean-up (ADR 0011), combined field by field.
//! The two texts are never mixed: each is parsed on its own, then the surer answer wins. When the readings differ, the
//! user is asked. When they agree nothing gets surer: one text reader can make the same mistake twice.

use crate::{Extraction, Field, OcrLine, Row, Tier, Warning, parse_scored};

/// Reads a receipt from both readings. Coordinates must be of the same image size. An empty reading is ignored.
pub fn parse_readings(original: &[OcrLine], cleaned: &[OcrLine]) -> Extraction {
    let mut out = best_of(original, cleaned);
    crate::money::apply(&mut out);
    out
}

fn best_of(original: &[OcrLine], cleaned: &[OcrLine]) -> Extraction {
    let (first, first_score) = parse_scored(original);
    if cleaned.is_empty() {
        return first;
    }
    let (second, second_score) = parse_scored(cleaned);
    if original.is_empty() {
        return second;
    }
    // Both copies show the same receipt, so the model's scores for their amounts can be compared directly.
    let cleaned_total_better = first_score.zip(second_score).map(|(f, s)| s > f);
    combine(first, second, cleaned_total_better)
}

/// The surer field (the original's when equally sure) and whether it came from the second reading.
fn surer<T>(
    first: Option<Field<T>>,
    second: Option<Field<T>>,
    same: impl Fn(&T, &T) -> bool,
) -> Option<(Field<T>, bool)> {
    match (first, second) {
        (None, None) => None,
        (Some(f), None) => Some((ask(f), false)),
        (None, Some(s)) => Some((ask(s), true)),
        (Some(f), Some(s)) => {
            let agree = same(&f.value, &s.value);
            let from_second = s.tier > f.tier;
            let pick = if from_second { s } else { f };
            Some((if agree { pick } else { ask(pick) }, from_second))
        }
    }
}

fn ask<T>(mut field: Field<T>) -> Field<T> {
    field.tier = Tier::Low;
    field
}

fn same_name(a: &str, b: &str) -> bool {
    let plain = |s: &str| -> String {
        s.chars()
            .filter(|c| c.is_alphanumeric())
            .flat_map(char::to_lowercase)
            .collect()
    };
    plain(a) == plain(b)
}

fn combine(
    mut first: Extraction,
    mut second: Extraction,
    cleaned_total_better: Option<bool>,
) -> Extraction {
    let total = match (
        first.total.take(),
        second.total.take(),
        cleaned_total_better,
    ) {
        // Different amounts: show the one the model scores higher, and ask.
        (Some(f), Some(s), Some(better)) if f.value != s.value => {
            Some((ask(if better { s } else { f }), better))
        }
        (f, s, _) => surer(f, s, |a, b| a == b),
    };
    let date = surer(first.date.take(), second.date.take(), |a, b| a == b);
    // Two spellings of one shop differ easily, and asking each time gained nothing on the practice receipts: a name the
    // original is sure of stands.
    let shop = match first.merchant.take() {
        Some(f) if f.tier > Tier::Low => Some((f, false)),
        f => surer(f, second.merchant.take(), |a, b| same_name(a, b)),
    };
    // The reading that gave the total also gives the amounts and warnings that explain it.
    let swap = total.as_ref().is_some_and(|(_, s)| *s);
    let (mut out, other) = if swap {
        (second, first)
    } else {
        (first, second)
    };
    out.warnings.retain(|w| !about_date_or_shop(w));
    let from = |from_second: bool| from_second != swap;
    out.total = total.map(|(f, _)| f);
    if let Some((f, s)) = date {
        out.date = Some(if from(s) {
            bring(&mut out.rows, &other.rows, f)
        } else {
            f
        });
    } else {
        let unclear = other
            .warnings
            .iter()
            .find(|w| matches!(w, Warning::AmbiguousDate(_)))
            .cloned();
        out.warnings.push(unclear.unwrap_or(Warning::NoDate));
    }
    if let Some((f, s)) = shop {
        out.merchant = Some(if from(s) {
            bring(&mut out.rows, &other.rows, f)
        } else {
            f
        });
    } else {
        out.warnings.push(Warning::NoMerchant);
    }
    out.category_hint = out.category_hint.or(other.category_hint);
    out
}

fn about_date_or_shop(w: &Warning) -> bool {
    matches!(
        w,
        Warning::NoDate | Warning::NoMerchant | Warning::AmbiguousDate(_)
    )
}

/// Moves a field to rows that don't have its text yet: the line it was read from is added at the end.
fn bring<T>(rows: &mut Vec<Row>, from: &[Row], mut field: Field<T>) -> Field<T> {
    if let Some(row) = from.get(field.row) {
        field.row = rows.len();
        rows.push(row.clone());
    }
    field
}
