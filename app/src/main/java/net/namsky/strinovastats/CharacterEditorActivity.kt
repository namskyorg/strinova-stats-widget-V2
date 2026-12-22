package net.namsky.strinovastats

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/** Floating Super Liquid Soft Glass character editor with direct drag, pinch-zoom, and snap guides. */
class CharacterEditorActivity : Activity() {
    private lateinit var preview: CharacterPreviewView
    private lateinit var scaleLabel: TextView
    private lateinit var scaleBar: SeekBar
    private lateinit var palette: LiquidSoftGlass.Palette
    private var source: Bitmap? = null
    private var background: Bitmap? = null
    private var placement = CharacterLayerComposer.Placement()
    private var compactPreview = false
    private var syncingSeekBar = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = LiquidSoftGlass.palette(this)
        LiquidSoftGlass.applyWindowGlass(this, blurRadiusDp = 28, dimWithBlur = 0.34f, dimFallback = 0.48f)

        source = StatsWidgetProvider.loadCharacterForEditor(this)
        if (source == null) {
            Toast.makeText(this, "Ảnh nhân vật chưa được tải. Hãy cập nhật Widget trước.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        background = StatsWidgetProvider.loadBackgroundForEditor(this)
        placement = CharacterLayerComposer.read(this)
        compactPreview = currentWidgetOptions()?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 200)?.let { it < 185 } ?: false
        buildEditor()
        sizeWindow()
    }

    private fun buildEditor() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(14))
            background = LiquidSoftGlass.SoftGlassDrawable(
                topColor = palette.surfaceTop,
                bottomColor = palette.surfaceBottom,
                cornerRadiusPx = dp(20).toFloat(),
                fillAlpha = 216,
                rimStrength = 1.05f,
                sheenStrength = 0.95f,
                strokeWidthPx = dpF(1.1f)
            )
        }

        panel.addView(TextView(this).apply {
            text = "CĂN CHỈNH NHÂN VẬT"
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = LiquidSoftGlass.sairaFont(this@CharacterEditorActivity, R.font.saira_bold)
            letterSpacing = 0.03f
        }, matchWrap())

        panel.addView(TextView(this).apply {
            text = "Kéo 1 ngón để di chuyển · Chụm 2 ngón để phóng to/thu nhỏ"
            textSize = 10.5f
            setTextColor(Color.rgb(186, 196, 210))
            typeface = LiquidSoftGlass.sairaFont(this@CharacterEditorActivity, R.font.saira_regular)
            setPadding(0, dp(3), 0, dp(10))
        }, matchWrap())

        preview = CharacterPreviewView(
            context = this,
            character = source!!,
            backdrop = background,
            placement = placement,
            accent = palette.accent,
            compact = compactPreview
        ) { changed ->
            placement = changed
            syncScaleControls(changed.scale)
        }
        panel.addView(preview, LinearLayout.LayoutParams(-1, previewHeightDp()))

        scaleLabel = TextView(this).apply {
            text = "KÍCH THƯỚC  ·  ${(placement.scale * 100).toInt()}%"
            textSize = 10f
            setTextColor(palette.accentText)
            typeface = LiquidSoftGlass.sairaFont(this@CharacterEditorActivity, R.font.saira_bold)
            letterSpacing = 0.06f
            setPadding(0, dp(12), 0, dp(1))
        }
        panel.addView(scaleLabel, matchWrap())

        scaleBar = SeekBar(this).apply {
            max = 100
            progress = ((placement.scale - 0.60f) * 100f).toInt().coerceIn(0, 100)
            progressTintList = ColorStateList.valueOf(palette.accent)
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(Color.argb(66, 255, 255, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser || syncingSeekBar) return
                    placement = placement.copy(scale = 0.60f + progress / 100f)
                    scaleLabel.text = "KÍCH THƯỚC  ·  ${(placement.scale * 100).toInt()}%"
                    preview.setPlacement(placement)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        panel.addView(scaleBar, LinearLayout.LayoutParams(-1, dp(36)))

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        val resetBtn = actionButton(
            label = "MẶC ĐỊNH",
            topColor = palette.fieldFill,
            bottomColor = palette.surfaceBottom,
            fillAlpha = 186,
            rimStrength = 0.65f,
            textSizeSp = 10.5f
        ) {
            placement = CharacterLayerComposer.Placement()
            preview.setPlacement(placement)
            syncScaleControls(placement.scale)
        }
        val spacer = View(this)
        val cancelBtn = actionButton(
            label = "✕",
            topColor = palette.subtleFill,
            bottomColor = palette.fieldFill,
            fillAlpha = 198,
            rimStrength = 0.72f,
            textSizeSp = 17f
        ) { finish() }.apply {
            contentDescription = "Hủy chỉnh sửa"
        }
        val saveBtn = actionButton(
            label = "XÁC NHẬN",
            topColor = LiquidSoftGlass.blend(palette.accent, Color.WHITE, 0.08f),
            bottomColor = LiquidSoftGlass.blend(palette.accent, Color.BLACK, 0.22f),
            fillAlpha = 230,
            rimStrength = 1.15f,
            textSizeSp = 11.5f
        ) {
            CharacterLayerComposer.save(this@CharacterEditorActivity, placement)
            StatsWidgetProvider.clearCharacterCache()
            StatsWidgetProvider.refreshWidgets(this@CharacterEditorActivity, "CACHE")
            Toast.makeText(this@CharacterEditorActivity, "Đã lưu vị trí nhân vật.", Toast.LENGTH_SHORT).show()
            finish()
        }.apply {
            contentDescription = "Lưu vị trí nhân vật"
        }

        buttons.addView(resetBtn, LinearLayout.LayoutParams(dp(92), dp(42)))
        buttons.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))
        buttons.addView(cancelBtn, LinearLayout.LayoutParams(dp(46), dp(42)).apply { marginEnd = dp(8) })
        buttons.addView(saveBtn, LinearLayout.LayoutParams(dp(112), dp(42)))
        panel.addView(buttons, matchWrap())

        setContentView(panel)
        LiquidSoftGlass.animateEnter(panel)
    }

    private fun syncScaleControls(scale: Float) {
        scaleLabel.text = "KÍCH THƯỚC  ·  ${(scale * 100).toInt()}%"
        val target = ((scale - 0.60f) * 100f).toInt().coerceIn(0, 100)
        if (scaleBar.progress != target) {
            syncingSeekBar = true
            scaleBar.progress = target
            syncingSeekBar = false
        }
    }

    private fun currentWidgetOptions(): Bundle? {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        return if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            runCatching { AppWidgetManager.getInstance(this).getAppWidgetOptions(id) }.getOrNull()
        } else null
    }

    private fun previewHeightDp(): Int {
        val options = currentWidgetOptions()
        val width = if (options != null) {
            options.getInt(
                AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 250)
            ).takeIf { it > 0 } ?: 250
        } else 250
        val height = if (options != null) {
            options.getInt(
                AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180)
            ).takeIf { it > 0 } ?: 180
        } else 180
        val screenWidthDp = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()
        val panelWidthDp = (screenWidthDp - 28).coerceAtMost(460)
        val previewWidthDp = (panelWidthDp - 32).coerceAtLeast(180)
        val ratio = width.toFloat() / height.coerceAtLeast(1)
        return (previewWidthDp / ratio).toInt().coerceIn(170, 300)
    }

    private fun sizeWindow() {
        val dm = resources.displayMetrics
        val width = (dm.widthPixels - dp(28)).coerceAtMost(dp(460))
        window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        window.attributes = window.attributes.apply { gravity = Gravity.CENTER }
    }

    private fun actionButton(
        label: String,
        topColor: Int,
        bottomColor: Int,
        fillAlpha: Int,
        rimStrength: Float,
        textSizeSp: Float,
        onClick: () -> Unit
    ): TextView {
        val drawable = LiquidSoftGlass.SoftGlassDrawable(
            topColor = topColor,
            bottomColor = bottomColor,
            cornerRadiusPx = dp(11).toFloat(),
            fillAlpha = fillAlpha,
            rimStrength = rimStrength,
            sheenStrength = 0.8f,
            strokeWidthPx = dpF(1.0f)
        )
        return TextView(this).apply {
            text = label
            textSize = textSizeSp
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            typeface = LiquidSoftGlass.sairaFont(this@CharacterEditorActivity, R.font.saira_bold)
            letterSpacing = if (label == "✕") 0f else 0.03f
            background = drawable
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            LiquidSoftGlass.attachLiquidTouch(this, drawable)
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun dpF(value: Float) = value * resources.displayMetrics.density
    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)

    override fun onDestroy() {
        super.onDestroy()
        source?.recycle()
        source = null
        background?.recycle()
        background = null
    }

    private class CharacterPreviewView(
        context: Context,
        private val character: Bitmap,
        private val backdrop: Bitmap?,
        placement: CharacterLayerComposer.Placement,
        private val accent: Int,
        private val compact: Boolean,
        private val onPlacementChanged: (CharacterLayerComposer.Placement) -> Unit
    ) : View(context) {
        private var current = placement
        private var dragging = false
        private var lastX = 0f
        private var lastY = 0f
        private var activePointerId = MotionEvent.INVALID_POINTER_ID
        private var snappedX = false
        private var snappedY = false

        private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val scrimPaint = Paint().apply { color = Color.argb(34, 0, 0, 0) }
        private val statsBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(74, 14, 20, 30) }
        private val statsBarRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpF(0.9f)
            color = Color.argb(72, 255, 255, 255)
        }
        private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpF(1.0f)
            color = Color.argb(145, 255, 255, 255)
        }
        private val activeEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpF(1.2f)
            color = Color.argb(165, Color.red(accent), Color.green(accent), Color.blue(accent))
        }
        private val frameRect = RectF()
        private val statsGuideRect = RectF()
        private val activeRect = RectF()

        private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val nextScale = (current.scale * detector.scaleFactor).coerceIn(0.60f, 1.60f)
                if (nextScale != current.scale) {
                    current = current.copy(scale = nextScale)
                    onPlacementChanged(current)
                    invalidate()
                }
                return true
            }
        })

        init {
            background = LiquidSoftGlass.SoftGlassDrawable(
                topColor = Color.rgb(20, 26, 36),
                bottomColor = Color.rgb(12, 16, 24),
                cornerRadiusPx = dpF(14f),
                fillAlpha = 236,
                rimStrength = 0.85f,
                sheenStrength = 0.35f,
                strokeWidthPx = dpF(1.0f)
            )
            clipToOutline = true
            isClickable = true
            contentDescription = "Khung căn chỉnh ảnh nhân vật"
        }

        fun setPlacement(value: CharacterLayerComposer.Placement) {
            current = value
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            frameRect.set(0f, 0f, w, h)
            backdrop?.let { drawCenterCrop(canvas, it, frameRect) }
            canvas.drawRect(frameRect, scrimPaint)

            CharacterLayerComposer.draw(canvas, character, w, h, compact, current)

            // Subtle safe-zone silhouette representing the bottom glass stats panel
            val padX = w * 0.033f
            val barH = h * (if (compact) 0.32f else 0.31f)
            val barBottom = h * 0.92f
            statsGuideRect.set(padX, barBottom - barH, w - padX, barBottom)
            val barRadius = dpF(if (compact) 9f else 11f)
            canvas.drawRoundRect(statsGuideRect, barRadius, barRadius, statsBarPaint)
            canvas.drawRoundRect(statsGuideRect, barRadius, barRadius, statsBarRimPaint)

            if (dragging) {
                if (snappedX) {
                    val guideX = w * 0.25f
                    canvas.drawLine(guideX, dpF(8f), guideX, h - dpF(8f), guidePaint)
                }
                if (snappedY) {
                    val guideY = h * 0.50f
                    canvas.drawLine(dpF(8f), guideY, w - dpF(8f), guideY, guidePaint)
                }
                activeRect.set(dpF(1f), dpF(1f), w - dpF(1f), h - dpF(1f))
                canvas.drawRoundRect(activeRect, dpF(13f), dpF(13f), activeEdgePaint)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            scaleDetector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activePointerId = event.getPointerId(0)
                    lastX = event.x
                    lastY = event.y
                    dragging = true
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!scaleDetector.isInProgress && dragging) {
                        val idx = event.findPointerIndex(activePointerId)
                        if (idx >= 0) {
                            val x = event.getX(idx)
                            val y = event.getY(idx)
                            val dx = (x - lastX) / width.coerceAtLeast(1)
                            val dy = (y - lastY) / height.coerceAtLeast(1)
                            lastX = x
                            lastY = y

                            var nextX = (current.offsetX + dx).coerceIn(-0.75f, 0.75f)
                            var nextY = (current.offsetY + dy).coerceIn(-0.75f, 0.75f)

                            val nearX = abs(nextX) < 0.022f
                            if (nearX) {
                                if (!snappedX) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                nextX = 0f
                            }
                            snappedX = nearX

                            val nearY = abs(nextY) < 0.022f
                            if (nearY) {
                                if (!snappedY) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                nextY = 0f
                            }
                            snappedY = nearY

                            current = current.copy(offsetX = nextX, offsetY = nextY)
                            onPlacementChanged(current)
                            invalidate()
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val pointerIdx = event.actionIndex
                    val pointerId = event.getPointerId(pointerIdx)
                    if (pointerId == activePointerId) {
                        val newIdx = if (pointerIdx == 0) 1 else 0
                        if (newIdx < event.pointerCount) {
                            activePointerId = event.getPointerId(newIdx)
                            lastX = event.getX(newIdx)
                            lastY = event.getY(newIdx)
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    snappedX = false
                    snappedY = false
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                    invalidate()
                    return true
                }
            }
            return true
        }

        private fun drawCenterCrop(canvas: Canvas, bitmap: Bitmap, destination: RectF) {
            val scale = maxOf(destination.width() / bitmap.width, destination.height() / bitmap.height)
            val drawWidth = bitmap.width * scale
            val drawHeight = bitmap.height * scale
            val left = destination.centerX() - drawWidth / 2f
            val top = destination.centerY() - drawHeight / 2f
            canvas.save()
            canvas.clipRect(destination)
            canvas.drawBitmap(bitmap, null, RectF(left, top, left + drawWidth, top + drawHeight), bitmapPaint)
            canvas.restore()
        }

        private fun dpF(value: Float) = value * resources.displayMetrics.density
    }
}
