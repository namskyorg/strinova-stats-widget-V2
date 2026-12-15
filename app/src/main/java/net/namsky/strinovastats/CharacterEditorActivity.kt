package net.namsky.strinovastats

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.app.WallpaperManager
import android.os.Build

/** Small adjustment surface; the home-screen RemoteViews itself cannot receive drag gestures. */
class CharacterEditorActivity : Activity() {
    private lateinit var preview: CharacterPreviewView
    private lateinit var scaleLabel: TextView
    private lateinit var scaleBar: SeekBar
    private var source: Bitmap? = null
    private var background: Bitmap? = null
    private var placement = CharacterLayerComposer.Placement()
    private var compactPreview = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.48f)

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
        val accent = wallpaperAccent()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(14))
            background = rounded(blend(accent, Color.rgb(9, 15, 27), 0.82f), Color.argb(92, 255, 255, 255), 18)
        }

        val heading = TextView(this).apply {
            text = "CĂN CHỈNH NHÂN VẬT"
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            letterSpacing = 0.025f
        }
        panel.addView(heading, matchWrap())
        panel.addView(TextView(this).apply {
            text = "Nhấn giữ nhân vật rồi kéo để đổi vị trí."
            textSize = 11f
            setTextColor(Color.rgb(190, 198, 210))
            setPadding(0, dp(4), 0, dp(11))
        }, matchWrap())

        preview = CharacterPreviewView(this, source!!, background, placement, accent, compactPreview) { changed ->
            placement = changed
        }
        panel.addView(preview, LinearLayout.LayoutParams(-1, previewHeightDp()))

        scaleLabel = TextView(this).apply {
            text = "KÍCH THƯỚC  ·  ${(placement.scale * 100).toInt()}%"
            textSize = 10f
            setTextColor(Color.rgb(218, 222, 231))
            letterSpacing = 0.06f
            setPadding(0, dp(13), 0, dp(1))
        }
        panel.addView(scaleLabel, matchWrap())
        scaleBar = SeekBar(this).apply {
            max = 100
            progress = ((placement.scale - 0.60f) * 100f).toInt().coerceIn(0, 100)
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.argb(70, 255, 255, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    placement = placement.copy(scale = 0.60f + progress / 100f)
                    scaleLabel.text = "KÍCH THƯỚC  ·  ${(placement.scale * 100).toInt()}%"
                    preview.setPlacement(placement)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        panel.addView(scaleBar, LinearLayout.LayoutParams(-1, dp(38)))

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(0, dp(7), 0, 0)
        }
        val cancel = actionButton("✕", Color.rgb(60, 68, 81), Color.WHITE).apply {
            contentDescription = "Hủy chỉnh sửa"
            setOnClickListener { finish() }
        }
        val save = actionButton("XÁC NHẬN", accent, Color.WHITE).apply {
            contentDescription = "Lưu vị trí nhân vật"
            setOnClickListener {
                CharacterLayerComposer.save(this@CharacterEditorActivity, placement)
                StatsWidgetProvider.clearCharacterCache()
                StatsWidgetProvider.refreshWidgets(this@CharacterEditorActivity, "CACHE")
                Toast.makeText(this@CharacterEditorActivity, "Đã lưu vị trí nhân vật.", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
        buttons.addView(cancel, LinearLayout.LayoutParams(dp(48), dp(42)).apply { marginEnd = dp(8) })
        buttons.addView(save, LinearLayout.LayoutParams(dp(116), dp(42)))
        panel.addView(buttons, matchWrap())
        setContentView(panel)
    }

    private fun currentWidgetOptions(): android.os.Bundle? {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        return if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            runCatching { AppWidgetManager.getInstance(this).getAppWidgetOptions(id) }.getOrNull()
        } else null
    }

    private fun previewHeightDp(): Int {
        val options = currentWidgetOptions()
        val width = if (options != null) {
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 250)).takeIf { it > 0 } ?: 250
        } else 250
        val height = if (options != null) {
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 180)).takeIf { it > 0 } ?: 180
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

    private fun actionButton(label: String, fill: Int, foreground: Int): TextView = TextView(this).apply {
        text = label
        textSize = if (label == "✕") 19f else 11.5f
        setTextColor(foreground)
        gravity = Gravity.CENTER
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
        letterSpacing = if (label == "✕") 0f else 0.035f
        background = rounded(fill, Color.argb(88, 255, 255, 255), 11)
        isClickable = true
        isFocusable = true
    }

    private fun rounded(fill: Int, stroke: Int, radius: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
    }

    private fun wallpaperAccent(): Int {
        val color = if (Build.VERSION.SDK_INT >= 27) runCatching {
            WallpaperManager.getInstance(this).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb()
        }.getOrNull() else null
        return color ?: Color.rgb(206, 11, 41)
    }

    private fun blend(a: Int, b: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) * (1 - t) + Color.red(b) * t).toInt(),
            (Color.green(a) * (1 - t) + Color.green(b) * t).toInt(),
            (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt()
        )
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)

    override fun onDestroy() {
        super.onDestroy()
        // These bitmaps are shared with this activity only; the widget keeps its own decoded/cached copy.
        source?.recycle()
        source = null
        background?.recycle()
        background = null
    }

    private class CharacterPreviewView(
        context: android.content.Context,
        private val character: Bitmap,
        private val backdrop: Bitmap?,
        placement: CharacterLayerComposer.Placement,
        private val accent: Int,
        private val compact: Boolean,
        private val onPlacementChanged: (CharacterLayerComposer.Placement) -> Unit
    ) : View(context) {
        private val handler = Handler(Looper.getMainLooper())
        private var current = placement
        private var fingerDown = false
        private var dragEnabled = false
        private var startX = 0f
        private var startY = 0f
        private var startOffsetX = placement.offsetX
        private var startOffsetY = placement.offsetY
        private var downTime = 0L
        private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val longPressTask = Runnable {
            if (fingerDown) {
                dragEnabled = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                invalidate()
            }
        }

        init {
            background = GradientDrawable().apply {
                setColor(Color.rgb(20, 25, 34))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.argb(100, 255, 255, 255))
            }
            clipToOutline = true
            isClickable = true
            contentDescription = "Khung căn chỉnh ảnh nhân vật"
        }

        fun setPlacement(value: CharacterLayerComposer.Placement) {
            current = value
            onPlacementChanged(value)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val frame = RectF(0f, 0f, width.toFloat(), height.toFloat())
            backdrop?.let { drawCenterCrop(canvas, it, frame) }
            canvas.drawRect(frame, Paint().apply { color = Color.argb(38, 0, 0, 0) })
            CharacterLayerComposer.draw(canvas, character, width.toFloat(), height.toFloat(), compact, current)
            if (dragEnabled) {
                val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = dp(1).toFloat()
                    color = Color.argb(175, Color.red(accent), Color.green(accent), Color.blue(accent))
                }
                canvas.drawRoundRect(RectF(dp(1).toFloat(), dp(1).toFloat(), width - dp(1).toFloat(), height - dp(1).toFloat()), dp(11).toFloat(), dp(11).toFloat(), edge)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val artworkBounds = CharacterLayerComposer.bounds(
                        character, width.toFloat(), height.toFloat(), compact, current
                    )
                    if (!artworkBounds.contains(event.x, event.y)) return false
                    fingerDown = true
                    dragEnabled = false
                    startX = event.x
                    startY = event.y
                    startOffsetX = current.offsetX
                    startOffsetY = current.offsetY
                    downTime = System.currentTimeMillis()
                    handler.removeCallbacks(longPressTask)
                    handler.postDelayed(longPressTask, longPressTimeout)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (fingerDown && !dragEnabled) {
                        val moved = kotlin.math.hypot(event.x - startX, event.y - startY) > ViewConfiguration.get(context).scaledTouchSlop
                        if (moved && System.currentTimeMillis() - downTime < longPressTimeout) {
                            handler.removeCallbacks(longPressTask)
                            fingerDown = false
                            return true
                        }
                        if (System.currentTimeMillis() - downTime >= longPressTimeout) dragEnabled = true
                    }
                    if (fingerDown && dragEnabled) {
                        current = current.copy(
                            offsetX = (startOffsetX + (event.x - startX) / width.coerceAtLeast(1)).coerceIn(-0.75f, 0.75f),
                            offsetY = (startOffsetY + (event.y - startY) / height.coerceAtLeast(1)).coerceIn(-0.75f, 0.75f)
                        )
                        onPlacementChanged(current)
                        invalidate()
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    fingerDown = false
                    handler.removeCallbacks(longPressTask)
                    dragEnabled = false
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
            canvas.drawBitmap(bitmap, null, RectF(left, top, left + drawWidth, top + drawHeight), paint)
            canvas.restore()
        }

        private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    }
}
