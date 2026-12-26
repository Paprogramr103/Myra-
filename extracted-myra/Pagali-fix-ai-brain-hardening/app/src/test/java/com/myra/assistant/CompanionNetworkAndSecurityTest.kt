package com.myra.assistant

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.myra.assistant.ai.GeminiLiveClient
import com.myra.assistant.data.db.MyraDatabase
import com.myra.assistant.data.preferences.SecureSettingsRepository
import com.myra.assistant.data.repository.MyraRepository
import com.myra.assistant.model.ConnectionMode
import com.myra.assistant.model.ConnectionState
import com.myra.assistant.model.MyraSettings
import com.myra.assistant.network.MyraConnectManager
import com.myra.assistant.network.PairingCrypto
import com.myra.assistant.network.PcCompanionServer
import com.myra.assistant.network.isAllowedPcCompanionOrigin
import com.myra.assistant.network.isValidPcCompanionPin
import com.myra.assistant.network.sanitizePcCompanionClientName
import com.myra.assistant.network.isValidPcCompanionCommand
import com.myra.assistant.network.isValidPcWebSocketKey
import com.myra.assistant.security.OtpSanitizer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.X509TrustManager
import java.security.cert.X509Certificate
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CompanionNetworkAndSecurityTest {

    @Test
    fun `pc companion rejects malformed and cross origin browser websocket handshakes`() {
        assertEquals("PC Browser", sanitizePcCompanionClientName(charArrayOf('\u0001', '\n', '\t').concatToString()))
        assertEquals("My PC", sanitizePcCompanionClientName(charArrayOf('\n').concatToString() + "My PC" + charArrayOf('\u0001').concatToString()))
        assertEquals(40, sanitizePcCompanionClientName("A".repeat(60)).length)
        assertTrue(isValidPcCompanionCommand("मौसम बताओ"))
        assertFalse(isValidPcCompanionCommand(charArrayOf('\u0001').concatToString() + "hidden"))
        assertFalse(isValidPcCompanionCommand(" "))
        assertFalse(isValidPcCompanionCommand("A".repeat(4001)))
        assertTrue(isValidPcCompanionPin("123456"))
        assertFalse(isValidPcCompanionPin("12345"))
        assertFalse(isValidPcCompanionPin("1234567"))
        assertFalse(isValidPcCompanionPin("12A456"))
        assertFalse(isValidPcCompanionPin("１２３４５６"))
        assertTrue(isAllowedPcCompanionOrigin(null, "192.168.1.20", 8765))
        assertFalse(isAllowedPcCompanionOrigin("http://192.168.1.20:8765", "192.168.1.20", 8765))
        assertFalse(isAllowedPcCompanionOrigin("https://localhost:8765", "192.168.1.20", 8765))
        assertFalse(isAllowedPcCompanionOrigin("http://localhost", "192.168.1.20", 8765))
        assertTrue(isAllowedPcCompanionOrigin("https://192.168.1.20:8765", "192.168.1.20", 8765))
        assertFalse(isAllowedPcCompanionOrigin("https://192.168.1.20:8766", "192.168.1.20", 8765))
        assertFalse(isAllowedPcCompanionOrigin("https://192.168.1.20", "192.168.1.20", 8765))
        assertFalse(isAllowedPcCompanionOrigin("https://192.168.1.20:8765/other", "192.168.1.20", 8765))
        assertFalse(isAllowedPcCompanionOrigin("https://user@192.168.1.20:8765", "192.168.1.20", 8765))
        assertFalse(isAllowedPcCompanionOrigin("not a url", "192.168.1.20", 8765))
        assertFalse(isAllowedPcCompanionOrigin("null", "192.168.1.20", 8765))
        assertFalse(isAllowedPcCompanionOrigin("https://attacker.example", "192.168.1.20", 8765))
        assertFalse(isAllowedPcCompanionOrigin("file://192.168.1.20", "192.168.1.20", 8765))
    }

    private fun createInMemoryDb(context: Context): MyraDatabase {
        return Room.inMemoryDatabaseBuilder(context, MyraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @Test
    fun `websocket handshake key must decode to exactly sixteen bytes`() {
        val validKey = java.util.Base64.getEncoder().encodeToString(ByteArray(16) { it.toByte() })
        val shortKey = java.util.Base64.getEncoder().encodeToString(ByteArray(8))
        assertTrue(isValidPcWebSocketKey(validKey))
        assertFalse(isValidPcWebSocketKey(shortKey))
        assertFalse(isValidPcWebSocketKey("not-base64!"))
        assertFalse(isValidPcWebSocketKey(null))
        assertFalse(isValidPcWebSocketKey(""))
    }

    @Test
    fun `myra connect tcp hmac challenge response pairs valid pin and rejects tampered hmac`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = createInMemoryDb(context)
        val repo = MyraRepository(db)
        val received = CopyOnWriteArrayList<Pair<String, String>>()
        val hostManager = MyraConnectManager(
            context = context,
            repository = repo,
            onRemoteMessageReceived = { from, txt -> received.add(from to txt) },
        )

        try {
            hostManager.start()
            val deadline = System.currentTimeMillis() + 5000L
            while (System.currentTimeMillis() < deadline) {
                val st = hostManager.state.value
                if (st.isHosting && st.localPort > 0 && st.pairingPin.length == 6) break
                Thread.sleep(25L)
            }
            val hostState = hostManager.state.value
            assertTrue("MyraConnectManager must bind local socket", hostState.isHosting && hostState.localPort > 0)

            // 1. Tampered HMAC attempt fails
            Socket(hostState.localIp, hostState.localPort).use { sock ->
                sock.soTimeout = 4000
                val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream()))
                val challenge = JSONObject(reader.readLine())
                val nonce = challenge.getString("nonce")
                assertTrue(nonce.isNotEmpty())

                writer.write(
                    JSONObject().apply {
                        put("type", "pair_and_send")
                        put("senderId", "rogue-peer")
                        put("senderName", "Rogue")
                        put("nonce", nonce)
                        put("message", "Hello")
                        put("hmac", "deadbeef".repeat(8))
                    }.toString(),
                )
                writer.newLine()
                writer.flush()
                val resp = JSONObject(reader.readLine())
                assertFalse(resp.optBoolean("ok", true))
            }

            // 2. OTP payload is rejected
            val pairDone = CountDownLatch(1)
            var otpOk = true
            var otpDetail = ""
            hostManager.pairAndSendTest(
                peerHost = hostState.localIp,
                peerPort = hostState.localPort,
                pin = hostState.pairingPin,
                peerName = "LocalPeer",
                messageText = "Bank OTP 739104 do not share",
            ) { ok, detail ->
                otpOk = ok
                otpDetail = detail
                pairDone.countDown()
            }
            assertTrue(pairDone.await(4, TimeUnit.SECONDS))
            assertFalse(otpOk)
            assertTrue(otpDetail.contains("OTP", ignoreCase = true))

            // 3. Valid PIN + HMAC succeeds & persists PairedDeviceEntity
            val okLatch = CountDownLatch(1)
            var validOk = false
            hostManager.pairAndSendTest(
                peerHost = hostState.localIp,
                peerPort = hostState.localPort,
                pin = hostState.pairingPin,
                peerName = "TrustedPhone",
                messageText = "Sync hello from second device",
            ) { ok, _ ->
                validOk = ok
                okLatch.countDown()
            }
            assertTrue(okLatch.await(4, TimeUnit.SECONDS))
            assertTrue(validOk)
            assertTrue(received.any { it.second == "Sync hello from second device" })
            runBlocking {
                val paired = repo.pairedDevices.first()
                assertTrue(paired.isNotEmpty())
            }
        } finally {
            hostManager.stop()
            db.close()
        }
    }

    @Test
    fun `myra connect locks out ip after 5 failed hmac attempts`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = createInMemoryDb(context)
        val repo = MyraRepository(db)
        val hostManager = MyraConnectManager(
            context = context,
            repository = repo,
            onRemoteMessageReceived = { _, _ -> },
        )
        try {
            hostManager.start()
            val deadline = System.currentTimeMillis() + 5000L
            while (System.currentTimeMillis() < deadline) {
                val st = hostManager.state.value
                if (st.isHosting && st.localPort > 0 && st.pairingPin.length == 6) break
                Thread.sleep(25L)
            }
            val hostState = hostManager.state.value

            repeat(5) {
                Socket(hostState.localIp, hostState.localPort).use { sock ->
                    sock.soTimeout = 3000
                    val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                    val writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream()))
                    val challenge = JSONObject(reader.readLine())
                    val nonce = challenge.getString("nonce")
                    writer.write(
                        JSONObject().apply {
                            put("type", "pair_and_send")
                            put("senderId", "brute-peer")
                            put("senderName", "Brute")
                            put("nonce", nonce)
                            put("message", "Hello")
                            put("hmac", "bad0".repeat(16))
                        }.toString(),
                    )
                    writer.newLine()
                    writer.flush()
                    val resp = JSONObject(reader.readLine())
                    assertFalse(resp.optBoolean("ok", true))
                }
            }

            // 6th attempt even with valid PIN must be locked out immediately
            val lockedLatch = CountDownLatch(1)
            var ok6 = true
            var detail6 = ""
            hostManager.pairAndSendTest(
                peerHost = hostState.localIp,
                peerPort = hostState.localPort,
                pin = hostState.pairingPin,
                peerName = "LockedClient",
                messageText = "Should be locked",
            ) { ok, detail ->
                ok6 = ok
                detail6 = detail
                lockedLatch.countDown()
            }
            assertTrue(lockedLatch.await(4, TimeUnit.SECONDS))
            assertFalse(ok6)
            assertTrue(detail6.contains("Locked", ignoreCase = true))
        } finally {
            hostManager.stop()
            db.close()
        }
    }

    @Test
    fun `gemini live client redacts secrets validates wss proxy policy and sends setup over proxy`() {
        val raw = "wss://generativelanguage.googleapis.com/ws?key=AIzaSySecret12345 Authorization: Bearer tok_abc_999"
        val clean = GeminiLiveClient.redactSecrets(raw)
        assertFalse(clean.contains("AIzaSySecret12345"))
        assertFalse(clean.contains("tok_abc_999"))
        assertTrue(clean.contains("?key=[REDACTED]"))
        assertTrue(clean.contains("Bearer [REDACTED]"))

        // Rejects empty direct key
        var directErr: String? = null
        val directClient = GeminiLiveClient { MyraSettings(connectionMode = ConnectionMode.DIRECT_USER_KEY, apiKey = "") }
        directClient.onConnectionStateChanged = { state, msg ->
            if (state == ConnectionState.ERROR) directErr = msg
        }
        directClient.connect()
        assertNotNull(directErr)
        directClient.release()

        // Rejects unencrypted ws:// on remote host
        var proxySchemeErr: String? = null
        val insecureProxyClient = GeminiLiveClient {
            MyraSettings(connectionMode = ConnectionMode.BACKEND_PROXY, proxyUrl = "ws://remote.myra.app/ws", proxyAuthToken = "test-token-for-policy-check")
        }
        insecureProxyClient.onConnectionStateChanged = { state, msg ->
            if (state == ConnectionState.ERROR) proxySchemeErr = msg
        }
        insecureProxyClient.connect()
        assertTrue(proxySchemeErr.orEmpty().contains("wss://"))
        insecureProxyClient.release()

        // Connects to local loopback WebSocket proxy with Bearer token & sends setup payload (Aoede default)
        val receivedSetupLatch = CountDownLatch(1)
        val connectedLatch = CountDownLatch(1)
        var capturedAuthHeader = ""
        var capturedPath = ""
        var capturedSetupJson: JSONObject? = null

        val mockProxySocket = ServerSocket(0)
        val proxyThread = Thread {
            try {
                mockProxySocket.accept().use { sock ->
                    // Read the HTTP upgrade headers byte-by-byte. A BufferedReader can
                    // prefetch the first WebSocket frame and hide it from rawStream below.
                    val rawStream = sock.getInputStream()
                    val headerBytes = java.io.ByteArrayOutputStream()
                    val terminator = byteArrayOf(13, 10, 13, 10)
                    var matched = 0
                    while (matched < terminator.size) {
                        val next = rawStream.read()
                        if (next == -1) break
                        headerBytes.write(next)
                        matched = if (next.toByte() == terminator[matched]) matched + 1
                            else if (next.toByte() == terminator[0]) 1 else 0
                    }
                    val headers = headerBytes.toString(Charsets.UTF_8.name())
                        .split("\\r\\n")
                        .filter { it.isNotEmpty() }
                    capturedPath = headers.firstOrNull().orEmpty()
                    capturedAuthHeader = headers.firstOrNull { it.startsWith("Authorization:", ignoreCase = true) }.orEmpty()
                    val wsKey = headers.first { it.startsWith("Sec-WebSocket-Key:", ignoreCase = true) }
                        .substringAfter(":").trim()
                    val accept = Base64.getEncoder().encodeToString(
                        MessageDigest.getInstance("SHA-1")
                            .digest("${wsKey}258EAFA5-E914-47DA-95CA-C5AB0DC85B11".toByteArray()),
                    )
                    val out = sock.getOutputStream()
                    out.write(
                        ("HTTP/1.1 101 Switching Protocols\r\n" +
                            "Upgrade: websocket\r\n" +
                            "Connection: Upgrade\r\n" +
                            "Sec-WebSocket-Accept: $accept\r\n\r\n").toByteArray(),
                    )
                    out.flush()

                    // Read first masked text frame (setup JSON)
                    val b1 = rawStream.read()
                    val b2 = rawStream.read()
                    if (b1 != -1 && b2 != -1) {
                        var len = (b2 and 0x7F)
                        if (len == 126) {
                            len = ((rawStream.read() shl 8) or rawStream.read())
                        }
                        val mask = ByteArray(4)
                        rawStream.readNBytes(mask, 0, 4)
                        val data = ByteArray(len)
                        var off = 0
                        while (off < len) {
                            val r = rawStream.read(data, off, len - off)
                            if (r <= 0) break
                            off += r
                        }
                        for (i in data.indices) {
                            data[i] = (data[i].toInt() xor mask[i % 4].toInt()).toByte()
                        }
                        capturedSetupJson = JSONObject(String(data, Charsets.UTF_8))
                        receivedSetupLatch.countDown()

                        // Send setupComplete back
                        val respBytes = """{"setupComplete":{}}""".toByteArray()
                        out.write(0x81)
                        out.write(respBytes.size)
                        out.write(respBytes)
                        out.flush()
                        Thread.sleep(300L)
                    }
                }
            } catch (_: Exception) {
            }
        }.apply { start() }

        val proxyClient = GeminiLiveClient {
            MyraSettings(
                connectionMode = ConnectionMode.BACKEND_PROXY,
                proxyUrl = "ws://127.0.0.1:${mockProxySocket.localPort}/ws",
                proxyAuthToken = "proxy_secret_token_test",
            )
        }
        proxyClient.onSetupComplete = { connectedLatch.countDown() }

        try {
            proxyClient.connect()
            assertTrue("Proxy server should receive setup payload", receivedSetupLatch.await(4, TimeUnit.SECONDS))
            assertTrue("Client should receive setupComplete", connectedLatch.await(4, TimeUnit.SECONDS))
            assertFalse("Proxy path must NOT contain API key", capturedPath.contains("key="))
            assertTrue(capturedAuthHeader.contains("Bearer proxy_secret_token_test"))

            val setup = capturedSetupJson!!.getJSONObject("setup")
            val generationConfig = setup.getJSONObject("generationConfig")
            val voiceName = generationConfig.getJSONObject("speechConfig")
                .getJSONObject("voiceConfig")
                .getJSONObject("prebuiltVoiceConfig")
                .getString("voiceName")
            assertEquals("Aoede", voiceName)
            assertEquals("models/gemini-3.8-live", setup.getString("model"))
            assertTrue(setup.has("sessionResumption"))
            assertTrue(setup.has("contextWindowCompression"))
            assertFalse(generationConfig.has("temperature"))
            assertTrue(setup.getJSONArray("tools").length() == 1)
        } finally {
            proxyClient.release()
            runCatching { mockProxySocket.close() }
            proxyThread.join(1000)
        }
    }

    @Test
    fun `room repository redacts otp before persistence and secure settings starts without bundled key`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settingsRepo = SecureSettingsRepository(context)
        assertEquals("", settingsRepo.getUserEnteredApiKey())
        assertEquals("", settingsRepo.settings.value.apiKey)

        val db = createInMemoryDb(context)
        val repo = MyraRepository(db)
        try {
            repo.addChatMessage("My security code is 654321 please read", isUser = true, source = "text")
            repo.log("INFO", "Audit", "Detected one time password 987654")

            val msgs = repo.chatMessages.first()
            val logs = repo.diagnosticLogs.first()
            assertTrue(msgs.none { it.text.contains("654321") })
            assertTrue(logs.none { it.message.contains("987654") })
            assertTrue(OtpSanitizer.containsOtp("Your confirmation code is 441122"))
        } finally {
            db.close()
        }
    }
}
