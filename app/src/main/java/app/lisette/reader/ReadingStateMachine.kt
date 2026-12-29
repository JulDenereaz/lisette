package app.lisette.reader

import app.lisette.motion.Motion

enum class ReadingState { MOVING, SETTLING, CAPTURING, READING, DONE }

enum class ReadingAction { CAPTURE, CANCEL_CAPTURE, SILENCE }

/** Thresholds are on the [Motion] scale. Two of them, far apart, give the hysteresis. */
data class ReadingConfig(
    /** How long the stand must rest before the photo. */
    val stillnessMs: Long = 1_000,
    /** Below this the stand counts as resting. */
    val stillThreshold: Float = 15f,
    /** Above this, compared with the resting picture, it counts as moved. */
    val moveThreshold: Float = 45f,
    /** Movement must last this long to count, so a brief jolt or shadow does not. */
    val confirmMs: Long = 200,
    /** Same during the photo, where focusing briefly disturbs the picture. */
    val confirmWhileCapturingMs: Long = 600,
    /** Speech survives a slide that comes to rest within this time. */
    val keepSpeakingMs: Long = 3_000,
    /** Pressing the screen shakes the stand: movement right after a touch does not count. */
    val touchGraceMs: Long = 1_000,
)

const val DEFAULT_SENSITIVITY = 3

/** Movement threshold for a sensitivity from 1 (dull) to 5 (nervous). */
fun moveThresholdFor(sensitivity: Int): Float =
    ReadingConfig().moveThreshold - 5f * (sensitivity.coerceIn(1, 5) - DEFAULT_SENSITIVITY)

/**
 * Decides when to photograph and when to fall silent. Each resting position is photographed once:
 * only a real movement leaves [ReadingState.READING] or [ReadingState.DONE].
 *
 * Speech goes on while the stand slides, so [isSpeaking] can be true in every state but DONE. The
 * next photo then tells whether it is still the same text.
 */
class ReadingStateMachine(private val config: ReadingConfig = ReadingConfig()) {
    var state = ReadingState.MOVING
        private set
    var isSpeaking = false
        private set

    private var settledAt = 0L
    private var movingSince: Long? = null

    private var touchedAt: Long? = null

    /** When the stand left the position of the last completed photo. */
    private var leftAt: Long? = null

    fun onFrame(timeMs: Long, motion: Motion): ReadingAction? {
        when (state) {
            ReadingState.MOVING -> when {
                isSpeaking && timeMs - (leftAt ?: timeMs) >= config.keepSpeakingMs -> {
                    isSpeaking = false
                    return ReadingAction.SILENCE
                }
                motion.recent < config.stillThreshold -> {
                    state = ReadingState.SETTLING
                    settledAt = timeMs
                }
            }
            ReadingState.SETTLING -> when {
                maxOf(motion.recent, motion.drift) > config.moveThreshold -> state = ReadingState.MOVING
                timeMs - settledAt >= config.stillnessMs -> {
                    state = ReadingState.CAPTURING
                    movingSince = null
                    return ReadingAction.CAPTURE
                }
            }
            ReadingState.CAPTURING -> if (hasMoved(timeMs, motion, config.confirmWhileCapturingMs)) {
                state = ReadingState.MOVING
                return ReadingAction.CANCEL_CAPTURE
            }
            ReadingState.READING, ReadingState.DONE -> if (hasMoved(timeMs, motion, config.confirmMs)) {
                state = ReadingState.MOVING
                leftAt = timeMs
            }
        }
        return null
    }

    /** The photo has been dealt with; [speaking] tells whether anything is being said now. */
    fun onCaptureHandled(speaking: Boolean) {
        if (state != ReadingState.CAPTURING) return
        isSpeaking = speaking
        leftAt = null
        movingSince = null
        state = if (speaking) ReadingState.READING else ReadingState.DONE
    }

    fun onSpeechEnded() {
        isSpeaking = false
        if (state == ReadingState.READING) state = ReadingState.DONE
    }

    /** A finished text is being said again. */
    fun onRepeat(timeMs: Long) {
        isSpeaking = true
        when (state) {
            ReadingState.DONE -> state = ReadingState.READING
            ReadingState.MOVING, ReadingState.SETTLING -> leftAt = timeMs
            else -> Unit
        }
    }

    fun onTouch(timeMs: Long) {
        touchedAt = timeMs
    }

    private fun hasMoved(timeMs: Long, motion: Motion, neededMs: Long): Boolean {
        val shaken = touchedAt?.let { timeMs - it < config.touchGraceMs } ?: false
        if (shaken || motion.drift <= config.moveThreshold) {
            movingSince = null
            return false
        }
        val since = movingSince ?: timeMs.also { movingSince = it }
        return timeMs - since >= neededMs
    }
}
