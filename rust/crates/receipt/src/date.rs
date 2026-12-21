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

/// Two-digit years on receipts are 2012–2039; anything else ("12-03-88") is some other number.
fn year_digits(text: &str) -> Option<i64> {
    let y = year(text)?;
    (text.len() == 4 || (2012..=2039).contains(&y)).then_some(y)
}

fn day_month(text: &str, y: i64, a: u32, b: u32) -> Option<DateMatch> {
    let as_dm = exact(y, b, a, false);
    let as_md = exact(y, a, b, false);
    match (as_dm, as_md) {
        (Some(dm), Some(_)) if a == b => Some(dm),
        (Some(_), Some(_)) => Some(DateMatch::Ambiguous(text.to_string())),
        (Some(dm), None) => Some(dm),
        (None, md) => md,
    }
}

/// The day an [`DateMatch::Ambiguous`] text means when the receipt itself shows it is written day first.
pub fn day_first(text: &str) -> Option<i64> {
    let mut parts = text.split(['/', '-', '.']).map(str::trim);
    let (d, m, y) = (parts.next()?, parts.next()?, parts.next()?);
    days_from_civil(year(y)?, m.parse().ok()?, d.parse().ok()?).ok()
}

/// Reads characters left to right; OCR glues dates to their label and time ("Tgl:09/03/201821:26"), so words can't be
/// relied on.
struct Scan<'a> {
    chars: &'a [char],
}

impl Scan<'_> {
    fn at(&self, i: usize) -> Option<char> {
        self.chars.get(i).copied()
    }

    /// Up to one space.
    fn skip_space(&self, i: usize) -> usize {
        if self.at(i) == Some(' ') {
            i.saturating_add(1)
        } else {
            i
        }
    }

    fn run(&self, i: usize, ok: fn(char) -> bool) -> (String, usize) {
        let text: String = self.chars.iter().skip(i).take_while(|c| ok(**c)).collect();
        let end = i.saturating_add(text.chars().count());
        (text, end)
    }

    fn digits(&self, i: usize) -> (String, usize) {
        self.run(i, |c| c.is_ascii_digit())
    }

    /// The year at `i`, without the hour a missing space glued to it: "201821:26" → 2018, "1814:37" → 18.
    fn year_at(&self, i: usize) -> Option<(i64, usize)> {
        let (run, end) = self.digits(i);
        let time_follows = self.at(end) == Some(':')
            && self
                .at(end.saturating_add(1))
                .is_some_and(|c| c.is_ascii_digit());
        let len = match (time_follows, run.len()) {
            (true, 5 | 6) => 4,
            (true, 3 | 4) => 2,
            (false, n @ (2 | 4)) => n,
            _ => return None,
        };
        let y = year_digits(run.get(..len)?)?;
        let stop = i.saturating_add(len);
        // "12-03-18-0045" is a document number.
        let continues = !time_follows
            && matches!(self.at(stop), Some('/' | '-' | '.'))
            && self
                .at(stop.saturating_add(1))
                .is_some_and(|c| c.is_ascii_digit());
        (!continues).then_some((y, stop))
    }

    /// A date starting exactly at `i` and where it ends.
    fn date_at(&self, i: usize) -> Option<(DateMatch, usize)> {
        let before = i.checked_sub(1).and_then(|b| self.at(b));
        let before2 = i.checked_sub(2).and_then(|b| self.at(b));
        if before.is_some_and(|c| c.is_ascii_digit())
            || (matches!(before, Some('/' | '-' | '.'))
                && before2.is_some_and(|c| c.is_ascii_digit()))
        {
            return None;
        }
        let (first, end) = self.digits(i);
        // "21 Des 2026", "21-Des-26", "21Des2026", "21 Des, 2026"
        if (1..=2).contains(&first.len()) {
            let gap = |c: char| matches!(c, ' ' | '-' | '/' | '.' | ',' | '\'');
            let (_, word_at) = self.run(end, gap);
            let (word, word_end) = self.run(word_at, char::is_alphabetic);
            if let Some(m) = month(&word) {
                let (_, year_at) = self.run(word_end, gap);
                let (y, stop) = self.year_at(year_at)?;
                return Some((exact(y, m, first.parse().ok()?, true)?, stop));
            }
        }
        // "21/12/2026", "21 / 12 / 26", "2026-12-21"
        let sep_at = self.skip_space(end);
        let sep = self.at(sep_at).filter(|c| matches!(c, '/' | '-' | '.'))?;
        let spaced = sep_at != end;
        let (second, end) = self.digits(self.skip_space(sep_at.saturating_add(1)));
        let sep_at = if spaced { self.skip_space(end) } else { end };
        if !(1..=2).contains(&second.len()) || self.at(sep_at) != Some(sep) {
            return None;
        }
        let third_at = if spaced {
            self.skip_space(sep_at.saturating_add(1))
        } else {
            sep_at.saturating_add(1)
        };
        if first.len() == 4 {
            let (run, end) = self.digits(third_at);
            // The hour may be glued on: "2026-12-2119:42".
            let len = if self.at(end) == Some(':') && run.len() > 2 {
                2
            } else {
                run.len()
            };
            if !(1..=2).contains(&len) {
                return None;
            }
            let d = exact(
                year(&first)?,
                second.parse().ok()?,
                run.get(..len)?.parse().ok()?,
                true,
            )?;
            return Some((d, third_at.saturating_add(len)));
        }
        if first.len() > 2 {
            return None;
        }
        let (y, stop) = self.year_at(third_at)?;
        let text: String = self
            .chars
            .get(i..stop)?
            .iter()
            .filter(|c| **c != ' ')
            .collect();
        let d = day_month(&text, y, first.parse().ok()?, second.parse().ok()?)?;
        Some((d, stop))
    }
}

/// All dates on a row, in reading order.
pub fn find_dates(text: &str) -> Vec<DateMatch> {
    let chars: Vec<char> = text.chars().collect();
    let scan = Scan { chars: &chars };
    let mut out = Vec::new();
    let mut i = 0usize;
    while i < chars.len() {
        let found = scan
            .at(i)
            .filter(char::is_ascii_digit)
            .and_then(|_| scan.date_at(i));
        i = match found {
            Some((d, end)) => {
                out.push(d);
                end.max(i.saturating_add(1))
            }
            None => i.saturating_add(1),
        };
    }
    out
}
