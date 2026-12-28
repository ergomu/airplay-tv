package io.github.besliky.airplaytv.ui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.besliky.airplaytv.Log
import io.github.besliky.airplaytv.Log.Category.DECODER
import io.github.besliky.airplaytv.core.NativeBridge

/**
 * Conservative watchdog for a decoder-output stall.
 *
 * This does not claim to detect every visually black frame: native rendered counters
 * indicate buffers released for presentation, not confirmed photons on the panel.
 * It only attempts a surface rebind when encoded input continues but rendered output
 * stops advancing for a sustained interval.
 */
internal class PlaybackRecovery(
    private val isActive: () -> Boolean,
    private val recover: () -> Boolean,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val stats = LongArray(STATS_SIZE)
    private var running = false
    private var wasActive = false
    private var previousInput = 0L
    private var previousRendered = 0L
    private var previousSampleAt = 0L
    private var stalledMs = 0L
    private var attempts = 0
    private var lastAttemptAt = 0L

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val now = SystemClock.elapsedRealtime()
            if (!NativeBridge.loaded) {
                schedule()
                return
            }
            NativeBridge.nativeStats(stats)
            val active = isActive()
            if (active && !wasActive) {
                attempts = 0
                stalledMs = 0L
                previousInput = stats[INPUT_FRAMES]
                previousRendered = stats[RENDERED_FRAMES]
            }
            wasActive = active
            val elapsed = if (previousSampleAt == 0L) SAMPLE_MS else (now - previousSampleAt).coerceAtLeast(1L)
            previousSampleAt = now

            if (active) {
                val input = stats[INPUT_FRAMES]
                val rendered = stats[RENDERED_FRAMES]
                val inputAdvanced = input > previousInput
                val renderedAdvanced = rendered > previousRendered

                if (inputAdvanced && !renderedAdvanced) {
                    stalledMs += elapsed
                } else {
                    stalledMs = 0L
                }

                if (stalledMs >= STALL_THRESHOLD_MS && attempts < MAX_ATTEMPTS &&
                    now - lastAttemptAt >= RECOVERY_COOLDOWN_MS
                ) {
                    if (recover()) {
                        attempts++
                        lastAttemptAt = now
                        Log.w(DECODER, "surface recovery attempt $attempts/$MAX_ATTEMPTS after ${stalledMs}ms output stall")
                    } else {
                        Log.w(DECODER, "surface recovery unavailable; no active display surface")
                    }
                    stalledMs = 0L
                }

                previousInput = input
                previousRendered = rendered
            } else {
                stalledMs = 0L
                previousInput = stats[INPUT_FRAMES]
                previousRendered = stats[RENDERED_FRAMES]
            }
            schedule()
        }
    }

    fun start() {
        stop()
        running = true
        wasActive = false
        attempts = 0
        stalledMs = 0L
        previousSampleAt = 0L
        handler.post(tick)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tick)
        wasActive = false
        stalledMs = 0L
        previousSampleAt = 0L
    }

    private fun schedule() {
        if (running) handler.postDelayed(tick, SAMPLE_MS)
    }

    private companion object {
        const val STATS_SIZE = 25
        const val INPUT_FRAMES = 0
        const val RENDERED_FRAMES = 4
        const val SAMPLE_MS = 1_000L
        const val STALL_THRESHOLD_MS = 2_500L
        const val RECOVERY_COOLDOWN_MS = 15_000L
        const val MAX_ATTEMPTS = 2
    }
}
