use anyhow::{bail, Context, Result};
use chrono::{DateTime, Datelike, TimeZone, Timelike};

/// A local-time five-field cron expression: minute, hour, day, month, weekday.
#[derive(Debug)]
pub struct Cron {
    minute: u64,
    hour: u64,
    day: u64,
    month: u64,
    weekday: u64,
    every_day: bool,
    every_weekday: bool,
}

impl Cron {
    pub fn parse(raw: &str) -> Result<Self> {
        if raw.len() > 128 {
            bail!("La expresión cron debe tener hasta 128 caracteres.");
        }
        let parts: Vec<_> = raw.split_ascii_whitespace().collect();
        if parts.len() != 5 {
            bail!("Cron necesita cinco campos: minuto hora día mes día-de-semana.");
        }
        let weekday =
            field(parts[4], 0, 7).context("Día de la semana inválido (0–7; 0/7 = domingo)")?;
        Ok(Self {
            minute: field(parts[0], 0, 59).context("Minuto inválido (0–59)")?,
            hour: field(parts[1], 0, 23).context("Hora inválida (0–23)")?,
            day: field(parts[2], 1, 31).context("Día inválido (1–31)")?,
            month: field(parts[3], 1, 12).context("Mes inválido (1–12)")?,
            weekday: (weekday & 0x7f) | ((weekday >> 7) & 1),
            every_day: parts[2] == "*",
            every_weekday: parts[4] == "*",
        })
    }

    pub fn matches<T: TimeZone>(&self, when: &DateTime<T>) -> bool {
        let d = contains(self.day, when.day());
        let w = contains(self.weekday, when.weekday().num_days_from_sunday());
        let dates_match = match (self.every_day, self.every_weekday) {
            (true, true) => true,
            (true, false) => w,
            (false, true) => d,
            (false, false) => d || w,
        };
        dates_match
            && contains(self.minute, when.minute())
            && contains(self.hour, when.hour())
            && contains(self.month, when.month())
    }
}

fn contains(bits: u64, value: u32) -> bool {
    (bits & (1u64 << value)) != 0
}

fn numeric(raw: &str, min: u32, max: u32) -> Result<u32> {
    if raw.is_empty() || !raw.bytes().all(|b| b.is_ascii_digit()) {
        bail!("Solo se aceptan números, *, listas, rangos e intervalos.");
    }
    let n: u32 = raw.parse()?;
    if n < min || n > max {
        bail!("Valor fuera del rango permitido.");
    }
    Ok(n)
}

fn field(raw: &str, min: u32, max: u32) -> Result<u64> {
    let mut mask = 0u64;
    for segment in raw.split(',') {
        let (range, jump) = segment
            .split_once('/')
            .map_or((segment, None), |(r, s)| (r, Some(s)));
        let step = jump
            .map(|s| numeric(s, 1, max - min + 1))
            .transpose()?
            .unwrap_or(1);
        let (lo, hi) = if range == "*" {
            (min, max)
        } else if let Some((a, b)) = range.split_once('-') {
            (numeric(a, min, max)?, numeric(b, min, max)?)
        } else if jump.is_none() {
            let n = numeric(range, min, max)?;
            (n, n)
        } else {
            bail!("Usa */n o inicio-fin/n para intervalos.");
        };
        if lo > hi {
            bail!("El inicio del rango no puede superar su fin.");
        }
        for n in (lo..=hi).step_by(step as usize) {
            mask |= 1u64 << n;
        }
    }
    Ok(mask)
}

/// Tracks only the open window's minutes. No catch-up (even after sleep or window reopening).
#[derive(Default, Debug)]
pub struct MinuteTicker(Option<(i64, std::time::Instant)>);
impl MinuteTicker {
    pub fn tick<T: TimeZone>(&mut self, now: &DateTime<T>, monotonic: std::time::Instant) -> bool {
        let minute = now.timestamp().div_euclid(60);
        let previous = self.0;
        if previous.is_none() || previous.is_some_and(|(last, _)| minute >= last) {
            self.0 = Some((minute, monotonic));
        }
        previous.is_some_and(|(last, sampled)| {
            minute == last + 1
                && now.second() <= 3
                && monotonic.saturating_duration_since(sampled) <= std::time::Duration::from_secs(4)
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use chrono::Utc;

    #[test]
    fn five_fields_lists_ranges_steps_and_sunday_alias() {
        let cron = Cron::parse("*/15 8-10 1,17 * 7").unwrap();
        let sun = Utc.with_ymd_and_hms(2026, 12, 6, 9, 30, 0).unwrap();
        assert!(cron.matches(&sun));
        assert!(cron.matches(&Utc.with_ymd_and_hms(2026, 12, 17, 8, 0, 0).unwrap()));
        assert!(!cron.matches(&Utc.with_ymd_and_hms(2026, 12, 7, 9, 30, 0).unwrap()));
        for invalid in [
            "@daily",
            "* * * * * *",
            "60 * * * *",
            "*/0 * * * *",
            "* * 0 * *",
            "* * * 13 *",
            "* * * * 8",
            "* 10-8 * * *",
        ] {
            assert!(Cron::parse(invalid).is_err(), "{invalid}");
        }
    }

    #[test]
    fn no_tick_on_open_duplicate_after_sleep_or_clock_rollback() {
        use std::time::{Duration, Instant};
        let mut ticker = MinuteTicker::default();
        let before = Utc.with_ymd_and_hms(2026, 12, 8, 9, 59, 59).unwrap();
        let start = Instant::now();
        assert!(!ticker.tick(&before, start));
        assert!(ticker.tick(
            &(before + chrono::Duration::seconds(1)),
            start + Duration::from_secs(1)
        ));
        assert!(!ticker.tick(
            &(before + chrono::Duration::seconds(2)),
            start + Duration::from_secs(2)
        ));
        assert!(!ticker.tick(&before, start + Duration::from_secs(3)));
        assert!(!ticker.tick(
            &(before + chrono::Duration::seconds(61)),
            start + Duration::from_secs(61)
        ));
        assert!(!ticker.tick(
            &(before + chrono::Duration::seconds(601)),
            start + Duration::from_secs(601)
        ));
    }
}
