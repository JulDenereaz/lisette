package app.lisette.text

/**
 * Text as it should be sent to the voice. Google's voices spell unknown capitalised words letter
 * by letter ("LUMIGRAVO") but pronounce them when written "Lumigravo". Words and acronyms they
 * know sound the same either way. The words themselves never change, only their capitals, and the
 * length stays the same.
 */
fun forSpeech(text: String): String =
    CAPITALS.replace(text) { match ->
        val word = match.value
        if (word.any { it in VOWELS }) word.take(1) + word.drop(1).map(Char::lowercaseChar).joinToString("") else word
    }

// Shorter ones are mostly acronyms (AVS, TVA, CHF). Mixed codes such as "ABCD12" are left alone.
private val CAPITALS = Regex("""(?<![\p{L}\d])\p{Lu}{4,}(?![\p{L}\d])""")
private const val VOWELS = "AEIOUYÀÂÄÆÉÈÊËÎÏÔÖŒÙÛÜŸ"
