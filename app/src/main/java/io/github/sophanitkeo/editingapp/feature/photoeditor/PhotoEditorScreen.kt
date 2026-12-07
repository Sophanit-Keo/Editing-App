package io.github.sophanitkeo.editingapp.feature.photoeditor

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.ui.components.PlaceholderEditor

@Composable
fun PhotoEditorScreen(projectId: String, onBack: () -> Unit) {
    PlaceholderEditor(title = stringResource(R.string.photo_editor_title), projectId = projectId, onBack = onBack)
}
