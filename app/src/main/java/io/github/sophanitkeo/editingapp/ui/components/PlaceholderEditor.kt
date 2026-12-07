package io.github.sophanitkeo.editingapp.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sophanitkeo.editingapp.LocalAppContainer
import io.github.sophanitkeo.editingapp.R

/** Stands in for an editor that isn't built yet: shows the project's name so navigation can be checked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceholderEditor(title: String, projectId: String, onBack: () -> Unit) {
    val repository = LocalAppContainer.current.projectRepository
    var name by remember { mutableStateOf<String?>(null) }
    var missing by remember { mutableStateOf(false) }
    LaunchedEffect(projectId) {
        val project = runCatching { repository.load(projectId) }.getOrNull()
        name = project?.name
        missing = project == null
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(name ?: title) },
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
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(if (missing) R.string.editor_missing_project else R.string.editor_not_ready),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
