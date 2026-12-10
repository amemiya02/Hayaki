// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import anki.zz_hayaki.RwkvStatusResponse.State
import anki.zz_hayaki.rwkvStatusResponse
import anki.zz_hayaki.rwkvWeights
import com.ichi2.anki.deckpicker.BackgroundImage
import com.ichi2.anki.scheduling.RwkvScheduling
import com.ichi2.anki.scheduling.RwkvScheduling.acceptsFile
import com.ichi2.anki.update.ApkVariant
import com.ichi2.anki.update.AppVersion
import com.ichi2.anki.update.UpdateCheck
import com.ichi2.anki.update.isCheckDue
import com.ichi2.anki.update.nextLastCheckMillis
import com.ichi2.anki.update.parseSha256Sums
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.mockkObject
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.random.Random

/**
 * Property-based & counterexample regression suite covering historical Android
 * bugs and hidden unstated assumptions across updater, Range parsing, RWKV
 * weight caching, and background opacity math.
 */
class HayakiInvariantsTest {
    @Test
    fun `counterexample - AppVersion rejects double vV prefix and satisfies total order`() {
        listOf("vV0.3.5", "VV1.0.0", "vv0.1", "v", "V", "", "0..1", "1.-2").forEach { bad ->
            assertNull("Must reject '$bad'", AppVersion.parse(bad))
        }
        val rng = Random(0x000305)
        val versions =
            List(120) {
                val len = rng.nextInt(1, 5)
                val parts = List(len) { rng.nextInt(0, 20) }
                val prefix = if (rng.nextBoolean()) "v" else ""
                AppVersion.parse(prefix + parts.joinToString("."))!!
            }
        for (a in versions.take(40)) {
            assertEquals(0, a.compareTo(a))
            for (b in versions.take(40)) {
                val ab = a.compareTo(b)
                val ba = b.compareTo(a)
                assertEquals(-Integer.signum(ba), Integer.signum(ab))
                if (ab == 0) {
                    assertEquals(a, b)
                    assertEquals(a.hashCode(), b.hashCode())
                }
            }
        }
    }

    @Test
    fun `counterexample - ApkVariant rejects zero and negative versionCodes`() {
        listOf(Long.MIN_VALUE, -300_000_001L, -1L, 0L, 500_000_001L, 999_999_999L).forEach { bad ->
            assertNull("Must reject versionCode=$bad", ApkVariant.of(bad))
        }
        assertEquals(ApkVariant.UNIVERSAL, ApkVariant.of(1L))
        assertEquals(ApkVariant.ARM64_V8A, ApkVariant.of(300_000_001L))
    }

    @Test
    fun `counterexample - parseSha256Sums handles dot-slash prefixes and nextLastCheckMillis never goes negative`() {
        val hash = "a1".repeat(32)
        val sums = parseSha256Sums("$hash  ./Hayaki-0.3.6-arm64-v8a.apk\n$hash\t*./Hayaki-0.3.6-universal.apk\n")
        assertEquals(hash, sums["Hayaki-0.3.6-arm64-v8a.apk"])
        assertEquals(hash, sums["Hayaki-0.3.6-universal.apk"])

        val earlyNow = 10_000L
        val recorded = nextLastCheckMillis(UpdateCheck.Failed("offline"), earlyNow)
        assertTrue("nextLastCheckMillis must be >= 0 (got $recorded)", recorded >= 0L)
        assertFalse(isCheckDue(recorded, earlyNow))
    }

    @Test
    fun `property - RangeHeader parseOrNull handles RFC 7233 suffix, multi-range, empty file, and fuzz without throwing`() {
        // Suffix byte range
        assertEquals(RangeHeader(500L, 999L), RangeHeader.parseOrNull("bytes=-500", 1000L))
        // Suffix larger than file clamps to 0
        assertEquals(RangeHeader(0L, 99L), RangeHeader.parseOrNull("bytes=-500", 100L))
        // Multi-range takes first valid range instead of crashing
        assertEquals(RangeHeader(0L, 10L), RangeHeader.parseOrNull("bytes=0-10, 20-30", 1000L))
        // Open-ended range
        assertEquals(RangeHeader(42L, 999L), RangeHeader.parseOrNull("bytes=42-", 1000L))
        // End past EOF clamps to lastByte
        assertEquals(RangeHeader(10L, 99L), RangeHeader.parseOrNull("bytes=10-9999", 100L))
        // Empty file, inverted range, out-of-bounds, malformed headers -> null (never crash!)
        listOf(
            "bytes=0-0" to 0L,
            "bytes=100-50" to 1000L,
            "bytes=1000-1005" to 1000L,
            "bytes=-0" to 1000L,
            "bytes=abc-def" to 1000L,
            "items=0-10" to 1000L,
            "" to 1000L,
            "bytes=-" to 1000L,
        ).forEach { (hdr, len) ->
            assertNull("Expected null for '$hdr' (len=$len)", RangeHeader.parseOrNull(hdr, len))
        }

        // Fuzz 200 random ranges against random file lengths
        val rng = Random(0x7233)
        for (i in 0 until 200) {
            val len = rng.nextLong(1L, 10_000L)
            val start = rng.nextLong(0L, len)
            val end = rng.nextLong(start, len + 500L)
            val parsed = RangeHeader.parseOrNull("bytes=$start-$end", len)
            assertNotNull(parsed)
            assertTrue(parsed!!.start in 0L until len)
            assertTrue(parsed.end in parsed.start until len)
        }
    }

    @Test
    fun `counterexample - RwkvScheduling acceptsFile rejects same-size corrupted cache and bounds stuck retries`() =
        runTest {
            val good = "valid-rwkv-weights-bytes".toByteArray()
            val bad = "XXXXX-rwkv-weights-bytes".toByteArray()
            assertEquals(good.size, bad.size)
            val sha = MessageDigest.getInstance("SHA-256").digest(good).joinToString("") { "%02x".format(it) }
            val w =
                rwkvWeights {
                    fileName = "test.bin"
                    sha256 = sha
                    size = good.size.toLong()
                }
            val tmp = File.createTempFile("rwkv-test", ".bin")
            try {
                tmp.writeBytes(bad)
                assertFalse("Same-size corrupted file must be rejected", w.acceptsFile(tmp))
                tmp.writeBytes(good)
                assertTrue("Valid file must be accepted", w.acceptsFile(tmp))
            } finally {
                tmp.delete()
            }

            // Stuck NOT_PREPARED must terminate with IOException instead of infinite loop
            val stuck =
                rwkvStatusResponse {
                    enabled = true
                    state = State.NOT_PREPARED
                }
            mockkObject(RwkvScheduling) {
                coEvery { RwkvScheduling.status() } returns stuck
                coEvery { RwkvScheduling.prepare(any()) } returns stuck
                var threw = false
                try {
                    RwkvScheduling.prepareIfEnabled(mockk())
                } catch (_: IOException) {
                    threw = true
                }
                assertTrue("Stuck NOT_PREPARED must fail cleanly instead of looping forever", threw)
            }
        }

    @Test
    fun `property - BackgroundImage imageAlpha is monotonic and clamped to 0 to 255`() {
        var prev = 0
        for (pct in -50..150) {
            val alpha = BackgroundImage.imageAlpha(pct)
            assertTrue(alpha in 0..255)
            assertTrue(alpha >= prev)
            prev = alpha
        }
        assertEquals(0, BackgroundImage.imageAlpha(0))
        assertEquals(255, BackgroundImage.imageAlpha(100))
    }
}
