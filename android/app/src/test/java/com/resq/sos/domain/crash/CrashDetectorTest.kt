package com.resq.sos.domain.crash

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashDetectorTest {

    private val g = 9.80665

    /** Feeds a synthetic signal and returns the first suggestion produced. */
    private fun feed(
        detector: CrashDetector,
        startMs: Long,
        durationMs: Long,
        stepMs: Long,
        sample: (Long) -> DoubleArray,
    ): CrashDetector.Suggestion? {
        var time = startMs
        var suggestion: CrashDetector.Suggestion? = null
        while (time < startMs + durationMs) {
            val v = sample(time)
            val result = detector.onSample(v[0], v[1], v[2], v[3], v[4], v[5], time)
            if (result != null && suggestion == null) suggestion = result
            time += stepMs
        }
        return suggestion
    }

    private fun rest(detector: CrashDetector, from: Long, ms: Long) =
        feed(detector, from, ms, 20) { doubleArrayOf(0.0, 0.0, g, 0.0, 0.0, 0.0) }

    @Test
    fun `free fall then impact then stillness triggers a crash`() {
        val detector = CrashDetector()

        rest(detector, 0, 2_000)
        feed(detector, 2_000, 300, 20) { doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0) } // free fall
        feed(detector, 2_300, 40, 10) { doubleArrayOf(0.0, 0.0, 40.0, 5.0, 0.0, 0.0) } // impact
        val suggestion = rest(detector, 2_340, 2_000)

        assertNotNull("a crash signature should be detected", suggestion)
        assertTrue("confidence should be dispatch-worthy", suggestion!!.confidence >= 0.55)
        assertTrue("free fall should be recorded", suggestion.freeFall)
        assertTrue("peak impact should be above threshold", suggestion.peakImpactG >= 2.7)
    }

    @Test
    fun `walking motion never triggers`() {
        val detector = CrashDetector()
        val suggestion = feed(detector, 0, 8_000, 20) { t ->
            val swing = Math.sin(t / 400.0) * 2.0
            doubleArrayOf(swing, 0.0, g, 0.1, 0.0, 0.0)
        }
        assertNull(suggestion)
    }

    @Test
    fun `impact followed by continued motion is not a crash`() {
        val detector = CrashDetector()
        rest(detector, 0, 1_500)
        feed(detector, 1_500, 40, 10) { doubleArrayOf(0.0, 0.0, 40.0, 4.0, 0.0, 0.0) }
        val suggestion = feed(detector, 1_540, 6_000, 20) { t ->
            val shake = Math.sin(t / 100.0) * 6.0 // keeps the device "moving"
            doubleArrayOf(shake, 0.0, g, 1.0, 0.0, 0.0)
        }
        assertNull("no quiet period means the phone was not left lying still", suggestion)
    }

    @Test
    fun `impact below the sensitivity threshold is ignored`() {
        val detector = CrashDetector()
        rest(detector, 0, 1_000)
        feed(detector, 1_000, 40, 10) { doubleArrayOf(0.0, 0.0, 18.0, 1.0, 0.0, 0.0) } // ~1.8 g
        val suggestion = rest(detector, 1_040, 2_000)
        assertNull(suggestion)
    }

    @Test
    fun `cooldown prevents duplicate alerts`() {
        val detector = CrashDetector()

        fun crash(at: Long): CrashDetector.Suggestion? {
            rest(detector, at, 800)
            feed(detector, at + 800, 300, 20) { doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0) }
            feed(detector, at + 1_100, 40, 10) { doubleArrayOf(0.0, 0.0, 40.0, 5.0, 0.0, 0.0) }
            return rest(detector, at + 1_140, 2_000)
        }

        val first = crash(0)
        val second = crash(20_000)

        assertNotNull(first)
        assertNull("second crash inside the cooldown window must not fire", second)
    }

    @Test
    fun `road speed raises confidence`() {
        val calm = CrashDetector()
        rest(calm, 0, 2_000)
        feed(calm, 2_000, 300, 20) { doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0) }
        feed(calm, 2_300, 40, 10) { doubleArrayOf(0.0, 0.0, 32.0, 3.0, 0.0, 0.0) }
        val slow = rest(calm, 2_340, 2_000)

        val moving = CrashDetector().apply { speedKmh = 55.0 }
        rest(moving, 0, 2_000)
        feed(moving, 2_000, 300, 20) { doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0) }
        feed(moving, 2_300, 40, 10) { doubleArrayOf(0.0, 0.0, 32.0, 3.0, 0.0, 0.0) }
        val fast = rest(moving, 2_340, 2_000)

        assertNotNull(slow)
        assertNotNull(fast)
        assertTrue(fast!!.confidence > slow!!.confidence)
    }
}
