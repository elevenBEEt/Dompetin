package app.dompetin.designsystem

import androidx.compose.ui.graphics.Color

/**
 * Colour tokens measured from docs/design-reference/mockup.html (see docs/UI_SPEC.md "Design tokens").
 * Do not tweak values here without updating UI_SPEC.md and getting approval.
 * Text colours marked "contrast fix" were darkened/lightened with user approval (v0.1.2) to meet 4.5:1.
 */
data class DompetinColors(
    val canvas: Color,
    val surface: Color,
    val secondary: Color,
    val elevated: Color,
    val glass: Color,
    val glassBorder: Color,
    val scrim: Color,
    val label: Color,
    val labelSecondary: Color,
    val labelTertiary: Color,
    val hairline: Color,
    val safe: Color,
    val safeTint: Color,
    val owed: Color,
    val owedTint: Color,
    val review: Color,
    val reviewTint: Color,
    val transfer: Color,
    val transferTint: Color,
    /** Text on the Transfer tint: the grey fill colour fails 4.5:1 as text, so text gets its own darker token. */
    val transferText: Color,
    val safeText: Color,
    val owedText: Color,
    val reviewText: Color,
    val errorText: Color,
    val error: Color,
    val errorTint: Color,
    val switchOff: Color,
    val isDark: Boolean,
)

val LightColors = DompetinColors(
    canvas = Color(0xFFF5F5F7),
    surface = Color(0xFFFFFFFF),
    secondary = Color(0xFFEFEFF4),
    elevated = Color(0xFFFFFFFF),
    glass = Color(0xC7FFFFFF), // rgba(255,255,255,.78)
    glassBorder = Color(0xA6FFFFFF), // .65
    scrim = Color(0x57000000), // .34
    label = Color(0xFF1D1D1F),
    labelSecondary = Color(0xFF5E5E63), // contrast fix (was #6E6E73, 4.4:1 on secondary fill)
    labelTertiary = Color(0xFF6A6A6F), // contrast fix (was #8E8E93, 3.3:1 on white)
    hairline = Color(0x0F000000), // .06
    safe = Color(0xFF1E8E4E),
    safeTint = Color(0x1F1E8E4E), // .12
    owed = Color(0xFF5856D6),
    owedTint = Color(0x1F5856D6),
    review = Color(0xFFD97706),
    reviewTint = Color(0x1FD97706),
    transfer = Color(0xFF8E8E93),
    transferTint = Color(0x248E8E93), // .14
    transferText = Color(0xFF5E5E63),
    safeText = Color(0xFF17703C), // contrast fix v0.1.3 (fill #1E8E4E was 3.6:1 on tint)
    owedText = Color(0xFF5856D6), // unchanged: 4.8:1 on tint
    reviewText = Color(0xFF9A4A06), // contrast fix v0.1.3 (fill #D97706 was 2.8:1 on tint)
    errorText = Color(0xFFB3261E), // contrast fix v0.1.3 (fill #D93025 was 4.0:1 on tint)
    error = Color(0xFFD93025),
    errorTint = Color(0x1CD93025), // .11
    switchOff = Color(0xFFD1D1D6), // sampled from reference screenshot (approx.), see UI_SPEC deviations
    isDark = false,
)

val DarkColors = DompetinColors(
    canvas = Color(0xFF000000),
    surface = Color(0xFF1C1C1E),
    secondary = Color(0xFF2C2C2E),
    elevated = Color(0xFF242426),
    glass = Color(0xC71C1C1E),
    glassBorder = Color(0x1FFFFFFF), // .12
    scrim = Color(0x94000000), // .58
    label = Color(0xFFF5F5F7),
    labelSecondary = Color(0xFFA8A8AD), // contrast fix (was #98989D)
    labelTertiary = Color(0xFF9A9AA0), // contrast fix (was #6E6E73, 3.4:1 on surface)
    hairline = Color(0x14FFFFFF), // .08
    safe = Color(0xFF34C759),
    safeTint = Color(0x2934C759), // .16
    owed = Color(0xFF7D7AFF),
    owedTint = Color(0x2E7D7AFF), // .18
    review = Color(0xFFFF9F0A),
    reviewTint = Color(0x29FF9F0A),
    transfer = Color(0xFF98989D),
    transferTint = Color(0x2998989D),
    transferText = Color(0xFFA8A8AD),
    safeText = Color(0xFF34C759),
    owedText = Color(0xFFA3A1FF), // contrast fix v0.1.3 (fill #7D7AFF was 4.0:1 on tint)
    reviewText = Color(0xFFFF9F0A),
    errorText = Color(0xFFFF453A),
    error = Color(0xFFFF453A),
    errorTint = Color(0x29FF453A),
    switchOff = Color(0xFF39393D), // sampled approx.
    isDark = true,
)
