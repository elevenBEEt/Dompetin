//! Runs the trained total scorer (ADR 0010): boosted decision trees stored as flat arrays, no dependencies, no I/O.
//! Probabilities only choose and grade a candidate; the amount itself is always the integer read from the receipt.

use crate::Tier;
use crate::features::{Candidate, FEATURES};
use crate::total_model as model;

/// Probability that a candidate is the receipt's total. `None` if the model data is malformed.
pub fn probability(features: &[f32; FEATURES]) -> Option<f64> {
    let mut score = model::INIT;
    for root in model::TREES {
        let mut node = usize::try_from(root).ok()?;
        // Children always come after their parent, so this walk ends; the bound guards against bad data.
        let mut steps = 0u8;
        loop {
            let threshold = *model::THRESHOLD.get(node)?;
            let left = *model::LEFT.get(node)?;
            if left < 0 {
                score += threshold;
                break;
            }
            let x = f64::from(*features.get(usize::from(*model::FEATURE.get(node)?))?);
            let next = if x <= threshold {
                left
            } else {
                *model::RIGHT.get(node)?
            };
            node = usize::try_from(next).ok()?;
            steps = steps.checked_add(1)?;
        }
    }
    Some(1.0 / (1.0 + (-score).exp()))
}

/// The most likely total and how sure the model is. The first one wins a tie.
pub fn best_total(candidates: &[Candidate]) -> Option<(&Candidate, Tier)> {
    let scored: Vec<(&Candidate, f64)> = candidates
        .iter()
        .filter_map(|c| probability(&c.features).map(|p| (c, p)))
        .collect();
    let mut best: Option<(&Candidate, f64)> = None;
    for (c, p) in &scored {
        if best.is_none_or(|(_, b)| *p > b) {
            best = Some((c, *p));
        }
    }
    let (pick, p) = best?;
    let confidence = if model::MARGIN {
        let other = scored
            .iter()
            .filter(|(c, _)| c.value != pick.value)
            .map(|(_, p)| *p)
            .fold(0.0, f64::max);
        p - other
    } else {
        p
    };
    let tier = if confidence >= model::HIGH {
        Tier::High
    } else if confidence >= model::MEDIUM {
        Tier::Medium
    } else {
        Tier::Low
    };
    Some((pick, tier))
}

#[cfg(test)]
mod tests {
    use super::probability;
    use crate::features::FEATURE_NAMES;
    use crate::total_model as model;

    /// The app must compute what training measured: same features in the same order, same probability.
    #[test]
    fn matches_the_trainer() {
        assert_eq!(FEATURE_NAMES, model::FEATURE_NAMES);
        for (features, expected) in &model::PARITY {
            let got = probability(features).unwrap_or(f64::NAN);
            assert!((got - expected).abs() < 1e-9, "{got} != {expected}");
        }
        // Guards against a fixture that only holds easy zeros.
        assert!(model::PARITY.iter().any(|(_, p)| *p > 0.9));
        assert!(model::PARITY.iter().any(|(_, p)| *p < 0.1));
    }
}
