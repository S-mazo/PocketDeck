package com.example

import com.example.data.network.LanWindowsAgentClient
import com.example.data.security.NetworkPolicyValidator
import com.example.data.security.PairingQrParser
import com.example.model.ConnectionState
import com.example.model.PairedPcCredential
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class ConnectionAndSecurityTest {

    private val validFingerprint =
        "0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF"

    @Test
    fun privateNetworkValidatorAllowsPrivateLanAndBlocksPublicHosts() {
        assertTrue(NetworkPolicyValidator.isAllowedPrivateHost("192.168.1.25"))
        assertTrue(NetworkPolicyValidator.isAllowedPrivateHost("10.0.0.12"))
        assertTrue(NetworkPolicyValidator.isAllowedPrivateHost("172.16.5.9"))

        // Public IPs, link-local cloud metadata, and arbitrary domains must be rejected
        assertFalse(NetworkPolicyValidator.isAllowedPrivateHost("8.8.8.8"))
        assertFalse(NetworkPolicyValidator.isAllowedPrivateHost("169.254.169.254"))
        assertFalse(NetworkPolicyValidator.isAllowedPrivateHost("example.com"))
    }

    @Test
    fun qrParserAcceptsValidPrivateUriAndRejectsPublicIp() {
        val okUri =
            "pocketdeck://pair?host=192.168.1.40&port=8443&code=ABCD1234EFGH5678&fp=$validFingerprint&pc=MiPC"
        val parsed = PairingQrParser.parse(okUri)
        assertTrue(parsed.isSuccess)
        assertEquals("192.168.1.40", parsed.getOrThrow().host)
        assertEquals(8443, parsed.getOrThrow().port)

        val badUri =
            "pocketdeck://pair?host=8.8.8.8&port=8443&code=ABCD1234EFGH5678&fp=$validFingerprint&pc=Public"
        val rejected = PairingQrParser.parse(badUri)
        assertTrue(rejected.isFailure)
    }

    @Test
    fun unpairedOrRevokedPhoneIsRejectedWith401AndDoesNotReconnect() = runBlocking {
        val server = MockWebServer()
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error":"Dispositivo no emparejado o revocado"}""")
        )
        server.start()

        val cred = PairedPcCredential(
            host = "127.0.0.1",
            port = server.port,
            pcName = "WIN10-TEST",
            deviceId = "unpaired-phone",
            authToken = "invalid_or_revoked_token_1234567890abcdef",
            certFingerprintSha256 = validFingerprint,
            pairedAtMs = System.currentTimeMillis()
        )

        val client = LanWindowsAgentClient(
            credential = cred,
            okHttpClient = okHttp,
            useTls = false,
            allowLoopbackForTest = true,
            baseReconnectDelayMs = 120L
        )

        try {
            client.connect()

            var attempts = 0
            while (client.connectionState.value != ConnectionState.UNAUTHORIZED && attempts < 30) {
                delay(100)
                attempts++
            }

            assertEquals(ConnectionState.UNAUTHORIZED, client.connectionState.value)
            assertTrue(client.lastError.value.orEmpty().contains("401"))

            // Confirm it does NOT keep hammering server after 401
            delay(350)
            assertEquals(1, server.requestCount)
        } finally {
            client.disconnect()
            okHttp.dispatcher.executorService.shutdownNow()
            okHttp.connectionPool.evictAll()
            server.shutdown()
        }
    }

    @Test
    fun clientAutomaticallyReconnectsAfterDropAndReceivesWindowsSnapshot() = runBlocking {
        val server = MockWebServer()
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
        val reconnectedLatch = CountDownLatch(1)
        val secondServerWs = AtomicReference<WebSocket?>(null)

        // First WebSocket connects then drops abruptly
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.close(1001, "Simulated Wi-Fi hiccup")
            }
        }))

        // Second WebSocket stays open and sends confirmed Windows state snapshot
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                secondServerWs.set(webSocket)
                val snapshotJson = """
                    {
                      "type": "state",
                      "state": {
                        "pc_name": "WIN10-RECONNECTED",
                        "master_volume": 74,
                        "master_muted": false,
                        "media_sessions": [],
                        "selected_media_session_id": null,
                        "audio_outputs": [],
                        "app_sessions": [],
                        "allowlisted_apps": [],
                        "timestamp_ms": 1700000000000
                      }
                    }
                """.trimIndent()
                webSocket.send(snapshotJson)
                reconnectedLatch.countDown()
            }
        }))

        server.start()

        val cred = PairedPcCredential(
            host = "127.0.0.1",
            port = server.port,
            pcName = "WIN10-RECONNECTED",
            deviceId = "paired-phone",
            authToken = "valid_token_0123456789abcdef0123456789abcdef",
            certFingerprintSha256 = validFingerprint,
            pairedAtMs = System.currentTimeMillis()
        )

        val client = LanWindowsAgentClient(
            credential = cred,
            okHttpClient = okHttp,
            useTls = false,
            allowLoopbackForTest = true,
            baseReconnectDelayMs = 150L
        )

        try {
            client.connect()

            assertTrue(
                "Expected automatic reconnection after WebSocket drop",
                reconnectedLatch.await(5, TimeUnit.SECONDS)
            )

            var wait = 0
            while (client.lastConfirmedState.value?.masterVolume != 74 && wait < 30) {
                delay(100)
                wait++
            }

            assertEquals(ConnectionState.CONNECTED, client.connectionState.value)
            assertEquals("WIN10-RECONNECTED", client.lastConfirmedState.value?.pcName)
            assertEquals(74, client.lastConfirmedState.value?.masterVolume)
        } finally {
            client.disconnect()
            runCatching { secondServerWs.get()?.close(1000, "done") }
            okHttp.dispatcher.executorService.shutdownNow()
            okHttp.connectionPool.evictAll()
            server.shutdown()
        }
    }
}
