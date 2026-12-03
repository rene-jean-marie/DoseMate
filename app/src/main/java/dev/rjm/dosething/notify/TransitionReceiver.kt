package dev.rjm.dosething.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Window opened or closed: refresh the countdown and book the next transition. */
class TransitionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ClockService.nudge(context)
    }
}
