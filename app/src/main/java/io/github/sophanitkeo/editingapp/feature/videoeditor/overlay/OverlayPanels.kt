package io.github.sophanitkeo.editingapp.feature.videoeditor.overlay

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign as UiTextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.activity.ActivityStats
import io.github.sophanitkeo.editingapp.core.model.ActivityLink
import io.github.sophanitkeo.editingapp.core.model.ActivitySummary
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.BadgeOverlay
import io.github.sophanitkeo.editingapp.core.model.ClockFormat
import io.github.sophanitkeo.editingapp.core.model.FinalSetFormat
import io.github.sophanitkeo.editingapp.core.model.FontId
import io.github.sophanitkeo.editingapp.core.model.ImageOverlay
import io.github.sophanitkeo.editingapp.core.model.MatchResult
import io.github.sophanitkeo.editingapp.core.model.MediaOverlay
import io.github.sophanitkeo.editingapp.core.model.OverlayItem
import io.github.sophanitkeo.editingapp.core.model.Player
import io.github.sophanitkeo.editingapp.core.model.RaceClockOverlay
import io.github.sophanitkeo.editingapp.core.model.Rgba
import io.github.sophanitkeo.editingapp.core.model.RouteOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStickerOverlay
import io.github.sophanitkeo.editingapp.core.model.RouteStyle
import io.github.sophanitkeo.editingapp.core.model.ScoreboardConfig
import io.github.sophanitkeo.editingapp.core.model.ScoreboardKind
import io.github.sophanitkeo.editingapp.core.model.ScoreboardOverlay
import io.github.sophanitkeo.editingapp.core.model.SetResult
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import io.github.sophanitkeo.editingapp.core.model.StatField
import io.github.sophanitkeo.editingapp.core.model.StatType
import io.github.sophanitkeo.editingapp.core.model.StatsLayout
import io.github.sophanitkeo.editingapp.core.model.StatsOverlay
import io.github.sophanitkeo.editingapp.core.model.StatsSource
import io.github.sophanitkeo.editingapp.core.model.StickerOverlay
import io.github.sophanitkeo.editingapp.core.model.TextAlign
import io.github.sophanitkeo.editingapp.core.model.TextBox
import io.github.sophanitkeo.editingapp.core.model.TextOutline
import io.github.sophanitkeo.editingapp.core.model.TextOverlay
import io.github.sophanitkeo.editingapp.core.model.TextStyle
import io.github.sophanitkeo.editingapp.core.model.UnitSystem
import io.github.sophanitkeo.editingapp.core.model.VideoProject
import io.github.sophanitkeo.editingapp.core.render.OverlayTimeline
import io.github.sophanitkeo.editingapp.core.render.ScoreState
import io.github.sophanitkeo.editingapp.core.sports.ScoreTimeline
import io.github.sophanitkeo.editingapp.core.sports.StatFormatter
import io.github.sophanitkeo.editingapp.core.sports.StatParser
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ChoiceChip
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ColorDot
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ColorSwatches
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.GroupLabel
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.LocalOverlayCopy
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.LocalSharedTab
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.OverlayPanelFrame
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.SharedTab
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ToolDivider
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.ToolRow
import io.github.sophanitkeo.editingapp.feature.videoeditor.panels.isLightColor
import io.github.sophanitkeo.editingapp.render.OverlayFonts
import io.github.sophanitkeo.editingapp.render.OverlayIcons
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import kotlin.math.roundToLong

/** What the overlay panels can ask for. Defaults do nothing, for previews and tests. */
class OverlayPanelActions(
    /** A new version of the selected overlay: same ID, new text, style or settings. */
    val onUpdate: (OverlayItem) -> Unit = {},
    /** Like [onUpdate], as a slider moves: one undo step with the moves after it, until [onChangeFinished]. */
    val onChange: (OverlayItem) -> Unit = {},
    val onChangeFinished: () -> Unit = {},
    val onDelete: () -> Unit = {},
    /** On a video, makes a copy of the selected overlay. */
    val onDuplicate: () -> Unit = {},
    val onDone: () -> Unit = {},
    val onScorePoint: (Player) -> Unit = {},
    val onUndoPoint: () -> Unit = {},
    /** Sets the selected race clock to read this time at the playhead. */
    val onSetClock: (raceTimeUs: Long) -> Unit = {},
    /** On a video, the Animate tab's. */
    val motion: MotionActions = MotionActions(),
)

/** Most stats an overlay holds: more would not fit a phone screen. */
const val MAX_STATS: Int = 6

/** Most sets a typed-in tennis result holds: a best-of-five match. */
const val MAX_SETS: Int = 5

/** Highest total a points board's typed-in result goes to. */
private const val MAX_POINTS = 999

/** What an overlay's panel works on: a video at its playhead, or a photo. */
sealed interface OverlayContext {
    val sport: Sport

    /** A watch activity is linked, so stats can follow it. */
    val hasActivity: Boolean get() = false

    /** The linked watch activity, when there is one: its totals fill in a route sticker's stats. */
    val activity: ActivityLink? get() = null

    /** On a video, scoreboards count points and race clocks are set at [playheadUs]. */
    class Video(val project: VideoProject, val playheadUs: () -> Long) : OverlayContext {
        override val sport: Sport get() = project.sport
        override val hasActivity: Boolean get() = project.activity != null
        override val activity: ActivityLink? get() = project.activity
    }

    /** On a photo, a scoreboard shows a result typed in. */
    class Photo(override val sport: Sport, override val activity: ActivityLink? = null) : OverlayContext
}

/**
 * Whether the words of the text overlay [overlayId] are being typed, in the dialog its panel shows then. The panel opens
 * it, and so does a tap on the text in the preview once it's selected.
 */
@Composable
fun rememberTypingWords(overlayId: String?): MutableState<Boolean> = rememberSaveable(overlayId) { mutableStateOf(false) }

/**
 * What a tap in the preview does: [onSelect] gets the overlay tapped, or null for none. When that's the [selected] one
 * already and it's a text, its words can be typed instead.
 */
fun selectOrType(
    selected: OverlayItem?,
    typingWords: MutableState<Boolean>,
    onSelect: (String?) -> Unit,
): (String?) -> Unit = { id ->
    if (selected is TextOverlay && selected.id == id) typingWords.value = true else onSelect(id)
}

/**
 * The tools for the selected overlay, shown instead of the tool bar. On a video, every overlay can also be animated, and
 * all but scoreboards copied.
 */
@Composable
fun OverlayPanel(
    overlay: OverlayItem,
    context: OverlayContext,
    actions: OverlayPanelActions,
    modifier: Modifier = Modifier,
    typingWords: MutableState<Boolean> = rememberTypingWords(overlay.id),
) {
    val video = context as? OverlayContext.Video
    val animate = video?.let {
        SharedTab(R.string.panel_tab_animate, key = overlay.id) { MotionTab(overlay, it.playheadUs, actions.motion) }
    }
    CompositionLocalProvider(
        LocalSharedTab provides animate,
        LocalOverlayCopy provides actions.onDuplicate.takeIf { video != null && overlay !is ScoreboardOverlay },
    ) { PanelFor(overlay, context, actions, typingWords, modifier) }
}

@Composable
private fun PanelFor(
    overlay: OverlayItem,
    context: OverlayContext,
    actions: OverlayPanelActions,
    typingWords: MutableState<Boolean>,
    modifier: Modifier,
) {
    when (overlay) {
        is TextOverlay -> TextPanel(overlay, actions, typingWords, modifier)
        is ScoreboardOverlay -> ScoreboardPanel(overlay, context, actions, modifier)
        is StatsOverlay -> StatsPanel(overlay, context.sport, context.hasActivity, actions, modifier)
        is RaceClockOverlay -> when (context) {
            is OverlayContext.Video -> ClockPanel(overlay, context.project, context.playheadUs, actions, modifier)
            // A photo has no race time to show: it can only go.
            is OverlayContext.Photo -> OverlayPanelFrame(
                tabs = listOf(R.string.panel_tab_clock),
                tab = 0,
                onTab = {},
                onDelete = actions.onDelete,
                onDone = actions.onDone,
                modifier = modifier,
            ) {}
        }
        is BadgeOverlay -> BadgePanel(overlay, actions, modifier)
        is StickerOverlay -> StickerPanel(overlay, actions, modifier)
        is RouteOverlay -> RoutePanel(overlay, actions, modifier)
        is RouteStickerOverlay -> RouteStickerPanel(overlay, context.activity?.summary, actions, modifier)
        is MediaOverlay -> MediaLayerPanel(overlay, actions, modifier)
        // Photos are added and changed in the photo editor, which has a panel of its own for them.
        is ImageOverlay -> OverlayPanelFrame(
            tabs = listOf(R.string.panel_tab_photo),
            tab = 0,
            onTab = {},
            onDelete = actions.onDelete,
            onDone = actions.onDone,
            modifier = modifier,
        ) {}
    }
}

// ---- Text ---------------------------------------------------------------------------------------

@Composable
private fun TextPanel(overlay: TextOverlay, actions: OverlayPanelActions, typingWords: MutableState<Boolean>, modifier: Modifier) {
    var tab by rememberSaveable(overlay.id) { mutableIntStateOf(0) }
    var editing by typingWords
    val style = overlay.style
    val update = { newStyle: TextStyle -> actions.onUpdate(overlay.copy(style = newStyle)) }
    OverlayPanelFrame(
        tabs = listOf(R.string.panel_tab_text, R.string.panel_tab_font, R.string.panel_tab_color, R.string.panel_tab_style),
        tab = tab,
        onTab = { tab = it },
        onDelete = actions.onDelete,
        onDone = actions.onDone,
        modifier = modifier,
    ) {
        when (tab) {
            0 -> ToolRow {
                AssistChip(
                    onClick = { editing = true },
                    label = { Text(overlay.text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit_text)) },
                    modifier = Modifier.widthIn(max = 320.dp),
                )
            }
            1 -> ToolRow {
                FontId.entries.forEach { font ->
                    FontChip(font, selected = style.font == font) { update(style.copy(font = font)) }
                }
            }
            2 -> ToolRow { ColorSwatches(style.color, onPick = { update(style.copy(color = it, outline = style.outline?.let { o -> o.copy(color = outlineFor(it)) })) }) }
            else -> ToolRow {
                ChoiceChip(style.shadow, R.string.text_style_shadow) { update(style.copy(shadow = !style.shadow)) }
                ChoiceChip(style.outline != null, R.string.text_style_outline) {
                    update(style.copy(outline = if (style.outline == null) TextOutline(color = outlineFor(style.color)) else null))
                }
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
    }
    if (editing) {
        TextInputDialog(
            title = R.string.dialog_edit_text,
            initial = overlay.text,
            confirm = R.string.action_save,
            onConfirm = {
                actions.onUpdate(overlay.copy(text = it.trim()))
                editing = false
            },
            onDismiss = { editing = false },
            hint = R.string.dialog_text_hint,
            singleLine = false,
        )
    }
}

/** An outline that stands out from the text: dark around light text, light around dark text. */
private fun outlineFor(textColor: Rgba): Rgba = if (textColor.isLightColor) Rgba.BLACK else Rgba.WHITE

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

// ---- Scoreboard ---------------------------------------------------------------------------------

@Composable
private fun ScoreboardPanel(
    overlay: ScoreboardOverlay,
    context: OverlayContext,
    actions: OverlayPanelActions,
    modifier: Modifier,
) {
    var tab by rememberSaveable(overlay.id) { mutableIntStateOf(0) }
    var editingPlayer by rememberSaveable(overlay.id) { mutableStateOf<Player?>(null) }
    var editingLabel by rememberSaveable(overlay.id) { mutableStateOf(false) }
    val config = overlay.config
    val update = { newConfig: ScoreboardConfig -> actions.onUpdate(overlay.copy(config = newConfig)) }
    val scoreTab = if (context is OverlayContext.Video) R.string.panel_tab_score else R.string.panel_tab_result
    OverlayPanelFrame(
        tabs = listOf(scoreTab, R.string.panel_tab_players, R.string.panel_tab_rules),
        tab = tab,
        onTab = { tab = it },
        onDelete = actions.onDelete,
        onDone = actions.onDone,
        modifier = modifier,
    ) {
        when (tab) {
            0 -> when (context) {
                is OverlayContext.Video -> ScoreTab(overlay, context.project, context.playheadUs, actions)
                is OverlayContext.Photo -> ResultTab(overlay, actions)
            }
            1 -> ToolRow {
                Player.entries.forEach { player ->
                    val competitor = if (player == Player.A) config.a else config.b
                    InputChip(
                        selected = false,
                        onClick = { editingPlayer = player },
                        label = { Text(competitor.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { ColorDot(competitor.color) },
                        trailingIcon = { Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        modifier = Modifier.widthIn(max = 200.dp),
                    )
                }
            }
            else -> RulesTab(config, update, matchRules = context is OverlayContext.Video) { editingLabel = true }
        }
    }
    editingPlayer?.let { player ->
        CompetitorDialog(
            competitor = if (player == Player.A) config.a else config.b,
            onConfirm = {
                update(if (player == Player.A) config.copy(a = it) else config.copy(b = it))
                editingPlayer = null
            },
            onDismiss = { editingPlayer = null },
        )
    }
    if (editingLabel) {
        LabelDialog(
            title = R.string.dialog_scoreboard_label,
            hint = R.string.dialog_scoreboard_label_hint,
            initial = config.periodLabel,
            onConfirm = {
                update(config.copy(periodLabel = it.orEmpty()))
                editingLabel = false
            },
            onDismiss = { editingLabel = false },
        )
    }
}

@Composable
private fun ScoreTab(
    overlay: ScoreboardOverlay,
    project: VideoProject,
    playheadUs: () -> Long,
    actions: OverlayPanelActions,
) {
    val config = overlay.config
    val timeline = remember(project) { OverlayTimeline(project) }
    // Only changes of the score recompose, not every frame of playback.
    val score by remember(timeline, overlay) { derivedStateOf { timeline.scoreAt(overlay, playheadUs()) } }
    val canUndo by remember(project, overlay) {
        derivedStateOf { ScoreTimeline.lastEventAt(project, overlay.id, playheadUs()) != null }
    }
    Column {
        ToolRow {
            Player.entries.forEach { player ->
                val competitor = if (player == Player.A) config.a else config.b
                FilledTonalButton(onClick = { actions.onScorePoint(player) }) {
                    ColorDot(competitor.color)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.score_point_for, competitor.name),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 140.dp),
                    )
                }
            }
            AssistChip(
                onClick = actions.onUndoPoint,
                enabled = canUndo,
                label = { Text(stringResource(R.string.score_undo_point)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
        }
        Text(
            stringResource(R.string.score_here, scoreSummary(score, config)),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
        )
    }
}

/** "6–4 · 3–2 · 30–15": sets so far, games in this set, and points in this game; or a points board's score. */
@Composable
private fun scoreSummary(score: ScoreState, config: ScoreboardConfig): String = when (score) {
    is ScoreState.Points -> "${score.a}–${score.b}"
    is ScoreState.Tennis -> {
        val tennis = score.score
        val parts = tennis.sets.map { "${it.gamesA}–${it.gamesB}" }.toMutableList()
        val winner = tennis.winner
        if (winner == null) {
            parts += "${tennis.gamesA}–${tennis.gamesB}"
            parts += "${tennis.pointLabel(Player.A)}–${tennis.pointLabel(Player.B)}"
        } else {
            parts += stringResource(R.string.score_winner, if (winner == Player.A) config.a.name else config.b.name)
        }
        parts.joinToString(" · ")
    }
}

/**
 * The kind of board, and a points board's label. With [matchRules], also how the match is played, which counting
 * points needs; a typed-in result doesn't.
 */
@Composable
private fun RulesTab(
    config: ScoreboardConfig,
    update: (ScoreboardConfig) -> Unit,
    matchRules: Boolean,
    onEditLabel: () -> Unit,
) {
    val tennis = config.tennis
    ToolRow {
        ChoiceChip(config.kind == ScoreboardKind.TENNIS, R.string.score_kind_tennis) {
            update(config.copy(kind = ScoreboardKind.TENNIS))
        }
        ChoiceChip(config.kind == ScoreboardKind.POINTS, R.string.score_kind_points) {
            update(config.copy(kind = ScoreboardKind.POINTS))
        }
        if (config.kind == ScoreboardKind.TENNIS && !matchRules) return@ToolRow
        ToolDivider()
        if (config.kind == ScoreboardKind.TENNIS) {
            listOf(3, 5).forEach { sets ->
                ChoiceChip(tennis.bestOf == sets, stringResource(R.string.score_best_of, sets), {
                    update(config.copy(tennis = tennis.copy(bestOf = sets)))
                })
            }
            ChoiceChip(tennis.noAd, R.string.score_no_ad) { update(config.copy(tennis = tennis.copy(noAd = !tennis.noAd))) }
            ToolDivider()
            GroupLabel(R.string.score_final_set)
            FinalSetFormat.entries.forEach { format ->
                ChoiceChip(tennis.finalSet == format, finalSetLabel(format)) {
                    update(config.copy(tennis = tennis.copy(finalSet = format)))
                }
            }
            ToolDivider()
            GroupLabel(R.string.score_serves_first)
            Player.entries.forEach { player ->
                val name = if (player == Player.A) config.a.name else config.b.name
                ChoiceChip(config.firstServer == player, name, { update(config.copy(firstServer = player)) })
            }
        } else {
            AssistChip(
                onClick = onEditLabel,
                label = { Text(config.periodLabel.ifBlank { stringResource(R.string.overlay_add_label) }) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
        }
    }
}

/** A typed-in result: tennis sets to tap and change, or each side's total. */
@Composable
private fun ResultTab(overlay: ScoreboardOverlay, actions: OverlayPanelActions) {
    val config = overlay.config
    val result = overlay.result ?: MatchResult()
    val update = { newResult: MatchResult -> actions.onUpdate(overlay.copy(result = newResult)) }
    // The set being changed: one of the sets, or a new one after them.
    var editing by rememberSaveable(overlay.id) { mutableStateOf<Int?>(null) }
    when (config.kind) {
        ScoreboardKind.TENNIS -> Column {
            ToolRow {
                result.sets.forEachIndexed { index, set ->
                    val description = setDescription(index + 1, set, config)
                    InputChip(
                        selected = false,
                        onClick = { editing = index },
                        label = { Text(setLabel(set), style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")) },
                        modifier = Modifier.semantics { contentDescription = description },
                    )
                }
                if (result.sets.size < MAX_SETS) {
                    AssistChip(
                        onClick = { editing = result.sets.size },
                        label = { Text(stringResource(R.string.score_add_set)) },
                        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                }
            }
            Text(
                stringResource(if (result.sets.isEmpty()) R.string.score_sets_empty else R.string.score_sets_hint),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
            )
        }
        ScoreboardKind.POINTS -> ToolRow {
            Player.entries.forEachIndexed { index, player ->
                if (index > 0) ToolDivider()
                val competitor = if (player == Player.A) config.a else config.b
                val points = if (player == Player.A) result.pointsA else result.pointsB
                PointsStepper(competitor.name, competitor.color, points) { value ->
                    update(if (player == Player.A) result.copy(pointsA = value) else result.copy(pointsB = value))
                }
            }
        }
    }
    editing?.let { index ->
        val existing = result.sets.getOrNull(index)
        SetResultDialog(
            number = index + 1,
            set = existing ?: SetResult(0, 0),
            names = listOf(config.a.name, config.b.name),
            onConfirm = { set ->
                val sets = if (existing != null) result.sets.mapIndexed { i, old -> if (i == index) set else old } else result.sets + set
                update(result.copy(sets = sets))
                editing = null
            },
            onRemove = existing?.let {
                {
                    update(result.copy(sets = result.sets.filterIndexed { i, _ -> i != index }))
                    editing = null
                }
            },
            onDismiss = { editing = null },
        )
    }
}

/** "6–4", or "7–6(5)" after a tiebreak. */
private fun setLabel(set: SetResult): String =
    "${set.gamesA}–${set.gamesB}" + (set.tiebreakLoserPoints?.let { "($it)" } ?: "")

@Composable
private fun setDescription(number: Int, set: SetResult, config: ScoreboardConfig): String =
    stringResource(R.string.score_set_description, number, config.a.name, set.gamesA, config.b.name, set.gamesB)

/** One side's total, a step at a time. */
@Composable
private fun PointsStepper(name: String, color: Rgba, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ColorDot(color)
        Spacer(Modifier.width(8.dp))
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
        IconButton(onClick = { onChange(value - 1) }, enabled = value > 0) {
            Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.score_points_less, name))
        }
        Text(
            value.toString(),
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            modifier = Modifier.widthIn(min = 24.dp),
            textAlign = UiTextAlign.Center,
        )
        IconButton(onClick = { onChange(value + 1) }, enabled = value < MAX_POINTS) {
            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.score_points_more, name))
        }
    }
}

private fun finalSetLabel(format: FinalSetFormat): Int = when (format) {
    FinalSetFormat.TIEBREAK_7 -> R.string.score_final_tiebreak_7
    FinalSetFormat.TIEBREAK_10 -> R.string.score_final_tiebreak_10
    FinalSetFormat.MATCH_TIEBREAK -> R.string.score_final_match_tiebreak
}

// ---- Stats --------------------------------------------------------------------------------------

/** A stat being edited in the dialog: an existing one at [index], or a new one when [index] is null. */
private data class StatDraft(val index: Int?, val field: StatField)

/**
 * Stats: typed in, or live from the linked watch activity ([hasActivity]), when they show its values as the video
 * plays and only their labels are typed.
 */
@Composable
private fun StatsPanel(overlay: StatsOverlay, sport: Sport, hasActivity: Boolean, actions: OverlayPanelActions, modifier: Modifier) {
    val live = overlay.source == StatsSource.ACTIVITY
    var tab by rememberSaveable(overlay.id) { mutableIntStateOf(0) }
    var draft by remember(overlay.id) { mutableStateOf<StatDraft?>(null) }
    var editingTitle by rememberSaveable(overlay.id) { mutableStateOf(false) }
    var adding by remember(overlay.id) { mutableStateOf(false) }
    val formatter = remember(overlay.units, sport) { StatFormatter(overlay.units, sport) }
    OverlayPanelFrame(
        tabs = listOf(R.string.panel_tab_stats, R.string.panel_tab_style),
        tab = tab,
        onTab = { tab = it },
        onDelete = actions.onDelete,
        onDone = actions.onDone,
        modifier = modifier,
    ) {
        when (tab) {
            0 -> ToolRow {
                if (hasActivity || live) {
                    ChoiceChip(live, R.string.stats_watch_data) {
                        actions.onUpdate(overlay.copy(source = if (live) StatsSource.TYPED else StatsSource.ACTIVITY))
                    }
                    ToolDivider()
                }
                overlay.fields.forEachIndexed { index, field ->
                    InputChip(
                        selected = false,
                        onClick = { draft = StatDraft(index, field) },
                        label = {
                            Text(
                                if (live && field.stat != StatType.CUSTOM) statName(field) else "${statName(field)}  ${formatter.format(field)}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = Modifier.widthIn(max = 220.dp),
                    )
                }
                if (overlay.fields.size < MAX_STATS) {
                    Box {
                        AssistChip(
                            onClick = { adding = true },
                            label = { Text(stringResource(R.string.stats_add)) },
                            leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        )
                        DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
                            StatType.entries.forEach { stat ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(OverlayStrings.statRes(stat))) },
                                    onClick = {
                                        adding = false
                                        if (live && stat != StatType.CUSTOM) {
                                            // The watch fills it in: nothing to type.
                                            actions.onUpdate(overlay.copy(fields = overlay.fields + StatField(stat)))
                                        } else {
                                            draft = StatDraft(null, StatField(stat))
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                AssistChip(
                    onClick = { editingTitle = true },
                    label = {
                        Text(
                            overlay.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.stats_add_title),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = { Icon(Icons.Filled.Title, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.widthIn(max = 200.dp),
                )
            }
            else -> ToolRow {
                StatsLayout.entries.forEach { layout ->
                    ChoiceChip(overlay.layout == layout, statsLayoutLabel(layout)) {
                        actions.onUpdate(overlay.copy(layout = layout))
                    }
                }
                ToolDivider()
                ChoiceChip(overlay.units == UnitSystem.METRIC, R.string.stats_units_metric) {
                    actions.onUpdate(overlay.copy(units = UnitSystem.METRIC))
                }
                ChoiceChip(overlay.units == UnitSystem.IMPERIAL, R.string.stats_units_imperial) {
                    actions.onUpdate(overlay.copy(units = UnitSystem.IMPERIAL))
                }
                ToolDivider()
                ColorSwatches(overlay.accent, onPick = { actions.onUpdate(overlay.copy(accent = it)) })
            }
        }
    }
    draft?.let { current ->
        StatDialog(
            field = current.field,
            units = overlay.units,
            sport = sport,
            valueEditable = !live,
            onConfirm = { field ->
                val fields = overlay.fields.toMutableList()
                if (current.index == null) fields += field else fields[current.index] = field
                actions.onUpdate(overlay.copy(fields = fields))
                draft = null
            },
            onRemove = current.index?.let { index ->
                {
                    actions.onUpdate(overlay.copy(fields = overlay.fields.filterIndexed { i, _ -> i != index }))
                    draft = null
                }
            },
            onDismiss = { draft = null },
        )
    }
    if (editingTitle) {
        LabelDialog(
            title = R.string.dialog_stats_title,
            hint = R.string.dialog_stats_title_hint,
            initial = overlay.title,
            onConfirm = {
                actions.onUpdate(overlay.copy(title = it))
                editingTitle = false
            },
            onDismiss = { editingTitle = false },
        )
    }
}

/** A stat's own label, or its usual name. */
@Composable
private fun statName(field: StatField): String =
    field.label?.takeIf { it.isNotBlank() } ?: stringResource(OverlayStrings.statRes(field.stat))

private fun statsLayoutLabel(layout: StatsLayout): Int = when (layout) {
    StatsLayout.BAR -> R.string.stats_layout_bar
    StatsLayout.CARD -> R.string.stats_layout_card
    StatsLayout.BIG_NUMBER -> R.string.stats_layout_big
}

// ---- Race clock ---------------------------------------------------------------------------------

@Composable
private fun ClockPanel(
    overlay: RaceClockOverlay,
    project: VideoProject,
    playheadUs: () -> Long,
    actions: OverlayPanelActions,
    modifier: Modifier,
) {
    var tab by rememberSaveable(overlay.id) { mutableIntStateOf(0) }
    var setting by rememberSaveable(overlay.id) { mutableStateOf(false) }
    var editingLabel by rememberSaveable(overlay.id) { mutableStateOf(false) }
    val clock = overlay.clock
    val timeline = remember(project) { OverlayTimeline(project) }
    val reading by remember(timeline, overlay) { derivedStateOf { timeline.itemAt(overlay, playheadUs()).clockText } }
    OverlayPanelFrame(
        tabs = listOf(R.string.panel_tab_clock, R.string.panel_tab_style),
        tab = tab,
        onTab = { tab = it },
        onDelete = actions.onDelete,
        onDone = actions.onDone,
        modifier = modifier,
    ) {
        when (tab) {
            0 -> Column {
                ToolRow {
                    FilledTonalButton(onClick = { setting = true }) {
                        Icon(Icons.Filled.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.clock_set_here))
                    }
                    AssistChip(
                        onClick = { editingLabel = true },
                        label = {
                            Text(
                                clock.label?.takeIf { it.isNotBlank() } ?: stringResource(R.string.overlay_add_label),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.widthIn(max = 200.dp),
                    )
                }
                Text(
                    reading?.let { stringResource(R.string.clock_reads, it) } ?: stringResource(R.string.clock_unknown),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
                )
            }
            else -> ToolRow {
                ClockFormat.entries.forEach { format ->
                    ChoiceChip(clock.format == format, clockFormatLabel(format)) {
                        actions.onUpdate(overlay.copy(clock = clock.copy(format = format)))
                    }
                }
                ToolDivider()
                ColorSwatches(clock.accent, onPick = { actions.onUpdate(overlay.copy(clock = clock.copy(accent = it))) })
            }
        }
    }
    if (setting) {
        TextInputDialog(
            title = R.string.dialog_clock_time,
            initial = reading.orEmpty(),
            confirm = R.string.action_save,
            onConfirm = { text ->
                StatParser.parseDuration(text)?.let { seconds -> actions.onSetClock((seconds * 1_000_000).roundToLong()) }
                setting = false
            },
            onDismiss = { setting = false },
            hint = R.string.dialog_clock_time_hint,
            selectAll = true,
            check = { StatParser.parseDuration(it) != null },
        )
    }
    if (editingLabel) {
        LabelDialog(
            title = R.string.dialog_clock_label,
            hint = R.string.dialog_clock_label_hint,
            initial = clock.label,
            onConfirm = {
                actions.onUpdate(overlay.copy(clock = clock.copy(label = it)))
                editingLabel = false
            },
            onDismiss = { editingLabel = false },
        )
    }
}

private fun clockFormatLabel(format: ClockFormat): Int = when (format) {
    ClockFormat.AUTO -> R.string.clock_format_auto
    ClockFormat.H_MM_SS -> R.string.clock_format_hms
    ClockFormat.M_SS -> R.string.clock_format_minutes
    ClockFormat.WITH_TENTHS -> R.string.clock_format_tenths
}

// ---- Routes -------------------------------------------------------------------------------------

/** The watch activity's route or elevation profile: which, whether it shows the way covered, and its colors. */
@Composable
private fun RoutePanel(overlay: RouteOverlay, actions: OverlayPanelActions, modifier: Modifier) {
    var tab by rememberSaveable(overlay.id) { mutableIntStateOf(0) }
    OverlayPanelFrame(
        tabs = listOf(R.string.panel_tab_route, R.string.panel_tab_line, R.string.panel_tab_progress),
        tab = tab,
        onTab = { tab = it },
        onDelete = actions.onDelete,
        onDone = actions.onDone,
        modifier = modifier,
    ) {
        ToolRow {
            when (tab) {
                0 -> {
                    RouteStyle.entries.forEach { style ->
                        ChoiceChip(overlay.style == style, OverlayNames.routeRes(style)) { actions.onUpdate(overlay.copy(style = style)) }
                    }
                    ToolDivider()
                    ChoiceChip(overlay.showProgress, R.string.route_show_progress) {
                        actions.onUpdate(overlay.copy(showProgress = !overlay.showProgress))
                    }
                }
                1 -> ColorSwatches(overlay.color, onPick = { actions.onUpdate(overlay.copy(color = it)) })
                else -> ColorSwatches(overlay.accent, onPick = { actions.onUpdate(overlay.copy(accent = it)) })
            }
        }
    }
}

/** The stats a route sticker can show, in the order they show. */
private val STICKER_STATS = listOf(
    StatType.DISTANCE,
    StatType.PACE,
    StatType.SPEED,
    StatType.ELEVATION_GAIN,
    StatType.TIME,
    StatType.HEART_RATE,
    StatType.POWER,
    StatType.CADENCE,
)

/**
 * A route sticker: which of the activity's totals ([summary]) show under the route, in which units, and its one
 * color. Up to [RouteStickerOverlay.MAX_FIELDS] stats fit; the activity's values are filled in, nothing to type.
 */
@Composable
private fun RouteStickerPanel(overlay: RouteStickerOverlay, summary: ActivitySummary?, actions: OverlayPanelActions, modifier: Modifier) {
    var tab by rememberSaveable(overlay.id) { mutableIntStateOf(0) }
    OverlayPanelFrame(
        tabs = listOf(R.string.panel_tab_stats, R.string.panel_tab_color),
        tab = tab,
        onTab = { tab = it },
        onDelete = actions.onDelete,
        onDone = actions.onDone,
        modifier = modifier,
    ) {
        if (tab == 0) {
            val shown = overlay.fields.map { it.stat }.toSet()
            val full = overlay.fields.size >= RouteStickerOverlay.MAX_FIELDS
            Column {
                ToolRow {
                    STICKER_STATS.forEach { stat ->
                        val total = summary?.let { ActivityStats.total(stat, it) }
                        val selected = stat in shown
                        if (selected || total != null) {
                            ChoiceChip(
                                selected = selected,
                                label = stringResource(OverlayStrings.statRes(stat)),
                                onClick = {
                                    val fields = if (selected) {
                                        overlay.fields.filter { it.stat != stat }
                                    } else {
                                        (overlay.fields + StatField(stat, total)).sortedBy { field ->
                                            STICKER_STATS.indexOf(field.stat).takeIf { it >= 0 } ?: STICKER_STATS.size
                                        }
                                    }
                                    actions.onUpdate(overlay.copy(fields = fields))
                                },
                                enabled = selected || !full,
                            )
                        }
                    }
                    ToolDivider()
                    ChoiceChip(overlay.units == UnitSystem.METRIC, R.string.stats_units_metric) {
                        actions.onUpdate(overlay.copy(units = UnitSystem.METRIC))
                    }
                    ChoiceChip(overlay.units == UnitSystem.IMPERIAL, R.string.stats_units_imperial) {
                        actions.onUpdate(overlay.copy(units = UnitSystem.IMPERIAL))
                    }
                }
                if (full) {
                    Text(
                        stringResource(R.string.route_sticker_stats_full),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
        } else {
            ToolRow { ColorSwatches(overlay.color, onPick = { actions.onUpdate(overlay.copy(color = it)) }) }
        }
    }
}

// ---- Badges and stickers ------------------------------------------------------------------------

@Composable
private fun BadgePanel(overlay: BadgeOverlay, actions: OverlayPanelActions, modifier: Modifier) {
    var tab by rememberSaveable(overlay.id) { mutableIntStateOf(0) }
    OverlayPanelFrame(
        tabs = listOf(R.string.panel_tab_badge, R.string.panel_tab_color),
        tab = tab,
        onTab = { tab = it },
        onDelete = actions.onDelete,
        onDone = actions.onDone,
        modifier = modifier,
    ) {
        ToolRow {
            if (tab == 0) {
                Badge.entries.forEach { badge ->
                    ChoiceChip(overlay.badge == badge, OverlayStrings.badgeRes(badge)) {
                        actions.onUpdate(overlay.copy(badge = badge))
                    }
                }
            } else {
                ColorSwatches(overlay.color, onPick = { actions.onUpdate(overlay.copy(color = it)) })
            }
        }
    }
}

@Composable
private fun StickerPanel(overlay: StickerOverlay, actions: OverlayPanelActions, modifier: Modifier) {
    var tab by rememberSaveable(overlay.id) { mutableIntStateOf(0) }
    OverlayPanelFrame(
        tabs = listOf(R.string.panel_tab_sticker, R.string.panel_tab_color),
        tab = tab,
        onTab = { tab = it },
        onDelete = actions.onDelete,
        onDone = actions.onDone,
        modifier = modifier,
    ) {
        ToolRow {
            if (tab == 0) {
                SportIcon.entries.forEach { icon ->
                    val selected = overlay.icon == icon
                    IconToggleButton(checked = selected, onCheckedChange = { actions.onUpdate(overlay.copy(icon = icon)) }) {
                        Icon(
                            OverlayIcons.vector(icon),
                            contentDescription = stringResource(OverlayNames.iconRes(icon)),
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            } else {
                ColorSwatches(overlay.color, onPick = { actions.onUpdate(overlay.copy(color = it)) })
            }
        }
    }
}
