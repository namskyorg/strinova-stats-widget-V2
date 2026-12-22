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
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * HyperOS 4 Soft Light Glass + Apple Liquid Glass optical renderer.
 * - Floating Activities: native GPU cross-window hardware blur (API 31+) with rounded window outline,
 *   luminous airy glass veil, inner light scatter, and dual-arc Fresnel specular rims.
 * - RemoteViews Widget: pre-rendered cached bitmap with real background-sampled blur,
 *   curved-edge liquid optical refraction, vibrancy lift, and zero idle CPU/battery cost.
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
        val subtleFill: Int,
        val blurActive: Boolean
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

    fun isHardwareBlurActive(activity: Activity): Boolean {
        if (Build.VERSION.SDK_INT < 31) return false
        return runCatching { activity.windowManager.isCrossWindowBlurEnabled }.getOrDefault(false)
    }

    fun palette(context: Context, blurActive: Boolean = false): Palette {
        val rawWallpaper = if (Build.VERSION.SDK_INT >= 27) {
            runCatching {
                WallpaperManager.getInstance(context)
                    .getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                    ?.primaryColor
                    ?.toArgb()
            }.getOrNull()
        } else null
        val accent = if (rawWallpaper != null) blend(rawWallpaper, Color.WHITE, 0.14f) else Color.rgb(206, 11, 41)
        val accentText = blend(accent, Color.WHITE, 0.44f)
        // Airy, luminous glass tones when hardware blur is active; deeper legible tones when blur is unavailable.
        val surfaceTop = if (blurActive) {
            blend(accent, Color.rgb(34, 42, 56), 0.82f)
        } else {
            blend(accent, Color.rgb(18, 24, 36), 0.84f)
        }
        val surfaceBottom = if (blurActive) {
            blend(accent, Color.rgb(18, 24, 36), 0.86f)
        } else {
            blend(accent, Color.rgb(10, 14, 24), 0.88f)
        }
        val fieldFill = blend(accent, Color.rgb(32, 40, 54), 0.80f)
        val subtleFill = blend(accent, Color.rgb(44, 52, 68), 0.78f)
        return Palette(accent, accentText, surfaceTop, surfaceBottom, fieldFill, subtleFill, blurActive)
    }

    /**
     * Enables real GPU hardware blur on Android 12+ (API 31+) with a rounded window background outline
     * so HyperOS / Android WindowManager clips the blur cleanly to the floating glass card.
     */
    fun applyWindowGlass(
        activity: Activity,
        cornerRadiusDp: Float = 24f,
        blurRadiusDp: Int = 34,
        dimWithBlur: Float = 0.16f,
        dimFallback: Float = 0.44f
    ): Boolean {
        val window = activity.window
        val density = activity.resources.displayMetrics.density
        // Provide a transparent rounded outline drawable so hardware background blur clips smoothly to corners.
        val clipBg = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            cornerRadius = cornerRadiusDp * density
        }
        window.setBackgroundDrawable(clipBg)
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        var blurActive = false
        if (Build.VERSION.SDK_INT >= 31) {
            val enabled = runCatching { activity.windowManager.isCrossWindowBlurEnabled }.getOrDefault(false)
            if (enabled) {
                runCatching {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    window.setBackgroundBlurRadius((blurRadiusDp * density).toInt())
                    window.attributes = window.attributes.apply {
                        blurBehindRadius = (blurRadiusDp * 0.45f * density).toInt()
                    }
                    blurActive = true
                }
            }
        }
        window.setDimAmount(if (blurActive) dimWithBlur else dimFallback)
        return blurActive
    }

    fun animateEnter(view: View) {
        view.alpha = 0f
        view.scaleX = 0.96f
        view.scaleY = 0.96f
        view.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(185L)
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
                        .scaleX(0.980f)
                        .scaleY(0.980f)
                        .setDuration(85L)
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
                        .setDuration(165L)
                        .setInterpolator(enterInterpolator)
                        .start()
                    drawable?.onTouchRelease()
                }
            }
            false
        }
    }

    /**
     * Sculpted Soft Light Glass drawable:
     * 1. Airy translucent body (lets live GPU blur shine through without muddy opacity)
     * 2. Soft top & bottom internal light scatter (backlit glass depth)
     * 3. Inner pillowed refractive halo (thick curved glass lens edge)
     * 4. Dual-arc Fresnel specular rim (top-left + bottom-right crisp catchlights)
     * 5. Touch-tracking liquid caustic highlight (0% CPU when idle)
     */
    class SoftGlassDrawable(
        private val topColor: Int,
        private val bottomColor: Int,
        private val cornerRadiusPx: Float,
        private val fillAlpha: Int = 118,
        private val rimStrength: Float = 1.0f,
        private val sheenStrength: Float = 1.0f,
        private val strokeWidthPx: Float = 1.6f,
        private val innerGlowStrength: Float = 0.85f
    ) : Drawable() {
        private val boundsF = RectF()
        private val innerHaloF = RectF()
        private val topSheenF = RectF()
        private val bottomBounceF = RectF()
        private val clipPath = Path()

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val topSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bottomBouncePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val innerHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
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

            val haloWidth = strokeWidthPx * 2.4f
            innerHaloPaint.strokeWidth = haloWidth
            innerHaloF.set(
                boundsF.left + haloWidth * 0.45f,
                boundsF.top + haloWidth * 0.45f,
                boundsF.right - haloWidth * 0.45f,
                boundsF.bottom - haloWidth * 0.45f
            )

            topSheenF.set(boundsF.left, boundsF.top, boundsF.right, boundsF.top + h * 0.36f)
            bottomBounceF.set(boundsF.left, boundsF.bottom - h * 0.24f, boundsF.right, boundsF.bottom)

            clipPath.reset()
            clipPath.addRoundRect(boundsF, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)

            // Airy translucent glass body with subtle luminous lift
            val midColor = blend(topColor, bottomColor, 0.50f)
            fillPaint.shader = LinearGradient(
                boundsF.left, boundsF.top, boundsF.right, boundsF.bottom,
                intArrayOf(
                    withAlpha(blend(topColor, Color.WHITE, 0.08f), fillAlpha),
                    withAlpha(midColor, (fillAlpha + 8).coerceAtMost(242)),
                    withAlpha(bottomColor, fillAlpha)
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )

            // Soft upper luminous veil
            val sheenPeak = (34 * sheenStrength).toInt().coerceIn(0, 72)
            topSheenPaint.shader = LinearGradient(
                0f, topSheenF.top, 0f, topSheenF.bottom,
                intArrayOf(
                    Color.argb(sheenPeak, 255, 255, 255),
                    Color.argb((sheenPeak * 0.32f).toInt(), 255, 255, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )

            // Subtle bottom counter-reflection (gives liquid glass its luminous base)
            val bouncePeak = (20 * sheenStrength).toInt().coerceIn(0, 44)
            bottomBouncePaint.shader = LinearGradient(
                0f, bottomBounceF.top, 0f, bottomBounceF.bottom,
                intArrayOf(Color.TRANSPARENT, Color.argb(bouncePeak, 255, 255, 255)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )

            // Pillowed inner refractive edge halo
            val haloBright = (46 * innerGlowStrength).toInt().coerceIn(0, 88)
            val haloMid = (10 * innerGlowStrength).toInt().coerceIn(0, 28)
            val haloEnd = (32 * innerGlowStrength).toInt().coerceIn(0, 64)
            innerHaloPaint.shader = LinearGradient(
                boundsF.left, boundsF.top, boundsF.right, boundsF.bottom,
                intArrayOf(
                    Color.argb(haloBright, 255, 255, 255),
                    Color.argb(haloMid, 255, 255, 255),
                    Color.argb(haloMid, 255, 255, 255),
                    Color.argb(haloEnd, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.32f, 0.68f, 1f),
                Shader.TileMode.CLAMP
            )

            // Crisp dual-arc Fresnel outer rim (Apple Liquid Glass / HyperOS 4 signature)
            val rimTopLeft = (176 * rimStrength).toInt().coerceIn(0, 224)
            val rimSideA = (28 * rimStrength).toInt().coerceIn(0, 64)
            val rimSideB = (20 * rimStrength).toInt().coerceIn(0, 50)
            val rimBottomRight = (118 * rimStrength).toInt().coerceIn(0, 168)
            rimPaint.shader = LinearGradient(
                boundsF.left, boundsF.top, boundsF.right, boundsF.bottom,
                intArrayOf(
                    Color.argb(rimTopLeft, 255, 255, 255),
                    Color.argb(rimSideA, 255, 255, 255),
                    Color.argb(rimSideB, 255, 255, 255),
                    Color.argb(rimBottomRight, 255, 255, 255)
                ),
                floatArrayOf(0f, 0.28f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        fun onTouchPress(x: Float, y: Float) {
            touchX = x
            touchY = y
            animateTouch(0.24f, 90L)
        }

        fun onTouchMove(x: Float, y: Float) {
            if (touchAlpha <= 0.01f) return
            touchX = x
            touchY = y
            invalidateSelf()
        }

        fun onTouchRelease() {
            animateTouch(0f, 175L)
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

            canvas.save()
            canvas.clipPath(clipPath)
            if (sheenStrength > 0.01f) {
                canvas.drawRect(topSheenF, topSheenPaint)
                canvas.drawRect(bottomBounceF, bottomBouncePaint)
            }
            if (innerGlowStrength > 0.01f) {
                canvas.drawRoundRect(innerHaloF, (cornerRadiusPx - 1f).coerceAtLeast(1f), (cornerRadiusPx - 1f).coerceAtLeast(1f), innerHaloPaint)
            }
            if (touchAlpha > 0.005f) {
                val radius = max(boundsF.width(), boundsF.height()) * 0.65f
                val a = (touchAlpha * 255f).toInt().coerceIn(0, 74)
                touchPaint.shader = RadialGradient(
                    touchX, touchY, radius.coerceAtLeast(18f),
                    intArrayOf(Color.argb(a, 255, 255, 255), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(boundsF, touchPaint)
            }
            canvas.restore()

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

    /**
     * Pre-rendered & cached Liquid Soft Glass bar for the home-screen widget RemoteViews.
     * Computes real optical edge refraction (curved lens bend along rounded rim) + smooth frosted blur
     * + vibrancy lift + dual-arc Fresnel rim directly from the underlying widget background.
     */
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
        val primary = wallpaperColors?.primaryColor?.toArgb() ?: Color.rgb(112, 128, 152)
        val secondary = wallpaperColors?.secondaryColor?.toArgb() ?: Color.rgb(66, 78, 98)
        val tertiary = if (Build.VERSION.SDK_INT >= 31) {
            wallpaperColors?.tertiaryColor?.toArgb() ?: secondary
        } else secondary

        val key = "v250|$width|$height|${radiusDp.toInt()}|${mode.id}|$primary|$secondary|$backdropSignature"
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

        // 1. Real background-sampled frosted optical refraction (curved liquid edge lens)
        if (backdrop != null && !backdrop.isRecycled && backdrop.width > 16 && backdrop.height > 16) {
            val refracted = sampleAndRefractLowerBand(backdrop, 144, 30, mode)
            if (refracted != null) {
                val frostAlpha = when (mode) {
                    WidgetVisualConfig.GlassMode.SOFT -> 148
                    WidgetVisualConfig.GlassMode.CLEAR -> 124
                    WidgetVisualConfig.GlassMode.SMOKED -> 82
                }
                val frostPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = frostAlpha
                }
                canvas.drawBitmap(refracted, null, rect, frostPaint)
                refracted.recycle()
            }
        }

        // 2. Luminous Soft Light Glass body (no muddy black sludge)
        val darkMix = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 0.58f
            WidgetVisualConfig.GlassMode.CLEAR -> 0.42f
            WidgetVisualConfig.GlassMode.SMOKED -> 0.76f
        }
        val bodyAlpha = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 112
            WidgetVisualConfig.GlassMode.CLEAR -> 74
            WidgetVisualConfig.GlassMode.SMOKED -> 168
        }
        val c1 = blend(primary, Color.rgb(12, 18, 28), darkMix)
        val c2 = blend(secondary, Color.rgb(10, 15, 24), (darkMix + 0.05f).coerceAtMost(0.90f))
        val c3 = blend(tertiary, Color.rgb(12, 18, 28), (darkMix + 0.04f).coerceAtMost(0.90f))

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    withAlpha(blend(c1, Color.WHITE, 0.08f), bodyAlpha),
                    withAlpha(c2, (bodyAlpha + 12).coerceAtMost(220)),
                    withAlpha(c3, bodyAlpha)
                ),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(rect, bodyPaint)

        // 3. Soft Light Glass top internal light scatter
        val sheenAlpha = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 42
            WidgetVisualConfig.GlassMode.CLEAR -> 56
            WidgetVisualConfig.GlassMode.SMOKED -> 24
        }
        val sheenRect = RectF(rect.left, rect.top, rect.right, height * 0.34f)
        canvas.drawRect(sheenRect, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, rect.top, 0f, sheenRect.bottom,
                intArrayOf(
                    Color.argb(sheenAlpha, 255, 255, 255),
                    Color.argb((sheenAlpha * 0.28f).toInt(), 255, 255, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        })

        // 4. Luminous bottom counter-reflection (sculpted glass thickness)
        val bottomAlpha = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 26
            WidgetVisualConfig.GlassMode.CLEAR -> 36
            WidgetVisualConfig.GlassMode.SMOKED -> 14
        }
        val bottomGlowRect = RectF(rect.left, height * 0.74f, rect.right, rect.bottom)
        canvas.drawRect(bottomGlowRect, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, bottomGlowRect.top, 0f, rect.bottom,
                intArrayOf(Color.TRANSPARENT, Color.argb(bottomAlpha, 255, 255, 255)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        })

        // 5. Inner pillowed refractive halo along the curved glass rim
        val haloStroke = (width / 170f).coerceAtLeast(3.0f)
        val haloRect = RectF(
            rect.left + haloStroke * 0.45f,
            rect.top + haloStroke * 0.45f,
            rect.right - haloStroke * 0.45f,
            rect.bottom - haloStroke * 0.45f
        )
        val haloPeak = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 54
            WidgetVisualConfig.GlassMode.CLEAR -> 68
            WidgetVisualConfig.GlassMode.SMOKED -> 32
        }
        canvas.drawRoundRect(haloRect, (radius - 1f).coerceAtLeast(1f), (radius - 1f).coerceAtLeast(1f), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = haloStroke
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(
                    Color.argb(haloPeak, 255, 255, 255),
                    Color.argb((haloPeak * 0.18f).toInt(), 255, 255, 255),
                    Color.argb((haloPeak * 0.14f).toInt(), 255, 255, 255),
                    Color.argb((haloPeak * 0.62f).toInt(), 255, 255, 255)
                ),
                floatArrayOf(0f, 0.30f, 0.70f, 1f),
                Shader.TileMode.CLAMP
            )
        })
        canvas.restore()

        // 6. Crisp dual-arc Fresnel specular outer rim
        val rimPeak = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 178
            WidgetVisualConfig.GlassMode.CLEAR -> 208
            WidgetVisualConfig.GlassMode.SMOKED -> 118
        }
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (width / 460f).coerceAtLeast(1.3f)
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(
                    Color.argb(rimPeak, 255, 255, 255),
                    Color.argb((rimPeak * 0.18f).toInt(), 255, 255, 255),
                    Color.argb((rimPeak * 0.14f).toInt(), 255, 255, 255),
                    Color.argb((rimPeak * 0.64f).toInt(), 255, 255, 255)
                ),
                floatArrayOf(0f, 0.28f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, radius, radius, rimPaint)

        cachedPanelKey = key
        cachedPanelBitmap = bitmap
        return bitmap
    }

    /**
     * Samples the bottom ~34% band of the backdrop, applies smooth 2-pass optical blur,
     * then warps pixels along the perimeter to simulate real curved Liquid Glass edge refraction
     * with subtle vibrancy lift.
     */
    private fun sampleAndRefractLowerBand(
        source: Bitmap,
        targetW: Int,
        targetH: Int,
        mode: WidgetVisualConfig.GlassMode
    ): Bitmap? {
        return runCatching {
            val tiny = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val c = Canvas(tiny)
            val srcTop = (source.height * 0.62f).toInt().coerceIn(0, source.height - 2)
            val srcBottom = (source.height * 0.96f).toInt().coerceIn(srcTop + 1, source.height)
            c.drawBitmap(source, Rect(0, srcTop, source.width, srcBottom), Rect(0, 0, targetW, targetH), Paint(Paint.FILTER_BITMAP_FLAG))

            // Smooth optical frost
            val blurR = when (mode) {
                WidgetVisualConfig.GlassMode.SOFT -> 4
                WidgetVisualConfig.GlassMode.CLEAR -> 2
                WidgetVisualConfig.GlassMode.SMOKED -> 5
            }
            fastBoxBlur(tiny, blurR)
            fastBoxBlur(tiny, (blurR - 1).coerceAtLeast(1))

            // Real curved-edge liquid refraction + mild vibrancy boost
            val srcPixels = IntArray(targetW * targetH)
            val outPixels = IntArray(targetW * targetH)
            tiny.getPixels(srcPixels, 0, targetW, 0, 0, targetW, targetH)

            val cx = targetW * 0.5f
            val cy = targetH * 0.5f
            val edgeBand = min(targetW, targetH) * 0.24f
            val refractStrength = when (mode) {
                WidgetVisualConfig.GlassMode.SOFT -> 2.8f
                WidgetVisualConfig.GlassMode.CLEAR -> 3.6f
                WidgetVisualConfig.GlassMode.SMOKED -> 1.8f
            }
            val lift = when (mode) {
                WidgetVisualConfig.GlassMode.SOFT -> 1.12f
                WidgetVisualConfig.GlassMode.CLEAR -> 1.18f
                WidgetVisualConfig.GlassMode.SMOKED -> 0.96f
            }

            for (y in 0 until targetH) {
                val distTop = y.toFloat()
                val distBot = (targetH - 1 - y).toFloat()
                val minDistY = min(distTop, distBot)
                for (x in 0 until targetW) {
                    val distLeft = x.toFloat()
                    val distRight = (targetW - 1 - x).toFloat()
                    val minDist = min(minDistY, min(distLeft, distRight))

                    var sx = x.toFloat()
                    var sy = y.toFloat()
                    if (minDist < edgeBand) {
                        val t = 1f - (minDist / edgeBand)
                        val curve = t * t * refractStrength
                        val dx = x - cx
                        val dy = y - cy
                        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
                        sx -= (dx / len) * curve
                        sy -= (dy / len) * curve
                    }
                    val ix = sx.toInt().coerceIn(0, targetW - 1)
                    val iy = sy.toInt().coerceIn(0, targetH - 1)
                    val px = srcPixels[iy * targetW + ix]
                    val a = (px ushr 24) and 0xFF
                    val r = (((px ushr 16) and 0xFF) * lift + 6f).toInt().coerceIn(0, 255)
                    val g = (((px ushr 8) and 0xFF) * lift + 6f).toInt().coerceIn(0, 255)
                    val b = ((px and 0xFF) * lift + 8f).toInt().coerceIn(0, 255)
                    outPixels[y * targetW + x] = Color.argb(a, r, g, b)
                }
            }
            tiny.setPixels(outPixels, 0, targetW, 0, 0, targetW, targetH)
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
