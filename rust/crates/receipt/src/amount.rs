//! Rupiah amounts as printed: "25.000", "Rp25,000", "IDR 1.250.000,00", "25000".

const MAX_DIGITS: usize = 12;

/// Whole rupiah for one printed number, or `None` if it isn't a plausible amount.
pub fn parse_amount(token: &str) -> Option<i64> {
    let t = token.trim_matches(|c: char| !c.is_ascii_digit());
    if t.is_empty()
        || !t
            .chars()
            .all(|c| c.is_ascii_digit() || c == '.' || c == ',')
    {
        return None;
    }
    let seps: Vec<(usize, char)> = t
        .char_indices()
        .filter(|(_, c)| *c == '.' || *c == ',')
        .collect();
    // Integer part: everything before a decimal separator (2 digits after the last separator, if that
    // separator differs from the others or is the only one).
    let int_part: String = match seps.last() {
        None => t.to_string(),
        Some(&(pos, sep)) => {
            let tail = t.get(pos.checked_add(1)?..)?;
            let others_differ = seps.iter().rev().skip(1).all(|(_, c)| *c != sep);
            let is_decimal = tail.len() == 2 && (others_differ || seps.len() == 1);
            let head = if is_decimal { t.get(..pos)? } else { t };
            let groups: Vec<&str> = head.split(['.', ',']).collect();
            let thousands_ok = groups.len() == 1
                || (groups.first().is_some_and(|g| (1..=3).contains(&g.len()))
                    && groups.iter().skip(1).all(|g| g.len() == 3));
            if !thousands_ok {
                return None;
            }
            groups.concat()
        }
    };
    if int_part.is_empty() || int_part.len() > MAX_DIGITS {
        return None;
    }
    int_part.parse::<i64>().ok()
}

/// Tokens that may be amounts, with what touches them on each side (to skip times like 12:30 and dates).
pub(crate) fn tokens(text: &str) -> Vec<(String, Option<char>, Option<char>)> {
    let chars: Vec<char> = text.chars().collect();
    let mut out = Vec::new();
    let mut i = 0usize;
    while i < chars.len() {
        let Some(&c) = chars.get(i) else { break };
        if c.is_ascii_digit() {
            let start = i;
            while chars
                .get(i)
                .is_some_and(|c| c.is_ascii_digit() || *c == '.' || *c == ',')
            {
                i = i.saturating_add(1);
            }
            let before = start.checked_sub(1).and_then(|b| chars.get(b)).copied();
            let after = chars.get(i).copied();
            out.push((
                chars
                    .get(start..i)
                    .map(|s| s.iter().collect())
                    .unwrap_or_default(),
                before,
                after,
            ));
        } else {
            i = i.saturating_add(1);
        }
    }
    out
}

/// The rightmost plausible amount on a row (receipts print prices on the right).
pub fn rightmost_amount(text: &str) -> Option<i64> {
    tokens(&join_split_groups(text))
        .into_iter()
        .rev()
        .filter(|(_, b, a)| {
            !matches!(b, Some(':' | '/' | '-')) && !matches!(a, Some(':' | '/' | '%' | 'x' | 'X'))
        })
        .filter(|(_, b, _)| {
            !b.is_some_and(char::is_alphabetic) || matches!(b, Some('p' | 'P' | 'R'))
        })
        .find_map(|(t, _, _)| parse_amount(&t))
}

/// The amount written right after "Rp" / "IDR" ("Rp 6.900", "Rp6.900", "IDR 25,000"), wherever it is on the row.
pub fn marked_amount(text: &str) -> Option<i64> {
    let joined = join_split_groups(text);
    let chars: Vec<char> = joined.chars().collect();
    let lower: Vec<char> = joined.to_lowercase().chars().collect();
    if lower.len() != chars.len() {
        return None;
    }
    let mut i = 0usize;
    while i < lower.len() {
        let prev_letter = i > 0
            && lower
                .get(i.saturating_sub(1))
                .is_some_and(|c| c.is_alphabetic());
        let mark = if lower.get(i..i.saturating_add(2)) == Some(&['r', 'p'][..]) {
            2
        } else if lower.get(i..i.saturating_add(3)) == Some(&['i', 'd', 'r'][..]) {
            3
        } else {
            0
        };
        if mark > 0 && !prev_letter {
            let mut j = i.saturating_add(mark);
            while chars.get(j).is_some_and(|c| matches!(c, ' ' | '.' | ':')) {
                j = j.saturating_add(1);
            }
            let start = j;
            while chars
                .get(j)
                .is_some_and(|c| c.is_ascii_digit() || matches!(c, '.' | ','))
            {
                j = j.saturating_add(1);
            }
            if j > start && !chars.get(j).is_some_and(|c| c.is_alphanumeric()) {
                let token: String = chars
                    .get(start..j)
                    .map(|s| s.iter().collect())
                    .unwrap_or_default();
                if let Some(a) = parse_amount(&token) {
                    return Some(a);
                }
            }
        }
        i = i.saturating_add(1);
    }
    None
}

/// Photo OCR often breaks a price at its thousands separator: "28, 000", "28. 000", "28 000". Rejoin a group of 1–3
/// digits and a following group of exactly 3 digits when one space splits them (OCR blocks are two spaces apart).
pub(crate) fn join_split_groups(text: &str) -> String {
    let chars: Vec<char> = text.chars().collect();
    let digit = |i: usize| chars.get(i).is_some_and(char::is_ascii_digit);
    let mut out = String::with_capacity(text.len());
    let mut i = 0usize;
    while let Some(&c) = chars.get(i) {
        out.push(c);
        let next = i.saturating_add(1);
        // At the last digit of a 1–3 digit group that starts a token?
        if c.is_ascii_digit() && !digit(next) {
            let mut start = i;
            while start > 0 && digit(start.saturating_sub(1)) {
                start = start.saturating_sub(1);
            }
            let len = i.saturating_sub(start).saturating_add(1);
            let token_start = start == 0
                || chars
                    .get(start.saturating_sub(1))
                    .is_some_and(|c| *c == ' ' || *c == '.' || *c == ',' || *c == 'p' || *c == 'P');
            let sep = chars.get(next).copied().filter(|c| *c == '.' || *c == ',');
            let space_at = if sep.is_some() {
                next.saturating_add(1)
            } else {
                next
            };
            let group = space_at.saturating_add(1);
            let three = (0..3).all(|k| digit(group.saturating_add(k)));
            let ends = !digit(group.saturating_add(3))
                && !chars
                    .get(group.saturating_add(3))
                    .is_some_and(|c| *c == '.' || *c == ',');
            if token_start
                && (1..=3).contains(&len)
                && chars.get(space_at) == Some(&' ')
                && chars.get(space_at.saturating_add(1)) != Some(&' ')
                && three
                && ends
            {
                out.push('.');
                i = group;
                continue;
            }
        }
        i = next;
    }
    out
}

#[cfg(test)]
mod tests {
    use super::rightmost_amount;

    #[test]
    fn split_thousands_are_rejoined() {
        assert_eq!(rightmost_amount("SUB TOTAL 28, 000"), Some(28_000));
        assert_eq!(rightmost_amount("TOTAL 28 000"), Some(28_000));
        assert_eq!(rightmost_amount("Rp 6. 900"), Some(6_900));
        assert_eq!(rightmost_amount("2  15.000"), Some(15_000));
        assert_eq!(rightmost_amount("Meja 12  300"), Some(300));
    }

    #[test]
    fn amount_after_rupiah_mark() {
        use super::marked_amount;
        assert_eq!(
            marked_amount("Rp 6.900  21/12/2026 - 21:06:39 WIB"),
            Some(6_900)
        );
        assert_eq!(marked_amount("Rp6.900"), Some(6_900));
        assert_eq!(marked_amount("IDR 25,000"), Some(25_000));
        assert_eq!(marked_amount("CARDLESS2112202621064"), None);
        assert_eq!(marked_amount("Terpakai 621"), None);
    }
}
