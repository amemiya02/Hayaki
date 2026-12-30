// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.app.Application

/** LeakCanary is only in debug builds, so there is nothing to set up. */
object LeakCanaryConfiguration {
    fun disable() = Unit

    fun setInitialConfigFor(application: Application) = Unit
}
