package com.resq.sos.domain.crash

import kotlin.math.max
import kotlin.math.sqrt

/**
 * Crash detection from raw accelerometer + gyroscope samples.
 *
 * The signature of a vehicle crash is a sequence, not a single spike:
 *
 *     free fall (or a violent jolt) → high-g impact → sustained stillness
 *
 * Bystanders pick the phone up within a second or two, so "stillness" means the
 * *device* stops moving, not the person. Requiring stillness is what separates a
 * real collision from dropping the phone on a table or shaking it deliberately.
 *
 * Pure Kotlin on purpose: unit-tested without an emulator (see CrashDetectorTest).
 */
class CrashDetector(
    private val impactThresholdG: Double = 2.7,
    private val rotationThreshold: Double = 2.5,
    private val stillnessThresholdG: Double = 0.32,
    private val stillDurationMs: Long = 1_000,
    private val settleWindowMs: Long = 4_000,
    private val freeFallThresholdG: Double = 0.35,
    private val freeFallLookBackMs: Long = 1_500,
    private val cooldownMs: Long = 60_000,
) {

    data class Suggestion(
        val confidence: Double,
        val peakImpactG: Double,
        val peakRotation: Double,
        val freeFall: Boolean,
        val speedKmh: Double?,
        val atMs: Long,
    )

    /** Optional speed from the last known GPS fix — raises confidence at road speed. */
    @Volatile
    var speedKmh: Double? = null

    private val gravity = DoubleArray(3)
    private var gravityReady = false

    private var pending = false
    private var impactAt = 0L
    private var peakImpactG = 0.0
    private var peakRotation = 0.0
    private var freeFallAt = 0L
    private var stillSince = 0L
    private var lastTriggerAt = Long.MIN_VALUE / 4

    fun reset() {
        pending = false
        impactAt = 0L
        peakImpactG = 0.0
        peakRotation = 0.0
        stillSince = 0L
        gravityReady = false
    }

    /**
     * Feed one sensor sample. [atMs] must be monotonic (SystemClock.elapsedRealtime).
     * Returns a [Suggestion] only when the full crash signature has been observed.
     */
    fun onSample(
        ax: Double,
        ay: Double,
        az: Double,
        gx: Double,
        gy: Double,
        gz: Double,
        atMs: Long,
    ): Suggestion? {
        if (!gravityReady) {
            gravity[0] = ax
            gravity[1] = ay
            gravity[2] = az
            gravityReady = true
        }

        // Low-pass filter estimates gravity so we can isolate linear acceleration.
        val alpha = 0.9
        gravity[0] = alpha * gravity[0] + (1 - alpha) * ax
        gravity[1] = alpha * gravity[1] + (1 - alpha) * ay
        gravity[2] = alpha * gravity[2] + (1 - alpha) * az

        val lx = ax - gravity[0]
        val ly = ay - gravity[1]
        val lz = az - gravity[2]
        val magnitudeG = sqrt(lx * lx + ly * ly + lz * lz) / GRAVITY
        val totalG = sqrt(ax * ax + ay * ay + az * az) / GRAVITY
        val rotation = sqrt(gx * gx + gy * gy + gz * gz)

        if (totalG < freeFallThresholdG) freeFallAt = atMs

        // 1. impact spike
        if (magnitudeG >= impactThresholdG) {
            if (!pending) {
                pending = true
                impactAt = atMs
                peakImpactG = magnitudeG
                peakRotation = rotation
                stillSince = 0L
            } else {
                peakImpactG = max(peakImpactG, magnitudeG)
                peakRotation = max(peakRotation, rotation)
            }
            return null
        }

        if (!pending) return null

        // 2. post-impact stillness
        if (magnitudeG <= stillnessThresholdG) {
            if (stillSince == 0L) stillSince = atMs
            if (atMs - stillSince >= stillDurationMs) {
                pending = false
                val suggestion = evaluate(atMs)
                if (suggestion != null) {
                    lastTriggerAt = atMs
                    return suggestion
                }
            }
        } else {
            stillSince = 0L
        }

        // 3. no quiet period in time -> the device kept moving, not a crash
        if (atMs - impactAt > settleWindowMs) {
            pending = false
            peakImpactG = 0.0
            peakRotation = 0.0
            stillSince = 0L
        }
        return null
    }

    private fun evaluate(atMs: Long): Suggestion? {
        if (atMs - lastTriggerAt < cooldownMs) return null

        val freeFall = freeFallAt > 0 && impactAt - freeFallAt in 0..freeFallLookBackMs
        var confidence = 0.40 // impact + confirmed stillness
        confidence += ((peakImpactG - impactThresholdG) / (impactThresholdG * 2)).coerceIn(0.0, 0.20)
        if (freeFall) confidence += 0.15
        confidence += (peakRotation / (rotationThreshold * 2)).coerceIn(0.0, 1.0) * 0.15
        confidence += 0.10

        val speed = speedKmh
        if (speed != null) {
            if (speed >= 25) confidence += 0.10 else if (speed >= 10) confidence += 0.05
        }

        return Suggestion(
            confidence = confidence.coerceIn(0.0, 0.99),
            peakImpactG = peakImpactG,
            peakRotation = peakRotation,
            freeFall = freeFall,
            speedKmh = speed,
            atMs = atMs,
        )
    }

    private companion object {
        const val GRAVITY = 9.80665
    }
}
