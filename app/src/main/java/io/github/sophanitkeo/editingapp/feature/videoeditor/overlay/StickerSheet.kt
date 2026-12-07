package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.render.OverlayIcons
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import io.github.sophanitkeo.editingapp.ui.theme.BrandColors

private val BadgeFont = FontFamily(Font(R.font.anton))

/** Badges and sport icons to put on the video, as they look there. */
@Composable
fun StickerSheetContent(
    onBadge: (Badge) -> Unit,
    onSticker: (SportIcon) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
    ) {
        Text(stringResource(R.string.stickers_badges), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Badge.entries.forEach { badge ->
                Surface(
                    onClick = { onBadge(badge) },
                    color = BrandColors.Volt,
                    contentColor = BrandColors.Night,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(OverlayIcons.vector(badge), contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(OverlayStrings.badgeRes(badge)), fontFamily = BadgeFont, fontSize = 18.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.stickers_icons), style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SportIcon.entries.forEach { icon ->
                Surface(
                    onClick = { onSticker(icon) },
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(
                        OverlayIcons.vector(icon),
                        contentDescription = stringResource(OverlayNames.iconRes(icon)),
                        modifier = Modifier
                            .padding(14.dp)
                            .size(32.dp),
                    )
                }
            }
        }
    }
}
