package app.dompetin.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** Radii from UI_SPEC: card 22, tile 14, pill 999, sheet 28 (top), nav 28, toast 16, thumb 10, stat tile 12. */
object DompetinShapes {
    val card = RoundedCornerShape(22.dp)
    val tile = RoundedCornerShape(14.dp)
    val pill = RoundedCornerShape(percent = 50)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val nav = RoundedCornerShape(28.dp)
    val navThumb = RoundedCornerShape(22.dp)
    val toast = RoundedCornerShape(16.dp)
    val receiptThumb = RoundedCornerShape(10.dp)
    val statTile = RoundedCornerShape(12.dp)
}

/** Spacing from UI_SPEC. */
object DompetinSpacing {
    val screenPadding = 16.dp
    val cardPadding = 18.dp
    val inboxCardPadding = 16.dp
    val cardGap = 14.dp
    val rowMinHeight = 62.dp
    val minTouchTarget = 48.dp // C7: visual size stays as designed, hit area is 48dp
}
