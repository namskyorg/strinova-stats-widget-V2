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
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Native Android Soft Light Glass engine (HyperOS 4 / Apple Liquid Glass optics):
 * - Floating Activities: real SurfaceFlinger GPU window blur (API 31+) clipped via Drawable.getOutline(),
 *   paired with an Android 13+ (API 33+) AGSL RuntimeShader for per-pixel SDF optical bevel & light scatter.
 * - RemoteViews Widget: composites the exact aligned background + character layer behind the stats bar,
 *   applies true separable StackBlur + curved-edge optical refraction + vibrancy lift, and caches the bitmap.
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
        val accentText = blend(accent, Color.WHITE, 0.46f)
        val surfaceTop = if (blurActive) {
            blend(accent, Color.rgb(38, 44, 56), 0.84f)
        } else {
            blend(accent, Color.rgb(20, 25, 36), 0.85f)
        }
        val surfaceBottom = if (blurActive) {
            blend(accent, Color.rgb(20, 24, 34), 0.88f)
        } else {
            blend(accent, Color.rgb(11, 15, 24), 0.88f)
        }
        val fieldFill = blend(accent, Color.rgb(30, 36, 48), 0.82f)
        val subtleFill = blend(accent, Color.rgb(42, 49, 62), 0.80f)
        return Palette(accent, accentText, surfaceTop, surfaceBottom, fieldFill, subtleFill, blurActive)
    }

    /**
     * Enables real GPU cross-window blur on Android 12+ (API 31+) by attaching a rounded SoftGlassDrawable
     * directly as the Window background (with non-zero Outline alpha so SurfaceFlinger blurs inside it).
     */
    fun applyWindowGlass(
        activity: Activity,
        cornerRadiusDp: Float = 24f,
        blurRadiusDp: Int = 44
    ): Palette {
        val window = activity.window
        val density = activity.resources.displayMetrics.density
        var blurActive = false
        if (Build.VERSION.SDK_INT >= 31) {
            val enabled = runCatching { activity.windowManager.isCrossWindowBlurEnabled }.getOrDefault(false)
            if (enabled) {
                blurActive = true
            }
        }
        val pal = palette(activity, blurActive)
        val windowGlass = SoftGlassDrawable(
            topColor = pal.surfaceTop,
            bottomColor = pal.surfaceBottom,
            cornerRadiusPx = cornerRadiusDp * density,
            fillAlpha = if (blurActive) 104 else 218,
            rimAlpha = 76,
            sheenAlpha = 26,
            strokeWidthPx = (0.58f * density).coerceAtLeast(1.1f),
            useAgsl = true
        )
        window.setBackgroundDrawable(windowGlass)
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        if (Build.VERSION.SDK_INT >= 31 && blurActive) {
            runCatching {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.setBackgroundBlurRadius((blurRadiusDp * density).toInt())
                window.attributes = window.attributes.apply {
                    blurBehindRadius = (12f * density).toInt()
                }
            }
        }
        window.setDimAmount(if (blurActive) 0.18f else 0.44f)
        return pal
    }

    fun animateEnter(view: View) {
        view.alpha = 0f
        view.scaleX = 0.97f
        view.scaleY = 0.97f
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
                        .setDuration(80L)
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

    /**
     * Native Android Soft Light Glass Drawable:
     * - API 33+: Runs a GPU AGSL RuntimeShader (per-pixel SDF rounded-rect soft-light scattering,
     *   whisper-thin 0.55dp optical specular rim, micro-frosted noise to eliminate flat gradient banding,
     *   and touch-tracking soft caustic glow).
     * - API 26–32: Clean vector fallback with identical hairline proportions.
     * - Implements getOutline() with alpha=1f so Android 12+ SurfaceFlinger clips window blur cleanly.
     */
    class SoftGlassDrawable(
        private val topColor: Int,
        private val bottomColor: Int,
        private val cornerRadiusPx: Float,
        private val fillAlpha: Int = 112,
        private val rimAlpha: Int = 68,
        private val sheenAlpha: Int = 24,
        private val strokeWidthPx: Float = 1.4f,
        private val useAgsl: Boolean = true
    ) : Drawable() {
        private val boundsF = RectF()
        private val clipPath = Path()
        private val agslPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokeWidthPx
        }
        private val touchPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        private var runtimeShader: RuntimeShader? = null
        private var touchX = 0f
        private var touchY = 0f
        private var touchStrength = 0f
        private var touchAnimator: ValueAnimator? = null

        override fun getOutline(outline: Outline) {
            if (!bounds.isEmpty) {
                outline.setRoundRect(bounds, cornerRadiusPx)
                outline.alpha = 1f
            }
        }

        override fun onBoundsChange(bounds: Rect) {
            super.onBoundsChange(bounds)
            val w = bounds.width().toFloat().coerceAtLeast(1f)
            val h = bounds.height().toFloat().coerceAtLeast(1f)
            val inset = strokeWidthPx * 0.5f
            boundsF.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
            clipPath.reset()
            clipPath.addRoundRect(boundsF, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)

            if (useAgsl && Build.VERSION.SDK_INT >= 33) {
                val shader = runtimeShader ?: runCatching { RuntimeShader(SOFT_GLASS_AGSL) }.getOrNull()
                runtimeShader = shader
                if (shader != null) {
                    shader.setFloatUniform("uSize", w, h)
                    shader.setFloatUniform("uRadius", min(cornerRadiusPx, min(w, h) * 0.5f))
                    shader.setFloatUniform("uTopColor", Color.red(topColor) / 255f, Color.green(topColor) / 255f, Color.blue(topColor) / 255f)
                    shader.setFloatUniform("uBotColor", Color.red(bottomColor) / 255f, Color.green(bottomColor) / 255f, Color.blue(bottomColor) / 255f)
                    shader.setFloatUniform("uFillAlpha", fillAlpha / 255f)
                    shader.setFloatUniform("uRimAlpha", rimAlpha / 255f)
                    shader.setFloatUniform("uSheenAlpha", sheenAlpha / 255f)
                    shader.setFloatUniform("uStrokePx", strokeWidthPx)
                    shader.setFloatUniform("uTouch", touchX, touchY, touchStrength)
                    agslPaint.shader = shader
                    return
                }
            }

            // Fallback shader setup for API 26–32
            fillPaint.shader = LinearGradient(
                boundsF.left, boundsF.top, boundsF.right, boundsF.bottom,
                intArrayOf(
                    withAlpha(blend(topColor, Color.WHITE, 0.06f), fillAlpha),
                    withAlpha(bottomColor, fillAlpha)
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            sheenPaint.shader = LinearGradient(
                0f, boundsF.top, 0f, boundsF.top + h * 0.30f,
                intArrayOf(Color.argb(sheenAlpha, 255, 255, 255), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            rimPaint.shader = LinearGradient(
                boundsF.left, boundsF.top, boundsF.right, boundsF.bottom,
                intArrayOf(
                    Color.argb(rimAlpha, 255, 255, 255),
                    Color.argb((rimAlpha * 0.18f).toInt(), 255, 255, 255),
                    Color.argb((rimAlpha * 0.14f).toInt(), 255, 255, 255),
                    Color.argb((rimAlpha * 0.52f).toInt(), 255, 255, 255)
                ),
                floatArrayOf(0f, 0.30f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        fun onTouchPress(x: Float, y: Float) {
            touchX = x
            touchY = y
            animateTouch(1.0f, 85L)
        }

        fun onTouchMove(x: Float, y: Float) {
            if (touchStrength <= 0.01f) return
            touchX = x
            touchY = y
            invalidateSelf()
        }

        fun onTouchRelease() {
            animateTouch(0f, 175L)
        }

        private fun animateTouch(target: Float, durationMs: Long) {
            touchAnimator?.cancel()
            touchAnimator = ValueAnimator.ofFloat(touchStrength, target).apply {
                duration = durationMs
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    touchStrength = it.animatedValue as Float
                    invalidateSelf()
                }
                start()
            }
        }

        override fun draw(canvas: Canvas) {
            if (bounds.isEmpty) return
            if (Build.VERSION.SDK_INT >= 33 && runtimeShader != null) {
                runtimeShader?.setFloatUniform("uTouch", touchX, touchY, touchStrength)
                canvas.save()
                canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
                canvas.drawRect(0f, 0f, bounds.width().toFloat(), bounds.height().toFloat(), agslPaint)
                canvas.restore()
                return
            }

            canvas.drawRoundRect(boundsF, cornerRadiusPx, cornerRadiusPx, fillPaint)
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRect(boundsF.left, boundsF.top, boundsF.right, boundsF.top + boundsF.height() * 0.30f, sheenPaint)
            if (touchStrength > 0.005f) {
                val radius = max(boundsF.width(), boundsF.height()) * 0.62f
                val a = (touchStrength * 46f).toInt().coerceIn(0, 56)
                touchPaint.shader = RadialGradient(
                    touchX, touchY, radius.coerceAtLeast(18f),
                    intArrayOf(Color.argb(a, 255, 255, 255), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(boundsF, touchPaint)
            }
            canvas.restore()
            if (rimAlpha > 0) {
                canvas.drawRoundRect(boundsF, cornerRadiusPx, cornerRadiusPx, rimPaint)
            }
        }

        override fun setAlpha(alpha: Int) {
            agslPaint.alpha = alpha
            fillPaint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            agslPaint.colorFilter = colorFilter
            fillPaint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /**
     * Composites the EXACT region of (widget background + readability scrim + character layer)
     * sitting directly behind the widget stats bar, runs a real separable Gaussian-like StackBlur,
     * applies curved-edge liquid optical refraction + HyperOS Soft Light vibrancy, and finishes
     * with a razor-thin 0.55dp hairline specular rim. Cached by key for zero idle CPU/battery cost.
     */
    fun renderWidgetGlassPanel(
        context: Context,
        width: Int,
        height: Int,
        radiusDp: Float,
        mode: WidgetVisualConfig.GlassMode,
        backdrop: Bitmap?,
        characterLayer: Bitmap?,
        widgetWidthDp: Int,
        widgetHeightDp: Int,
        compact: Boolean,
        contentSignature: String
    ): Bitmap {
        val wallpaperColors: WallpaperColors? = if (Build.VERSION.SDK_INT >= 27) {
            runCatching {
                WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            }.getOrNull()
        } else null
        val primary = wallpaperColors?.primaryColor?.toArgb() ?: Color.rgb(112, 128, 152)
        val secondary = wallpaperColors?.secondaryColor?.toArgb() ?: Color.rgb(66, 78, 98)

        val key = "v260|$width|$height|${radiusDp.toInt()}|${mode.id}|$primary|$secondary|$widgetWidthDp|$widgetHeightDp|$compact|$contentSignature"
        if (cachedPanelKey == key) {
            cachedPanelBitmap?.takeIf { !it.isRecycled }?.let { return it }
        }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val rect = RectF(0.8f, 0.8f, width - 0.8f, height - 0.8f)
        val radius = radiusDp * (width / 360f)
        val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }

        canvas.save()
        canvas.clipPath(clipPath)

        // 1. Composite the EXACT underlying layers (background + scrim + character) behind the stats bar
        val blurW = 320
        val blurH = (blurW.toFloat() * height / width.coerceAtLeast(1)).toInt().coerceIn(52, 84)
        val composite = renderUnderlyingRegion(
            targetW = blurW,
            targetH = blurH,
            backdrop = backdrop,
            characterLayer = characterLayer,
            widgetWidthDp = widgetWidthDp.coerceAtLeast(180).toFloat(),
            widgetHeightDp = widgetHeightDp.coerceAtLeast(120).toFloat(),
            compact = compact,
            mode = mode
        )
        if (composite != null) {
            val frostAlpha = when (mode) {
                WidgetVisualConfig.GlassMode.SOFT -> 244
                WidgetVisualConfig.GlassMode.CLEAR -> 228
                WidgetVisualConfig.GlassMode.SMOKED -> 236
            }
            canvas.drawBitmap(composite, null, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = frostAlpha
            })
            composite.recycle()
        }

        // 2. Soft Light Glass translucent veil (tinted gently by wallpaper, never muddy)
        val darkMix = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 0.62f
            WidgetVisualConfig.GlassMode.CLEAR -> 0.45f
            WidgetVisualConfig.GlassMode.SMOKED -> 0.82f
        }
        val veilAlpha = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 76
            WidgetVisualConfig.GlassMode.CLEAR -> 42
            WidgetVisualConfig.GlassMode.SMOKED -> 148
        }
        val c1 = blend(primary, Color.rgb(12, 16, 24), darkMix)
        val c2 = blend(secondary, Color.rgb(10, 14, 22), (darkMix + 0.05f).coerceAtMost(0.92f))
        canvas.drawRect(rect, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    withAlpha(blend(c1, Color.WHITE, 0.10f), veilAlpha),
                    withAlpha(c2, (veilAlpha + 10).coerceAtMost(188))
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        })

        // 3. Soft upper light scatter (HyperOS 4 Soft Light Glass glow)
        val sheenPeak = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 32
            WidgetVisualConfig.GlassMode.CLEAR -> 42
            WidgetVisualConfig.GlassMode.SMOKED -> 16
        }
        canvas.drawRect(RectF(rect.left, rect.top, rect.right, height * 0.36f), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, rect.top, 0f, height * 0.36f,
                intArrayOf(
                    Color.argb(sheenPeak, 255, 255, 255),
                    Color.argb((sheenPeak * 0.25f).toInt(), 255, 255, 255),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
        })

        // 4. Subtle bottom counter-reflection
        val bottomPeak = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 18
            WidgetVisualConfig.GlassMode.CLEAR -> 26
            WidgetVisualConfig.GlassMode.SMOKED -> 10
        }
        canvas.drawRect(RectF(rect.left, height * 0.78f, rect.right, rect.bottom), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, height * 0.78f, 0f, rect.bottom,
                intArrayOf(Color.TRANSPARENT, Color.argb(bottomPeak, 255, 255, 255)),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        })
        canvas.restore()

        // 5. Razor-thin 0.55dp hairline optical rim (subtle, never thick chalky white)
        val rimPeak = when (mode) {
            WidgetVisualConfig.GlassMode.SOFT -> 96
            WidgetVisualConfig.GlassMode.CLEAR -> 124
            WidgetVisualConfig.GlassMode.SMOKED -> 64
        }
        val strokePx = (width / 640f).coerceIn(1.0f, 1.35f)
        canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(
                    Color.argb(rimPeak, 255, 255, 255),
                    Color.argb((rimPeak * 0.16f).toInt(), 255, 255, 255),
                    Color.argb((rimPeak * 0.12f).toInt(), 255, 255, 255),
                    Color.argb((rimPeak * 0.48f).toInt(), 255, 255, 255)
                ),
                floatArrayOf(0f, 0.28f, 0.74f, 1f),
                Shader.TileMode.CLAMP
            )
        })

        cachedPanelKey = key
        cachedPanelBitmap = bitmap
        return bitmap
    }

    /**
     * Renders the exact portion of widget_bg + readability scrim + characterLayer sitting behind
     * widget_stats_panel_container, blurs it with true separable StackBlur, then applies
     * curved-edge liquid optical refraction and vibrancy boost.
     */
    private fun renderUnderlyingRegion(
        targetW: Int,
        targetH: Int,
        backdrop: Bitmap?,
        characterLayer: Bitmap?,
        widgetWidthDp: Float,
        widgetHeightDp: Float,
        compact: Boolean,
        mode: WidgetVisualConfig.GlassMode
    ): Bitmap? {
        return runCatching {
            // Exact normalized coordinates of widget_stats_panel_container inside the widget
            val padH = if (compact) 10f else 12f
            val panelHeightDp = if (compact) 56f else 72f
            val belowPanelDp = if (compact) 12f else 19f // widget_updated + bottom padding

            val leftNorm = (padH / widgetWidthDp).coerceIn(0f, 0.15f)
            val rightNorm = (1f - padH / widgetWidthDp).coerceIn(0.85f, 1f)
            val bottomNorm = (1f - belowPanelDp / widgetHeightDp).coerceIn(0.75f, 0.98f)
            val topNorm = (bottomNorm - panelHeightDp / widgetHeightDp).coerceIn(0.35f, bottomNorm - 0.12f)

            val scaleX = targetW / (rightNorm - leftNorm)
            val scaleY = targetH / (bottomNorm - topNorm)
            val fullW = scaleX
            val fullH = scaleY
            val offsetX = -leftNorm * fullW
            val offsetY = -topNorm * fullH

            val canvasBitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val c = Canvas(canvasBitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            // Base dark fill so transparent left fade on custom backgrounds doesn't go hollow
            c.drawColor(Color.rgb(16, 20, 28))

            // Draw center-cropped widget_bg aligned to the full widget bounds
            if (backdrop != null && !backdrop.isRecycled && backdrop.width > 0 && backdrop.height > 0) {
                val bgScale = max(fullW / backdrop.width, fullH / backdrop.height)
                val drawW = backdrop.width * bgScale
                val drawH = backdrop.height * bgScale
                val bgLeft = offsetX + (fullW - drawW) * 0.5f
                val bgTop = offsetY + (fullH - drawH) * 0.5f
                c.drawBitmap(backdrop, null, RectF(bgLeft, bgTop, bgLeft + drawW, bgTop + drawH), paint)
            }

            // Draw readability scrim aligned to widget
            val scrim = Paint().apply {
                shader = LinearGradient(
                    offsetX, 0f, offsetX + fullW, 0f,
                    intArrayOf(Color.TRANSPARENT, Color.argb(16, 7, 11, 17), Color.argb(62, 7, 11, 17)),
                    floatArrayOf(0f, 0.50f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            c.drawRect(0f, 0f, targetW.toFloat(), targetH.toFloat(), scrim)

            // Draw exact aligned character layer right behind the stats bar!
            if (characterLayer != null && !characterLayer.isRecycled) {
                c.drawBitmap(characterLayer, null, RectF(offsetX, offsetY, offsetX + fullW, offsetY + fullH), paint)
            }

            // True smooth Gaussian-like StackBlur (zero blocky pixels!)
            val blurRadius = when (mode) {
                WidgetVisualConfig.GlassMode.SOFT -> 20
                WidgetVisualConfig.GlassMode.CLEAR -> 12
                WidgetVisualConfig.GlassMode.SMOKED -> 24
            }
            stackBlur(canvasBitmap, blurRadius)

            // Curved-edge optical refraction + HyperOS Soft Light vibrancy (saturation + gentle lift)
            val srcPixels = IntArray(targetW * targetH)
            val outPixels = IntArray(targetW * targetH)
            canvasBitmap.getPixels(srcPixels, 0, targetW, 0, 0, targetW, targetH)

            val cx = targetW * 0.5f
            val cy = targetH * 0.5f
            val edgeBand = min(targetW, targetH) * 0.26f
            val refract = when (mode) {
                WidgetVisualConfig.GlassMode.SOFT -> 4.2f
                WidgetVisualConfig.GlassMode.CLEAR -> 5.6f
                WidgetVisualConfig.GlassMode.SMOKED -> 2.4f
            }
            val satBoost = when (mode) {
                WidgetVisualConfig.GlassMode.SOFT -> 1.24f
                WidgetVisualConfig.GlassMode.CLEAR -> 1.32f
                WidgetVisualConfig.GlassMode.SMOKED -> 1.06f
            }
            val lift = when (mode) {
                WidgetVisualConfig.GlassMode.SOFT -> 1.06f
                WidgetVisualConfig.GlassMode.CLEAR -> 1.12f
                WidgetVisualConfig.GlassMode.SMOKED -> 0.88f
            }

            for (y in 0 until targetH) {
                val minDistY = min(y.toFloat(), (targetH - 1 - y).toFloat())
                for (x in 0 until targetW) {
                    val minDistX = min(x.toFloat(), (targetW - 1 - x).toFloat())
                    val minDist = min(minDistX, minDistY)
                    var sx = x.toFloat()
                    var sy = y.toFloat()
                    if (minDist < edgeBand) {
                        val t = 1f - (minDist / edgeBand)
                        val curve = t * t * refract
                        val dx = x - cx
                        val dy = y - cy
                        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
                        sx -= (dx / len) * curve
                        sy -= (dy / len) * curve
                    }
                    val ix = sx.toInt().coerceIn(0, targetW - 1)
                    val iy = sy.toInt().coerceIn(0, targetH - 1)
                    val px = srcPixels[iy * targetW + ix]
                    val r0 = ((px ushr 16) and 0xFF).toFloat()
                    val g0 = ((px ushr 8) and 0xFF).toFloat()
                    val b0 = (px and 0xFF).toFloat()
                    val luma = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
                    val r = ((luma + (r0 - luma) * satBoost) * lift).toInt().coerceIn(0, 255)
                    val g = ((luma + (g0 - luma) * satBoost) * lift).toInt().coerceIn(0, 255)
                    val b = ((luma + (b0 - luma) * satBoost) * lift).toInt().coerceIn(0, 255)
                    outPixels[y * targetW + x] = Color.argb(255, r, g, b)
                }
            }
            canvasBitmap.setPixels(outPixels, 0, targetW, 0, 0, targetW, targetH)
            canvasBitmap
        }.getOrNull()
    }

    /** Fast O(W*H) separable StackBlur (Mario Klingemann algorithm) for creamy optical frost. */
    private fun stackBlur(bitmap: Bitmap, radius: Int) {
        if (radius < 1) return
        val w = bitmap.width
        val h = bitmap.height
        val pix = IntArray(w * h)
        bitmap.getPixels(pix, 0, w, 0, 0, w, h)

        val wm = w - 1
        val hm = h - 1
        val wh = w * h
        val div = radius + radius + 1

        val r = IntArray(wh)
        val g = IntArray(wh)
        val b = IntArray(wh)
        var rsum: Int; var gsum: Int; var bsum: Int
        var x: Int; var y: Int; var i: Int; var p: Int
        var yp: Int; var yi: Int; var yw: Int
        val vmin = IntArray(max(w, h))

        var divsum = (div + 1) shr 1
        divsum *= divsum
        val dv = IntArray(256 * divsum)
        for (idx in dv.indices) dv[idx] = idx / divsum

        yw = 0; yi = 0
        val stack = Array(div) { IntArray(3) }
        var stackpointer: Int; var stackstart: Int
        var sir: IntArray
        var rbs: Int
        val r1 = radius + 1
        var routsum: Int; var goutsum: Int; var boutsum: Int
        var rinsum: Int; var ginsum: Int; var binsum: Int

        y = 0
        while (y < h) {
            rinsum = 0; ginsum = 0; binsum = 0
            routsum = 0; goutsum = 0; boutsum = 0
            rsum = 0; gsum = 0; bsum = 0
            i = -radius
            while (i <= radius) {
                p = pix[yi + min(wm, max(i, 0))]
                sir = stack[i + radius]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = p and 0x0000ff
                rbs = r1 - abs(i)
                rsum += sir[0] * rbs; gsum += sir[1] * rbs; bsum += sir[2] * rbs
                if (i > 0) {
                    rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                } else {
                    routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                }
                i++
            }
            stackpointer = radius
            x = 0
            while (x < w) {
                r[yi] = dv[rsum]; g[yi] = dv[gsum]; b[yi] = dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (y == 0) vmin[x] = min(x + radius + 1, wm)
                p = pix[yw + vmin[x]]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = p and 0x0000ff
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer % div]
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2]
                yi++
                x++
            }
            yw += w
            y++
        }

        x = 0
        while (x < w) {
            rinsum = 0; ginsum = 0; binsum = 0
            routsum = 0; goutsum = 0; boutsum = 0
            rsum = 0; gsum = 0; bsum = 0
            yp = -radius * w
            i = -radius
            while (i <= radius) {
                yi = max(0, yp) + x
                sir = stack[i + radius]
                sir[0] = r[yi]; sir[1] = g[yi]; sir[2] = b[yi]
                rbs = r1 - abs(i)
                rsum += r[yi] * rbs; gsum += g[yi] * rbs; bsum += b[yi] * rbs
                if (i > 0) {
                    rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                } else {
                    routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                }
                if (i < hm) yp += w
                i++
            }
            yi = x
            stackpointer = radius
            y = 0
            while (y < h) {
                pix[yi] = (0xff000000.toInt()) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (x == 0) vmin[y] = min(y + r1, hm) * w
                p = x + vmin[y]
                sir[0] = r[p]; sir[1] = g[p]; sir[2] = b[p]
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer]
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2]
                yi += w
                y++
            }
            x++
        }
        bitmap.setPixels(pix, 0, w, 0, 0, w, h)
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

    // Android 13+ (API 33+) native GPU AGSL shader for HyperOS 4 Soft Light Glass surfaces
    private const val SOFT_GLASS_AGSL = """
        uniform float2 uSize;
        uniform float uRadius;
        uniform float3 uTopColor;
        uniform float3 uBotColor;
        uniform float uFillAlpha;
        uniform float uRimAlpha;
        uniform float uSheenAlpha;
        uniform float uStrokePx;
        uniform float3 uTouch;

        float sdRoundBox(float2 p, float2 b, float r) {
            float2 q = abs(p) - b + float2(r);
            return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
        }

        float hash12(float2 p) {
            float3 p3 = fract(float3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        half4 main(float2 fragCoord) {
            float2 halfSize = uSize * 0.5;
            float2 p = fragCoord - halfSize;
            float d = sdRoundBox(p, halfSize - float2(0.5), uRadius);
            float mask = 1.0 - smoothstep(-0.75, 0.75, d);
            if (mask <= 0.001) return half4(0.0);

            float2 uv = fragCoord / max(uSize, float2(1.0));
            // Smooth diagonal tonal body + subtle frosted micro-grain to eliminate flat HTML banding
            float gradT = clamp(uv.y * 0.75 + uv.x * 0.25, 0.0, 1.0);
            float3 baseRgb = mix(uTopColor, uBotColor, gradT);
            float grain = (hash12(fragCoord) - 0.5) * 0.022;
            baseRgb = clamp(baseRgb + float3(grain), 0.0, 1.0);

            // Soft upper light scatter + gentle bottom counter-bounce
            float topScatter = pow(clamp(1.0 - uv.y * 2.4, 0.0, 1.0), 2.0) * uSheenAlpha;
            float botBounce = pow(clamp((uv.y - 0.72) / 0.28, 0.0, 1.0), 2.0) * (uSheenAlpha * 0.45);

            // Whisper-thin directional optical hairline rim (0.55dp)
            float rimMask = smoothstep(-uStrokePx * 1.45, -uStrokePx * 0.35, d) * mask;
            float2 normDir = normalize(p / max(halfSize, float2(1.0)) + float2(0.0001));
            float topLeftLight = pow(clamp(dot(normDir, normalize(float2(-0.62, -0.78))), 0.0, 1.0), 1.6);
            float botRightLight = pow(clamp(dot(normDir, normalize(float2(0.62, 0.78))), 0.0, 1.0), 2.0) * 0.55;
            float rimIntensity = uRimAlpha * (0.14 + 0.86 * topLeftLight + botRightLight) * rimMask;

            // Interactive touch caustic highlight
            float touchGlow = 0.0;
            if (uTouch.z > 0.005) {
                float dist = length(fragCoord - uTouch.xy);
                float maxR = max(uSize.x, uSize.y) * 0.62;
                touchGlow = pow(clamp(1.0 - dist / max(maxR, 16.0), 0.0, 1.0), 2.0) * 0.20 * uTouch.z;
            }

            float lightAdd = topScatter + botBounce + touchGlow;
            float finalAlpha = clamp((uFillAlpha + lightAdd * 0.45 + rimIntensity * 0.85) * mask, 0.0, 1.0);
            float3 finalRgb = clamp(baseRgb + float3(lightAdd * 0.9 + rimIntensity), 0.0, 1.0);
            return half4(finalRgb * finalAlpha, finalAlpha);
        }
    """
}
