package com.autoytradio.app.domain

class SkipButtonDetector(private val doubleTapWindowMs: Long = 900L) {

    enum class Action { SINGLE_TAP, DOUBLE_TAP }

    private var lastTapMs: Long = -1L

    fun onTap(nowMs: Long): Action {
        val prev = lastTapMs
        return if (prev >= 0L && (nowMs - prev) in 0L..doubleTapWindowMs) {
            lastTapMs = -1L
            Action.DOUBLE_TAP
        } else {
            lastTapMs = nowMs
            Action.SINGLE_TAP
        }
    }

    fun reset() {
        lastTapMs = -1L
    }
}
