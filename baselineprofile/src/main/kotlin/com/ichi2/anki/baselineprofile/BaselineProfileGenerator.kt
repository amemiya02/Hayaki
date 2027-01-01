// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2026 Ashish Yadav <mailtoashish693@gmail.com>

package com.ichi2.anki.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import androidx.test.uiautomator.uiAutomator
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * Generates a baseline profile that captures the critical user journey for AnkiDroid's
 * cold start: launching the app and reaching the main [com.ichi2.anki.DeckPicker] screen.
 *
 * The captured launch path is:
 * 1. [com.ichi2.anki.IntentHandler] — the MAIN/LAUNCHER activity declared in
 *    the manifest. `startActivityAndWait()` launches this.
 * 2. [com.ichi2.anki.DeckPicker] — IntentHandler.onCreate() immediately
 *    creates an intent for DeckPicker and calls `launchDeckPickerIfNoOtherTasks()`.
 * 3. The `device.wait` + `device.waitForIdle()` calls wait for DeckPicker to
 *    fully render before the trace window closes.
 *
 * On a fresh install, Welcome appears before the deck list. The journey handles this by
 * tapping "Create a Deck" (resource id `welcome_create_deck`) if it is present and dismissing
 * the name dialog, so the profile captures the full path to DeckPicker regardless of device state.
 *
 * That first launch only goes into the baseline profile. [launchWithDecks] runs
 * after it, adds a deck and its parent and records launches that wait for a deck row, which
 * feed both profiles.
 *
 * Run on a connected API 28+ physical device with:
 * ```
 * ./gradlew :AnkiDroid:generateBaselineProfile
 * ```
 * The generated profiles are committed to
 * `AnkiDroid/src/main/generated/baselineProfiles/baseline-prof.txt` (and
 * `startup-prof.txt`) by the [androidx.baselineprofile] plugin and are
 * automatically embedded in subsequent app builds.
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    private val targetPackage =
        InstrumentationRegistry.getArguments().getString("targetAppId")
            ?: throw IllegalStateException("targetAppId not passed as instrumentation runner arg")

    @Test
    fun firstLaunch() {
        rule.collect(packageName = targetPackage) {
            pressHome()
            // Launches IntentHandler (MAIN/LAUNCHER), which routes to DeckPicker.
            startActivityAndWait()

            // On a fresh install, Welcome appears before the deck list. Leave it by tapping
            // "Create a Deck" so the profile always captures the full path through to
            // DeckPicker, regardless of device state.
            device.findObject(By.res(targetPackage, "welcome_create_deck"))?.let {
                it.click()
                device.wait(Until.hasObject(By.clazz("android.widget.EditText")), 5_000)
                val app = InstrumentationRegistry.getInstrumentation().context.createPackageContext(targetPackage, 0)
                val cancel = app.getString(app.resources.getIdentifier("dialog_cancel", "string", targetPackage))
                checkNotNull(device.wait(Until.findObject(By.text(cancel)), 5_000)).click()
            }

            // Wait for DeckPicker to fully render so all startup classes are captured.
            device.wait(Until.hasObject(By.pkg(targetPackage).depth(0)), 5_000)
            device.waitForIdle()
        }
    }

    @Test
    fun launchWithDecks() {
        createDecksIfEmpty()

        rule.collect(packageName = targetPackage, includeInStartupProfile = true) {
            pressHome()
            startActivityAndWait()
            assertTrue(
                "Deck list did not render within 5 seconds; refusing to capture an incomplete startup profile",
                device.wait(Until.hasObject(By.res(targetPackage, "deck_name")), 5_000),
            )
            device.waitForIdle()
        }
    }

    private fun createDecksIfEmpty() =
        uiAutomator {
            fun id(name: String) = "$targetPackage:id/$name"

            startApp(targetPackage)
            val firstScreen = onElement { viewIdResourceName in setOf(id("welcome_create_deck"), id("deck_name")) }
            if (firstScreen.resourceName == id("deck_name")) return@uiAutomator
            firstScreen.click()

            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val device = UiDevice.getInstance(instrumentation)
            val app = instrumentation.context.createPackageContext(targetPackage, 0)
            val create = app.getString(app.resources.getIdentifier("dialog_positive_create", "string", targetPackage))
            checkNotNull(device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000)).text = "Japanese::Vocabulary"
            checkNotNull(device.wait(Until.findObject(By.text(create).enabled(true)), 5_000)).click()
            onElement { viewIdResourceName == id("deck_name") }
        }
}
