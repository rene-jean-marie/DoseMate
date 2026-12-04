package dev.rjm.dosething.log

import android.os.SystemClock

/**
 * Double-press detection shared by the media session and the media button receiver: two presses
 * inside 800ms, and the second is the one that logs.
 */
object MediaButtons {

    private const val WINDOW_MS = 800L

    @Volatile
    private var lastPress = 0L

    /** True when this press completes a double press. */
    fun press(now: Long = SystemClock.uptimeMillis()): Boolean {
        if (now - lastPress < WINDOW_MS) {
            lastPress = 0L
            return true
        }
        lastPress = now
        return false
    }
}
