package io.github.sophanitkeo.editingapp.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Sport

val Sport.icon: ImageVector
    get() = when (this) {
        Sport.RUNNING -> Icons.AutoMirrored.Filled.DirectionsRun
        Sport.CYCLING -> Icons.AutoMirrored.Filled.DirectionsBike
        Sport.TENNIS -> Icons.Filled.SportsTennis
        Sport.OTHER -> Icons.Filled.EmojiEvents
    }

@get:StringRes
val Sport.label: Int
    get() = when (this) {
        Sport.RUNNING -> R.string.sport_running
        Sport.CYCLING -> R.string.sport_cycling
        Sport.TENNIS -> R.string.sport_tennis
        Sport.OTHER -> R.string.sport_other
    }
