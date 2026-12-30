// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.update

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** The downloaded APK does not match the hash the release published. */
class ChecksumMismatchException(
    message: String,
) : IOException(message)

/** Streams a release APK into [directory], checking its SHA-256 against the release's `SHA256SUMS.txt`. */
class ApkDownloader(
    private val client: Call.Factory,
    private val checker: UpdateChecker,
    private val directory: File,
) {
    /**
     * Returns the verified APK. On a hash mismatch, any other failure or cancellation the file is deleted.
     * [onProgress] receives bytes read and total bytes (-1 when unknown).
     */
    suspend fun download(
        update: UpdateCheck.Available,
        onProgress: (bytes: Long, total: Long) -> Unit,
    ): File {
        val expected =
            parseSha256Sums(checker.fetchText(update.sumsUrl))[update.apkName]
                ?: throw IOException("$SHA256SUMS_NAME has no entry for ${update.apkName}")
        return withContext(Dispatchers.IO) {
            directory.deleteRecursively()
            directory.mkdirs()
            val file = File(directory, update.apkName)
            try {
                val actual = streamTo(file, update.apkUrl, onProgress)
                if (actual != expected) throw ChecksumMismatchException("Expected $expected, got $actual")
                file
            } catch (e: Throwable) {
                file.delete()
                throw e
            }
        }
    }

    /** Writes [url] to [file] and returns the SHA-256 of what was written, in lowercase hex. */
    private suspend fun streamTo(
        file: File,
        url: String,
        onProgress: (Long, Long) -> Unit,
    ): String =
        coroutineScope {
            val digest = MessageDigest.getInstance("SHA-256")
            val call = client.newCall(Request.Builder().url(url).build())
            // a read waits for as long as the network does: only closing the connection ends it
            val closeOnCancel =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        call.cancel()
                    }
                }
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
                val total = response.body.contentLength()
                val buffer = ByteArray(BUFFER_SIZE)
                var bytes = 0L
                response.body.byteStream().use { input ->
                    file.outputStream().use { output ->
                        while (true) {
                            val n = input.read(buffer)
                            // after the read, which may have waited: nothing is reported once cancelled
                            ensureActive()
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            bytes += n
                            onProgress(bytes, total)
                        }
                    }
                }
            }
            closeOnCancel.cancel()
            digest.digest().joinToString("") { "%02x".format(it) }
        }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
    }
}
