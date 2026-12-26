package io.cttech.lighthouse.ui.home

import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasClickAction
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.model.GameCollection
import io.cttech.lighthouse.system.AppSettings
import io.cttech.lighthouse.system.LocalAppSettings
import io.cttech.lighthouse.ui.settings.OptionPicker
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The menu panel with a controller: where it starts, and what B and Start do. */
@OptIn(ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@RunWith(AndroidJUnit4::class)
class MenuPanelTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val game = Game(key = "g", platformId = "ps2", title = "Some Game")
    private val log = mutableListOf<String>()

    @Before
    fun notInTouchMode() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) {
        val settings = AppSettings(ApplicationProvider.getApplicationContext())
        compose.setContent {
            LocalInputModeManager.current.requestInputMode(InputMode.Keyboard)
            CompositionLocalProvider(LocalAppSettings provides settings) { content() }
        }
    }

    private fun waitForFocusOn(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun press(key: Key) { compose.onRoot().performKeyInput { pressKey(key) }; compose.waitForIdle() }

    @androidx.compose.runtime.Composable
    private fun Options(emulator: String? = "ARMSX2", startOn: OptionsRow = OptionsRow.Play, onCollections: () -> Unit = {}) = GameOptionsSheet(
        game = game, isFavourite = false, playedMs = null, onPlay = {}, onDetails = { log += "details" }, onToggleFavourite = {}, onMoveInFavourites = null,
        collectionCount = 1, onCollections = onCollections, emulator = emulator, onEmulator = {}, onToggleCountsAsGame = {}, onRename = {}, onHide = {},
        onClose = { log += "close" }, startOn = startOn,
    )

    @Test
    fun theGameMenuStartsOnPlay_andStartOrBClosesIt() {
        show { Options() }
        waitForFocusOn("Play")

        press(Key.DirectionDown)
        waitForFocusOn("Details")
        press(Key.ButtonA)
        press(Key.ButtonStart)
        press(Key.ButtonB)

        assertEquals(listOf("details", "close", "close"), log)
    }

    @Test
    fun bInCollectionsGoesBackToTheRowThatOpenedIt() {
        var inCollections by mutableStateOf(false)
        var start by mutableStateOf(OptionsRow.Play)
        show {
            if (inCollections) CollectionsPicker(
                game, listOf(GameCollection(1, "Boss fights", listOf("g"))), onToggle = { log += "toggle $it" }, onCreate = {},
                onBack = { start = OptionsRow.Collections; inCollections = false }, onClose = { log += "close" },
            ) else Options(startOn = start) { inCollections = true }
        }
        waitForFocusOn("Play")
        repeat(3) { press(Key.DirectionDown) }
        waitForFocusOn("Collections")
        press(Key.ButtonA)
        waitForFocusOn("Boss fights")
        press(Key.ButtonA)
        press(Key.ButtonB)

        waitForFocusOn("Collections")
        compose.onNodeWithText("Boss fights").assertDoesNotExist()
        assertEquals(listOf("toggle 1"), log)
    }

    @Test
    fun withTheEmulatorRowGone_theMenuStillTakesFocus() {
        show { Options(emulator = null, startOn = OptionsRow.Emulator) }

        waitForFocusOn("Play")
    }

    @Test
    fun aLongListOpensOnTheCurrentChoice_evenBelowTheScreen() {
        show { OptionPicker("Which disc?", (1..40).map { "Disc $it" }, selected = "Disc 38", label = { it }, onPick = { log += it }) { log += "close" } }

        waitForFocusOn("Disc 38")
        press(Key.ButtonA)
        press(Key.ButtonB)
        assertEquals(listOf("Disc 38", "close"), log)
    }

    @Test
    fun talkBackFindsANamedField_andNothingWithoutAName() {
        show { CollectionsPicker(game, emptyList(), onToggle = {}, onCreate = {}, onBack = {}, onClose = { log += "close" }) }
        compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription("New collection")).fetchSemanticsNodes().isNotEmpty() }

        val nameless = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter {
            it.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty() && it.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty()
        }
        assertEquals(emptyList<Any>(), nameless)
    }

    @Test
    fun aTapBesideThePanelClosesIt_oneOnItDoesNot() {
        show { Options() }
        waitForFocusOn("Play")

        compose.onNodeWithText("Some Game").performTouchInput { click() }
        assertEquals(emptyList<String>(), log)
        compose.onRoot().performTouchInput { click(centerLeft.copy(x = 5f)) }
        assertEquals(listOf("close"), log)
    }
}
