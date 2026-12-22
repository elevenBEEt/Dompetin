# ADR 0014 – Home screen widget (0.9.0)

**Status:** accepted. The user asked for the buttons ("easily scan and also quick add some bills or incomes, expenses, loans and
transfers"), then for "the information of your wallet and some information from your spending", and left the look to us.

## Decision
- One widget. Normal size: what you can spend, today's spending, seven bars, six buttons. Taller: the accounts too. Flat: buttons only.
- **Amounts are on by default and can be hidden** (Settings, "Show amounts"), because anyone who sees the Home screen can read them.
- A button opens `MainActivity` on one form; saving still happens in the app, through the same code. Tapping the amounts opens Home.
- Scan opens the app's "photo or gallery" choice, so screenshots work as well as paper receipts.
- With no account yet, there are only buttons, and an entry button opens "add your first account".
- A form that is open and half typed stays when its own button is tapped again. Another button replaces it.
- Reopening the app from Recents repeats Android's last intent; that is ignored, so no form opens by itself.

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
- Android widgets can't run the app's own animations: numbers change at once. The tap ripple is ours; the widget growing into the app is
  done by the launcher on Android 12 and later, where the launcher supports it.
- The launcher can't use Inter, so the words use the phone's font.
- Light or dark follows the phone, not the theme chosen in Dompetin.
- At most five account lines; the last one says how many more there are.
