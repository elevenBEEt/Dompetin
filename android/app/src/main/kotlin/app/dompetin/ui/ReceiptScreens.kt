package app.dompetin.ui

import app.dompetin.designsystem.SegmentedControl
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.animateFloatAsState
import app.dompetin.designsystem.motionSpec
import app.dompetin.designsystem.Expandable
import app.dompetin.designsystem.AnimatedRows
import app.dompetin.designsystem.tr
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import app.dompetin.designsystem.Chip
import app.dompetin.designsystem.Badge
import app.dompetin.designsystem.ButtonKind
import app.dompetin.designsystem.DompetinIcon
import app.dompetin.designsystem.DompetinShapes
import app.dompetin.designsystem.DompetinTheme
import app.dompetin.designsystem.DompetinType
import app.dompetin.designsystem.IconKind
import app.dompetin.designsystem.PillButton
import app.dompetin.designsystem.Tone
import app.dompetin.designsystem.Txt
import app.dompetin.designsystem.touchTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The real Inbox: receipts waiting to be read or reviewed. Nothing here changes a balance until it's accepted. */
@Composable
fun ReceiptInboxScreen(
    cards: List<ReceiptCardUi>,
    onOpen: (ReceiptCardUi) -> Unit,
    onQuickAccept: (ReceiptCardUi) -> Unit,
    onScan: () -> Unit,
    onUpload: () -> Unit,
) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column {
            ScreenTitle(tr("Receipts", "Struk")) {
                Row(
                    Modifier.clickable(role = Role.Button, onClick = onUpload).touchTarget()
                        .clip(DompetinShapes.pill).background(c.safeTint).border(1.dp, c.safe.copy(alpha = .25f), DompetinShapes.pill).padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DompetinIcon(IconKind.Upload, c.safe, size = 18.dp)
                    Txt(tr("Gallery", "Galeri"), DompetinType.button, c.safeText)
                }
            }
            Txt(tr("Receipts are read on this phone and wait here. Nothing changes your balance until you save it.", "Struk dibaca di HP ini dan menunggu di sini. Saldo kamu tidak berubah sampai kamu menyimpannya."), DompetinType.body, c.labelSecondary)
        }
        if (cards.isEmpty()) {
            Card {
                Txt(tr("No receipts to check", "Belum ada struk"), DompetinType.sheetTitle, c.label)
                Txt(tr("Scan a paper receipt or choose a photo of one. You'll check the amount before anything is saved.", "Pindai struk kertas atau pilih fotonya. Kamu cek dulu jumlahnya sebelum disimpan."), DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(tr("Choose photo", "Pilih foto"), ButtonKind.Secondary, onUpload, Modifier.weight(1f))
                    PillButton(tr("Scan receipt", "Pindai struk"), ButtonKind.Primary, onScan, Modifier.weight(1f))
                }
            }
        }
        AnimatedRows(cards, { it.id }) { _, card -> Box(Modifier.padding(bottom = 14.dp)) { ReceiptCard(card, onOpen, onQuickAccept) } }
    }
}

@Composable
private fun ReceiptCard(card: ReceiptCardUi, onOpen: (ReceiptCardUi) -> Unit, onQuickAccept: (ReceiptCardUi) -> Unit) {
    val c = DompetinTheme.colors
    val busy = card.state == ReceiptState.Waiting || card.state == ReceiptState.Reading
    Card(padding = 16.dp) {
        Row(Modifier.clickable(role = Role.Button) { onOpen(card) }, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ReceiptImage(card.imagePath, 48.dp, 60.dp, scanning = busy)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt(card.title, DompetinType.sheetTitle.copy(fontSize = TextUnit(17f, TextUnitType.Sp)), c.label, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                    Badge(card.badge.label, card.badge.tone, dot = true)
                }
                Txt(card.amount ?: if (busy) "…" else tr("No amount", "Tanpa jumlah"), DompetinType.h1.copy(fontSize = TextUnit(22f, TextUnitType.Sp)), if (card.amount == null) c.labelTertiary else c.label)
                Txt(card.meta, DompetinType.body, c.labelSecondary, maxLines = 1)
            }
        }
        if (!busy) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (card.quickAccept) {
                PillButton(tr("Check", "Periksa"), ButtonKind.Secondary, { onOpen(card) }, Modifier.weight(1f))
                PillButton(tr("Save", "Simpan"), ButtonKind.Primary, { onQuickAccept(card) }, Modifier.weight(1f))
            } else {
                PillButton(if (card.state == ReceiptState.Failed) tr("Open", "Buka") else tr("Check & save", "Cek & simpan"), ButtonKind.Primary, { onOpen(card) }, Modifier.weight(1f))
            }
        }
    }
}

/** Scan button: take a photo with the camera, or pick one (screenshots included) from the gallery. */
@Composable
fun AddReceiptSheet(onCamera: () -> Unit, onGallery: () -> Unit) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetHeader(tr("Add a receipt", "Tambah struk"), tr("Paper receipts, or screenshots from e-wallets, shops and bank apps.", "Struk kertas, atau tangkapan layar dari e-wallet, toko, dan aplikasi bank."))
        listOf(
            Triple(IconKind.Scan, tr("Take a photo", "Ambil foto"), onCamera),
            Triple(IconKind.Upload, tr("Choose from gallery", "Pilih dari galeri"), onGallery),
        ).forEach { (icon, label, action) ->
            Row(
                Modifier.fillMaxWidth().clip(DompetinShapes.tile).background(c.secondary).clickable(role = Role.Button, onClick = action)
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(40.dp).clip(DompetinShapes.pill).background(c.safeTint), contentAlignment = Alignment.Center) {
                    DompetinIcon(icon, c.safe, size = 22.dp)
                }
                Txt(label, DompetinType.button, c.label, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** A receipt photo, decoded off the main thread at about the size shown. Falls back to the paper sketch. */
@Composable
fun ReceiptImage(path: String?, width: Dp, height: Dp, scanning: Boolean = false, modifier: Modifier = Modifier, crop: Boolean = true) {
    val c = DompetinTheme.colors
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { maxOf(width, height).roundToPxSafe() }
    val bitmap by produceState<Bitmap?>(null, path, px) { value = path?.let { withContext(Dispatchers.IO) { decodeBounded(it, px) } } }
    val bmp = bitmap
    Box(modifier.size(width = width, height = height).clip(DompetinShapes.receiptThumb).background(c.secondary)) {
        if (bmp != null) {
            Image(bmp.asImageBitmap(), contentDescription = tr("Receipt photo", "Foto struk"), contentScale = if (crop) ContentScale.Crop else ContentScale.Fit, modifier = Modifier.size(width = width, height = height))
        } else {
            Column(Modifier.padding(start = 6.dp, top = 12.dp, end = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(34, 22, 34, 20).forEach { w -> Box(Modifier.size(width = w.dp, height = 2.dp).clip(DompetinShapes.pill).background(c.labelTertiary.copy(alpha = .55f))) }
            }
        }
        if (scanning) ScanLine(height)
    }
}

/** Moves up and down for as long as the text is being read. Stands still when animations are off. */
@Composable
private fun ScanLine(height: Dp) {
    val still = motionSpec<Float>(1) is SnapSpec
    val at = if (still) null else rememberInfiniteTransition(label = "scan").animateFloat(0.12f, 0.88f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "scan")
    Box(Modifier.fillMaxWidth().graphicsLayer { translationY = height.toPx() * (at?.value ?: 0.5f) }.height(2.dp).background(DompetinTheme.colors.safe))
}

private fun Dp.roundToPxSafe(): Int = (value * 3).toInt().coerceIn(64, 2048)

/** Bounded decode: never loads a full-size camera photo just to draw a thumbnail. */
internal fun decodeBounded(path: String, maxSide: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

/**
 * Review one receipt before it becomes an entry (PRD §7.2): photo, the values read with tr("Check this", "Cek ini") flags,
 * warnings and duplicate notice, editable fields, the text that was read. A shop receipt is saved as spending; a proof
 * that money moved first asks which way and what it was.
 */
@Composable
fun ReceiptReviewSheet(
    ui: ReceiptReviewUi,
    onClose: () -> Unit,
    onAccept: (ReceiptDraft, (String?) -> Unit) -> Unit,
    onDiscard: () -> Unit,
    onRetry: () -> Unit,
) {
    val c = DompetinTheme.colors
    var merchant by rememberSaveable(ui.id, ui.state) { mutableStateOf(ui.merchant.text) }
    var amount by rememberSaveable(ui.id, ui.state) { mutableStateOf(ui.amount.text) }
    var date by rememberSaveable(ui.id, ui.state) { mutableStateOf(ui.date) }
    var category by rememberSaveable(ui.id, ui.state) { mutableStateOf(ui.categoryId) }
    val movement = ui.movement
    var account by rememberSaveable(ui.id, ui.state) { mutableStateOf(movement?.accountId ?: ui.accountId) }
    var other by rememberSaveable(ui.id, ui.state) { mutableStateOf(movement?.otherAccountId) }
    var chooser by rememberSaveable(ui.id, ui.state) { mutableStateOf(movement != null) }
    var moneyIn by rememberSaveable(ui.id, ui.state) { mutableStateOf(movement?.moneyIn == true) }
    // Nothing is chosen for a money movement: a wrong guess would make balances wrong.
    var kind by rememberSaveable(ui.id, ui.state) { mutableStateOf(if (movement == null) ReceiptKind.Spending else null) }
    var incomeCategory by rememberSaveable(ui.id, ui.state) { mutableStateOf<String?>(null) }
    var person by rememberSaveable(ui.id, ui.state) { mutableStateOf(ui.merchant.text) }
    var who by rememberSaveable(ui.id, ui.state) { mutableStateOf<String?>(null) }
    var fee by rememberSaveable(ui.id, ui.state) { mutableStateOf(movement?.fee.orEmpty()) }
    // People a repayment can be with, and the one picked (or named on the receipt).
    val people = when (kind) { ReceiptKind.PaidBack -> ui.owedToMe; ReceiptKind.PayBack -> ui.iOwe; else -> emptyList() }
    val payer = who?.takeIf { it in people } ?: people.firstOrNull { it.equals(ui.merchant.text.trim(), ignoreCase = true) }
    var error by remember(ui.id) { mutableStateOf<String?>(null) }
    var saving by remember(ui.id) { mutableStateOf(false) }
    var zoom by rememberSaveable(ui.id) { mutableStateOf(false) }
    var showText by rememberSaveable(ui.id) { mutableStateOf(false) }
    val busy = ui.state == ReceiptState.Waiting || ui.state == ReceiptState.Reading

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (zoom) {
            ZoomableReceipt(ui.imagePath) { zoom = false }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                ReceiptImage(ui.imagePath, 72.dp, 96.dp, scanning = busy, modifier = if (ui.imagePath != null) Modifier.clickable(role = Role.Button) { zoom = true } else Modifier)
                Column(Modifier.weight(1f)) {
                    SheetHeader(
                        when (ui.state) { ReceiptState.Failed -> tr("Couldn't read this receipt", "Struk ini tidak terbaca"); ReceiptState.Review -> tr("Check this receipt", "Cek struk ini"); else -> tr("Reading this receipt…", "Membaca struk ini…") },
                        when {
                            busy -> tr("The text is read on this phone. This takes a few seconds.", "Teksnya dibaca di HP ini. Butuh beberapa detik.")
                            ui.imagePath != null -> tr("Tap the photo to zoom. Fields marked Check this need a look.", "Ketuk foto untuk memperbesar. Bagian bertanda Cek ini perlu dilihat.")
                            else -> tr("The photo isn't on this phone.", "Fotonya tidak ada di HP ini.")
                        },
                    )
                }
            }
        }
        if (busy) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(tr("Discard", "Buang"), ButtonKind.Secondary, onDiscard, Modifier.weight(1f))
                PillButton(tr("Close", "Tutup"), ButtonKind.Primary, onClose, Modifier.weight(1f))
            }
            return@Column
        }
        ui.failure?.let { Notice(it, Tone.Error) }
        ui.duplicate?.let { Notice(it, Tone.Error) }
        ui.warnings.forEach { Notice(it, Tone.Review) }

        if (!chooser) Chip(tr("Not spending?", "Bukan pengeluaran?"), false, { chooser = true })
        if (chooser) MoneyKindChooser(moneyIn, kind, { if (it != moneyIn) { moneyIn = it; kind = null } }, { kind = it })

        val named: @Composable (String, String) -> Unit = { label, hint ->
            CheckedField(label, merchant, { merchant = it }, ui.merchant.check && merchant == ui.merchant.text, placeholder = hint)
        }
        if (kind == ReceiptKind.Spending) named(tr("Shop", "Toko"), tr("Shop name", "Nama toko"))
        CheckedField(tr("Amount (Rp)", "Jumlah (Rp)"), amount, { amount = it }, ui.amount.check && amount == ui.amount.text, placeholder = "25.000", numeric = true)
        if (movement != null && !moneyIn) Field(tr("Admin fee (Rp)", "Biaya admin (Rp)"), fee, { fee = it }, placeholder = "0", numeric = true)
        when (kind) {
            ReceiptKind.Income -> named(tr("From", "Dari"), tr("Who paid you", "Siapa yang membayar"))
            ReceiptKind.Lent, ReceiptKind.Borrowed -> Field(tr("Person", "Orang"), person, { person = it }, placeholder = tr("Their name", "Namanya"))
            ReceiptKind.PaidBack, ReceiptKind.PayBack ->
                if (people.isEmpty()) Txt(if (kind == ReceiptKind.PaidBack) tr("Nobody owes you money right now.", "Sekarang tidak ada yang berutang ke kamu.") else tr("You don't owe anyone right now.", "Sekarang kamu tidak berutang ke siapa pun."), DompetinType.body, c.labelSecondary)
                else ChoiceRow(tr("Who", "Siapa"), people.map { ChoiceUi(it, it) }, payer, { who = it })
            else -> Unit
        }
        Field(tr("Date", "Tanggal"), date, { date = it }, placeholder = tr("Today (dd/mm/yyyy)", "Hari ini (hh/bb/tttt)"))
        ui.printedDate?.takeIf { it != date }?.let { printed -> Chip(tr("Use the date on the receipt: $printed", "Pakai tanggal di struk: $printed"), false, { date = printed }) }
        if (kind == ReceiptKind.Spending && ui.categories.isNotEmpty()) ChoiceRow(tr("Category", "Kategori"), ui.categories, category, { category = if (category == it) null else it })
        if (kind == ReceiptKind.Income && ui.incomeCategories.isNotEmpty()) ChoiceRow(tr("Category", "Kategori"), ui.incomeCategories, incomeCategory, { incomeCategory = if (incomeCategory == it) null else it })
        val mine: @Composable (String) -> Unit = { label -> if (ui.accounts.isNotEmpty()) ChoiceRow(label, ui.accounts, account, { account = it }, tone = Tone.Transfer) }
        val theirs: @Composable (String) -> Unit = { label -> ChoiceRow(label, ui.accounts.filter { it.id != account }, other, { other = it }, tone = Tone.Transfer) }
        when (kind) {
            null -> Unit
            ReceiptKind.OwnOut -> { mine(tr("From", "Dari")); theirs(tr("To", "Ke")) }
            ReceiptKind.OwnIn -> { theirs(tr("From", "Dari")); mine(tr("To", "Ke")) }
            else -> mine(if (kind?.moneyIn == true) tr("Received in", "Masuk ke") else tr("Paid from", "Dibayar dari"))
        }

        if (ui.ocrRows.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(DompetinShapes.tile).background(c.secondary)) {
            val turn = animateFloatAsState(if (showText) 180f else 0f, motionSpec(240), label = "chevron")
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { showText = !showText }.padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt(tr("Text read from the photo", "Teks yang terbaca dari foto"), DompetinType.button.copy(fontWeight = FontWeight.Medium), c.label, modifier = Modifier.weight(1f))
                DompetinIcon(IconKind.ChevronDown, c.label, Modifier.graphicsLayer { rotationZ = turn.value }, size = 20.dp, description = if (showText) tr("Hide text", "Sembunyikan teks") else tr("Show text", "Tampilkan teks"))
            }
            Expandable(showText) { Txt(ui.ocrRows.joinToString("\n"), DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) }
        }
        ErrorLine(error)
        if (ui.state == ReceiptState.Failed && ui.imagePath != null) PillButton(tr("Try reading again", "Coba baca lagi"), ButtonKind.Secondary, onRetry, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(tr("Discard", "Buang"), ButtonKind.Secondary, onDiscard, Modifier.weight(0.36f))
            PillButton(tr("Save", "Simpan"), ButtonKind.Primary, {
                if (!saving) {
                    saving = true
                    error = null
                    val draft = ReceiptDraft(
                        merchant, amount, date, if (kind == ReceiptKind.Income) incomeCategory else category, account, kind,
                        otherAccountId = other?.takeIf { it != account },
                        person = when (kind) { ReceiptKind.Lent, ReceiptKind.Borrowed -> person; ReceiptKind.PaidBack, ReceiptKind.PayBack -> payer.orEmpty(); else -> "" },
                        feeText = if (movement != null && !moneyIn) fee else "",
                    )
                    onAccept(draft) { err -> saving = false; error = err }
                }
            }, Modifier.weight(0.64f), enabled = !saving)
        }
    }
}

/** Which way the money went, then what it was. Every choice is in view: none hides behind a sideways scroll. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoneyKindChooser(moneyIn: Boolean, kind: ReceiptKind?, onDirection: (Boolean) -> Unit, onKind: (ReceiptKind) -> Unit) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SegmentedControl(listOf(tr("Money out", "Uang keluar"), tr("Money in", "Uang masuk")), if (moneyIn) 1 else 0, { onDirection(it == 1) })
        Column {
            Txt(tr("What was this?", "Ini apa?"), DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ReceiptKind.entries.filter { it.moneyIn == moneyIn }.forEach { k -> Chip(k.label, k == kind, { onKind(k) }) }
            }
        }
    }
}

@Composable
private fun CheckedField(label: String, value: String, onValue: (String) -> Unit, check: Boolean, placeholder: String, numeric: Boolean = false) {
    Box {
        Field(label, value, onValue, placeholder = placeholder, numeric = numeric)
        if (check) Badge(tr("Check this", "Cek ini"), Tone.Review, Modifier.align(Alignment.TopEnd), dot = true)
    }
}

@Composable
private fun Notice(text: String, tone: Tone) {
    val c = DompetinTheme.colors
    Row(
        Modifier.fillMaxWidth().clip(DompetinShapes.tile).background(if (tone == Tone.Error) c.errorTint else c.reviewTint).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Txt(if (tone == Tone.Error) "!" else "?", DompetinType.button, if (tone == Tone.Error) c.errorText else c.reviewText)
        Txt(text, DompetinType.body, c.label, modifier = Modifier.weight(1f))
    }
}

/** Full-width photo with pinch to zoom and drag; tap tr("Done", "Selesai") to return. */
@Composable
private fun ZoomableReceipt(path: String?, onDone: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val state = rememberTransformableState { z, pan, _ ->
        scale = (scale * z).coerceIn(1f, 5f)
        offset = if (scale == 1f) androidx.compose.ui.geometry.Offset.Zero else offset + pan
    }
    LaunchedEffect(path) { scale = 1f; offset = androidx.compose.ui.geometry.Offset.Zero }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val bitmap by produceState<Bitmap?>(null, path) { value = path?.let { withContext(Dispatchers.IO) { decodeBounded(it, 2048) } } }
        Box(Modifier.fillMaxWidth().height(440.dp).clip(DompetinShapes.tile).background(DompetinTheme.colors.secondary).transformable(state), contentAlignment = Alignment.Center) {
            bitmap?.let { b ->
                Image(
                    b.asImageBitmap(), contentDescription = tr("Receipt photo, pinch to zoom", "Foto struk, cubit untuk memperbesar"), contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
                )
            }
        }
        PillButton(tr("Done", "Selesai"), ButtonKind.Secondary, onDone, Modifier.fillMaxWidth())
    }
}
