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

data class StatsSegmentUi(val label: String, val percent: String, val amount: String, val fraction: Float, val tone: Tone)

data class StatsUi(
    val dailyAvg: String,
    val remainingPct: String,
    val entries: String,
    val surplus: String,
    val surplusIncome: String,
    val surplusSpent: String,
    val keptPct: String,
    val keptFraction: Float,
    val volume: String,
    val segments: List<StatsSegmentUi>,
    val itemCount: String,
)

data class ReviewSheetUi(
    val item: InboxItemUi,
    val categories: List<String>,
    val selectedCategory: String,
    val ownTransfer: Boolean,
    val alwaysAsk: Boolean,
)

enum class ThemeChoice { System, Light, Dark }
