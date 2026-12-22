//! The quick-add box (PRD §9): several entries in one line, with type, person and accounts.
//! What isn't clear is reported as a [`QuickProblem`]; nothing is guessed and no text is dropped silently.

// Index arithmetic is bounded by the word count; money arithmetic lives in `quickadd` and is checked.
#![allow(clippy::arithmetic_side_effects)]

use crate::quickadd::{find_amount, is_income_word};
use crate::{Currency, Money, TxKind};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum QuickProblem {
    NoAmount,
    /// A bare number under 1.000 ("kopi 25"): probably 25k, but that's for the user to say.
    SmallAmount,
    /// Two amounts in one entry ("kopi 25k 30k").
    TwoAmounts,
    /// Lent or borrowed, but no name.
    NoPerson,
    /// A loan word in a place that doesn't say who lent to whom ("Budi pinjam 50k").
    UnclearLoan,
    /// A transfer without a known destination account.
    NoAccount,
    /// A transfer from an account to itself.
    SameAccount,
    /// Paying back a loan: recorded on the Owed screen, where the outstanding amount is known.
    Repayment,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct QuickEntry {
    /// The part of the text this entry came from, as typed.
    pub text: String,
    pub amount: Option<Money>,
    pub note: String,
    /// `Expense`, `Income`, `Transfer`, `MoneyLent` or `MoneyBorrowed`.
    pub kind: TxKind,
    pub person: Option<String>,
    /// Index into the account names given: paid from, or for income and borrowed money, paid into.
    pub account: Option<usize>,
    pub to_account: Option<usize>,
    /// Default expense category this note usually means ("bensin" → "Transport").
    pub category_hint: Option<&'static str>,
    pub problem: Option<QuickProblem>,
}

const LENT: &[&str] = &[
    "lent",
    "lend",
    "pinjamkan",
    "pinjemin",
    "minjemin",
    "meminjamkan",
];
const BORROWED: &[&str] = &[
    "borrowed", "borrow", "pinjam", "minjem", "ngutang", "utang", "hutang",
];
const TRANSFER: &[&str] = &["transfer", "tf", "trf", "move", "pindah", "pindahkan"];
const SELF_WORDS: &[&str] = &["i", "aku", "saya", "gue", "gw"];
const TO: &[&str] = &["to", "ke", "kepada", "into", "->", "→"];
const FROM: &[&str] = &["from", "dari", "sama"];
const PAID_WITH: &[&str] = &[
    "from", "dari", "pakai", "pake", "via", "with", "using", "by",
];
const PAID_INTO: &[&str] = &["to", "ke", "into", "via", "in"];
const REASON: &[&str] = &["for", "buat", "untuk"];

const CATEGORY_WORDS: &[(&str, &[&str])] = &[
    (
        "Food",
        &[
            "lunch",
            "dinner",
            "breakfast",
            "coffee",
            "kopi",
            "makan",
            "makanan",
            "sarapan",
            "nasi",
            "bakso",
            "mie",
            "ayam",
            "snack",
            "jajan",
            "food",
            "minum",
            "teh",
            "warteg",
            "seblak",
            "gofood",
            "grabfood",
        ],
    ),
    (
        "Transport",
        &[
            "bus",
            "bensin",
            "gojek",
            "gocar",
            "goride",
            "grab",
            "ojek",
            "ojol",
            "parkir",
            "parking",
            "taxi",
            "taksi",
            "train",
            "kereta",
            "krl",
            "mrt",
            "transport",
            "angkot",
            "tol",
            "fuel",
            "pertalite",
        ],
    ),
    (
        "Bills",
        &[
            "listrik",
            "pln",
            "pulsa",
            "kuota",
            "internet",
            "wifi",
            "kos",
            "kost",
            "rent",
            "sewa",
            "bill",
            "bills",
            "electricity",
            "tagihan",
        ],
    ),
    (
        "Groceries",
        &["groceries", "sayur", "beras", "galon", "telur", "belanja"],
    ),
    (
        "Education",
        &[
            "buku", "book", "books", "print", "fotokopi", "fotocopy", "ukt", "spp", "kuliah",
            "course", "tuition",
        ],
    ),
    (
        "Health",
        &[
            "obat", "medicine", "dokter", "doctor", "apotek", "pharmacy", "vitamin",
        ],
    ),
    (
        "Entertainment",
        &[
            "movie", "nonton", "bioskop", "game", "netflix", "spotify", "konser", "concert",
        ],
    ),
    (
        "Shopping",
        &[
            "baju",
            "sepatu",
            "clothes",
            "shoes",
            "shopee",
            "tokopedia",
            "skincare",
        ],
    ),
    ("Gift", &["gift", "kado", "hadiah"]),
];

/// Income only: these words never turn a purchase into income by themselves.
const INCOME_CATEGORY_WORDS: &[(&str, &[&str])] = &[
    ("Allowance", &["allowance", "sangu", "saku"]),
    ("Salary", &["salary", "wage", "wages", "gaji", "gajian"]),
    ("Freelance", &["freelance"]),
];

fn is(word: Option<&String>, list: &[&str]) -> bool {
    word.is_some_and(|w| list.contains(&w.as_str()))
}

/// Letters and digits only, lower case, so "e-wallet", "E Wallet" and "ewallet" are the same account.
fn key(s: &str) -> String {
    s.chars()
        .filter(|c| c.is_alphanumeric())
        .flat_map(char::to_lowercase)
        .collect()
}

/// The words still unread. `lower` always mirrors `raw`.
struct Words {
    raw: Vec<String>,
    lower: Vec<String>,
}

impl Words {
    fn new(raw: Vec<String>) -> Self {
        let lower = raw.iter().map(|w| w.to_lowercase()).collect();
        Self { raw, lower }
    }
    fn len(&self) -> usize {
        self.raw.len()
    }
    fn remove(&mut self, start: usize, count: usize) {
        let end = (start + count).min(self.len());
        self.raw.drain(start..end);
        self.lower.drain(start..end);
    }
    fn join(&self) -> String {
        self.raw.join(" ")
    }
    fn starts(&self, list: &[&str]) -> bool {
        is(self.lower.first(), list)
    }
    fn starts_pair(&self, a: &[&str], b: &[&str]) -> bool {
        self.starts(a) && is(self.lower.get(1), b)
    }

    /// The account named at word `i`, and how many words its name takes (longest match wins).
    fn account_at(&self, i: usize, accounts: &[String]) -> Option<(usize, usize)> {
        for n in (1..=3usize).rev() {
            let Some(words) = self.lower.get(i..i + n) else {
                continue;
            };
            let typed = key(&words.concat());
            if typed.is_empty() {
                continue;
            }
            if let Some(a) = accounts.iter().position(|name| key(name) == typed) {
                return Some((a, n));
            }
        }
        None
    }

    /// Takes "<preposition> <account>" out of the words.
    fn take_account(&mut self, prepositions: &[&str], accounts: &[String]) -> Option<usize> {
        for i in 0..self.len() {
            if is(self.lower.get(i), prepositions)
                && let Some((a, n)) = self.account_at(i + 1, accounts)
            {
                self.remove(i, 1 + n);
                return Some(a);
            }
        }
        None
    }

    /// Takes an account name out wherever it stands.
    fn take_bare_account(&mut self, accounts: &[String]) -> Option<usize> {
        for i in 0..self.len() {
            if let Some((a, n)) = self.account_at(i, accounts) {
                self.remove(i, n);
                return Some(a);
            }
        }
        None
    }

    /// Takes an account name off the end ("kopi gopay"), but only if something is left to say what it was for.
    fn take_last_account(&mut self, accounts: &[String]) -> Option<usize> {
        for i in 1..self.len() {
            if let Some((a, n)) = self.account_at(i, accounts)
                && i + n == self.len()
            {
                self.remove(i, n);
                return Some(a);
            }
        }
        None
    }
}

/// Splits on new lines, ";" and commas, except a comma between two digits ("1,5 juta").
fn split_entries(text: &str) -> Vec<String> {
    let chars: Vec<char> = text.chars().collect();
    let digit = |i: Option<usize>| {
        i.and_then(|i| chars.get(i))
            .is_some_and(char::is_ascii_digit)
    };
    let mut parts = vec![String::new()];
    for (i, &c) in chars.iter().enumerate() {
        let decimal = c == ',' && digit(i.checked_sub(1)) && digit(Some(i + 1));
        if matches!(c, '\n' | ';') || (c == ',' && !decimal) {
            parts.push(String::new());
        } else if let Some(last) = parts.last_mut() {
            last.push(c);
        }
    }
    parts
        .into_iter()
        .map(|p| p.trim().to_owned())
        .filter(|p| !p.is_empty())
        .collect()
}

/// Reads everything typed in the quick-add box. `accounts` are the names of the accounts that can be used.
pub fn parse_entries(text: &str, accounts: &[String], currency: Currency) -> Vec<QuickEntry> {
    split_entries(text)
        .into_iter()
        .map(|part| parse_entry(part, accounts, currency))
        .collect()
}

fn parse_entry(text: String, accounts: &[String], currency: Currency) -> QuickEntry {
    let tokens: Vec<&str> = text.split_whitespace().collect();
    // Zero, overflow and malformed numbers all mean the same here: no usable amount yet.
    let found = if currency.scale() == 0 {
        find_amount(&tokens, currency).ok().flatten()
    } else {
        None
    };
    let mut problem = match found {
        None => Some(QuickProblem::NoAmount),
        Some(f) if !f.strong && f.amount.minor() < 1_000 => Some(QuickProblem::SmallAmount),
        Some(_) => None,
    };
    let rest: Vec<String> = tokens
        .iter()
        .enumerate()
        .filter(|(i, _)| found.is_none_or(|f| *i < f.start || *i >= f.start + f.count))
        .map(|(_, t)| (*t).to_owned())
        .collect();
    if found.is_some() {
        let left: Vec<&str> = rest.iter().map(String::as_str).collect();
        let second = find_amount(&left, currency).ok().flatten();
        if second.is_some_and(|f| f.strong || f.amount.minor() >= 1_000) {
            problem = problem.or(Some(QuickProblem::TwoAmounts));
        }
    }
    let mut w = Words::new(rest);
    if w.len() > 1 && w.starts(SELF_WORDS) {
        w.remove(0, 1);
    }

    let mut kind = TxKind::Expense;
    let mut person = None;
    let mut account = None;
    let mut to_account = None;

    let repay = w.starts_pair(&["bayar", "lunasi", "lunasin"], &["utang", "hutang"])
        || w.starts_pair(&["pay", "paid"], &["back"])
        || w.lower.iter().any(|t| t == "repaid" || t == "lunas");
    let top_up = if w.starts(&["topup", "top-up", "isi"]) {
        1
    } else if w.starts_pair(&["top"], &["up"]) {
        2
    } else {
        0
    };
    // "topup gopay" moves money between accounts; "isi bensin" and "topup pulsa" are ordinary spending.
    let tops_up_account = top_up > 0
        && (w.account_at(top_up, accounts).is_some()
            || (is(w.lower.get(top_up), TO) && w.account_at(top_up + 1, accounts).is_some()));

    if repay {
        problem = Some(QuickProblem::Repayment);
    } else if w.starts(LENT) || w.starts(BORROWED) {
        let lent = w.starts(LENT);
        kind = if lent {
            TxKind::MoneyLent
        } else {
            TxKind::MoneyBorrowed
        };
        w.remove(0, 1);
        account = w.take_account(if lent { PAID_WITH } else { PAID_INTO }, accounts);
        if w.starts(TO) || w.starts(FROM) {
            w.remove(0, 1);
        }
        let end = w
            .lower
            .iter()
            .position(|t| REASON.contains(&t.as_str()))
            .unwrap_or(w.len());
        let name = w.raw.get(..end).unwrap_or_default().join(" ");
        w.remove(0, end + 1);
        if name.is_empty() {
            problem = problem.or(Some(QuickProblem::NoPerson));
        } else {
            person = Some(name);
        }
    } else if w.starts(TRANSFER) || tops_up_account {
        kind = TxKind::Transfer;
        w.remove(0, top_up.max(1));
        to_account = w.take_account(TO, accounts);
        account = w.take_account(FROM, accounts);
        // "topup gopay bca": the first name is where it goes. "transfer cash to gopay": the first is the source.
        if tops_up_account && to_account.is_none() {
            to_account = w.take_bare_account(accounts);
        }
        if account.is_none() {
            account = w.take_bare_account(accounts);
        }
        if to_account.is_none() {
            problem = problem.or(Some(QuickProblem::NoAccount));
        } else if account == to_account {
            problem = problem.or(Some(QuickProblem::SameAccount));
        }
    } else if found.is_some_and(|f| f.plus) || w.lower.iter().any(|t| is_income_word(t)) {
        kind = TxKind::Income;
        account = w
            .take_account(PAID_INTO, accounts)
            .or_else(|| w.take_last_account(accounts));
    } else {
        if w.lower
            .iter()
            .any(|t| LENT.contains(&t.as_str()) || BORROWED.contains(&t.as_str()))
        {
            problem = problem.or(Some(QuickProblem::UnclearLoan));
        }
        account = w
            .take_account(PAID_WITH, accounts)
            .or_else(|| w.take_last_account(accounts));
    }
    let category_words = match kind {
        TxKind::Expense => CATEGORY_WORDS,
        TxKind::Income => INCOME_CATEGORY_WORDS,
        _ => &[],
    };
    let category_hint = category_words
        .iter()
        .find(|(_, words)| w.lower.iter().any(|t| words.contains(&t.as_str())))
        .map(|(name, _)| *name);
    QuickEntry {
        note: w.join(),
        text,
        amount: found.map(|f| f.amount),
        kind,
        person,
        account,
        to_account,
        category_hint,
        problem,
    }
}

#[cfg(test)]
#[allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::indexing_slicing,
    clippy::arithmetic_side_effects
)]
mod tests {
    use super::*;

    fn read(s: &str) -> Vec<QuickEntry> {
        let accounts = ["Cash", "GoPay", "E-Wallet", "Bank BCA"].map(str::to_owned);
        parse_entries(s, &accounts, Currency::IDR)
    }
    fn one(s: &str) -> QuickEntry {
        let mut v = read(s);
        assert_eq!(v.len(), 1, "{s:?}");
        v.remove(0)
    }
    fn minor(e: &QuickEntry) -> i64 {
        e.amount.unwrap().minor()
    }

    /// Every example in PRD §9.2, exactly as written there.
    #[test]
    fn income_gets_its_own_categories() {
        for (text, hint) in [
            ("Sangu 500k", Some("Allowance")),
            ("allowance 500k", Some("Allowance")),
            ("gaji 2jt", Some("Salary")),
            ("+100k freelance", Some("Freelance")),
            ("bonus 50k", None),
        ] {
            let e = one(text);
            assert_eq!((e.kind, e.category_hint), (TxKind::Income, hint), "{text}");
        }
    }

    #[test]
    fn prd_examples() {
        let e = one("Coffee 25000");
        assert_eq!(
            (minor(&e), e.kind, e.note.as_str(), e.problem),
            (25_000, TxKind::Expense, "Coffee", None)
        );
        let v = read("Lunch 30000, Bus 15000");
        assert_eq!(
            v.iter()
                .map(|e| (e.note.as_str(), minor(e), e.category_hint, e.problem))
                .collect::<Vec<_>>(),
            vec![
                ("Lunch", 30_000, Some("Food"), None),
                ("Bus", 15_000, Some("Transport"), None)
            ]
        );
        let e = one("Salary +1500000");
        assert_eq!(
            (minor(&e), e.kind, e.note.as_str(), e.problem),
            (1_500_000, TxKind::Income, "Salary", None)
        );
        let e = one("Transfer cash to ewallet 100000");
        assert_eq!(
            (minor(&e), e.kind, e.account, e.to_account, e.problem),
            (100_000, TxKind::Transfer, Some(0), Some(2), None)
        );
        let e = one("Lent Alex 50000");
        assert_eq!(
            (e.kind, e.person.as_deref(), e.problem),
            (TxKind::MoneyLent, Some("Alex"), None)
        );
        let e = one("Borrowed from Sam 100000");
        assert_eq!(
            (e.kind, e.person.as_deref(), e.problem),
            (TxKind::MoneyBorrowed, Some("Sam"), None)
        );
    }

    #[test]
    fn commas_split_entries_but_not_decimals() {
        let v = read("gaji 1,5 juta, kopi 25.000,parkir 2rb; \n roti 5k,");
        assert_eq!(
            v.iter().map(minor).collect::<Vec<_>>(),
            vec![1_500_000, 25_000, 2_000, 5_000]
        );
        assert!(read(" , ;\n").is_empty());
    }

    #[test]
    fn accounts_are_read_and_leave_the_note() {
        for (text, account, note) in [
            ("kopi 25k gopay", Some(1), "kopi"),
            ("kopi susu pakai bank bca 25k", Some(3), "kopi susu"),
            ("lunch 35k with e-wallet", Some(2), "lunch"),
            ("gopay 25k", None, "gopay"), // nothing else says what it was: keep the word
            ("cash register 25k", None, "cash register"),
            ("voucher gopay promo 25k", None, "voucher gopay promo"), // in the middle it's part of the note
        ] {
            let e = one(text);
            assert_eq!((e.account, e.note.as_str()), (account, note), "{text}");
        }
        let e = one("+200k from mom to gopay");
        assert_eq!(
            (e.kind, e.account, e.note.as_str()),
            (TxKind::Income, Some(1), "from mom")
        );
    }

    #[test]
    fn loans_name_a_person_and_a_reason() {
        let e = one("pinjamkan ke Budi Santoso 50k buat makan dari gopay");
        assert_eq!(
            (e.kind, e.person.as_deref(), e.note.as_str(), e.account),
            (TxKind::MoneyLent, Some("Budi Santoso"), "makan", Some(1))
        );
        let e = one("I lent Father 100k");
        assert_eq!(
            (e.kind, e.person.as_deref()),
            (TxKind::MoneyLent, Some("Father"))
        );
        let e = one("pinjam dari Sari 20rb ke cash");
        assert_eq!(
            (e.kind, e.person.as_deref(), e.account, e.problem),
            (TxKind::MoneyBorrowed, Some("Sari"), Some(0), None)
        );
    }

    #[test]
    fn topping_up_an_account_is_a_transfer_and_anything_else_is_spending() {
        let e = one("topup gopay 100k");
        assert_eq!(
            (e.kind, e.account, e.to_account, e.problem),
            (TxKind::Transfer, None, Some(1), None)
        );
        let e = one("top up gopay 100k from bank bca");
        assert_eq!(
            (e.kind, e.account, e.to_account),
            (TxKind::Transfer, Some(3), Some(1))
        );
        for (text, category) in [
            ("isi bensin 30k", Some("Transport")),
            ("topup pulsa 20k", Some("Bills")),
        ] {
            let e = one(text);
            assert_eq!(
                (e.kind, e.category_hint, e.problem),
                (TxKind::Expense, category, None),
                "{text}"
            );
        }
    }

    #[test]
    fn unclear_text_is_reported_not_guessed() {
        for (text, problem) in [
            ("kopi", QuickProblem::NoAmount),
            ("kopi 0", QuickProblem::NoAmount),
            ("kopi 25", QuickProblem::SmallAmount),
            ("kopi 25k 30k", QuickProblem::TwoAmounts),
            ("kopi 25000 30000", QuickProblem::TwoAmounts),
            ("lent 50k", QuickProblem::NoPerson),
            ("Budi pinjam 50k", QuickProblem::UnclearLoan),
            ("transfer Budi 50k", QuickProblem::NoAccount),
            ("transfer gopay to gopay 50k", QuickProblem::SameAccount),
            ("bayar utang Budi 50k", QuickProblem::Repayment),
            ("paid back Budi 50k", QuickProblem::Repayment),
        ] {
            assert_eq!(one(text).problem, Some(problem), "{text}");
        }
        // Not unclear: counts, and small amounts written like money.
        for text in [
            "beli 2 galon 20k",
            "3x indomie 9rb",
            "permen Rp500",
            "permen 0,5k",
        ] {
            assert_eq!(one(text).problem, None, "{text}");
        }
    }
}
