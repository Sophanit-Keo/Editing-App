package io.github.sophanitkeo.editingapp.feature.videoeditor

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.ui.components.PlaceholderEditor

@Composable
fun VideoEditorScreen(projectId: String, onBack: () -> Unit) {
    PlaceholderEditor(title = stringResource(R.string.video_editor_title), projectId = projectId, onBack = onBack)
}
