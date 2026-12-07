package app.walkthrough

import app.walkthrough.ai.CloudHttpException
import app.walkthrough.ai.OpenAiBackend
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.*
import org.junit.Test

class OpenAiTransportTest {
    private val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
    private val serverCertificates = HandshakeCertificates.Builder().heldCertificate(certificate).build()
    private val clientCertificates = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
    private fun client() = OkHttpClient.Builder()
        .sslSocketFactory(clientCertificates.sslSocketFactory(), clientCertificates.trustManager)
        .followRedirects(false).followSslRedirects(false).build()

    private fun server() = MockWebServer().apply { useHttps(serverCertificates.sslSocketFactory(), false); start() }
    private fun backend(server: MockWebServer, client: OkHttpClient = client()) =
        OpenAiBackend(server.url("/v1/").toString(), "vision-test", "test-key", client = client)

    @Test fun sendsAuthenticatedHttpsRequestAndDecodesCompletion() = runBlocking {
        server().use { server ->
            server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"stop","message":{"content":"{\"objectName\":\"Chair\"}"}}]}"""))
            assertEquals("""{"objectName":"Chair"}""", backend(server).generate("Describe", byteArrayOf(1, 2, 3), 512))
            val request = server.takeRequest(5, TimeUnit.SECONDS)!!
            assertEquals("/v1/chat/completions", request.path)
            assertEquals("Bearer test-key", request.getHeader("Authorization"))
            assertTrue(request.body.readUtf8().contains("data:image/jpeg;base64,AQID"))
        }
    }

    @Test fun refusesRedirectWithoutSendingCredentialsElsewhere() = runBlocking {
        server().use { first ->
            server().use { other ->
                first.enqueue(MockResponse().setResponseCode(307).addHeader("Location", other.url("/stolen")))
                try {
                    backend(first).generate("Private note", null, 64)
                    fail("Redirect must be rejected")
                } catch (e: CloudHttpException) {
                    assertEquals(307, e.status)
                }
                assertEquals(0, other.requestCount)
            }
        }
    }

    @Test fun providerErrorBodyIsNotExposed() = runBlocking {
        server().use { server ->
            server.enqueue(MockResponse().setResponseCode(401).setBody("secret echoed key and prompt"))
            try {
                backend(server).generate("Private note", null, 64)
                fail("401 must fail")
            } catch (e: CloudHttpException) {
                assertEquals(401, e.status)
                assertFalse(e.message.orEmpty().contains("secret"))
            }
        }
    }

    @Test fun cancellationClosesOutstandingRequest() = runBlocking {
        server().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val client = client()
            val request = launch(kotlinx.coroutines.Dispatchers.IO) { backend(server, client).generate("Private note", null, 64) }
            assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            kotlinx.coroutines.withTimeout(5_000) { request.cancelAndJoin() }
            assertTrue(request.isCancelled)
        }
    }

    @Test fun rejectsCleartextBeforeAnyRequest() = runBlocking {
        val backend = OpenAiBackend("http://localhost/v1/", "vision", "secret")
        try {
            backend.generate("Private note", null, 64)
            fail("Cleartext must fail")
        } catch (_: IllegalArgumentException) {
            Unit
        }
    }
}
