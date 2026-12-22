//! Every row that could be the shop's name, described by numbers a trained model scores (ADR 0010).
//!
//! The public training receipts are Malaysian and call the *legal company* (Sdn Bhd) the shop. People here look for the
//! brand, not "PT … Tbk", so the Indonesian company words have their own feature and the Malaysian ones have none.

use crate::label::classify;
use crate::{Extraction, Row, Tier, date, is_app_header, is_not_merchant, tidy_name};

#[derive(Debug, Clone, PartialEq)]
pub struct ShopCandidate {
    pub value: String,
    pub row: usize,
    pub features: [f32; SHOP_FEATURES],
}

/// Shop names stand at the top; deeper rows are items.
const ROWS: usize = 12;
pub const SHOP_FEATURES: usize = 43;
pub const SHOP_FEATURE_NAMES: [&str; SHOP_FEATURES] = [
    "row",
    "candidate_index",
    "row_y",
    "row_height",
    "tallest",
    "center_offset",
    "width",
    "letters",
    "digits",
    "digit_share",
    "words",
    "word_length",
    "short_words",
    "vowel_share",
    "odd_symbols",
    "all_caps",
    "title_case",
    "stop_word",
    "address_word",
    "contact_word",
    "greeting",
    "app_header",
    "labelled",
    "has_date",
    "shop_word",
    "address_1_below",
    "address_2_below",
    "address_above",
    "contact_1_below",
    "contact_2_below",
    "letters_above",
    "letters_below",
    "height_vs_below",
    "words_repeated",
    "rules_pick",
    "rules_high",
    "rules_medium",
    "rules_low",
    "company",
    "company_below",
    "company_above",
    "city",
    "till_word",
];

const ADDRESS: &[&str] = &[
    "jl",
    "jln",
    "jalan",
    "lot",
    "rt",
    "rw",
    "kec",
    "kel",
    "kota",
    "kab",
    "blok",
    "ruko",
    "lantai",
    "floor",
    "flr",
    "taman",
    "tmn",
    "komplek",
    "kompleks",
    "perumahan",
    "raya",
    "street",
    "road",
    "seksyen",
    "bandar",
    "kawasan",
    "desa",
    "gedung",
    "plaza",
    "mall",
    "unit",
    "no",
];
const CONTACT: &[&str] = &[
    "telp", "tel", "tlp", "phone", "hp", "fax", "wa", "whatsapp", "npwp", "gst", "reg", "email",
    "www", "http", "https", "com", "id", "invoice", "receipt", "struk", "nota", "cashier", "kasir",
];
const COMPANY: &[&str] = &["pt", "cv", "tbk", "persero"];
const CITY: &[&str] = &[
    "jakarta",
    "bandung",
    "surabaya",
    "bekasi",
    "bogor",
    "depok",
    "tangerang",
    "semarang",
    "yogyakarta",
    "jogja",
    "sleman",
    "solo",
    "surakarta",
    "malang",
    "medan",
    "palembang",
    "makassar",
    "denpasar",
    "bali",
    "batam",
    "padang",
    "pekanbaru",
    "lampung",
    "balikpapan",
    "samarinda",
    "pontianak",
    "banjarmasin",
    "manado",
    "cirebon",
    "sidoarjo",
    "cibubur",
    "bsd",
    "selatan",
    "utara",
    "barat",
    "timur",
    "pusat",
];
/// What the till prints about itself, the paper or the visit.
const TILL: &[&str] = &[
    "struk",
    "nota",
    "bon",
    "bill",
    "check",
    "receipt",
    "invoice",
    "copy",
    "kasir",
    "cashier",
    "csr",
    "opr",
    "operator",
    "shift",
    "pos",
    "order",
    "queue",
    "antrian",
    "meja",
    "table",
    "tbl",
    "pax",
    "tamu",
    "server",
    "waiter",
    "served",
    "customer",
    "pelanggan",
    "nama",
    "dine",
    "take",
    "away",
    "takeaway",
    "pramuniaga",
    "npwp",
    "trans",
];
const GREETING: &[&str] = &[
    "selamat", "welcome", "terima", "thank", "thanks", "datang", "kasih", "dear",
];
const SHOP: &[&str] = &[
    "toko",
    "warung",
    "rm",
    "resto",
    "restoran",
    "restaurant",
    "rumah",
    "kedai",
    "kopi",
    "cafe",
    "coffee",
    "bakery",
    "roti",
    "apotek",
    "farmasi",
    "pharmacy",
    "mart",
    "market",
    "minimarket",
    "supermarket",
    "swalayan",
    "store",
    "shop",
    "bakso",
    "sate",
    "mie",
    "nasi",
    "ayam",
    "laundry",
    "salon",
    "bengkel",
    "motor",
    "hotel",
    "spbu",
    "kitchen",
    "food",
    "foods",
    "grill",
    "bbq",
    "pizza",
    "burger",
    "tea",
    "hardware",
    "stationery",
    "books",
];

/// "99 SPEED MART S/B (519537-X)" → "99 SPEED MART S/B": registration numbers aren't part of the name.
fn without_registration(text: &str) -> String {
    let mut out = String::new();
    let mut rest = text;
    while let Some(open) = rest.find('(') {
        let (before, from) = rest.split_at_checked(open).unwrap_or((rest, ""));
        out.push_str(before);
        let close = from.find(')').map_or(from.len(), |c| c.saturating_add(1));
        let (group, after) = from.split_at_checked(close).unwrap_or((from, ""));
        if group.chars().filter(char::is_ascii_digit).count() < 4 {
            out.push_str(group);
        }
        rest = after;
    }
    out.push_str(rest);
    let mut words: Vec<&str> = out.split_whitespace().collect();
    while words.len() > 1
        && words
            .last()
            .is_some_and(|w| w.chars().filter(char::is_ascii_digit).count() >= 5)
    {
        words.pop();
    }
    words.join(" ")
}

fn b(x: bool) -> f32 {
    if x { 1.0 } else { 0.0 }
}

#[allow(clippy::cast_precision_loss)]
fn n(x: usize) -> f32 {
    x as f32
}

fn share(part: usize, whole: usize) -> f32 {
    n(part) / n(whole.max(1))
}

struct Facts {
    words: Vec<String>,
    letters: usize,
    address: bool,
    contact: bool,
    company: bool,
}

fn facts(row: &Row) -> Facts {
    let words: Vec<String> = row
        .text
        .to_lowercase()
        .split(|c: char| !c.is_alphanumeric())
        .filter(|w| !w.is_empty())
        .map(str::to_string)
        .collect();
    let has = |list: &[&str]| words.iter().any(|w| list.contains(&w.as_str()));
    Facts {
        letters: row.text.chars().filter(|c| c.is_alphabetic()).count(),
        address: has(ADDRESS),
        contact: has(CONTACT),
        company: has(COMPANY),
        words,
    }
}

/// Candidate shop names with their features. `rules` is the hand-written parser's reading of the same rows.
#[allow(clippy::cast_possible_truncation)]
pub fn shop_candidates(rules: &Extraction) -> Vec<ShopCandidate> {
    let rows: &[Row] = &rules.rows;
    let all: Vec<Facts> = rows.iter().map(facts).collect();
    let height = |r: &Row| (f64::from(r.bottom) - f64::from(r.top)).max(1.0);
    let mut heights: Vec<f64> = rows.iter().map(height).collect();
    heights.sort_by(f64::total_cmp);
    let median = heights.get(heights.len() / 2).copied().unwrap_or(1.0);
    let tallest = rows.iter().take(ROWS).map(height).fold(1.0, f64::max);
    let left = f64::from(rows.iter().map(|r| r.left).min().unwrap_or(0));
    let right = f64::from(rows.iter().map(|r| r.right).max().unwrap_or(0));
    let top = f64::from(rows.iter().map(|r| r.top).min().unwrap_or(0));
    let bottom = f64::from(rows.iter().map(|r| r.bottom).max().unwrap_or(0));
    let (page_w, page_h) = ((right - left).max(1.0), (bottom - top).max(1.0));
    let picked = rules.merchant.as_ref();

    let mut out: Vec<ShopCandidate> = Vec::new();
    for (i, row) in rows.iter().enumerate().take(ROWS) {
        let Some(me) = all.get(i) else { continue };
        let name = without_registration(&row.text);
        let value = tidy_name(&name);
        let letters = value.chars().filter(|c| c.is_alphabetic()).count();
        if letters < 3 {
            continue;
        }
        let digits = name.chars().filter(char::is_ascii_digit).count();
        let words: Vec<&str> = name.split_whitespace().collect();
        let short = words
            .iter()
            .filter(|w| w.chars().filter(|c| c.is_alphanumeric()).count() <= 2)
            .count();
        let vowels = name
            .to_lowercase()
            .chars()
            .filter(|c| matches!(c, 'a' | 'e' | 'i' | 'o' | 'u' | 'y'))
            .count();
        let symbols = name
            .chars()
            .filter(|c| {
                !c.is_alphanumeric()
                    && !c.is_whitespace()
                    && !matches!(c, '.' | '&' | '\'' | '-' | '/' | ',')
            })
            .count();
        let caps = name.chars().filter(|c| c.is_uppercase()).count();
        let titled = words
            .iter()
            .filter(|w| w.chars().next().is_some_and(char::is_uppercase))
            .count();
        let has = |list: &[&str]| me.words.iter().any(|w| list.contains(&w.as_str()));
        let below = |k: usize| all.get(i.saturating_add(k));
        let is_pick = picked.is_some_and(|p| p.row == i);
        let tier = |t: Tier| b(is_pick && picked.is_some_and(|p| p.tier == t));
        let centre = (f64::from(row.left) + f64::from(row.right)) / 2.0;
        let repeated = all
            .iter()
            .enumerate()
            .filter(|(j, f)| {
                *j != i && me.words.iter().any(|w| w.len() >= 4 && f.words.contains(w))
            })
            .count();
        let features = [
            n(i),
            n(out.len()),
            ((f64::from(row.top) - top) / page_h) as f32,
            (height(row) / median) as f32,
            (height(row) / tallest) as f32,
            ((centre - left) / page_w - 0.5).abs() as f32,
            ((f64::from(row.right) - f64::from(row.left)) / page_w) as f32,
            n(letters),
            n(digits),
            share(digits, letters.saturating_add(digits)),
            n(words.len()),
            share(letters, words.len()),
            share(short, words.len()),
            share(vowels, letters),
            n(symbols),
            b(caps == letters || share(caps, letters) > 0.9),
            share(titled, words.len()),
            b(is_not_merchant(&row.text)),
            b(me.address),
            b(me.contact),
            b(has(GREETING)),
            b(is_app_header(&row.text)),
            b(classify(&row.text).is_some()),
            b(!date::find_dates(&row.text).is_empty()),
            b(has(SHOP)),
            b(below(1).is_some_and(|f| f.address)),
            b(below(2).is_some_and(|f| f.address)),
            b(all.iter().take(i).any(|f| f.address)),
            b(below(1).is_some_and(|f| f.contact)),
            b(below(2).is_some_and(|f| f.contact)),
            n(all.iter().take(i).map(|f| f.letters).sum()),
            n(below(1).map_or(0, |f| f.letters)),
            rows.get(i.saturating_add(1))
                .map_or(1.0, |r| (height(row) / height(r)) as f32),
            n(repeated),
            b(is_pick),
            tier(Tier::High),
            tier(Tier::Medium),
            tier(Tier::Low),
            b(has(COMPANY)),
            b(below(1).is_some_and(|f| f.company) || below(2).is_some_and(|f| f.company)),
            b(all.iter().take(i).any(|f| f.company)),
            b(has(CITY)),
            b(has(TILL)),
        ];
        out.push(ShopCandidate {
            value,
            row: i,
            features,
        });
    }
    out
}

#[cfg(test)]
mod tests {
    use super::without_registration;

    #[test]
    fn registration_numbers_are_dropped_but_real_names_kept() {
        for (raw, name) in [
            ("KEDAI JAYA (519537-X)", "KEDAI JAYA"),
            ("KEDAI JAYA 273500-U", "KEDAI JAYA"),
            ("TOKO (BARU) 88", "TOKO (BARU) 88"),
            ("212 MART", "212 MART"),
            ("KEDAI (123456", "KEDAI"),
        ] {
            assert_eq!(without_registration(raw), name);
        }
    }
}
