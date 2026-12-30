// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.update

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import kotlin.time.Duration.Companion.seconds

class ApkDownloaderTest {
    @get:Rule val temp = TemporaryFolder()

    private val apkName = "Hayaki-0.2.4-universal.apk"
    private val apkBytes = ByteArray(200_000) { (it % 251).toByte() }
    private val apkHash = MessageDigest.getInstance("SHA-256").digest(apkBytes).joinToString("") { "%02x".format(it) }
    private val update = UpdateCheck.Available(AppVersion.parse("0.2.4")!!, "", "https://host/apk", apkName, "https://host/sums")

    private fun downloader(sums: String): ApkDownloader {
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(
                    Interceptor { chain ->
                        val url = chain.request().url.toString()
                        val body =
                            when (url) {
                                update.sumsUrl -> sums.toByteArray()
                                update.apkUrl -> apkBytes
                                else -> error("unexpected $url")
                            }
                        Response
                            .Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(body.toResponseBody("application/octet-stream".toMediaType()))
                            .build()
                    },
                ).build()
        return ApkDownloader(client, UpdateChecker(client, "0.2.3"), temp.root.resolve("updates"))
    }

    @Test
    fun `matching hash returns the file and reports progress`() =
        runBlocking {
            var last = 0L
            val file = downloader("$apkHash  $apkName\n").download(update) { bytes, _ -> last = bytes }
            assertThat(file.readBytes().contentEquals(apkBytes), equalTo(true))
            assertThat(last, equalTo(apkBytes.size.toLong()))
        }

    @Test
    fun `hash mismatch deletes the file and fails`() =
        runBlocking {
            val wrong = "0".repeat(64)
            assertThrows(ChecksumMismatchException::class.java) {
                runBlocking { downloader("$wrong  $apkName\n").download(update) { _, _ -> } }
            }
            assertThat(temp.root.resolve("updates/$apkName").exists(), equalTo(false))
        }

    @Test
    fun `an apk missing from the checksums fails without downloading`() =
        runBlocking {
            assertThrows(IOException::class.java) {
                runBlocking { downloader("$apkHash  other.apk\n").download(update) { _, _ -> } }
            }
            assertThat(temp.root.resolve("updates").exists(), equalTo(false))
        }

    @Test
    fun `cancelling ends a download whose connection has stalled`() {
        val cancelled = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            if (exchange.requestURI.path == "/sums") {
                val sums = "$apkHash  $apkName\n".toByteArray()
                exchange.sendResponseHeaders(200, sums.size.toLong())
                exchange.responseBody.use { it.write(sums) }
            } else {
                exchange.sendResponseHeaders(200, apkBytes.size.toLong())
                exchange.responseBody.write(apkBytes, 0, 1000)
                exchange.responseBody.flush()
                cancelled.await()
                exchange.close()
            }
        }
        server.start()
        try {
            val host = "http://127.0.0.1:${server.address.port}"
            val client = OkHttpClient()
            val downloader = ApkDownloader(client, UpdateChecker(client, "0.2.3"), temp.root.resolve("updates"))
            runBlocking {
                val started = CompletableDeferred<Unit>()
                val download =
                    CoroutineScope(Dispatchers.IO).async {
                        downloader.download(update.copy(apkUrl = "$host/apk", sumsUrl = "$host/sums")) { _, _ -> started.complete(Unit) }
                    }
                started.await()

                download.cancel()
                val ended = withTimeoutOrNull(5.seconds) { download.join() }
                cancelled.countDown()

                assertThat("the download ends without the server", ended, equalTo(Unit))
                assertThat(temp.root.resolve("updates/$apkName").exists(), equalTo(false))
            }
        } finally {
            cancelled.countDown()
            server.stop(0)
        }
    }
}
