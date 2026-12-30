// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.update

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CommonString
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.web.HttpFetcher
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

@RunWith(AndroidJUnit4::class)
class UpdateViewModelTest : RobolectricTest() {
    private val apk = HeldBody()

    @Before
    fun answerWithUpdate() {
        val client =
            OkHttpClient.Builder().addInterceptor { chain ->
                val body: ResponseBody =
                    when (chain.request().url.encodedPath) {
                        "/apk" -> apk.buffer().asResponseBody("application/octet-stream".toMediaType(), 1_000_000)
                        "/sums" -> "${"0".repeat(64)}  Hayaki-99.0.0-universal.apk\n".toResponseBody()
                        else -> """{"tag_name": "v99.0.0"}""".toResponseBody()
                    }
                Response
                    .Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body)
                    .build()
            }
        mockkObject(HttpFetcher, ApkInstaller)
        mockkStatic(::decide)
        every { HttpFetcher.getOkHttpBuilder(any()) } returns client
        every { ApkInstaller.canInstall(any()) } returns true
        // a debug build has no version to compare
        every { decide(any(), any(), any()) } returns
            UpdateCheck.Available(
                AppVersion.parse("99.0.0")!!,
                notes = "",
                apkUrl = "https://host/apk",
                apkName = "Hayaki-99.0.0-universal.apk",
                sumsUrl = "https://host/sums",
            )
    }

    @After
    fun forgetUpdate() {
        apk.release()
        unmockkObject(HttpFetcher, ApkInstaller)
        unmockkStatic(::decide)
    }

    @Test
    fun `a cancelled download does not come back when the network answers`() {
        val viewModel = startDownload()

        viewModel.cancelDownload()
        assertEquals(UpdateUiState.Idle, viewModel.state.value)
        Thread.sleep(100) // progress is shown every 64 ms
        apk.release()
        assertTrue(apk.closed.await(10, TimeUnit.SECONDS), "the download ends")
        advanceRobolectricLooper()

        assertEquals(UpdateUiState.Idle, viewModel.state.value)
    }

    @Test
    fun `a cancelled download does not say that it failed`() {
        val viewModel = startDownload()

        viewModel.cancelDownload()
        apk.release(IOException("connection reset"))
        assertTrue(apk.closed.await(10, TimeUnit.SECONDS), "the download ends")

        assertNull(viewModel.nextMessage())
        assertEquals(UpdateUiState.Idle, viewModel.state.value)
    }

    @Test
    fun `a download which fails says so`() {
        val viewModel = startDownload()

        apk.release(IOException("connection reset"))

        assertEquals(CommonString.update_download_failed, viewModel.nextMessage())
        assertEquals(UpdateUiState.Idle, viewModel.state.value)
    }

    /** @return the message which is shown within a second */
    private fun UpdateViewModel.nextMessage(): Int? =
        (1..100).firstNotNullOfOrNull {
            advanceRobolectricLooper()
            runBlocking { withTimeoutOrNull(10.milliseconds) { messages.first() } }
        }

    /** @return once the download waits for the network, with some progress shown */
    private fun startDownload(): UpdateViewModel {
        val viewModel = UpdateViewModel(ApplicationProvider.getApplicationContext())
        viewModel.checkNow()
        advanceRobolectricLooperUntil { viewModel.state.value is UpdateUiState.Available }
        viewModel.startUpdate()
        advanceRobolectricLooperUntil { apk.waiting.count == 0L }
        assertIs<UpdateUiState.Downloading>(viewModel.state.value)
        return viewModel
    }

    /** Gives a few bytes, and the next ones only after [release] */
    private class HeldBody : Source {
        val waiting = CountDownLatch(1)
        val closed = CountDownLatch(1)
        private val released = CountDownLatch(1)
        private var failure: IOException? = null
        private var reads = 0

        fun release(failure: IOException? = null) {
            this.failure = failure
            released.countDown()
        }

        override fun read(
            sink: Buffer,
            byteCount: Long,
        ): Long {
            if (reads++ > 0) {
                waiting.countDown()
                released.await()
                failure?.let { throw it }
            }
            sink.write(ByteArray(100))
            return 100
        }

        override fun timeout() = Timeout.NONE

        override fun close() = closed.countDown()
    }
}
