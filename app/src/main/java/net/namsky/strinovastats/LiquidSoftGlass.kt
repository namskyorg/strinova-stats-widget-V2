package net.namsky.strinovastats

import android.animation.ValueAnimator
import android.app.Activity
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * Optical Soft Light Glass renderer for floating Activities and RemoteViews bitmaps.
 * Uses native API 31+ cross-window hardware blur, zero idle animations, and cached bitmaps.
 */
object LiquidSoftGlass {
    private val fontCache = ConcurrentHashMap<Int, Typeface>()
    private val enterInterpolator = PathInterpolator(0.20f, 0.92f, 0.22f, 1.0f)

    @Volatile private var cachedPanelKey: String? = null
    @Volatile private var cachedPanelBitmap: Bitmap? = null

    data class Palette(
        val accent: Int,
        val accentText: Int,
        val surfaceTop: Int,
        val surfaceBottom: Int,
        val fieldFill: Int,
        val subtleFill: Int
    )

    fun clearPanelCache() {
        cachedPanelKey = null
        cachedPanelBitmap = null
    }

    fun sairaFont(context: Context, fontResId: Int): Typeface {
        return fontCache.getOrPut(fontResId) {
            runCatching { context.resources.getFont(fontResId) }
                .getOrElse { Typeface.create("sans-serif-medium", Typeface.NORMAL) }
        }
    }

    fun palette(context: Context): Palette {
        val rawWallpaper = if (Build.VERSION.SDK_INT >= 27) {
            runCatching {
                WallpaperManager.getInstance(context)
                    .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                    ?.primaryColor
                    ?.toArgb()
            }.getOrNull()
        } else null
        val accent = if (rawWallpaper != null) blend(rawWallpaper, Color.WHITE, 0.16f) else Color.rgb(206, 11, 41)
        val accentText = blend(accent, Color.WHITE, 0.36f)
        val surfaceTop = blend(accent, Color.rgb(14, 20, 31), 0.86f)
        val surfaceBottom = blend(accent, Color.rgb(8, 12, 20), 0.90f)
        val fieldFill = blend(accent, Color.rgb(20, 27, 40), 0.84f)
        val subtleFill = blend(accent, Color.rgb(28, 36, 50), 0.78f)
        return Palette(accent, accentText, surfaceTop, surfaceBottom, fieldFill, subtleFill)
    }

    fun applyWindowGlass(
        activity: Activity,
        blurRadiusDp: Int = 26,
        dimWithBlur: Float = 0.34f,
        dimFallback: Float = 0.48f
    ) {
        val window = activity.window
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        val density = activity.resources.displayMetrics.density
        var blurActive = false
        if (Build.VERSION.SDK_INT >= 31) {
            val enabled = runCatching { activity.windowManager.isCrossWindowBlurEnabled }.getOrDefault(false)
            if (enabled) {
                runCatching {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    window.setBackgroundBlurRadius((blurRadiusDp * density).toInt())
                    window.attributes = window.attributes.apply {
                        blurBehindRadius = (blurRadiusDp * 0.75f * density).toInt()
                    }
                    blurActive = true
                }
            }
        }
        window.setDimAmount(if (blurActive) dimWithBlur else dimFallback)
    }

    fun animateEnter(view: View) {
        view.alpha = 0f
        view.scaleX = 0.965f
        view.scaleY = 0.965f
        view.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(175L)
            .setInterpolator(enterInterpolator)
            .withLayer()
            .start()
    }

    fun attachLiquidTouch(view: View, drawable: SoftGlassDrawable? = null) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(0.982f)
                        .scaleY(0.982f)
                        .setDuration(90L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                    drawable?.onTouchPress(event.x, event.y)
                }
                MotionEvent.ACTION_MOVE -> {
                    drawable?.onTouchMove(event.x, event.y)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(155L)
                        .setInterpolator(enterInterpolator)
                        .start()
                    drawable?.onTouchRelease()
                }
            }
            false
        }
    }

    class SoftGlassDrawable(
        private val topColor: Int,
        private val bottomColor: Int,
        private val cornerRadiusPx: Float,
        private val fillAlpha: Int = 214,
        private val rimStrength: Float = 1.0f,
        private val sheenStrength: Float = 1.0f,
        private val strokeWidthPx: Float = 1.6f
    ) : Drawable() {
        private val boundsF = RectF()
        private val innerF = RectF()
        private val clipPath = Path()
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeWidthPx
        }
        private val touchPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var touchX = 0f
        private var touchY = 0f
        private var touchAlpha = 0f
        private var touchAnimator: ValueAnimator? = null

        override fun onBoundsChange(bounds: Rect) {
            super.onBoundsChange(bounds)
            val h = bounds.height().toFloat().coerceAtLeast(1f)
            val inset = strokeWidthPx * 0.5f
            boundsF.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
            innerF.set(bounds.left + strokeWidthPx, bounds.top + strokeWidthPx, bounds.right - strokeWidthPx, bounds.top + h * 0.24f)

            clipPath.reset()
            clipPath.addRoundRect(boundsF, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)

            fillPaint.shader = LinearGradient(
                boundsF.left, boundsF.top, boundsF.right, boundsF.bottom,
                intArrayOf(
                    withAlpha(topColor, fillAlpha),
                    withAlpha(blend(topColor, bottomColor, 0.55f), (fillAlpha + 6).coerceAtMost(246)),
                    withAlpha(bottomColor, fillAlpha)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )

            val sheenTop = (20 * sheenStrength).toInt().coerceIn(0, 46)
            sheenPaint.shader = LinearGradient(
                0f, boundsF.top, 0f, innerF.bottom,
                intArrayOf(Color.argb(sheenTop, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )

            val rimBright = (96 * rimStrength).toInt().coerceIn(0, 145)
            val rimMid = (24 * rimStrength).toInt().coerceIn(0, 56)
            val rimDim = (14 * rimStrength).toInt().coerceIn(0, 40)
            val rimTail = (48 * rimStrength).toInt().coerceIn(0, 88)
            rimPaint.shader = LinearGradient(
                boundsF.left, boundsF.top, boundsF.right, boundsF.bottom,
                intArrayOf(
                    Color.argb(rimBright, 255, 255, 255),
                    Color.argb(rimMid, 255, 255, 255),
                    Color.argb(rimDim, 255, 255, 255),
                    Color.argb(rimTail, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.34f, 0.70f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        fun onTouchPress(x: Float, y: Float) {
            touchX = x
            touchY = y
            animateTouch(0.18f, 95L)
        }

        fun onTouchMove(x: Float, y: Float) {
            if (touchAlpha <= 0.01f) return
            touchX = x
            touchY = y
            invalidateSelf()
        }

        fun onTouchRelease() {
            animateTouch(0f, 170L)
        }

        private fun animateTouch(target: Float, durationMs: Long) {
            touchAnimator?.cancel()
            touchAnimator = ValueAnimator.ofFloat(touchAlpha, target).apply {
                duration = durationMs
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    touchAlpha = it.animatedValue as Float
                    invalidateSelf()
                }
                start()
            }
        }

        override fun draw(canvas: Canvas) {
            if (bounds.isEmpty) return
            canvas.drawRoundRect(boundsF, cornerRadiusPx, cornerRadiusPx, fillPaint)
            if (sheenStrength > 0.01f) {
                canvas.save()
                canvas.clipPath(clipPath)
                canvas.drawRect(innerF, sheenPaint)
                if (touchAlpha > 0.005f) {
                    val radius = max(boundsF.width(), boundsF.height()) * 0.62f
                    val a = (touchAlpha * 255f).toInt().coerceIn(0, 56)
                    touchPaint.shader = RadialGradient(
                        touchX, touchY, radius.coerceAtLeast(16f),
                        intArrayOf(Color.argb(a, 255, 255, 255), Color.TRANSPARENT),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(boundsF, touchPaint)
                }
                canvas.restore()
            }
            if (rimStrength > 0.01f) {
                canvas.drawRoundRect(boundsF, cornerRadiusPx, cornerRadiusPx, rimPaint)
            }
        }

        override fun setAlpha(alpha: Int) {
            fillPaint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            fillPaint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    fun renderWidgetGlassPanel(
        context: Context,
        width: Int,
        height: Int,
        radiusDp: Float,
        mode: WidgetVisualConfig.GlassMode,
        backdrop: Bitmap?,
        backdropSignature: Long
    ): Bitmap {
        val wallpaperColors: WallpaperColors? = if (Build.VERSION.SDK_INT >= 27) {
            runCatching {
                WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            }.getOrNull()
        } else null
        val primary = wallpaperColors?.primaryColor?.toArgb() ?: Color.rgb(88, 102, 126)
        val secondary = wallpaperColors?.secondaryColor?.toArgb() ?: Color.rgb(48, 58, 76)
        val tertiary = if (Build.VERSION.SDK_INT >= 31) {
            wallpaperColors?.tertiaryColor?.toArgb() ?: secondary
        } else secondary

        val key = "$width|$height|${radiusDp.toInt()}|${mode.id}|$primary|$secondary|$backdropSignature"
        if (cachedPanelKey == key) {
            cachedPanelBitmap?.takeIf { !it.isRecycled }?.let { return it }
        }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val rect = RectF(1f, 1f, width - 1f, height - 1f)
        val radius = radiusDp * (width / 360f)
        val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }

        canvas.save()
        canvas.clipPath(clipPath)

        if (backdrop != null && !backdrop.isRecycled && backdrop.width > 16 && backdrop.height > 16) {
            val frosted = sampleAndBlurLowerBand(backdrop, 68, 14)
            if (frosted != null) {
                val frostAlpha = when (mode) {
                    WidgetVisualConfig.GlassMode.SOFT -> 108
                    WidgetVisualConfig.GlassMode.CLEAR -> 76
                    WidgetVisualConfig.GlassMode.SMOKED -> 54
                }
                val frostPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = frostAlpha
                }
                canvas.drawBitmap(frosted, null, rect, frostPaint)
                frosted.recycle()
            }
        }

        val darkMix = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 0.70f
            WidgetVisualConfig.GlassMode.CLEAR -> 0.56f
            WidgetVisualConfig.GlassMode.SMOKED -> 0.80f
        }
        val bodyAlpha = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 148
            WidgetVisualConfig.GlassMode.CLEAR -> 104
            WidgetVisualConfig.GlassMode.SMOKED -> 196
        }
        val c1 = blend(primary, Color.rgb(6, 10, 17), darkMix)
        val c2 = blend(secondary, Color.rgb(6, 10, 17), (darkMix + 0.04f).coerceAtMost(0.92f))
        val c3 = blend(tertiary, Color.rgb(6, 10, 17), (darkMix + 0.06f).coerceAtMost(0.94f))

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    withAlpha(c1, bodyAlpha),
                    withAlpha(c2, (bodyAlpha + 10).coerceAtMost(235)),
                    withAlpha(c3, bodyAlpha)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(rect, bodyPaint)

        val sheenAlpha = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 22
            WidgetVisualConfig.GlassMode.CLEAR -> 30
            WidgetVisualConfig.GlassMode.SMOKED -> 14
        }
        val sheenRect = RectF(rect.left, rect.top, rect.right, height * 0.22f)
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, rect.top, 0f, sheenRect.bottom,
                intArrayOf(Color.argb(sheenAlpha, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(sheenRect, sheenPaint)

        val bottomGlowRect = RectF(rect.left, height * 0.80f, rect.right, rect.bottom)
        val bottomGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, bottomGlowRect.top, 0f, rect.bottom,
                intArrayOf(Color.TRANSPARENT, Color.argb(12, 255, 255, 255)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(bottomGlowRect, bottomGlowPaint)
        canvas.restore()

        val rimPeak = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 112
            WidgetVisualConfig.GlassMode.CLEAR -> 132
            WidgetVisualConfig.GlassMode.SMOKED -> 78
        }
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (width / 540f).coerceAtLeast(1.1f)
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(
                    Color.argb(rimPeak, 255, 255, 255),
                    Color.argb((rimPeak * 0.24f).toInt(), 255, 255, 255),
                    Color.argb((rimPeak * 0.14f).toInt(), 255, 255, 255),
                    Color.argb((rimPeak * 0.44f).toInt(), 255, 255, 255)
                ),
                floatArrayOf(0f, 0.34f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, radius, radius, rimPaint)

        cachedPanelKey = key
        cachedPanelBitmap = bitmap
        return bitmap
    }

    private fun sampleAndBlurLowerBand(source: Bitmap, targetW: Int, targetH: Int): Bitmap? {
        return runCatching {
            val tiny = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val c = Canvas(tiny)
            val srcTop = (source.height * 0.64f).toInt().coerceIn(0, source.height - 2)
            val srcBottom = (source.height * 0.96f).toInt().coerceIn(srcTop + 1, source.height)
            val srcRect = Rect(0, srcTop, source.width, srcBottom)
            val dstRect = Rect(0, 0, targetW, targetH)
            c.drawBitmap(source, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))
            fastBoxBlur(tiny, 3)
            fastBoxBlur(tiny, 2)
            tiny
        }.getOrNull()
    }

    private fun fastBoxBlur(bitmap: Bitmap, radius: Int) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        val temp = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val div = radius * 2 + 1

        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                var a = 0; var r = 0; var g = 0; var b = 0
                for (k in -radius..radius) {
                    val sx = min(w - 1, max(0, x + k))
                    val px = pixels[rowOffset + sx]
                    a += (px ushr 24) and 0xFF
                    r += (px ushr 16) and 0xFF
                    g += (px ushr 8) and 0xFF
                    b += px and 0xFF
                }
                temp[rowOffset + x] = Color.argb(a / div, r / div, g / div, b / div)
            }
        }
        for (x in 0 until w) {
            for (y in 0 until h) {
                var a = 0; var r = 0; var g = 0; var b = 0
                for (k in -radius..radius) {
                    val sy = min(h - 1, max(0, y + k))
                    val px = temp[sy * w + x]
                    a += (px ushr 24) and 0xFF
                    r += (px ushr 16) and 0xFF
                    g += (px ushr 8) and 0xFF
                    b += px and 0xFF
                }
                pixels[y * w + x] = Color.argb(a / div, r / div, g / div, b / div)
            }
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    fun blend(a: Int, b: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        val s = 1f - t
        return Color.rgb(
            (Color.red(a) * s + Color.red(b) * t).toInt().coerceIn(0, 255),
            (Color.green(a) * s + Color.green(b) * t).toInt().coerceIn(0, 255),
            (Color.blue(a) * s + Color.blue(b) * t).toInt().coerceIn(0, 255)
        )
    }

    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
