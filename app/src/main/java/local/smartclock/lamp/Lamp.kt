package local.smartclock.lamp

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** The desk lamp as the UI sees it. [kelvin] is the colour temperature. */
data class LampState(
    /** The lamp was paired with this clock (clock/pair-lamp.py). Without it the UI hides the lamp. */
    val configured: Boolean = false,
    val connected: Boolean = false,
    val on: Boolean = false,
    val brightness: Int = 0,
    val kelvin: Int = 0,
)

/**
 * A Mi LED Desk Lamp 1S over HomeKit (HAP over IP), straight from the clock over Wi-Fi: no cloud,
 * no app, no PC. Setup is a one-time step from a PC (clock/pair-lamp.py): it adds this clock's
 * public key to the lamp and writes the lamp's public details to [ACCESSORY_FILE].
 *
 * The lamp's address comes from that file; if the lamp has moved (new DHCP lease) the clock finds
 * it again by its HomeKit id over mDNS (`_hap._tcp`) and remembers the new address.
 *
 * Files in the app's private storage:
 *   lamp_controller.json  this clock's controller identity (Ed25519 private key; never exported)
 *   lamp_controller.pub   its public key and pairing id, read by the setup script
 *   lamp_accessory.json   the lamp: host, port, pairing id, public key (LTPK)
 */
object Lamp {
    private const val TAG = "Lamp"
    const val ACCESSORY_FILE = "lamp_accessory.json"
    private const val CONNECT_TIMEOUT_MS = 2_500
    private const val AID = 1
    private const val ON = 12
    private const val BRIGHTNESS = 14
    private const val COLOR_TEMP = 15
    const val MIN_KELVIN = 2700
    const val MAX_KELVIN = 6500

    private val _state = MutableStateFlow(LampState())
    val state: StateFlow<LampState> = _state

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private lateinit var app: Context
    private lateinit var key: ControllerKey
    @Volatile private var wifi: Network? = null
    @Volatile private var client: HapClient? = null
    private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        key = loadOrCreateKey()
        _state.update { it.copy(configured = loadAccessory() != null) }
        app.getSystemService(ConnectivityManager::class.java).registerNetworkCallback(
            NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    wifi = network
                    wake.trySend(Unit)
                }
                override fun onLost(network: Network) {
                    if (wifi == network) wifi = null
                }
            },
        )
        scope.launch { keepConnected() }
    }

    fun toggle() = send { put(ON, !_state.value.on) }
    fun setOn(on: Boolean) = send { put(ON, on) }
    fun setBrightness(percent: Int) = send { put(ON, true); put(BRIGHTNESS, percent.coerceIn(1, 100)) }
    fun setKelvin(kelvin: Int) = send { put(ON, true); put(COLOR_TEMP, mireds(kelvin)) }
    fun set(percent: Int, kelvin: Int) = send {
        put(ON, true)
        put(BRIGHTNESS, percent.coerceIn(1, 100))
        put(COLOR_TEMP, mireds(kelvin))
    }

    private class Writes {
        val list = JSONArray()
        fun put(iid: Int, value: Any) = list.put(JSONObject().put("aid", AID).put("iid", iid).put("value", value))
    }

    /** Sends the writes; a stale session (the lamp drops idle ones) is reopened and retried once. */
    private fun send(build: Writes.() -> Unit) {
        val writes = Writes().apply(build).list
        scope.launch {
            for (attempt in 1..2) {
                val c = connectedClient() ?: return@launch
                val reused = c.requestCount > 0
                try {
                    val r = c.request("PUT", "/characteristics", JSONObject().put("characteristics", writes))
                    if (r.status in 200..299) applyValues(writes) else Log.w(TAG, "Lamp refused: HTTP ${r.status}")
                    return@launch
                } catch (e: Exception) {
                    Log.w(TAG, "Lamp write failed (attempt $attempt): ${e.message}")
                    c.close()
                    if (client === c) client = null
                    if (!reused) return@launch
                }
            }
        }
    }

    private suspend fun keepConnected() {
        var backoff = 2_000L
        while (true) {
            if (connectedClient() != null) {
                backoff = 2_000L
                while (client?.isOpen == true) {
                    withTimeoutOrNull(60_000) { wake.receive() }
                    client?.let { c -> runCatching { readState(c) }.onFailure { c.close() } }
                }
                _state.update { it.copy(connected = false) }
            }
            withTimeoutOrNull(backoff) { wake.receive() }
            backoff = (backoff * 2).coerceAtMost(60_000L)
        }
    }

    /** The open session, connecting (Pair-Verify, subscribe, read state) if needed. */
    private suspend fun connectedClient(): HapClient? = mutex.withLock {
        client?.takeIf { it.isOpen }?.let { return it }
        val saved = loadAccessory() ?: return null.also { _state.update { it.copy(configured = false, connected = false) } }
        val network = wifi ?: return null
        open(saved, network)?.let { return it }
        // Not where it was: maybe the router gave it a new address. Look it up by its HomeKit id.
        val host = findHost(saved.pairingId) ?: return null
        if (host == saved.host) return null
        Log.i(TAG, "The lamp moved to $host")
        val moved = saved.copy(host = host)
        saveHost(host)
        open(moved, network)
    }

    private fun open(accessory: Accessory, network: Network): HapClient? = runCatching {
        lateinit var c: HapClient
        c = HapClient(accessory, key, socketFactory = network.socketFactory, onEvent = ::onEvent, onClosed = { e ->
            Log.i(TAG, "Lamp connection closed: ${e?.message}")
            _state.update { it.copy(connected = false) }
            wake.trySend(Unit)
        })
        c.connect(CONNECT_TIMEOUT_MS)
        // The lamp pushes changes made anywhere else (its own knob, the setup PC).
        c.request("PUT", "/characteristics", JSONObject().put("characteristics", JSONArray().apply {
            for (iid in listOf(ON, BRIGHTNESS, COLOR_TEMP)) put(JSONObject().put("aid", AID).put("iid", iid).put("ev", true))
        }))
        readState(c)
        client = c
        _state.update { it.copy(configured = true, connected = true) }
        Log.i(TAG, "Connected to the lamp")
        c
    }.getOrElse { e ->
        Log.i(TAG, "Can't reach the lamp at ${accessory.host}: ${e.message}")
        _state.update { it.copy(configured = true, connected = false) }
        null
    }

    /** The lamp's current IP from mDNS, matching its HomeKit [pairingId] (TXT "id"). */
    private suspend fun findHost(pairingId: String): String? {
        val nsd = app.getSystemService(NsdManager::class.java)
        val found = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) { found.trySend(info) }
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, code: Int) { found.close() }
            override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
        }
        runCatching { nsd.discoverServices("_hap._tcp", NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure { return null }
        try {
            return withTimeoutOrNull(8_000) {
                for (service in found) {
                    val resolved = resolve(nsd, service) ?: continue
                    val id = resolved.attributes["id"]?.let { String(it) } ?: continue
                    if (id.equals(pairingId, ignoreCase = true)) return@withTimeoutOrNull resolved.host?.hostAddress
                }
                null
            }
        } finally {
            runCatching { nsd.stopServiceDiscovery(listener) }
        }
    }

    @Suppress("DEPRECATION") // resolveService is the only resolver before Android 14
    private suspend fun resolve(nsd: NsdManager, service: NsdServiceInfo): NsdServiceInfo? =
        withTimeoutOrNull(3_000) {
            suspendCancellableCoroutine { cont ->
                nsd.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, code: Int) { if (cont.isActive) cont.resume(null) }
                    override fun onServiceResolved(info: NsdServiceInfo) { if (cont.isActive) cont.resume(info) }
                })
            }
        }

    private fun readState(c: HapClient) {
        val r = c.request("GET", "/characteristics?id=$AID.$ON,$AID.$BRIGHTNESS,$AID.$COLOR_TEMP")
        if (r.status != 200) throw HapException("Read failed (HTTP ${r.status})")
        applyValues(JSONObject(String(r.body)).getJSONArray("characteristics"))
    }

    private fun onEvent(event: JSONObject) = applyValues(event.optJSONArray("characteristics") ?: JSONArray())

    private fun applyValues(list: JSONArray) {
        for (i in 0 until list.length()) {
            val c = list.getJSONObject(i)
            if (!c.has("value")) continue
            when (c.optInt("iid")) {
                ON -> _state.update { it.copy(on = c.get("value").let { v -> v == true || v == 1 || v == "1" || v == "true" }) }
                BRIGHTNESS -> _state.update { it.copy(brightness = c.optInt("value")) }
                COLOR_TEMP -> _state.update { it.copy(kelvin = (1_000_000.0 / c.optInt("value", 250).coerceAtLeast(1)).roundToInt()) }
            }
        }
    }

    private fun mireds(kelvin: Int) = 1_000_000 / kelvin.coerceIn(MIN_KELVIN, MAX_KELVIN)

    // --- identity and setup files ---

    private fun loadOrCreateKey(): ControllerKey {
        val file = File(app.filesDir, "lamp_controller.json")
        val key = runCatching {
            val o = JSONObject(file.readText())
            ControllerKey(o.getString("id"), Base64.decode(o.getString("seed"), Base64.NO_WRAP))
        }.getOrElse {
            val seed = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val id = "Hodiny-" + ByteArray(4).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02X".format(it) }
            file.writeText(JSONObject().put("id", id).put("seed", Base64.encodeToString(seed, Base64.NO_WRAP)).toString())
            ControllerKey(id, seed)
        }
        // The public part only, for the setup script.
        File(app.filesDir, "lamp_controller.pub").writeText(
            JSONObject().put("id", key.pairingId).put("ltpk", key.publicKey.joinToString("") { "%02x".format(it) }).toString(),
        )
        return key
    }

    private fun loadAccessory(): Accessory? = runCatching {
        val o = JSONObject(File(app.filesDir, ACCESSORY_FILE).readText())
        Accessory(
            host = o.getString("host"), port = o.optInt("port", 80), pairingId = o.getString("pairing_id"),
            ltpk = o.getString("ltpk").chunked(2).map { it.toInt(16).toByte() }.toByteArray(),
        )
    }.getOrNull()

    private fun saveHost(host: String) = runCatching {
        val file = File(app.filesDir, ACCESSORY_FILE)
        file.writeText(JSONObject(file.readText()).put("host", host).toString())
    }
}
