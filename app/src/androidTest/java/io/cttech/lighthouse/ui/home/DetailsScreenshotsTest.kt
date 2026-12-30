package io.cttech.lighthouse.ui.home

import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.cttech.lighthouse.system.AppSettings
import io.cttech.lighthouse.system.LocalAppSettings
import io.cttech.lighthouse.ui.components.PillButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The details page with a controller: Play, down through the description to the screenshots, one full screen, and back. */
@OptIn(ExperimentalComposeUiApi::class)
@RunWith(AndroidJUnit4::class)
class DetailsScreenshotsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val shots = (1..3).map { "/nowhere/screenshot-$it.jpg" }
    private val gallery = ScreenshotsState()
    private val play = FocusRequester()
    private val description = FocusRequester()
    private var onPlay = false
    private var onDescription = false
    private var closed = 0

    @Before fun notInTouchMode() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)

    private fun show(text: String?) {
        val settings = AppSettings(ApplicationProvider.getApplicationContext())
        compose.setContent {
            LocalInputModeManager.current.requestInputMode(InputMode.Keyboard)
            CompositionLocalProvider(LocalAppSettings provides settings) {
                Box(Modifier.fillMaxSize()) {
                    Column {
                        Row(Modifier.downTo(description.takeIf { text != null })) { PillButton("Play", Modifier.focusRequester(play).onFocusChanged { onPlay = it.isFocused }) {} }
                        if (text != null) Description(text, Modifier.heightIn(max = 100.dp).focusRequester(description).onFocusChanged { onDescription = it.isFocused }, more = true)
                        ScreenshotRow(shots, gallery, above = if (text != null) description else play, cardHeight = 90.dp)
                    }
                    ScreenshotViewer(shots, gallery) { closed++; gallery.open = null }
                }
            }
        }
        compose.waitForIdle()
        compose.runOnUiThread { play.requestFocus() }
        compose.waitForIdle()
    }

    private fun press(key: Int) { InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(key); compose.waitForIdle() }
    private fun shotFocused(n: Int) = compose.onNodeWithContentDescription("Screenshot $n of 3").assertIsFocused()

    @Test fun downThroughTheDescriptionAndBack() {
        show("A long description. ".repeat(80))
        assertTrue(onPlay)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue(onDescription)
        var presses = 0
        while (onDescription && presses < 60) { press(KeyEvent.KEYCODE_DPAD_DOWN); presses++ }
        assertTrue("scrolls before it moves on, $presses", presses in 2..59)
        shotFocused(1)
        press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(onDescription)
    }

    @Test fun withoutADescription() {
        show(null)
        press(KeyEvent.KEYCODE_DPAD_DOWN); shotFocused(1)
        repeat(5) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        shotFocused(3)
        press(KeyEvent.KEYCODE_DPAD_UP); assertTrue(onPlay)
        press(KeyEvent.KEYCODE_DPAD_DOWN); shotFocused(3)
    }

    @Test fun fullScreen() {
        show(null)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        compose.onNodeWithText("1 / 3").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        compose.onNodeWithText("1 / 3").assertIsFocused()
        repeat(5) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.onNodeWithText("3 / 3").assertIsFocused()
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertEquals(1, closed)
        compose.runOnUiThread { gallery.requester.requestFocus() }
        compose.waitForIdle()
        shotFocused(3)
    }
}
