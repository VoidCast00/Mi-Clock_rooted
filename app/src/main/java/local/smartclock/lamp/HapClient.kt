package local.smartclock.lamp

import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.digests.SHA512Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** What the clock knows about the lamp (all public, from clock/pair-lamp.py). */
data class Accessory(val host: String, val port: Int, val pairingId: String, val ltpk: ByteArray)

/** The clock's own HomeKit controller identity. [seed] is the Ed25519 private key: never leaves the app. */
class ControllerKey(val pairingId: String, val seed: ByteArray) {
    private val private = Ed25519PrivateKeyParameters(seed, 0)
    val publicKey: ByteArray = private.generatePublicKey().encoded

    fun sign(message: ByteArray): ByteArray = Ed25519Signer().run {
        init(true, private)
        update(message, 0, message.size)
        generateSignature()
    }
}

class HapException(message: String) : IOException(message)

/**
 * A minimal HomeKit Accessory Protocol client over IP: Pair-Verify with an existing pairing,
 * then encrypted HTTP to read/write characteristics and receive events. One TCP connection;
 * a reader thread splits incoming messages into responses (for [request]) and EVENTs.
 */
class HapClient(
    private val accessory: Accessory,
    private val key: ControllerKey,
    private val onEvent: (JSONObject) -> Unit,
    private val onClosed: (Throwable?) -> Unit,
    /** Creates the socket, e.g. bound to the Wi-Fi network (the lamp is on Wi-Fi, not Bluetooth). */
    socketFactory: javax.net.SocketFactory = javax.net.SocketFactory.getDefault(),
) {
    private val socket: Socket = socketFactory.createSocket()
    private lateinit var input: InputStream
    private lateinit var output: OutputStream
    private lateinit var writeKey: ByteArray
    private lateinit var readKey: ByteArray
    private var writeCounter = 0L
    private var readCounter = 0L
    private val responses = LinkedBlockingQueue<Result<HttpMessage>>()
    @Volatile var isOpen = false
        private set
    /** Requests answered on this session, for logs (a fresh session has 0). */
    @Volatile var requestCount = 0
        private set
    private val openedAt = System.currentTimeMillis()

    /** Connects and runs Pair-Verify; afterwards everything is encrypted. */
    fun connect(timeoutMs: Int = 4_000) {
        socket.connect(InetSocketAddress(accessory.host, accessory.port), timeoutMs)
        socket.tcpNoDelay = true
        socket.keepAlive = true
        socket.soTimeout = timeoutMs
        input = socket.getInputStream().buffered()
        output = socket.getOutputStream()
        pairVerify()
        socket.soTimeout = 0 // the reader thread waits for events indefinitely
        isOpen = true
        Thread({ readLoop() }, "lamp-hap-reader").apply { isDaemon = true }.start()
    }

    fun close() {
        isOpen = false
        runCatching { socket.close() }
    }

    /** Age of this session in seconds, for logs. */
    val ageSeconds: Long get() = (System.currentTimeMillis() - openedAt) / 1000

    // --- Pair-Verify (HAP spec 5.7) ---

    private fun pairVerify() {
        val ephemeral = X25519PrivateKeyParameters(SecureRandom())
        val ourPublic = ephemeral.generatePublicKey().encoded

        // M1 -> M2
        val m2 = Tlv.decode(post("/pair-verify", Tlv.encode(STATE to byteArrayOf(1), PUBLIC_KEY to ourPublic)))
        m2[ERROR]?.let { throw HapException("Pair-Verify M2 error ${it.firstOrNull()}") }
        val theirPublic = m2[PUBLIC_KEY] ?: throw HapException("Pair-Verify M2 without key")
        val shared = ByteArray(32).also {
            X25519Agreement().apply { init(ephemeral) }.calculateAgreement(X25519PublicKeyParameters(theirPublic, 0), it, 0)
        }
        val sessionKey = hkdf(shared, "Pair-Verify-Encrypt-Salt", "Pair-Verify-Encrypt-Info")
        val sub = Tlv.decode(aead(false, sessionKey, nonce("PV-Msg02"), m2[ENCRYPTED] ?: throw HapException("M2 without data")))
        val accessoryId = sub[IDENTIFIER] ?: throw HapException("M2 without identifier")
        if (String(accessoryId) != accessory.pairingId) throw HapException("Not the paired lamp (${String(accessoryId)})")
        val verified = Ed25519Signer().run {
            init(false, Ed25519PublicKeyParameters(accessory.ltpk, 0))
            val info = theirPublic + accessoryId + ourPublic
            update(info, 0, info.size)
            verifySignature(sub[SIGNATURE] ?: ByteArray(0))
        }
        if (!verified) throw HapException("The lamp's signature doesn't match its pairing")

        // M3 -> M4
        val ourId = key.pairingId.toByteArray()
        val signature = key.sign(ourPublic + ourId + theirPublic)
        val encrypted = aead(true, sessionKey, nonce("PV-Msg03"), Tlv.encode(IDENTIFIER to ourId, SIGNATURE to signature))
        val m4 = Tlv.decode(post("/pair-verify", Tlv.encode(STATE to byteArrayOf(3), ENCRYPTED to encrypted)))
        m4[ERROR]?.let { throw HapException(if (it.firstOrNull() == 2.toByte()) "The lamp doesn't know this clock (not paired yet)" else "Pair-Verify M4 error ${it.firstOrNull()}") }

        writeKey = hkdf(shared, "Control-Salt", "Control-Write-Encryption-Key")
        readKey = hkdf(shared, "Control-Salt", "Control-Read-Encryption-Key")
    }

    /** Plain-text HTTP POST used only during Pair-Verify. */
    private fun post(path: String, body: ByteArray): ByteArray {
        val head = "POST $path HTTP/1.1\r\nHost: ${accessory.host}:${accessory.port}\r\n" +
            "Content-Type: application/pairing+tlv8\r\nContent-Length: ${body.size}\r\n\r\n"
        output.write(head.toByteArray() + body)
        output.flush()
        val response = HttpMessage.read { input.read() }
        if (response.status != 200) throw HapException("Pair-Verify HTTP ${response.status}")
        return response.body
    }

    // --- encrypted session (HAP spec 6.5.2) ---

    /** Sends one HTTP request and waits for its response (EVENTs are routed to [onEvent]). */
    @Synchronized
    fun request(method: String, path: String, json: JSONObject? = null, timeoutMs: Long = 5_000): HttpMessage {
        if (!isOpen) throw HapException("Not connected")
        val body = json?.toString()?.toByteArray() ?: ByteArray(0)
        val head = buildString {
            append("$method $path HTTP/1.1\r\nHost: ${accessory.host}:${accessory.port}\r\n")
            if (json != null) append("Content-Type: application/hap+json\r\nContent-Length: ${body.size}\r\n")
            append("\r\n")
        }
        responses.clear()
        val started = System.currentTimeMillis()
        try {
            writeEncrypted(head.toByteArray() + body)
        } catch (e: IOException) {
            close()
            throw e
        }
        val result = responses.poll(timeoutMs, TimeUnit.MILLISECONDS) ?: run {
            close()
            throw HapException("The lamp didn't answer")
        }
        val response = result.getOrThrow()
        requestCount++
        android.util.Log.d("Lamp", "$method $path -> ${response.status} in ${System.currentTimeMillis() - started} ms (request $requestCount, session ${ageSeconds}s)")
        return response
    }

    private fun writeEncrypted(data: ByteArray) {
        val out = ByteArrayOutputStream()
        var offset = 0
        while (offset < data.size) {
            val n = minOf(1024, data.size - offset)
            val aad = byteArrayOf((n and 0xFF).toByte(), (n shr 8).toByte())
            out.write(aad)
            out.write(aead(true, writeKey, counterNonce(writeCounter++), data.copyOfRange(offset, offset + n), aad))
            offset += n
        }
        synchronized(output) {
            output.write(out.toByteArray())
            output.flush()
        }
    }

    private fun readLoop() {
        var failure: Throwable? = null
        try {
            val plain = DecryptedStream()
            while (isOpen) {
                val message = HttpMessage.read { plain.read() }
                if (message.isEvent) {
                    android.util.Log.d("Lamp", "event ${String(message.body)}")
                    runCatching { onEvent(JSONObject(String(message.body))) }
                } else {
                    responses.offer(Result.success(message))
                }
            }
        } catch (e: Throwable) {
            failure = e
            responses.offer(Result.failure(e))
        } finally {
            close()
            onClosed(failure)
        }
    }

    /** Reads and decrypts frames on demand, handing out plaintext one byte at a time. */
    private inner class DecryptedStream {
        private var buffer = ByteArray(0)
        private var position = 0

        fun read(): Int {
            if (position >= buffer.size) {
                val l0 = input.read()
                val l1 = input.read()
                if (l0 < 0 || l1 < 0) throw EOFException("The lamp closed the connection")
                val n = l0 or (l1 shl 8)
                val frame = ByteArray(n + 16)
                var got = 0
                while (got < frame.size) {
                    val r = input.read(frame, got, frame.size - got)
                    if (r < 0) throw EOFException("The lamp closed the connection")
                    got += r
                }
                buffer = aead(false, readKey, counterNonce(readCounter++), frame, byteArrayOf(l0.toByte(), l1.toByte()))
                position = 0
            }
            return buffer[position++].toInt() and 0xFF
        }
    }

    private companion object {
        const val IDENTIFIER = 1
        const val PUBLIC_KEY = 3
        const val ENCRYPTED = 5
        const val STATE = 6
        const val ERROR = 7
        const val SIGNATURE = 10

        fun hkdf(ikm: ByteArray, salt: String, info: String): ByteArray = ByteArray(32).also {
            HKDFBytesGenerator(SHA512Digest()).apply { init(HKDFParameters(ikm, salt.toByteArray(), info.toByteArray())) }
                .generateBytes(it, 0, 32)
        }

        fun nonce(label: String) = ByteArray(4) + label.toByteArray()

        fun counterNonce(counter: Long) = ByteArray(12).also { n ->
            for (i in 0 until 8) n[4 + i] = (counter shr (8 * i)).toByte()
        }

        /** ChaCha20-Poly1305; ciphertext includes the 16-byte tag. Throws if authentication fails. */
        fun aead(encrypt: Boolean, key: ByteArray, nonce: ByteArray, data: ByteArray, aad: ByteArray? = null): ByteArray {
            val cipher = ChaCha20Poly1305()
            cipher.init(encrypt, AEADParameters(KeyParameter(key), 128, nonce, aad))
            val out = ByteArray(cipher.getOutputSize(data.size))
            val n = cipher.processBytes(data, 0, data.size, out, 0)
            return try {
                out.copyOf(n + cipher.doFinal(out, n))
            } catch (e: org.bouncycastle.crypto.InvalidCipherTextException) {
                throw HapException("Decryption failed")
            }
        }
    }
}

/** An HTTP response or HAP event (`EVENT/1.0 200 OK`). Supports Content-Length and chunked bodies. */
class HttpMessage(val status: Int, val isEvent: Boolean, val body: ByteArray) {
    companion object {
        fun read(next: () -> Int): HttpMessage {
            fun line(): String {
                val sb = StringBuilder()
                while (true) {
                    val c = next()
                    if (c < 0) throw EOFException("Connection closed")
                    if (c == '\n'.code) return sb.toString().trimEnd('\r')
                    sb.append(c.toChar())
                }
            }
            var status = line()
            while (status.isEmpty()) status = line()
            val parts = status.split(" ")
            val headers = HashMap<String, String>()
            while (true) {
                val h = line()
                if (h.isEmpty()) break
                val i = h.indexOf(':')
                if (i > 0) headers[h.substring(0, i).trim().lowercase()] = h.substring(i + 1).trim()
            }
            val body = ByteArrayOutputStream()
            if (headers["transfer-encoding"]?.contains("chunked") == true) {
                while (true) {
                    val size = line().substringBefore(';').trim().toInt(16)
                    if (size == 0) { line(); break }
                    repeat(size) { body.write(next()) }
                    line()
                }
            } else {
                repeat(headers["content-length"]?.toIntOrNull() ?: 0) { body.write(next()) }
            }
            return HttpMessage(parts.getOrNull(1)?.toIntOrNull() ?: 0, parts[0].startsWith("EVENT"), body.toByteArray())
        }
    }
}

/** HAP TLV8: type, length (≤255), value; longer values continue in following items of the same type. */
object Tlv {
    fun encode(vararg items: Pair<Int, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((type, value) in items) {
            var offset = 0
            do {
                val n = minOf(255, value.size - offset)
                out.write(type)
                out.write(n)
                out.write(value, offset, n)
                offset += n
            } while (offset < value.size)
        }
        return out.toByteArray()
    }

    fun decode(data: ByteArray): Map<Int, ByteArray> {
        val result = LinkedHashMap<Int, ByteArray>()
        var i = 0
        var last = -1
        while (i + 2 <= data.size) {
            val type = data[i].toInt() and 0xFF
            val n = data[i + 1].toInt() and 0xFF
            val value = data.copyOfRange(i + 2, minOf(data.size, i + 2 + n))
            result[type] = if (type == last && result.containsKey(type)) result[type]!! + value else value
            last = type
            i += 2 + n
        }
        return result
    }
}
