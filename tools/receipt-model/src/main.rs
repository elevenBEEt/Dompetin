//! Dev tool (never shipped). Reads receipts in the prepare.py format on stdin and runs the app's own Rust code.
//!   features : one CSV row per total candidate (id, split, source, value, row, is_total, features…)
//!   eval     : one TSV row per receipt: id, split, source, truth, rules value, rules tier, app value, app tier
use receipt::{FEATURE_NAMES, OcrLine, parse_receipt, parse_receipt_rules, total_candidates};
use std::io::{BufRead, Write};

struct Receipt {
    id: String,
    split: String,
    source: String,
    total: Option<i64>,
    lines: Vec<OcrLine>,
}

fn read() -> Vec<Receipt> {
    let mut out: Vec<Receipt> = Vec::new();
    for line in std::io::stdin().lock().lines() {
        let line = line.expect("stdin");
        if let Some(h) = line.strip_prefix("### ") {
            let p: Vec<&str> = h.split('\t').collect();
            out.push(Receipt {
                id: p[0].into(),
                split: p[1].into(),
                source: p[2].into(),
                total: p[3].parse().ok(),
                lines: Vec::new(),
            });
            continue;
        }
        let p: Vec<&str> = line.split('\t').collect();
        if p.len() == 5 {
            if let (Some(r), Ok(l), Ok(t), Ok(rt), Ok(b)) =
                (out.last_mut(), p[1].parse(), p[2].parse(), p[3].parse(), p[4].parse())
            {
                r.lines.push(OcrLine { text: p[0].into(), left: l, top: t, right: rt, bottom: b });
            }
        }
    }
    out
}

fn main() {
    let mode = std::env::args().nth(1).unwrap_or_default();
    let mut out = std::io::BufWriter::new(std::io::stdout());
    let receipts = read();
    match mode.as_str() {
        "features" => {
            writeln!(out, "id,split,source,value,row,is_total,{}", FEATURE_NAMES.join(",")).unwrap();
            for r in &receipts {
                let Some(truth) = r.total else { continue };
                let rules = parse_receipt_rules(&r.lines);
                for c in total_candidates(&rules) {
                    let fs: Vec<String> = c.features.iter().map(|x| format!("{x}")).collect();
                    writeln!(out, "{},{},{},{},{},{},{}", r.id, r.split, r.source, c.value, c.row,
                        u8::from(c.value == truth), fs.join(",")).unwrap();
                }
            }
        }
        "eval" => {
            for r in &receipts {
                let Some(truth) = r.total else { continue };
                let rules = parse_receipt_rules(&r.lines);
                let app = parse_receipt(&r.lines);
                let show = |e: &receipt::Extraction| e.total.as_ref()
                    .map(|t| format!("{}\t{:?}", t.value, t.tier)).unwrap_or("-\t-".into());
                writeln!(out, "{}\t{}\t{}\t{}\t{}\t{}", r.id, r.split, r.source, truth, show(&rules), show(&app)).unwrap();
            }
        }
        _ => eprintln!("usage: receipt-model features|eval < receipts.tsv"),
    }
}
