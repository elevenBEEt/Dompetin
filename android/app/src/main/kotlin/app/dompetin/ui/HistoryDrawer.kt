package app.dompetin.ui

import app.dompetin.designsystem.tr
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dompetin.designsystem.Badge
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.Chip
import app.dompetin.designsystem.DompetinIcon
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.Expandable
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.PillButton
import app.dompetin.designsystem.Tone
import app.dompetin.designsystem.Txt
import app.dompetin.designsystem.motionSpec
import app.dompetin.designsystem.touchTarget

private val r12 = RoundedCornerShape(12.dp)
private val r10 = RoundedCornerShape(10.dp)

/** Survives process death: what the user searched for and filtered on. */
internal val historyQuerySaver = listSaver<HistoryQuery, Any?>(
    save = { q -> listOf(q.open, q.filtersOpen, q.mode.name, q.text, q.type?.name, q.categoryId, q.accountId, q.range.name, q.fromText, q.toText, q.minText, q.maxText, q.bookmarked, q.limit) },
    restore = { l ->
        HistoryQuery(
            l[0] as Boolean, l[1] as Boolean, StatsMode.valueOf(l[2] as String), l[3] as String, (l[4] as String?)?.let(HistoryType::valueOf),
            l[5] as String?, l[6] as String?, HistoryRange.valueOf(l[7] as String), l[8] as String, l[9] as String, l[10] as String, l[11] as String,
            l[12] as Boolean, l[13] as Int,
        )
    },
)

/** The mockup's collapsible history inside the breakdown card, plus the PRD's filters (§7.5) behind one chip. */
@Composable
fun HistoryDrawer(ui: HistoryUi, query: HistoryQuery, onQuery: (HistoryQuery) -> Unit, onOpen: (HistoryRowUi) -> Unit) {
    val c = DompetinTheme.colors
    /** Any change of what is searched starts again at the first page. */
    fun change(q: HistoryQuery) = onQuery(q.copy(limit = HistoryQuery.FIRST))
    val turn = animateFloatAsState(if (query.open) 180f else 0f, motionSpec(240), label = "chevron")
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { onQuery(query.copy(open = !query.open, limit = HistoryQuery.FIRST)) }
                .semantics { stateDescription = if (query.open) tr("Expanded", "Terbuka") else tr("Collapsed", "Tertutup") }
                .touchTarget().clip(r12).background(c.secondary).padding(horizontal = 12.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(if (query.open) tr("Hide entries (${ui.total})", "Sembunyikan catatan (${ui.total})") else tr("Show entries (${ui.total})", "Tampilkan catatan (${ui.total})"), DompetinType.caption13.copy(fontWeight = FontWeight.SemiBold), c.label)
            DompetinIcon(IconKind.ChevronDown, c.label, Modifier.graphicsLayer { rotationZ = turn.value }, size = 16.dp)
        }
        Expandable(query.open) { Column { Entries(ui, query, onQuery, ::change, onOpen) } }
    }
}

@Composable
private fun Entries(ui: HistoryUi, query: HistoryQuery, onQuery: (HistoryQuery) -> Unit, change: (HistoryQuery) -> Unit, onOpen: (HistoryRowUi) -> Unit) {
    val c = DompetinTheme.colors
    Column {
        SearchField(query.text, { change(query.copy(text = it)) }, Modifier.padding(top = 12.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val n = query.filterCount
            Chip(if (n > 0) tr("Filters ($n)", "Saring ($n)") else tr("Filters", "Saring"), query.filtersOpen || n > 0, { onQuery(query.copy(filtersOpen = !query.filtersOpen)) })
            Chip(tr("Bookmarked", "Tersimpan"), query.bookmarked, { change(query.copy(bookmarked = !query.bookmarked)) })
            if (n > 0) Chip(tr("Clear", "Hapus saringan"), false, { onQuery(query.cleared()) })
        }
        Expandable(query.filtersOpen) { Filters(ui, query, change) }

        if (ui.problem != null) {
            Txt(ui.problem, DompetinType.caption13, c.labelSecondary, Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 8.dp), align = TextAlign.Center)
            return@Column
        }
        Summary(ui)
        if (ui.days.isEmpty()) {
            Txt(tr("No entries match.", "Tidak ada catatan yang cocok."), DompetinType.caption13, c.labelSecondary, Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 8.dp), align = TextAlign.Center)
        }
        ui.days.forEach { day ->
            Txt(day.label, DompetinType.caption.copy(fontWeight = FontWeight.SemiBold), c.labelSecondary, Modifier.padding(top = 10.dp, bottom = 2.dp).semantics { heading() })
            day.rows.forEach { HistoryRow(it) { onOpen(it) } }
        }
        if (ui.left > 0) PillButton(tr("Show more (${ui.left} left)", "Tampilkan lagi (sisa ${ui.left})"), ButtonKind.Secondary, { onQuery(query.copy(limit = query.limit + HistoryQuery.MORE)) }, Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}

@Composable
private fun SearchField(value: String, onValue: (String) -> Unit, modifier: Modifier) {
    val c = DompetinTheme.colors
    Box(
        modifier.fillMaxWidth().clip(r12).background(c.secondary).border(0.5.dp, c.hairline, r12).heightIn(min = 48.dp).padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Txt(tr("Search shop, category or person", "Cari toko, kategori, atau orang"), DompetinType.caption13, c.labelTertiary, maxLines = 1)
        BasicTextField(
            value, onValue, singleLine = true, textStyle = DompetinType.caption13.copy(color = c.label), cursorBrush = SolidColor(c.safe),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = tr("Search activity history", "Cari di riwayat") },
        )
    }
}

@Composable
private fun Filters(ui: HistoryUi, q: HistoryQuery, change: (HistoryQuery) -> Unit) {
    fun toggled(old: String?, new: String) = if (old == new) null else new
    Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoiceRow(
            tr("Date", "Tanggal"), listOf(ChoiceUi(HistoryRange.AllTime.name, tr("All time", "Semua waktu")), ChoiceUi(HistoryRange.Period.name, ui.periodLabel), ChoiceUi(HistoryRange.Custom.name, tr("Choose dates", "Pilih tanggal"))),
            q.range.name, { change(q.copy(range = HistoryRange.valueOf(it))) }, Tone.Neutral,
        )
        if (q.range == HistoryRange.Custom) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(tr("From", "Dari"), q.fromText, { change(q.copy(fromText = it)) }, tr("dd/mm/yyyy", "hh/bb/tttt"), modifier = Modifier.weight(1f))
            Field(tr("To", "Sampai"), q.toText, { change(q.copy(toText = it)) }, tr("dd/mm/yyyy", "hh/bb/tttt"), modifier = Modifier.weight(1f))
        }
        if (q.mode == StatsMode.All) ChoiceRow(
            tr("Type", "Jenis"), HistoryType.entries.map { ChoiceUi(it.name, it.label) }, q.type?.name,
            { change(q.copy(type = toggled(q.type?.name, it)?.let(HistoryType::valueOf))) }, Tone.Neutral,
        )
        if (ui.categories.isNotEmpty()) ChoiceRow(tr("Category", "Kategori"), ui.categories, q.categoryId, { change(q.copy(categoryId = toggled(q.categoryId, it))) }, Tone.Neutral)
        if (ui.accounts.size > 1) ChoiceRow(tr("Account", "Rekening"), ui.accounts, q.accountId, { change(q.copy(accountId = toggled(q.accountId, it))) }, Tone.Neutral)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(tr("Amount from", "Jumlah dari"), q.minText, { change(q.copy(minText = it)) }, "0", numeric = true, modifier = Modifier.weight(1f))
            Field(tr("Amount to", "Jumlah sampai"), q.maxText, { change(q.copy(maxText = it)) }, tr("Any", "Bebas"), numeric = true, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun Summary(ui: HistoryUi) {
    val c = DompetinTheme.colors
    val net = tr("Difference", "Selisih")
    @Composable
    fun part(label: String, value: String, up: Boolean) {
        val tone: Color = if (up) c.safeText else c.errorText
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("$label ", DompetinType.badge.copy(fontWeight = FontWeight.Normal), c.labelSecondary)
            DompetinIcon(if (up) IconKind.ArrowUp else IconKind.ArrowDown, tone, size = 11.dp, description = if (label != net) null else if (up) tr("more in than out", "lebih banyak masuk") else tr("more out than in", "lebih banyak keluar"))
            Txt(value, DompetinType.badge, tone, maxLines = 1)
        }
    }
    // Wraps rather than cuts: an amount is always shown whole, also with large amounts or a large font.
    FlowRow(
        Modifier.fillMaxWidth().clip(r10).background(c.secondary).padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        part(tr("In", "Masuk"), ui.moneyIn, true)
        part(tr("Out", "Keluar"), ui.moneyOut, false)
        part(net, ui.net, ui.netUp)
    }
}

@Composable
private fun HistoryRow(row: HistoryRowUi, onClick: () -> Unit) {
    val c = DompetinTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(r12).clickable(role = Role.Button, onClick = onClick).heightIn(min = 52.dp).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Txt(row.title, DompetinType.rowTitle.copy(fontSize = 14.sp), c.label, Modifier.weight(1f), maxLines = 2)
                Txt(row.amount, DompetinType.rowAmount.copy(fontSize = 14.sp), row.amountTone.amountColor(), maxLines = 1)
            }
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Badge(row.badge.label, row.badge.tone)
                if (row.meta.isNotEmpty()) Txt(row.meta, DompetinType.caption, c.labelSecondary, maxLines = 1)
            }
        }
    }
}
