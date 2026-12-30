// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import androidx.test.ext.junit.runners.AndroidJUnit4
import leakcanary.AppWatcher
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertFalse

@RunWith(AndroidJUnit4::class)
class LeakCanaryTest {
    @Test
    fun `LeakCanary stays off in unit tests`() {
        assertFalse(AppWatcher.isInstalled)
    }
}
