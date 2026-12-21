package app.dompetin.ui

import app.dompetin.designsystem.Tone

/**
 * Presentation models. Every amount is a pre-formatted string produced by the data layer
 * (Rust `finance` + formatter); the UI never computes or formats money itself (CLAUDE.md non-negotiable).
 */
data class BadgeUi(val label: String, val tone: Tone)

data class ActivityRowUi(
    val id: String,
    val initials: String,
    val title: String,
    val badge: BadgeUi,
    val whenText: String,
    val amount: String,
    val amountTone: Tone,
    val avatarTone: Tone,
    val filter: ActivityFilter,
)

enum class ActivityFilter { All, Review, Owed, Transfer }

data class HomeUi(
    val safeToSpend: String,
    val monthDelta: String,
    val income: String,
    val spent: String,
    val totalBalance: String,
    val safeShare: Float,
    val owedToMe: String,
    val inclOwed: String,
    val activity: List<ActivityRowUi>,
)

data class InboxItemUi(
    val id: String,
    val title: String,
    val chip: BadgeUi,
    val amount: String,
    val meta: String,
    val acceptLabel: String,
)

data class OwedPersonUi(
    val id: String,
    val initial: String,
    val name: String,
    val progressLabel: String,
    val amount: String,
    val paidFraction: Float,
    val lentMeta: String,
)

data class OwedUi(val total: String, val people: List<OwedPersonUi>)

/** [fraction] = share of the whole (donut, percent); [barFraction] = amount relative to the largest row (bar width, as in the mockup). */
data class StatsSegmentUi(val label: String, val percent: String, val amount: String, val fraction: Float, val barFraction: Float, val tone: Tone)

enum class StatsMode(val label: String) { All("All"), Spending("Spending"), Income("Income"), Owed("Owed") }

/** One tab of the Stats breakdown. All numbers arrive preformatted from the data layer (never computed in Kotlin). */
data class BreakdownUi(
    val title: String,
    val centerLabel: String,
    val volume: String,
    val itemCount: String,
    val segments: List<StatsSegmentUi>,
    val emptyText: String,
)

data class StatsUi(
    val dailyAvg: String,
    val remainingPct: String,
    val entries: String,
    val surplus: String,
    val surplusIncome: String,
    val surplusSpent: String,
    val keptPct: String,
    val keptFraction: Float,
    val breakdowns: Map<StatsMode, BreakdownUi>,
)

data class ReviewSheetUi(
    val item: InboxItemUi,
    val categories: List<String>,
    val selectedCategory: String,
    val ownTransfer: Boolean,
    val alwaysAsk: Boolean,
)

enum class ThemeChoice { System, Light, Dark }
