package app.walkthrough.ai

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.OverlappingFileLockException

sealed interface ModelState {
    data object Checking : ModelState
    data class Missing(val interrupted: Boolean = false) : ModelState
    /** Includes already verified, reusable files in the cumulative byte count. */
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long, val fileNumber: Int) : ModelState
    data object Cancelling : ModelState
    data object Cancelled : ModelState
    data object Ready : ModelState
    data class Error(val problem: ModelProblem) : ModelState
}

enum class ModelProblem { NO_SPACE, INTEGRITY, NETWORK, STORAGE, BUSY }

/**
 * Own one instance at application scope and pass it to screens and the native engine.
 * Only application-private, non-backed-up model files are held; no Activity is retained.
 * Construction verifies local files on IO but NEVER starts a network request.
 * Work survives navigation/rotation, not process death; a restart rechecks files and waits
 * for a user tap before fetching anything. Incomplete files restart, complete files are reused.
 * Consumers must await Ready/isReady() before opening model.gguf and mmproj.gguf.
 */
class ModelStore(context: Context) {
    val directory: File = File(context.applicationContext.noBackupFilesDir, "smolvlm-500m-q8")
    private val mutableState = MutableStateFlow<ModelState>(ModelState.Checking)
    val state: StateFlow<ModelState> = mutableState.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val guard = Any()
    private var operation: ModelDownloadCancellation? = null
    private val files = ModelDownloadFiles(directory)

    init {
        start(allowNetwork = false)
    }

    fun download() = start(allowNetwork = true)

    fun cancel() {
        val call = synchronized(guard) {
            val active = operation ?: return
            mutableState.value = ModelState.Cancelling
            active.cancel()
        }
        // Call.cancel persists even if execute has not started, and aborts a blocked read.
        // Keep socket cleanup off the Compose click handler's thread.
        if (call != null) scope.launch { call.cancel() }
    }

    /** Cached verification result; no hashing or network on the calling (possibly UI) thread. */
    fun isReady(): Boolean = state.value == ModelState.Ready

    private fun start(allowNetwork: Boolean) {
        synchronized(guard) {
            if (operation != null || isReady()) return
            val cancellation = ModelDownloadCancellation()
            operation = cancellation
            mutableState.value = ModelState.Checking
            scope.launch {
                val result = try {
                    runOperation(allowNetwork, cancellation)
                } catch (_: CancellationException) {
                    ModelState.Cancelled
                } catch (_: ModelSpaceException) {
                    ModelState.Error(ModelProblem.NO_SPACE)
                } catch (_: ModelIntegrityException) {
                    ModelState.Error(ModelProblem.INTEGRITY)
                } catch (_: ModelNetworkException) {
                    ModelState.Error(ModelProblem.NETWORK)
                } catch (_: ModelBusyException) {
                    ModelState.Error(ModelProblem.BUSY)
                } catch (_: IOException) {
                    ModelState.Error(
                        if (directory.usableSpace < ModelDownloadFiles.RESERVE_BYTES) ModelProblem.NO_SPACE
                        else ModelProblem.STORAGE,
                    )
                } catch (_: SecurityException) {
                    ModelState.Error(ModelProblem.STORAGE)
                }
                synchronized(guard) {
                    // Cancellation-induced IOExceptions must not become misleading network errors.
                    mutableState.value = if (mutableState.value == ModelState.Cancelling) ModelState.Cancelled else result
                    operation = null
                }
            }
        }
    }

    private fun runOperation(allowNetwork: Boolean, cancellation: ModelDownloadCancellation): ModelState {
        cancellation.check()
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create model storage")
        // Also guard accidental duplicate stores/processes; never let two writers mutate the same files.
        RandomAccessFile(File(directory, ".lock"), "rw").use { lockFile ->
            val lock = try {
                lockFile.channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            } ?: throw ModelBusyException()
            lock.use {
                val interrupted = files.hasArtifacts()
                val missing = ModelDownloadCatalog.assets.filterNot { files.verify(it, cancellation::check) }
                cancellation.check()
                if (missing.isEmpty()) {
                    if (!files.hasActivation()) files.activate()
                    return ModelState.Ready
                }
                files.invalidate()
                if (!allowNetwork) return ModelState.Missing(interrupted)

                files.discardIncomplete(missing)
                files.requireSpace(missing.sumOf { it.size })
                var completed = ModelDownloadCatalog.totalBytes - missing.sumOf { it.size }
                missing.forEach { asset ->
                    cancellation.check()
                    files.requireSpace(asset.size)
                    val fileNumber = ModelDownloadCatalog.assets.indexOf(asset) + 1
                    publishProgress(cancellation, completed, fileNumber)
                    var lastUpdate = 0L
                    ModelDownloader.fetch(asset, files, cancellation) { received ->
                        val now = System.nanoTime()
                        if (now - lastUpdate >= 100_000_000L || received == asset.size) {
                            publishProgress(cancellation, completed + received, fileNumber)
                            lastUpdate = now
                        }
                    }
                    completed += asset.size
                }
                cancellation.check()
                // Each reused file was hashed above; each new file was hashed while streaming.
                // The small atomic marker is the commit point for the pair, not either file rename.
                files.activate()
                return ModelState.Ready
            }
        }
    }

    private fun publishProgress(cancellation: ModelDownloadCancellation, bytes: Long, fileNumber: Int) {
        synchronized(guard) {
            cancellation.check()
            mutableState.value = ModelState.Downloading(bytes, ModelDownloadCatalog.totalBytes, fileNumber)
        }
    }

    private class ModelBusyException : IOException("Model storage in use")
}
