//! Receipt parser (PRD §20.2 step 4, §20.4). Pure and deterministic: OCR lines in, candidates out.
//!
//! It never invents a value: a field it can't find stays `None`, an ambiguous date is reported, not guessed,
//! and every field carries a confidence *tier* (not a probability) plus the row it came from, so the UI can
//! show the evidence and ask the user to check anything that isn't certain.
//! Amounts are whole rupiah (IDR, scale 0); sen are dropped.

mod amount;
mod date;
mod features;
mod label;
mod money;
mod readings;
mod scorer;
mod shop;
mod shop_model;
mod total_model;

pub use amount::parse_amount;
pub use date::{DateMatch, find_dates};
pub use features::{Candidate, FEATURE_NAMES, FEATURES, total_candidates};

pub use money::{Cash, Flow, Movement, money_movement};
pub use readings::parse_readings;
pub use shop::{SHOP_FEATURE_NAMES, SHOP_FEATURES, ShopCandidate, shop_candidates};

use label::{Label, classify};

/// Bumped whenever parsing behaviour changes; stored with every receipt for reproducibility.
pub const PARSER_VERSION: u32 = 8;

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

/// Reads a receipt. The rules read every field; the trained scorer then has the last word on the total.
pub fn parse_receipt(lines: &[OcrLine]) -> Extraction {
    let mut out = parse_scored(lines).0;
    money::apply(&mut out);
    out
}

/// Also the model's raw score of the total, to compare two readings of one receipt. `None` if the model didn't pick it.
fn parse_scored(lines: &[OcrLine]) -> (Extraction, Option<f64>) {
    let mut out = parse_receipt_rules(lines);
    let score = apply_total_model(&mut out);
    apply_shop_model(&mut out);
    (out, score)
}

/// Lets the model choose among the amounts printed on the receipt. Its confidence never overrules a receipt that
/// contradicts itself, and it never fills in a total the rules couldn't find unless it is sure.
fn apply_total_model(out: &mut Extraction) -> Option<f64> {
    let candidates: Vec<Candidate> = total_candidates(out)
        .into_iter()
        .filter(|c| c.value > 0)
        .collect();
    // Cash minus change is worked out, not printed: the model can only choose among printed amounts, so it stands.
    // Not when that line's digits had to be repaired: then the rules read a stump ("2S7.500" as 2).
    if out.total.as_ref().is_some_and(|t| {
        candidates
            .iter()
            .all(|c| c.value != t.value && !(c.row == t.row && c.repaired))
    }) {
        return None;
    }
    let (pick, mut tier, score) =
        total_model::MODEL.best(&candidates, |c| &c.features, |c| c.value)?;
    // An unsure guess is only worth showing (as "Check this") when the receipt itself calls that line a total.
    let labelled = || {
        let row = out.rows.get(pick.row);
        row.is_some_and(|r| matches!(classify(&r.text), Some(Label::TotalStrong | Label::Total)))
    };
    if out.total.is_none() && tier == Tier::Low && !labelled() {
        return None;
    }
    let contradicted = out
        .warnings
        .iter()
        .any(|w| matches!(w, Warning::TotalsDisagree | Warning::CashChangeMismatch));
    tier = guarded(tier, contradicted || pick.repaired, pick.value);
    out.warnings.retain(|w| match w {
        Warning::NoTotal => false,
        Warning::NoTotalLabel => tier == Tier::Low,
        _ => true,
    });
    out.total = Some(Field {
        value: pick.value,
        row: pick.row,
        tier,
    });
    Some(score)
}

/// Lets the model choose the shop among the top rows. A name printed after "Penerima" or "Merchant" stands: nothing
/// is stronger evidence than the receipt saying so.
fn apply_shop_model(out: &mut Extraction) {
    if labelled_merchant(out).is_some() {
        return;
    }
    let candidates = shop_candidates(out);
    let Some((pick, tier, _)) =
        shop_model::MODEL.best(&candidates, |c| &c.features, |c| c.value.clone())
    else {
        return;
    };
    // With nothing to compare against, the winner's share says nothing.
    let mut tier = if candidates.len() < 2 {
        Tier::Low
    } else {
        tier
    };
    if out.merchant.is_none() && tier == Tier::Low {
        return;
    }
    let brand = brand_above(out, &candidates, pick);
    if brand.is_some() {
        tier = tier.min(Tier::Medium);
    }
    let pick = brand.unwrap_or(pick);
    // An address or a till line can be the best of a header whose name is torn off, but it is never a sure name.
    if out
        .rows
        .get(pick.row)
        .is_some_and(|r| is_not_merchant(&r.text) || r.text.contains(": "))
    {
        tier = Tier::Low;
    }
    out.warnings.retain(|w| *w != Warning::NoMerchant);
    out.merchant = Some(Field {
        value: pick.value.clone(),
        row: pick.row,
        tier,
    });
}

/// "INDOTOKO" over "PT INDOTOKO PRISMA TAMA": people know the brand, not the company. The public training receipts are
/// Malaysian and never print "PT", so the model can't have learnt this.
fn brand_above<'a>(
    out: &Extraction,
    candidates: &'a [ShopCandidate],
    pick: &ShopCandidate,
) -> Option<&'a ShopCandidate> {
    let first = pick.value.split([' ', '.']).next()?.to_lowercase();
    if !matches!(first.as_str(), "pt" | "cv") {
        return None;
    }
    candidates
        .iter()
        .take_while(|c| c.row < pick.row)
        .find(|c| out.rows.get(c.row).is_some_and(|r| could_be_brand(&r.text)))
}

fn could_be_brand(text: &str) -> bool {
    !is_not_merchant(text)
        && !is_app_header(text)
        && classify(text).is_none()
        && date::find_dates(text).is_empty()
        && text.chars().filter(char::is_ascii_digit).count() < 4
}

/// The model's confidence, unless the receipt contradicts itself, digits had to be repaired, or the amount is under Rp 1.000 (almost always a
/// cut-off amount): those always ask.
fn guarded(tier: Tier, contradicted: bool, value: i64) -> Tier {
    if contradicted || value < 1_000 {
        Tier::Low
    } else {
        tier
    }
}

/// The hand-written rules alone (no model): kept for comparison and as model features.
pub fn parse_receipt_rules(lines: &[OcrLine]) -> Extraction {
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

/// Photos are rarely straight: on a tilted receipt the price sits higher or lower than its label. The slope is the
/// median rise per pixel between lines that look like label → value pairs (same height, side by side).
fn skew(lines: &[&OcrLine]) -> f64 {
    let mut slopes: Vec<f64> = Vec::new();
    for a in lines {
        let ha = f64::from(a.bottom) - f64::from(a.top);
        if ha <= 0.0 {
            continue;
        }
        let ca = (f64::from(a.top) + f64::from(a.bottom)) / 2.0;
        // The nearest line to the right that is roughly level with this one.
        let partner = lines
            .iter()
            .filter(|b| f64::from(b.left) - f64::from(a.right) > ha)
            .filter_map(|b| {
                let cb = (f64::from(b.top) + f64::from(b.bottom)) / 2.0;
                let dy = cb - ca;
                let dx = f64::from(b.left) - f64::from(a.left);
                (dy.abs() < ha * 1.2 && dx > 0.0).then_some((dy.abs(), dy / dx))
            })
            .min_by(|x, y| x.0.total_cmp(&y.0));
        if let Some((_, slope)) = partner {
            slopes.push(slope);
        }
    }
    if slopes.len() < 3 {
        return 0.0;
    }
    slopes.sort_by(f64::total_cmp);
    let mid = slopes.len() / 2;
    let median = slopes.get(mid).copied().unwrap_or(0.0);
    // More than ~17° is not a tilt we can trust; treat it as straight.
    if median.abs() > 0.3 { 0.0 } else { median }
}

fn group_rows(lines: &[OcrLine]) -> Vec<Row> {
    let kept: Vec<&OcrLine> = lines.iter().filter(|l| !l.text.trim().is_empty()).collect();
    let slope = skew(&kept);
    // Vertical centre as if the photo were straight (in pixels; rounding is harmless for grouping).
    #[allow(clippy::cast_possible_truncation)]
    let level = |l: &OcrLine| -> i64 {
        let c = (f64::from(l.top) + f64::from(l.bottom)) / 2.0;
        let x = (f64::from(l.left) + f64::from(l.right)) / 2.0;
        (c - slope * x).round() as i64
    };
    let mut sorted = kept;
    sorted.sort_by_key(|l| (level(l), l.left));
    let mut rows: Vec<Vec<&OcrLine>> = Vec::new();
    for line in sorted {
        let c = level(line);
        let joined = rows.last_mut().filter(|row| {
            row.iter().any(|o| {
                let half = (i64::from(o.bottom).saturating_sub(i64::from(o.top))).max(1) / 2;
                (level(o).saturating_sub(c)).abs() <= half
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
    // A label alone on its row takes the amount below it, unless that row is labelled itself. A card / EDC payment
    // line under "Grand Total" carries the same amount, so it may stand in.
    let label = classify(&here.text);
    let next_label = classify(&next.text);
    let totalish = matches!(label, Some(Label::Total | Label::TotalStrong));
    if next_label.is_none() {
        amount::rightmost_amount(&next.text).map(|a| (a, next_i))
    } else if totalish && next_label == Some(Label::Tender) {
        // "VISA 1851" is a card's last digits: only a printed price ("145,900") stands in for the total.
        amount::rightmost_amount(&next.text)
            .filter(|_| next.text.contains(['.', ',']))
            .map(|a| (a, next_i))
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
    let mut extras: Vec<i64> = Vec::new();
    for (i, row) in rows.iter().enumerate() {
        let Some(label) = classify(&row.text) else {
            continue;
        };
        let Some((amount, at)) = row_amount(rows, i) else {
            continue;
        };
        if matches!(label, Label::Tax | Label::Discount)
            || (label == Label::Ignore && is_fee(&row.text))
        {
            extras.push(amount);
        }
        match label {
            Label::TotalStrong if amount > 0 => strong.push((amount, at)),
            Label::Total if amount > 0 => plain.push((amount, at)),
            Label::Subtotal => out.subtotal = out.subtotal.or(Some(amount)),
            Label::Tax => out.tax = out.tax.unwrap_or(0).checked_add(amount),
            Label::Discount => discount = discount.unwrap_or(0).checked_add(amount),
            Label::Cash => out.cash = out.cash.or(Some(amount)),
            // A payment line's bare short number is a card's last digits, not what was paid.
            Label::Tender if rows.get(at).is_some_and(|r| r.text.contains(['.', ','])) => {
                tender = tender.or(Some(amount));
            }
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
        // "Nominal 25.000, Biaya Admin 2.500, Total 27.500": the printed fee explains the difference.
        let all_extras = extras.iter().try_fold(0i64, |s, e| s.checked_add(*e));
        let explained = |a: i64| {
            let diff = last.checked_sub(a).and_then(i64::checked_abs);
            diff.is_some() && (diff == all_extras || extras.iter().any(|e| Some(*e) == diff))
        };
        if group.iter().any(|(a, _)| *a != last && !explained(*a)) {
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
        // A bill under Rp 1.000 is almost always a cut-off amount ("Rp 9" for "Rp 9.000"): ask.
        if last < 1_000 {
            tier = Tier::Low;
        }
        Some(Field {
            value: last,
            row,
            tier,
        })
    } else if let Some(sub) = out.subtotal.filter(|s| *s > 0) {
        // Only a subtotal line: on small shops' receipts that is the bill.
        out.warnings.push(Warning::NoTotalLabel);
        let tier = if paid_net == Some(sub) {
            Tier::Medium
        } else {
            Tier::Low
        };
        let row = rows
            .iter()
            .position(|r| classify(&r.text) == Some(Label::Subtotal))
            .unwrap_or(0);
        Some(Field {
            value: sub,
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
        last_resort(out)
    };
    if total.is_none() {
        out.warnings.push(Warning::NoTotal);
    }
    out.total = total;
}

fn is_fee(text: &str) -> bool {
    text.to_lowercase()
        .split(|c: char| !c.is_alphabetic())
        .any(|w| {
            matches!(
                w,
                "biaya" | "admin" | "fee" | "layanan" | "ongkir" | "ongkos"
            )
        })
}

/// No total line (bank, QRIS and e-wallet receipts): an amount printed with "Rp"/"IDR" wins; long bare digit runs
/// (account, card and reference numbers) are never amounts.
fn last_resort(out: &mut Extraction) -> Option<Field<i64>> {
    let candidates: Vec<(i64, usize, bool)> = out
        .rows
        .iter()
        .enumerate()
        .filter(|(_, r)| matches!(classify(&r.text), None | Some(Label::Total)))
        .filter_map(|(i, r)| {
            // "Rp 6.900" counts even when OCR put the date line beside it on the same row.
            if let Some(a) = amount::marked_amount(&r.text).filter(|a| *a > 0) {
                return Some((a, i, true));
            }
            if long_digit_run(&r.text) || !date::find_dates(&r.text).is_empty() {
                return None;
            }
            amount::rightmost_amount(&r.text)
                .filter(|a| *a > 0)
                .map(|a| (a, i, false))
        })
        .collect();
    let marked: Vec<&(i64, usize, bool)> = candidates.iter().filter(|c| c.2).collect();
    let (pool, sure): (Vec<&(i64, usize, bool)>, bool) = if marked.is_empty() {
        (candidates.iter().collect(), false)
    } else {
        let first = marked.first().map(|c| c.0);
        let one_amount = marked.iter().all(|c| Some(c.0) == first);
        (marked, one_amount)
    };
    let best = pool.into_iter().max_by_key(|c| c.0)?;
    if !sure {
        out.warnings.push(Warning::NoTotalLabel);
    }
    Some(Field {
        value: best.0,
        row: best.1,
        tier: if sure { Tier::Medium } else { Tier::Low },
    })
}

/// 8+ digits with no thousands separators: an account, card, phone or reference number, not a price.
fn long_digit_run(text: &str) -> bool {
    let mut run = 0usize;
    for c in text.chars() {
        if c.is_ascii_digit() {
            run = run.saturating_add(1);
            if run >= 8 {
                return true;
            }
        } else if c != ' ' || run == 0 {
            run = 0;
        }
    }
    false
}

/// Words and marks only an Indonesian receipt prints; Indonesia writes dates day first.
const INDONESIAN: &[&str] = &[
    "rp",
    "idr",
    "tunai",
    "kembali",
    "kembalian",
    "jumlah",
    "tgl",
    "tanggal",
    "waktu",
    "wib",
    "wita",
    "wit",
    "npwp",
    "ppn",
    "kasir",
    "belanja",
    "bayar",
    "pembayaran",
    "transaksi",
    "berhasil",
    "penerima",
    "rekening",
    "biaya",
    "diskon",
    "harga",
    "struk",
    "terima",
    "kec",
    "kel",
    "jl",
    "jln",
    "telp",
];

/// At least two different Indonesian words ("Rp" and "Tunai"): one alone could be a misread or a neighbour's language.
fn looks_indonesian(rows: &[Row]) -> bool {
    let mut seen: Vec<&str> = Vec::new();
    for row in rows {
        let lower = row.text.to_lowercase();
        for w in lower.split(|c: char| !c.is_alphabetic()) {
            if let Some(k) = INDONESIAN.iter().find(|k| **k == w)
                && !seen.contains(k)
            {
                seen.push(k);
            }
        }
    }
    seen.len() >= 2
}

/// Dates that aren't the day of purchase: expiry, promo and return periods, due dates, print forms.
const OTHER_DATE: &[&str] = &[
    "exp",
    "expired",
    "expiry",
    "kadaluarsa",
    "berlaku",
    "valid",
    "until",
    "sampai",
    "tempo",
    "due",
    "promo",
    "periode",
    "lahir",
    "birth",
    "member",
    "since",
];

fn find_date(out: &mut Extraction) {
    let day_first = looks_indonesian(&out.rows);
    let mut found: Vec<(usize, DateMatch, bool)> = Vec::new();
    for (i, row) in out.rows.iter().enumerate() {
        let lower = row.text.to_lowercase();
        let other = lower
            .split(|c: char| !c.is_alphabetic())
            .any(|w| OTHER_DATE.contains(&w));
        found.extend(
            date::find_dates(&row.text)
                .into_iter()
                .map(|m| (i, m, other)),
        );
    }
    // Purchase dates first; an expiry-style date only if it is all there is, and then it asks.
    found.sort_by_key(|(i, _, other)| (*other, *i));
    let exact_days: Vec<i64> = found
        .iter()
        .filter_map(|(_, m, _)| match m {
            DateMatch::Exact { day, .. } => Some(*day),
            DateMatch::Ambiguous(_) => None,
        })
        .collect();
    let Some((row, first, other)) = found.into_iter().next() else {
        out.warnings.push(Warning::NoDate);
        return;
    };
    let (value, tier) = match first {
        DateMatch::Exact { day, named: true } => (day, Tier::High),
        DateMatch::Exact { day, .. } => (day, Tier::Medium),
        DateMatch::Ambiguous(text) => {
            // Settled by the receipt itself: Indonesian text, or the same day written unambiguously elsewhere.
            let settled = date::day_first(&text).filter(|d| day_first || exact_days.contains(d));
            let Some(day) = settled else {
                out.warnings.push(Warning::AmbiguousDate(text));
                return;
            };
            (day, Tier::Medium)
        }
    };
    out.date = Some(Field {
        value,
        row,
        tier: if other { Tier::Low } else { tier },
    });
}

const NOT_MERCHANT: &[&str] = &[
    "jl", "jl.", "jln", "jalan", "telp", "tel", "tlp", "phone", "hp", "npwp", "kasir", "cashier",
    "struk", "receipt", "invoice", "nota", "www", "http", ".com", "@", "alamat", "no.", "kec.",
    "kel.", "rt", "rw", "selamat", "welcome", "terima", "thank", "order", "meja", "table", "bill",
    "trx", "kode", "pos",
];

/// Bank and e-wallet apps print their own name and a status line at the top; those are never the shop.
const APP_HEADERS: &[&str] = &[
    "bca",
    "bri",
    "bni",
    "btn",
    "bsi",
    "mandiri",
    "livin",
    "brimo",
    "cimb",
    "niaga",
    "permata",
    "danamon",
    "jago",
    "seabank",
    "blu",
    "ocbc",
    "maybank",
    "jenius",
    "gopay",
    "gojek",
    "ovo",
    "dana",
    "shopeepay",
    "linkaja",
    "qris",
    "berhasil",
    "sukses",
    "success",
    "successful",
    "bukti",
    "detail",
    "transaksi",
    "transfer",
    "m-banking",
    "mbanking",
    "pembayaran",
    "payment",
];

/// "Pembayaran ke  IDM INDOMARET", "Penerima: Budi", "Merchant  Kopi Nusantara" (value on the row, or the next row).
const MERCHANT_LABELS: &[&str] = &[
    "pembayaran ke",
    "bayar ke",
    "transfer ke",
    "dibayar ke",
    "dikirim ke",
    "kirim ke",
    "paid to",
    "pay to",
    "nama penerima",
    "penerima",
    "nama merchant",
    "merchant name",
    "nama toko",
    "merchant",
    "toko",
    "kepada",
    "ke",
];

/// Labels that are also ordinary words in shop names: they need a colon or a separate OCR block after them.
const GENERIC_LABELS: &[&str] = &["merchant", "toko", "ke", "kepada"];

fn labelled_merchant(out: &Extraction) -> Option<(usize, String)> {
    labelled(out, MERCHANT_LABELS, GENERIC_LABELS)
}

/// The name written after one of `labels`, and its row. `generic` labels need a colon or a separate OCR block.
fn labelled(out: &Extraction, labels: &[&str], generics: &[&str]) -> Option<(usize, String)> {
    out.rows.iter().enumerate().find_map(|(i, row)| {
        let lower = row.text.trim().to_lowercase();
        if [
            "merchant pan",
            "merchant id",
            "merchant city",
            "merchant location",
            "kota merchant",
        ]
        .iter()
        .any(|k| lower.starts_with(k))
        {
            return None;
        }
        let label = labels.iter().find(|l| {
            let Some(after) = lower.strip_prefix(*l) else {
                return false;
            };
            // "Toko Contoh" is a shop name; "Toko: Contoh", "Toko  Contoh" (two OCR blocks) is a label.
            let generic = generics.contains(l);
            after.is_empty()
                || after.starts_with(':')
                || after.starts_with("  ")
                || (!generic && after.starts_with(' '))
        })?;
        let rest = row
            .text
            .trim()
            .get(label.len()..)?
            .trim_start_matches([' ', ':', '-'])
            .trim();
        let (value, at) = if rest.is_empty() {
            let next_i = i.checked_add(1)?;
            (out.rows.get(next_i)?.text.trim(), next_i)
        } else {
            (rest, i)
        };
        let letters = value.chars().filter(|c| c.is_alphabetic()).count();
        let digits = value.chars().filter(|c| c.is_ascii_digit()).count();
        (letters >= 3 && digits.saturating_mul(2) < letters && classify(value).is_none())
            .then(|| (at, tidy_name(value)))
    })
}

fn header_words(lower: &str) -> Vec<&str> {
    lower
        .split(|c: char| c.is_whitespace() || c == ':' || c == ',')
        .filter(|w| !w.is_empty())
        .collect()
}

/// Addresses, phone numbers, greetings and the like.
fn is_not_merchant(text: &str) -> bool {
    let lower = text.to_lowercase();
    let words = header_words(&lower);
    NOT_MERCHANT.iter().any(|k| {
        if k.len() <= 3 && !k.contains('.') {
            words.contains(k)
        } else {
            lower.contains(k)
        }
    })
}

/// "BCA", "Transaksi Berhasil": a bank or e-wallet's own header.
fn is_app_header(text: &str) -> bool {
    let lower = text.to_lowercase();
    let words = header_words(&lower);
    words.len() <= 3 && words.iter().any(|w| APP_HEADERS.contains(w))
}

fn find_merchant(out: &mut Extraction) {
    if let Some((row, value)) = labelled_merchant(out) {
        out.merchant = Some(Field {
            value,
            row,
            tier: Tier::Medium,
        });
        return;
    }
    let found = out.rows.iter().enumerate().take(6).find_map(|(i, row)| {
        let text = row.text.trim();
        let letters = text.chars().filter(|c| c.is_alphabetic()).count();
        let digits = text.chars().filter(|c| c.is_ascii_digit()).count();
        let (bad, header) = (is_not_merchant(text), is_app_header(text));
        let ok = letters >= 3
            && !header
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
            // "RM", "PT", "UD" are abbreviations; "BU", "DI" are words.
            let syllable = w.chars().nth(1).is_some_and(|c| "AEIOU".contains(c));
            if !all_caps || (w.chars().count() <= 2 && !syllable) {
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

#[cfg(test)]
mod tests {
    use super::{Tier, guarded};

    #[test]
    fn sure_model_still_asks_about_cut_off_amounts_and_contradictions() {
        assert_eq!(guarded(Tier::High, false, 999), Tier::Low);
        assert_eq!(guarded(Tier::High, true, 50_000), Tier::Low);
        assert_eq!(guarded(Tier::High, false, 1_000), Tier::High);
        assert_eq!(guarded(Tier::Medium, false, 6_900), Tier::Medium);
    }
}
