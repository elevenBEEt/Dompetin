# Dompetin – UI Spec (extracted from `docs/design-reference/mockup.html`)

Values below are **measured from the mockup's CSS/JS** (line refs are to mockup.html). Screenshots (390×844 @2x,
Chromium, reduced-motion on): `docs/design-reference/screenshots/{home,inbox,iou,stats,review-sheet}-{light,dark}.png`.
Mockup shell: max-width 440px, scroll padding 16px, bottom padding 116px.

## Conflicts between PRD and mockup – NEED YOUR DECISION (nothing implemented until answered)
| # | Topic | PRD | Mockup | Recommendation |
|---|---|---|---|---|
| C1 | **DECIDED (accept recommendation)** Visual language | §15 "Paper & Ink": canvas #F6F5F1, Plus Jakarta Sans, cards 20px, safe #1B6B50 | Apple-style: canvas #F5F5F7, SF/Inter, cards 22px, safe #1E8E4E, system-gray inks, `0.5px` hairline + soft shadows (l.11-78) | Your brief + PRD §35.1 make the **mockup** authoritative. Treat PRD §15 tokens as superseded by mockup; I won't touch PRD – you confirm. |
| C2 | **DECIDED (accept recommendation)**: Safe to Spend = hero, Total Balance = smaller line, mockup card style. Home hero | Safe-to-Spend is the strongest element (§7.1) | Hero = "Total Balance"; Safe-to-Spend is a small secondary row (l.1481-1508) | Keep mockup layout but make Safe-to-Spend visually primary *or* keep as is? Needs your call – either changes one source. |
| C3 | **DECIDED (accept recommendation)** Budget limit | Anti-budget: formula Available−Obligations−Reserve (§5) | "Monthly Safe-to-Spend Limit" stepper + progress vs limit; "Starting balance" input (l.1659-1675) | Replace with accounts + obligations + savings reserve UI (PRD); progress denominator defined by PRD formula. Needs approval. |
| C4 | Naming | Tab "IOU" | "Owed" | **DECIDED: "Owed"** (ADR 0002) |
| C5 | Receipt concept | Merchant receipts, OCR, splits, §10 rule conditions | Transfer-screenshot flow, "Always Ask" recipient memory, first-time classification card, tag chips (l.1735-1767) | Keep mockup UX as the front-end of the PRD rules engine (a "recipient rule" = merchant condition + action). |
| C6 | Voice input | Not in PRD | Mic button | **DECIDED: dropped for v1** (ADR 0002) |
| C7 | Touch targets | ≥44px (§2.2); Android guideline 48dp | icon-btn 38, quick-add-btn 34, mic 32, ql-chip 30, seg-btn ~34 | Keep visual size, enlarge hit area to 48dp (no visual change). |
| C8 | Missing screens | Accounts, obligations, reserves, credit cards, period selector, settings, backup/restore, scanner/camera, tx edit/detail, IOU add/repay/"I owe", onboarding, error/permission/empty/loading | Only Home, Inbox, Owed, Stats, review sheet, toast | I'll propose designs in mockup's style during M2 for your approval. |
| C9 | Demo-only controls | No fake data in production (§30) | "Simulate…", "Reset Demo", theme toggle in header | Not shipped; theme moves to Settings (PRD §6). Header keeps lock pill + scan; Settings action added. |
| C10 | Font | Plus Jakarta Sans | stack `-apple-system,…,Inter,system-ui` → renders as Inter here | If C1→mockup: bundle **Inter** (OFL) as closest match to what was actually rendered. |
| C11 | Glass | blur 20px/78%/sat 180% + opaque fallback | blur 22px/78%/sat 180% | Native: `RenderEffect` blur on API 31+, translucent fallback below. Documented platform deviation. |
| C12 | Currency format | `Rp850.000` | `Rp 5.227.000` (space) | Follow mockup. |

## Design tokens (mockup)
| Token | Light | Dark |
|---|---|---|
| canvas | #F5F5F7 | #000000 |
| surface | #FFFFFF | #1C1C1E |
| secondary (fills/track) | #EFEFF4 | #2C2C2E |
| elevated | #FFFFFF | #242426 |
| glass bg / border | rgba(255,255,255,.78) / rgba(255,255,255,.65) | rgba(28,28,30,.78) / rgba(255,255,255,.12) |
| scrim | rgba(0,0,0,.34) | rgba(0,0,0,.58) |
| label primary / secondary / tertiary | #1D1D1F / #6E6E73 / #8E8E93 | #F5F5F7 / #98989D / #6E6E73 |
| hairline | rgba(0,0,0,.06) | rgba(255,255,255,.08) |
| safe (+tint) | #1E8E4E (.12) | #34C759 (.16) |
| iou | #5856D6 (.12) | #7D7AFF (.18) |
| review | #D97706 (.12) | #FF9F0A (.16) |
| transfer | #8E8E93 (.14) | #98989D (.16) |
| error | #D93025 (.11) | #FF453A (.16) |
| shadow-card | 0 2 12 rgba(0,0,0,.045) + 0 0 0 .5 rgba(0,0,0,.03) | 0 2 12 .35 + .5 ring white .06 |
| shadow-float / sheet | 0 10 32 .11 + 0 2 6 .05 / 0 -8 40 .14 | 0 12 36 .55 / 0 -10 44 .65 |

Contrast must be verified against the 4.5:1 rule (PRD) – e.g. tertiary #8E8E93 on white is ~3.3:1 and `color-transfer` text on tint likely fails: **flag, don't silently change** (needs approval).

Radii: card 22, tile 14, pill 999, sheet 28 (top), bottom nav 28 (thumb 22), toast 16, receipt thumb 10 (48×60), inner stat tile 12.
Type (font-ui; tabular-nums + −0.02em on `.num`): hero 36/600/−0.03em/lh1.08; screen h1 28/600/−0.02em; sheet merchant 18/600; section title 13/600 secondary; hero label 13/500; row amount 15/600; body/btn 14 (btn 600); chip 13/500; caption 12; badge 11/600; nav label 11/500 (active 600); nav badge 10/700.
Spacing: card padding 18 (inbox card 16), card gap 14, list row min-height 62 / padding 13×16 / gap 12 / hairline inset left 64 right 16; seg control padding 3; pill-row gap 8; sheet grabber area top.
Components: `.card`, `.list-group`, `.tx-row` (avatar initials circle + title + badge + date + amount), `.badge` (safe/iou/review/transfer, 6px dot), segmented control with sliding thumb, chips (40 high), buttons primary/secondary/iou/subtle (min 44, pill), switch, progress track 6px, KPI tile grid, donut (r=48) + category bars, history accordion, floating glass bottom nav (4 tabs, sliding thumb, review badge), scrim + bottom sheet (92% max, drag-to-dismiss, grabber), toast+Undo (bottom 92, 16px radius, inverted colors), empty state, receipt thumb with scanning line.
Motion: ease-spring cubic-bezier(.22,1,.36,1); ease-snappy (.32,.72,0,1); press scale .97 (.14s); seg/nav thumb .28s; sheet .34s; view fade .2s + 6px lift; tab slide .24s; progress .42s; number tween; theme toggle circular reveal; reduced-motion → ~0 duration. (Mockup values differ slightly from PRD §16 table, e.g. sheet .34s vs 280–320ms – mockup wins per C1 unless told otherwise.)

## Screen inventory (mockup)
Home (hero, quick-add + preview pills + chips, segmented filter All/Review/Owed/Transfer, grouped activity) · Inbox (cards: Review / Accept <category>, Upload) · Review bottom sheet (tags, own-transfer switch, first-time card, always-ask switch, split drawer with remaining/over status, Later / Accept & Save) · Owed (hero total, by-person cards with partial repayment + history) · Stats (KPI tiles, surplus card, donut + bars, history drawer with search, excluded-from-spending tiles, balance/limit editors, recipient memory rules, Export CSV) · toast+undo · light/dark.

## Verification status
| Screen | Reference captured | Implemented | Rendered + compared | Status |
|---|---|---|---|---|
| all | yes (light+dark; split drawer, owed expanded, stats drawer **not yet captured**) | no | no | pending – M2 |


## Contrast fixes (APPROVED by user, v0.1.2)
Measured WCAG ratios before → after (text on white/canvas/secondary fill; dark on surface/secondary):
- Light `labelSecondary` #6E6E73 → #5E5E63 (4.42 → ≥5.2 on secondary fill). Light `labelTertiary` #8E8E93 → #6A6A6F (3.26 → 5.4 on white, 4.7 on secondary fill).
- Dark `labelSecondary` #98989D → #A8A8AD. Dark `labelTertiary` #6E6E73 → #9A9AA0 (3.36 → 6.1 on surface).
- New `transferText` token (#5E5E63 light / #A8A8AD dark) used for Transfer badge + avatar text; the grey fill colour #8E8E93 stays for fills/dots.
- **Fixed in v0.1.3 (APPROVED):** text-only tokens `safeText` #17703C, `reviewText` #9A4A06, `errorText` #B3261E (light), `owedText` #A3A1FF (dark); each is ≥4.5:1 on canvas, surface, secondary and its own tint (computed, not device-checked). Fill colours (dots, bars, icons, buttons) stay as in the mockup. Known remaining: white label on the Primary green button (≈4.4:1).

## History drawer (0.5.0, mockup Stats card)
Follows the mockup: accordion button, search, In/Out/Net line, 14px rows, "Show more (N left)", item count in the header.
Deviations, checked on JVM renders (light + dark, not on a device):
- PRD §7.5 filters (absent in the mockup) sit behind a "Filters" chip in the existing chip style; also "Bookmarked", "Clear".
- Rows are grouped under day headings (PRD), so the row shows the account where the mockup shows the date.
- History covers all time by default (0.5.1; a user's older receipt looked lost); the Stats period is a filter. The card's
  item count stays the period's.
- Search field 48 high instead of 38 (hit target). The totals line wraps instead of cutting an amount.
- "Show more" adds 20 instead of 5; no inner 320px scroll area (the page itself scrolls).
- Entry sheet: Date field and Bookmarks chips. Entry details: Duplicate / Bookmark row. Settings: Bookmarks section.

## Polish (0.6.0, asked for by the user: "UI UX change … communicate clearly … make it make sense")
Tokens, card style, typeface and navigation stay the mockup's. Deliberate deviations from the mockup:
| Where | Mockup | Now | Why |
|---|---|---|---|
| Home order | One card with everything, then quick add | Hero (Safe to Spend 42sp, bar, balance) → add buttons → receipts waiting → "This month" → activity | One question per block |
| Home month pill | "↑ Rp 1.262.000", unlabelled | "Rp … left over / overspent" next to "This month" | An amount without a name says nothing |
| Home filter | All / Review / Owed / Transfer | All / Spending / Income / Owed (same as Stats) | Receipts wait in the Inbox, so Review was always empty |
| Amounts in lists | Spending red, no sign | Spending in text colour, − and + signs | Direction without colour; red is for what needs attention |
| Home activity | Everything | Latest 15, "See all" opens Stats | Less to draw and to read |
| Quick add | Pill, preview chips, suggestions | Replaced in 0.7.0 by four tiles (Spent, Got, Lend, Transfer; 38dp icon circle, label) and one add sheet per kind (user's decision) | The kind is chosen first and never guessed |
| Stats surplus | "Up" pill and arrow | "Left over …" + "84% kept"; neutral at zero | "Up" suggests a comparison that isn't made |
| Owed card | Amount twice, "Non-Income" | Amount once, plain sentence | |
| Forgive (0.9.4, placed again in 0.9.6) | Not there | A full-width button of its own under the two payment buttons (Forgive; I owe: They forgave it). Sheet with All of it / Part of it and one sentence on what changes. The bar counts paid and forgiven together | User request and choice, ADR 0016 |
| First run | Zeros everywhere | Only the first step | |

Motion: sheet in 340 / out 250, thumb 280, expanding 260/220, screen fade-in 180 (the old screen goes at once), toast 280/200.
Animated values are read in the layout or draw phase only (`MotionTest`). All follow "remove animations".

## Languages, fit and motion (0.8.0)
| Item | Now | Differs from the mockup because |
|---|---|---|
| Activity, history and person rows | Name and amount on the first line; label and time have the full width below (amount was centred on the row) | The label pushed the time off the row at 360dp |
| Buttons, tabs, add tiles | One line that shrinks slightly instead of wrapping | Indonesian words are longer; large text |
| Third add tile | "Loan" / "Utang" | User: "Lend" didn't make sense for borrowing |
| Words | Expense / Income / Loans / Receipts instead of Spent / Got / Owed / Inbox; "Lent" and "Borrowed" on rows; "Total" instead of "Volume"; sentence case | User: the English labels should make more sense. Replaces the earlier choice of "Owed" |
| Inbox tab in Indonesian | "Struk" | "Kotak masuk" is cut off with large text |
| Tabs / sheet / rows / totals / ring / chips / press | 28dp slide 300ms; spring from the finger's speed; open 300ms, close 240ms; roll 320ms; sweep 520ms; fade 200ms; sink max 5dp | User asked for better animation. All off with reduced motion |

Checked by `everyLabelFits…` (all screens, both languages, 360dp, 1.0× and 1.3× text) and by looking at renders. Not seen on a phone.

## The big number (0.8.1, approved by the user: "Safe to Spend" was confusing)
Label "You can spend" / "Bisa dipakai"; under the daily line, what was set aside and for what, or a link to add bills when none
exist. Below zero: "Short by" and the missing amount, no daily line. PRD, engine and code keep the name Safe to Spend.

## Home screen widget (0.9.0, not in the mockup; asked for by the user, ADR 0014)
Same card, colours and round icon plates as Home. Scan is the only solid button; today's bar is the only dark one.
- Amount 28sp bold, lines 13sp; both shrink to fit. Bars 8dp wide, up to 50dp high; an empty day is a dot, a small amount at least 12dp.
- Buttons: plate 36dp, word 11dp, six in a row (Scan, Expense, Income, Loan, Transfer, Bill). Amounts hidden: two rows of three, plate 40dp.
- Accounts: 30dp a line in a `secondary` box, corner 16. Card corner: the phone's own widget radius (28dp before Android 12).
- Height (dp): under 133 buttons only; from 150 also "Spent today" and the bars; from 172 + 30 a line the accounts, once all or three fit.
  Under 290 wide the bars go. On the narrowest size a button is about 39dp wide (under the 48dp rule); at the default size over 48dp.
- 0.9.1: no account yet = title (20sp, bold) and one line of help above the button row. Buttons only: two rows from 160dp high, 72dp a row, centred.
- 0.9.1: a button's form floats over the Home screen: the app's own sheet and scrim, nothing else drawn.

### Widget background and text colour (0.9.3, asked for by the user)
- Settings, "Home screen widget": preview, Background slider with its percentage, "See-through" and "Solid" under its ends, Text colour
  (Auto, Dark, Light), Show amounts.
- Preview: the real widget at 340×170dp, scaled to fit, on a made-up wallpaper (corner 18) that is dark on one side and bright on the other.
- Slider: track 6dp (`safe` up to the knob, then `switchOff`), white 26dp knob with a shadow like the switch, 48dp high. TalkBack steps of 5.
- Dark text = the light card, Light text = the dark card, both in the colours above. Under 85% the grey words use `label`.
- Past days' bars are the text colour at 29%, the same grey as before on a solid card. Words have a soft edge (radius 8px) in the card's colour.
- Button plates are the tints already mixed with the card, so they stay solid.

## Money-movement receipts (0.10.0, not in the mockup; approved by the user 2026-12-31)
Replaces the mockup's single "Own-account Transfer" switch. Review sheet, when the text shows money moving: segmented
**Money out / Money in**, then "What was this?" chips that wrap (none preselected), then only the fields that choice
needs. Shop receipts keep their layout, with a **Not spending?** chip above the fields. No one-tap save for these.
