package com.myra.assistant

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.myra.assistant.network.PcCompanionServer
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.URL
import java.security.cert.X509Certificate
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

@RunWith(AndroidJUnit4::class)
class PcCompanionTlsInstrumentedTest {
    private fun server(
        onCommand: (String, String) -> Unit = { _, _ -> },
        onAuthenticated: (String, String) -> Unit = { _, _ -> },
    ) = PcCompanionServer(
        onCommandFromPc = onCommand,
        onClientAuthenticated = onAuthenticated,
        onStatusLog = { _, _ -> },
        bindAddressProvider = { InetAddress.getByName("127.0.0.1") },
    )

    private fun awaitStarted(server: PcCompanionServer): Pair<Int, String> {
        server.start(0)
        val deadline = System.currentTimeMillis() + 10_000L
        while (System.currentTimeMillis() < deadline) {
            val state = server.state.value
            if (state.isRunning && state.port > 0 && state.pairingPin.length == 6) {
                return state.port to state.pairingPin
            }
            Thread.sleep(25L)
        }
        throw AssertionError("PC Companion TLS server did not start")
    }

    private fun trustLocalCertificate(): SSLContext {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustAll), java.security.SecureRandom())
        }
    }

    private fun https(url: String): HttpsURLConnection =
        (URL(url).openConnection() as HttpsURLConnection).apply {
            sslSocketFactory = trustLocalCertificate().socketFactory
            hostnameVerifier = HostnameVerifier { _, _ -> true }
            connectTimeout = 8_000
            readTimeout = 8_000
        }

    private fun websocketClient(): OkHttpClient {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val ssl = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustAll), java.security.SecureRandom())
        }
        return OkHttpClient.Builder()
            .readTimeout(8, TimeUnit.SECONDS)
            .sslSocketFactory(ssl.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .build()
    }

    @Test
    fun tlsDashboardAndWebSocketRequirePinAndBlockOtp() {
        val commands = CopyOnWriteArrayList<Pair<String, String>>()
        val authenticated = CopyOnWriteArrayList<String>()
        val server = server(
            onCommand = { name, command -> commands.add(name to command) },
            onAuthenticated = { name, _ -> authenticated.add(name) },
        )
        val client = websocketClient()
        var socket: WebSocket? = null
        try {
            val (port, pin) = awaitStarted(server)
            val host = server.state.value.hostIp
            assertTrue(server.state.value.certificateFingerprint.matches(Regex("([0-9A-F]{2}:){31}[0-9A-F]{2}")))

            val dashboard = https("https://$host:$port/")
            assertEquals(200, dashboard.responseCode)
            assertTrue(dashboard.getHeaderField("Content-Security-Policy")?.contains("default-src 'none'") == true)
            assertEquals("nosniff", dashboard.getHeaderField("X-Content-Type-Options"))
            val html = dashboard.inputStream.bufferedReader().use { it.readText() }
            assertTrue(html.contains("MYRA PC COMPANION"))
            assertTrue(html.contains("TLS encryption is enabled"))
            assertFalse(html.contains("innerHTML"))
            dashboard.disconnect()

            val messages = CopyOnWriteArrayList<String>()
            val authRequired = CountDownLatch(1)
            val authOk = CountDownLatch(1)
            val ack = CountDownLatch(1)
            val blocked = CountDownLatch(1)
            val telemetry = CountDownLatch(1)
            val activeSocket = client.newWebSocket(
                Request.Builder().url("wss://$host:$port/ws").build(),
                object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        messages.add(text)
                        when (JSONObject(text).optString("type")) {
                            "auth_required" -> authRequired.countDown()
                            "auth_ok" -> authOk.countDown()
                            "ack" -> ack.countDown()
                            "blocked" -> blocked.countDown()
                            "telemetry" -> telemetry.countDown()
                        }
                    }
                },
            )
            socket = activeSocket
            assertTrue("WebSocket should request PIN", authRequired.await(8, TimeUnit.SECONDS))
            activeSocket.send(JSONObject().put("type", "auth").put("pin", pin).put("clientName", "Test PC").toString())
            assertTrue("Valid PIN should authenticate", authOk.await(8, TimeUnit.SECONDS))
            activeSocket.send(JSONObject().put("type", "command").put("text", "battery kitna hai").toString())
            assertTrue("Command should be acknowledged", ack.await(8, TimeUnit.SECONDS))
            assertTrue(commands.any { it.first == "Test PC" && it.second == "battery kitna hai" })
            activeSocket.send(JSONObject().put("type", "command").put("text", "login OTP 918273").toString())
            assertTrue("OTP command should be blocked", blocked.await(8, TimeUnit.SECONDS))
            assertFalse(commands.any { it.second.contains("918273") })
            server.broadcastJson("myra_message", JSONObject().put("text", "OTP 445566"))
            server.broadcastJson("telemetry", JSONObject().put("battery", 87))
            assertTrue("Telemetry should reach authenticated client", telemetry.await(8, TimeUnit.SECONDS))
            assertFalse(messages.any { it.contains("445566") })
        } finally {
            socket?.close(1000, "test complete")
            client.dispatcher.executorService.shutdown()
            server.stop()
        }
    }

    @Test
    fun dashboardRejectsUnsafeMethodsAndUnknownPaths() {
        val server = server()
        try {
            val port = awaitStarted(server).first
            val base = "https://127.0.0.1:$port"

            val post = https("$base/")
            post.requestMethod = "POST"
            post.doOutput = true
            assertEquals(405, post.responseCode)
            assertEquals("GET", post.getHeaderField("Allow"))
            post.errorStream?.close()
            post.disconnect()

            val unknown = https("$base/admin")
            assertEquals(404, unknown.responseCode)
            assertEquals("nosniff", unknown.getHeaderField("X-Content-Type-Options"))
            assertEquals("DENY", unknown.getHeaderField("X-Frame-Options"))
            assertEquals("no-referrer", unknown.getHeaderField("Referrer-Policy"))
            assertEquals("no-store", unknown.getHeaderField("Cache-Control"))
            unknown.errorStream?.close()
            unknown.disconnect()
        } finally {
            server.stop()
        }
    }

    @Test
    fun fiveInvalidPinsLockOutTheClientIpBeforeAValidPinCanPair() {
        val server = server()
        val client = websocketClient()
        var socket: WebSocket? = null
        try {
            val (port, pin) = awaitStarted(server)
            val wrongPin = if (pin == "000000") "111111" else "000000"
            val ready = CountDownLatch(1)
            val invalidResponses = CountDownLatch(5)
            val locked = CountDownLatch(1)
            val responseTypes = CopyOnWriteArrayList<String>()
            val activeSocket = client.newWebSocket(
                Request.Builder().url("wss://127.0.0.1:$port/ws").build(),
                object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val type = JSONObject(text).optString("type")
                        responseTypes.add(type)
                        when (type) {
                            "auth_required" -> ready.countDown()
                            "auth_error" -> invalidResponses.countDown()
                            "auth_locked" -> locked.countDown()
                        }
                    }
                },
            )
            socket = activeSocket
            assertTrue(ready.await(8, TimeUnit.SECONDS))
            repeat(5) {
                activeSocket.send(JSONObject().put("type", "auth").put("pin", wrongPin).put("clientName", "Attacker").toString())
            }
            assertTrue("Server should process all five invalid PINs", invalidResponses.await(8, TimeUnit.SECONDS))
            activeSocket.send(JSONObject().put("type", "auth").put("pin", pin).put("clientName", "Attacker").toString())
            assertTrue("Sixth attempt must be locked even with the valid PIN", locked.await(8, TimeUnit.SECONDS))
            assertFalse(responseTypes.contains("auth_ok"))
        } finally {
            socket?.close(1000, "test complete")
            client.dispatcher.executorService.shutdown()
            server.stop()
        }
    }
}
