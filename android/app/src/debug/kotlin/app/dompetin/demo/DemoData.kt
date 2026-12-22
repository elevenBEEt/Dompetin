package app.dompetin.demo

import app.dompetin.designsystem.Tone
import app.dompetin.ui.ActivityFilter
import app.dompetin.ui.ActivityRowUi
import app.dompetin.ui.AppUi
import app.dompetin.ui.BadgeUi
import app.dompetin.ui.HomeUi
import app.dompetin.ui.InboxItemUi
import app.dompetin.ui.OwedPersonUi
import app.dompetin.ui.OwedUi
import app.dompetin.ui.BreakdownUi
import app.dompetin.ui.StatsMode
import app.dompetin.ui.StatsSegmentUi
import app.dompetin.ui.StatsUi

/**
 * DEMO FIXTURES – synthetic, fixed strings taken from the design mockup. Lives only in the debug source set so it
 * cannot reach release builds. Numbers are static: nothing here is computed, which is why no money math exists in Kotlin.
 */
object DemoData {
    val inbox = listOf(
        InboxItemUi("i1", "Father", BadgeUi("Always Ask", Tone.Review), "Rp 75.000", "Today, 14:22 · Transfer receipt", "Accept Food"),
        InboxItemUi("i2", "Indomaret", BadgeUi("New · Classify", Tone.Review), "Rp 120.000", "Today, 11:05 · New · Mixed basket", "Accept Groceries"),
        InboxItemUi("i3", "GoPay Transfer", BadgeUi("New · Classify", Tone.Review), "Rp 50.000", "Yesterday, 20:15 · Own account", "Accept Transfer"),
    )

    private fun row(id: String, ini: String, title: String, badge: String, bt: Tone, whenText: String, amount: String, at: Tone, avatar: Tone, f: ActivityFilter) =
        ActivityRowUi(id, ini, title, BadgeUi(badge, bt), whenText, amount, at, avatar, f)

    val home = HomeUi(
        safeToSpend = "Rp 2.262.000",
        monthDelta = "Rp 1.262.000",
        income = "Rp 1.500.000",
        spent = "Rp 238.000",
        totalBalance = "Rp 5.227.000",
        safeShare = 0.43f,
        owedToMe = "Rp 235.000",
        inclOwed = "Rp 5.462.000",
        activity = listOf(
            row("a1", "KK", "Kopi Kenangan", "Food", Tone.Neutral, "Today, 09:15", "−Rp 28.000", Tone.Neutral, Tone.Neutral, ActivityFilter.Spending),
            row("a2", "ET", "E-Wallet Top-Up", "Transfer", Tone.Transfer, "Yesterday, 18:40", "Rp 100.000", Tone.Transfer, Tone.Transfer, ActivityFilter.Transfer),
            row("a3", "F", "Father", "Owed to Me", Tone.Owed, "Yesterday, 12:10", "−Rp 150.000", Tone.Owed, Tone.Owed, ActivityFilter.Owed),
            row("a4", "PE", "PLN Electricity", "Bills", Tone.Neutral, "Dec 18", "−Rp 210.000", Tone.Neutral, Tone.Neutral, ActivityFilter.Spending),
            row("a5", "B", "Budi", "Owed to Me", Tone.Owed, "Dec 17", "−Rp 85.000", Tone.Owed, Tone.Owed, ActivityFilter.Owed),
            row("a6", "FC", "Freelance Client", "Income", Tone.Safe, "Dec 10", "+Rp 1.500.000", Tone.Safe, Tone.Safe, ActivityFilter.Income),
        ),
    )

    val owed = OwedUi(
        total = "Rp 235.000",
        people = listOf(
            OwedPersonUi("p1", "F", "Father", "Paid Rp 0 of Rp 150.000", "Rp 150.000", 0f, "Lent · Yesterday, 12:10"),
            OwedPersonUi("p2", "B", "Budi", "Paid Rp 0 of Rp 85.000", "Rp 85.000", 0f, "Lent · Dec 17"),
        ),
    )

    val stats = StatsUi(
        dailyAvg = "Rp 11k", remainingPct = "90%", entries = "6",
        surplus = "Rp 1.262.000", surplusIncome = "Rp 1.500.000", surplusSpent = "Rp 238.000", keptPct = "84% kept", keptFraction = 0.84f,
        breakdowns = mapOf(
            StatsMode.All to BreakdownUi(
                "Spending & Income", "Volume", "Rp 2.1m", "6 items",
                listOf(
                    StatsSegmentUi("Income", "72%", "Rp 1.500.000", 0.72f, 1f, Tone.Safe),
                    StatsSegmentUi("Spending", "11%", "Rp 238.000", 0.11f, 0.16f, Tone.Review),
                    StatsSegmentUi("Lent Out", "11%", "Rp 235.000", 0.11f, 0.16f, Tone.Owed),
                    StatsSegmentUi("Transfers", "5%", "Rp 100.000", 0.05f, 0.07f, Tone.Transfer),
                ),
                "No activity recorded yet.",
            ),
            StatsMode.Spending to BreakdownUi(
                "Spending Breakdown", "Spent", "Rp 238k", "2 items",
                listOf(
                    StatsSegmentUi("Bills", "88%", "Rp 210.000", 0.88f, 1f, Tone.Safe),
                    StatsSegmentUi("Food", "12%", "Rp 28.000", 0.12f, 0.13f, Tone.Owed),
                ),
                "No spending recorded yet.",
            ),
            StatsMode.Income to BreakdownUi(
                "Income Breakdown", "Income", "Rp 1.5m", "1 item",
                listOf(StatsSegmentUi("Freelance Client", "100%", "Rp 1.500.000", 1f, 1f, Tone.Safe)),
                "No income recorded yet.",
            ),
            StatsMode.Owed to BreakdownUi(
                "Owed Breakdown", "Owed", "Rp 235k", "2 items",
                listOf(
                    StatsSegmentUi("Father", "64%", "Rp 150.000", 0.64f, 1f, Tone.Owed),
                    StatsSegmentUi("Budi", "36%", "Rp 85.000", 0.36f, 0.57f, Tone.Review),
                ),
                "Nobody owes you right now.",
            ),
        ),
    )

    val categories = listOf("Food", "Bills", "Groceries", "Transport", "Gift", "Income", "Loan Out", "Repayment")

    fun appUi(inboxItems: List<InboxItemUi> = inbox) = AppUi(home, inboxItems, owed, stats, categories)
}
