package net.namsky.strinovastats

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.min

/** Shared placement model used by both the editor preview and the launcher widget. */
object CharacterLayerComposer {
    const val PREFS = "strinova_character_layout"
    const val KEY_SCALE = "scale"
    const val KEY_OFFSET_X = "offset_x"
    const val KEY_OFFSET_Y = "offset_y"

    const val MIN_SCALE = 0.40f
    const val MAX_SCALE = 3.00f
    const val MIN_OFFSET = -2.50f
    const val MAX_OFFSET = 2.50f

    data class Placement(
        val scale: Float = 1f,
        val offsetX: Float = 0f,
        val offsetY: Float = 0f
    )

    fun read(context: Context): Placement {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Placement(
            scale = prefs.getFloat(KEY_SCALE, 1f).coerceIn(MIN_SCALE, MAX_SCALE),
            offsetX = prefs.getFloat(KEY_OFFSET_X, 0f).coerceIn(MIN_OFFSET, MAX_OFFSET),
            offsetY = prefs.getFloat(KEY_OFFSET_Y, 0f).coerceIn(MIN_OFFSET, MAX_OFFSET)
        )
    }

    fun save(context: Context, placement: Placement) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_SCALE, placement.scale.coerceIn(MIN_SCALE, MAX_SCALE))
            .putFloat(KEY_OFFSET_X, placement.offsetX.coerceIn(MIN_OFFSET, MAX_OFFSET))
            .putFloat(KEY_OFFSET_Y, placement.offsetY.coerceIn(MIN_OFFSET, MAX_OFFSET))
            .apply()
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_SCALE)
            .remove(KEY_OFFSET_X)
            .remove(KEY_OFFSET_Y)
            .apply()
    }

    fun compose(
        source: Bitmap,
        width: Int,
        height: Int,
        compact: Boolean,
        placement: Placement
    ): Bitmap {
        val output = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        draw(Canvas(output), source, output.width.toFloat(), output.height.toFloat(), compact, placement)
        return output
    }

    fun draw(
        canvas: Canvas,
        source: Bitmap,
        width: Float,
        height: Float,
        compact: Boolean,
        placement: Placement
    ) {
        if (width <= 0f || height <= 0f || source.width <= 0 || source.height <= 0) return
        val destination = bounds(source, width, height, compact, placement)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG).apply {
            isFilterBitmap = true
            isDither = true
        }
        canvas.drawBitmap(source, null, destination, paint)
    }

    fun bounds(
        source: Bitmap,
        width: Float,
        height: Float,
        compact: Boolean,
        placement: Placement
    ): RectF {
        val widthRatio = if (compact) 0.74f else 0.82f
        val heightRatio = if (compact) 0.92f else 0.94f
        val baseScale = min(width * widthRatio / source.width, height * heightRatio / source.height)
        val drawScale = baseScale * placement.scale.coerceIn(MIN_SCALE, MAX_SCALE)
        val drawWidth = source.width * drawScale
        val drawHeight = source.height * drawScale
        // Default keeps the character inside the left side; free offsets allow pushing excess art outside the card.
        val defaultCenterX = drawWidth / 2f - width * 0.025f
        val defaultCenterY = height * 0.50f
        val centerX = defaultCenterX + placement.offsetX.coerceIn(MIN_OFFSET, MAX_OFFSET) * width
        val centerY = defaultCenterY + placement.offsetY.coerceIn(MIN_OFFSET, MAX_OFFSET) * height
        return RectF(
            centerX - drawWidth / 2f,
            centerY - drawHeight / 2f,
            centerX + drawWidth / 2f,
            centerY + drawHeight / 2f
        )
    }
}
