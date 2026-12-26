package io.cttech.lighthouse.ui.home

import io.cttech.lighthouse.ui.components.MenuIcon
import io.cttech.lighthouse.ui.components.MenuRow
import io.cttech.lighthouse.ui.components.gamePicture
import io.cttech.lighthouse.ui.components.SidePanel
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.unit.dp
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.ui.components.ControllerTextField
import io.cttech.lighthouse.ui.components.FocusOnAppear

/**
 * From the game menu: another name for [game], shown everywhere in Lighthouse. The file, and looking the game up online,
 * keep the original name. B goes back to the menu without changing anything.
 */
@Composable
fun RenamePopup(game: Game, /** Null: back to the original name. */ onRename: (String?) -> Unit, /** B: back to the game menu. */ onBack: () -> Unit, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    var name by remember { mutableStateOf(game.title) }
    SidePanel(
        "Rename", lines = listOf("Only the name shown in Lighthouse changes, not the file."), picture = gamePicture(game, small = true),
        onBack = onBack, backLabel = "Back", onClose = onClose,
    ) {
        ControllerTextField(
            value = name,
            onValueChange = { name = it },
            placeholder = game.lookupTitle,
            name = "New name",
            editRequest = 1,
            modifier = Modifier.padding(bottom = 8.dp).focusRequester(first),
        )
        MenuRow(MenuIcon.Check, "Save") { if (name.isNotBlank()) onRename(name) }
        game.originalTitle?.let { MenuRow(MenuIcon.Undo, "Use the original", detail = it) { onRename(null) } }
    }
    FocusOnAppear(first, game.key)
}
