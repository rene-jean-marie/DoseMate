package com.d4vram.pillmate2.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Fires when an interval timer is due. Filled in by the due-notification task. */
class IntervalDueReceiver : BroadcastReceiver() {

    companion object {
        const val EXTRA_MEDICATION_ID = "medication_id"
    }

    override fun onReceive(context: Context, intent: Intent) = Unit
}
