# ADR 0014 – Home screen widget (0.9.0, changed in 0.9.1 and 0.9.3)

**Status:** accepted. The user asked for the buttons ("easily scan and also quick add some bills or incomes, expenses, loans and
transfers"), then for "the information of your wallet and some information from your spending", and left the look to us.

## Decision
- Three entries in the phone's widget list (0.9.1, asked for by the user): Overview, Overview with accounts, Buttons only. The first two
  are the same widget at another starting size; Buttons only never shows amounts, whatever Settings says.
- Overview at its normal size: what you can spend, today's spending, seven bars, six buttons. Taller: the accounts too. Flat: buttons only.
- **Amounts are on by default and can be hidden** (Settings, "Show amounts"), because anyone who sees the Home screen can read them.
- A button opens its form **over the Home screen** (0.9.1, asked for by the user): `QuickActivity`, a see-through activity in a task of
  its own, showing the app's own sheets through `DompetinShell(onOverlayDone = …)`. When the last sheet closes, so does it.
  Same code, so same checks and same saving. Tapping the amounts opens the app.
- "Saved …" is a system message there, because the form is already gone. It can't carry Undo; the entry can be deleted in the app.
- Scan opens the app's "photo or gallery" choice, so screenshots work as well as paper receipts.
- With no account yet it says "Add your first account" above the buttons, and an entry button opens that form. Before the app has run
  it says "Open Dompetin". (0.9.0 showed only buttons, which looked broken.)
- A form that is open and half typed stays when its own button is tapped again. Another button replaces it.
- The floating form is never in Recents. If it is left while a receipt is being read, the receipt waits in Receipts.

## How
- Plain Android `RemoteViews` with XML layouts, the one exception to "Compose only": the launcher draws a widget, not the app.
  Jetpack Glance is a new dependency (it brings WorkManager) and can't draw these bars without a bitmap.
- The widget works nothing out: it shows the strings `AppController` made for Home. Daily spending comes from the Rust period report,
  one day at a time (`LedgerRepository.spentByDay`), so refunds count the same as in Stats.
- It is redrawn when Home or the accounts change, and every three hours, because a new day changes the amounts.
- Colours are repeated in `values/widget_colors.xml` and `values-night/`, because the launcher can't read the Compose theme. A test
  compares them with `Color.kt`. Past days have a grey of their own, tested for contrast.
- Words come from `tr()`. Only what the phone's widget list shows is an Android string (English and Indonesian).
- No new permission. The receiver is not exported.

## Limits
- A widget itself can't take typing or use the camera; a form over the Home screen is as close as Android allows.
- Some phones don't let a widget start the app. Opening Dompetin redraws every widget.
- Android widgets can't run the app's own animations: numbers change at once. The tap ripple is ours; the widget growing into the app is
  done by the launcher on Android 12 and later, where the launcher supports it.
- The launcher can't use Inter, so the words use the phone's font.
- Light or dark follows the phone, not the theme chosen in Dompetin.
- At most five account lines; the last one says how many more there are.

## See-through background (0.9.3, asked for by the user)
- One setting for all placed widgets, in `LookPrefs` (about this phone, so not in a backup). The Home screen is redrawn when the finger is lifted.
- The background is an `ImageView` of its own, faded with `setImageAlpha`, which widgets may call on every version we support.
- Colours of icons and bars can't be sent to a widget before Android 12, so each layout has three shells (`widget_money`, `…_dark_text`,
  `…_light_text`) that put a theme on the same body. Drawables and styles read theme attributes.
- The text colour brings its own background colour. Otherwise light text would vanish on the solid white card.
- The preview applies the same `RemoteViews` as the Home screen. It can't show the user's own wallpaper.

Limits: no blur behind a widget (Android has none for apps). Nothing can be readable on every wallpaper at 0%; the text colour is the way out.
On Android 11 and older with Auto, the small grey words stay grey on a see-through widget. A launcher or icon theme could still draw a
box of its own behind the widget.
