package app.lisette.text

/**
 * Remembers the rows read last, to recognise them after the stand has moved a little. Skipping
 * unread text is worse than repeating some, so weak evidence counts as no overlap.
 */
class ReadingMemory(private val expiryMs: Long = 30_000) {
    private var remembered = emptyList<String>()
    private var rememberedAt = 0L

    /** [rows] are the rows of the latest window that have been read. Nothing read changes nothing. */
    fun remember(rows: List<String>, nowMs: Long) {
        if (rows.isEmpty()) return
        remembered = rows
        rememberedAt = nowMs
    }

    /** Indexes of the [rows] that were already read, recently or, with [evenLongAgo], at any time. */
    fun findRead(rows: List<String>, nowMs: Long, evenLongAgo: Boolean = false): Set<Int> {
        if (remembered.isEmpty() || !evenLongAgo && nowMs - rememberedAt > expiryMs) return emptySet()
        return findOverlap(rows, remembered)
    }
}

/** Indexes of the [rows] that also appear, in sequence, among the [known] rows. */
fun findOverlap(rows: List<String>, known: List<String>): Set<Int> {
    val new = rows.map(::normalise)
    val old = known.map(::normalise)
    val pairs = align(new, old)
    val matches = pairs.filter { (n, m) -> isSimilar(new[n], old[m]) }
    if (matches.sumOf { (n, _) -> new[n].length } < MIN_MATCHED_LETTERS) return emptySet()
    val (firstNew, firstOld) = pairs.first()
    // Misread rows above the match are old too, if the known rows reach that far up.
    val above = if (firstNew <= firstOld) (0 until firstNew).toSet() else emptySet()
    return above + pairs.map { it.first }
}

/**
 * Whether [reading] holds text after the rows now [pointed] at, or with [anywhere] also before
 * them, so that it would say more than was asked for.
 */
fun readsMoreThan(pointed: List<String>, reading: List<String>, anywhere: Boolean): Boolean {
    val wanted = findOverlap(reading, pointed)
    if (wanted.isEmpty()) return true
    return wanted.max() < reading.lastIndex || anywhere && wanted.min() > 0
}

/** Best local alignment (Smith-Waterman) of rows, as pairs of indexes in both lists. */
private fun align(new: List<String>, old: List<String>): List<Pair<Int, Int>> {
    val score = Array(new.size + 1) { IntArray(old.size + 1) }
    var best = 0 to 0
    for (n in 1..new.size) for (m in 1..old.size) {
        val pair = if (isSimilar(new[n - 1], old[m - 1])) MATCH else MISMATCH
        score[n][m] = maxOf(0, score[n - 1][m - 1] + pair, maxOf(score[n - 1][m], score[n][m - 1]) + GAP)
        if (score[n][m] > score[best.first][best.second]) best = n to m
    }
    var (n, m) = best
    val pairs = mutableListOf<Pair<Int, Int>>()
    while (n > 0 && m > 0 && score[n][m] > 0) {
        val pair = if (isSimilar(new[n - 1], old[m - 1])) MATCH else MISMATCH
        when (score[n][m]) {
            score[n - 1][m - 1] + pair -> { n--; m--; pairs += n to m }
            score[n - 1][m] + GAP -> n--
            else -> m--
        }
    }
    return pairs.reversed()
}

private fun normalise(row: String) = row.lowercase().filter { it.isLetterOrDigit() }

/** Tolerates a few misread letters. Differing digits always count: amounts and dates matter. */
private fun isSimilar(a: String, b: String): Boolean {
    if (a == b) return a.isNotEmpty()
    val longest = maxOf(a.length, b.length)
    if (longest < 5 || a.filter(Char::isDigit) != b.filter(Char::isDigit)) return false
    return editDistance(a, b) <= longest * 0.25
}

private fun editDistance(a: String, b: String): Int {
    var previous = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val current = IntArray(b.length + 1)
        current[0] = i
        for (j in 1..b.length) {
            val change = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(change, previous[j] + 1, current[j - 1] + 1)
        }
        previous = current
    }
    return previous[b.length]
}

private const val MATCH = 2
private const val MISMATCH = -1
private const val GAP = -1
private const val MIN_MATCHED_LETTERS = 12
