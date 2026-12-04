package dev.rjm.dosething.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.model.formatAmount
import dev.rjm.dosething.speech.Utterance
import dev.rjm.dosething.speech.UtteranceParser
import dev.rjm.dosething.ui.theme.Panel
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Speak a dose. The platform recogniser, preferring the on-device one when it exists, so nothing
 * needs a cloud key. The transcript runs through [UtteranceParser] and lands in the same funnel as
 * every other log.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeechSheet(
    initialSubstance: Substance,
    lastAmounts: Map<Substance, Double>,
    onDismiss: () -> Unit,
    onLog: (Substance, Double, Boolean) -> Unit,
) {
    val context = LocalContext.current
    var substance by remember { mutableStateOf(initialSubstance) }
    var heard by remember { mutableStateOf<Utterance?>(null) }
    var transcript by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var permissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionGranted = granted
        if (!granted) failure = "microphone permission is needed to listen"
    }

    val recognizer = remember {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        }.getOrNull()
    }

    DisposableEffect(recognizer) {
        onDispose {
            runCatching { recognizer?.destroy() }
        }
    }

    LaunchedEffect(recognizer, permissionGranted) {
        val engine = recognizer ?: run {
            failure = "no speech recogniser on this device"
            return@LaunchedEffect
        }
        if (!permissionGranted) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return@LaunchedEffect
        }

        engine.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                listening = true
                failure = null
            }

            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                listening = false
            }

            override fun onError(error: Int) {
                listening = false
                failure = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                    -> "nothing heard — try again"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "microphone permission is needed"
                    else -> "could not listen ($error)"
                }
            }

            override fun onResults(results: Bundle?) {
                listening = false
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                transcript = text
                heard = UtteranceParser.parse(text)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let {
                    transcript = it
                    heard = UtteranceParser.parse(it)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        runCatching { engine.startListening(intent) }
            .onFailure { failure = "could not start listening" }
    }

    val parsed = heard
    if (parsed?.substance != null) substance = parsed.substance
    val lastAmount = lastAmounts[substance] ?: substance.usualDose
    val amount = parsed?.amount?.let { raw ->
        ((raw / substance.step).roundToLong().coerceAtLeast(1) * substance.step)
    } ?: lastAmount

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Panel.Panel,
        tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp),
        dragHandle = { Box(Modifier.padding(vertical = 10.dp).size(38.dp, 1.dp).background(Panel.Hairline)) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("SPEAK A DOSE", style = MaterialTheme.typography.labelMedium, color = Panel.Dim)

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Substance.ordered().forEach { option ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .border(
                                1.dp,
                                if (option == substance) Panel.Ink else Panel.Hairline,
                                RoundedCornerShape(3.dp),
                            )
                            .background(
                                if (option == substance) Panel.Ink else Color.Transparent,
                                RoundedCornerShape(3.dp),
                            )
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            option.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (option == substance) Panel.Ground else Panel.Dim,
                        )
                    }
                }
            }

            Text(
                when {
                    failure != null -> failure!!
                    listening && transcript.isBlank() -> "listening…"
                    transcript.isNotBlank() -> "\"$transcript\""
                    else -> "say \"same again\" or \"gbl one point two\""
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (failure != null) Panel.Red else Panel.Ink,
                modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            )

            Text(
                when {
                    parsed?.repeat == true && parsed.amount == null ->
                        "${substance.label} · again at ${substance.formatAmount(lastAmount)}"
                    parsed?.amount != null -> "${substance.label} · heard ${substance.formatAmount(amount)}"
                    else -> "${substance.label} · ${substance.formatAmount(amount)} (usual)"
                },
                style = MaterialTheme.typography.titleMedium,
                color = Panel.Cyan,
            )

            val heardSomething = parsed?.amount != null || parsed?.repeat == true
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TonalAction(
                    label = "LISTEN AGAIN",
                    modifier = Modifier.weight(0.9f),
                    onClick = {
                        heard = null
                        transcript = ""
                        failure = null
                        runCatching {
                            recognizer?.startListening(
                                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                                },
                            )
                        }.onFailure { failure = "could not start listening" }
                    },
                )
                PrimaryAction(
                    label = "LOG ${substance.formatAmount(amount).uppercase()}",
                    modifier = Modifier.weight(1.2f),
                    onClick = { onLog(substance, amount, parsed?.repeat == true) },
                )
            }

            Text(
                if (heardSomething) "runs on the phone's own recogniser · nothing is sent to a service"
                else "nothing heard yet · logging uses the last amount, or say an amount",
                style = MaterialTheme.typography.labelSmall,
                color = Panel.Dim,
            )
        }
    }
}

@Composable
private fun PrimaryAction(label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Panel.Green,
        contentColor = Panel.Ground,
        shape = RoundedCornerShape(3.dp),
        modifier = modifier.heightIn(min = 64.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun TonalAction(label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Panel.Well,
        contentColor = Panel.Dim,
        shape = RoundedCornerShape(3.dp),
        modifier = modifier.heightIn(min = 64.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}
