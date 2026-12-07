package io.github.sophanitkeo.editingapp.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.SportsScore
import androidx.compose.material.icons.filled.SportsTennis
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.core.graphics.withTranslation
import io.github.sophanitkeo.editingapp.core.model.Badge
import io.github.sophanitkeo.editingapp.core.model.SportIcon
import java.util.concurrent.ConcurrentHashMap

/** The icons of stickers and badges, as shapes Android's canvas can draw at any size. */
object OverlayIcons {

    fun vector(icon: SportIcon): ImageVector = when (icon) {
        SportIcon.RUN -> Icons.AutoMirrored.Filled.DirectionsRun
        SportIcon.BIKE -> Icons.AutoMirrored.Filled.DirectionsBike
        SportIcon.TENNIS -> Icons.Filled.SportsTennis
        SportIcon.TROPHY -> Icons.Filled.EmojiEvents
        SportIcon.MEDAL -> Icons.Filled.MilitaryTech
        SportIcon.TIMER -> Icons.Filled.Timer
        SportIcon.FLAG -> Icons.Filled.Flag
        SportIcon.FIRE -> Icons.Filled.LocalFireDepartment
    }

    fun vector(badge: Badge): ImageVector = when (badge) {
        Badge.REPLAY -> Icons.Filled.Replay
        Badge.SLOW_MO -> Icons.Filled.SlowMotionVideo
        Badge.PB -> Icons.Filled.Star
        Badge.FINISH -> Icons.Filled.SportsScore
        Badge.WIN -> Icons.Filled.EmojiEvents
    }

    private val shapes = ConcurrentHashMap<ImageVector, IconShape>()

    fun shape(vector: ImageVector): IconShape = shapes.getOrPut(vector) { IconShape.of(vector) }
}

/** An icon's outline in its own 24×24-style viewport. Draw it with [draw]. */
class IconShape private constructor(
    private val viewportWidth: Float,
    private val viewportHeight: Float,
    private val parts: List<Part>,
) {
    private class Part(val path: Path, val alpha: Float)

    /** Draws the icon filling a [size]×[size] square whose top-left corner is ([left], [top]). */
    fun draw(canvas: Canvas, left: Float, top: Float, size: Float, paint: Paint) {
        val baseAlpha = paint.alpha
        canvas.withTranslation(left, top) {
            scale(size / viewportWidth, size / viewportHeight)
            parts.forEach { part ->
                paint.alpha = (baseAlpha * part.alpha).toInt().coerceIn(0, 255)
                drawPath(part.path, paint)
            }
        }
        paint.alpha = baseAlpha
    }

    companion object {
        fun of(vector: ImageVector): IconShape {
            val parts = mutableListOf<Part>()
            fun visit(group: VectorGroup) {
                for (node in group) {
                    when (node) {
                        is VectorPath -> {
                            val path = node.pathData.toPath().asAndroidPath()
                            path.fillType = if (node.pathFillType == PathFillType.EvenOdd) {
                                Path.FillType.EVEN_ODD
                            } else {
                                Path.FillType.WINDING
                            }
                            parts += Part(path, node.fillAlpha)
                        }
                        is VectorGroup -> visit(node)
                    }
                }
            }
            visit(vector.root)
            return IconShape(vector.viewportWidth, vector.viewportHeight, parts)
        }
    }
}
