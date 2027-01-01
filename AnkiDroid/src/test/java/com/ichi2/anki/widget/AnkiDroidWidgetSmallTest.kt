// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.widget

import android.content.Context
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.RemoteViews
import android.widget.TextView
import androidx.core.view.descendants
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.EmptyApplicationCategory
import com.ichi2.anki.widgets.R
import com.ichi2.testutils.EmptyApplication
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
@Config(application = EmptyApplication::class)
@Category(EmptyApplicationCategory::class)
class AnkiDroidWidgetSmallTest {
    @Test
    @Config(sdk = [Build.VERSION_CODES.S])
    fun `widget preview shows Ink and Signal due count on Android 12`() =
        withSmallWidgetPreview { view ->
            val texts = view.previewTexts()
            assertTrue("26" in texts)
            assertTrue(view.context.getString(R.string.widget_due_label) in texts)
        }

    @Test
    @Config(sdk = [Build.VERSION_CODES.R])
    fun `widget preview shows Ink and Signal due count before Android 12`() =
        withSmallWidgetPreview { view ->
            val texts = view.previewTexts()
            assertTrue("26" in texts)
            assertTrue(view.context.getString(R.string.widget_due_label) in texts)
        }
}

private fun View.previewTexts(): List<String> =
    (this as? ViewGroup)
        ?.descendants
        ?.filterIsInstance<TextView>()
        ?.map { it.text.toString() }
        ?.toList()
        .orEmpty()

/** Inflates the widget picker preview. */
internal fun withSmallWidgetPreview(block: (View) -> Unit) {
    val context = getApplicationContext<Context>()
    val previewLayout =
        context.resources.getXml(R.xml.widget_provider_small).use { metadata ->
            while (metadata.eventType != XmlPullParser.START_TAG) {
                metadata.next()
            }
            metadata.getAttributeResourceValue("http://schemas.android.com/apk/res/android", "previewLayout", 0)
        }
    val view = RemoteViews(context.packageName, previewLayout).apply(context, null)
    block(view)
}
