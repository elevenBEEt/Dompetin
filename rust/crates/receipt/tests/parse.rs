//! Synthetic receipts (invented stores and amounts; no real receipt data).

use finance::days_from_civil;
use receipt::{
    DateMatch, OcrLine, Tier, Warning, find_dates, parse_amount, parse_receipt, parse_receipt_rules,
};

/// One line per entry; "A || B" puts B on the same row, to the right (as OCR splits label and price).
fn lines(text: &str) -> Vec<OcrLine> {
    let mut out = Vec::new();
    for (i, row) in text.lines().enumerate() {
        let top = i32::try_from(i).unwrap_or(0).saturating_mul(40);
        for (j, part) in row.split("||").enumerate() {
            let j = i32::try_from(j).unwrap_or(0);
            let left = j.saturating_mul(400);
            let nudge = if j.rem_euclid(2) == 1 { 4 } else { 0 };
            out.push(OcrLine {
                text: part.trim().to_string(),
                left,
                top: top.saturating_add(nudge),
                right: left.saturating_add(300),
                bottom: top.saturating_add(30),
            });
        }
    }
    out
}

fn day(y: i64, m: u32, d: u32) -> i64 {
    days_from_civil(y, m, d).unwrap_or_default()
}

#[test]
fn amounts_in_rupiah_formats() {
    assert_eq!(parse_amount("25.000"), Some(25_000));
    assert_eq!(parse_amount("Rp25,000"), Some(25_000));
    assert_eq!(parse_amount("1.250.000,00"), Some(1_250_000));
    assert_eq!(parse_amount("1,250,000.00"), Some(1_250_000));
    assert_eq!(parse_amount("25000"), Some(25_000));
    assert_eq!(parse_amount("12.5"), None); // neither thousands nor 2-digit decimals
    assert_eq!(parse_amount("1.25.000"), None);
    assert_eq!(parse_amount("9999999999999"), None);
}

#[test]
fn dates_named_numeric_and_ambiguous() {
    assert_eq!(
        find_dates("Tgl: 21 Desember 2026 19:42"),
        vec![DateMatch::Exact {
            day: day(2026, 12, 21),
            named: true
        }]
    );
    assert_eq!(
        find_dates("21-Des-26"),
        vec![DateMatch::Exact {
            day: day(2026, 12, 21),
            named: true
        }]
    );
    assert_eq!(
        find_dates("2026-12-21"),
        vec![DateMatch::Exact {
            day: day(2026, 12, 21),
            named: true
        }]
    );
    assert_eq!(
        find_dates("21/12/2026 10:00"),
        vec![DateMatch::Exact {
            day: day(2026, 12, 21),
            named: false
        }]
    );
    assert_eq!(
        find_dates("12/21/2026"),
        vec![DateMatch::Exact {
            day: day(2026, 12, 21),
            named: false
        }]
    );
    assert_eq!(
        find_dates("03/04/26"),
        vec![DateMatch::Ambiguous("03/04/26".into())]
    );
    assert_eq!(
        find_dates("05/05/26"),
        vec![DateMatch::Exact {
            day: day(2026, 5, 5),
            named: false
        }]
    );
    assert!(find_dates("TOTAL 1.250.000").is_empty());
    assert!(find_dates("31/02/2026").is_empty());
}

#[test]
fn minimarket_receipt_with_cash_and_change() {
    let r = parse_receipt(&lines(
        "TOKO SEJAHTERA MART\nJl. Melati No. 12\nTelp 021-5550101\n21/12/2026 19:42\nKasir: Rina\nSusu UHT 1L || 18.500\nRoti Tawar || 15.000\n2 x Telur || 6.000\nSUBTOTAL || 39.500\nTOTAL || 39.500\nTUNAI || 50.000\nKEMBALI || 10.500\nTerima kasih",
    ));
    let total = r.total.unwrap_or_else(unreachable_total);
    assert_eq!(total.value, 39_500);
    assert_eq!(total.tier, Tier::High, "cash − change agrees");
    assert_eq!(r.date.as_ref().map(|d| d.value), Some(day(2026, 12, 21)));
    assert_eq!(
        r.merchant.as_ref().map(|m| m.value.as_str()),
        Some("Toko Sejahtera Mart")
    );
    assert_eq!(r.category_hint.as_deref(), Some("groceries"));
    assert_eq!(r.cash, Some(50_000));
    assert_eq!(r.change, Some(10_500));
    assert!(r.warnings.is_empty(), "{:?}", r.warnings);
}

fn unreachable_total() -> receipt::Field<i64> {
    receipt::Field {
        value: -1,
        row: 0,
        tier: Tier::Low,
    }
}

#[test]
fn restaurant_with_tax_and_grand_total_on_next_line() {
    let r = parse_receipt(&lines(
        "Warung Kopi Senja\n12 Jan 2026\nNasi Goreng || 30.000\nEs Teh || 8.000\nSub Total || 38.000\nPB1 10% || 3.800\nGRAND TOTAL\nRp 41.800\nDebit BCA || 41.800",
    ));
    assert_eq!(
        r.total.as_ref().map(|t| (t.value, t.tier)),
        Some((41_800, Tier::High))
    );
    assert_eq!(r.tax, Some(3_800));
    assert_eq!(
        r.date.as_ref().map(|d| (d.value, d.tier)),
        Some((day(2026, 1, 12), Tier::High))
    );
    assert_eq!(
        r.merchant.as_ref().map(|m| m.value.as_str()),
        Some("Warung Kopi Senja")
    );
    assert_eq!(r.category_hint.as_deref(), Some("food"));
}

#[test]
fn item_count_and_discount_rows_are_not_the_total() {
    let r = parse_receipt(&lines(
        "Apotek Sehat\nTotal Item: 3 || 3\nDiskon || 5.000\nTotal Bayar || 95.000\nQRIS || 95.000",
    ));
    assert_eq!(r.total.as_ref().map(|t| t.value), Some(95_000));
    assert_eq!(r.category_hint.as_deref(), Some("health"));
}

#[test]
fn cash_change_mismatch_lowers_confidence() {
    let r = parse_receipt(&lines(
        "Kedai Mie\nTOTAL || 27.000\nTUNAI || 50.000\nKEMBALIAN || 20.000",
    ));
    assert_eq!(
        r.total.as_ref().map(|t| (t.value, t.tier)),
        Some((27_000, Tier::Low))
    );
    assert!(r.warnings.contains(&Warning::CashChangeMismatch));
}

#[test]
fn missing_things_stay_missing() {
    let r = parse_receipt(&lines("terima kasih\n03/04/26"));
    assert!(r.total.is_none());
    assert!(r.date.is_none());
    assert!(r.merchant.is_none());
    assert!(r.warnings.contains(&Warning::NoTotal));
    assert!(
        r.warnings
            .contains(&Warning::AmbiguousDate("03/04/26".into()))
    );
    assert!(r.warnings.contains(&Warning::NoMerchant));
}

#[test]
fn no_label_falls_back_to_cash_minus_change_then_largest() {
    let r = parse_receipt(&lines("Toko Abadi\nTunai || 100.000\nKembali || 12.000"));
    assert_eq!(
        r.total.as_ref().map(|t| (t.value, t.tier)),
        Some((88_000, Tier::Medium))
    );
    assert!(r.warnings.contains(&Warning::NoTotalLabel));

    let r = parse_receipt(&lines("Toko Abadi\nBaju || 120.000\nCelana || 180.000"));
    assert_eq!(
        r.total.as_ref().map(|t| (t.value, t.tier)),
        Some((180_000, Tier::Low))
    );
}

#[test]
fn disagreeing_totals_are_flagged() {
    let r = parse_receipt(&lines("Toko A\nTotal || 50.000\nTotal || 55.000"));
    assert_eq!(
        r.total.as_ref().map(|t| (t.value, t.tier)),
        Some((55_000, Tier::Low))
    );
    assert!(r.warnings.contains(&Warning::TotalsDisagree));
}

#[test]
fn times_and_phone_numbers_are_not_amounts() {
    let r = parse_receipt(&lines("Toko B\n21/12/2026 19:42\nTotal || 15.000"));
    assert_eq!(r.total.as_ref().map(|t| t.value), Some(15_000));
}

#[test]
fn never_panics_on_odd_input() {
    for text in [
        "",
        "||",
        "\n\n",
        "Rp",
        "Total",
        "Total\nTotal",
        "99/99/9999",
        "1.2.3.4.5",
        "ⓣⓞⓣⓐⓛ 5",
        "TOTAL || -5.000",
    ] {
        let _ = parse_receipt(&lines(text));
    }
}

// Bank / e-wallet e-receipts (screenshots): no "Total" line, an app name on top and long ID numbers.

#[test]
fn bank_qris_payment_screenshot() {
    let r = parse_receipt(&lines(
        "BCA\nRp 6.900\n21/12/2026 - 21:06:39 WIB\nPembayaran ke || TOKO SERBA ADA 7\nPengakuisisi || BCA\nLokasi Merchant || JAKARTA UTARA\nMerchant PAN || 9360001412345678\nTerminal ID || A1B2C3D4\nDari || 1234567890\nCustomer PAN || 9360001498765432",
    ));
    let total = r.total.unwrap_or_else(unreachable_total);
    assert_eq!(total.value, 6_900);
    assert!(total.tier >= Tier::Medium, "{:?}", total.tier);
    assert_eq!(
        r.merchant.as_ref().map(|m| m.value.as_str()),
        Some("Toko Serba Ada 7")
    );
    assert_eq!(r.date.as_ref().map(|d| d.value), Some(day(2026, 12, 21)));
    assert!(
        !r.warnings.contains(&Warning::NoTotalLabel),
        "{:?}",
        r.warnings
    );
}

#[test]
fn ewallet_payment_screenshot() {
    let r = parse_receipt(&lines(
        "Pembayaran berhasil\nRp25.000\nKe || Kopi Nusantara\nMetode || Saldo\nID Transaksi || 88001234567\n21 Des 2026 08:15",
    ));
    assert_eq!(r.total.map(|t| t.value), Some(25_000));
    assert_eq!(
        r.merchant.as_ref().map(|m| m.value.as_str()),
        Some("Kopi Nusantara")
    );
}

#[test]
fn bank_transfer_screenshot_ignores_account_and_fee() {
    let r = parse_receipt(&lines(
        "Transfer Berhasil\nRp 150.000\nPenerima || BUDI SANTOSO\nNo. Rekening || 1234567890\nBiaya Admin || Rp 0\nNo. Referensi || 556677889900\n21/12/2026 10:00",
    ));
    assert_eq!(r.total.map(|t| t.value), Some(150_000));
    assert_eq!(
        r.merchant.as_ref().map(|m| m.value.as_str()),
        Some("Budi Santoso")
    );
}

// Patterns found by scoring against the CORD dataset (public CC-BY receipt photos, kept outside the repo).
// These are synthetic re-creations: invented shops and amounts, same layout problems.

/// Lines with a per-line vertical offset, as on a photo taken at an angle.
fn tilted(rows: &[(&str, Option<&str>)], rise_per_px: i32) -> Vec<OcrLine> {
    let mut out = Vec::new();
    for (i, (label, value)) in rows.iter().enumerate() {
        let top = i32::try_from(i).unwrap_or(0).saturating_mul(40);
        out.push(OcrLine {
            text: (*label).into(),
            left: 0,
            top,
            right: 250,
            bottom: top.saturating_add(24),
        });
        if let Some(v) = value {
            let lift = rise_per_px.saturating_mul(500) / 100;
            let t = top.saturating_add(lift);
            out.push(OcrLine {
                text: (*v).into(),
                left: 500,
                top: t,
                right: 650,
                bottom: t.saturating_add(24),
            });
        }
    }
    out
}

#[test]
fn tilted_photo_keeps_label_and_price_together() {
    // Prices sit 15 px higher than their labels (more than half the text height): each label used to get the next
    // item's price.
    let r = parse_receipt(&tilted(
        &[
            ("Es Teh Manis", Some("8.000")),
            ("Nasi Goreng", Some("25.000")),
            ("Ayam Bakar", Some("30.000")),
            ("SUBTOTAL", Some("63.000")),
            ("TOTAL", Some("63.000")),
            ("TUNAI", Some("100.000")),
            ("KEMBALI", Some("37.000")),
        ],
        -3,
    ));
    assert_eq!(
        r.total.map(|t| (t.value, t.tier)),
        Some((63_000, Tier::High))
    );
    assert_eq!(r.change, Some(37_000));
}

#[test]
fn one_word_grand_total_and_changed() {
    let r = parse_receipt(&lines(
        "KEDAI CONTOH\nTeh Tarik || 24.000\nSUB-TOTAL || 24.000\nGRANDTOTAL || 24.000\nCASH || 50.000\nCHANGED || 26.000",
    ));
    assert_eq!(r.total.map(|t| t.value), Some(24_000));
    assert_eq!(r.change, Some(26_000));
}

#[test]
fn group_subtotals_and_quantity_rows_are_not_the_bill() {
    let r = parse_receipt(&lines(
        "RM CONTOH\nNasi || 30.000\nTeh || 7.000\n14 Total || 37.000\nTtl Makanan || 30.000\nTtl Minuman || 7.000\nTotal quantity || 3",
    ));
    assert_eq!(r.total.map(|t| t.value), Some(37_000));
}

#[test]
fn grand_total_amount_on_the_card_line_but_not_card_digits() {
    let r = parse_receipt(&lines(
        "CAFE CONTOH\nKopi || 45.000\nGRAND TOTAL\nBCA EDC || 45,000",
    ));
    assert_eq!(r.total.map(|t| t.value), Some(45_000));
    let r = parse_receipt(&lines(
        "CAFE CONTOH\nKopi || 19,000\nGRAND TOTAL\nVISA 4821",
    ));
    assert_ne!(r.total.map(|t| t.value), Some(4_821));
}

#[test]
fn only_a_subtotal_line_is_the_bill() {
    let r = parse_receipt(&lines(
        "TOKO CONTOH\nCuka Apel || 98000\nSub Total || 98000\nTunai || 100000\nKembalian || 2000",
    ));
    let total = r.total.unwrap_or_else(unreachable_total);
    assert_eq!(total.value, 98_000);
    assert!(total.tier >= Tier::Medium, "{:?}", total.tier);
}

#[test]
fn ocr_split_thousands_and_tiny_totals() {
    let r = parse_receipt(&lines("WARUNG CONTOH\nTOTAL || 28, 000"));
    assert_eq!(r.total.map(|t| t.value), Some(28_000));
    let r = parse_receipt(&lines("WARUNG CONTOH\nTOTAL || 9"));
    assert_eq!(
        r.total.map(|t| t.tier),
        Some(Tier::Low),
        "Rp 9 is a cut-off amount"
    );
}

#[test]
fn rupiah_amount_sharing_a_row_with_the_date() {
    // Phone OCR put the big "Rp 6.900" and the small date under it on one row; a reference number ends in digits.
    let r = parse_receipt(&lines(
        "Pembayaran QRIS Berhasil\nRp 6.900 || 21/12/2026 - 21:06:39 WIB\nPembayaran ke || TOKO SERBA ADA 7\nTerminal ID || A1B2C3D4\nRef || CARDLESS2112202 621\nRRN || 456789123",
    ));
    // The amount is right; it is still flagged "Check this" (Low), which is the safe side.
    assert_eq!(r.total.map(|t| t.value), Some(6_900));
    assert_eq!(r.date.as_ref().map(|d| d.value), Some(day(2026, 12, 21)));
}

/// "Pembayaran QRIS Berhasil" looks like a payment line, so the rules read the number below it: the year.
#[test]
fn model_overrules_the_rules_when_amount_and_date_share_a_line() {
    let l = lines(
        "Pembayaran QRIS Berhasil\nRp 6.900 21 Des 2026 21:06:39 WIB\nPembayaran ke || TOKO SERBA ADA 7\nPengakuisisi || BCA\nMerchant PAN || 9360001412345678\nTerminal ID || A1B2C3D4\nDari || 1234567890\nRRN || 123456789012",
    );
    let rules = receipt::parse_receipt_rules(&l);
    assert_eq!(
        rules.total.map(|t| t.value),
        Some(2_026),
        "rules' known failure"
    );
    assert_eq!(parse_receipt(&l).total.map(|t| t.value), Some(6_900));
}

/// However sure the model is, a receipt that contradicts itself is always flagged. (The bare model says High here.)
#[test]
fn model_never_hides_a_contradiction() {
    for (text, warning) in [
        (
            "TOKO CONTOH\nBeras || 50.000\nTotal || 50.000\nTunai || 100.000\nKembali || 20.000",
            Warning::CashChangeMismatch,
        ),
        (
            "TOKO CONTOH\nTeh || 9.000\nRoti || 41.000\nSubtotal || 50.000\nTotal || 45.000\nTotal || 50.000",
            Warning::TotalsDisagree,
        ),
    ] {
        let r = parse_receipt(&lines(text));
        assert_eq!(r.total.map(|t| t.tier), Some(Tier::Low), "{text}");
        assert!(r.warnings.contains(&warning), "{text}");
    }
}

/// OCR drops the space between a label, a date and a time.
#[test]
fn dates_glued_to_labels_and_times() {
    let exact = |d: i64, named: bool| vec![DateMatch::Exact { day: d, named }];
    let d = day(2026, 12, 21);
    for text in [
        "Tgl:21/12/2026",
        "Tgl21/12/2026 19:42",
        "21/12/202619:42",
        "21/12/2619:42:10",
        "21 / 12 / 2026",
        "21.12.26",
    ] {
        assert_eq!(find_dates(text), exact(d, false), "{text}");
    }
    for text in [
        "21Des2026",
        "21 Des, 2026 19:42",
        "21-Des-2026",
        "2026-12-2119:42",
    ] {
        assert_eq!(find_dates(text), exact(d, true), "{text}");
    }
    // Document, phone and tax numbers, prices, impossible days and years.
    for text in [
        "INV 12-03-18-0045",
        "1-12-03-18",
        "0812/12/2026",
        "01.234.567.8-901.000",
        "23-11-88",
        "12.500",
        "32/12/2026",
        "21/12/2026/7",
    ] {
        assert!(find_dates(text).is_empty(), "{text}");
    }
}

/// 09/03 is 9 March on an Indonesian receipt; without such evidence it stays blank and asks (PRD §20.4).
#[test]
fn unclear_dates_need_evidence_from_the_receipt() {
    let date = |text: &str| {
        let r = parse_receipt(&lines(text));
        (r.date.map(|d| (d.value, d.tier)), r.warnings)
    };
    let ambiguous = Warning::AmbiguousDate("09/03/2026".into());

    let (d, w) = date("TOKO CONTOH\n09/03/2026\nTOTAL || Rp 25.000\nTunai || Rp 50.000");
    assert_eq!(d, Some((day(2026, 3, 9), Tier::Medium)));
    assert!(!w.contains(&ambiguous));

    // The same day written out elsewhere settles it too, in either order.
    let (d, _) = date("SHOP\n09/03/2026\nTOTAL || 25.00\nPrinted 3 Sep 2026");
    assert_eq!(d, None, "3 September isn't 9 March");
    let (d, _) = date("SHOP\n09/03/2026\nTOTAL || 25.00\nPrinted 9 Mar 2026");
    assert_eq!(d.map(|d| d.0), Some(day(2026, 3, 9)));

    for text in [
        "SHOP\n09/03/2026\nTOTAL || 25.00",
        "SHOP\n09/03/2026\nTOTAL || Rp 25.000",
        "SHOP\n09/03/2026\nTerima kasih",
    ] {
        let (d, w) = date(text);
        assert_eq!(d, None, "{text}");
        assert!(w.contains(&ambiguous), "{text}");
    }
}

#[test]
fn expiry_and_promo_dates_are_not_the_purchase_date() {
    let r = parse_receipt(&lines(
        "TOKO CONTOH\nPromo berlaku s/d 31/12/2026\n21/11/2026 19:42\nTOTAL || 25.000",
    ));
    assert_eq!(r.date.map(|d| d.value), Some(day(2026, 11, 21)));
    let only = parse_receipt(&lines("TOKO CONTOH\nEXP 31/12/2026\nTOTAL || 25.000"));
    assert_eq!(only.date.map(|d| d.tier), Some(Tier::Low));
}

/// Nominal + admin fee = total isn't two totals that disagree; an unexplained difference still is. The amount is what
/// was sent; the fee is reported on its own (and saved as its own expense).
#[test]
fn a_printed_fee_explains_two_totals() {
    let transfer = |fee: &str| {
        parse_receipt(&lines(&format!(
            "Transfer Berhasil\nPenerima || SITI RAHAYU\nNominal Transfer || Rp 250.000\nBiaya Admin || Rp {fee}\nTotal Transaksi || Rp 252.500\nNomor Referensi || 12345678901234"
        )))
    };
    let r = transfer("2.500");
    assert_eq!(r.total.as_ref().map(|t| t.value), Some(250_000));
    let rows: Vec<String> = r.rows.iter().map(|row| row.text.clone()).collect();
    assert_eq!(
        receipt::money_movement(&rows).and_then(|m| m.fee),
        Some(2_500)
    );
    assert!(r.total.is_some_and(|t| t.tier >= Tier::Medium));
    assert!(!r.warnings.contains(&Warning::TotalsDisagree));
    let r = transfer("1.000");
    assert_eq!(r.total.map(|t| t.tier), Some(Tier::Low));
    assert!(r.warnings.contains(&Warning::TotalsDisagree));
}

/// "Rn6.900" and "2S7.500" are still amounts; when digits had to be put back, it always asks.
#[test]
fn misread_rupiah_marks_and_digits() {
    let read = |amount: &str| {
        parse_receipt(&lines(&format!(
            "Transaksi Berhasil\nPenerima || TOKO SERBA ADA\nTotal Bayar || {amount}\nMetode || Saldo\nNo. Referensi || 123456789012"
        )))
        .total
        .map(|t| (t.value, t.tier))
    };
    for text in ["Rp 6.900", "Rn6.900", "Ap 6.900"] {
        assert_eq!(read(text).map(|t| t.0), Some(6_900), "{text}");
    }
    assert_eq!(read("Rp 2S7.500"), Some((257_500, Tier::Low)));
    assert_eq!(read("Rp 1O.000"), Some((10_000, Tier::Low)));
}

/// The name people know, not the company behind it and not the address.
#[test]
fn shop_is_the_brand_on_top() {
    for (text, name) in [
        (
            "INDOTOKO\nPT INDOTOKO PRISMA TAMA\nJL. MELATI RAYA NO. 5, JAKARTA\nNPWP 01.234.567.8-901.000\n21.12.26 19:42\nTEH BOTOL || 5.000\nTOTAL || 5.000",
            "Indotoko",
        ),
        (
            "Warung Bu Sri\nJl. Kenanga No. 12 Bandung\nTelp 022-1234567\nNasi Ayam || 20.000\nTotal || 20.000\nTunai || 20.000",
            "Warung Bu Sri",
        ),
        (
            "SELAMAT DATANG\nKOPI NUSANTARA\nJL. SUDIRMAN KAV 5\nEs Kopi || 18.000\nTOTAL || 18.000",
            "Kopi Nusantara",
        ),
    ] {
        let r = parse_receipt(&lines(text));
        assert_eq!(r.merchant.map(|m| m.value).as_deref(), Some(name));
    }
}

/// Without a brand above it, the company is the only name there is; a greeting, bank header or address isn't a brand.
#[test]
fn company_name_stands_when_nothing_better_is_above() {
    for above in ["SELAMAT DATANG", "BCA", "NPWP 01.234.567.8-901.000"] {
        let r = parse_receipt(&lines(&format!(
            "{above}\nPT INDOTOKO PRISMA TAMA\nJL. MELATI RAYA NO. 5, JAKARTA\n21.12.26 19:42\nTEH BOTOL || 5.000\nTOTAL || 5.000"
        )));
        assert_eq!(
            r.merchant.map(|m| m.value).as_deref(),
            Some("PT Indotoko Prisma Tama"),
            "{above}"
        );
    }
}

/// One readable line has nothing to compete with: that must never look like certainty.
#[test]
fn a_lone_name_is_never_sure() {
    let r = parse_receipt(&lines("Kedai Mie\n21.12.26"));
    assert!(r.merchant.is_none_or(|m| m.tier == Tier::Low));
}

/// The model is sure of this one (tax and change add up), but a digit was put back: the user must still look.
#[test]
fn repaired_digits_always_ask() {
    let r = parse_receipt(&lines(
        "Kedai Mie\nMie Ayam || 25.000\nEs Teh || 5.000\nSubtotal || 30.000\nPajak 10% || 3.000\nGrand Total || 3E.000\nGRAND TOTAL || 33.0O0\nTunai || 50.000\nKembali || 17.000",
    ));
    assert_eq!(
        r.total.map(|t| (t.value, t.tier)),
        Some((33_000, Tier::Low))
    );
}

/// Scribbles and stamps above the name: the rules take the first line, the model looks at what stands around it.
#[test]
fn model_finds_the_shop_below_stray_words() {
    for stray in ["COPY", "tan ah kow", "lunas"] {
        let text = lines(&format!(
            "{stray}\nKEDAI KOPI MAWAR\nJL. KENANGA NO. 5 BANDUNG\nTELP 022-1234567\nEs Kopi || 18.000\nTOTAL || 18.000"
        ));
        assert_ne!(
            parse_receipt_rules(&text).merchant.map(|m| m.row),
            Some(1),
            "{stray}"
        );
        assert_eq!(
            parse_receipt(&text).merchant.map(|m| m.value).as_deref(),
            Some("Kedai Kopi Mawar"),
            "{stray}"
        );
    }
}

const SLIP: &str = "20/01/2024 09:12\nRoti || 15.000\nSusu || 10.000\nTOTAL || 25.000\nTUNAI || 50.000\nKEMBALI || 25.000";

/// Parser v6 found these names but doubted them, so clear receipts lost their quick accept button.
#[test]
fn a_clear_indonesian_header_gives_a_sure_name() {
    for (header, name) in [
        (
            "TOKO MAJU JAYA\nJl. Kenanga No. 5 Bandung",
            "Toko Maju Jaya",
        ),
        (
            "TOKO MAJU JAYA\nJl. Kenanga No. 5 Bandung\nTelp 022-1234567",
            "Toko Maju Jaya",
        ),
        (
            "INDOTOKO\nPT INDOTOKO PRISMA TAMA\nJL. MELATI RAYA NO. 5, JAKARTA\nNPWP 01.234.567.8-901.000",
            "Indotoko",
        ),
        (
            "Warung Bu Sri\nJl. Melati 7 Yogyakarta\n0812-3456-7890",
            "Warung Bu Sri",
        ),
        (
            "PT CONTOH PANGAN SEJAHTERA\nWARUNG BU SRI\nJl. Melati 7 Yogyakarta\n0812-3456-7890",
            "Warung Bu Sri",
        ),
    ] {
        let shop = parse_receipt(&lines(&format!("{header}\n{SLIP}"))).merchant;
        assert!(
            shop.as_ref()
                .is_some_and(|m| m.value == name && m.tier > Tier::Low),
            "{name}: {shop:?}"
        );
    }
}

/// With the name torn off, the best line left is an address or a till line: never a sure shop.
#[test]
fn a_torn_off_name_is_never_sure() {
    for header in [
        "JL Imam Bonjol No. 224\nMakassar\nKasir RINA",
        "Pelanggan: Umum\nJL. TEUKU UMAR NO. 124\nMALANG\nTelp 0341-555000",
        "NPWP 01.234.567.8-901.000\nJalan Merdeka 5\nDepok",
    ] {
        let r = parse_receipt(&lines(&format!("{header}\n{SLIP}")));
        assert!(
            r.merchant.as_ref().is_none_or(|m| m.tier == Tier::Low),
            "{:?}",
            r.merchant
        );
    }
}
