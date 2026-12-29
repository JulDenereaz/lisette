package app.lisette.reader

import app.lisette.motion.Motion
import app.lisette.reader.ReadingAction.CANCEL_CAPTURE
import app.lisette.reader.ReadingAction.CAPTURE
import app.lisette.reader.ReadingAction.SILENCE
import app.lisette.reader.ReadingState.CAPTURING
import app.lisette.reader.ReadingState.DONE
import app.lisette.reader.ReadingState.MOVING
import app.lisette.reader.ReadingState.READING
import app.lisette.reader.ReadingState.SETTLING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingStateMachineTest {
    private val machine = ReadingStateMachine()
    private val nothing = emptyList<ReadingAction>()
    private var now = 0L

    /** Feeds frames every 100 ms and returns the actions they caused. */
    private fun run(ms: Long, recent: Float = 3f, drift: Float = 3f): List<ReadingAction> =
        (0 until ms / 100).mapNotNull {
            now += 100
            machine.onFrame(now, Motion(recent, drift))
        }

    private fun slide(ms: Long) = run(ms, recent = 60f, drift = 80f)

    private fun reachReading() {
        run(1500)
        machine.onCaptureHandled(speaking = true)
        assertEquals(READING, machine.state)
    }

    @Test fun sensitivityKeepsAGapToTheStillThreshold() {
        assertEquals(ReadingConfig().moveThreshold, moveThresholdFor(DEFAULT_SENSITIVITY), 0f)
        assertEquals(listOf(55f, 50f, 45f, 40f, 35f), (1..5).map(::moveThresholdFor))
        assertTrue(moveThresholdFor(9) > 2 * ReadingConfig().stillThreshold)
    }

    @Test fun capturesOnceAfterOneStillSecond() {
        assertEquals(nothing, run(1000))
        assertEquals(SETTLING, machine.state)
        assertEquals(listOf(CAPTURE), run(300))
        assertEquals(CAPTURING, machine.state)
    }

    @Test fun neverCapturesWhileMoving() = assertEquals(nothing, slide(5000))

    @Test fun movingWhileSettlingRestartsTheDelay() {
        run(800)
        run(100, recent = 60f)
        assertEquals(MOVING, machine.state)
        assertEquals(nothing, run(1000))
    }

    @Test fun slowSlideWhileSettlingIsNoticedByDrift() {
        run(500)
        run(100, recent = 10f, drift = 50f)
        assertEquals(MOVING, machine.state)
    }

    @Test fun speechSurvivesAShortSlideAndTheNextPhoto() {
        reachReading()
        assertEquals(nothing, slide(2000))
        assertEquals(MOVING, machine.state)
        assertEquals(listOf(CAPTURE), run(2500))
        assertTrue(machine.isSpeaking)
        machine.onCaptureHandled(speaking = true)
        assertEquals(READING, machine.state)
    }

    @Test fun speechSurvivesManyShortSlides() {
        reachReading()
        repeat(10) {
            assertEquals(nothing, slide(1500))
            assertEquals(listOf(CAPTURE), run(1500))
            machine.onCaptureHandled(speaking = true)
        }
    }

    @Test fun longMovementSilencesOnce() {
        reachReading()
        assertEquals(listOf(SILENCE), slide(8000))
        assertFalse(machine.isSpeaking)
    }

    /** Hesitating without resting long enough for a photo does not extend the time. */
    @Test fun stopAndGoWithoutPhotoStillSilences() {
        reachReading()
        val actions = (1..5).flatMap { slide(600) + run(500) }
        assertEquals(listOf(SILENCE), actions)
    }

    @Test fun jitterBelowThresholdAndShortJoltsAreIgnored() {
        reachReading()
        assertEquals(nothing, run(3000, recent = 30f, drift = 35f))
        repeat(5) {
            run(200, drift = 80f)
            run(200)
        }
        assertEquals(READING, machine.state)
    }

    @Test fun focusingDuringCaptureIsToleratedButRealMovementCancels() {
        run(1200)
        assertEquals(nothing, run(500, drift = 80f))
        run(100)
        assertEquals(CAPTURING, machine.state)
        assertEquals(listOf(CANCEL_CAPTURE), run(800, recent = 60f, drift = 80f))
        assertEquals(MOVING, machine.state)
    }

    @Test fun holdingStillNeverCapturesAgain() {
        reachReading()
        assertEquals(nothing, run(60_000))
        machine.onSpeechEnded()
        assertEquals(nothing, run(600_000))
        assertEquals(DONE, machine.state)
    }

    @Test fun readsNextPositionAfterMoving() {
        reachReading()
        machine.onSpeechEnded()
        assertEquals(nothing, slide(6000))
        assertEquals(listOf(CAPTURE), run(1500))
    }

    @Test fun speechEndingDuringSlideOrPhotoDoesNotDisturbThem() {
        reachReading()
        slide(1000)
        machine.onSpeechEnded()
        assertEquals(MOVING, machine.state)
        assertEquals(listOf(CAPTURE), run(1500))
        machine.onSpeechEnded()
        assertEquals(CAPTURING, machine.state)
    }

    @Test fun lateCaptureResultAfterMovementIsIgnored() {
        run(1200)
        slide(900)
        machine.onCaptureHandled(speaking = true)
        assertEquals(MOVING, machine.state)
        assertFalse(machine.isSpeaking)
    }

    @Test fun aTouchMayShakeTheStand() {
        reachReading()
        machine.onTouch(now)
        assertEquals(nothing, run(800, recent = 60f, drift = 80f))
        run(500)
        assertEquals(READING, machine.state)
    }

    @Test fun movingOnAfterATouchStillCounts() {
        reachReading()
        machine.onTouch(now)
        assertEquals(listOf(SILENCE), slide(6000))
    }

    @Test fun repeatingAFinishedTextIsReadingAgain() {
        reachReading()
        machine.onSpeechEnded()
        machine.onRepeat(now)
        assertEquals(READING, machine.state)
        assertEquals(listOf(SILENCE), slide(8000))
    }

    @Test fun repeatingWhileMovingEndsLikeAnySpeech() {
        reachReading()
        machine.onSpeechEnded()
        slide(1000)
        machine.onRepeat(now)
        assertEquals(nothing, slide(2500))
        assertEquals(listOf(SILENCE), slide(1000))
    }

    @Test fun captureWithNothingToSayWaitsForMovement() {
        run(1200)
        machine.onCaptureHandled(speaking = false)
        assertEquals(DONE, machine.state)
    }
}
