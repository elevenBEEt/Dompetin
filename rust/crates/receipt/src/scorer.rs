//! Runs the trained scorers (ADR 0010): boosted decision trees stored as flat arrays, no dependencies, no I/O.
//! Probabilities only choose and grade a candidate; its value is always something read from the receipt.

use crate::Tier;

/// One trained model. A node with `left` = -1 is a leaf and keeps its value in `threshold`.
pub struct Forest {
    pub init: f64,
    /// Confidence is the lead over the next different value (true) or the probability itself (false).
    pub margin: bool,
    pub high: f64,
    pub medium: f64,
    pub trees: &'static [u32],
    pub feature: &'static [u8],
    pub threshold: &'static [f64],
    pub left: &'static [i16],
    pub right: &'static [i16],
}

impl Forest {
    /// Probability that a candidate is the right one. `None` if the model data is malformed.
    pub fn probability(&self, features: &[f32]) -> Option<f64> {
        let mut score = self.init;
        for root in self.trees {
            let mut node = usize::try_from(*root).ok()?;
            // Children always come after their parent, so this walk ends; the bound guards against bad data.
            let mut steps = 0u8;
            loop {
                let threshold = *self.threshold.get(node)?;
                let left = *self.left.get(node)?;
                if left < 0 {
                    score += threshold;
                    break;
                }
                let x = f64::from(*features.get(usize::from(*self.feature.get(node)?))?);
                let next = if x <= threshold {
                    left
                } else {
                    *self.right.get(node)?
                };
                node = usize::try_from(next).ok()?;
                steps = steps.checked_add(1)?;
            }
        }
        Some(1.0 / (1.0 + (-score).exp()))
    }

    /// The most likely candidate and how sure the model is. The first one wins a tie.
    pub fn best<'a, C, V: PartialEq>(
        &self,
        candidates: &'a [C],
        features: impl Fn(&C) -> &[f32],
        value: impl Fn(&C) -> V,
    ) -> Option<(&'a C, Tier)> {
        let scored: Vec<(&C, f64)> = candidates
            .iter()
            .filter_map(|c| self.probability(features(c)).map(|p| (c, p)))
            .collect();
        let mut best: Option<(&C, f64)> = None;
        for (c, p) in &scored {
            if best.is_none_or(|(_, b)| *p > b) {
                best = Some((c, *p));
            }
        }
        let (pick, p) = best?;
        let confidence = if self.margin {
            let other = scored
                .iter()
                .filter(|(c, _)| value(c) != value(pick))
                .map(|(_, p)| *p)
                .fold(0.0, f64::max);
            p - other
        } else {
            p
        };
        let tier = if confidence >= self.high {
            Tier::High
        } else if confidence >= self.medium {
            Tier::Medium
        } else {
            Tier::Low
        };
        Some((pick, tier))
    }
}

#[cfg(test)]
mod tests {
    use super::Forest;
    use crate::{features, shop, shop_model, total_model};

    /// The app must compute what training measured: same features in the same order, same probability.
    fn same_as_trainer<const N: usize>(model: &Forest, parity: &[([f32; N], f64)]) {
        for (features, expected) in parity {
            let got = model.probability(features).unwrap_or(f64::NAN);
            assert!((got - expected).abs() < 1e-9, "{got} != {expected}");
        }
        // Guards against a fixture that only holds easy zeros.
        assert!(parity.iter().any(|(_, p)| *p > 0.8));
        assert!(parity.iter().any(|(_, p)| *p < 0.1));
    }

    #[test]
    fn total_model_matches_the_trainer() {
        assert_eq!(features::FEATURE_NAMES, total_model::FEATURE_NAMES);
        same_as_trainer(&total_model::MODEL, &total_model::PARITY);
    }

    #[test]
    fn shop_model_matches_the_trainer() {
        assert_eq!(shop::SHOP_FEATURE_NAMES, shop_model::FEATURE_NAMES);
        same_as_trainer(&shop_model::MODEL, &shop_model::PARITY);
    }
}
