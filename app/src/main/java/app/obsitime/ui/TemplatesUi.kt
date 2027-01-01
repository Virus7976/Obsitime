package app.obsitime.ui

import app.obsitime.data.Hm
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.obsi.core.time.TimeDates
import app.obsi.core.time.TimePaths
import app.obsi.core.ui.GroupCard
import app.obsi.core.ui.ListRow
import app.obsi.core.ui.ObsiField
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.SheetHeader
import app.obsi.core.ui.SmoothSheet
import app.obsi.core.ui.Space
import app.obsitime.data.DayTemplates
import app.obsitime.data.Plan
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** One way to fill a day: its name in the menu, its blocks, and the end of the notice ("from yesterday"). */
data class FillOption(val label: String, val blocks: List<Plan.Item>, val from: String)

/** "Weekdays", "Weekends", "Every day" or "Mon, Wed". Empty with no days. */
fun daysWords(days: Set<DayOfWeek>): String {
    val week = DayOfWeek.entries.toSet()
    val work = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    return when (days) {
        emptySet<DayOfWeek>() -> ""
        week -> "Every day"
        work -> "Weekdays"
        week - work -> "Weekends"
        else -> days.sorted().joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
    }
}

/** "3 blocks · 6h 30m · Weekdays": a template's row subtitle. */
fun templateWords(t: DayTemplates.Template): String {
    val n = t.blocks.size
    val parts = mutableListOf(if (n == 1) "1 block" else "$n blocks")
    val total = t.blocks.sumOf { it.end - it.start }
    if (total > 0) parts += TimeDates.duration(total)
    daysWords(t.days).takeIf { it.isNotEmpty() }?.let { parts += it }
    return parts.joinToString(" · ")
}

/**
 * The fill menu: it grows from the Fill row (a Material menu opens out of its anchor) and goes back into it. Each way
 * shows how many blocks it adds; one that adds none is left out. "Replace the day" switches every way from filling the
 * free time to replacing what is planned (what is over stays). Save and Manage sit at the end.
 */
@Composable
fun FillMenu(
    open: Boolean,
    onDismiss: () -> Unit,
    options: List<FillOption>,
    count: (FillOption, Boolean) -> Int,
    onPick: (FillOption, Boolean) -> Unit,
    onSave: (() -> Unit)?,
    onManage: (() -> Unit)?,
    replaceLabel: String = "Replace the day",
) {
    var replace by remember(open) { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    DropdownMenu(open, onDismiss) {
        val shown = options.map { it to count(it, replace) }.filter { (o, n) -> n > 0 || (replace && o.blocks.isNotEmpty()) }
        if (shown.isEmpty()) DropdownMenuItem(
            text = { Text(if (options.isEmpty()) "Nothing to copy yet" else "No free time for these", color = scheme.onSurfaceVariant) },
            onClick = onDismiss, enabled = false,
        )
        shown.forEach { (o, n) ->
            DropdownMenuItem(
                text = { Text(o.label, maxLines = 1) },
                trailingIcon = { Text(if (n == 1) "1 block" else "$n blocks", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant) },
                onClick = { onPick(o, replace) },
            )
        }
        if (options.any { it.blocks.isNotEmpty() }) {
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(replaceLabel) },
                leadingIcon = { Icon(if (replace) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank, null, tint = if (replace) scheme.primary else scheme.onSurfaceVariant) },
                onClick = { replace = !replace },
                modifier = Modifier.semantics { contentDescription = "$replaceLabel, " + if (replace) "on" else "off" },
            )
        }
        if (onSave != null || onManage != null) HorizontalDivider()
        onSave?.let { save ->
            DropdownMenuItem(text = { Text("Save this day as a template") }, leadingIcon = { Icon(Icons.Rounded.BookmarkAdd, null) }, onClick = save)
        }
        onManage?.let { m -> DropdownMenuItem(text = { Text("Manage templates") }, onClick = m) }
    }
}

/** Asks for a template's name: Save as a new one, or a new name for one. The name must be new. */
@Composable
fun TemplateNameSheet(title: String, initial: String, problem: (String) -> String?, onSave: (String) -> Unit, onDismiss: () -> Unit, subtitle: String? = null) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(initial) }
    var tried by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { sheet.show(); focus.requestFocus() } }
    val why = problem(name)
    fun save() { tried = true; if (why == null) onSave(DayTemplates.cleanName(name)) }
    SmoothSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier.navigationBarsPadding().padding(horizontal = Space.gutter).padding(bottom = Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            SheetHeader(title, subtitle)
            ObsiField(
                name, { name = it.replace('\n', ' ').take(40) }, label = "Name",
                modifier = Modifier.focusRequester(focus), placeholder = "School day",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                supporting = if (tried || (name.isNotBlank() && why != null)) why else null,
            )
            PillButton("Save", { save() }, Modifier.fillMaxWidth(), enabled = name.isNotBlank())
        }
    }
}

/** One template from Settings › Plan: rename it, pick the weekdays it stands in for, see its blocks, delete it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TemplateSheet(
    t: DayTemplates.Template,
    onRename: () -> Unit,
    onDays: (Set<DayOfWeek>) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    SmoothSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.gutter).padding(bottom = Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            SheetHeader(t.name, templateWords(t))
            Text("Use on", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                DayOfWeek.entries.forEach { d ->
                    val on = d in t.days
                    val name = d.getDisplayName(TextStyle.SHORT, Locale.getDefault())
                    FilterChip(
                        selected = on, onClick = { onDays(if (on) t.days - d else t.days + d) }, label = { Text(name) },
                        modifier = Modifier.semantics { contentDescription = d.getDisplayName(TextStyle.FULL, Locale.getDefault()) + if (on) ", on" else ", off" },
                    )
                }
            }
            Text(
                "An empty day on these weekdays shows this template faintly, with one tap to plan it.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (t.blocks.isNotEmpty()) GroupCard {
                t.blocks.forEach { b ->
                    ListRow(
                        TimePaths.leafOf(b.path).ifEmpty { b.path },
                        subtitle = "${Hm.of(b.start)} – ${Hm.of(if (b.end >= TimeDates.DAY) b.end - TimeDates.DAY else b.end)}" + if (b.critical) " · critical" else "",
                    )
                }
            }
            GroupCard {
                ListRow("Rename", onClick = onRename)
                ListRow(Icons.Rounded.Delete, "Delete", tint = MaterialTheme.colorScheme.error, onClick = onDelete)
            }
        }
    }
}
