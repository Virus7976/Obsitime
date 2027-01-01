package app.obsitime.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.obsi.core.ui.PickItem
import app.obsi.core.ui.QuickPickPanel
import app.obsi.core.ui.Space
import app.obsitime.data.Tags

/**
 * Tags as chips (brief "Concepts"): the tags in [note] come first, picked; a tap takes one off. Then a few tags
 * your note's words name (faint, from [Tags.suggestIn]) and a few used lately; a tap adds one. "Add tag" opens the tag picker ([onAddTag], a step in the same sheet).
 * Every change is an edit of the note text: tags stay `#words` in the note.
 */
@Composable
fun TagChips(note: String, recent: List<String>, onNote: (String) -> Unit, onAddTag: () -> Unit, modifier: Modifier = Modifier, offer: Int = 5, known: List<String> = recent, usual: String? = null, typing: String? = null) {
    // A tag still being typed in the note ("#f" on the way to #food) is not a chip yet.
    val have = Tags.inNote(note).filterNot { typing != null && it.equals(typing, ignoreCase = true) }
    // The tag this path usually has comes first while the note has none ("Math" is nearly always #algebra);
    // then the ones the note's own words name, faint; then tags used lately.
    val usualFirst = usual?.takeIf { have.isEmpty() }?.let { listOf(it) }.orEmpty()
    val suggested = (usualFirst + Tags.suggestIn(note, (recent + known).distinctBy { it.lowercase() })).distinctBy { it.lowercase() }
    val ideas = recent.filter { r -> have.none { it.equals(r, ignoreCase = true) } && suggested.none { it.equals(r, ignoreCase = true) } }.take(offer)
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        have.forEach { t ->
            FilterChip(
                selected = true, onClick = { onNote(Tags.remove(note, t)) },
                label = { Text("#$t") },
                trailingIcon = { Icon(Icons.Rounded.Close, "Take off #$t", Modifier.size(16.dp)) },
            )
        }
        suggested.forEach { t ->
            FilterChip(
                selected = false, onClick = { onNote(Tags.add(note, t)) },
                label = { Text("#$t", color = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)) },
                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)) },
                modifier = Modifier.semantics { contentDescription = (if (t in usualFirst) "Your usual tag #$t" else "Suggested tag #$t") + ", tap to add" },
            )
        }
        ideas.forEach { t -> FilterChip(selected = false, onClick = { onNote(Tags.add(note, t)) }, label = { Text("#$t") }) }
        AssistChip(onClick = onAddTag, label = { Text("Add tag") }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) })
    }
}

/**
 * The tag picker, an Omni-style quick switcher: type a few letters of a tag used before, or a new one.
 * [onPick] gets the tag without its `#`.
 */
@Composable
fun TagPickPanel(all: List<String>, onPick: (String) -> Unit, onBack: () -> Unit, title: String = "Add tag") {
    QuickPickPanel(
        title = title,
        items = all.map { PickItem(it, "#$it") },
        selected = null,
        onPick = { p -> Tags.clean(p.id).takeIf { it.isNotEmpty() }?.let(onPick) },
        placeholder = "Find or make a tag",
        empty = "No tags yet. Type one to make it.",
        allowTyped = true,
        onBack = onBack,
        typedTitle = { "New tag #${Tags.clean(it)}" },
        typedSubtitle = "Added to the note",
    )
}
