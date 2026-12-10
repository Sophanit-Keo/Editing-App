package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Competitor
import io.github.sophanitkeo.editingapp.core.model.SetResult
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.sports.StatFormatter
import io.github.sophanitkeo.editingapp.core.sports.StatInput
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ColorSwatches
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.OverlayPalette
import io.github.sophanitkeo.editingapp.render.OverlayStrings

/** Longest text a field takes: overlays are for a few words, not paragraphs. */
private const val MAX_TEXT_LENGTH = 120
private const val MAX_LABEL_LENGTH = 24

/** A text field with the keyboard up and the cursor at the end (or the whole text selected, to retype it). */
@Composable
private fun DialogTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    supportingText: String? = null,
    suffix: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onDone: () -> Unit = {},
    focus: Boolean = false,
    maxLength: Int = MAX_TEXT_LENGTH,
) {
    val focusRequester = remember { FocusRequester() }
    if (focus) LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.text.length <= maxLength) onValueChange(it) },
        label = label?.let { { Text(it) } },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = supportingText?.let { { Text(it) } },
        suffix = suffix?.let { { Text(it) } },
        isError = isError,
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 4,
        keyboardOptions = keyboardOptions.copy(imeAction = if (singleLine) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier.fillMaxWidth().focusRequester(focusRequester),
    )
}

private fun fieldValue(text: String, selectAll: Boolean = false): TextFieldValue =
    TextFieldValue(text, if (selectAll) TextRange(0, text.length) else TextRange(text.length))

/**
 * Asks for one piece of text. [check] says whether what's typed can be used; blank text can be allowed, for
 * example to clear a label.
 */
@Composable
fun TextInputDialog(
    @StringRes title: Int,
    initial: String,
    @StringRes confirm: Int,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    @StringRes hint: Int? = null,
    singleLine: Boolean = true,
    allowBlank: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    maxLength: Int = MAX_TEXT_LENGTH,
    selectAll: Boolean = false,
    check: (String) -> Boolean = { true },
) {
    var value by remember { mutableStateOf(fieldValue(initial, selectAll)) }
    val text = value.text
    val valid = (allowBlank || text.isNotBlank()) && (text.isBlank() || check(text))
    val showError = text.isNotBlank() && !check(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            DialogTextField(
                value = value,
                onValueChange = { value = it },
                placeholder = hint?.let { stringResource(it) },
                supportingText = if (showError) stringResource(R.string.dialog_invalid_value) else null,
                isError = showError,
                singleLine = singleLine,
                keyboardOptions = KeyboardOptions(capitalization = capitalization, keyboardType = keyboardType),
                onDone = { if (valid) onConfirm(text) },
                focus = true,
                maxLength = maxLength,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = valid) { Text(stringResource(confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** A label: short, in capitals as scoreboards show them, and may be cleared. */
@Composable
fun LabelDialog(
    @StringRes title: Int,
    @StringRes hint: Int,
    initial: String?,
    onConfirm: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    TextInputDialog(
        title = title,
        initial = initial.orEmpty(),
        confirm = R.string.action_save,
        onConfirm = { onConfirm(it.trim().takeIf(String::isNotEmpty)) },
        onDismiss = onDismiss,
        hint = hint,
        allowBlank = true,
        capitalization = KeyboardCapitalization.Characters,
        maxLength = MAX_LABEL_LENGTH,
    )
}

/** A player's or team's name and color. */
@Composable
fun CompetitorDialog(
    competitor: Competitor,
    onConfirm: (Competitor) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(fieldValue(competitor.name)) }
    var color by remember { mutableStateOf(competitor.color) }
    val valid = name.text.isNotBlank()
    val confirm = { onConfirm(Competitor(name.text.trim(), color)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_player)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                DialogTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.dialog_player_name),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    onDone = { if (valid) confirm() },
                    focus = true,
                    maxLength = MAX_LABEL_LENGTH,
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Two rows of five fit a dialog.
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OverlayPalette.colors.chunked(5).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ColorSwatches(color, onPick = { color = it }, colors = row)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = confirm, enabled = valid) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/**
 * One stat: its value, typed in the units the overlay shows, and an optional label of its own. For a new stat,
 * [onRemove] is null.
 */
@Composable
fun StatDialog(
    field: StatField,
    units: UnitSystem,
    sport: Sport,
    onConfirm: (StatField) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
    /** False when the value comes from elsewhere, such as a watch activity: only the label is typed. */
    valueEditable: Boolean = true,
) {
    val formatter = StatFormatter(units, sport)
    val custom = field.stat == StatType.CUSTOM
    val typed = valueEditable || custom
    var label by remember { mutableStateOf(fieldValue(field.label.orEmpty())) }
    var value by remember { mutableStateOf(fieldValue(StatInput.text(field, units), selectAll = true)) }
    val text = value.text.trim()
    val parsed = if (custom || !typed || text.isEmpty()) null else StatInput.parse(field.stat, text, units)
    val invalid = typed && !custom && text.isNotEmpty() && parsed == null
    val result = {
        val newLabel = label.text.trim().takeIf { it.isNotEmpty() }
        when {
            custom -> field.copy(label = newLabel, text = text.takeIf { it.isNotEmpty() }, value = null)
            typed -> field.copy(label = newLabel, value = parsed)
            else -> field.copy(label = newLabel)
        }
    }
    val defaultLabel = if (custom) "" else stringResource(OverlayStrings.statRes(field.stat))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(defaultLabel.ifEmpty { stringResource(R.string.overlay_stat_custom) }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (typed) {
                    DialogTextField(
                        value = value,
                        onValueChange = { value = it },
                        label = stringResource(R.string.dialog_stat_value),
                        placeholder = StatHints.example(field.stat, units),
                        supportingText = stringResource(
                            if (invalid) R.string.dialog_invalid_value else R.string.dialog_stat_value_hint,
                        ),
                        suffix = formatter.unitOf(field.stat).takeIf { it.isNotEmpty() },
                        isError = invalid,
                        keyboardOptions = KeyboardOptions(keyboardType = StatHints.keyboard(field.stat)),
                        onDone = { if (!invalid) onConfirm(result()) },
                        focus = true,
                        maxLength = MAX_LABEL_LENGTH,
                    )
                } else {
                    Text(
                        stringResource(R.string.dialog_stat_from_watch),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DialogTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = stringResource(R.string.dialog_stat_label),
                    placeholder = defaultLabel.takeIf { it.isNotEmpty() },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    onDone = { if (!invalid) onConfirm(result()) },
                    focus = !typed,
                    maxLength = MAX_LABEL_LENGTH,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(result()) }, enabled = !invalid) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            Row {
                if (onRemove != null) {
                    TextButton(onClick = onRemove) {
                        Text(stringResource(R.string.action_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

/** Examples and keyboards for typing stats. */
internal object StatHints {
    fun example(stat: StatType, units: UnitSystem): String? = when (stat) {
        StatType.DISTANCE -> if (units == UnitSystem.METRIC) "10" else "6.2"
        StatType.TIME -> "45:12"
        StatType.PACE -> if (units == UnitSystem.METRIC) "4:31" else "7:16"
        StatType.SPEED -> if (units == UnitSystem.METRIC) "32.5" else "20.2"
        StatType.ELEVATION_GAIN -> if (units == UnitSystem.METRIC) "250" else "820"
        StatType.HEART_RATE -> "152"
        StatType.POWER -> "245"
        StatType.CADENCE -> "88"
        StatType.CUSTOM -> null
    }

    /** Times and paces need a colon, which number pads lack. */
    fun keyboard(stat: StatType): KeyboardType = when (stat) {
        StatType.TIME, StatType.PACE, StatType.CUSTOM -> KeyboardType.Text
        else -> KeyboardType.Decimal
    }
}

/** Most games or points a typed-in score takes. */
private const val MAX_SCORE = 99

/** A whole number from 0 to [MAX_SCORE], or null for anything else. */
private fun scoreOf(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 0..MAX_SCORE }

/**
 * One set of a typed-in tennis result: each side's games, and the loser's points if it went to a tiebreak, as in
 * 7–6(5). [onRemove] is null for a new set.
 */
@Composable
fun SetResultDialog(
    number: Int,
    set: SetResult,
    names: List<String>,
    onConfirm: (SetResult) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var gamesA by remember { mutableStateOf(fieldValue(set.gamesA.toString(), selectAll = true)) }
    var gamesB by remember { mutableStateOf(fieldValue(set.gamesB.toString(), selectAll = true)) }
    var tiebreak by remember { mutableStateOf(fieldValue(set.tiebreakLoserPoints?.toString().orEmpty())) }
    val a = scoreOf(gamesA.text)
    val b = scoreOf(gamesB.text)
    val tiebreakBlank = tiebreak.text.isBlank()
    val tiebreakPoints = scoreOf(tiebreak.text)
    val valid = a != null && b != null && (tiebreakBlank || tiebreakPoints != null)
    val confirm = {
        if (a != null && b != null) onConfirm(SetResult(a, b, tiebreakPoints.takeUnless { tiebreakBlank }))
    }
    val numeric = KeyboardOptions(keyboardType = KeyboardType.Number)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_set_title, number)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DialogTextField(
                        value = gamesA,
                        onValueChange = { gamesA = it },
                        label = names[0],
                        isError = gamesA.text.isNotBlank() && a == null,
                        keyboardOptions = numeric,
                        focus = true,
                        maxLength = 2,
                        modifier = Modifier.weight(1f),
                    )
                    DialogTextField(
                        value = gamesB,
                        onValueChange = { gamesB = it },
                        label = names[1],
                        isError = gamesB.text.isNotBlank() && b == null,
                        keyboardOptions = numeric,
                        maxLength = 2,
                        modifier = Modifier.weight(1f),
                    )
                }
                DialogTextField(
                    value = tiebreak,
                    onValueChange = { tiebreak = it },
                    label = stringResource(R.string.dialog_set_tiebreak),
                    supportingText = stringResource(R.string.dialog_set_tiebreak_hint),
                    isError = !tiebreakBlank && tiebreakPoints == null,
                    keyboardOptions = numeric,
                    onDone = { if (valid) confirm() },
                    maxLength = 2,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = confirm, enabled = valid) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            Row {
                if (onRemove != null) TextButton(onClick = onRemove) { Text(stringResource(R.string.action_remove)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}
