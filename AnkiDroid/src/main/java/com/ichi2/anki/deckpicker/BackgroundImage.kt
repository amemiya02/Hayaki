// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.MediaStore
import androidx.annotation.CheckResult
import com.ichi2.anki.CommonString
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.common.storage.CollectionHelper
import com.ichi2.anki.preferences.AppearanceSettingsFragment
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.utils.ext.getSizeOfBitmapFromCollection
import com.ichi2.utils.openInputStreamSafe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException

const val BITMAP_BYTES_PER_PIXEL = 4

object BackgroundImage {
    /*
     * RecordingCanvas.MAX_BITMAP_SIZE is @hide
     * https://cs.android.com/android/platform/superproject/main/+/main:frameworks/base/graphics/java/android/graphics/RecordingCanvas.java;l=49;drc=ed769e0aede2a840ea8cdff87ce593eb6ea8a7c6;bpv=1;bpt=1?q=%22trying%20to%20draw%20too%20large%22
     *
     * WARN: This skips a test for "ro.hwui.max_texture_allocation_size"
     * The actual size may be larger, this is a minimum
     */
    const val MAX_BITMAP_SIZE: Long = 100 * 1024 * 1024

    /**
     * The name of the file in the collection folder representing the background the user selected
     * for [DeckPicker].
     */
    const val FILENAME = "DeckPickerBackground.png"

    /** Converts a percentage opacity to an [android.widget.ImageView.setImageAlpha] value. */
    fun imageAlpha(opacityPercent: Int): Int = (opacityPercent.coerceIn(0, 100) * 255 + 50) / 100

    fun shouldBeShown(context: Context) = Prefs.isBackgroundEnabled && getImageFile(context) != null

    /** Outcome of resolving the user's [DeckPicker] background. */
    sealed interface ResolveResult {
        /** Either disabled, or no usable image file is present. */
        data object None : ResolveResult

        /** A drawable ready to assign to a view. */
        data class Ready(
            val drawable: Drawable,
        ) : ResolveResult

        /** Resolving failed in a way the user should be told about. */
        sealed interface Failure : ResolveResult {
            fun message(context: Context): String
        }

        /** The bitmap is too large to draw safely. */
        data object TooLarge : Failure {
            override fun message(context: Context): String = context.getString(CommonString.background_image_too_large)
        }

        /** Decoding failed for some other reason. */
        data class Failed(
            val cause: String?,
        ) : Failure {
            override fun message(context: Context): String = context.getString(CommonString.failed_to_apply_background_image, cause)
        }
    }

    /**
     * Resolves the configured [DeckPicker] background, applying all OOM/size guards.
     *
     * Performs disk I/O and bitmap decoding.
     *
     * This method does not throw.
     */
    @CheckResult
    suspend fun resolve(context: Context): ResolveResult {
        if (!Prefs.isBackgroundEnabled) {
            Timber.d("No DeckPicker background preference")
            return ResolveResult.None
        }
        val imgFile =
            withContext(Dispatchers.IO) { getImageFile(context) } ?: run {
                Timber.d("No DeckPicker background image")
                return ResolveResult.None
            }

        // 15450 - guard against decoded dimensions that would crash Canvas (off main thread).
        val size = withContext(Dispatchers.IO) { context.getSizeOfBitmapFromCollection(FILENAME) } ?: return ResolveResult.None
        if (size.width <= 0 || size.height <= 0) {
            Timber.w("Decoding background image for dimensions info failed")
            return ResolveResult.None
        }
        if (size.width.toLong() * size.height * BITMAP_BYTES_PER_PIXEL > MAX_BITMAP_SIZE) {
            Timber.w("DeckPicker background image dimensions too large")
            return ResolveResult.TooLarge
        }

        return try {
            Timber.i("Loading background image selected by user")
            val dm = context.resources.displayMetrics
            val maxW = dm.widthPixels.coerceAtLeast(1080)
            val maxH = dm.heightPixels.coerceAtLeast(1920)
            val drawable =
                withContext(Dispatchers.IO) {
                    var sample = 1
                    while (size.width / (sample * 2) >= maxW && size.height / (sample * 2) >= maxH) {
                        sample *= 2
                    }
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    // 6608 - OOM should be catchable here.
                    BitmapFactory.decodeFile(imgFile.absolutePath, opts)?.let { bmp ->
                        BitmapDrawable(context.resources, bmp)
                    }
                }
            if (drawable != null) ResolveResult.Ready(drawable) else ResolveResult.None
        } catch (e: OutOfMemoryError) {
            Timber.w(e, "Failed to load background - OOM")
            ResolveResult.TooLarge
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Failed to load background")
            ResolveResult.Failed(cause = e.localizedMessage)
        }
    }

    sealed interface FileSizeResult {
        data object OK : FileSizeResult

        /** Large files can cause OutOfMemoryError */
        data class FileTooLarge(
            val currentMB: Long,
            val maxMB: Long,
        ) : FileSizeResult

        /** Large bitmaps cause uncatchable: RuntimeException("Canvas: trying to draw too large(Xbytes) bitmap.") */
        data class UncompressedBitmapTooLarge(
            val width: Long,
            val height: Long,
        ) : FileSizeResult
    }

    fun validateBackgroundImageFileSize(
        target: AppearanceSettingsFragment,
        selectedImage: Uri,
    ): FileSizeResult {
        val context = target.requireContext()
        val filePathColumn = arrayOf(MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.WIDTH, MediaStore.MediaColumns.HEIGHT)
        var fileSizeBytes = -1L
        var width = 0L
        var height = 0L
        context.contentResolver.query(selectedImage, filePathColumn, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val wCol = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val hCol = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                if (sizeCol >= 0 && !cursor.isNull(sizeCol)) fileSizeBytes = cursor.getLong(sizeCol)
                if (wCol >= 0 && !cursor.isNull(wCol)) width = cursor.getLong(wCol)
                if (hCol >= 0 && !cursor.isNull(hCol)) height = cursor.getLong(hCol)
            }
        }
        if (fileSizeBytes >= 10L * 1024 * 1024) {
            return FileSizeResult.FileTooLarge(currentMB = fileSizeBytes / (1024 * 1024), maxMB = 10)
        }
        // Fallback to BitmapFactory bounds if the SAF provider omitted width/height columns.
        if (width <= 0L || height <= 0L) {
            context.contentResolver.openInputStreamSafe(selectedImage)?.use { input ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(input, null, bounds)
                width = bounds.outWidth.toLong().coerceAtLeast(0L)
                height = bounds.outHeight.toLong().coerceAtLeast(0L)
            }
        }
        // Default MAX_IMAGE_SIZE on Android
        if (width * height * BITMAP_BYTES_PER_PIXEL > MAX_BITMAP_SIZE) {
            return FileSizeResult.UncompressedBitmapTooLarge(width = width, height = height)
        }
        return FileSizeResult.OK
    }

    fun import(
        target: AppearanceSettingsFragment,
        selectedImage: Uri,
    ) {
        val context = target.requireContext()
        val currentAnkiDroidDirectory = CollectionHelper.getCurrentAnkiDroidDirectory(context)
        val destFile = File(currentAnkiDroidDirectory, FILENAME)
        val input =
            context.contentResolver.openInputStreamSafe(selectedImage)
                ?: throw IOException("Could not open selected background image")
        input.use { src ->
            destFile.outputStream().buffered(64 * 1024).use { dst ->
                src.copyTo(dst)
            }
        }
        target.showSnackbar(CommonString.background_image_applied)
        Prefs.isBackgroundEnabled = true
    }

    /**
     * @return `true` if the image no longer exists. `false` if an error occurred
     */
    fun remove(context: Context): Boolean {
        val imgFile = getImageFile(context)
        Prefs.isBackgroundEnabled = false
        if (imgFile == null) {
            return true
        }
        return imgFile.delete()
    }

    /** @return a [File] referencing the image, or `null` if the file does not exist */
    private fun getImageFile(context: Context): File? {
        val currentAnkiDroidDirectory = CollectionHelper.getCurrentAnkiDroidDirectory(context)
        val imgFile = File(currentAnkiDroidDirectory, FILENAME)
        if (!imgFile.exists()) {
            return null
        }
        return imgFile
    }
}
