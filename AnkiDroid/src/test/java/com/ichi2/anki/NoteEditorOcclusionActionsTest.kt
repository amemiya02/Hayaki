// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.MediaStore
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.common.destinations.NoteEditorDestination
import com.ichi2.anki.common.destinations.toBundle
import com.ichi2.anki.multimedia.MultimediaUtils
import com.ichi2.anki.multimedia.MultimediaUtils.createImageFile
import com.ichi2.anki.multimedia.clearFileProviderRoots
import com.ichi2.anki.noteeditor.openNoteEditorWithArgs
import com.ichi2.anki.noteeditor.toIntent
import com.ichi2.imagecropper.ImageCropper
import com.ichi2.testutils.ShadowFileProviderPathStrategy
import com.ichi2.testutils.ext.snackbarText
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import kotlin.reflect.jvm.jvmName
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@RunWith(AndroidJUnit4::class)
@Config(shadows = [ShadowFileProviderPathStrategy::class])
class NoteEditorOcclusionActionsTest : RobolectricTest() {
    @get:Rule
    val compose = createEmptyComposeRule()

    private fun openOcclusion() {
        ensureCollectionLoadIsSynchronous()
        val editor = openNoteEditorWithArgs(NoteEditorDestination.AddNote().toBundle())
        editor.setCurrentlySelectedNoteType(requireNotNull(col.notetypes.byName("Image Occlusion")).id)
        compose.onNodeWithText(targetContext.getString(CommonString.paste_from_clipboard)).assertExists()
    }

    private fun cameraButton() = compose.onNodeWithText(targetContext.getString(CommonString.multimedia_editor_image_field_editing_photo))

    @Test
    fun `image occlusion camera button is hidden without a camera app`() {
        openOcclusion()
        cameraButton().assertDoesNotExist()
    }

    @Test
    fun `image occlusion camera button is shown with a camera app`() {
        installCameraApp()
        openOcclusion()
        cameraButton().assertExists()
    }

    @Test
    fun `a photo taken while Android had stopped the app is cropped`() =
        withCamera { scenario ->
            val request = scenario.takePicture()

            scenario.recreate()

            scenario.onActivity { activity ->
                activity.activityResultRegistry.dispatchResult(request, Activity.RESULT_OK, null)
                val cropper = assertNotNull(shadowOf(activity).nextStartedActivity, "the cropper opens")
                assertEquals(ImageCropper::class.jvmName, cropper.getStringExtra(SingleFragmentActivity.EXTRA_FRAGMENT_NAME))
            }
        }

    @Test
    fun `a photo which cannot be stored says so`() =
        withCamera { scenario ->
            every { any<Context>().createImageFile() } throws IOException("no space left")

            cameraButton().performClick()

            scenario.onActivity { activity ->
                assertNull(shadowOf(activity).nextStartedActivityForResult)
                assertEquals(targetContext.getString(CommonString.something_wrong), activity.noteEditorFragment.snackbarText)
            }
        }

    private fun ActivityScenario<NoteEditorActivity>.takePicture(): Int {
        cameraButton().performClick()
        var request = 0
        onActivity { activity ->
            val capture = shadowOf(activity).nextStartedActivityForResult
            assertEquals(MediaStore.ACTION_IMAGE_CAPTURE, capture.intent.action)
            request = capture.requestCode
        }
        return request
    }

    private fun withCamera(block: (ActivityScenario<NoteEditorActivity>) -> Unit) {
        installCameraApp()
        ensureCollectionLoadIsSynchronous()
        clearFileProviderRoots()
        mockkObject(MultimediaUtils)
        try {
            // Robolectric's external pictures directory is outside the FileProvider's simulated storage root.
            every { any<Context>().createImageFile() } answers { File.createTempFile("camera", ".jpg", targetContext.cacheDir) }
            ActivityScenario.launch<NoteEditorActivity>(NoteEditorDestination.AddNote().toIntent(targetContext)).use { scenario ->
                scenario.onActivity {
                    it.noteEditorFragment.setCurrentlySelectedNoteType(requireNotNull(col.notetypes.byName("Image Occlusion")).id)
                }
                block(scenario)
            }
        } finally {
            unmockkObject(MultimediaUtils)
        }
    }

    private fun installCameraApp() {
        val camera = ComponentName("com.android.camera2", "com.android.camera.CaptureActivity")
        shadowOf(targetContext.packageManager).apply {
            addActivityIfNotPresent(camera)
            addIntentFilterForActivity(camera, IntentFilter(MediaStore.ACTION_IMAGE_CAPTURE).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        }
    }
}
