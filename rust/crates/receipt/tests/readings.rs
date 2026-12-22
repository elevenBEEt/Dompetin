//! Two readings of one photo (ADR 0011). All receipts are made up.
#![allow(clippy::unwrap_used, clippy::arithmetic_side_effects)]

use receipt::{OcrLine, Tier, Warning, parse_readings, parse_receipt};

fn lines(text: &str) -> Vec<OcrLine> {
    let mut out = Vec::new();
    for (i, row) in text.lines().enumerate() {
        let top = i32::try_from(i).unwrap() * 40;
        for (j, cell) in row.split("||").enumerate() {
            let left = i32::try_from(j).unwrap() * 400;
            out.push(OcrLine {
                text: cell.trim().to_string(),
                left,
                top,
                right: left + 300,
                bottom: top + 30,
            });
        }
    }
    out
}

const GOOD: &str = "Kedai Mie\nJl. Kenanga No. 5 Bandung\n21 Des 2026\nMie Ayam || 25.000\nEs Teh || 5.000\nSubtotal || 30.000\nTotal || 30.000\nTunai || 50.000\nKembali || 20.000";

#[test]
fn the_same_text_twice_changes_nothing() {
    let once = parse_receipt(&lines(GOOD));
    assert!(once.total.as_ref().is_some_and(|t| t.tier > Tier::Low));
    assert_eq!(parse_readings(&lines(GOOD), &lines(GOOD)), once);
    // No cleaned copy (or nothing readable in it): exactly the single reading.
    assert_eq!(parse_readings(&lines(GOOD), &[]), once);
    assert_eq!(parse_readings(&[], &lines(GOOD)), once);
}

/// Each copy is sure on its own and nothing on the receipt settles it: 25.000 or 26.000?
#[test]
fn a_different_total_always_asks() {
    let seen = |price: &str| {
        lines(&format!(
            "Kedai Mie\n21 Des 2026\nMie Ayam || {price}\nTotal || {price}\nQRIS || {price}"
        ))
    };
    let (a, b) = (seen("25.000"), seen("26.000"));
    for one in [&a, &b] {
        assert_eq!(parse_receipt(one).total.unwrap().tier, Tier::High);
    }
    for (x, y) in [(&a, &b), (&b, &a)] {
        assert_eq!(parse_readings(x, y).total.unwrap().tier, Tier::Low);
    }
}

/// The original only shows an unlabelled guess; the cleaned copy shows the total line. The better evidence wins, whichever
/// copy it is in.
#[test]
fn the_surer_copy_wins() {
    let guess = "Kedai Mie\n21 Des 2026\nParkir || 90.000\nMie Ayam || 25.000";
    assert_ne!(parse_receipt(&lines(guess)).total.unwrap().value, 30_000);
    for (a, b) in [(guess, GOOD), (GOOD, guess)] {
        let r = parse_readings(&lines(a), &lines(b));
        let total = r.total.unwrap();
        assert_eq!((total.value, total.tier), (30_000, Tier::Low));
    }
}

/// One digit misread in one copy, but cash minus change gives the same answer in both: nothing to ask.
#[test]
fn the_same_answer_from_a_damaged_copy_is_no_disagreement() {
    let damaged = GOOD.replace("Total || 30.000", "Total || 80.000");
    let r = parse_readings(&lines(GOOD), &lines(&damaged));
    assert_eq!(r.total.unwrap().value, 30_000);
}

#[test]
fn the_cleaned_copy_fills_in_what_a_shadow_hid() {
    let dark = "Kedai Mie\nJl. Kenanga No. 5 Bandung";
    let r = parse_readings(&lines(dark), &lines(GOOD));
    let total = r.total.unwrap();
    assert_eq!((total.value, total.tier), (30_000, Tier::Low)); // only one copy shows it: the user looks
    assert!(!r.warnings.contains(&Warning::NoTotal));
    assert!(!r.warnings.contains(&Warning::NoDate));
    assert!(r.date.is_some());
}

/// A clean-up that wipes out faint print must not take away what the original shows.
#[test]
fn a_failed_clean_up_loses_nothing() {
    let r = parse_readings(&lines(GOOD), &lines("Kedai Mie"));
    let once = parse_receipt(&lines(GOOD));
    let total = r.total.unwrap();
    assert_eq!((total.value, total.tier), (30_000, Tier::Low)); // seen once only: still shown, but the user looks
    assert_eq!(r.date.unwrap().value, once.date.unwrap().value);
    assert_eq!(r.merchant.unwrap().value, once.merchant.unwrap().value);
}

/// Every field points at a line that really contains it, also when the fields come from different readings.
#[test]
fn fields_point_at_the_line_they_were_read_from() {
    let no_date = GOOD.replace("21 Des 2026\n", "");
    let no_total = "Kedai Mie\nJl. Kenanga No. 5 Bandung\n21 Des 2026";
    for (a, b) in [(no_date.as_str(), no_total), (no_total, no_date.as_str())] {
        let r = parse_readings(&lines(a), &lines(b));
        let date = r.date.unwrap();
        let total = r.total.unwrap();
        let shop = r.merchant.unwrap();
        assert!(r.rows.get(date.row).unwrap().text.contains("21 Des 2026"));
        assert!(r.rows.get(total.row).unwrap().text.contains("30.000"));
        assert!(r.rows.get(shop.row).unwrap().text.contains("Kedai Mie"));
    }
}

/// An unclear date in one copy stays unclear: the warning keeps the printed text for the user.
#[test]
fn an_unclear_date_keeps_its_warning_once() {
    let text = "TOKO CONTOH\n03/04/2026\nTOTAL || 25.000";
    let r = parse_readings(&lines(text), &lines(text));
    assert!(r.date.is_none());
    let unclear = |w: &&Warning| matches!(w, Warning::AmbiguousDate(_));
    assert_eq!(r.warnings.iter().filter(unclear).count(), 1);
    let r = parse_readings(&lines("TOKO CONTOH\nTOTAL || 25.000"), &lines(text));
    assert_eq!(r.warnings.iter().filter(unclear).count(), 1);
}

/// A letter misread in the cleaned copy is no reason to doubt a name the original is sure of.
#[test]
fn a_sure_shop_name_stands() {
    let text = "KOPI NUSANTARA\nMall Contoh Lt. 2\nJakarta Utara\nTelp: 021-5551234\nKasir: Dewi\nNo: 00123\n20/01/2024 09:12\nEs Kopi || 25.000\nTOTAL || 25.000";
    let once = parse_receipt(&lines(text)).merchant.unwrap();
    assert!(once.tier > Tier::Low);
    let blurred = text.replace("NUSANTARA", "NU5ANTRA");
    let r = parse_readings(&lines(text), &lines(&blurred));
    assert_eq!(r.merchant.unwrap(), once);
}

/// Both copies are unsure and differ. The items add up to 30.000, so the model scores that amount higher, whichever copy
/// shows it; the user is still asked.
#[test]
fn unsure_copies_show_the_amount_that_fits_the_receipt() {
    let seen = |total: &str| {
        lines(&format!(
            "Kedai Mie\n21 Des 2026\nMie Ayam || 25.000\nEs Teh || 5.000\nTctal || {total}"
        ))
    };
    let (right, wrong) = (seen("30.000"), seen("80.000"));
    for one in [&right, &wrong] {
        assert_eq!(parse_receipt(one).total.unwrap().tier, Tier::Low);
    }
    for (a, b) in [(&right, &wrong), (&wrong, &right)] {
        let total = parse_readings(a, b).total.unwrap();
        assert_eq!((total.value, total.tier), (30_000, Tier::Low));
    }
}
