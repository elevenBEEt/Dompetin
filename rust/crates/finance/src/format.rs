//! Display formatting for money. Integer-only. Indonesian style: "." groups thousands, "," is the decimal mark.

// Digit arithmetic on u64/u128 magnitudes of an i64; none of it can overflow.
#![allow(clippy::arithmetic_side_effects)]

use crate::Money;

fn group(digits: &str) -> String {
    let mut out = String::new();
    for (i, c) in digits.chars().enumerate() {
        if i > 0 && (digits.len() - i).is_multiple_of(3) {
            out.push('.');
        }
        out.push(c);
    }
    out
}

fn symbol(code: &str) -> String {
    if code == "IDR" {
        "Rp".to_owned()
    } else {
        code.to_owned()
    }
}

/// "Rp 1.234.567", negative as "-Rp 1.234". Currencies with a scale show that many decimals after ",".
pub fn format_money(m: Money) -> String {
    let scale = u32::from(m.currency().scale());
    let abs = m.minor().unsigned_abs();
    let unit = 10u64.pow(scale);
    let (whole, frac) = (abs / unit, abs % unit);
    let mut s = format!(
        "{} {}",
        symbol(m.currency().code()),
        group(&whole.to_string())
    );
    if scale > 0 {
        s.push_str(&format!(",{frac:0width$}", width = scale as usize));
    }
    if m.minor() < 0 { format!("-{s}") } else { s }
}

/// Short form for tight spots: "Rp 238k", "Rp 2.1m"; in Indonesian "Rp 238 rb", "Rp 2,1 jt" ("m" would read as miliar,
/// a thousand times more). Rounds half up on the displayed digit. Whole units only.
pub fn format_compact(m: Money, indonesian: bool) -> String {
    let (point, million, thousand) = if indonesian {
        (',', " jt", " rb")
    } else {
        ('.', "m", "k")
    };
    let scale = u32::from(m.currency().scale());
    let abs = u128::from(m.minor().unsigned_abs()) / 10u128.pow(scale);
    let sign = if m.minor() < 0 { "-" } else { "" };
    let sym = symbol(m.currency().code());
    if abs >= 1_000_000 {
        let tenths = (abs + 50_000) / 100_000; // million with one decimal
        format!("{sign}{sym} {}{point}{}{million}", tenths / 10, tenths % 10)
    } else if abs >= 1_000 {
        format!("{sign}{sym} {}{thousand}", (abs + 500) / 1_000)
    } else {
        format!("{sign}{sym} {abs}")
    }
}

#[cfg(test)]
#[allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::arithmetic_side_effects
)]
mod tests {
    use super::*;
    use crate::Currency;

    fn idr(n: i64) -> Money {
        Money::new(n, Currency::IDR)
    }

    #[test]
    fn full_format() {
        assert_eq!(format_money(idr(0)), "Rp 0");
        assert_eq!(format_money(idr(999)), "Rp 999");
        assert_eq!(format_money(idr(1_000)), "Rp 1.000");
        assert_eq!(format_money(idr(2_262_000)), "Rp 2.262.000");
        assert_eq!(format_money(idr(-150_000)), "-Rp 150.000");
        assert_eq!(format_money(idr(i64::MIN)), "-Rp 9.223.372.036.854.775.808");
    }

    #[test]
    fn decimals_for_scaled_currencies() {
        let usd = Money::new(123_456, Currency::new("USD", 2).unwrap());
        assert_eq!(format_money(usd), "USD 1.234,56");
        assert_eq!(
            format_money(Money::new(-5, Currency::new("USD", 2).unwrap())),
            "-USD 0,05"
        );
    }

    #[test]
    fn compact_forms_match_the_mockup() {
        assert_eq!(format_compact(idr(238_000), false), "Rp 238k");
        assert_eq!(format_compact(idr(11_000), false), "Rp 11k");
        assert_eq!(format_compact(idr(2_100_000), false), "Rp 2.1m");
        assert_eq!(format_compact(idr(1_500_000), false), "Rp 1.5m");
        assert_eq!(format_compact(idr(950), false), "Rp 950");
        assert_eq!(format_compact(idr(-2_100_000), false), "-Rp 2.1m");
        assert_eq!(format_compact(idr(238_000), true), "Rp 238 rb");
        assert_eq!(format_compact(idr(-2_150_000), true), "-Rp 2,2 jt");
        assert_eq!(format_compact(idr(950), true), "Rp 950");
    }
}
