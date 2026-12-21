//! Receipt parser (PRD §20.2 step 4, §20.4). Pure and deterministic: OCR lines in, candidates out.
//!
//! It never invents a value: a field it can't find stays `None`, an ambiguous date is reported, not guessed,
//! and every field carries a confidence *tier* (not a probability) plus the row it came from, so the UI can
//! show the evidence and ask the user to check anything that isn't certain.
//! Amounts are whole rupiah (IDR, scale 0); sen are dropped.

mod amount;
mod date;
mod label;

pub use amount::parse_amount;
pub use date::{DateMatch, find_dates};

use label::{Label, classify};

/// Bumped whenever parsing behaviour changes; stored with every receipt for reproducibility.
pub const PARSER_VERSION: u32 = 1;

/// One OCR line with its bounding box in image pixels.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct OcrLine {
    pub text: String,
    pub left: i32,
    pub top: i32,
    pub right: i32,
    pub bottom: i32,
}

/// A visual row: OCR lines that sit side by side ("TOTAL" … "25.000"), left to right.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Row {
    pub text: String,
    pub left: i32,
    pub top: i32,
    pub right: i32,
    pub bottom: i32,
}

/// How sure the parser is about a field. Not a calibrated probability.
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
pub enum Tier {
    Low,
    Medium,
    High,
}

/// A found value, the row it came from and how sure we are.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Field<T> {
    pub value: T,
    pub row: usize,
    pub tier: Tier,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Warning {
    /// No amount at all could be read.
    NoTotal,
    /// No "Total" label: the amount is a best guess.
    NoTotalLabel,
    /// Several totals with different amounts.
    TotalsDisagree,
    /// Cash minus change doesn't match the total.
    CashChangeMismatch,
    /// A date that could be read two ways (e.g. 03/04/24); its text is kept, the date left empty.
    AmbiguousDate(String),
    NoDate,
    NoMerchant,
}

#[derive(Debug, Clone, PartialEq, Eq, Default)]
pub struct Extraction {
    pub rows: Vec<Row>,
    pub merchant: Option<Field<String>>,
    pub total: Option<Field<i64>>,
    /// Days since 1970-01-01.
    pub date: Option<Field<i64>>,
    pub subtotal: Option<i64>,
    pub tax: Option<i64>,
    pub cash: Option<i64>,
    pub change: Option<i64>,
    /// Keyword category guess ("groceries", "food", …), always low confidence; rules and history come first.
    pub category_hint: Option<String>,
    pub warnings: Vec<Warning>,
}

/// Groups lines into rows by vertical overlap, then reads the receipt.
pub fn parse_receipt(lines: &[OcrLine]) -> Extraction {
    let rows = group_rows(lines);
    let mut out = Extraction {
        rows,
        ..Extraction::default()
    };
    find_total(&mut out);
    find_date(&mut out);
    find_merchant(&mut out);
    out.category_hint = category_hint(&out);
    out
}

fn center(top: i32, bottom: i32) -> i64 {
    (i64::from(top).saturating_add(i64::from(bottom))) / 2
}

fn group_rows(lines: &[OcrLine]) -> Vec<Row> {
    let mut sorted: Vec<&OcrLine> = lines.iter().filter(|l| !l.text.trim().is_empty()).collect();
    sorted.sort_by_key(|l| (center(l.top, l.bottom), l.left));
    let mut rows: Vec<Vec<&OcrLine>> = Vec::new();
    for line in sorted {
        let c = center(line.top, line.bottom);
        let joined = rows.last_mut().filter(|row| {
            row.iter().any(|o| {
                let half = (i64::from(o.bottom).saturating_sub(i64::from(o.top))).max(1) / 2;
                (center(o.top, o.bottom).saturating_sub(c)).abs() <= half
            })
        });
        match joined {
            Some(row) => row.push(line),
            None => rows.push(vec![line]),
        }
    }
    rows.into_iter()
        .map(|mut row| {
            row.sort_by_key(|l| l.left);
            Row {
                text: row
                    .iter()
                    .map(|l| l.text.trim())
                    .collect::<Vec<_>>()
                    .join("  "),
                left: row.iter().map(|l| l.left).min().unwrap_or(0),
                top: row.iter().map(|l| l.top).min().unwrap_or(0),
                right: row.iter().map(|l| l.right).max().unwrap_or(0),
                bottom: row.iter().map(|l| l.bottom).max().unwrap_or(0),
            }
        })
        .collect()
}

/// The amount printed on a row (rightmost number), or on the next row when the label stands alone.
fn row_amount(rows: &[Row], i: usize) -> Option<(i64, usize)> {
    let here = rows.get(i)?;
    if let Some(a) = amount::rightmost_amount(&here.text) {
        return Some((a, i));
    }
    let next_i = i.checked_add(1)?;
    let next = rows.get(next_i)?;
    if classify(&next.text).is_none() {
        amount::rightmost_amount(&next.text).map(|a| (a, next_i))
    } else {
        None
    }
}

fn find_total(out: &mut Extraction) {
    let rows = &out.rows;
    let mut strong: Vec<(i64, usize)> = Vec::new();
    let mut plain: Vec<(i64, usize)> = Vec::new();
    let mut tender: Option<i64> = None;
    let mut discount: Option<i64> = None;
    for (i, row) in rows.iter().enumerate() {
        let Some(label) = classify(&row.text) else {
            continue;
        };
        let Some((amount, at)) = row_amount(rows, i) else {
            continue;
        };
        match label {
            Label::TotalStrong if amount > 0 => strong.push((amount, at)),
            Label::Total if amount > 0 => plain.push((amount, at)),
            Label::Subtotal => out.subtotal = out.subtotal.or(Some(amount)),
            Label::Tax => out.tax = out.tax.unwrap_or(0).checked_add(amount),
            Label::Discount => discount = discount.unwrap_or(0).checked_add(amount),
            Label::Cash => out.cash = out.cash.or(Some(amount)),
            Label::Tender => tender = tender.or(Some(amount)),
            Label::Change => out.change = out.change.or(Some(amount)),
            _ => {}
        }
    }
    let paid_net = match (out.cash, out.change) {
        (Some(c), Some(k)) if c >= k => c.checked_sub(k),
        _ => None,
    };

    let (group, base) = if !strong.is_empty() {
        (strong, Tier::High)
    } else {
        (plain, Tier::Medium)
    };
    let total = if let Some(&(last, row)) = group.last() {
        let mut tier = base;
        if group.iter().any(|(a, _)| *a != last) {
            out.warnings.push(Warning::TotalsDisagree);
            tier = Tier::Low;
        }
        // Overflow just means "no cross-check", never a wrapped amount.
        let sums = out
            .subtotal
            .and_then(|s| s.checked_add(out.tax.unwrap_or(0)))
            .and_then(|s| s.checked_sub(discount.unwrap_or(0)));
        match paid_net {
            Some(n) if n == last => tier = tier.max(Tier::High),
            Some(n) if out.change.unwrap_or(0) > 0 && n != last => {
                out.warnings.push(Warning::CashChangeMismatch);
                tier = Tier::Low;
            }
            _ => {
                if sums == Some(last) && tier == Tier::Medium {
                    tier = Tier::High;
                }
            }
        }
        Some(Field {
            value: last,
            row,
            tier,
        })
    } else if let Some(n) = paid_net.filter(|n| *n > 0) {
        out.warnings.push(Warning::NoTotalLabel);
        let row = rows
            .iter()
            .position(|r| classify(&r.text) == Some(Label::Cash))
            .unwrap_or(0);
        Some(Field {
            value: n,
            row,
            tier: Tier::Medium,
        })
    } else if let Some(t) = tender.filter(|t| *t > 0) {
        out.warnings.push(Warning::NoTotalLabel);
        let row = rows
            .iter()
            .position(|r| classify(&r.text) == Some(Label::Tender))
            .unwrap_or(0);
        Some(Field {
            value: t,
            row,
            tier: Tier::Low,
        })
    } else {
        // Last resort: the largest amount on a row that isn't change, cash, a count or a date.
        let best = rows
            .iter()
            .enumerate()
            .filter(|(_, r)| matches!(classify(&r.text), None | Some(Label::Total)))
            .filter(|(_, r)| date::find_dates(&r.text).is_empty())
            .filter_map(|(i, r)| amount::rightmost_amount(&r.text).map(|a| (a, i)))
            .max_by_key(|(a, _)| *a);
        best.map(|(a, i)| {
            out.warnings.push(Warning::NoTotalLabel);
            Field {
                value: a,
                row: i,
                tier: Tier::Low,
            }
        })
    };
    if total.is_none() {
        out.warnings.push(Warning::NoTotal);
    }
    out.total = total;
}

fn find_date(out: &mut Extraction) {
    let mut ambiguous: Option<String> = None;
    for (i, row) in out.rows.iter().enumerate() {
        for m in date::find_dates(&row.text) {
            match m {
                DateMatch::Exact { day, named } => {
                    out.date = Some(Field {
                        value: day,
                        row: i,
                        tier: if named { Tier::High } else { Tier::Medium },
                    });
                    return;
                }
                DateMatch::Ambiguous(text) => {
                    ambiguous.get_or_insert(text);
                }
            }
        }
    }
    out.warnings.push(match ambiguous {
        Some(text) => Warning::AmbiguousDate(text),
        None => Warning::NoDate,
    });
}

const NOT_MERCHANT: &[&str] = &[
    "jl", "jl.", "jln", "jalan", "telp", "tel", "tlp", "phone", "hp", "npwp", "kasir", "cashier",
    "struk", "receipt", "invoice", "nota", "www", "http", ".com", "@", "alamat", "no.", "kec.",
    "kel.", "rt", "rw", "selamat", "welcome", "terima", "thank", "order", "meja", "table", "bill",
    "trx", "kode", "pos",
];

fn find_merchant(out: &mut Extraction) {
    let found = out.rows.iter().enumerate().take(6).find_map(|(i, row)| {
        let text = row.text.trim();
        let lower = text.to_lowercase();
        let letters = text.chars().filter(|c| c.is_alphabetic()).count();
        let digits = text.chars().filter(|c| c.is_ascii_digit()).count();
        let words: Vec<&str> = lower
            .split(|c: char| c.is_whitespace() || c == ':' || c == ',')
            .collect();
        let bad = NOT_MERCHANT.iter().any(|k| {
            if k.len() <= 3 && !k.contains('.') {
                words.contains(k)
            } else {
                lower.contains(k)
            }
        });
        let ok = letters >= 3
            && digits.saturating_mul(2) < letters
            && !bad
            && classify(text).is_none()
            && date::find_dates(text).is_empty();
        ok.then(|| (i, tidy_name(text)))
    });
    match found {
        Some((i, name)) => {
            out.merchant = Some(Field {
                value: name,
                row: i,
                tier: if i <= 2 { Tier::Medium } else { Tier::Low },
            });
        }
        None => out.warnings.push(Warning::NoMerchant),
    }
}

/// "  INDOMARET   PONDOK  " → "Indomaret Pondok"; mixed-case names are kept as printed.
fn tidy_name(text: &str) -> String {
    let words: Vec<&str> = text
        .split_whitespace()
        .map(|w| w.trim_matches(|c: char| !c.is_alphanumeric() && c != '&' && c != '\''))
        .filter(|w| !w.is_empty())
        .collect();
    let all_caps = text
        .chars()
        .filter(|c| c.is_alphabetic())
        .all(char::is_uppercase);
    words
        .iter()
        .map(|w| {
            if !all_caps || w.chars().count() <= 2 {
                return (*w).to_string();
            }
            let mut cs = w.chars();
            match cs.next() {
                Some(f) => f
                    .to_uppercase()
                    .chain(cs.flat_map(char::to_lowercase))
                    .collect(),
                None => String::new(),
            }
        })
        .collect::<Vec<_>>()
        .join(" ")
}

const HINTS: &[(&str, &[&str])] = &[
    (
        "groceries",
        &[
            "indomaret",
            "alfamart",
            "alfamidi",
            "superindo",
            "hypermart",
            "transmart",
            "lotte mart",
            "giant",
            "hero",
            "supermarket",
            "minimarket",
            "swalayan",
            "grocer",
            "ranch market",
            "farmers market",
            "yogya",
            "lawson",
            "familymart",
            "circle k",
            "mart",
        ],
    ),
    (
        "food",
        &[
            "resto",
            "restaurant",
            "rumah makan",
            "warung",
            "cafe",
            "café",
            "coffee",
            "kopi",
            "bakery",
            "bakso",
            "mie ",
            "sate",
            "pizza",
            "burger",
            "kfc",
            "mcdonald",
            "starbucks",
            "chatime",
            "solaria",
            "padang",
            "ayam",
            "food",
            "kitchen",
            "dimsum",
            "sushi",
            "ramen",
            "boba",
            "tea",
        ],
    ),
    (
        "transport",
        &[
            "spbu",
            "pertamina",
            "shell",
            "parkir",
            "parking",
            "tol ",
            "grab",
            "gojek",
            "bluebird",
            "taxi",
            "krl",
            "mrt",
            "transjakarta",
            "bensin",
        ],
    ),
    (
        "health",
        &[
            "apotek",
            "apotik",
            "pharmacy",
            "klinik",
            "clinic",
            "kimia farma",
            "guardian",
            "watsons",
            "century",
            "rumah sakit",
            "hospital",
        ],
    ),
    (
        "shopping",
        &[
            "matahari",
            "uniqlo",
            "h&m",
            "ace hardware",
            "ikea",
            "miniso",
            "zara",
            "sport",
            "fashion",
            "department store",
        ],
    ),
];

fn category_hint(out: &Extraction) -> Option<String> {
    let head: String = out
        .rows
        .iter()
        .take(6)
        .map(|r| r.text.to_lowercase())
        .collect::<Vec<_>>()
        .join(" ");
    let merchant = out
        .merchant
        .as_ref()
        .map(|m| m.value.to_lowercase())
        .unwrap_or_default();
    let hay = format!("{merchant} {head} ");
    HINTS
        .iter()
        .find(|(_, words)| words.iter().any(|w| hay.contains(w)))
        .map(|(c, _)| (*c).to_string())
}
