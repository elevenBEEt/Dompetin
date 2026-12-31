//! Money-movement proofs (synthetic: invented names, numbers and amounts).

use receipt::{Flow, OcrLine, money_movement, parse_receipt};

/// One line per entry; "A || B" puts B on the same row, to the right.
fn lines(text: &str) -> Vec<OcrLine> {
    let mut out = Vec::new();
    for (i, row) in text.lines().enumerate() {
        let top = i32::try_from(i).unwrap_or(0).saturating_mul(40);
        for (j, part) in row.split("||").enumerate() {
            let left = i32::try_from(j).unwrap_or(0).saturating_mul(400);
            out.push(OcrLine {
                text: part.trim().to_string(),
                left,
                top,
                right: left.saturating_add(300),
                bottom: top.saturating_add(30),
            });
        }
    }
    out
}

fn movement(text: &str) -> Option<(Flow, Option<i64>)> {
    let rows: Vec<String> = parse_receipt(&lines(text))
        .rows
        .iter()
        .map(|r| r.text.clone())
        .collect();
    money_movement(&rows).map(|m| (m.flow, m.fee))
}

#[test]
fn bank_and_wallet_transfer_proofs_are_money_out() {
    for text in [
        "Transfer Berhasil\nRp 150.000\nPenerima || BUDI SANTOSO\nNo. Rekening || 1234567890",
        "Bukti Transfer\nNominal || Rp 75.000\nRekening Tujuan || 998877",
        "Transaction receipt\nRecipient || Jane Doe\nAccount number || 5566\nAmount || IDR 40,000",
        "m-Banking\nBI-FAST\nPenerima || SITI\nSumber Dana || 1122\nRp 20.000",
        "Money sent\nRp 30.000",
    ] {
        assert_eq!(movement(text), Some((Flow::Out, None)), "{text}");
    }
}

#[test]
fn cash_withdrawals_deposits_and_top_ups_are_money_out() {
    for text in [
        "ATM BANK CONTOH\nTARIK TUNAI\nRp 200.000",
        "SETOR TUNAI\nJumlah || Rp 500.000",
        "Top Up Berhasil\nRp 50.000",
    ] {
        assert_eq!(movement(text).map(|m| m.0), Some(Flow::Out), "{text}");
    }
}

#[test]
fn money_received_and_payslips_are_money_in() {
    for text in [
        "Dana Masuk\nRp 100.000\nPengirim || ANDI",
        "Kamu menerima Rp50.000 dari Andi",
        "You've received money\nIDR 25,000",
        "SLIP GAJI\nPT CONTOH\nGaji Bersih || Rp 3.000.000",
        "Transfer masuk\nRp 90.000\nBI-FAST\nPenerima || SAYA",
    ] {
        assert_eq!(movement(text), Some((Flow::In, None)), "{text}");
    }
}

#[test]
fn shop_receipts_are_not_movements() {
    for text in [
        // cash tendered is often printed as "Uang Diterima"
        "TOKO CONTOH\nRoti 15.000\nTOTAL || 15.000\nUang Diterima || 20.000\nKembali || 5.000",
        // a kuitansi: the holder paid
        "Telah terima dari: Budi\nUntuk pembayaran kos\nRp 800.000",
        // paid at a shop by QRIS or bank transfer: still spending
        "Pembayaran Berhasil\nQRIS\nMerchant || Kopi Contoh\nRp 18.000",
        "TOKO CONTOH\nTOTAL || 25.000\nBayar: Transfer BCA",
        // some banking apps never write "QRIS": the shop's national merchant id gives it away
        "Transaksi Berhasil!\nPenerima\nTOKO CONTOH\nNMID\nID1234567890123\nTotal\nRp 18.000\nSumber Dana\nTabungan 0000",
        // a QRIS payment names a "Penerima" and a source of funds too
        "Pembayaran QRIS Berhasil\nPenerima || Kopi Contoh\nSumber Dana || 1122\nRp 18.000",
        "TOKO CONTOH\nTOTAL || 25.000\nUntuk pesanan online silakan transfer ke rekening 12345 atas nama toko contoh jaya",
    ] {
        assert_eq!(movement(text), None, "{text}");
    }
}

#[test]
fn a_fee_is_read_and_kept_out_of_the_amount() {
    let text = "Transfer Berhasil\nPenerima || BUDI\nNominal || Rp 150.000\nBiaya Admin || Rp 2.500\nTotal || Rp 152.500";
    assert_eq!(movement(text), Some((Flow::Out, Some(2_500))));
    assert_eq!(
        parse_receipt(&lines(text)).total.map(|t| t.value),
        Some(150_000)
    );
}

#[test]
fn a_zero_fee_is_no_fee() {
    let text = "Transfer Berhasil\nRp 150.000\nPenerima || BUDI\nBiaya Admin || Rp 0";
    assert_eq!(movement(text), Some((Flow::Out, None)));
}

#[test]
fn money_in_names_the_sender_not_the_receiver() {
    let r = parse_receipt(&lines(
        "Dana Masuk\nRp 100.000\nPenerima || SAYA SENDIRI\nPengirim || ANDI WIJAYA",
    ));
    assert_eq!(r.merchant.map(|m| m.value).as_deref(), Some("Andi Wijaya"));
    let r = parse_receipt(&lines("Dana Masuk\nRp 100.000\nPenerima || SAYA SENDIRI"));
    assert_eq!(r.merchant.map(|m| m.value), None);
}

#[test]
fn a_withdrawal_and_a_deposit_say_which_way_cash_went() {
    let cash = |text: &str| {
        let rows: Vec<String> = text.lines().map(str::to_string).collect();
        money_movement(&rows).and_then(|m| m.cash)
    };
    assert_eq!(
        cash("ATM\nTARIK TUNAI\nRp 200.000"),
        Some(receipt::Cash::Withdrawal)
    );
    assert_eq!(
        cash("SETOR TUNAI\nRp 200.000"),
        Some(receipt::Cash::Deposit)
    );
    assert_eq!(cash("Transfer Berhasil\nRp 200.000"), None);
}
