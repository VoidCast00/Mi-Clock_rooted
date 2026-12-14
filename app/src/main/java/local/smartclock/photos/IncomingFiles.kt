package local.smartclock.photos

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A file a phone that isn't paired with the clock wants to send, waiting for "Prijať". */
data class IncomingFile(val id: Long, val text: String)

/**
 * Photos are sent from a phone with Share → Bluetooth → Hodiny. Android's Bluetooth app then waits
 * for a confirmation that it only offers in a notification, which nobody sees behind the clock.
 *
 * This listener (enabled by the install script) only uses Bluetooth notifications as a cue to look
 * at the Bluetooth app's transfer table (`content://com.android.bluetooth.opp/btopp`, readable with
 * the privileged ACCESS_BLUETOOTH_SHARE). A waiting transfer from a **paired** phone is confirmed
 * right away, the same way the notification's "Accept" does it. Anything else gets the clock's own
 * big prompt ([IncomingFilePrompt]); after one "Prijať" further files are accepted for [TRUST_MS].
 */
class IncomingFiles : NotificationListenerService() {
    override fun onListenerConnected() = scan(this)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != BT_PACKAGE) return
        // "Bluetooth: Prijaté súbory" would pile up in the notification shade; nobody reads it.
        if (sbn.id == NOTIFICATION_ID_INBOUND_COMPLETE) cancelNotification(sbn.key)
        scan(this)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName == BT_PACKAGE) scan(this)
    }

    companion object {
        private const val TAG = "IncomingFiles"
        private const val BT_PACKAGE = "com.android.bluetooth"
        private const val TRUST_MS = 2 * 60_000L
        private const val NOTIFICATION_ID_INBOUND_COMPLETE = -1000006

        // Columns and values of the Bluetooth app's share table (AOSP BluetoothShare).
        private val SHARES: Uri = Uri.parse("content://com.android.bluetooth.opp/btopp")
        private const val DIRECTION_INBOUND = 1
        private const val CONFIRM_PENDING = 0
        private const val CONFIRM_CONFIRMED = 1
        private const val CONFIRM_DENIED = 3

        private val _pending = MutableStateFlow<IncomingFile?>(null)
        val pending: StateFlow<IncomingFile?> = _pending.asStateFlow()
        @Volatile private var trustedUntil = 0L
        private val worker = Executors.newSingleThreadExecutor()

        private class Share(val id: Long, val address: String, val name: String)

        /** Confirm transfers from paired phones; ask about the rest. */
        fun scan(context: Context) = worker.execute {
            val shares = runCatching { waitingShares(context) }
                .onFailure { Log.w(TAG, "Couldn't read Bluetooth transfers", it) }
                .getOrNull() ?: return@execute
            val paired = pairedAddresses(context)
            var ask: IncomingFile? = null
            for (share in shares) {
                val trusted = share.address.uppercase() in paired || SystemClock.elapsedRealtime() < trustedUntil
                if (trusted) {
                    Log.i(TAG, "Accepting ${share.name} from a paired phone")
                    setConfirm(context, share.id, CONFIRM_CONFIRMED)
                } else if (ask == null) {
                    ask = IncomingFile(share.id, "${deviceName(context, share.address)} · ${share.name}")
                }
            }
            _pending.value = ask
        }

        /** The answer from [IncomingFilePrompt]. */
        fun answer(context: Context, file: IncomingFile, accept: Boolean) {
            _pending.value = null
            if (accept) trustedUntil = SystemClock.elapsedRealtime() + TRUST_MS
            worker.execute { setConfirm(context, file.id, if (accept) CONFIRM_CONFIRMED else CONFIRM_DENIED) }
            if (accept) scan(context) // the rest of a batch from the same phone
        }

        private fun waitingShares(context: Context): List<Share> {
            val out = mutableListOf<Share>()
            context.contentResolver.query(
                SHARES, arrayOf("_id", "destination", "hint"),
                "direction=? AND confirm=?", arrayOf("$DIRECTION_INBOUND", "$CONFIRM_PENDING"), "_id",
            )?.use { c ->
                while (c.moveToNext()) out += Share(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty())
            }
            return out
        }

        private fun setConfirm(context: Context, id: Long, value: Int) {
            runCatching {
                val values = ContentValues().apply { put("confirm", value) }
                context.contentResolver.update(Uri.withAppendedPath(SHARES, "$id"), values, null, null)
            }.onFailure { Log.w(TAG, "Couldn't answer transfer $id", it) }
        }

        @SuppressLint("MissingPermission") // BLUETOOTH_CONNECT is granted by the install script
        private fun pairedAddresses(context: Context): Set<String> = runCatching {
            context.getSystemService(BluetoothManager::class.java).adapter.bondedDevices
                .map { it.address.uppercase() }.toSet()
        }.getOrDefault(emptySet())

        @SuppressLint("MissingPermission")
        private fun deviceName(context: Context, address: String): String = runCatching {
            context.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(address).name
        }.getOrNull() ?: "Neznámy telefón"
    }
}
