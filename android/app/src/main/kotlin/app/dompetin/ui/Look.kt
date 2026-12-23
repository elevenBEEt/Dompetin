package app.dompetin.ui

import android.content.Context
import app.dompetin.designsystem.AppLanguage
import app.dompetin.designsystem.Language
import app.dompetin.designsystem.tr
import java.util.Locale

/** Phone = Indonesian on an Indonesian phone, English on any other. */
enum class LanguageChoice { Phone, English, Indonesian }

/** The widget's words, icons and the background behind them. Auto follows the phone's light or dark mode. */
enum class WidgetText { Auto, Dark, Light }

/** How the Home screen widget looks. [opacity] is that of the background only: 0 is see-through, 100 solid. */
data class WidgetLook(val opacity: Int = 100, val text: WidgetText = WidgetText.Auto)

/** Theme and language: about this phone, not about the money, so they are not part of a backup. */
class LookPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("look", Context.MODE_PRIVATE)

    var theme: ThemeChoice
        get() = prefs.getString("theme", null)?.let { n -> ThemeChoice.entries.firstOrNull { it.name == n } } ?: ThemeChoice.System
        set(v) = prefs.edit().putString("theme", v.name).apply()

    var language: LanguageChoice
        get() = prefs.getString("language", null)?.let { n -> LanguageChoice.entries.firstOrNull { it.name == n } } ?: LanguageChoice.Phone
        set(v) = prefs.edit().putString("language", v.name).apply()

    /** The Home screen widget shows what you can spend, the balance and this month's spending. */
    var widgetMoney: Boolean
        get() = prefs.getBoolean("widgetMoney", true)
        set(v) = prefs.edit().putBoolean("widgetMoney", v).apply()

    var widgetLook: WidgetLook
        get() = WidgetLook(prefs.getInt("widgetOpacity", 100).coerceIn(0, 100), prefs.getString("widgetText", null)?.let { n -> WidgetText.entries.firstOrNull { it.name == n } } ?: WidgetText.Auto)
        set(v) = prefs.edit().putInt("widgetOpacity", v.opacity.coerceIn(0, 100)).putString("widgetText", v.text.name).apply()

    /** Makes the app speak the chosen language. [phone] is the phone's own. */
    fun applyLanguage(phone: Locale) { AppLanguage.current = languageFor(language, phone) }
}

internal fun languageFor(choice: LanguageChoice, phone: Locale): Language = when (choice) {
    LanguageChoice.English -> Language.English
    LanguageChoice.Indonesian -> Language.Indonesian
    // Android has two codes for Indonesian ("in" and "id"); the language tag is always "id".
    LanguageChoice.Phone -> if (phone.toLanguageTag().substringBefore('-') == "id") Language.Indonesian else Language.English
}

/**
 * The categories Dompetin comes with, in the app's language. They are stored under their English names, so changing the
 * language changes no data, and entries keep their category.
 */
internal fun presetName(stored: String): String = when (stored) {
    "Food" -> tr("Food", "Makanan")
    "Groceries" -> tr("Groceries", "Belanja dapur")
    "Transport" -> tr("Transport", "Transportasi")
    "Bills" -> tr("Bills", "Tagihan")
    "Shopping" -> tr("Shopping", "Belanja")
    "Health" -> tr("Health", "Kesehatan")
    "Entertainment" -> tr("Entertainment", "Hiburan")
    "Education" -> tr("Education", "Pendidikan")
    "Gift" -> tr("Gift", "Hadiah")
    "Other" -> tr("Other", "Lainnya")
    "Allowance" -> tr("Allowance", "Uang saku")
    "Salary" -> tr("Salary", "Gaji")
    "Freelance" -> tr("Freelance", "Kerja lepas")
    "Other Income" -> tr("Other income", "Pemasukan lain")
    else -> stored
}
