package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.TextAlign
import io.github.sophanitkeo.editingapp.core.model.TextBox
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.template.TextColors
import io.github.sophanitkeo.editingapp.core.template.TextPreset
import io.github.sophanitkeo.editingapp.core.template.TextPresets
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ChoiceChip
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ColorSwatches
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.FadeSwatches
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.OverlayPanelFrame
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ToolDivider
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ToolRow
import io.github.sophanitkeo.editingapp.render.OverlayFonts

/**
 * The tools for a text: its words and ready-made looks first, then on videos how it moves, and its font, colors and
 * the rest one by one.
 */
@Composable
internal fun TextPanel(
    overlay: TextOverlay,
    context: OverlayContext,
    actions: OverlayPanelActions,
    typingWords: MutableState<Boolean>,
    modifier: Modifier = Modifier,
) {
    var tab by rememberSaveable(overlay.id) { mutableIntStateOf(0) }
    var typing by typingWords
    val update = { style: TextStyle -> actions.onUpdate(overlay.copy(style = style)) }
    OverlayPanelFrame(
        tabs = listOf(R.string.panel_tab_styles, R.string.panel_tab_font, R.string.panel_tab_color, R.string.panel_tab_format),
        tab = tab,
        onTab = { tab = it },
        onDelete = actions.onDelete,
        onDone = actions.onDone,
        modifier = modifier,
        sharedAfter = 1,
    ) {
        when (tab) {
            0 -> StylesTab(overlay, context as? OverlayContext.Video, actions.onPickTextStyle, onEditWords = { typing = true })
            1 -> ToolRow {
                FontId.entries.forEach { font ->
                    FontChip(font, selected = overlay.style.font == font) { update(overlay.style.copy(font = font)) }
                }
            }
            2 -> ToolRow {
                ColorSwatches(TextColors.colorOf(overlay.style), onPick = { update(TextColors.inColor(overlay.style, it)) })
                ToolDivider()
                FadeSwatches(TextColors.fadeOf(overlay.style), onPick = { update(TextColors.inFade(overlay.style, it)) })
            }
            else -> FormatTab(overlay.style, update)
        }
    }
    if (typing) {
        TextInputDialog(
            title = R.string.dialog_edit_text,
            initial = overlay.text,
            confirm = R.string.action_save,
            onConfirm = {
                actions.onUpdate(overlay.copy(text = it.trim()))
                typing = false
            },
            onDismiss = { typing = false },
            hint = R.string.dialog_text_hint,
            singleLine = false,
        )
    }
}

/** The words, and ready-made looks for them. On a [video], the looks move, and picking one plays it in the preview. */
@Composable
private fun StylesTab(
    overlay: TextOverlay,
    video: OverlayContext.Video?,
    onPick: (TextPreset) -> Unit,
    onEditWords: () -> Unit,
) {
    val resources = LocalResources.current
    val animated = video != null
    val samples = remember(resources, animated) {
        TextPreset.entries.map { MotionSample.ofPreset(resources.getString(textPresetLabel(it)), it, animated) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        EditWordsTile(onEditWords, Modifier.padding(start = 16.dp, end = 8.dp))
        MotionTiles(
            samples = samples,
            chosen = TextPresets.presetOf(overlay, animated)?.ordinal,
            onPick = { onPick(TextPreset.entries[it]) },
            tile = StyleTile,
            moving = video != null && !video.isPlaying(),
            modifier = Modifier.weight(1f),
            startPadding = 8.dp,
        )
    }
}

private val StyleTile = DpSize(96.dp, 56.dp)

/** Opens the dialog the words are typed in. It stays put in front of the looks. */
@Composable
private fun EditWordsTile(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .size(48.dp, StyleTile.height)
            .clip(TileShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, TileShape)
            .clickable(role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Filled.Edit,
            contentDescription = stringResource(R.string.action_edit_text),
            modifier = Modifier.size(20.dp),
        )
        // The icon already says it, and what it edits.
        Text(
            stringResource(R.string.action_edit),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(top = 4.dp).clearAndSetSemantics {},
        )
    }
}

@Composable
private fun FontChip(font: FontId, selected: Boolean, onClick: () -> Unit) {
    val family = remember(font) { OverlayFonts.resourceOf(font)?.let { FontFamily(Font(it)) } ?: FontFamily.Default }
    val name = FONT_NAMES[font] ?: stringResource(R.string.font_system)
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                name,
                fontFamily = family,
                fontWeight = if (font == FontId.SYSTEM) FontWeight.Bold else null,
                fontSize = 16.sp,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

/** Font names are names, the same in every language; the phone's own font is described instead. */
private val FONT_NAMES = mapOf(
    FontId.BEBAS_NEUE to "Bebas Neue",
    FontId.OSWALD to "Oswald",
    FontId.ANTON to "Anton",
    FontId.TEKO to "Teko",
    FontId.BARLOW_CONDENSED to "Barlow",
)

/** What goes around the letters, and how the lines sit. */
@Composable
private fun FormatTab(style: TextStyle, update: (TextStyle) -> Unit) {
    ToolRow {
        ChoiceChip(style.shadow, R.string.text_style_shadow) { update(style.copy(shadow = !style.shadow)) }
        ChoiceChip(style.outline != null, R.string.text_style_outline) {
            update(TextColors.withOutline(style, on = style.outline == null))
        }
        ChoiceChip(style.glow != null, R.string.text_style_glow) { update(TextColors.withGlow(style, on = style.glow == null)) }
        ChoiceChip(style.box != null, R.string.text_style_box) {
            update(style.copy(box = if (style.box == null) TextBox() else null))
        }
        ChoiceChip(style.allCaps, R.string.text_style_caps) { update(style.copy(allCaps = !style.allCaps)) }
        ToolDivider()
        AlignButton(style, TextAlign.START, Icons.AutoMirrored.Filled.FormatAlignLeft, R.string.text_align_start, update)
        AlignButton(style, TextAlign.CENTER, Icons.Filled.FormatAlignCenter, R.string.text_align_center, update)
        AlignButton(style, TextAlign.END, Icons.AutoMirrored.Filled.FormatAlignRight, R.string.text_align_end, update)
    }
}

@Composable
private fun AlignButton(style: TextStyle, align: TextAlign, icon: ImageVector, label: Int, update: (TextStyle) -> Unit) {
    IconToggleButton(checked = style.align == align, onCheckedChange = { update(style.copy(align = align)) }) {
        Icon(
            icon,
            contentDescription = stringResource(label),
            tint = if (style.align == align) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@StringRes
internal fun textPresetLabel(preset: TextPreset): Int = when (preset) {
    TextPreset.PLAIN -> R.string.text_preset_plain
    TextPreset.SLAM -> R.string.text_preset_slam
    TextPreset.NEON -> R.string.text_preset_neon
    TextPreset.VOLT -> R.string.text_preset_volt
    TextPreset.FLIP_BOARD -> R.string.text_preset_flip_board
    TextPreset.BROADCAST -> R.string.text_preset_broadcast
    TextPreset.GOLD -> R.string.text_preset_gold
    TextPreset.FIRE -> R.string.text_preset_fire
    TextPreset.GLITCH -> R.string.text_preset_glitch
    TextPreset.COMIC -> R.string.text_preset_comic
    TextPreset.CAPTIONS -> R.string.text_preset_captions
    TextPreset.TYPEWRITER -> R.string.text_preset_typewriter
    TextPreset.CINEMATIC -> R.string.text_preset_cinematic
    TextPreset.RAINBOW -> R.string.text_preset_rainbow
    TextPreset.ICE -> R.string.text_preset_ice
    TextPreset.BOUNCE -> R.string.text_preset_bounce
}
