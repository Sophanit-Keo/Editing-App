package io.github.sophanitkeo.editingapp.render

import android.content.Context
import android.content.res.Resources
import android.graphics.Typeface
import android.util.Log
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import io.github.sophanitkeo.editingapp.R
import io.github.sophanitkeo.editingapp.core.model.FontId
import java.util.concurrent.ConcurrentHashMap

/**
 * The fonts overlays are drawn with, loaded once each. Letters a font lacks, such as Khmer or Thai ones, come from
 * the phone's own fonts. Safe to use from any thread.
 */
class OverlayFonts(context: Context) {
    private val appContext = context.applicationContext
    private val loaded = ConcurrentHashMap<FontId, Typeface>()

    fun typeface(font: FontId): Typeface = loaded.getOrPut(font) { load(font) }

    private fun load(font: FontId): Typeface {
        val res = resourceOf(font) ?: return Typeface.DEFAULT_BOLD
        return try {
            ResourcesCompat.getFont(appContext, res) ?: Typeface.DEFAULT_BOLD
        } catch (e: Resources.NotFoundException) {
            Log.w(TAG, "Couldn't load the font $font", e)
            Typeface.DEFAULT_BOLD
        }
    }

    companion object {
        private const val TAG = "OverlayFonts"

        /** The bundled font file, or null for the phone's own font. */
        @FontRes
        fun resourceOf(font: FontId): Int? = when (font) {
            FontId.BEBAS_NEUE -> R.font.bebas_neue
            FontId.OSWALD -> R.font.oswald_bold
            FontId.ANTON -> R.font.anton
            FontId.TEKO -> R.font.teko_semibold
            FontId.BARLOW_CONDENSED -> R.font.barlow_condensed_bold
            FontId.SYSTEM -> null
        }
    }
}
