package app.obsitime.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.obsi.core.ui.PillButton
import app.obsi.core.ui.PillTone
import app.obsi.core.ui.SheetHeader
import app.obsitime.data.Money

/**
 * A path's Rate, as a step of its page: money per hour, typed with the number pad, the phone's currency symbol
 * in front. "No rate" clears it (and the path then takes the rate above it, if any). [inherited] says what it
 * gets now when it has none of its own.
 */
@Composable
fun RateStep(path: String, rate: Double?, inherited: Pair<String, Double>?, onBack: () -> Unit, onSave: (Double?) -> Unit) {
    val initial = rate?.let { Money.cell(it) }.orEmpty()
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(350); runCatching { focus.requestFocus() } }
    val (ok, value) = Money.parse(field.text)
    val changed = ok && value != rate
    val symbol = Money.symbol()
    Column(
        Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(start = 8.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SheetHeader("Rate", subtitle = path, onBack = onBack)
        OutlinedTextField(
            field, { field = it },
            Modifier.fillMaxWidth().padding(start = 12.dp).focusRequester(focus),
            singleLine = true, shape = RoundedCornerShape(18.dp),
            prefix = if (symbol.isNotEmpty()) ({ Text(symbol) }) else null,
            suffix = { Text("an hour") },
            placeholder = { Text(inherited?.let { Money.cell(it.second) } ?: "50") },
            isError = !ok,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (changed) onSave(value) }),
        )
        Text(
            when {
                !ok -> "Type a number, like 50 or 12.50."
                inherited != null && rate == null -> "Now ${Money.rateWords(inherited.second)} from ${inherited.first}. Paths under this one get this rate too."
                else -> "Paths under this one get this rate too, unless they have their own."
            },
            Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PillButton("Save", { onSave(value) }, Modifier.padding(start = 12.dp), enabled = changed)
        if (rate != null) PillButton("No rate", { onSave(null) }, Modifier.padding(start = 12.dp), tone = PillTone.Quiet)
    }
}
