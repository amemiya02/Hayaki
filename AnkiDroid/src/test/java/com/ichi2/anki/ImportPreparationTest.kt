// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentProvider
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.common.crashreporting.CrashReportService
import com.ichi2.anki.common.crashreporting.CrashReporter
import com.ichi2.anki.pages.CsvImporter
import com.ichi2.utils.ImportResult
import com.ichi2.utils.ImportUtils
import com.ichi2.utils.TextEncoding
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Preparation reports copy failures; UI dispatch uses the prepared path. */
@RunWith(AndroidJUnit4::class)
class ImportPreparationTest : RobolectricTest() {
    private lateinit var originalCrashReporter: CrashReporter
    private val crashReporter = mock<CrashReporter>()

    @Before
    fun captureCrashReports() {
        originalCrashReporter = CrashReportService.getReporter()
        CrashReportService.setReporter(crashReporter)
    }

    @After
    fun restoreCrashReporter() {
        CrashReportService.setReporter(originalCrashReporter)
    }

    @Test
    fun `missing text source returns failure without opening the importer`() {
        val activity = importActivity()
        val missingFile = File(tempFolder.root, "deleted.csv")
        val uri = textSource("deleted.csv") { missingFile.inputStream() }

        val result = ImportUtils.prepareImport(activity, Intent(Intent.ACTION_VIEW, uri))

        val failure = assertIs<ImportResult.Failure>(result)
        assertIs<FileNotFoundException>(failure.exception)
        assertEquals(activity.getString(CommonString.import_error_copy_to_cache_title), failure.title)
        assertNull(shadowOf(activity).nextStartedActivity)
        verifyNoInteractions(crashReporter)
    }

    @Test
    fun `unreadable text source returns failure and reports the copy error`() {
        val activity = importActivity()
        val exception = IOException("Could not read selected text file")
        val uri =
            textSource("unreadable.tsv") {
                object : InputStream() {
                    override fun read(): Int = throw exception
                }
            }

        val result = ImportUtils.prepareImport(activity, Intent(Intent.ACTION_VIEW, uri))

        val failure = assertIs<ImportResult.Failure>(result)
        assertEquals(exception, failure.exception)
        assertEquals(activity.getString(CommonString.import_error_copy_to_cache_title), failure.title)
        assertNull(shadowOf(activity).nextStartedActivity)
        verify(crashReporter).sendExceptionReport(exception, "ImportUtils", null, false)
    }

    @Test
    fun `text import copies bytes and opens the raw cached path before returning`() {
        val activity = importActivity()
        val fileName = "notes 好 + %.csv"
        val contents = "front,back\nhello,world\n"
        val uri = textSource(fileName) { contents.byteInputStream() }

        val result = ImportUtils.prepareImport(activity, Intent(Intent.ACTION_VIEW, uri))

        activity.openImport(assertIs<ImportResult.Success>(result))
        val cachedFile = File(activity.cacheDir, fileName)
        assertEquals(contents, cachedFile.readText())
        val intent = assertNotNull(shadowOf(activity).nextStartedActivity)
        assertEquals(cachedFile.absolutePath, csvImportPath(intent))
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun `preparation copies text without opening the importer`() {
        val activity = importActivity()
        val contents = "front,back"
        val uri = textSource("notes.csv") { contents.byteInputStream() }

        val result = assertIs<ImportResult.Success>(ImportUtils.prepareImport(activity, Intent(Intent.ACTION_VIEW, uri)))

        assertEquals(uri, result.file.source.uri)
        assertEquals(File(activity.cacheDir, "notes.csv").absolutePath, result.path)
        assertEquals(contents, File(result.path).readText())
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun `text saved by Chinese Excel becomes UTF-8`() {
        // longer than a read buffer, with Characters of two bytes across its end
        val contents = "单词,意思\n" + "苹果,りんご a\n".repeat(5_000)

        assertConverted(contents, contents.toByteArray(charset("GBK")), TextEncoding.GB18030)
    }

    @Test
    fun `text saved by Japanese Excel becomes UTF-8 in a Japanese app`() {
        RuntimeEnvironment.setQualifiers("ja")
        val contents = "単語,意味\n林檎,①りんご\n"
        val bytes = contents.toByteArray(charset("windows-31j"))
        assertNotEquals(contents, String(bytes, charset("GB18030")), "also valid Chinese")

        assertConverted(contents, bytes, TextEncoding.SHIFT_JIS)
    }

    @Test
    fun `Chinese text which cannot be Japanese is read as Chinese in a Japanese app`() {
        RuntimeEnvironment.setQualifiers("ja")
        val contents = "你好,世界\n"

        assertConverted(contents, contents.toByteArray(charset("GBK")), TextEncoding.GB18030)
    }

    @Test
    fun `text saved by Excel as Unicode text becomes UTF-8`() {
        val contents = "单词\t意思\r\n苹果\t林檎 🍎\r\n"

        assertConverted(contents, byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + contents.toByteArray(Charsets.UTF_16LE), TextEncoding.UTF_16)
        assertConverted(contents, byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + contents.toByteArray(Charsets.UTF_16BE), TextEncoding.UTF_16)
    }

    @Test
    fun `a UTF-8 file stays as it is`() {
        val contents = "单词,意思\r\n林檎,りんご\n"
        for (bytes in listOf(contents.toByteArray(), "\uFEFF$contents".toByteArray(), byteArrayOf())) {
            val result = assertIs<ImportResult.Success>(prepareText(bytes))

            assertContentEquals(bytes, File(result.path).readBytes())
            assertNull(result.convertedFrom)
        }
    }

    @Test
    fun `text in no known encoding asks for a UTF-8 file`() {
        val western = "caf\u00e9,co\u00f9\n".toByteArray(Charsets.ISO_8859_1)
        val cutUtf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x61)
        for ((language, message) in listOf(
            "en" to "Selected file was not in UTF-8 format. Save it as UTF-8",
            "zh-rCN" to "选择的文件不是 UTF-8 格式的。请将其另存为 UTF-8",
            "ja" to "選択したファイルは UTF-8 形式ではありません。UTF-8",
        )) {
            RuntimeEnvironment.setQualifiers(language)
            for (bytes in listOf(western, cutUtf16)) {
                val failure = assertIs<ImportResult.Failure>(prepareText(bytes))

                assertContains(failure.humanReadableMessage, message)
                assertNull(failure.toDebugInfo(), "nothing for a developer to look at")
            }
        }
        verifyNoInteractions(crashReporter)
    }

    /** Asserts that [bytes] are cached as UTF-8 [contents], which the Engine reads, and that [encoding] is named */
    private fun assertConverted(
        contents: String,
        bytes: ByteArray,
        encoding: TextEncoding,
    ) {
        val result = assertIs<ImportResult.Success>(prepareText(bytes))

        assertEquals(encoding, result.convertedFrom)
        assertEquals(contents, File(result.path).readText())
        val metadata = col.getCsvMetadata(result.path, delimiter = null)
        assertEquals(2, metadata.previewList.first().valsCount)
        val leftovers = targetContext.cacheDir.listFiles { file -> file.extension == "tmp" }
        assertEquals(0, leftovers?.size, "temporary files left")
    }

    private fun prepareText(bytes: ByteArray): ImportResult {
        val uri = textSource("notes.csv") { bytes.inputStream() }
        return ImportUtils.prepareImport(importActivity(), Intent(Intent.ACTION_VIEW, uri))
    }

    @Test
    fun `failure to launch text importer propagates to the caller`() {
        val activity = spy(importActivity())
        val exception = ActivityNotFoundException("Importer could not be opened")
        doThrow(exception).whenever(activity).startActivity(any())
        val uri = textSource("notes.csv") { "front,back".byteInputStream() }

        val result = ImportUtils.prepareImport(activity, Intent(Intent.ACTION_VIEW, uri))

        assertEquals(
            exception,
            assertFailsWith<ActivityNotFoundException> { activity.openImport(assertIs<ImportResult.Success>(result)) },
        )
        verifyNoInteractions(crashReporter)
    }

    private fun importActivity(): Activity {
        val controller = Robolectric.buildActivity(Activity::class.java).create()
        saveControllerForCleanup(controller)
        return controller.get()
    }

    private fun textSource(
        fileName: String,
        open: () -> InputStream,
    ): Uri {
        val uri = "content://import/document/123".toUri()
        val provider = mock<ContentProvider>()
        whenever(provider.query(any(), anyOrNull(), anyOrNull<String>(), anyOrNull(), anyOrNull())).thenAnswer {
            MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(fileName)) }
        }
        whenever(provider.getType(uri)).thenReturn("text/csv")
        ShadowContentResolver.registerProviderInternal("import", provider)
        shadowOf(targetContext.contentResolver).registerInputStreamSupplier(uri) { open() }
        return uri
    }
}

internal fun csvImportPath(entry: Intent): String {
    assertEquals(DeckPicker::class.java.name, entry.component?.className)
    val screen = assertNotNull(IntentCompat.getParcelableExtra(entry, DeckPicker.EXTRA_ENTRY_SCREEN, Intent::class.java))
    assertEquals(CsvImporter::class.java.name, screen.getStringExtra(SingleFragmentActivity.EXTRA_FRAGMENT_NAME))
    return assertNotNull(screen.getBundleExtra(SingleFragmentActivity.EXTRA_FRAGMENT_ARGS)?.getString("filePath"))
}
