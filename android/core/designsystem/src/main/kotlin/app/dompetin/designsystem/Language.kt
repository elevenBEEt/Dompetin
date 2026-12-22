package app.dompetin.designsystem

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class Language { English, Indonesian }

/** The language the app speaks right now. Everything on screen that reads it changes at once when it changes. */
object AppLanguage {
    var current by mutableStateOf(Language.English)
}

/** Both languages side by side where the text is used, so a text can't exist in one language only (ADR 0013). */
fun tr(en: String, id: String): String = if (AppLanguage.current == Language.Indonesian) id else en
