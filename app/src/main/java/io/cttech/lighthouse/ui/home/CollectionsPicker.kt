package io.cttech.lighthouse.ui.home

import io.cttech.lighthouse.ui.components.MenuDivider
import io.cttech.lighthouse.ui.components.MenuIcon
import io.cttech.lighthouse.ui.components.MenuRow
import io.cttech.lighthouse.ui.components.gamePicture
import io.cttech.lighthouse.ui.components.SidePanel
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.model.GameCollection
import io.cttech.lighthouse.theme.Lh
import io.cttech.lighthouse.ui.components.ControllerTextField
import io.cttech.lighthouse.ui.components.FocusOnAppear

/**
 * From the game menu: which of the user's collections [game] is in. A on a collection adds or removes it and
 * keeps the panel open, so a game can go in several; typing a name at the bottom makes a new collection
 * with the game in it. B goes back to the menu.
 */
@Composable
fun CollectionsPicker(
    game: Game,
    collections: List<GameCollection>,
    onToggle: (collectionId: Long) -> Unit,
    onCreate: (name: String) -> Unit,
    /** B: back to the game menu. */
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    val first = remember { FocusRequester() }
    var newName by remember { mutableStateOf("") }
    fun create() {
        if (newName.isNotBlank()) onCreate(newName)
        newName = ""
    }
    SidePanel("Collections", lines = listOf(game.title), picture = gamePicture(game, small = true), onBack = onBack, backLabel = "Back", onClose = onClose) {
        if (collections.isEmpty()) {
            Text("No collections yet. Name your first one below.", color = Lh.colors.textMuted, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
        }
        collections.forEachIndexed { i, c ->
            val inIt = game.key in c.keys
            MenuRow(
                if (inIt) MenuIcon.Check else MenuIcon.Add, c.name,
                (if (i == 0) Modifier.focusRequester(first) else Modifier)
                    .semantics { stateDescription = if (inIt) "In this collection" else "Not in this collection" },
                value = if (c.keys.size == 1) "1 game" else "${c.keys.size} games",
            ) { onToggle(c.id) }
        }
        if (collections.isNotEmpty()) MenuDivider()
        ControllerTextField(
            value = newName,
            onValueChange = { newName = it },
            placeholder = "New collection",
            // With nothing to pick, naming the first collection is the only thing to do here.
            editRequest = if (collections.isEmpty()) 1 else 0,
            modifier = Modifier.padding(vertical = 4.dp).then(if (collections.isEmpty()) Modifier.focusRequester(first) else Modifier),
            onSubmit = ::create,
        )
        if (newName.isNotBlank()) MenuRow(MenuIcon.Add, "Create “${newName.trim()}”", onClick = ::create)
    }
    FocusOnAppear(first, game.key)
}
