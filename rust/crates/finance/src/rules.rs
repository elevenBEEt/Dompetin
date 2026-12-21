//! Automatic category rules (PRD §14): match a merchant text, suggest a category. Pure and deterministic.

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Rule {
    pub id: String,
    /// Case-insensitive substring of the merchant text.
    pub merchant_contains: String,
    pub category: String,
    pub enabled: bool,
}

/// The winning rule for `merchant`: the longest matching pattern (most specific) wins; ties go to the
/// smaller id so the result never depends on input order. Empty patterns and disabled rules never match.
pub fn match_rule<'a>(rules: &'a [Rule], merchant: &str) -> Option<&'a Rule> {
    let hay = merchant.to_lowercase();
    rules
        .iter()
        .filter(|r| r.enabled && !r.merchant_contains.trim().is_empty())
        .filter(|r| hay.contains(&r.merchant_contains.trim().to_lowercase()))
        .max_by(|a, b| {
            a.merchant_contains
                .trim()
                .chars()
                .count()
                .cmp(&b.merchant_contains.trim().chars().count())
                .then_with(|| b.id.cmp(&a.id))
        })
}

#[cfg(test)]
#[allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::arithmetic_side_effects
)]
mod tests {
    use super::*;

    fn r(id: &str, pat: &str, cat: &str, enabled: bool) -> Rule {
        Rule {
            id: id.into(),
            merchant_contains: pat.into(),
            category: cat.into(),
            enabled,
        }
    }

    #[test]
    fn longest_pattern_wins_regardless_of_order() {
        let a = vec![
            r("1", "indo", "Misc", true),
            r("2", "indomaret", "Groceries", true),
        ];
        let b = vec![a[1].clone(), a[0].clone()];
        assert_eq!(
            match_rule(&a, "INDOMARET Point").unwrap().category,
            "Groceries"
        );
        assert_eq!(
            match_rule(&b, "INDOMARET Point").unwrap().category,
            "Groceries"
        );
    }

    #[test]
    fn ties_break_by_id_and_disabled_or_empty_never_match() {
        let rules = vec![
            r("b", "kopi", "B", true),
            r("a", "kopi", "A", true),
            r("c", "", "C", true),
            r("d", "kopi kenangan", "D", false),
        ];
        assert_eq!(match_rule(&rules, "Kopi Kenangan").unwrap().id, "a");
        assert!(match_rule(&rules, "Warung").is_none());
    }
}
