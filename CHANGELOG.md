# Changelog
Demo/debug APKs are shared as `dompetin-<versionName>-debug.apk`. Bump `versionName` (patch) for small changes, minor for milestones; `versionCode` +1 every shared build.

## 0.10.0 – 2026-12-31
- Transfer and money-received receipts are no longer saved as spending. The review screen asks which way the money
  went and what it was: spending, own account, lent, paying back, income, paid back to you, or borrowed.
- A transfer fee is saved as its own expense; Undo removes both.
- Ordinary shop receipts work as before; **Not spending?** opens the same choices.
- Fixed: at very large text the arrow on "Text read from the photo" disappeared.
- Local test build: installs over 0.9.9.

## 0.9.9 – 2026-12-31
- Fixed: sharing a single picture to Dompetin now adds it as a receipt.
- Fixed: one press of Back now closes a receipt, or the camera/gallery choice, and stays on the same tab.
- Local test build: installs over 0.9.8.

## 0.9.8 – 2026-12-30
- Smaller again: the 64-bit build went from about 26 MB to about 17 MB. Unused code and resources are removed, only the
  English and Indonesian library texts are packed, and the photo clean-up library is half its size with identical output.
- Local test build: installs over 0.9.7.

## 0.9.7 – 2026-12-30
- Smaller: the build for 64-bit phones went from about 52 MB to about 26 MB, because it no longer carries code for other processors.
  The app's own code is unchanged in this step. Old 32-bit phones get their own APK.
- Release build only (never installed on a phone): fixed receipt reading, which the shrinker had broken.
- Local test build: installs over 0.9.6.

## 0.9.6 – 2026-12-30
- Loans: **Forgive** is a full-width button of its own under "Paid part" and "Paid in full", at every text size.
- For what you owe, it says "They forgave it" again.
- Local test build: installs over 0.9.5.

## 0.9.5 – 2026-12-30
- Loans: **Forgive** now sits in one row with "Paid part" and "Paid in full", instead of hanging alone below them. With large text on a
  narrow phone it gets a full-width button of its own.
- For what you owe, the button is now called "Forgiven".
- Local test build: installs over 0.9.4.

## 0.9.4 – 2026-12-30
- **Forgive a loan**: every person in Loans has a "Forgive" button (or "They forgave it" for what you owe), for all of it or a part.
  No money moves: balances, income and expenses stay the same. What you owed no longer has to be set aside. Undo right after, or delete
  it later like any entry. In history it is its own type, "Forgiven".
- Fixed: deleting a loan that was already paid back could stop the app's numbers from updating. The app now asks you to delete the
  payments first, also when you make such a loan smaller or give it to someone else.
- "Paid back" at the bottom of Loans is now called "Settled", because some of it may have been forgiven.
- A backup with a forgiven loan can't be restored in 0.9.3 or older.
- Local test build: installs over 0.9.3.

## 0.9.3 – 2026-12-23
- **See-through widget**: Settings has a "Background" slider for the Home screen widget, from solid to fully see-through. Only the
  background and the box behind the accounts fade; words, buttons and bars stay. A preview shows the real widget while you drag.
- **Text colour**: Auto, Dark or Light. Light text gets a dark background, so it can be read at any setting of the slider.
- On a see-through widget the small grey words get the main text colour, and words get a soft edge, to stay readable on a wallpaper.
- Without touching the settings the widget looks as before.
- Local test build: installs over 0.9.2.

## 0.9.2 – 2026-12-23
- **New app icon**: a white D on black that is also a wallet, with a coin as its clasp.
- **Launch animation** (Android 12 and later): the coin leaves the wallet, the name rises, the coin lands as the dot of the i, then
  grows into the app's background. With animations turned off on the phone, the app is simply shown.
- Local test build: installs over 0.9.1.

## 0.9.1 – 2026-12-22
- **The widget's buttons work over your Home screen**: only the form comes up, and saving or closing it brings you straight back.
  Scan too: photo or gallery, reading, checking and saving. Close it early and the receipt waits in Receipts.
- **Three widgets to choose from**: Overview, Overview with accounts, Buttons only (never shows amounts).
- A widget with nothing to show says what to do ("Add your first account") instead of showing six lonely buttons.
- Opening Dompetin always brings the widget up to date.
- Local test build: installs over 0.9.0.

## 0.9.0 – 2026-12-22
- **Home screen widget**: what you can spend, what you spent today, the last seven days as bars, and six buttons that open Dompetin
  on that form (Scan, Expense, Income, Loan, Transfer, Bill). Drag it taller to see your accounts; flatter, and only the buttons stay.
  It follows the app's language and the phone's light or dark mode, and changes as soon as an entry does.
- Settings: "Show amounts" for the widget. Off, it has only the buttons.
- Local test build: installs over 0.8.1.

## 0.8.1 – 2026-12-22
- "Safe to Spend" is now called **You can spend** ("Bisa dipakai"). The calculation is the same.
- Right under it: how much is set aside and for what ("Rp 800.000 set aside for bills").
- No bills yet? Home offers to add them.
- When more is due than you have, it says "Short by Rp 300.000" instead of a negative amount.
- Local test build: installs over 0.8.0.

## 0.8.0 – 2026-12-22
- **Bahasa Indonesia**: the whole app, including the built-in categories (Allowance is "Uang saku"). It follows the phone, or
  choose English or Indonesia in Settings. Your own names stay as you typed them.
- **Dots while you type**: 200000 shows as 200.000 in the amount box itself.
- **Clearer words**, one per idea everywhere: Expense, Income, Loan, Transfer. "Got" is Income, the Inbox tab is Receipts, the
  Owed tab is Loans, "Upload" is Gallery (nothing is ever uploaded), "Savings reserve" is Savings set aside, "Merchant" is Shop.
- "Lend" is now **Loan**: inside, choose "I lent" or "I borrowed". New income category: Allowance ("sangu" suggests it).
- **Animations**: tabs slide in from their side, new entries open into the list and removed ones close, changed totals roll
  over, the Stats ring draws itself, buttons press in, and a sheet can be pulled down anywhere and springs back.
- **Labels fit**: no text cut off or squeezed on small phones or with large text, in both languages.
- The chosen theme is remembered after a restart (it wasn't).
- Local test build: installs over 0.7.0.

## 0.7.0 – 2026-12-22
- Home has four buttons instead of the typing bar: Spent, Got, Lend, Transfer. Each opens a short sheet: how much, what, Save.
- Names you used before are buttons there, only the ones that fit (Got shows income). Category and account are as last time.
- A warning when the zeros of an amount seem to be missing.
- Removed: typing several entries in one line.
- Local test build: installs over 0.6.2.

## 0.6.2 – 2026-12-22
- Quick add is one slim bar: the list of examples is gone. One short example shows inside the empty box, a different one each time.
- A thin green edge shows when the box is active.
- Names you logged before are buttons: tap "Sangu" and only the amount is missing; income, category and account are as last
  time. Typing narrows them down. Names not used for 90 days drop off the row but are still found by typing.
- Local test build: installs over 0.6.1.

## 0.6.1 – 2026-12-22
- Quick add: type only the label ("kopi") and it asks "How much?" right there, with the number keyboard.
- Local test build: installs over 0.6.0.

## 0.6.0 – 2026-12-22
- **Quick add** understands what you type and shows it before saving: several entries in one line ("kopi 25k, bus 5k"),
  income ("salary +1,5 juta"), lent and borrowed ("lent Budi 50k"), moving money ("transfer cash to gopay 100k",
  "topup gopay 50k") and the account ("lunch 35k gopay"). One tap saves, Undo takes everything back. If something is
  unclear it says what is missing and never saves a guess.
- **Smoother**: sheets, tabs, switches and the keyboard no longer rebuild the screen on every frame; sheets and messages
  slide away whole; sections open and close smoothly; buttons react in their own shape. Test builds now run at normal
  app speed (they used Android's slow debugging mode before).
- **Home** in a clearer order: what you can spend, add an entry, receipts waiting, this month, latest entries. Amounts show
  − and +, ordinary spending is no longer red, and an empty month is no longer shown as good news.
- **Stats** says "Left over" or "Overspent" instead of "Up"; colours no longer swap between rows.
- New entry: the amount is large and shows how it was read, dates are one tap, and every new entry can be undone.
- Local test build: installs over 0.5.2 and keeps your data.

## 0.5.2 – 2026-12-22
- Receipts are dated by **your phone's clock** when you scan them, so a date is never misread or left to check. If the
  receipt clearly shows another date, one tap in the review uses that instead.
- Local debug build: installs over 0.5.1.

## 0.5.1 – 2026-12-22
- Fix: history opens with **all** your entries, not only this month's. The period is still there under Filters.
- Fix: dates from another year show the year, so an old receipt no longer looks recent.
- Fix: titles, amounts and buttons are bold again on phones that ignored the font's weight setting.
- Local debug build: installs over 0.5.0.

## 0.5.0 – 2026-12-22
- **History** in Stats: tap "Tap to expand history" to see every entry by day. Search by shop, note, person, category or
  account; filter by date, type, category, account, amount or bookmark. Shows money in, out and net for what you found.
- **Duplicate** an entry (with Undo) and **bookmark** ones you use often; bookmarks are offered when you add a new entry.
- Entries can have another **date** than today, when adding and when editing.
- **Receipt photos are now backed up**, encrypted, in a dompetin-photos folder inside your backup folder. Restoring brings
  them back; Settings says so if some are missing.
- You can keep using the app while a backup runs. Older backups still restore.
- Fix: editing an entry made from a receipt keeps the receipt linked to it.
- Local debug build: installs over 0.4.9.

## 0.4.9 – 2026-12-22
- Shop names: the reader now learned from Indonesian headers (made-up ones on real receipts). On headers it had never
  seen: 67 → 83% right, and it is sure of 88 right names instead of 33 (of 172), so more receipts get quick accept.
- "PT …" above the brand no longer hides the brand; an address is never taken for a sure shop name; "Warung Bu Sri"
  instead of "Warung BU Sri".
- When the two readings differ on the amount, the one that fits the receipt best is shown. It still says "Check this".
- Known: names printed over two lines are only half read; more unnoticed wrong shop names on Malaysian receipts.
- Receipt reader version 7. Tap "Try reading again" on receipts already in the Inbox.
- Local debug build: installs over 0.4.8.

## 0.4.8 – 2026-12-21
- Receipt photos are read twice: as they are, and with shadows removed and faded print lifted (OpenCV, on the phone).
  If the two disagree on the amount or date, it says "Check this". The original photo is kept unchanged.
- On photos it had never seen: right amounts 85 → 88 of 95 phone photos, 336 → 335 of 361 flat scans; wrong amounts
  without a "Check this" 5 → 2 in total.
- Large photos keep more detail before reading.
- Known: the app is still too unsure about some Indonesian shop names, so some clear receipts have no quick accept button.
- Receipt reader version 6. Tap "Try reading again" on receipts already in the Inbox.
- Local debug build: installs over 0.4.7.

## 0.4.7 – 2026-12-21
- The shop name is now picked by a small trained model too, and says "Check this" when it isn't sure. On receipts it
  never trained on: right shop 65% → 88%, wrong shop without a "Check this" 458 → 57 of 1,483.
- A better model for the amount: right total 71% → 90%, wrong without a "Check this" 46 → 16 of 1,968 (compared with the
  hand-written rules).
- Dates: reads dates glued to labels or times, and settles "03/04/26" as day first only when the receipt is clearly
  Indonesian. Expiry and promo dates are no longer taken as the purchase date. Right date 72% → 91%; wrong without a
  "Check this" went up too, 14 → 27 of 1,674, nearly all on badly read photos.
- Amounts with misread letters ("Rn6.900", "2S7.500") are read, and repaired digits always ask you to check.
- Transfers with an admin fee no longer warn about two different totals.
- Receipt reader version 5. Tap "Try reading again" on receipts already in the Inbox.
- Local debug build: installs over 0.4.6.

## 0.4.6 – 2026-12-21
- The amount on a receipt is now picked by a small trained model that runs on the phone, instead of hand-written rules
  alone. On 1,362 test receipts it never trained on: right total 72.5% → 84.0%, wrong without a "Check this" 24 → 13.
- Fix: when the amount and the date were read as one line ("Rp 6.900 21 Des 2026"), part of the date could be taken as
  the amount.
- Receipt reader version 4. Tap "Try reading again" on receipts already in the Inbox.
- Local debug build: installs over 0.4.5.

## 0.4.5 – 2026-12-21
- Receipt reader tested against real receipts: CORD, 200 public photos of Indonesian receipts. Totals right on 97% of
  them (was 91%), and fewer wrong totals slip through without a "Check this" flag.
- Fixes found that way:
  - tilted photos, where the price sits higher than its label;
  - "GRANDTOTAL" and "CHANGED" written as one word;
  - "Ttl Makanan / Ttl Minuman" and "Total quantity" are not the bill;
  - receipts with only a "Sub Total" line;
  - prices split by a space ("28, 000");
  - a card's last digits ("VISA 1851") never become the amount;
  - a total under Rp 1.000 is flagged "Check this".
- Receipt reader version 3. Tap "Try reading again" on receipts already in the Inbox.
- Local debug build: installs over 0.4.4.

## 0.4.4 – 2026-12-21
- Fix: bank and e-wallet receipts (QRIS, transfers, GoPay-style screenshots) were read wrong. The bank's name ("BCA")
  was taken as the shop and an account number as the amount. Now:
  - the shop comes from "Pembayaran ke", "Penerima", "Ke" or "Merchant", and bank and app names are skipped;
  - the amount printed with "Rp" wins, and account, card, terminal and reference numbers are never amounts;
  - admin fees ("Biaya Admin") aren't taken as the amount.
- Receipt reader version 2. Receipts already in the Inbox keep their reading; tap "Try reading again" to re-read one.
- Local debug build: installs over 0.4.3.

## 0.4.3 – 2026-12-21
- Scan button (top right) now asks: Take a photo, or Choose from gallery.
- Gallery / Upload works like bank QRIS scanners: your phone offers Gallery or Files, and Gallery opens straight to
  your photos and screenshots (replaces the 0.4.2 file-browser start folder).
- Local debug build: installs over 0.4.1 / 0.4.2.

## 0.4.2 – 2026-12-21
- Fix: Upload opened in the backup folder (the file browser remembers the last folder the app used). It now always
  starts in your Screenshots folder (or Pictures/DCIM if there's none); images only.
- Local debug build: installs over 0.4.1.

## 0.4.1 – 2026-12-21
- Fix: Upload only offered camera photos on some phones. It now opens the file browser, with Screenshots, Downloads,
  Drive and your gallery apps.
- Share to Dompetin: take a screenshot (GoPay, Tokopedia, bank transfer…), tap Share, choose Dompetin. It goes to the
  Inbox and is read like any receipt. Up to 10 images at once; images only.
- Local debug build: installs over 0.4.0.

## 0.4.0 – 2026-12-21
- Receipt scanning: tap the scan button (top right) or Inbox → Scan receipt to take a photo, or Upload to pick one.
  The text is read on the phone (no internet, ADR 0009) and the receipt waits in the Inbox.
- Inbox shows each receipt with its photo, shop, total and date. "Ready" receipts can be accepted in one tap; the rest
  open a check sheet: fields the app wasn't sure about are marked "Check this", with notes when the date can be read
  two ways, there's no Total line, or totals disagree.
- Duplicates: the same photo twice, or an entry with the same amount within a day, is flagged (never removed).
- Accept saves one expense (undo puts the receipt back); Discard removes it and its photo. If a photo can't be read:
  Try reading again, or type the details in.
- The app remembers the shop name and category you chose for next time.
- Backups now include receipts and remembered shops, but not the photos yet.
- Local debug build: installs over 0.3.1.

## 0.3.1 – 2026-12-21
- Backup folder: choose it once (Settings → Backup → Backup folder). "Back up now" saves straight into it, no picker.
- Back up every day: when you leave the app, if anything changed and you haven't backed up today. Keeps the last 7
  backups and never touches other files in the folder. On once you choose a folder; switch it off any time.
- Password: set it once; it's saved on this phone (locked by Android's secure key storage), so daily backups are
  encrypted without asking. You still need it to open a backup on another phone.
- Restore lists the backups in your folder (newest first), or choose any other file.
- Local debug build: installs over 0.3.0.

## 0.3.0 – 2026-12-21
- Backup: Settings → Backup → "Back up now" saves everything to one `.dompetin` file wherever you choose
  (Downloads, Drive folder, USB). Optional password (AES-256); without it the app can't open the file, and nobody
  can recover it.
- Restore: pick a backup, see its date and contents, confirm. It replaces what's in the app; a copy of your current
  data is kept on the phone first, and a damaged, foreign or wrong-password file changes nothing.
- Export CSV: your entries as a spreadsheet file (not encrypted; Excel-safe).
- Local debug build: installs over the local 0.2.1, not over a GitHub-built copy.

## 0.2.1 – 2026-12-21
- Fix: the keyboard covered the entry form (and the other sheets) so you couldn't reach Note or Save. Sheets now sit above the keyboard and scroll.

## 0.2.0 – 2026-12-21
First build with real data. Everything you enter is stored on the phone and survives updates.
- Accounts: add (cash, bank, e-wallet, savings, credit card) with today's balance, include/exclude from Safe to Spend, archive.
- Safe to Spend is now real: balances minus bills due, money you owe and your savings reserve, with a "How it's worked out" breakdown and a daily amount. Period can be today, this week or this month (Settings).
- Entries: quick-add ("lunch 35k", "gaji 5jt", "lent Budi 100k") opens a prefilled form; expense, income, transfer, lent, borrowed; edit, delete with undo.
- Owed: who owes you and whom you owe, partial or full repayments (never more than outstanding), settled list, add IOU.
- Bills: add (monthly or once), mark paid (with undo), remove.
- Stats: this week / this month / last month / this year from your entries.
- Receipt scanning is not in this build yet; Scan/Upload are hidden. The demo screens are no longer a launcher icon.
- Engine and data: ADR 0006 (ledger) and ADR 0007 (IOUs, bills, reserve, quick-add, rules). Database schema v3 with automatic migration.

## 0.1.3 – 2026-12-21
- Contrast (approved): text-only colours for Safe green (#17703C), Review amber (#9A4A06), Error red (#B3261E) in light mode and Owed indigo (#A3A1FF) in dark mode, all at least 4.5:1 on their tints. Fills, dots and icons keep the mockup colours.

## 0.1.2 – 2026-12-21
- Contrast (approved): secondary and tertiary text darkened (light) / lightened (dark) to meet 4.5:1; Transfer badge and avatar text now use their own darker text colour. Nav background slightly more opaque (.97).
- Launcher icon (adaptive, themed/monochrome variant): white wallet on Safe green.
- Release workflow can be started from the Actions tab ("Run workflow"), no tag push needed.

## 0.1.1 – 2026-12-21
- Stats tabs (All / Spending / Income / Owed) now switch title, donut, legend, bars and item count (demo fixtures).
- Pill swipe from the mockup: Home filter, Stats tabs and bottom nav (swipe right = next, as in the mockup).
- Debug build lists a single launcher entry; application id `io.github.elevenbeet.dompetin(.debug)`.

## 0.1.0 – M2 first demo build
- Design system, Home, Inbox, Review sheet, Owed, Stats, Settings (proposed), demo host.
