package com.d4vram.pillmate2.notifications.alarm

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.d4vram.pillmate2.R
import com.d4vram.pillmate2.data.createMedicationRepository
import com.d4vram.pillmate2.data.local.PillMateDatabase
import com.d4vram.pillmate2.data.local.dosesFor
import com.d4vram.pillmate2.data.local.toDomain
import com.d4vram.pillmate2.model.Medication
import com.d4vram.pillmate2.ui.screens.DoseQuantityField
import com.d4vram.pillmate2.ui.theme.PillMateTheme
import com.d4vram.pillmate2.utils.IntervalTimer
import com.d4vram.pillmate2.utils.formatQuantity
import com.d4vram.pillmate2.utils.parseQuantity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

/** Full-screen alarm over the lock screen: live stopwatch, amount, Taken / Snooze / Dismiss. */
class AlarmActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_MEDICATION_ID = "medication_id"
        private var showing: WeakReference<Activity>? = null

        fun intent(context: Context, medicationId: String): Intent =
            Intent(context, AlarmActivity::class.java)
                .putExtra(EXTRA_MEDICATION_ID, medicationId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)

        fun finishIfShowing() {
            showing?.get()?.finish()
            showing = null
        }
    }

    private val medicationIdState = mutableStateOf<String?>(null)

    /** A second alarm medication re-targets this (singleInstance) activity instead of being ignored. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_MEDICATION_ID)?.let { medicationIdState.value = it }
    }

    private data class AlarmState(val medication: Medication, val lastDoseMillis: Long?, val defaultQuantity: Double)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showing = WeakReference(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (intent.getStringExtra(EXTRA_MEDICATION_ID) == null) return finish()
        medicationIdState.value = intent.getStringExtra(EXTRA_MEDICATION_ID)
        val repository = createMedicationRepository(applicationContext)

        setContent {
            PillMateTheme {
                val medicationId = medicationIdState.value ?: return@PillMateTheme
                var state by remember(medicationId) { mutableStateOf<AlarmState?>(null) }
                LaunchedEffect(medicationId) {
                    state = withContext(Dispatchers.IO) { load(medicationId) }
                    if (state == null) finish()
                }
                state?.let { s ->
                    AlarmScreen(
                        state = s,
                        onTaken = { quantity ->
                            repository.takeMedication(medicationId, quantity, customTimestamp = null)
                            AlarmRingService.stop(applicationContext)
                            finish()
                        },
                        onSnooze = {
                            AlarmRingService.actionIntent(this, AlarmRingService.ACTION_SNOOZE, medicationId).send()
                            finish()
                        },
                        onDismiss = { dismiss() }
                    )
                }
            }
        }
    }

    private fun dismiss() {
        AlarmRingService.stop(applicationContext)
        finish()
    }

    override fun onDestroy() {
        if (showing?.get() === this) showing = null
        super.onDestroy()
    }

    private suspend fun load(medicationId: String): AlarmState? {
        val db = PillMateDatabase.getInstance(applicationContext)
        val medication = db.medicationDao().getMedicationById(medicationId)?.toDomain() ?: return null
        val doses = db.historyDao().getAllHistory().dosesFor(medication)
        return AlarmState(
            medication = medication,
            lastDoseMillis = IntervalTimer.latestDoseAt(doses, medication.intervalStartedAt)?.atMillis,
            defaultQuantity = IntervalTimer.defaultQuantity(true, doses)
        )
    }

    @Composable
    private fun AlarmScreen(
        state: AlarmState,
        onTaken: (Double) -> Unit,
        onSnooze: () -> Unit,
        onDismiss: () -> Unit
    ) {
        BackHandler(onBack = onDismiss)
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1_000)
            }
        }
        var quantityText by remember { mutableStateOf(formatQuantity(state.defaultQuantity)) }
        val quantity = parseQuantity(quantityText)
        val medication = state.medication

        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically)
            ) {
                Text(medication.emoji, style = MaterialTheme.typography.displayLarge)
                Text(medication.name, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                state.lastDoseMillis?.let { last ->
                    Text(
                        text = stopwatchText(now - last, medication.intervalMinutes),
                        style = MaterialTheme.typography.displaySmall,
                        textAlign = TextAlign.Center
                    )
                }
                DoseQuantityField(
                    text = quantityText,
                    onTextChange = { quantityText = it },
                    enabled = true,
                    textStyle = MaterialTheme.typography.headlineSmall
                )
                Button(
                    onClick = { quantity?.let(onTaken) },
                    enabled = quantity != null,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.alarm_taken)) }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onSnooze, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.alarm_snooze))
                    }
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.alarm_dismiss))
                    }
                }
            }
        }
    }

    @Composable
    private fun stopwatchText(elapsed: Long, intervalMinutes: Int?): String {
        val base = IntervalTimer.formatDuration(elapsed)
        val over = intervalMinutes?.let { elapsed - it * 60_000L }?.takeIf { it >= 60_000L } ?: return base
        return base + " · " + stringResource(R.string.interval_over, IntervalTimer.formatDuration(over))
    }
}
