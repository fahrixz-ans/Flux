package com.fantrative.am2dpc.fns.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackClockMathTest {

    @Test
    fun `stepDelta stops cleanly at project end and clamps bounds`() {
        val (mid, endMid) = PlaybackClockMath.stepDelta(currentMs = 900L, deltaMs = 200L, durationMs = 2000L)
        assertEquals(1100L, mid)
        assertFalse(endMid)

        val (atEnd, reachedEnd) = PlaybackClockMath.stepDelta(currentMs = 1900L, deltaMs = 350L, durationMs = 2000L)
        assertEquals(2000L, atEnd)
        assertTrue(reachedEnd)

        assertEquals(0L, PlaybackClockMath.clampPosition(-150L, 2000L))
        assertEquals(2000L, PlaybackClockMath.clampPosition(3500L, 2000L))
    }

    @Test
    fun `resolveSyncedPosition snaps to audio clock when drift exceeds threshold`() {
        // Minor 20ms jitter stays smooth on visual clock
        assertEquals(
            1020L,
            PlaybackClockMath.resolveSyncedPosition(visualClockMs = 1020L, audioClockMs = 1000L, durationMs = 5000L)
        )
        // Large 120ms drift snaps to audio hardware head
        assertEquals(
            1000L,
            PlaybackClockMath.resolveSyncedPosition(visualClockMs = 1120L, audioClockMs = 1000L, durationMs = 5000L)
        )
        // Null audio clock stays on visual clock
        assertEquals(
            1500L,
            PlaybackClockMath.resolveSyncedPosition(visualClockMs = 1500L, audioClockMs = null, durationMs = 5000L)
        )
    }
}
