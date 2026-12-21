//! What a receipt row is about, from its words (Indonesian and English, PRD §20.4).

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Label {
    /// "Grand Total", "Total Bayar", "Total Belanja" …
    TotalStrong,
    /// "Total", "Jumlah", "Amount".
    Total,
    Subtotal,
    Tax,
    Discount,
    /// Cash handed over ("Tunai", "Cash").
    Cash,
    /// Other payment lines (debit, QRIS, e-wallets): usually equal to the total.
    Tender,
    /// "Kembali", "Kembalian", "Change".
    Change,
    /// Item counts, fees and similar rows that are not the money total.
    Ignore,
    /// Account, card, terminal and reference numbers (bank / e-wallet receipts): never an amount.
    Identifier,
}

fn words(lower: &str) -> Vec<&str> {
    lower
        .split(|c: char| !c.is_alphanumeric())
        .filter(|w| !w.is_empty())
        .collect()
}

fn has_word(ws: &[&str], w: &str) -> bool {
    ws.contains(&w)
}

fn has_pair(ws: &[&str], a: &str, b: &str) -> bool {
    ws.windows(2)
        .any(|p| p.first() == Some(&a) && p.get(1) == Some(&b))
}

pub fn classify(text: &str) -> Option<Label> {
    let lower = text.to_lowercase();
    let ws = words(&lower);
    let any = |list: &[&str]| list.iter().any(|w| has_word(&ws, w));
    if lower.contains("subtotal") || has_pair(&ws, "sub", "total") {
        return Some(Label::Subtotal);
    }
    if any(&["qty", "item", "items", "pcs", "kuantitas", "quantity"]) && !any(&["bayar"]) {
        return Some(Label::Ignore);
    }
    // "Ttl Makanan", "Total Minuman": per-group subtotals, not the bill.
    if any(&["ttl", "total"])
        && any(&[
            "makanan", "minuman", "food", "foods", "drink", "drinks", "beverage",
        ])
    {
        return Some(Label::Ignore);
    }
    if any(&[
        "kembali",
        "kembalian",
        "kembalinya",
        "change",
        "changed",
        "changes",
    ]) {
        return Some(Label::Change);
    }
    if any(&["grandtotal", "totalbayar", "totalbelanja", "totaltagihan"])
        || has_pair(&ws, "grand", "total")
        || ["bayar", "belanja", "tagihan", "pembayaran", "harga", "due"]
            .iter()
            .any(|w| has_pair(&ws, "total", w))
        || has_pair(&ws, "jumlah", "bayar")
        || has_pair(&ws, "amount", "due")
    {
        return Some(Label::TotalStrong);
    }
    // Fees on transfer / e-wallet receipts ("Biaya Admin Rp 0") are not the amount paid.
    if any(&["biaya", "admin", "fee"]) && !any(&["total"]) {
        return Some(Label::Ignore);
    }
    if any(&["ppn", "pajak", "tax", "pb1", "vat", "service", "srv"]) || lower.contains("dpp") {
        return Some(Label::Tax);
    }
    if any(&[
        "diskon", "discount", "disc", "potongan", "hemat", "voucher", "promo",
    ]) {
        return Some(Label::Discount);
    }
    if any(&["total", "jumlah", "amount", "tagihan", "ttl", "nominal"]) {
        return Some(Label::Total);
    }
    if any(&["tunai", "cash"]) {
        return Some(Label::Cash);
    }
    if any(&[
        "pan",
        "terminal",
        "tid",
        "mid",
        "nmid",
        "rrn",
        "ref",
        "referensi",
        "reference",
        "trace",
        "approval",
        "appr",
        "rekening",
        "rek",
        "account",
        "acc",
        "va",
        "nik",
        "npwp",
        "dari",
        "id",
        "no",
        "nomor",
        "number",
        "kode",
        "code",
        "invoice",
        "inv",
        "telp",
        "hp",
        "phone",
        "nohp",
    ]) {
        return Some(Label::Identifier);
    }
    if any(&[
        "bayar",
        "dibayar",
        "debit",
        "kartu",
        "card",
        "qris",
        "gopay",
        "ovo",
        "dana",
        "shopeepay",
        "edc",
        "visa",
        "mastercard",
        "master",
        "amex",
        "jcb",
        "flazz",
        "emoney",
        "linkaja",
    ]) {
        return Some(Label::Tender);
    }
    None
}
