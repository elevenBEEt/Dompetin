//! Runs the trained models (ADR 0010): boosted decision trees stored as flat arrays, no dependencies, no I/O.
//! They only choose and grade a candidate; its value is always something read from the receipt.

use crate::Tier;

/// One set of trees. A node with `left` = -1 is a leaf and keeps its value in `threshold`.
pub struct Forest {
    pub trees: &'static [u32],
    pub feature: &'static [u8],
    pub threshold: &'static [f64],
    pub left: &'static [i16],
    pub right: &'static [i16],
}

/// What "how sure" is measured by; training picks the one that works best on the dev receipts.
#[allow(dead_code)] // each model uses one of them
pub enum Confidence {
    /// The winner's share of all candidates' scores.
    Share,
    /// The winner's lead over the next different value.
    Lead,
    /// The checker's probability that the winner is right.
    Checker,
}

/// A ranker that makes a receipt's candidates compete, and the cut-offs for how sure it is.
pub struct Model {
    pub ranker: Forest,
    pub checker: Option<Forest>,
    pub confidence: Confidence,
    pub high: f64,
    pub medium: f64,
}

impl Forest {
    /// Sum over all trees. `None` if the model data is malformed.
    pub fn score(&self, features: &[f32]) -> Option<f64> {
        let mut score = 0.0;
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
        Some(score)
    }
}

impl Model {
    /// The best candidate, how sure the model is, and its raw score. The first one wins a tie.
    pub fn best<'a, C, V: PartialEq>(
        &self,
        candidates: &'a [C],
        features: impl Fn(&C) -> &[f32],
        value: impl Fn(&C) -> V,
    ) -> Option<(&'a C, Tier, f64)> {
        let scored: Vec<(&C, f64)> = candidates
            .iter()
            .filter_map(|c| self.ranker.score(features(c)).map(|s| (c, s)))
            .collect();
        let mut best: Option<(&C, f64)> = None;
        for (c, s) in &scored {
            if best.is_none_or(|(_, b)| *s > b) {
                best = Some((c, *s));
            }
        }
        let (pick, top) = best?;
        let same = |c: &C| value(c) == value(pick);
        let confidence = match self.confidence {
            Confidence::Share => {
                let share = |all: bool| -> f64 {
                    scored
                        .iter()
                        .filter(|(c, _)| all || same(c))
                        .map(|(_, s)| (s - top).exp())
                        .sum()
                };
                share(false) / share(true)
            }
            Confidence::Lead => {
                let next = scored
                    .iter()
                    .filter(|(c, _)| !same(c))
                    .map(|(_, s)| *s)
                    .reduce(f64::max)
                    .unwrap_or(-20.0);
                top - next
            }
            Confidence::Checker => {
                let raw = self.checker.as_ref()?.score(features(pick))?;
                1.0 / (1.0 + (-raw).exp())
            }
        };
        let tier = if confidence >= self.high {
            Tier::High
        } else if confidence >= self.medium {
            Tier::Medium
        } else {
            Tier::Low
        };
        Some((pick, tier, top))
    }
}

#[cfg(test)]
mod tests {
    use super::Model;
    use crate::{features, shop, shop_model, total_model};

    /// The app must compute what training measured: same features in the same order, same scores.
    fn same_as_trainer<const N: usize>(model: &Model, parity: &[([f32; N], f64, f64)]) {
        for (features, rank, check) in parity {
            let close = |got: Option<f64>, want: f64| {
                assert!(
                    got.is_some_and(|g| (g - want).abs() < 1e-9),
                    "{got:?} != {want}"
                );
            };
            close(model.ranker.score(features), *rank);
            if let Some(checker) = &model.checker {
                close(checker.score(features), *check);
            }
        }
        // Guards against a fixture that only holds easy losers.
        assert!(parity.iter().any(|(_, r, _)| *r > 1.0));
        assert!(parity.iter().any(|(_, r, _)| *r < -1.0));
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
