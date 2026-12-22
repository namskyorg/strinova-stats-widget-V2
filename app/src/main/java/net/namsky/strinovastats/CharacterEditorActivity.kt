package net.namsky.strinovastats

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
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
import java.io.File
import kotlin.math.abs

/**
 * Floating Liquid Soft Glass character editor with:
 * - True 1:1 live widget preview (background + character + nickname/rank + real glass stats bar)
 * - Direct 1-finger drag, 2-finger pinch-to-zoom, and center snap guides
 * - Built-in custom character image upload & revert to Statnova default
 */
class CharacterEditorActivity : Activity() {
    private lateinit var preview: CharacterPreviewView
    private lateinit var scaleLabel: TextView
    private lateinit var scaleBar: SeekBar
    private lateinit var revertArtButton: TextView
    private lateinit var palette: LiquidSoftGlass.Palette

    private var source: Bitmap? = null
    private var background: Bitmap? = null
    private var snapshot: StatsWidgetProvider.PreviewSnapshot? = null
    private var glassPanelPreview: Bitmap? = null
    private var placement = CharacterLayerComposer.Placement()
    private var compactPreview = false
    private var syncingSeekBar = false
    private var openingPicker = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = LiquidSoftGlass.applyWindowGlass(this, cornerRadiusDp = 24f, blurRadiusDp = 46)

        source = StatsWidgetProvider.loadCharacterForEditor(this)
        background = StatsWidgetProvider.loadBackgroundForEditor(this)
        snapshot = StatsWidgetProvider.loadPreviewSnapshot(this)
        placement = CharacterLayerComposer.read(this)

        val (widgetW, widgetH) = resolveWidgetDimensionsDp()
        compactPreview = widgetH < 185

        val customBgFile = File(filesDir, MainActivity.CUSTOM_BACKGROUND_FILE)
        val bgSig = if (customBgFile.isFile) customBgFile.lastModified() else 0L
        glassPanelPreview = LiquidSoftGlass.renderWidgetGlassPanel(
            context = this,
            width = if (compactPreview) 640 else 760,
            height = if (compactPreview) 112 else 132,
            radiusDp = if (compactPreview) 11f else 13f,
            mode = WidgetVisualConfig.glassMode(this),
            backdrop = background,
            characterLayer = null,
            widgetWidthDp = widgetW,
            widgetHeightDp = widgetH,
            compact = compactPreview,
            contentSignature = "editor|$bgSig"
        )

        buildEditor()
        sizeWindow()
    }

    private fun buildEditor() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(15))
        }

        // Header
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
            setTextColor(Color.argb(214, 224, 232, 244))
            typeface = LiquidSoftGlass.sairaFont(this@CharacterEditorActivity, R.font.saira_regular)
            setPadding(0, dp(2), 0, dp(10))
        }, matchWrap())

        // True 1:1 aspect-ratio live widget preview (FIXED: height in pixels!)
        preview = CharacterPreviewView(
            context = this,
            character = source,
            backdrop = background,
            glassBar = glassPanelPreview,
            snapshot = snapshot,
            placement = placement,
            accent = palette.accent,
            compact = compactPreview
        ) { changed ->
            placement = changed
            syncScaleControls(changed.scale)
        }
        panel.addView(preview, LinearLayout.LayoutParams(-1, previewHeightPx()))

        // Custom character image controls right inside the character editor
        val artRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        val changeArtBtn = actionButton(
            label = "ĐỔI ẢNH NHÂN VẬT",
            topColor = palette.subtleFill,
            bottomColor = palette.fieldFill,
            fillAlpha = if (palette.blurActive) 132 else 196,
            rimStrength = 0.85f,
            textSizeSp = 10.5f
        ) { launchCharacterImagePicker() }

        revertArtButton = actionButton(
            label = "ẢNH GỐC",
            topColor = palette.fieldFill,
            bottomColor = palette.surfaceBottom,
            fillAlpha = if (palette.blurActive) 118 else 182,
            rimStrength = 0.70f,
            textSizeSp = 10.5f
        ) { revertToStatnovaCharacter() }.apply {
            visibility = if (StatsWidgetProvider.hasCustomCharacter(this@CharacterEditorActivity)) View.VISIBLE else View.GONE
        }

        artRow.addView(changeArtBtn, LinearLayout.LayoutParams(0, dp(38), 1f))
        artRow.addView(revertArtButton, LinearLayout.LayoutParams(dp(92), dp(38)).apply { marginStart = dp(8) })
        panel.addView(artRow, matchWrap())

        // Scale label + slider
        scaleLabel = TextView(this).apply {
            text = "KÍCH THƯỚC  ·  ${(placement.scale * 100).toInt()}%"
            textSize = 10f
            setTextColor(palette.accentText)
            typeface = LiquidSoftGlass.sairaFont(this@CharacterEditorActivity, R.font.saira_bold)
            letterSpacing = 0.06f
            setPadding(0, dp(11), 0, dp(1))
        }
        panel.addView(scaleLabel, matchWrap())

        val scaleRangeSteps = ((CharacterLayerComposer.MAX_SCALE - CharacterLayerComposer.MIN_SCALE) * 100f).toInt()
        scaleBar = SeekBar(this).apply {
            max = scaleRangeSteps
            progress = ((placement.scale - CharacterLayerComposer.MIN_SCALE) * 100f).toInt().coerceIn(0, scaleRangeSteps)
            progressTintList = ColorStateList.valueOf(palette.accent)
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = ColorStateList.valueOf(Color.argb(72, 255, 255, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser || syncingSeekBar) return
                    placement = placement.copy(scale = CharacterLayerComposer.MIN_SCALE + progress / 100f)
                    scaleLabel.text = "KÍCH THƯỚC  ·  ${(placement.scale * 100).toInt()}%"
                    preview.setPlacement(placement)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        panel.addView(scaleBar, LinearLayout.LayoutParams(-1, dp(34)))

        // Bottom actions: Reset placement | Cancel | Confirm
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        val resetBtn = actionButton(
            label = "MẶC ĐỊNH",
            topColor = palette.fieldFill,
            bottomColor = palette.surfaceBottom,
            fillAlpha = if (palette.blurActive) 118 else 184,
            rimStrength = 0.72f,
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
            fillAlpha = if (palette.blurActive) 130 else 196,
            rimStrength = 0.80f,
            textSizeSp = 17f
        ) { finish() }.apply {
            contentDescription = "Hủy chỉnh sửa"
        }
        val saveBtn = actionButton(
            label = "XÁC NHẬN",
            topColor = LiquidSoftGlass.blend(palette.accent, Color.WHITE, 0.10f),
            bottomColor = LiquidSoftGlass.blend(palette.accent, Color.BLACK, 0.18f),
            fillAlpha = 224,
            rimStrength = 1.15f,
            textSizeSp = 11.5f
        ) {
            CharacterLayerComposer.save(this@CharacterEditorActivity, placement)
            StatsWidgetProvider.clearCharacterCache()
            StatsWidgetProvider.clearVisualCaches()
            StatsWidgetProvider.refreshWidgets(this@CharacterEditorActivity, "CACHE")
            Toast.makeText(this@CharacterEditorActivity, "Đã lưu bố cục nhân vật.", Toast.LENGTH_SHORT).show()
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

    private fun launchCharacterImagePicker() {
        if (openingPicker) return
        openingPicker = true
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try {
            startActivityForResult(picker, REQUEST_PICK_CHARACTER)
        } catch (_: Exception) {
            openingPicker = false
            Toast.makeText(this, "Thiết bị không mở được trình chọn ảnh.", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Uses system document picker for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PICK_CHARACTER) return
        openingPicker = false
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        runCatching {
            val flags = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (flags != 0) contentResolver.takePersistableUriPermission(uri, flags)
        }
        if (StatsWidgetProvider.saveCustomCharacter(this, uri)) {
            val updated = StatsWidgetProvider.loadCharacterForEditor(this)
            if (updated != null) {
                source?.recycle()
                source = updated
                placement = CharacterLayerComposer.Placement()
                preview.setCharacterBitmap(updated, placement)
                syncScaleControls(placement.scale)
                revertArtButton.visibility = View.VISIBLE
                StatsWidgetProvider.refreshWidgets(this, "CACHE")
                Toast.makeText(this, "Đã đổi ảnh nhân vật. Kéo để căn chỉnh rồi nhấn Xác nhận.", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Không thể đọc ảnh nhân vật đã chọn.", Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(this, "Ảnh không hợp lệ hoặc vượt quá 12 MB.", Toast.LENGTH_LONG).show()
        }
    }

    private fun revertToStatnovaCharacter() {
        StatsWidgetProvider.clearCustomCharacter(this)
        val restored = StatsWidgetProvider.loadCharacterForEditor(this)
        source?.recycle()
        source = restored
        placement = CharacterLayerComposer.Placement()
        preview.setCharacterBitmap(restored, placement)
        syncScaleControls(placement.scale)
        revertArtButton.visibility = View.GONE
        StatsWidgetProvider.refreshWidgets(this, "CACHE")
        Toast.makeText(this, "Đã khôi phục ảnh nhân vật mặc định từ Statnova.", Toast.LENGTH_SHORT).show()
    }

    private fun syncScaleControls(scale: Float) {
        scaleLabel.text = "KÍCH THƯỚC  ·  ${(scale * 100).toInt()}%"
        val maxSteps = ((CharacterLayerComposer.MAX_SCALE - CharacterLayerComposer.MIN_SCALE) * 100f).toInt()
        val target = ((scale - CharacterLayerComposer.MIN_SCALE) * 100f).toInt().coerceIn(0, maxSteps)
        if (scaleBar.progress != target) {
            syncingSeekBar = true
            scaleBar.progress = target
            syncingSeekBar = false
        }
    }

    private fun resolveWidgetDimensionsDp(): Pair<Int, Int> {
        val extraW = intent.getIntExtra(EXTRA_WIDGET_WIDTH_DP, 0)
        val extraH = intent.getIntExtra(EXTRA_WIDGET_HEIGHT_DP, 0)
        if (extraW >= 160 && extraH >= 100) return extraW to extraH

        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val options = if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            runCatching { AppWidgetManager.getInstance(this).getAppWidgetOptions(id) }.getOrNull()
        } else null
        if (options != null) {
            val w = options.getInt(
                AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 340)
            ).takeIf { it > 0 } ?: 340
            // On portrait home screens, MAX_HEIGHT reflects the real vertical span more faithfully than MIN_HEIGHT
            val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
            val h = when {
                minH >= 140 -> minH
                maxH >= 140 -> maxH
                else -> 205
            }
            return w to h
        }
        return 340 to 205
    }

    private fun previewHeightPx(): Int {
        val (widgetW, widgetH) = resolveWidgetDimensionsDp()
        val dm = resources.displayMetrics
        val panelWidthPx = (dm.widthPixels - dp(24)).coerceAtMost(dp(460))
        val previewWidthPx = (panelWidthPx - dp(32)).coerceAtLeast(dp(220))
        val ratio = (widgetW.toFloat() / widgetH.coerceAtLeast(1).toFloat()).coerceIn(1.25f, 2.15f)
        return (previewWidthPx / ratio).toInt().coerceIn(dp(185), dp(265))
    }

    private fun sizeWindow() {
        val dm = resources.displayMetrics
        val width = (dm.widthPixels - dp(24)).coerceAtMost(dp(460))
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
            cornerRadiusPx = dpF(13f),
            fillAlpha = fillAlpha,
            rimAlpha = (rimStrength * 58f).toInt().coerceIn(28, 76),
            sheenAlpha = 18,
            strokeWidthPx = (0.52f * resources.displayMetrics.density).coerceAtLeast(1.0f)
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
        snapshot?.rankBadge?.recycle()
        snapshot = null
        // glassPanelPreview may be cached in LiquidSoftGlass; do not recycle it directly
        glassPanelPreview = null
    }

    private class CharacterPreviewView(
        context: Context,
        private var character: Bitmap?,
        private val backdrop: Bitmap?,
        private val glassBar: Bitmap?,
        private val snapshot: StatsWidgetProvider.PreviewSnapshot?,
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
        private val tintPaint = Paint().apply { color = Color.argb(26, 5, 8, 13) }
        private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        private val nickPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.argb(232, 255, 255, 255)
            typeface = LiquidSoftGlass.sairaFont(context, R.font.saira_extrabold)
        }
        private val rankHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.argb(225, 232, 199, 138)
            typeface = LiquidSoftGlass.sairaFont(context, R.font.saira_semibold)
        }
        private val rankNamePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.argb(235, 255, 255, 255)
            typeface = LiquidSoftGlass.sairaFont(context, R.font.saira_bold)
        }
        private val rankMetaPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.argb(215, 227, 230, 233)
            typeface = LiquidSoftGlass.sairaFont(context, R.font.saira_medium)
        }
        private val statValuePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.argb(242, 255, 255, 255)
            typeface = LiquidSoftGlass.sairaFont(context, R.font.saira_extrabold)
        }
        private val statLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.argb(208, 227, 224, 216)
            typeface = LiquidSoftGlass.sairaFont(context, R.font.saira_semibold)
        }
        private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(56, 255, 255, 255)
            strokeWidth = dpF(0.8f)
        }
        private val emptyHintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 230, 236, 245)
            textAlign = Paint.Align.CENTER
            typeface = LiquidSoftGlass.sairaFont(context, R.font.saira_medium)
            textSize = dpF(11.5f)
        }
        private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpF(1.0f)
            color = Color.argb(165, 255, 255, 255)
        }
        private val activeEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpF(1.3f)
            color = Color.argb(185, Color.red(accent), Color.green(accent), Color.blue(accent))
        }

        private val frameRect = RectF()
        private val statsBarRect = RectF()
        private val badgeRect = RectF()
        private val activeRect = RectF()

        private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (character == null) return false
                val nextScale = (current.scale * detector.scaleFactor).coerceIn(CharacterLayerComposer.MIN_SCALE, CharacterLayerComposer.MAX_SCALE)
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
                topColor = Color.rgb(18, 24, 34),
                bottomColor = Color.rgb(10, 14, 22),
                cornerRadiusPx = dpF(17f),
                fillAlpha = 232,
                rimAlpha = 52,
                sheenAlpha = 10,
                strokeWidthPx = (0.55f * resources.displayMetrics.density).coerceAtLeast(1.0f),
                useAgsl = false
            )
            clipToOutline = true
            isClickable = true
            contentDescription = "Khung căn chỉnh ảnh nhân vật 1:1"
        }

        fun setPlacement(value: CharacterLayerComposer.Placement) {
            current = value
            invalidate()
        }

        fun setCharacterBitmap(next: Bitmap?, newPlacement: CharacterLayerComposer.Placement) {
            character = next
            current = newPlacement
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            scrimPaint.shader = LinearGradient(
                0f, 0f, w.toFloat(), 0f,
                intArrayOf(Color.TRANSPARENT, Color.argb(18, 7, 11, 17), Color.argb(66, 7, 11, 17)),
                floatArrayOf(0f, 0.50f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            frameRect.set(0f, 0f, w, h)

            // 1. Real widget background + scrim
            backdrop?.let { drawCenterCrop(canvas, it, frameRect) }
            canvas.drawRect(frameRect, tintPaint)
            canvas.drawRect(frameRect, scrimPaint)

            // 2. Draggable & zoomable character layer (identical coordinates to real widget!)
            val art = character
            if (art != null && !art.isRecycled) {
                CharacterLayerComposer.draw(canvas, art, w, h, compact, current)
            } else {
                canvas.drawText("Chưa có ảnh nhân vật · Nhấn Đổi ảnh nhân vật", w * 0.5f, h * 0.44f, emptyHintPaint)
            }

            // 3. Real 1:1 Widget HUD overlay (Right profile band + Bottom Liquid Glass stats bar)
            drawWidgetHudOverlay(canvas, w, h)

            // 4. Center snap guides while dragging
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
                canvas.drawRoundRect(activeRect, dpF(16f), dpF(16f), activeEdgePaint)
            }
        }

        private fun drawWidgetHudOverlay(canvas: Canvas, w: Float, h: Float) {
            val snap = snapshot ?: return
            val padX = w * 0.034f
            val bottomPad = h * 0.068f
            val barHeight = h * (if (compact) 0.30f else 0.31f)
            statsBarRect.set(padX, h - bottomPad - barHeight, w - padX, h - bottomPad)

            // Draw real rendered Liquid Soft Glass bar
            glassBar?.takeIf { !it.isRecycled }?.let {
                canvas.drawBitmap(it, null, statsBarRect, bitmapPaint)
            }

            // Draw 4 stat values & labels inside the bar
            val metrics = snap.metrics
            if (metrics.isNotEmpty()) {
                val innerPadX = statsBarRect.width() * 0.024f
                val cellWidth = (statsBarRect.width() - innerPadX * 2f) / metrics.size
                statValuePaint.textSize = (barHeight * 0.34f).coerceIn(dpF(11f), dpF(18f))
                statLabelPaint.textSize = (barHeight * 0.145f).coerceIn(dpF(6.5f), dpF(8.5f))

                metrics.forEachIndexed { idx, (value, label) ->
                    val cellLeft = statsBarRect.left + innerPadX + idx * cellWidth
                    if (idx > 0) {
                        val divX = cellLeft - dpF(2f)
                        canvas.drawLine(
                            divX,
                            statsBarRect.top + barHeight * 0.22f,
                            divX,
                            statsBarRect.bottom - barHeight * 0.22f,
                            dividerPaint
                        )
                    }
                    val textX = cellLeft + dpF(5f)
                    val valueY = statsBarRect.top + barHeight * 0.54f
                    val labelY = statsBarRect.top + barHeight * 0.80f
                    canvas.drawText(value.take(8), textX, valueY, statValuePaint)
                    canvas.drawText(label.take(12), textX, labelY, statLabelPaint)
                }
            }

            // Draw right-side Nickname + Rank badge + Rank name + Meta
            val rightStartX = w * (if (compact) 0.50f else 0.52f)
            val profileCenterY = (h - bottomPad - barHeight) * 0.54f
            nickPaint.textSize = (h * (if (compact) 0.115f else 0.125f)).coerceIn(dpF(14f), dpF(24f))
            rankHeaderPaint.textSize = (h * 0.036f).coerceIn(dpF(6f), dpF(8f))
            rankNamePaint.textSize = (h * 0.072f).coerceIn(dpF(10f), dpF(15f))
            rankMetaPaint.textSize = (h * 0.046f).coerceIn(dpF(7.5f), dpF(10f))

            val nickY = profileCenterY - h * 0.055f
            canvas.drawText(snap.nick.take(14), rightStartX, nickY, nickPaint)

            val badgeSize = (h * 0.155f).coerceIn(dpF(20f), dpF(32f))
            val badgeTop = nickY + h * 0.025f
            var rankTextX = rightStartX
            snap.rankBadge?.takeIf { !it.isRecycled }?.let { badge ->
                badgeRect.set(rightStartX, badgeTop, rightStartX + badgeSize, badgeTop + badgeSize)
                canvas.drawBitmap(badge, null, badgeRect, bitmapPaint)
                rankTextX += badgeSize + dpF(5f)
            }
            canvas.drawText("BẬC XẾP HẠNG", rankTextX, badgeTop + badgeSize * 0.34f, rankHeaderPaint)
            canvas.drawText(snap.rankName.take(15), rankTextX, badgeTop + badgeSize * 0.86f, rankNamePaint)
            canvas.drawText(snap.rankMeta.take(22), rightStartX, badgeTop + badgeSize + h * 0.062f, rankMetaPaint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (character == null) return false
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

                            var nextX = (current.offsetX + dx).coerceIn(CharacterLayerComposer.MIN_OFFSET, CharacterLayerComposer.MAX_OFFSET)
                            var nextY = (current.offsetY + dy).coerceIn(CharacterLayerComposer.MIN_OFFSET, CharacterLayerComposer.MAX_OFFSET)

                            val nearX = abs(nextX) < 0.020f
                            if (nearX) {
                                if (!snappedX) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                nextX = 0f
                            }
                            snappedX = nearX

                            val nearY = abs(nextY) < 0.020f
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

    companion object {
        const val EXTRA_WIDGET_WIDTH_DP = "widget_width_dp"
        const val EXTRA_WIDGET_HEIGHT_DP = "widget_height_dp"
        private const val REQUEST_PICK_CHARACTER = 7219
    }
}
