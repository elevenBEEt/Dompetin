//! Calendar maths on plain day numbers (days since 1970-01-01). No clock, no time zone: the caller turns
//! "today in the user's zone" into a day number and passes it in (PRD §27 period boundaries).

// Arithmetic here works on day numbers limited to ±MAX_ABS_DAY (about ±10 million years) and on months/days
// (1..=31), so no intermediate value can overflow i64; inputs outside the domain are rejected as InvalidDate.
#![allow(clippy::arithmetic_side_effects)]

use crate::FinanceError;

/// Largest supported |day number| (≈ 10 million years either side of 1970).
pub const MAX_ABS_DAY: i64 = 3_652_425_000;
const MAX_ABS_YEAR: i64 = 10_000_000;

fn check_day(d: i64) -> Result<i64, FinanceError> {
    if d.unsigned_abs() <= MAX_ABS_DAY.unsigned_abs() {
        Ok(d)
    } else {
        Err(FinanceError::InvalidDate)
    }
}

/// Days since 1970-01-01 for a proleptic Gregorian date (Howard Hinnant's algorithm).
pub fn days_from_civil(y: i64, m: u32, d: u32) -> Result<i64, FinanceError> {
    if y.unsigned_abs() > MAX_ABS_YEAR.unsigned_abs()
        || !(1..=12).contains(&m)
        || d == 0
        || d > days_in_month(y, m)?
    {
        return Err(FinanceError::InvalidDate);
    }
    let y = if m <= 2 { y - 1 } else { y };
    let era = y.div_euclid(400);
    let yoe = y.rem_euclid(400);
    let mp = i64::from((m + 9) % 12);
    let doy = (153 * mp + 2) / 5 + i64::from(d) - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    Ok(era * 146_097 + doe - 719_468)
}

/// Inverse of [`days_from_civil`]: `(year, month 1..=12, day 1..=31)`.
pub fn civil_from_days(z: i64) -> Result<(i64, u32, u32), FinanceError> {
    let z = check_day(z)? + 719_468;
    let era = z.div_euclid(146_097);
    let doe = z.rem_euclid(146_097);
    let yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365;
    let y = yoe + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = (doy - (153 * mp + 2) / 5 + 1) as u32;
    let m = if mp < 10 { mp + 3 } else { mp - 9 } as u32;
    Ok((if m <= 2 { y + 1 } else { y }, m, d))
}

pub fn is_leap(y: i64) -> bool {
    (y.rem_euclid(4) == 0 && y.rem_euclid(100) != 0) || y.rem_euclid(400) == 0
}

pub fn days_in_month(y: i64, m: u32) -> Result<u32, FinanceError> {
    Ok(match m {
        1 | 3 | 5 | 7 | 8 | 10 | 12 => 31,
        4 | 6 | 9 | 11 => 30,
        2 => {
            if is_leap(y) {
                29
            } else {
                28
            }
        }
        _ => return Err(FinanceError::InvalidDate),
    })
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PeriodKind {
    Today,
    /// Monday to Sunday.
    Week,
    Month,
}

/// An inclusive range of day numbers.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Period {
    pub start: i64,
    pub end: i64,
}

impl Period {
    pub fn contains(&self, day: i64) -> bool {
        day >= self.start && day <= self.end
    }
}

/// The period of `kind` that contains `today`.
pub fn period_containing(kind: PeriodKind, today: i64) -> Result<Period, FinanceError> {
    let today = check_day(today)?;
    Ok(match kind {
        PeriodKind::Today => Period {
            start: today,
            end: today,
        },
        PeriodKind::Week => {
            // 1970-01-01 was a Thursday; (day + 3) mod 7 == 0 for Monday.
            let since_monday = (today + 3).rem_euclid(7);
            Period {
                start: today - since_monday,
                end: today - since_monday + 6,
            }
        }
        PeriodKind::Month => {
            let (y, m, d) = civil_from_days(today)?;
            let first = today - i64::from(d) + 1;
            let len = i64::from(days_in_month(y, m)?);
            Period {
                start: first,
                end: first + len - 1,
            }
        }
    })
}

/// Days left in the period including today, never below 1 (the final day divides by 1, not 0).
pub fn remaining_days(today: i64, period: Period) -> i64 {
    // Day counts, not money: saturate so absurd inputs still yield a positive divisor.
    period.end.saturating_sub(today).saturating_add(1).max(1)
}

/// The `day`-th of the month containing `anchor`, clamped to that month's length (31 → Feb 28/29).
fn clamped_day_in_month_of(anchor: i64, day: u32) -> Result<i64, FinanceError> {
    let (y, m, d) = civil_from_days(anchor)?;
    let len = days_in_month(y, m)?;
    Ok(anchor - i64::from(d) + i64::from(day.min(len)))
}

/// First day of the month after the one containing `day`.
fn first_of_next_month(day: i64) -> Result<i64, FinanceError> {
    let (y, m, d) = civil_from_days(day)?;
    Ok(day - i64::from(d) + 1 + i64::from(days_in_month(y, m)?))
}

/// Next due date of a monthly bill: `day_of_month` (clamped to short months) in the month after `prev_due`.
/// Keeping the original day avoids drift (31 Jan → 28 Feb → 31 Mar, not 28 Mar).
pub fn next_monthly_due(prev_due: i64, day_of_month: u32) -> Result<i64, FinanceError> {
    if !(1..=31).contains(&day_of_month) {
        return Err(FinanceError::InvalidDate);
    }
    clamped_day_in_month_of(first_of_next_month(check_day(prev_due)?)?, day_of_month)
}

/// A credit-card cycle (PRD §13): statement closes on `statement_day` (clamped to short months);
/// payment is due on `due_day` of the first month on/after the close in which that day follows it.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct CardCycle {
    /// First day of the open cycle (the day after the previous close).
    pub start: i64,
    /// Close date of the open cycle (on or after today).
    pub close: i64,
    /// Payment due date for the statement that closes at `close`.
    pub due: i64,
}

pub fn card_cycle(today: i64, statement_day: u32, due_day: u32) -> Result<CardCycle, FinanceError> {
    if !(1..=31).contains(&statement_day) || !(1..=31).contains(&due_day) {
        return Err(FinanceError::InvalidDate);
    }
    let today = check_day(today)?;
    let this_close = clamped_day_in_month_of(today, statement_day)?;
    let close = if this_close >= today {
        this_close
    } else {
        clamped_day_in_month_of(first_of_next_month(today)?, statement_day)?
    };
    // Previous close: the close in the month before `close`'s month.
    let prev_anchor = close - i64::from(civil_from_days(close)?.2); // last day of previous month
    let prev_close = clamped_day_in_month_of(prev_anchor, statement_day)?;
    let due_same_month = clamped_day_in_month_of(close, due_day)?;
    let due = if due_same_month > close {
        due_same_month
    } else {
        clamped_day_in_month_of(first_of_next_month(close)?, due_day)?
    };
    Ok(CardCycle {
        start: prev_close + 1,
        close,
        due,
    })
}

#[cfg(test)]
#[allow(
    clippy::unwrap_used,
    clippy::expect_used,
    clippy::arithmetic_side_effects
)]
mod tests {
    use super::*;

    fn d(y: i64, m: u32, day: u32) -> i64 {
        days_from_civil(y, m, day).unwrap()
    }

    #[test]
    fn epoch_and_round_trip() {
        assert_eq!(d(1970, 1, 1), 0);
        assert_eq!(d(2000, 3, 1), 11_017);
        for z in -800_000..800_000i64 {
            if z % 997 == 0 {
                let (y, m, dd) = civil_from_days(z).unwrap();
                assert_eq!(days_from_civil(y, m, dd).unwrap(), z);
            }
        }
    }

    #[test]
    fn leap_years() {
        assert!(is_leap(2024) && is_leap(2000) && !is_leap(1900) && !is_leap(2026));
        assert_eq!(days_in_month(2024, 2).unwrap(), 29);
        assert_eq!(days_in_month(2026, 2).unwrap(), 28);
        assert!(days_from_civil(2026, 2, 29).is_err());
        assert!(days_from_civil(2026, 13, 1).is_err());
    }

    #[test]
    fn weeks_start_on_monday() {
        // 2026-12-21 is a Monday.
        let mon = d(2026, 12, 21);
        let p = period_containing(PeriodKind::Week, mon).unwrap();
        assert_eq!((p.start, p.end), (mon, mon + 6));
        let sun = period_containing(PeriodKind::Week, mon + 6).unwrap();
        assert_eq!(sun.start, mon);
        let next = period_containing(PeriodKind::Week, mon + 7).unwrap();
        assert_eq!(next.start, mon + 7);
    }

    #[test]
    fn months_include_leap_february_and_year_end() {
        let p = period_containing(PeriodKind::Month, d(2024, 2, 10)).unwrap();
        assert_eq!((p.start, p.end), (d(2024, 2, 1), d(2024, 2, 29)));
        let p = period_containing(PeriodKind::Month, d(2026, 12, 31)).unwrap();
        assert_eq!((p.start, p.end), (d(2026, 12, 1), d(2026, 12, 31)));
        assert!(p.contains(d(2026, 12, 1)) && !p.contains(d(2027, 1, 1)));
    }

    #[test]
    fn final_day_divides_by_one() {
        let p = period_containing(PeriodKind::Month, d(2026, 12, 31)).unwrap();
        assert_eq!(remaining_days(d(2026, 12, 31), p), 1);
        assert_eq!(remaining_days(d(2026, 12, 21), p), 11);
        assert_eq!(remaining_days(d(2027, 1, 5), p), 1); // past the end never yields 0 or negative
    }

    #[test]
    fn monthly_bills_do_not_drift() {
        let feb = next_monthly_due(d(2026, 1, 31), 31).unwrap();
        assert_eq!(feb, d(2026, 2, 28));
        assert_eq!(next_monthly_due(feb, 31).unwrap(), d(2026, 3, 31));
        assert_eq!(
            next_monthly_due(d(2026, 12, 15), 15).unwrap(),
            d(2027, 1, 15)
        );
        assert!(next_monthly_due(0, 0).is_err());
    }

    #[test]
    fn card_cycle_normal_and_year_end() {
        // closes on the 25th, due on the 10th (next month)
        let c = card_cycle(d(2026, 12, 21), 25, 10).unwrap();
        assert_eq!(c.start, d(2026, 11, 26));
        assert_eq!(c.close, d(2026, 12, 25));
        assert_eq!(c.due, d(2027, 1, 10));
        // after the close, the next cycle opens
        let c = card_cycle(d(2026, 12, 26), 25, 10).unwrap();
        assert_eq!(c.start, d(2026, 12, 26));
        assert_eq!(c.close, d(2027, 1, 25));
        // close day itself belongs to the closing cycle
        assert_eq!(
            card_cycle(d(2026, 12, 25), 25, 10).unwrap().close,
            d(2026, 12, 25)
        );
    }

    #[test]
    fn card_cycle_due_after_close_in_same_month_and_short_months() {
        let c = card_cycle(d(2026, 12, 3), 5, 20).unwrap();
        assert_eq!(c.due, d(2026, 12, 20));
        // close on the 31st clamps in February; leap year differs
        assert_eq!(
            card_cycle(d(2026, 2, 10), 31, 15).unwrap().close,
            d(2026, 2, 28)
        );
        assert_eq!(
            card_cycle(d(2024, 2, 10), 31, 15).unwrap().close,
            d(2024, 2, 29)
        );
        assert!(card_cycle(0, 0, 10).is_err() && card_cycle(0, 10, 32).is_err());
        assert!(card_cycle(i64::MAX, 10, 10).is_err());
        assert!(period_containing(PeriodKind::Month, i64::MIN).is_err());
        assert!(civil_from_days(i64::MAX).is_err());
        assert!(days_from_civil(i64::MAX, 1, 1).is_err());
        assert_eq!(
            remaining_days(
                i64::MIN,
                Period {
                    start: 0,
                    end: i64::MAX
                }
            ),
            i64::MAX
        );
    }
}
