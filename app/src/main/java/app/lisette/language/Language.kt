package app.lisette.language

import java.util.Locale

/** Languages the app can read. Without a voice for one that is not [required], nothing is wrong. */
enum class Language(val locale: Locale, val required: Boolean = true) {
    FRENCH(Locale.FRANCE),
    GERMAN(Locale.GERMANY),
    ENGLISH(Locale.UK, required = false);

    /** ISO 639-1 code, as used by ML Kit. */
    val code: String get() = locale.language
}

/**
 * Picks the language of a paragraph from detector [confidences] (language code to 0..1).
 * Keeps [previous] when the text is short or no language is a clear winner.
 * English also needs one of its everyday words, because names, addresses and advertising in French or
 * German mail often look English to the detector ("Case postale 219 1870 Monthey").
 */
fun chooseLanguage(text: String, confidences: Map<String, Float>, previous: Language): Language {
    if (text.count(Char::isLetter) < MIN_LETTERS) return previous
    val best = Language.entries.maxBy { confidences[it.code] ?: 0f }
    if ((confidences[best.code] ?: 0f) < MIN_CONFIDENCE) return previous
    return if (best == Language.ENGLISH && !hasEnglishWord(text)) previous else best
}

private fun hasEnglishWord(text: String): Boolean =
    text.lowercase().split(NOT_LETTERS).any { it in ENGLISH_WORDS }

private val NOT_LETTERS = Regex("""[^\p{L}]+""")

// Only words that are neither French nor German: not "in", "on", "an", "was", "or" or "but".
private val ENGLISH_WORDS = setOf(
    "the", "and", "of", "to", "is", "are", "you", "your", "for", "with", "this", "that", "these", "we", "our",
    "it", "be", "been", "by", "from", "have", "has", "not", "will", "can", "please", "at", "before", "after",
    "do", "does", "when", "which", "they", "their", "she", "his", "her", "would", "should",
)

private const val MIN_LETTERS = 15
private const val MIN_CONFIDENCE = 0.6f
