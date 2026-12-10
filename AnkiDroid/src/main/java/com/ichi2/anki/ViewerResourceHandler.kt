// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.ichi2.anki.common.annotations.NeedsTest
import com.ichi2.anki.common.storage.CollectionHelper
import com.ichi2.utils.AssetHelper.guessMimeType
import com.ichi2.utils.withFileNameSafe
import timber.log.Timber
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream

private const val RANGE_HEADER = "Range"
private const val MATHJAX_PATH_PREFIX = "/_anki/js/vendor/mathjax/"
private val IMMUTABLE_ASSET_HEADERS = mapOf("Cache-Control" to "public, max-age=31536000, immutable")

class ViewerResourceHandler(
    context: Context,
) {
    private val assetManager = context.assets
    private val mediaDir = CollectionHelper.getMediaDirectory(context)

    fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        val path = url.path

        if (request.method != "GET" || path == null) {
            return null
        }
        if (path == "/favicon.ico") {
            return WebResourceResponse(null, null, ByteArrayInputStream(ByteArray(0)))
        }

        try {
            if (path == "/_anki/js/mathjax.js") {
                return WebResourceResponse(
                    guessMimeType(path),
                    null,
                    200,
                    "OK",
                    IMMUTABLE_ASSET_HEADERS,
                    assetManager.open("backend/js/mathjax.js"),
                )
            }
            if (path.startsWith(MATHJAX_PATH_PREFIX)) {
                // Asset names use forward slashes, including when tests run on Windows.
                val mathjaxAssetPath = "backend/js/vendor/mathjax/${path.removePrefix(MATHJAX_PATH_PREFIX)}"
                val inputStream = assetManager.open(mathjaxAssetPath)
                return WebResourceResponse(
                    guessMimeType(path),
                    null,
                    200,
                    "OK",
                    IMMUTABLE_ASSET_HEADERS,
                    inputStream,
                )
            }

            val file = mediaDir.withFileNameSafe(path)
            if (!file.exists()) {
                return null
            }
            request.requestHeaders[RANGE_HEADER]?.let { range ->
                return handlePartialContent(file, range)
            }
            val inputStream = FileInputStream(file)
            val mimeType = guessMimeType(path)
            return WebResourceResponse(mimeType, null, inputStream)
        } catch (e: SecurityException) {
            Timber.w("Path traversal attempt blocked")
            return null
        } catch (e: Exception) {
            Timber.d("File not found")
            return null
        }
    }

    @NeedsTest("seeking audio - 16513")
    private fun handlePartialContent(
        file: File,
        range: String,
    ): WebResourceResponse {
        val fileLen = file.length()
        val mimeType = guessMimeType(file.path)
        if (fileLen <= 0L) {
            return WebResourceResponse(
                mimeType,
                null,
                416,
                "Range Not Satisfiable",
                mapOf("Content-Range" to "bytes */0"),
                ByteArrayInputStream(ByteArray(0)),
            )
        }
        val rangeHeader =
            RangeHeader.parseOrNull(range, fileLength = fileLen)
                ?: return WebResourceResponse(
                    mimeType,
                    null,
                    416,
                    "Range Not Satisfiable",
                    mapOf("Content-Range" to "bytes */$fileLen"),
                    ByteArrayInputStream(ByteArray(0)),
                )

        val (start, end) = rangeHeader
        val responseHeaders =
            mapOf(
                "Content-Range" to "bytes $start-$end/$fileLen",
                "Accept-Ranges" to "bytes",
            )
        val fileStream = FileInputStream(file)
        return WebResourceResponse(
            mimeType,
            null,
            206,
            "Partial Content",
            responseHeaders,
            fileStream,
        )
    }
}

/**
 * Handles the RFC 7233 "Range" header in an HTTP Request (normal, open-ended,
 * and suffix ranges; rejects malformed, negative, or out-of-bounds ranges).
 */
data class RangeHeader(
    val start: Long,
    val end: Long,
) {
    companion object {
        fun from(
            range: String,
            defaultEnd: Long,
        ): RangeHeader =
            parseOrNull(range, fileLength = defaultEnd + 1)
                ?: throw IllegalArgumentException("Invalid Range header: $range")

        fun parseOrNull(
            range: String,
            fileLength: Long,
        ): RangeHeader? {
            if (fileLength <= 0L) return null
            val trimmed = range.trim()
            if (!trimmed.startsWith("bytes=", ignoreCase = true)) return null
            // Use the first range spec if a comma-separated multi-range is sent.
            val spec = trimmed.substring("bytes=".length).substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash < 0) return null
            val startStr = spec.substring(0, dash).trim()
            val endStr = spec.substring(dash + 1).trim()
            val lastByte = fileLength - 1
            return if (startStr.isEmpty()) {
                // Suffix-byte-range: `bytes=-500`
                val suffixLen = endStr.toLongOrNull() ?: return null
                if (suffixLen <= 0L) return null
                val start = (fileLength - suffixLen).coerceAtLeast(0L)
                RangeHeader(start = start, end = lastByte)
            } else {
                val start = startStr.toLongOrNull() ?: return null
                if (start < 0L || start > lastByte) return null
                val end =
                    if (endStr.isEmpty()) {
                        lastByte
                    } else {
                        val parsedEnd = endStr.toLongOrNull() ?: return null
                        if (parsedEnd < start) return null
                        parsedEnd.coerceAtMost(lastByte)
                    }
                RangeHeader(start = start, end = end)
            }
        }
    }
}
