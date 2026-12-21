// Reads receipts from stdin: "text\tleft\ttop\tright\tbottom" lines, a line "===" ends a receipt.
// Prints one line per receipt: total\ttier\tmerchant\tdate\twarnings
use receipt::{OcrLine, parse_receipt};
use std::io::{BufRead, Write};
fn main() {
    let stdin = std::io::stdin();
    let mut out = std::io::stdout();
    let mut cur: Vec<OcrLine> = Vec::new();
    for line in stdin.lock().lines() {
        let line = line.unwrap();
        if line == "===" {
            let r = parse_receipt(&cur);
            let t = r.total.as_ref().map(|t| format!("{}\t{:?}", t.value, t.tier)).unwrap_or("-\t-".into());
            let m = r.merchant.as_ref().map(|m| m.value.clone()).unwrap_or("-".into());
            let d = r.date.as_ref().map(|d| d.value.to_string()).unwrap_or("-".into());
            writeln!(out, "{t}\t{m}\t{d}\t{:?}\t{}", r.warnings, r.rows.iter().map(|x| x.text.as_str()).collect::<Vec<_>>().join(" ¦ ")).unwrap();
            cur.clear();
            continue;
        }
        let p: Vec<&str> = line.split('\t').collect();
        if p.len() == 5 {
            cur.push(OcrLine { text: p[0].into(), left: p[1].parse().unwrap(), top: p[2].parse().unwrap(), right: p[3].parse().unwrap(), bottom: p[4].parse().unwrap() });
        }
    }
}
