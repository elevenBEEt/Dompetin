//! Dates as printed on Indonesian receipts. Ambiguous day/month orders are reported, never guessed.

use finance::days_from_civil;

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum DateMatch {
    /// Days since 1970-01-01. `named`: written with a month name or as yyyy-mm-dd (most certain).
    Exact { day: i64, named: bool },
    /// Could be read as dd/mm or mm/dd: the original text.
    Ambiguous(String),
}

const MONTHS: &[(&str, u32)] = &[
    ("januari", 1),
    ("january", 1),
    ("jan", 1),
    ("februari", 2),
    ("february", 2),
    ("feb", 2),
    ("pebruari", 2),
    ("maret", 3),
    ("march", 3),
    ("mar", 3),
    ("april", 4),
    ("apr", 4),
    ("mei", 5),
    ("may", 5),
    ("juni", 6),
    ("june", 6),
    ("jun", 6),
    ("juli", 7),
    ("july", 7),
    ("jul", 7),
    ("agustus", 8),
    ("august", 8),
    ("agu", 8),
    ("agt", 8),
    ("aug", 8),
    ("ags", 8),
    ("september", 9),
    ("sept", 9),
    ("sep", 9),
    ("oktober", 10),
    ("october", 10),
    ("okt", 10),
    ("oct", 10),
    ("november", 11),
    ("nov", 11),
    ("nop", 11),
    ("desember", 12),
    ("december", 12),
    ("des", 12),
    ("dec", 12),
];

fn month(word: &str) -> Option<u32> {
    let w = word
        .trim_matches(|c: char| !c.is_alphabetic())
        .to_lowercase();
    MONTHS.iter().find(|(n, _)| *n == w).map(|(_, m)| *m)
}

fn year(text: &str) -> Option<i64> {
    let y: i64 = text.parse().ok()?;
    match text.len() {
        2 => y.checked_add(2000),
        4 if (2000..=2099).contains(&y) => Some(y),
        _ => None,
    }
}

fn exact(y: i64, m: u32, d: u32, named: bool) -> Option<DateMatch> {
    days_from_civil(y, m, d)
        .ok()
        .map(|day| DateMatch::Exact { day, named })
}

fn numeric(token: &str) -> Option<DateMatch> {
    let sep = token.chars().find(|c| matches!(c, '/' | '-' | '.'))?;
    let parts: Vec<&str> = token.split(sep).collect();
    if parts.len() != 3
        || parts
            .iter()
            .any(|p| p.is_empty() || !p.chars().all(|c| c.is_ascii_digit()))
    {
        return None;
    }
    let (a, b, c) = (*parts.first()?, *parts.get(1)?, *parts.get(2)?);
    if a.len() == 4 {
        // yyyy-mm-dd: unambiguous.
        let y = year(a)?;
        return exact(y, b.parse().ok()?, c.parse().ok()?, true);
    }
    if a.len() > 2 || b.len() > 2 {
        return None;
    }
    let y = year(c)?;
    let (x, z): (u32, u32) = (a.parse().ok()?, b.parse().ok()?);
    let as_dm = exact(y, z, x, false);
    let as_md = exact(y, x, z, false);
    match (as_dm, as_md) {
        (Some(dm), Some(_)) if x == z => Some(dm),
        (Some(_), Some(_)) => Some(DateMatch::Ambiguous(token.to_string())),
        (Some(dm), None) => Some(dm),
        (None, Some(md)) => Some(md),
        (None, None) => None,
    }
}

/// All dates on a row, in reading order.
pub fn find_dates(text: &str) -> Vec<DateMatch> {
    let tokens: Vec<&str> = text
        .split(|c: char| c.is_whitespace() || c == ',')
        .map(|t| t.trim_matches(|c: char| !c.is_alphanumeric()))
        .filter(|t| !t.is_empty())
        .collect();
    let mut out = Vec::new();
    let mut i = 0usize;
    while i < tokens.len() {
        let t = tokens.get(i).copied().unwrap_or_default();
        // "12-Jan-2024", "12/Jan/24"
        if let Some(found) = dashed_named(t) {
            out.push(found);
            i = i.saturating_add(1);
            continue;
        }
        if let Some(found) = numeric(t) {
            out.push(found);
            i = i.saturating_add(1);
            continue;
        }
        // "12 Januari 2024", "12 Jan 24"
        if let Some(found) = spaced_named(&tokens, i) {
            out.push(found);
            i = i.saturating_add(3);
            continue;
        }
        i = i.saturating_add(1);
    }
    out
}

fn dashed_named(t: &str) -> Option<DateMatch> {
    let parts: Vec<&str> = t.split(['-', '/', '.']).collect();
    if parts.len() != 3 {
        return None;
    }
    let d = parts.first()?.parse::<u32>().ok()?;
    let m = month(parts.get(1)?)?;
    exact(year(parts.get(2)?)?, m, d, true)
}

fn spaced_named(tokens: &[&str], i: usize) -> Option<DateMatch> {
    let d = tokens.get(i)?.parse::<u32>().ok()?;
    let m = month(tokens.get(i.checked_add(1)?)?)?;
    let y = year(tokens.get(i.checked_add(2)?)?)?;
    exact(y, m, d, true)
}
