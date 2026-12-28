package app.lisette.text

/**
 * The part of a sentence to show while the word at [position] is spoken, so that long sentences
 * can stay in very large print. Parts are fixed: the text only changes when a part is finished.
 */
fun displayPart(sentence: String, position: Int, maxLength: Int = 70): String {
    var start = 0
    while (sentence.length - start > maxLength) {
        val space = sentence.lastIndexOf(' ', start + maxLength)
        val end = if (space > start) space else start + maxLength
        if (position < end) return sentence.substring(start, end)
        start = if (space > start) end + 1 else end
    }
    return sentence.substring(start)
}
