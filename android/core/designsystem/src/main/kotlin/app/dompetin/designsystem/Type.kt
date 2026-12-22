package app.dompetin.designsystem

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import app.dompetin.designsystem.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Type scale from UI_SPEC. Sizes are sp so the system font scale applies (PRD §16.3).
 * Numbers use tabular figures. Inter (latin subset, OFL) per ADR 0004 – the face the mockup actually rendered (C10).
 */
object DompetinType {
    /** One fixed file per weight: a variable file showed every weight as Regular on a real phone (ADR 0004). */
    val inter: FontFamily = FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal),
        Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold),
    )
    private val ui: FontFamily = inter
    private const val tnum = "tnum"

    val hero = TextStyle(fontFamily = ui, fontSize = 36.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.03).em, lineHeight = 39.sp, fontFeatureSettings = tnum)
    val h1 = TextStyle(fontFamily = ui, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em, lineHeight = 34.sp)
    val sheetTitle = TextStyle(fontFamily = ui, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp)
    val sectionTitle = TextStyle(fontFamily = ui, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp)
    val heroLabel = TextStyle(fontFamily = ui, fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 18.sp)
    val rowAmount = TextStyle(fontFamily = ui, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em, lineHeight = 20.sp, fontFeatureSettings = tnum)
    val rowTitle = TextStyle(fontFamily = ui, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
    val caption13 = TextStyle(fontFamily = ui, fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 18.sp)
    val body = TextStyle(fontFamily = ui, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp)
    val button = TextStyle(fontFamily = ui, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
    val chip = TextStyle(fontFamily = ui, fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 18.sp)
    val caption = TextStyle(fontFamily = ui, fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp)
    val badge = TextStyle(fontFamily = ui, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp)
    val navLabel = TextStyle(fontFamily = ui, fontSize = 11.sp, fontWeight = FontWeight.Medium, lineHeight = 14.sp)
    val navLabelActive = navLabel.copy(fontWeight = FontWeight.SemiBold)
}
