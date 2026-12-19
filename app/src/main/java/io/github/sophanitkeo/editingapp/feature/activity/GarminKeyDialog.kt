package io.github.sophanitkeo.editingapp.feature.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.R

/** Longest key the field takes: Garmin's are far shorter, but nothing should be cut off. */
private const val MAX_KEY_LENGTH = 512

/**
 * Asks for the user's Garmin Connect personal API key, hidden like a password, with the way to Garmin's page that
 * makes one. The key is checked with Garmin before it's saved: [state] says while that happens, and why it failed.
 * The typed key lives only in this dialog; it isn't kept when the screen is rebuilt.
 */
@Composable
fun GarminKeyDialog(
    state: KeyEntryState,
    onConnect: (String) -> Unit,
    onOpenKeyPage: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Not saved with the screen's state, so the key never ends up in a saved instance state.
    val key = remember { TextFieldState() }
    var shown by rememberSaveable { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
    val canConnect = key.text.isNotBlank() && !state.checking
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.garmin_key_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.garmin_key_explain), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onOpenKeyPage) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.garmin_key_get))
                }
                OutlinedSecureTextField(
                    state = key,
                    label = { Text(stringResource(R.string.garmin_key_label)) },
                    enabled = !state.checking,
                    isError = state.problem != null,
                    supportingText = state.problem?.let { problem -> { Text(stringResource(ActivityTexts.garminProblemRes(problem))) } },
                    inputTransformation = InputTransformation.maxLengthReject(MAX_KEY_LENGTH),
                    textObfuscationMode = if (shown) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    onKeyboardAction = { if (canConnect) onConnect(key.text.toString()) },
                    trailingIcon = {
                        IconButton(onClick = { shown = !shown }) {
                            Icon(
                                if (shown) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = stringResource(if (shown) R.string.garmin_key_hide else R.string.garmin_key_show),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
                Text(
                    stringResource(R.string.garmin_key_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConnect(key.text.toString()) }, enabled = canConnect) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.checking) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.garmin_connect))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
