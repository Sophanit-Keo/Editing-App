package io.github.sophanitkeo.editingapp.feature.photoeditor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import io.github.sophanitkeo.editingapp.core.model.NormalizedRect
import io.github.sophanitkeo.editingapp.photo.DecodedPhoto

/** Stand-ins for real photos in screenshots: a runner on a track under an evening sky, and the medal they won. */
object SamplePhoto {

    fun runner(width: Int, height: Int): DecodedPhoto {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val w = width.toFloat()
        val h = height.toFloat()
        val horizon = h * 0.5f

        // Sky, then the stands, then the track.
        val sky = LinearGradient(
            0f, 0f, 0f, horizon,
            intArrayOf(0xFF4F86C6.toInt(), 0xFF9CC3E4.toInt(), 0xFFF2D7A0.toInt()),
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, horizon, Paint().apply { shader = sky })
        canvas.drawRect(0f, horizon - h * 0.06f, w, horizon, Paint().apply { color = 0xFF39404D.toInt() })
        val track = LinearGradient(
            0f, horizon, 0f, h,
            intArrayOf(0xFFA9432A.toInt(), 0xFFC8573A.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, horizon, w, h, Paint().apply { shader = track })
        // Lane lines, meeting far away in the middle.
        val lane = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xCCFFFFFF.toInt()
            strokeWidth = w * 0.006f
        }
        for (i in -4..4) {
            canvas.drawLine(w / 2f + i * w * 0.035f, horizon, w / 2f + i * w * 0.32f, h, lane)
        }

        drawRunner(canvas, w, h, 0xFF1C1E24.toInt())
        // A race bib.
        canvas.drawRect(
            w * 0.5f - h * 0.012f, h * 0.47f, w * 0.5f + h * 0.03f, h * 0.52f,
            Paint().apply { color = 0xFFF4F4F4.toInt() },
        )
        return DecodedPhoto(bitmap, NormalizedRect.FULL)
    }

    /** A finisher's medal on its ribbon, on a wooden table. */
    fun medal(width: Int, height: Int): DecodedPhoto {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val w = width.toFloat()
        val h = height.toFloat()
        val table = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(0xFF6B4A2E.toInt(), 0xFF8C6239.toInt(), 0xFF5A3D24.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, Paint().apply { shader = table })
        // The grain of the wood.
        val grain = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x22000000
            strokeWidth = h * 0.006f
        }
        for (i in 1..9) canvas.drawLine(0f, h * i / 10f, w, h * i / 10f + h * 0.04f, grain)

        val cx = w * 0.5f
        val cy = h * 0.6f
        val r = h * 0.24f
        // The ribbon: two bands meeting behind the medal.
        val ribbon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1565C0.toInt() }
        val stripe = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE53935.toInt() }
        for (side in listOf(-1f, 1f)) {
            val band = Path().apply {
                moveTo(cx + side * w * 0.2f, 0f)
                lineTo(cx + side * w * 0.32f, 0f)
                lineTo(cx + side * r * 0.25f, cy - r * 0.6f)
                lineTo(cx - side * r * 0.2f, cy - r * 0.6f)
                close()
            }
            canvas.drawPath(band, ribbon)
            canvas.drawLine(cx + side * w * 0.26f, 0f, cx + side * r * 0.02f, cy - r * 0.6f, Paint(stripe).apply { strokeWidth = w * 0.02f })
        }
        // The medal: gold, lit from the top left, with a raised rim and a star.
        val gold = RadialGradient(
            cx - r * 0.35f, cy - r * 0.35f, r * 1.4f,
            intArrayOf(0xFFFFF3B0.toInt(), 0xFFF2C14E.toInt(), 0xFFB7841F.toInt()),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx + r * 0.05f, cy + r * 0.08f, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55000000 })
        canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = gold })
        canvas.drawCircle(
            cx, cy, r * 0.8f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = r * 0.06f
                color = 0xFFB7841F.toInt()
            },
        )
        val star = Path()
        for (i in 0 until 10) {
            val radius = if (i % 2 == 0) r * 0.45f else r * 0.19f
            val angle = Math.toRadians(-90.0 + i * 36.0)
            val x = cx + radius * Math.cos(angle).toFloat()
            val y = cy + radius * Math.sin(angle).toFloat()
            if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
        }
        star.close()
        canvas.drawPath(star, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFC9952B.toInt() })
        return DecodedPhoto(bitmap, NormalizedRect.FULL)
    }

    /** Where the runner of [runner] is, as the segmenter would find them: opaque on the runner, clear elsewhere. */
    fun runnerMask(width: Int, height: Int): Bitmap {
        val mask = createBitmap(width, height, Bitmap.Config.ALPHA_8)
        drawRunner(Canvas(mask), width.toFloat(), height.toFloat(), 0xFF000000.toInt())
        return mask
    }

    /** The runner, mid-stride, in [color]. */
    private fun drawRunner(canvas: Canvas, w: Float, h: Float, color: Int) {
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = h * 0.045f
        }
        val x = w * 0.5f
        val hip = h * 0.6f
        val shoulder = h * 0.43f
        canvas.drawCircle(x + h * 0.02f, h * 0.36f, h * 0.04f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        canvas.drawLine(x + h * 0.012f, shoulder, x - h * 0.01f, hip, body)
        canvas.drawPath(
            Path().apply {
                moveTo(x - h * 0.01f, hip)
                lineTo(x + h * 0.08f, h * 0.7f)
                lineTo(x + h * 0.06f, h * 0.82f)
                moveTo(x - h * 0.01f, hip)
                lineTo(x - h * 0.06f, h * 0.73f)
                lineTo(x - h * 0.15f, h * 0.76f)
                moveTo(x + h * 0.01f, h * 0.46f)
                lineTo(x + h * 0.07f, h * 0.52f)
                lineTo(x + h * 0.11f, h * 0.45f)
                moveTo(x + h * 0.005f, h * 0.46f)
                lineTo(x - h * 0.06f, h * 0.5f)
                lineTo(x - h * 0.09f, h * 0.57f)
            },
            body,
        )
    }
}
