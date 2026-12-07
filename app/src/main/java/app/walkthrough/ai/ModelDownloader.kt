package app.walkthrough.ai

import kotlinx.coroutines.CancellationException
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.FilterInputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class ModelNetworkException : IOException("Model download connection failed")

/** One operation's cancellation handle; cancellation also aborts an in-flight socket read. */
internal class ModelDownloadCancellation {
    @Volatile private var cancelled = false
    private var call: Call? = null

    fun check() {
        if (cancelled) throw CancellationException("Model download cancelled")
    }

    @Synchronized
    fun attach(value: Call) {
        check()
        call = value
    }

    @Synchronized
    fun detach(value: Call) {
        if (call === value) call = null
    }

    /** Mark synchronously, then let the caller close the captured call on an IO worker. */
    @Synchronized
    fun cancel(): Call? {
        cancelled = true
        return call.also { call = null }
    }
}

internal object ModelDownloader {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followSslRedirects(false) // Permit HF's HTTPS CDN redirects, never an HTTP downgrade.
        .retryOnConnectionFailure(false) // Retry is explicit in the settings screen.
        .build()

    fun fetch(
        asset: ModelDownloadAsset,
        files: ModelDownloadFiles,
        cancellation: ModelDownloadCancellation,
        progress: (Long) -> Unit,
    ) {
        cancellation.check()
        val call = client.newCall(
            Request.Builder()
                .url(ModelDownloadCatalog.BASE_URL + asset.remoteName)
                .header("Accept-Encoding", "identity")
                .build(),
        )
        try {
            cancellation.attach(call)
            network { call.execute() }.use { response ->
                cancellation.check()
                if (response.code != 200) throw ModelNetworkException()
                val body = response.body ?: throw ModelNetworkException()
                val length = body.contentLength()
                if (length >= 0 && length != asset.size) throw ModelIntegrityException()
                // Distinguish read/network failures from write/storage failures, without retaining URLs.
                val input = object : FilterInputStream(body.byteStream()) {
                    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                        network { `in`.read(buffer, offset, length) }
                    override fun read(): Int = network { `in`.read() }
                }
                files.receive(asset, input, cancellation::check, progress)
            }
            cancellation.check()
        } finally {
            cancellation.detach(call)
            call.cancel()
        }
    }

    private inline fun <T> network(block: () -> T): T = try {
        block()
    } catch (_: IOException) {
        throw ModelNetworkException()
    }
}
