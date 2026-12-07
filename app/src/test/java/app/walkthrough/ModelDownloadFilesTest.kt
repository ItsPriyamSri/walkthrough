package app.walkthrough

import app.walkthrough.ai.ModelDownloadAsset
import app.walkthrough.ai.ModelDownloadCancellation
import app.walkthrough.ai.ModelDownloadCatalog
import app.walkthrough.ai.ModelDownloadFiles
import app.walkthrough.ai.ModelIntegrityException
import app.walkthrough.ai.ModelSpaceException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ModelDownloadFilesTest {
    @get:Rule val temporary = TemporaryFolder()
    private val firstBytes = "test language model".toByteArray()
    private val secondBytes = "test vision projector".toByteArray()
    private val first = asset("model.gguf", firstBytes)
    private val second = asset("mmproj.gguf", secondBytes)
    private val assets = listOf(first, second)
    private fun files(revision: String = "test-revision") = ModelDownloadFiles(temporary.root, assets, revision)

    @Test fun `pinned catalog matches approved bytes and hashes`() {
        assertEquals("72e986006ef53e37cdd3f6d4241c90b0f01df376", ModelDownloadCatalog.REVISION)
        assertEquals(545590272L, ModelDownloadCatalog.totalBytes)
        assertEquals(listOf("model.gguf", "mmproj.gguf"), ModelDownloadCatalog.assets.map { it.localName })
        assertEquals(436806912L, ModelDownloadCatalog.assets[0].size)
        assertEquals(108783360L, ModelDownloadCatalog.assets[1].size)
        assertEquals("9d4612de6a42214499e301494a3ecc2be0abdd9de44e663bda63f1152fad1bf4", ModelDownloadCatalog.assets[0].sha256)
        assertEquals("d1eb8b6b23979205fdf63703ed10f788131a3f812c7b1f72e0119d5d81295150", ModelDownloadCatalog.assets[1].sha256)
        assertTrue(ModelDownloadCatalog.BASE_URL.contains("/resolve/${ModelDownloadCatalog.REVISION}/"))
    }

    @Test fun `complete pair needs activation and survives a new file store`() {
        val files = files()
        files.receive(first, firstBytes.inputStream())
        assertFalse(files.hasActivation())
        files.receive(second, secondBytes.inputStream())
        assertFalse(files.hasActivation())
        assertTrue(assets.all { files.verify(it) })
        files.activate()
        val recovered = files()
        assertTrue(recovered.hasActivation())
        assertTrue(assets.all { recovered.verify(it) })
        assertFalse(File(temporary.root, "ready.part").exists())
    }

    @Test fun `activation marker alone cannot make missing files ready`() {
        files().activate()
        assertFalse(files().hasActivation())
        assertFalse(files().verify(first))
    }

    @Test fun `revision mismatch rejects activation`() {
        val files = files()
        files.receive(first, firstBytes.inputStream())
        files.receive(second, secondBytes.inputStream())
        files.activate()
        assertFalse(files("different-revision").hasActivation())
    }

    @Test fun `truncated response is rejected and temp file removed`() {
        val files = files()
        assertThrows(ModelIntegrityException::class.java) {
            files.receive(first, firstBytes.dropLast(1).toByteArray().inputStream())
        }
        assertFalse(files.file(first).exists())
        assertFalse(files.partial(first).exists())
        assertFalse(files.hasActivation())
    }

    @Test fun `oversized response is bounded and rejected`() {
        val files = files()
        assertThrows(ModelIntegrityException::class.java) {
            files.receive(first, (firstBytes + byteArrayOf(1)).inputStream())
        }
        assertFalse(files.file(first).exists())
        assertFalse(files.partial(first).exists())
    }

    @Test fun `same length wrong hash never publishes final file`() {
        val files = files()
        val corrupted = firstBytes.clone().also { it[0] = 0 }
        assertThrows(ModelIntegrityException::class.java) { files.receive(first, corrupted.inputStream()) }
        assertFalse(files.file(first).exists())
        assertFalse(files.hasActivation())
    }

    @Test fun `recovery hashes complete files rather than trusting size or marker`() {
        val files = files()
        files.receive(first, firstBytes.inputStream())
        files.receive(second, secondBytes.inputStream())
        files.activate()
        files.file(first).writeBytes(firstBytes.clone().also { it[0] = 0 })
        val recovered = files()
        assertFalse(recovered.verify(first))
        recovered.invalidate()
        assertFalse(recovered.hasActivation())
        assertTrue(recovered.verify(second))
    }

    @Test fun `interrupted download preserves complete file but discards partial bytes`() {
        val files = files()
        files.receive(first, firstBytes.inputStream())
        files.partial(second).writeBytes(secondBytes.take(4).toByteArray())
        val recovered = files()
        assertTrue(recovered.hasArtifacts())
        assertTrue(recovered.verify(first))
        assertFalse(recovered.verify(second))
        recovered.discardIncomplete(listOf(second))
        assertFalse(recovered.partial(second).exists())
        assertArrayEquals(firstBytes, recovered.file(first).readBytes())
        recovered.receive(second, secondBytes.inputStream())
        recovered.activate()
        assertTrue(recovered.hasActivation())
    }

    @Test fun `cancellation removes partial bytes and never activates`() {
        val files = files()
        val cancellation = ModelDownloadCancellation()
        assertThrows(CancellationException::class.java) {
            files.receive(first, firstBytes.inputStream(), cancellation::check) { cancellation.cancel() }
        }
        assertFalse(files.file(first).exists())
        assertFalse(files.partial(first).exists())
        assertFalse(files.hasActivation())
    }

    @Test fun `cancellation during saved file verification is propagated`() {
        val files = files()
        files.receive(first, firstBytes.inputStream())
        assertThrows(CancellationException::class.java) {
            files.verify(first) { throw CancellationException() }
        }
        assertTrue(files.verify(first))
    }

    @Test fun `network read failure leaves reusable completed model untouched`() {
        val files = files()
        files.receive(first, firstBytes.inputStream())
        val broken = object : InputStream() {
            override fun read(): Int = throw IOException("simulated read failure")
        }
        assertThrows(IOException::class.java) { files.receive(second, broken) }
        assertTrue(files.verify(first))
        assertFalse(files.partial(second).exists())
        assertFalse(files.hasActivation())
    }

    @Test fun `progress finishes at exact asset size`() {
        var progress = 0L
        files().receive(first, firstBytes.inputStream(), onProgress = { progress = it })
        assertEquals(first.size, progress)
    }

    @Test fun `space check includes safety reserve and accepts exact boundary`() {
        val files = files()
        assertThrows(ModelSpaceException::class.java) {
            files.requireSpace(first.size, first.size + ModelDownloadFiles.RESERVE_BYTES - 1)
        }
        files.requireSpace(first.size, first.size + ModelDownloadFiles.RESERVE_BYTES)
    }

    @Test fun `cancel captures active call and prevents subsequent call attachment`() {
        val cancellation = ModelDownloadCancellation()
        val call = OkHttpClient().newCall(Request.Builder().url("https://example.invalid").build())
        cancellation.attach(call)
        val captured = cancellation.cancel()
        assertEquals(call, captured)
        captured!!.cancel()
        assertTrue(call.isCanceled())
        assertThrows(CancellationException::class.java) { cancellation.check() }
        assertThrows(CancellationException::class.java) { cancellation.attach(call) }
    }

    @Test fun `cancel aborts an actual blocked response body read`() {
        val executor = Executors.newFixedThreadPool(2)
        val releaseServer = CountDownLatch(1)
        val readingBody = CountDownLatch(1)
        val cancellation = ModelDownloadCancellation()
        ServerSocket(0).use { server ->
            val serving = executor.submit {
                server.accept().use { socket ->
                    // Read only request headers; deliberately never supply the promised body.
                    val reader = socket.getInputStream().bufferedReader()
                    while (!reader.readLine().isNullOrEmpty()) Unit
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 200 OK\r\nContent-Length: 128\r\n\r\n".toByteArray())
                        flush()
                    }
                    releaseServer.await(10, TimeUnit.SECONDS)
                }
            }
            val call = OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build().newCall(
                Request.Builder().url("http://127.0.0.1:${server.localPort}/model").build(),
            )
            cancellation.attach(call)
            try {
                val reading = executor.submit<Boolean> {
                    try {
                        call.execute().use { response ->
                            readingBody.countDown()
                            response.body!!.byteStream().read()
                        }
                        false
                    } catch (_: IOException) {
                        true
                    }
                }
                assertTrue("Response headers should arrive", readingBody.await(5, TimeUnit.SECONDS))
                cancellation.cancel()!!.cancel()
                assertTrue("Cancel should abort IO, not wait for the read timeout", reading.get(5, TimeUnit.SECONDS))
            } finally {
                call.cancel()
                releaseServer.countDown()
                try {
                    serving.get(5, TimeUnit.SECONDS)
                } finally {
                    server.close()
                    executor.shutdownNow()
                }
            }
        }
    }

    private fun asset(name: String, bytes: ByteArray) = ModelDownloadAsset(
        remoteName = name,
        localName = name,
        size = bytes.size.toLong(),
        sha256 = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) },
    )
}
