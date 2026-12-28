package app.lisette.text

/**
 * Splits a paragraph into sentences without changing any word. When in doubt it does not
 * split: a longer sentence sounds fine, whereas a pause after "Dr." does not.
 */
fun splitSentences(paragraph: String): List<String> {
    val text = paragraph.replace(WHITESPACE, " ").trim()
    return sentenceRanges(text).map(text::substring)
}

/** Same, as ranges of [text], which must have single spaces only. */
fun sentenceRanges(text: String): List<IntRange> {
    val ends = mutableListOf<Int>()
    var start = 0
    for (match in BOUNDARY.findAll(text)) {
        if (match.groupValues[1] == "." && endsWithAbbreviation(text.substring(start, match.range.first))) continue
        start = match.range.last + 1
        ends += start
    }
    ends += text.length
    return (listOf(0) + ends).zipWithNext { from, to -> trimmed(text, from, to) }
        .filter { !it.isEmpty() }
        .flatMap { cutAtSpaces(text, it) }
}

private fun trimmed(text: String, from: Int, to: Int): IntRange {
    var first = from
    var last = to - 1
    while (first <= last && text[first] == ' ') first++
    while (last >= first && text[last] == ' ') last--
    return first..last
}

private fun cutAtSpaces(text: String, range: IntRange): List<IntRange> {
    val pieces = mutableListOf<IntRange>()
    var first = range.first
    while (range.last - first + 1 > MAX_LENGTH) {
        val space = text.lastIndexOf(' ', first + MAX_LENGTH)
        val cut = if (space > first) space else first + MAX_LENGTH
        pieces += trimmed(text, first, cut)
        first = trimmed(text, cut, range.last + 1).first
    }
    return pieces + listOf(first..range.last)
}

private fun endsWithAbbreviation(beforeDot: String): Boolean {
    val word = beforeDot.takeLastWhile { it.isLetterOrDigit() || it == '.' }
    return when {
        word.isEmpty() -> false
        word.length == 1 && word[0].isLetter() -> true // M. Dupont, J. Bach, z. B.
        word.length <= 2 && word.all(Char::isDigit) -> true // 3. Januar
        '.' in word && word.substringAfterLast('.').length == 1 -> true // z.B.
        else -> word.lowercase() in ABBREVIATIONS
    }
}

private val WHITESPACE = Regex("\\s+")

// End punctuation, optional closing quote or bracket, a space, then something that can open a sentence.
private val BOUNDARY = Regex("""([.!?…]+)(?: ?[»”"’)\]])? (?=[\p{Lu}\d«„“"'‘(\[–—-])""")

private val ABBREVIATIONS = setOf(
    "mm", "mme", "mlle", "dr", "me", "st", "ste", "av", "bd", "no", "art", "chap", "fig", "vol", "env", "tél",
    "hr", "fr", "prof", "nr", "str", "bzw", "ca", "evtl", "ggf", "inkl", "vgl", "tel", "abs",
    "mr", "mrs", "ms", "jr", "sr", "vs", "approx", "dept",
)

// Far below Android's 4000-character limit per utterance, so stopping and display stay fine-grained.
private const val MAX_LENGTH = 600
