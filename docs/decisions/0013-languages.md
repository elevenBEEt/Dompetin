# ADR 0013 – English and Indonesian in the app

Status: accepted (the user asked for Indonesian, switchable in Settings)

## Decision
- Every text is written where it is used as `tr("English", "Indonesia")`. The current language is Compose state
  (`AppLanguage`), so a change shows at once. The controller then prepares its sentences and dates again.
- Default: Indonesian if the phone is set to Indonesian, else English. Settings can fix either one.
- Built-in categories are stored under their English names and translated only when shown. Rules, name suggestions, backups
  and balances don't depend on the language. Names the user typed are never translated.
- Short amounts say "rb"/"jt" in Indonesian, because "m" would be read as miliar.

## Why not strings.xml
A switch inside the app would recreate the screen and lose unsaved input, the controller has no Android context, and a text
could exist in only one language without anyone noticing. Here the compiler requires both. Cost: a third language would mean
touching every text, and system screens and the app name don't follow this setting.

## Known limits
CSV export keeps English column and category names, so files stay comparable. Demo-only screens are English.
