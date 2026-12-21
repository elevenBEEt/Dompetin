//! Dev tool (never shipped). Reads receipts in the prepare.py format on stdin and runs the app's own Rust code.
//!   features : one CSV row per total candidate (id, split, source, value, row, is_total, features…)
//!   shop-features : the same for shop names
//!   totals   : one TSV row per receipt with the app's total itself (cleanup_score.py)
//!   eval2    : the same for one reading next to two (two_readings.py)
//!   eval     : one TSV row per receipt and field, rules next to the app
use receipt::{FEATURE_NAMES, OcrLine, SHOP_FEATURE_NAMES, parse_readings, parse_receipt, parse_receipt_rules, shop_candidates, total_candidates};
use std::io::{BufRead, Write};

struct Receipt {
    id: String,
    split: String,
    source: String,
    total: Option<i64>,
    date: Option<i64>,
    shop: Option<String>,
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
                date: p[4].parse().ok(),
                shop: (p[5] != "-").then(|| p[5].to_string()),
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

fn plain(s: &str) -> Vec<char> {
    s.to_lowercase().chars().filter(|c| c.is_ascii_alphanumeric()).collect()
}

/// 1 − edit distance / longer length, on letters and digits only: "MR D.1.Y" and "MR. D.I.Y" are the same shop.
fn similarity(a: &str, b: &str) -> f64 {
    let (a, b) = (plain(a), plain(b));
    if a.is_empty() || b.is_empty() {
        return 0.0;
    }
    let mut prev: Vec<usize> = (0..=b.len()).collect();
    for (i, x) in a.iter().enumerate() {
        let mut cur = vec![i + 1];
        for (j, y) in b.iter().enumerate() {
            cur.push((prev[j] + usize::from(x != y)).min(prev[j + 1] + 1).min(cur[j] + 1));
        }
        prev = cur;
    }
    1.0 - prev[b.len()] as f64 / a.len().max(b.len()) as f64
}
const SAME_SHOP: f64 = 0.8;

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
        "shop-features" => {
            writeln!(out, "id,split,source,value,row,is_shop,{}", SHOP_FEATURE_NAMES.join(",")).unwrap();
            for r in &receipts {
                let Some(truth) = &r.shop else { continue };
                let rules = parse_receipt_rules(&r.lines);
                for c in shop_candidates(&rules) {
                    let fs: Vec<String> = c.features.iter().map(|x| format!("{x}")).collect();
                    let name: String = plain(&c.value).into_iter().collect();
                    writeln!(out, "{},{},{},{},{},{},{}", r.id, r.split, r.source, name, c.row,
                        u8::from(similarity(&c.value, truth) >= SAME_SHOP), fs.join(",")).unwrap();
                }
            }
        }
        "eval" => {
            // field, split, source, id, rules right, rules tier, app right, app tier ("-" = left empty)
            for r in &receipts {
                let rules = parse_receipt_rules(&r.lines);
                let app = parse_receipt(&r.lines);
                let mut row = |field: &str, a: Option<(bool, String)>, b: Option<(bool, String)>| {
                    let show = |x: Option<(bool, String)>| x.map_or("0\t-".into(), |(ok, t)| format!("{}\t{t}", u8::from(ok)));
                    writeln!(out, "{field}\t{}\t{}\t{}\t{}\t{}", r.split, r.source, r.id, show(a), show(b)).unwrap();
                };
                if let Some(t) = r.total {
                    let f = |e: &receipt::Extraction| e.total.as_ref().map(|x| (x.value == t, format!("{:?}", x.tier)));
                    row("total", f(&rules), f(&app));
                }
                if let Some(t) = r.date {
                    let f = |e: &receipt::Extraction| e.date.as_ref().map(|x| (x.value == t, format!("{:?}", x.tier)));
                    row("date", f(&rules), f(&app));
                    // The same receipt with two Indonesian words at the bottom: is the date itself read right when the
                    // receipt shows it is Indonesian?
                    let mut lines = r.lines.clone();
                    let low = lines.iter().map(|l| l.bottom).max().unwrap_or(0);
                    lines.push(OcrLine { text: "Tunai Kembali Terima kasih".into(), left: 0, top: low + 500, right: 300, bottom: low + 530 });
                    let e = parse_receipt(&lines);
                    row("date-id", f(&rules), f(&e));
                }
                if let Some(t) = &r.shop {
                    let f = |e: &receipt::Extraction| e.merchant.as_ref().map(|x| (similarity(&x.value, t) >= SAME_SHOP, format!("{:?}", x.tier)));
                    row("shop", f(&rules), f(&app));
                }
            }
        }
        "totals" => {
            // split, source, id, true total, app's total, tier, true total was readable at all (for cleanup_score.py)
            for r in &receipts {
                let Some(t) = r.total else { continue };
                let e = parse_receipt(&r.lines);
                let seen = total_candidates(&parse_receipt_rules(&r.lines)).iter().any(|c| c.value == t);
                let (v, tier) = e.total.map_or(("-".into(), "-".into()), |x| (x.value.to_string(), format!("{:?}", x.tier)));
                writeln!(out, "{}\t{}\t{}\t{t}\t{v}\t{tier}\t{}", r.split, r.source, r.id, u8::from(seen)).unwrap();
            }
        }
        "eval2" => {
            // Two readings of one photo (two_readings.py: "<set>|first" then "<set>|gentle"): original alone next to both.
            for pair in receipts.chunk_by(|a, b| a.id == b.id && a.source.split('|').next() == b.source.split('|').next()) {
                let of = |k: &str| pair.iter().find(|r| r.source.ends_with(k));
                let (Some(a), Some(b)) = (of("|first"), of("|gentle")) else { continue };
                let (one, two) = (parse_receipt(&a.lines), parse_readings(&a.lines, &b.lines));
                let set = a.source.trim_end_matches("|first");
                let show = |x: Option<(bool, String)>| x.map_or("0\t-".into(), |(ok, t)| format!("{}\t{t}", u8::from(ok)));
                let mut row = |field: &str, x: Option<(bool, String)>, y: Option<(bool, String)>| {
                    writeln!(out, "{field}\t{}\t{set}\t{}\t{}\t{}", a.split, a.id, show(x), show(y)).unwrap();
                };
                if let Some(t) = a.total {
                    let f = |e: &receipt::Extraction| e.total.as_ref().map(|x| (x.value == t, format!("{:?}", x.tier)));
                    row("total", f(&one), f(&two));
                }
                if let Some(t) = a.date {
                    let f = |e: &receipt::Extraction| e.date.as_ref().map(|x| (x.value == t, format!("{:?}", x.tier)));
                    row("date", f(&one), f(&two));
                }
                if let Some(t) = &a.shop {
                    let f = |e: &receipt::Extraction| e.merchant.as_ref().map(|x| (similarity(&x.value, t) >= SAME_SHOP, format!("{:?}", x.tier)));
                    row("shop", f(&one), f(&two));
                }
            }
        }
        _ => eprintln!("usage: receipt-model features|shop-features|eval|eval2|totals < receipts.tsv"),
    }
}
