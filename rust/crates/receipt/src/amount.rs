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
fn tokens(text: &str) -> Vec<(String, Option<char>, Option<char>)> {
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
    tokens(text)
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
