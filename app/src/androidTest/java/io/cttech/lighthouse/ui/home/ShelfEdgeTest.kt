package io.cttech.lighthouse.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.model.HomeItem
import io.cttech.lighthouse.model.HomeRow
import io.cttech.lighthouse.system.AppSettings
import io.cttech.lighthouse.system.LocalAppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Right on a shelf's last game stays on it, instead of going to the icons in the top right corner; up still gets there. */
@OptIn(ExperimentalComposeUiApi::class)
@RunWith(AndroidJUnit4::class)
class ShelfEdgeTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val games = (1..3).map { Game(key = "g$it", platformId = "ps1", title = "Game $it") }
    private var onGame = ""
    private var onIcon = false
    private lateinit var focus: FocusManager
    private val actions = CardActions(Color.Gray, emptySet(), { _, g -> onGame = g.key }, {}, {}, {})

    @Before fun notInTouchMode() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)

    private fun show(shelf: @Composable () -> Unit) {
        val settings = AppSettings(ApplicationProvider.getApplicationContext())
        compose.setContent {
            LocalInputModeManager.current.requestInputMode(InputMode.Keyboard)
            focus = LocalFocusManager.current
            CompositionLocalProvider(LocalAppSettings provides settings) {
                Column {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        Box(Modifier.size(40.dp).onFocusChanged { onIcon = it.isFocused }.clickable {})
                    }
                    shelf()
                }
            }
        }
        compose.waitForIdle()
    }

    private fun move(d: FocusDirection) { compose.runOnUiThread { focus.moveFocus(d) }; compose.waitForIdle() }

    private fun stays() {
        repeat(5) { move(FocusDirection.Right); assertFalse("press ${it + 1}", onIcon) }
        assertEquals("g3", onGame)
        repeat(5) { move(FocusDirection.Left); assertFalse(onIcon) }
        assertEquals("g1", onGame)
        repeat(3) { move(FocusDirection.Up) }
        assertTrue("up reaches the icon", onIcon)
    }

    @Test fun carousel() { show { CarouselShelf(games, 0, actions, refocus = false) }; stays() }

    /** Cards that open and close under the focus: every game is still reached, one press each. */
    @Test fun wideCards() {
        val art = io.cttech.lighthouse.art.GameArt(background = "/nowhere/background.jpg")
        show { CarouselShelf(games, 0, actions, refocus = false, wideArt = { art }) }
        for (g in listOf("g2", "g3")) { Thread.sleep(300); move(FocusDirection.Right); assertEquals(g, onGame) }
        stays()
    }

    @Test fun wideCardsOnHome() {
        val art = io.cttech.lighthouse.art.GameArt(background = "/nowhere/background.jpg")
        show {
            HomeDashboard(
                rows = listOf(HomeRow("row", "row", games.map { HomeItem.GameItem(it) }, true)), statusLine = "", rememberedKey = null, actions = actions,
                onFocusedKey = { k -> onGame = games.first { k.endsWith(it.key) }.key }, onOpenPlatform = {}, refocus = false, wideArt = { art },
            )
        }
        for (g in listOf("g2", "g3")) { Thread.sleep(300); move(FocusDirection.Right); assertEquals(g, onGame) }
        stays()
    }

    @Test fun showcaseTab() { show { ShowcaseShelf(games, 0, actions, refocus = false, cardSize = io.cttech.lighthouse.system.CardSize.Medium) {} }; stays() }

    /** Every row of a Showcase HOME can be reached, down and back up, though only one and a bit are on screen. */
    @Test fun showcaseHome() {
        var shown = ""
        val rows = (1..5).map { r -> HomeRow("row$r", "Row $r", games.map { HomeItem.GameItem(it.copy(key = "r$r-${it.key}")) }, false) }
        show {
            HomeDashboard(
                rows = rows, statusLine = "", rememberedKey = null, actions = actions, onFocusedKey = {}, onOpenPlatform = {}, refocus = false,
                showcase = {}, onFocusedItem = { shown = it.key },
            )
        }
        assertEquals("r1-g1", shown)
        for (r in 2..5) { move(FocusDirection.Down); assertTrue("row $r, but $shown", shown.startsWith("r$r-")) }
        for (r in 4 downTo 1) { move(FocusDirection.Up); assertTrue("row $r, but $shown", shown.startsWith("r$r-")) }
        move(FocusDirection.Up)
        assertTrue(onIcon)
    }

    @Test fun grid() { show { GridShelf(games, 0, actions, refocus = false) }; repeat(5) { move(FocusDirection.Right) }; assertFalse(onIcon) }

    @Test fun home() {
        show {
            HomeDashboard(
                rows = listOf(HomeRow("row", "row", games.map { HomeItem.GameItem(it) }, false)), statusLine = "", rememberedKey = null, actions = actions,
                onFocusedKey = { k -> onGame = games.first { k.endsWith(it.key) }.key }, onOpenPlatform = {}, refocus = false,
            )
        }
        stays()
    }
}
