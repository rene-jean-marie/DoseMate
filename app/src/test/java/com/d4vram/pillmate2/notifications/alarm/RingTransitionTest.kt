package com.d4vram.pillmate2.notifications.alarm

import org.junit.Assert.assertEquals
import org.junit.Test

class RingTransitionTest {
    @Test fun nothingRingingStartsFresh() {
        assertEquals(RingTransition.StartFresh, ringTransition(null, "b"))
    }

    @Test fun sameMedicationIsRefresh() {
        assertEquals(RingTransition.Refresh, ringTransition("a", "a"))
    }

    @Test fun otherMedicationParksPreviousOne() {
        assertEquals(RingTransition.SwitchFrom("a"), ringTransition("a", "b"))
    }
}
