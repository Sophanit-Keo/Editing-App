package io.github.sophanitkeo.editingapp.feature.settings

import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.sophanitkeo.editingapp.LocalAppContainer
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.data.AppSettings
import io.github.sophanitkeo.editingapp.data.SettingsRepository
import io.github.sophanitkeo.editingapp.feature.activity.GarminKeyDialog
import io.github.sophanitkeo.editingapp.feature.activity.KeyEntryState
import io.github.sophanitkeo.editingapp.feature.activity.openKeyPage
import io.github.sophanitkeo.editingapp.garmin.GarminException
import io.github.sophanitkeo.editingapp.garmin.GarminSource
import io.github.sophanitkeo.editingapp.ui.label
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(private val repository: SettingsRepository, private val garmin: GarminSource) : ViewModel() {
    val settings: StateFlow<AppSettings?> =
        repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val keyEntry = MutableStateFlow(KeyEntryState())

    val garminState: StateFlow<GarminSettingsState> =
        combine(garmin.connected, keyEntry) { connected, key -> GarminSettingsState(connected, key) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GarminSettingsState(garmin.connected.value))

    fun setUnits(units: UnitSystem) {
        viewModelScope.launch { repository.setUnits(units) }
    }

    fun setSport(sport: Sport) {
        viewModelScope.launch { repository.setSport(sport) }
    }

    /** Opens the dialog for typing in a Garmin key. */
    fun enterGarminKey() {
        keyEntry.update { it.copy(open = true, problem = null) }
    }

    /** Closes the key dialog. A key being checked is still saved if Garmin takes it. */
    fun closeKeyEntry() {
        keyEntry.update { it.copy(open = false, problem = null) }
    }

    /** Checks [key] with Garmin and keeps it if it works. */
    fun connectGarmin(key: String) {
        if (keyEntry.value.checking) return
        keyEntry.update { it.copy(checking = true, problem = null) }
        viewModelScope.launch {
            val problem = try {
                garmin.connect(key)
                null
            } catch (e: GarminException) {
                Log.w(TAG, "Couldn't connect to Garmin", e)
                e.problem
            }
            keyEntry.update { it.checked(problem) }
        }
    }

    /** Deletes the key from the phone. Activities already linked stay in their projects. */
    fun disconnectGarmin() {
        viewModelScope.launch { garmin.disconnect() }
    }

    private companion object {
        const val TAG = "Settings"
    }
}

/** The Garmin Connect section: whether a key is saved, and how checking a new one goes. */
data class GarminSettingsState(val connected: Boolean = false, val key: KeyEntryState = KeyEntryState())

class GarminSettingsActions(
    val onEnterKey: () -> Unit = {},
    val onCloseKeyEntry: () -> Unit = {},
    val onConnect: (key: String) -> Unit = {},
    val onDisconnect: () -> Unit = {},
)

@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenLicenses: () -> Unit) {
    val container = LocalAppContainer.current
    val viewModel: SettingsViewModel = viewModel { SettingsViewModel(container.settingsRepository, container.garminClient) }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val garmin by viewModel.garminState.collectAsStateWithLifecycle()
    SettingsContent(
        settings = settings,
        versionName = container.versionName,
        onBack = onBack,
        onUnits = viewModel::setUnits,
        onSport = viewModel::setSport,
        onLicenses = onOpenLicenses,
        garmin = garmin,
        garminActions = GarminSettingsActions(
            onEnterKey = viewModel::enterGarminKey,
            onCloseKeyEntry = viewModel::closeKeyEntry,
            onConnect = viewModel::connectGarmin,
            onDisconnect = viewModel::disconnectGarmin,
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    settings: AppSettings?,
    versionName: String,
    onBack: () -> Unit,
    onUnits: (UnitSystem) -> Unit,
    onSport: (Sport) -> Unit,
    onLicenses: () -> Unit,
    garmin: GarminSettingsState = GarminSettingsState(),
    garminActions: GarminSettingsActions = GarminSettingsActions(),
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
        ) {
            if (settings != null) {
                Section(stringResource(R.string.settings_units)) {
                    Choices(
                        options = UnitSystem.entries,
                        selected = settings.units,
                        label = {
                            stringResource(
                                if (it == UnitSystem.METRIC) R.string.settings_units_metric else R.string.settings_units_imperial,
                            )
                        },
                        onSelect = onUnits,
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Section(stringResource(R.string.settings_default_sport)) {
                    Choices(
                        options = Sport.entries,
                        selected = settings.sport,
                        label = { stringResource(it.label) },
                        onSelect = onSport,
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            }
            Section(stringResource(R.string.settings_garmin)) {
                GarminSection(garmin, garminActions)
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Section(stringResource(R.string.settings_about)) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(stringResource(R.string.settings_version, versionName), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.settings_privacy),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .clickable(onClick = onLicenses)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(stringResource(R.string.settings_licenses), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.settings_licenses_summary),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Whether Garmin Connect is connected, with the way to connect it with a personal API key or to disconnect it, which
 * deletes the key from the phone.
 */
@Composable
private fun GarminSection(state: GarminSettingsState, actions: GarminSettingsActions) {
    var confirmingDisconnect by rememberSaveable { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // The filled button's edge, or the text button's word, lines up with the section's 20 dp margin.
            .padding(start = 20.dp, end = if (state.connected) 8.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (state.connected) Icons.Filled.CheckCircle else Icons.Filled.Watch,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            stringResource(if (state.connected) R.string.settings_garmin_connected else R.string.settings_garmin_not_connected),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
        )
        if (state.connected) {
            TextButton(onClick = { confirmingDisconnect = true }) { Text(stringResource(R.string.settings_garmin_disconnect)) }
        } else {
            Button(onClick = actions.onEnterKey) { Text(stringResource(R.string.garmin_connect)) }
        }
    }
    if (state.key.open) {
        GarminKeyDialog(
            state = state.key,
            onConnect = actions.onConnect,
            onOpenKeyPage = { openKeyPage(uriHandler, context) },
            onDismiss = actions.onCloseKeyEntry,
        )
    }
    if (confirmingDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmingDisconnect = false },
            title = { Text(stringResource(R.string.settings_garmin_disconnect_title)) },
            text = { Text(stringResource(R.string.settings_garmin_disconnect_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingDisconnect = false
                        actions.onDisconnect()
                    },
                ) { Text(stringResource(R.string.settings_garmin_disconnect)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingDisconnect = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        content()
    }
}

@Composable
private fun <T> Choices(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(Modifier.selectableGroup()) {
        options.forEach { option ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = option == selected, role = Role.RadioButton, onClick = { onSelect(option) })
                    .padding(horizontal = 12.dp, vertical = 2.dp),
            ) {
                RadioButton(selected = option == selected, onClick = null, modifier = Modifier.padding(8.dp))
                Text(label(option), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
