// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.scheduling

import android.content.Context
import anki.zz_hayaki.RwkvModel
import anki.zz_hayaki.RwkvStatusResponse
import anki.zz_hayaki.RwkvWeights
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.web.HttpFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * RWKV scheduling ([ADR-0009](../../../../../../../../docs/adr/0009-opt-in-rwkv-scheduling.md)).
 *
 * The switch is the synced collection config key [CONFIG_KEY]. The Engine keeps the
 * model state and builds the review queue; the app downloads the weights, starts
 * preparation and shows the status.
 */
object RwkvScheduling {
    const val CONFIG_KEY = "hayakiRwkvScheduling"

    /** Synced boolean, false when absent: RWKV chooses the day's review cards once, at the first study of the day. */
    const val DAILY_LIST_CONFIG_KEY = "hayakiRwkvDailyList"

    private const val MAX_PREPARE_POLLS = 480
    private const val MAX_PREPARE_RETRIES = 2
    private val downloadMutex = Mutex()

    enum class Download { NONE, RUNNING, FAILED }

    private val currentDownload = MutableStateFlow(Download.NONE)

    /** The download of the weights, or how the last one ended. The Engine does not know of it, and stays at NOT_PREPARED. */
    val download: StateFlow<Download> = currentDownload

    /** Shared by every collection, outside the collection folder. */
    fun weightsDirectory(context: Context): File = File(context.filesDir, "rwkv")

    internal fun RwkvWeights.accepts(bytes: ByteArray): Boolean =
        bytes.size.toLong() == size &&
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } == sha256

    internal fun RwkvWeights.acceptsFile(file: File): Boolean {
        if (!file.isFile || file.length() != size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(64 * 1024).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == sha256
    }

    /**
     * Downloads [weights], the file of the chosen model, here rather than in the Engine,
     * so the download never holds the collection queue. Streams directly to disk while
     * hashing so the 11 MB Big model never spikes JVM heap.
     */
    private suspend fun ensureWeights(
        context: Context,
        weights: RwkvWeights,
    ) = downloadMutex.withLock {
        withContext(Dispatchers.IO) {
            val dir = weightsDirectory(context)
            val file = File(dir, weights.fileName)
            if (weights.acceptsFile(file)) {
                currentDownload.value = Download.NONE
                return@withContext
            }
            dir.mkdirs()
            val part = File(dir, "${weights.fileName}.${UUID.randomUUID()}.part")
            val client = HttpFetcher.getOkHttpBuilder(false).build()
            currentDownload.value = Download.RUNNING
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                var totalBytes = 0L
                client.newCall(Request.Builder().url(weights.url).build()).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("RWKV weights: HTTP ${response.code}")
                    DigestInputStream(response.body.byteStream(), digest).use { input ->
                        part.outputStream().buffered(64 * 1024).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                totalBytes += read
                            }
                        }
                    }
                }
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                if (totalBytes != weights.size || hash != weights.sha256) {
                    throw IOException("RWKV weights: size or SHA-256 does not match")
                }
                if (!part.renameTo(file)) {
                    file.delete()
                    if (!part.renameTo(file)) throw IOException("RWKV weights: could not save")
                }
                currentDownload.value = Download.NONE
            } catch (e: Exception) {
                part.delete()
                currentDownload.value = Download.FAILED
                throw e
            }
        }
    }

    suspend fun status(): RwkvStatusResponse = withCol { backend.rwkvStatus() }

    /** Downloads the weights if needed and starts preparing the open collection. */
    suspend fun prepare(context: Context): RwkvStatusResponse {
        ensureWeights(context, status().weights)
        val dir = weightsDirectory(context).absolutePath
        return withCol { backend.prepareRwkv(dir) }
    }

    /** Switched on, it needs [prepare] too. */
    suspend fun setEnabled(enabled: Boolean) {
        withCol { config.set(CONFIG_KEY, enabled) }
    }

    suspend fun dailyList(): Boolean = withCol { config.get(DAILY_LIST_CONFIG_KEY, false) } ?: false

    suspend fun setDailyList(enabled: Boolean) {
        withCol { config.set(DAILY_LIST_CONFIG_KEY, enabled) }
    }

    /** Chooses the model, which syncs with the collection. With the switch on, it needs [prepare] too. */
    suspend fun setModel(model: RwkvModel): RwkvStatusResponse = withCol { backend.setRwkvModel(model) }

    /** Wait outside the collection lock while the backend restores or replays the model. */
    suspend fun prepareIfEnabled(context: Context) {
        var current = status()
        if (current.enabled && current.state == RwkvStatusResponse.State.FAILED) current = prepare(context)
        var pollDelayMs = 16L
        var prepareRetries = 0
        var polls = 0
        while (current.enabled && polls < MAX_PREPARE_POLLS) {
            polls++
            when (current.state) {
                RwkvStatusResponse.State.READY -> return
                RwkvStatusResponse.State.NOT_PREPARED -> {
                    if (prepareRetries >= MAX_PREPARE_RETRIES) {
                        throw IOException("RWKV preparation did not start after $MAX_PREPARE_RETRIES attempts")
                    }
                    prepareRetries++
                    current = prepare(context)
                }
                RwkvStatusResponse.State.PREPARING -> {
                    delay(pollDelayMs)
                    pollDelayMs = (pollDelayMs * 2).coerceAtMost(250)
                    current = status()
                }
                else -> throw IOException(current.error)
            }
        }
    }
}
