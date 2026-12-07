package app.walkthrough.ai

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal data class ModelDownloadAsset(
    val remoteName: String,
    val localName: String,
    val size: Long,
    val sha256: String,
)

/** Revision and LFS sizes/hashes verified against the public Hugging Face model API. */
internal object ModelDownloadCatalog {
    const val REVISION = "72e986006ef53e37cdd3f6d4241c90b0f01df376"
    const val BASE_URL = "https://huggingface.co/ggml-org/SmolVLM-500M-Instruct-GGUF/resolve/$REVISION/"
    val assets = listOf(
        ModelDownloadAsset(
            "SmolVLM-500M-Instruct-Q8_0.gguf", "model.gguf", 436806912L,
            "9d4612de6a42214499e301494a3ecc2be0abdd9de44e663bda63f1152fad1bf4",
        ),
        ModelDownloadAsset(
            "mmproj-SmolVLM-500M-Instruct-Q8_0.gguf", "mmproj.gguf", 108783360L,
            "d1eb8b6b23979205fdf63703ed10f788131a3f812c7b1f72e0119d5d81295150",
        ),
    )
    val totalBytes = assets.sumOf { it.size }
}

internal class ModelIntegrityException : IOException("Model integrity check failed")
internal class ModelSpaceException : IOException("Insufficient model storage")

/** Pure JVM file operations, shared by recovery and download. Never trusts file length alone. */
internal class ModelDownloadFiles(
    private val directory: File,
    private val assets: List<ModelDownloadAsset> = ModelDownloadCatalog.assets,
    revision: String = ModelDownloadCatalog.REVISION,
) {
    private val marker = File(directory, "ready")
    private val markerContents = buildString {
        append("walkthrough-model-v1\n").append(revision).append('\n')
        assets.forEach { append("${it.localName} ${it.size} ${it.sha256}\n") }
    }.toByteArray(Charsets.UTF_8)

    fun file(asset: ModelDownloadAsset) = File(directory, asset.localName)
    fun partial(asset: ModelDownloadAsset) = File(directory, "${asset.localName}.part")

    fun hasArtifacts(): Boolean = marker.exists() || assets.any { file(it).exists() || partial(it).exists() }

    fun hasActivation(): Boolean = marker.isFile && marker.length() == markerContents.size.toLong() &&
        marker.readBytes().contentEquals(markerContents) && assets.all { file(it).length() == it.size }

    fun verify(asset: ModelDownloadAsset, checkCancelled: () -> Unit = {}): Boolean {
        val source = file(asset)
        checkCancelled()
        if (!source.isFile || source.length() != asset.size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        source.inputStream().buffered().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                checkCancelled()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        checkCancelled()
        return digest.hex() == asset.sha256
    }

    fun invalidate() {
        remove(marker)
        remove(File(directory, "ready.part"))
    }

    /** Called only before activation, never while an inference-ready model is in use. */
    fun discardIncomplete(missing: List<ModelDownloadAsset>) {
        assets.forEach { remove(partial(it)) }
        missing.forEach { remove(file(it)) }
    }

    fun requireSpace(bytes: Long, available: Long = directory.usableSpace) {
        // Keep room for metadata and normal app activity; this is not a RAM estimate.
        if (available < bytes + RESERVE_BYTES) throw ModelSpaceException()
    }

    /** Bounded streaming copy; no final file is exposed until size and digest both match. */
    fun receive(
        asset: ModelDownloadAsset,
        input: InputStream,
        checkCancelled: () -> Unit = {},
        onProgress: (Long) -> Unit = {},
    ) {
        val temp = partial(asset)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var count = 0L
            FileOutputStream(temp).use { output ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    checkCancelled()
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    if (count + read > asset.size) throw ModelIntegrityException()
                    output.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    count += read
                    onProgress(count)
                }
                checkCancelled()
                if (count != asset.size || digest.hex() != asset.sha256) throw ModelIntegrityException()
                output.fd.sync()
            }
            checkCancelled()
            atomicMove(temp, file(asset))
        } finally {
            // On cancellation/failure, retry starts this file again; complete files are reused.
            temp.delete()
        }
    }

    /** The caller must have verified every asset in this operation before committing. */
    fun activate() {
        val temp = File(directory, "ready.part")
        FileOutputStream(temp).use {
            it.write(markerContents)
            it.fd.sync()
        }
        atomicMove(temp, marker)
    }

    private fun remove(file: File) {
        if (file.exists() && !file.delete()) throw IOException("Cannot prepare model storage")
    }

    private fun atomicMove(from: File, to: File) {
        // Same filesystem, API 26+. Fail closed rather than fall back to a non-atomic copy.
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }

    companion object {
        const val RESERVE_BYTES = 32L * 1024 * 1024
        private const val BUFFER_SIZE = 64 * 1024
    }
}
