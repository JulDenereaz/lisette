package app.lisette.language

import java.util.Locale

/** Languages the app can read. */
enum class Language(val locale: Locale) {
    FRENCH(Locale.FRANCE),
    GERMAN(Locale.GERMANY);

    /** ISO 639-1 code, as used by ML Kit. */
    val code: String get() = locale.language
}

/**
 * Picks the language of a paragraph from detector [confidences] (language code to 0..1).
 * Keeps [previous] when the text is short or neither language is a clear winner.
 */
fun chooseLanguage(text: String, confidences: Map<String, Float>, previous: Language): Language {
    if (text.count(Char::isLetter) < MIN_LETTERS) return previous
    val best = Language.entries.maxBy { confidences[it.code] ?: 0f }
    return if ((confidences[best.code] ?: 0f) >= MIN_CONFIDENCE) best else previous
}

private const val MIN_LETTERS = 15
private const val MIN_CONFIDENCE = 0.6f
