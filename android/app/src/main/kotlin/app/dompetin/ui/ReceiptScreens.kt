package app.dompetin.ui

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
            ScreenTitle("Inbox") {
                Row(
                    Modifier.clickable(role = Role.Button, onClick = onUpload).touchTarget()
                        .clip(DompetinShapes.pill).background(c.safeTint).border(1.dp, c.safe.copy(alpha = .25f), DompetinShapes.pill).padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DompetinIcon(IconKind.Upload, c.safe, size = 18.dp)
                    Txt("Upload", DompetinType.button, c.safeText)
                }
            }
            Txt("Receipts are read on this phone and wait here. Nothing changes your balance until you accept it.", DompetinType.body, c.labelSecondary)
        }
        if (cards.isEmpty()) {
            Card {
                Txt("Inbox is clear", DompetinType.sheetTitle, c.label)
                Txt("Scan a paper receipt or upload a photo of one. You'll check the amount before anything is saved.", DompetinType.body, c.labelSecondary, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Upload photo", ButtonKind.Secondary, onUpload, Modifier.weight(1f))
                    PillButton("Scan receipt", ButtonKind.Primary, onScan, Modifier.weight(1f))
                }
            }
        }
        cards.forEach { card -> ReceiptCard(card, onOpen, onQuickAccept) }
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
                Txt(card.amount ?: if (busy) "…" else "No amount", DompetinType.h1.copy(fontSize = TextUnit(22f, TextUnitType.Sp)), if (card.amount == null) c.labelTertiary else c.label)
                Txt(card.meta, DompetinType.body, c.labelSecondary, maxLines = 1)
            }
        }
        if (!busy) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (card.quickAccept) {
                PillButton("Review", ButtonKind.Secondary, { onOpen(card) }, Modifier.weight(1f))
                PillButton("Accept", ButtonKind.Primary, { onQuickAccept(card) }, Modifier.weight(1f))
            } else {
                PillButton(if (card.state == ReceiptState.Failed) "Open" else "Check & save", ButtonKind.Primary, { onOpen(card) }, Modifier.weight(1f))
            }
        }
    }
}

/** Scan button: take a photo with the camera, or pick one (screenshots included) from the gallery. */
@Composable
fun AddReceiptSheet(onCamera: () -> Unit, onGallery: () -> Unit) {
    val c = DompetinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SheetHeader("Add a receipt", "Paper receipts, or screenshots from e-wallets, shops and bank apps.")
        listOf(
            Triple(IconKind.Scan, "Take a photo", onCamera),
            Triple(IconKind.Upload, "Choose from gallery", onGallery),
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
            Image(bmp.asImageBitmap(), contentDescription = "Receipt photo", contentScale = if (crop) ContentScale.Crop else ContentScale.Fit, modifier = Modifier.size(width = width, height = height))
        } else {
            Column(Modifier.padding(start = 6.dp, top = 12.dp, end = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(34, 22, 34, 20).forEach { w -> Box(Modifier.size(width = w.dp, height = 2.dp).clip(DompetinShapes.pill).background(c.labelTertiary.copy(alpha = .55f))) }
            }
        }
        if (scanning) Box(Modifier.align(Alignment.Center).fillMaxWidth().height(2.dp).background(c.safe))
    }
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
 * Review one receipt before it becomes an entry (PRD §7.2): photo, the values read with "Check this" flags,
 * warnings and duplicate notice, editable fields, the text that was read. Accept posts exactly one expense.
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
    var account by rememberSaveable(ui.id, ui.state) { mutableStateOf(ui.accountId) }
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
                        when (ui.state) { ReceiptState.Failed -> "Couldn't read this receipt"; ReceiptState.Review -> "Check this receipt"; else -> "Reading this receipt…" },
                        when {
                            busy -> "The text is read on this phone. This takes a few seconds."
                            ui.imagePath != null -> "Tap the photo to zoom. Fields marked Check this need a look."
                            else -> "The photo isn't on this phone."
                        },
                    )
                }
            }
        }
        if (busy) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Discard", ButtonKind.Secondary, onDiscard, Modifier.weight(1f))
                PillButton("Close", ButtonKind.Primary, onClose, Modifier.weight(1f))
            }
            return@Column
        }
        ui.failure?.let { Notice(it, Tone.Error) }
        ui.duplicate?.let { Notice(it, Tone.Error) }
        ui.warnings.forEach { Notice(it, Tone.Review) }

        CheckedField("Merchant", merchant, { merchant = it }, ui.merchant.check && merchant == ui.merchant.text, placeholder = "Shop name")
        CheckedField("Amount (Rp)", amount, { amount = it }, ui.amount.check && amount == ui.amount.text, placeholder = "25000", numeric = true)
        Field("Date", date, { date = it }, placeholder = "Today (dd/mm/yyyy)")
        ui.printedDate?.takeIf { it != date }?.let { printed -> Chip("Use the date on the receipt: $printed", false, { date = printed }) }
        if (ui.categories.isNotEmpty()) ChoiceRow("Category", ui.categories, category, { category = if (category == it) null else it })
        if (ui.accounts.isNotEmpty()) ChoiceRow("Paid from", ui.accounts, account, { account = it }, tone = Tone.Transfer)

        if (ui.ocrRows.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(DompetinShapes.tile).background(c.secondary)) {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { showText = !showText }.padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt("Text read from the photo", DompetinType.button.copy(fontWeight = FontWeight.Medium), c.label)
                DompetinIcon(IconKind.ChevronDown, c.label, size = 20.dp, description = if (showText) "Hide text" else "Show text")
            }
            if (showText) Txt(ui.ocrRows.joinToString("\n"), DompetinType.caption, c.labelSecondary, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
        }
        ErrorLine(error)
        if (ui.state == ReceiptState.Failed && ui.imagePath != null) PillButton("Try reading again", ButtonKind.Secondary, onRetry, Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton("Discard", ButtonKind.Secondary, onDiscard, Modifier.weight(0.36f))
            PillButton("Accept & Save", ButtonKind.Primary, {
                if (!saving) {
                    saving = true
                    error = null
                    onAccept(ReceiptDraft(merchant, amount, date, category, account)) { err -> saving = false; error = err }
                }
            }, Modifier.weight(0.64f), enabled = !saving)
        }
    }
}

@Composable
private fun CheckedField(label: String, value: String, onValue: (String) -> Unit, check: Boolean, placeholder: String, numeric: Boolean = false) {
    Box {
        Field(label, value, onValue, placeholder = placeholder, numeric = numeric)
        if (check) Badge("Check this", Tone.Review, Modifier.align(Alignment.TopEnd), dot = true)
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

/** Full-width photo with pinch to zoom and drag; tap "Done" to return. */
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
                    b.asImageBitmap(), contentDescription = "Receipt photo, pinch to zoom", contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
                )
            }
        }
        PillButton("Done", ButtonKind.Secondary, onDone, Modifier.fillMaxWidth())
    }
}
