// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.web

import org.junit.Test
import kotlin.test.assertEquals

class HttpFetcherTest {
    private val client = HttpFetcher.getOkHttpBuilder(fakeUserAgent = false).build()

    @Test
    fun `a connection that stalls fails after half a minute`() {
        assertEquals(30_000, client.connectTimeoutMillis, "connecting")
        assertEquals(30_000, client.readTimeoutMillis, "waiting for data")
        assertEquals(30_000, client.writeTimeoutMillis, "sending")
    }

    @Test
    fun `a slow download may take as long as it needs`() {
        assertEquals(0, client.callTimeoutMillis, "no limit on the whole download")
    }
}
