//! Every amount printed on a receipt, described by numbers a trained model scores (ADR 0010).
//!
//! The same code produces the training data (through `tools/receipt-model`) and runs in the app, so the model sees
//! exactly what it was trained on. Features are layout facts (label on the row or above it, text size, position,
//! "Rp" mark, ID-shaped digits) and the hand-written rules' own pick, which the model learns when to trust.

use crate::amount;
use crate::date;
use crate::label::{Label, classify};
use crate::{Extraction, Row, Tier};

/// One amount on the receipt: its value, its row and its feature vector.
#[derive(Debug, Clone, PartialEq)]
pub struct Candidate {
    pub value: i64,
    pub row: usize,
    pub features: [f32; FEATURES],
}

const LABELS: usize = 11;

/// Names of the features, in vector order (written into the training data header and checked by the tool).
pub const FEATURE_NAMES: [&str; FEATURES] = [
    "marked",
    "grouped",
    "decimals",
    "log_value",
    "digits",
    "under_1000",
    "round_100",
    "round_1000",
    "minus",
    "rightmost",
    "token_x",
    "row_y",
    "row_height",
    "row_center",
    "row_right",
    "row_has_date",
    "row_long_digits",
    "row_amounts",
    "row_letters",
    "id_shaped",
    "is_max",
    "value_rank",
    "same_value_rows",
    "from_bottom",
    "rules_pick",
    "rules_high",
    "rules_medium",
    "rules_low",
    "eq_cash_minus_change",
    "eq_sub_plus_tax",
    "eq_subtotal",
    "above_has_amount",
    "lab_none",
    "lab_total_strong",
    "lab_total",
    "lab_subtotal",
    "lab_tax",
    "lab_discount",
    "lab_cash",
    "lab_tender",
    "lab_change",
    "lab_ignore",
    "lab_identifier",
    "above_none",
    "above_total_strong",
    "above_total",
    "above_subtotal",
    "above_tax",
    "above_discount",
    "above_cash",
    "above_tender",
    "above_change",
    "above_ignore",
    "above_identifier",
    "below_none",
    "below_total_strong",
    "below_total",
    "below_subtotal",
    "below_tax",
    "below_discount",
    "below_cash",
    "below_tender",
    "below_change",
    "below_ignore",
    "below_identifier",
];
const HEAD: usize = 32;
const ABOVE: usize = HEAD + LABELS;
const BELOW: usize = ABOVE + LABELS;
pub const FEATURES: usize = BELOW + LABELS;

fn label_index(label: Option<Label>) -> usize {
    match label {
        None => 0,
        Some(Label::TotalStrong) => 1,
        Some(Label::Total) => 2,
        Some(Label::Subtotal) => 3,
        Some(Label::Tax) => 4,
        Some(Label::Discount) => 5,
        Some(Label::Cash) => 6,
        Some(Label::Tender) => 7,
        Some(Label::Change) => 8,
        Some(Label::Ignore) => 9,
        Some(Label::Identifier) => 10,
    }
}

/// An amount token found in a row's text.
struct Token {
    value: i64,
    /// Character offset of the token's start, as a fraction of the row text.
    at: f64,
    marked: bool,
    grouped: bool,
    decimals: bool,
    minus: bool,
    digits: usize,
}

fn ends_with_mark(before: &str) -> bool {
    let lower = before.trim_end_matches([' ', '.', ':']).to_lowercase();
    let preceded_ok = |rest: &str| !rest.chars().last().is_some_and(char::is_alphabetic);
    lower
        .strip_suffix("rp")
        .or_else(|| lower.strip_suffix("idr"))
        .is_some_and(preceded_ok)
}

/// All plausible amounts on one row (times, dates, percentages and quantities skipped).
fn row_tokens(text: &str) -> Vec<Token> {
    let joined = amount::join_split_groups(text);
    let total_chars = joined.chars().count().max(1);
    let mut out = Vec::new();
    let mut search_from = 0usize;
    for (tok, before, after) in amount::tokens(&joined) {
        // Byte offset of this token (tokens come left to right).
        let Some(rel) = joined.get(search_from..).and_then(|s| s.find(tok.as_str())) else {
            continue;
        };
        let start = search_from.saturating_add(rel);
        search_from = start.saturating_add(tok.len());
        if matches!(before, Some(':' | '/')) || matches!(after, Some(':' | '/' | '%' | 'x' | 'X')) {
            continue;
        }
        let prefix = joined.get(..start).unwrap_or("");
        let marked = ends_with_mark(prefix);
        if before.is_some_and(char::is_alphabetic) && !marked {
            continue;
        }
        let Some(value) = amount::parse_amount(&tok) else {
            continue;
        };
        let t = tok.trim_matches(|c: char| !c.is_ascii_digit());
        let last_sep = t.rfind(['.', ',']);
        let decimals = last_sep.is_some_and(|p| t.len().saturating_sub(p) == 3);
        let grouped = t.contains(['.', ',']) && !(decimals && t.matches(['.', ',']).count() == 1);
        let minus = prefix
            .trim_end_matches([' ', '.', ':'])
            .to_lowercase()
            .ends_with(['-'])
            || prefix.to_lowercase().trim_end().ends_with("-rp")
            || before == Some('-');
        let chars_before = prefix.chars().count();
        #[allow(clippy::cast_precision_loss)]
        let at = chars_before as f64 / total_chars as f64;
        out.push(Token {
            value,
            at,
            marked,
            grouped,
            decimals,
            minus,
            digits: value.to_string().len(),
        });
    }
    out
}

fn long_digit_run(text: &str) -> bool {
    let mut run = 0usize;
    for c in text.chars() {
        if c.is_ascii_digit() {
            run = run.saturating_add(1);
            if run >= 8 {
                return true;
            }
        } else {
            run = 0;
        }
    }
    false
}

fn b(x: bool) -> f32 {
    if x { 1.0 } else { 0.0 }
}

#[allow(clippy::cast_possible_truncation, clippy::cast_precision_loss)]
fn f(x: f64) -> f32 {
    x as f32
}

/// Every amount candidate on the receipt, with its features. `rules` is the hand-written parser's reading of the
/// same rows (its pick and cross-checks are features).
#[allow(clippy::cast_precision_loss)]
pub fn total_candidates(rules: &Extraction) -> Vec<Candidate> {
    let rows: &[Row] = &rules.rows;
    if rows.is_empty() {
        return Vec::new();
    }
    let labels: Vec<Option<Label>> = rows.iter().map(|r| classify(&r.text)).collect();
    let tokens: Vec<Vec<Token>> = rows.iter().map(|r| row_tokens(&r.text)).collect();
    let page_left = rows.iter().map(|r| r.left).min().unwrap_or(0);
    let page_right = rows.iter().map(|r| r.right).max().unwrap_or(0);
    let page_top = rows.iter().map(|r| r.top).min().unwrap_or(0);
    let page_bottom = rows.iter().map(|r| r.bottom).max().unwrap_or(0);
    let width = (f64::from(page_right) - f64::from(page_left)).max(1.0);
    let height = (f64::from(page_bottom) - f64::from(page_top)).max(1.0);
    let mut heights: Vec<f64> = rows
        .iter()
        .map(|r| (f64::from(r.bottom) - f64::from(r.top)).max(1.0))
        .collect();
    heights.sort_by(f64::total_cmp);
    let median_h = heights.get(heights.len() / 2).copied().unwrap_or(1.0);

    let mut values: Vec<i64> = tokens.iter().flatten().map(|t| t.value).collect();
    values.sort_unstable();
    values.dedup();
    let max_value = values.last().copied().unwrap_or(0);
    let cash_net = match (rules.cash, rules.change) {
        (Some(c), Some(k)) if c >= k => c.checked_sub(k),
        _ => None,
    };
    let sub_tax = rules
        .subtotal
        .and_then(|s| s.checked_add(rules.tax.unwrap_or(0)));
    let rules_total = rules.total.as_ref();

    let mut out = Vec::new();
    for (i, row) in rows.iter().enumerate() {
        let toks = tokens.get(i).map_or(&[][..], Vec::as_slice);
        let above = i.checked_sub(1);
        let above_label = above.and_then(|a| labels.get(a).copied().flatten());
        let above_has_amount = above
            .and_then(|a| tokens.get(a))
            .is_some_and(|t| !t.is_empty());
        let below_label = labels.get(i.saturating_add(1)).copied().flatten();
        let below_exists = i.saturating_add(1) < rows.len();
        let row_h = (f64::from(row.bottom) - f64::from(row.top)).max(1.0);
        let row_centre = (f64::from(row.left) + f64::from(row.right)) / 2.0;
        let letters = row.text.chars().filter(|c| c.is_alphabetic()).count();
        let has_date = !date::find_dates(&row.text).is_empty();
        let long_digits = long_digit_run(&row.text);
        for (k, t) in toks.iter().enumerate() {
            let same_rows = tokens
                .iter()
                .filter(|ts| ts.iter().any(|o| o.value == t.value))
                .count();
            let rank = values.iter().rev().position(|v| *v == t.value).unwrap_or(0);
            let picked = rules_total.is_some_and(|r| r.value == t.value);
            let mut v = [0.0f32; FEATURES];
            let head: [f32; HEAD] = [
                b(t.marked),
                b(t.grouped),
                b(t.decimals),
                f((t.value as f64).max(1.0).log10()),
                f(t.digits as f64),
                b(t.value < 1_000),
                b(t.value % 100 == 0),
                b(t.value % 1_000 == 0),
                b(t.minus),
                b(k.saturating_add(1) == toks.len()),
                f(t.at),
                f((f64::from(row.top) - f64::from(page_top)) / height),
                f(row_h / median_h),
                f(((row_centre - f64::from(page_left)) / width - 0.5).abs()),
                f((f64::from(row.right) - f64::from(page_left)) / width),
                b(has_date),
                b(long_digits),
                f(toks.len() as f64),
                f(letters as f64),
                b(t.digits >= 8 && !t.grouped),
                b(t.value == max_value),
                f(rank as f64),
                f(same_rows as f64),
                f(rows.len().saturating_sub(i) as f64),
                b(picked),
                b(picked && rules_total.is_some_and(|r| r.tier == Tier::High)),
                b(picked && rules_total.is_some_and(|r| r.tier == Tier::Medium)),
                b(picked && rules_total.is_some_and(|r| r.tier == Tier::Low)),
                b(cash_net == Some(t.value)),
                b(sub_tax == Some(t.value)),
                b(rules.subtotal == Some(t.value)),
                b(above_has_amount),
            ];
            for (slot, x) in v.iter_mut().zip(head) {
                *slot = x;
            }
            let set = |v: &mut [f32; FEATURES], at: usize| {
                if let Some(s) = v.get_mut(at) {
                    *s = 1.0;
                }
            };
            set(
                &mut v,
                HEAD.saturating_add(label_index(labels.get(i).copied().flatten())),
            );
            if above.is_some() {
                set(&mut v, ABOVE.saturating_add(label_index(above_label)));
            }
            if below_exists {
                set(&mut v, BELOW.saturating_add(label_index(below_label)));
            }
            out.push(Candidate {
                value: t.value,
                row: i,
                features: v,
            });
        }
    }
    out
}
