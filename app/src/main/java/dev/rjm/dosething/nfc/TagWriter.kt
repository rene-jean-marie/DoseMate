package dev.rjm.dosething.nfc

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import androidx.core.content.getSystemService

/**
 * Writes a `dosemate://log?…` URI to the next tag held against the phone.
 *
 * The app is the one in front, so foreground dispatch is used instead of a reader mode: the tag
 * comes back to this activity and the message is written once. Used by the settings sheet.
 */
class TagWriter(private val activity: Activity) {

    private var pending: NdefMessage? = null
    private var listener: ((String) -> Unit)? = null

    /** True while waiting for a tag; drives the sheet's hint. */
    val armed: Boolean get() = pending != null

    fun arm(uri: String, onResult: (String) -> Unit) {
        listener = onResult
        if (!activity.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC)) {
            onResult("no NFC on this device")
            return
        }
        val nfc = activity.getSystemService<NfcAdapter>() ?: NfcAdapter.getDefaultAdapter(activity)
        if (nfc == null) {
            onResult("NFC is unavailable · is it switched on?")
            return
        }
        if (!nfc.isEnabled) {
            onResult("NFC is switched off")
            return
        }
        pending = NdefMessage(arrayOf(NdefRecord.createUri(uri)))

        val intent = Intent(activity, activity.javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pendingIntent = PendingIntent.getActivity(
            activity,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        runCatching {
            @Suppress("DEPRECATION")
            nfc.enableForegroundDispatch(activity, pendingIntent, null, null)
        }.onFailure {
            pending = null
            onResult("could not start NFC")
        }
        onResult("hold a tag against the phone")
    }

    /** Consumes a tag discovery, if one is armed. */
    fun handle(intent: Intent): Boolean {
        val message = pending ?: return false
        val action = intent.action
        if (action != NfcAdapter.ACTION_TAG_DISCOVERED && action != NfcAdapter.ACTION_NDEF_DISCOVERED) return false
        val tag: Tag = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG) ?: return false

        val result = runCatching {
            val ndef = Ndef.get(tag)
            if (ndef != null) {
                ndef.connect()
                try {
                    ndef.writeNdefMessage(message)
                } finally {
                    ndef.close()
                }
            } else {
                val formatable = NdefFormatable.get(tag) ?: error("tag is not writable")
                formatable.connect()
                try {
                    formatable.format(message)
                } finally {
                    formatable.close()
                }
            }
        }
        listener?.invoke(if (result.isSuccess) "tag written · tap it to log" else "could not write this tag")
        disarm()
        return true
    }

    fun disarm() {
        pending = null
        runCatching {
            @Suppress("DEPRECATION")
            (activity.getSystemService<NfcAdapter>() ?: NfcAdapter.getDefaultAdapter(activity))
                ?.disableForegroundDispatch(activity)
        }
    }

    /** The URI a tag carries for one substance at one amount. */
    companion object {
        private const val REQUEST_CODE = 71

        fun uri(substance: String, amount: Double): String = "dosemate://log?substance=$substance&amount=$amount"
    }
}
