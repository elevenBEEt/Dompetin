use crate::scorer::Forest;
pub static MODEL: Forest = Forest {
    init: 0.0,
    margin: false,
    high: 2.0,
    medium: 2.0,
    trees: &[],
    feature: &[],
    threshold: &[],
    left: &[],
    right: &[],
};
