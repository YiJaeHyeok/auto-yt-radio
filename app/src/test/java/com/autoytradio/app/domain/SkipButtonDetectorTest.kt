package com.autoytradio.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SkipButtonDetectorTest {

    @Test
    fun `detects single tap when spaced apart`() {
        val detector = SkipButtonDetector(doubleTapWindowMs = 900L)
        assertEquals(SkipButtonDetector.Action.SINGLE_TAP, detector.onTap(1000L))
        assertEquals(SkipButtonDetector.Action.SINGLE_TAP, detector.onTap(2500L))
    }

    @Test
    fun `detects double tap within 900ms window and resets afterwards`() {
        val detector = SkipButtonDetector(doubleTapWindowMs = 900L)
        assertEquals(SkipButtonDetector.Action.SINGLE_TAP, detector.onTap(1000L))
        assertEquals(SkipButtonDetector.Action.DOUBLE_TAP, detector.onTap(1600L))
        assertEquals(SkipButtonDetector.Action.SINGLE_TAP, detector.onTap(1900L))
    }

    @Test
    fun `handles exact boundary 900ms as double tap`() {
        val detector = SkipButtonDetector(doubleTapWindowMs = 900L)
        assertEquals(SkipButtonDetector.Action.SINGLE_TAP, detector.onTap(1000L))
        assertEquals(SkipButtonDetector.Action.DOUBLE_TAP, detector.onTap(1900L))
    }
}
