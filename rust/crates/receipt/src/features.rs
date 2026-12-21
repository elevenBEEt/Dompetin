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
    /// Some digits were read as look-alike letters ("2S7.500") and put back: never shown without asking.
    pub repaired: bool,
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
    "glued",
    "repaired",
    "near_mark",
    "paid_change_fits",
    "sum_of_two",
    "sum_of_above",
    "total_within_3",
    "strong_within_3",
    "kw_total",
    "kw_round",
    "kw_final",
    "kw_quantity",
    "kw_paid",
    "after_last_total",
    "label_side",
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
const HEAD: usize = 47;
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
    /// Touches letters that aren't "Rp": "Rn6.900", "RM7.00".
    glued: bool,
    repaired: bool,
    /// Follows something that looks like a misread "Rp": "Rn", "Ro", "Ap", "RP".
    near_mark: bool,
}

fn ends_with_mark(before: &str) -> bool {
    let lower = before.trim_end_matches([' ', '.', ':']).to_lowercase();
    let preceded_ok = |rest: &str| !rest.chars().last().is_some_and(char::is_alphabetic);
    lower
        .strip_suffix("rp")
        .or_else(|| lower.strip_suffix("idr"))
        .is_some_and(preceded_ok)
}

/// OCR reads digits as look-alike letters: "2S7.500", "1O.000", "6.9OO". Put them back, but only inside a token that is
/// clearly a grouped price already (a separator and mostly digits), so words and codes stay as they are.
fn repair(text: &str) -> (String, bool) {
    let mut out = String::with_capacity(text.len());
    let mut changed = false;
    for part in text.split_inclusive(' ') {
        let word = part.trim_end_matches(' ');
        // A leading "Rp" isn't part of the number.
        let start = word
            .char_indices()
            .find(|(_, c)| c.is_ascii_digit())
            .map_or(word.len(), |(i, _)| i);
        let (head, tail) = word.split_at_checked(start).unwrap_or((word, ""));
        let digits = tail.chars().filter(char::is_ascii_digit).count();
        let odd = tail
            .chars()
            .filter(|c| matches!(c, 'O' | 'o' | 'l' | 'I' | 'S' | 'B'))
            .count();
        let only = tail.chars().all(|c| {
            c.is_ascii_digit() || matches!(c, '.' | ',' | 'O' | 'o' | 'l' | 'I' | 'S' | 'B')
        });
        let fixed: String = tail
            .chars()
            .map(|c| match c {
                'O' | 'o' => '0',
                'l' | 'I' => '1',
                'S' => '5',
                'B' => '8',
                c => c,
            })
            .collect();
        let ends_in_group = fixed
            .rsplit(['.', ','])
            .next()
            .is_some_and(|g| g.len() == 3 || g.len() == 2);
        if odd > 0
            && digits > odd
            && only
            && tail.contains(['.', ','])
            && ends_in_group
            && amount::parse_amount(&fixed).is_some()
        {
            out.push_str(head);
            out.push_str(&fixed);
            changed = true;
        } else {
            out.push_str(word);
        }
        if part.ends_with(' ') {
            out.push(' ');
        }
    }
    (out, changed)
}

fn looks_like_mark(before: &str) -> bool {
    let word: String = before
        .trim_end_matches([' ', '.', ':'])
        .chars()
        .rev()
        .take_while(|c| c.is_alphabetic())
        .collect::<String>()
        .to_lowercase();
    // Reversed: "rp" is "pr".
    matches!(
        word.as_str(),
        "pr" | "nr"
            | "or"
            | "qr"
            | "pa"
            | "pk"
            | "pn"
            | "pb"
            | "pf"
            | "br"
            | "dr"
            | "rdi"
            | "rdl"
            | "r"
    )
}

/// All plausible amounts on one row (times, dates, percentages and quantities skipped).
fn row_tokens(text: &str) -> Vec<Token> {
    let (fixed, _) = repair(text);
    let original = amount::join_split_groups(text);
    let joined = amount::join_split_groups(&fixed);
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
        if matches!(before, Some(':' | '/')) && !tok.contains(['.', ',']) {
            continue;
        }
        if matches!(before, Some('/')) || matches!(after, Some(':' | '/' | '%' | 'x' | 'X')) {
            continue;
        }
        let prefix = joined.get(..start).unwrap_or("");
        let marked = ends_with_mark(prefix);
        let glued = before.is_some_and(char::is_alphabetic) && !marked;
        // Letters stuck to a number make a code ("A1234") unless it is written like a price ("Rn6.900").
        let glued_letters = prefix
            .chars()
            .rev()
            .take_while(|c| c.is_alphabetic())
            .count();
        if glued && (glued_letters > 3 || !tok.contains(['.', ','])) {
            continue;
        }
        let Some(value) = amount::parse_amount(&tok) else {
            continue;
        };
        let t = tok.trim_matches(|c: char| !c.is_ascii_digit());
        let last_sep = t.rfind(['.', ',']);
        let decimals = last_sep.is_some_and(|p| t.len().saturating_sub(p) == 3);
        let grouped = t.contains(['.', ',']) && !(decimals && t.matches(['.', ',']).count() == 1);
        let lower = prefix.trim_end_matches([' ', '.', ':']).to_lowercase();
        let minus = lower.ends_with('-') || lower.ends_with("-rp") || before == Some('-');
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
            glued,
            repaired: !original.contains(tok.as_str()),
            near_mark: !marked && looks_like_mark(prefix),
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

    let words: Vec<Vec<String>> = rows
        .iter()
        .map(|r| {
            r.text
                .to_lowercase()
                .split(|c: char| !c.is_alphabetic())
                .filter(|w| !w.is_empty())
                .map(str::to_string)
                .collect()
        })
        .collect();
    let last_total = labels
        .iter()
        .rposition(|l| matches!(l, Some(Label::Total | Label::TotalStrong)));
    // Sen and cents are dropped when reading, so sums may be one off per number.
    let near = |a: i64, b: i64| a.checked_sub(b).is_some_and(|d| d.unsigned_abs() <= 1);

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
        // The words that say what an amount is: its own row's, or the row above when this one has none.
        let own = words.get(i).map_or(&[][..], Vec::as_slice);
        let context: Vec<&str> = if own.iter().any(|w| w.len() > 3) {
            own.iter().map(String::as_str).collect()
        } else {
            above
                .and_then(|a| words.get(a))
                .into_iter()
                .flatten()
                .chain(own)
                .map(String::as_str)
                .collect()
        };
        let says = |list: &[&str]| context.iter().any(|w| list.contains(w));
        let label_within_3 = |want: &[Label]| {
            (i.saturating_sub(3)..=i).any(|r| {
                labels
                    .get(r)
                    .copied()
                    .flatten()
                    .is_some_and(|l| want.contains(&l))
            })
        };
        for (k, t) in toks.iter().enumerate() {
            let below_values = || {
                tokens
                    .iter()
                    .skip(i.saturating_add(1))
                    .take(6)
                    .flatten()
                    .map(|o| o.value)
            };
            // Paid − change = this, all three printed, the other two further down.
            let paid_change_fits = t.value > 0
                && below_values().any(|paid| {
                    paid > t.value
                        && below_values()
                            .any(|c| c > 0 && paid.checked_sub(c).is_some_and(|n| near(n, t.value)))
                });
            let above_values: Vec<i64> = tokens
                .iter()
                .take(i)
                .rev()
                .take(8)
                .flatten()
                .map(|o| o.value)
                .filter(|v| *v > 0)
                .collect();
            let sum_of_two = t.value > 0
                && above_values.iter().enumerate().any(|(n, a)| {
                    above_values
                        .iter()
                        .skip(n.saturating_add(1))
                        .any(|b| a.checked_add(*b).is_some_and(|s| near(s, t.value)))
                });
            // The items' prices add up to it: a run of rightmost amounts directly above.
            let mut running = 0i64;
            let mut sum_of_above = false;
            for (n, ts) in tokens
                .iter()
                .take(i)
                .rev()
                .filter(|ts| !ts.is_empty())
                .take(25)
                .enumerate()
            {
                let Some(next) = ts.last().and_then(|o| running.checked_add(o.value)) else {
                    break;
                };
                running = next;
                if n >= 1 && t.value > 0 && near(running, t.value) {
                    sum_of_above = true;
                    break;
                }
            }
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
                b(t.glued),
                b(t.repaired),
                b(t.near_mark),
                b(paid_change_fits),
                b(sum_of_two),
                b(sum_of_above),
                b(label_within_3(&[Label::Total, Label::TotalStrong])),
                b(label_within_3(&[Label::TotalStrong])),
                b(says(&["total", "ttl", "jumlah", "tot"])),
                b(says(&[
                    "round",
                    "rounding",
                    "rounded",
                    "pembulatan",
                    "bulat",
                ])),
                b(says(&[
                    "nett", "net", "netto", "final", "payable", "due", "dibayar", "tagihan",
                    "grand",
                ])),
                b(says(&[
                    "qty", "item", "items", "quantity", "pcs", "brg", "barang",
                ])),
                b(says(&[
                    "paid",
                    "payment",
                    "cash",
                    "tunai",
                    "bayar",
                    "change",
                    "kembali",
                    "kembalian",
                ])),
                f(last_total.map_or(-1.0, |l| (i as f64 - l as f64).clamp(-10.0, 10.0))),
                b(own.iter().any(|w| w.len() > 3)),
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
                repaired: t.repaired,
                features: v,
            });
        }
    }
    out
}
