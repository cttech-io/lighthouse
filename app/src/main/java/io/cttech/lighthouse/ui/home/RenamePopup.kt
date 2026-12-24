package io.cttech.lighthouse.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.cttech.lighthouse.model.Game
import io.cttech.lighthouse.theme.Lh
import io.cttech.lighthouse.ui.components.ControllerTextField
import io.cttech.lighthouse.ui.components.FocusOnAppear
import io.cttech.lighthouse.ui.components.PillButton
import io.cttech.lighthouse.ui.components.ProvideHints
import io.cttech.lighthouse.ui.components.popupHints
import io.cttech.lighthouse.ui.components.popupWidth
import io.cttech.lighthouse.ui.components.trapFocus

/**
 * From the game menu: another name for [game], shown everywhere in Lighthouse. The file, and looking the game up online,
 * keep the original name. B closes without changing anything.
 */
@Composable
fun RenamePopup(game: Game, /** Null: back to the original name. */ onRename: (String?) -> Unit, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    var name by remember { mutableStateOf(game.title) }
    ProvideHints(popupHints()) { if (it == "B") onClose() }
    Box(
        Modifier
            .fillMaxSize()
            .trapFocus()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable(indication = null, interactionSource = null, onClick = onClose)
            // After the children: B while typing only closes the keyboard.
            .onKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && (e.key == Key.ButtonB || e.key == Key.Escape)) { onClose(); true } else false
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .popupWidth(480.dp)
                .padding(vertical = 12.dp)
                .background(Lh.colors.surface, RoundedCornerShape(18.dp))
                .clickable(indication = null, interactionSource = null) {}
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Rename", color = Lh.colors.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            Text("Only the name shown in Lighthouse changes, not the file.", color = Lh.colors.textMuted, fontSize = 14.sp)
            ControllerTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = game.lookupTitle,
                editRequest = 1,
                modifier = Modifier.focusRequester(first),
            )
            val row = Modifier.fillMaxWidth()
            PillButton("Save", row) { if (name.isNotBlank()) onRename(name) }
            game.originalTitle?.let { PillButton("Use the original: $it", row) { onRename(null) } }
        }
    }
    FocusOnAppear(first, game.key)
}
