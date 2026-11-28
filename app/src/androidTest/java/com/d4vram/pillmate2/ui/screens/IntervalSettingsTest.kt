package com.d4vram.pillmate2.ui.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.d4vram.pillmate2.R
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class IntervalSettingsTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun saveDisabledWhenIntervalOnAndZero() {
        assertFalse(isIntervalConfigValid(enabled = true, hours = "0", minutes = "0"))
        assertFalse(isIntervalConfigValid(enabled = true, hours = "", minutes = ""))
        assertTrue(isIntervalConfigValid(enabled = true, hours = "0", minutes = "1"))
        assertTrue(isIntervalConfigValid(enabled = false, hours = "0", minutes = "0"))

        compose.setContent {
            MaterialTheme {
                IntervalSettingsSection(
                    enabled = true, onEnabledChange = {},
                    hours = "0", onHoursChange = {},
                    minutes = "0", onMinutesChange = {},
                    alarmMode = false, onAlarmModeChange = {},
                    fullScreenAllowed = true, onOpenFullScreenSettings = {}
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.interval_minutes_required)).assertIsDisplayed()
    }
}
