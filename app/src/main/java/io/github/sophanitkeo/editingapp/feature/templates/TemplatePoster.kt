package io.github.sophanitkeo.editingapp.feature.templates

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.Sport
import io.github.sophanitkeo.editingapp.core.template.VideoTemplate
import io.github.sophanitkeo.editingapp.feature.photoeditor.TemplateText
import io.github.sophanitkeo.editingapp.render.OverlayStrings
import io.github.sophanitkeo.editingapp.ui.theme.BrandColors
import kotlin.math.roundToInt

private val Anton = FontFamily(Font(R.font.anton))
private val Barlow = FontFamily(Font(R.font.barlow_condensed_bold, FontWeight.Bold))
private val Teko = FontFamily(Font(R.font.teko_semibold, FontWeight.SemiBold))

/** Width over height of a template's poster. */
const val POSTER_ASPECT: Float = 0.7f

/**
 * A small picture of how a [template] video opens, drawn with its own type and colors, [POSTER_ASPECT] wide for its
 * height. It's laid out at one size and scaled to the width it's given, so it looks the same at any size. It's
 * decoration: screen readers skip it, and read the template's name next to it.
 */
@Composable
fun TemplatePoster(template: VideoTemplate, sport: Sport, year: Int, modifier: Modifier = Modifier) {
    Box(modifier.clearAndSetSemantics {}) {
        Box(
            Modifier
                .scaledToWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.verticalGradient(colors(template))),
        ) {
            when (template) {
                VideoTemplate.YEAR_IN_REVIEW -> YearPoster(year)
                VideoTemplate.RACE_DAY -> RacePoster(sport)
                VideoTemplate.PERSONAL_BEST -> PersonalBestPoster()
            }
        }
    }
}

/** The width posters are laid out at, before they're scaled. */
private val DESIGN_WIDTH = 140.dp

/** Lays its content out at [DESIGN_WIDTH], and draws it scaled to the width it's given. */
private fun Modifier.scaledToWidth(): Modifier = layout { measurable, constraints ->
    val designWidth = DESIGN_WIDTH.roundToPx()
    val designHeight = (designWidth / POSTER_ASPECT).roundToInt()
    val placeable = measurable.measure(Constraints.fixed(designWidth, designHeight))
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else designWidth
    val scale = width.toFloat() / designWidth
    layout(width, (designHeight * scale).roundToInt()) {
        placeable.placeWithLayer(0, 0) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

private fun colors(template: VideoTemplate): List<Color> = when (template) {
    VideoTemplate.YEAR_IN_REVIEW -> listOf(Color(0xFF15110A), Color(0xFF6B4A12), Color(0xFFD99A2B))
    VideoTemplate.RACE_DAY -> listOf(Color(0xFF0A1220), Color(0xFF103461), BrandColors.CourtBlue)
    VideoTemplate.PERSONAL_BEST -> listOf(Color(0xFF1A0A02), Color(0xFF8A2E06), BrandColors.SignalOrange)
}

@Composable
private fun BoxScope.YearPoster(year: Int) {
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(year.toString(), fontFamily = Anton, fontSize = 40.sp, lineHeight = 44.sp, color = Color.White)
        Caption(stringResource(R.string.video_template_year_subtitle), BrandColors.Volt)
    }
    // A strip of moments along the bottom.
    Row(
        Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(Color(0xFFF2C46B), Color(0xFFE0863A), Color(0xFFB85C2C), Color(0xFFF7E0A8)).forEach { tone ->
            Box(
                Modifier
                    .size(18.dp, 24.dp)
                    .background(tone.copy(alpha = 0.85f), RoundedCornerShape(3.dp)),
            )
        }
    }
}

@Composable
private fun BoxScope.RacePoster(sport: Sport) {
    Column(
        Modifier
            .align(Alignment.Center)
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(TemplateText.eventRes(sport)).uppercase(),
            fontFamily = Anton,
            fontSize = 21.sp,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Caption(stringResource(R.string.video_template_race_day), BrandColors.Volt)
    }
    Text(
        "0:42:17",
        fontFamily = Teko,
        fontSize = 20.sp,
        lineHeight = 22.sp,
        color = BrandColors.Volt,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 14.dp)
            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp),
    )
}

@Composable
private fun BoxScope.PersonalBestPoster() {
    Text(
        stringResource(OverlayStrings.badgeRes(Badge.PB)),
        fontFamily = Anton,
        fontSize = 16.sp,
        color = BrandColors.Night,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 14.dp)
            .background(BrandColors.Volt, RoundedCornerShape(3.dp))
            .padding(horizontal = 8.dp),
    )
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("38:12", fontFamily = Anton, fontSize = 34.sp, lineHeight = 38.sp, color = Color.White)
        Caption(stringResource(R.string.video_template_personal_best), Color.White)
    }
}

@Composable
private fun Caption(text: String, color: Color, size: TextUnit = 9.sp) {
    Text(text.uppercase(), fontFamily = Barlow, fontSize = size, letterSpacing = 1.5.sp, color = color, maxLines = 1)
}
