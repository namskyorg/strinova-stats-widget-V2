package net.namsky.strinovastats

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** Floating Super Liquid Soft Glass menu opened directly from the widget. */
class MainActivity : Activity() {
    private lateinit var uidInput: EditText
    private lateinit var palette: LiquidSoftGlass.Palette
    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var openingPicker = false

    private val glassButtons = mutableMapOf<WidgetVisualConfig.GlassMode, Pair<TextView, LiquidSoftGlass.SoftGlassDrawable>>()
    private val syncButtons = mutableMapOf<Int, Pair<TextView, LiquidSoftGlass.SoftGlassDrawable>>()
    private var resetBgButton: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val blurActive = LiquidSoftGlass.applyWindowGlass(
            this,
            cornerRadiusDp = 24f,
            blurRadiusDp = 34,
            dimWithBlur = 0.16f,
            dimFallback = 0.44f
        )
        palette = LiquidSoftGlass.palette(this, blurActive)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        }
        if (intent.action == ACTION_PICK_METRIC) buildMetricPicker() else buildMenu()
        sizeWindow()
        if (intent.action == ACTION_PICK_BACKGROUND) window.decorView.post { launchImagePicker() }
    }

    private fun buildMenu() {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            isVerticalScrollBarEnabled = false
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = LiquidSoftGlass.SoftGlassDrawable(
                topColor = palette.surfaceTop,
                bottomColor = palette.surfaceBottom,
                cornerRadiusPx = dp(24).toFloat(),
                fillAlpha = if (palette.blurActive) 114 else 210,
                rimStrength = 1.05f,
                sheenStrength = 1.0f,
                strokeWidthPx = dpF(1.1f)
            )
        }

        // Top header row: concise title + live status pill
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        header.addView(TextView(this).apply {
            text = "STRINOVA WIDGET"
            textSize = 14f
            setTextColor(Color.WHITE)
            typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_bold)
            letterSpacing = 0.04f
        }, LinearLayout.LayoutParams(0, -2, 1f))

        val statusLabel = currentStatusSummary()
        header.addView(TextView(this).apply {
            text = statusLabel
            textSize = 9.5f
            setTextColor(palette.accentText)
            typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_semibold)
            letterSpacing = 0.03f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = LiquidSoftGlass.SoftGlassDrawable(
                topColor = palette.subtleFill,
                bottomColor = palette.fieldFill,
                cornerRadiusPx = dp(10).toFloat(),
                fillAlpha = 186,
                rimStrength = 0.65f,
                sheenStrength = 0.5f,
                strokeWidthPx = dpF(0.9f)
            )
        }, LinearLayout.LayoutParams(-2, -2))
        panel.addView(header, matchWrap())

        // UID input
        panel.addView(sectionLabel("UID NGƯỜI CHƠI"), matchWrap())

        uidInput = EditText(this).apply {
            hint = "Nhập UID Strinova (4–15 số)"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_NUMBER
            textSize = 15.5f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.argb(145, 200, 210, 224))
            typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_medium)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = LiquidSoftGlass.SoftGlassDrawable(
                topColor = palette.fieldFill,
                bottomColor = LiquidSoftGlass.blend(palette.fieldFill, Color.BLACK, 0.16f),
                cornerRadiusPx = dp(12).toFloat(),
                fillAlpha = 216,
                rimStrength = 0.72f,
                sheenStrength = 0.45f,
                strokeWidthPx = dpF(1.0f)
            )
            StatnovaRepository.currentUid(this@MainActivity)?.let { setText(it) }
        }
        panel.addView(uidInput, LinearLayout.LayoutParams(-1, dp(48)))

        val saveBtn = glassButton(
            label = "LƯU UID & KẾT NỐI",
            topColor = LiquidSoftGlass.blend(palette.accent, Color.WHITE, 0.08f),
            bottomColor = LiquidSoftGlass.blend(palette.accent, Color.BLACK, 0.22f),
            fillAlpha = 228,
            rimStrength = 1.15f
        ) { saveUidAndConnect() }
        panel.addView(saveBtn, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(9) })

        // Quick actions: Background & Character placement
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        val bgBtn = glassButton(
            label = "ẢNH NỀN",
            topColor = palette.subtleFill,
            bottomColor = palette.fieldFill,
            fillAlpha = if (palette.blurActive) 128 else 192,
            rimStrength = 0.85f
        ) { launchImagePicker() }
        val charBtn = glassButton(
            label = "CĂN NHÂN VẬT",
            topColor = palette.subtleFill,
            bottomColor = palette.fieldFill,
            fillAlpha = if (palette.blurActive) 128 else 192,
            rimStrength = 0.85f
        ) { openCharacterEditor() }
        actionsRow.addView(bgBtn, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(4) })
        actionsRow.addView(charBtn, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(4) })
        panel.addView(actionsRow, matchWrap())

        val hasCustomBg = File(filesDir, CUSTOM_BACKGROUND_FILE).isFile
        val clearBg = glassButton(
            label = "DÙNG LẠI ẢNH NỀN MẶC ĐỊNH",
            topColor = palette.fieldFill,
            bottomColor = palette.surfaceBottom,
            fillAlpha = 164,
            rimStrength = 0.55f,
            textSizeSp = 10f,
            textColor = Color.rgb(206, 214, 226)
        ) { clearCustomBackground() }.apply {
            visibility = if (hasCustomBg) View.VISIBLE else View.GONE
        }
        resetBgButton = clearBg
        panel.addView(clearBg, LinearLayout.LayoutParams(-1, dp(34)).apply { topMargin = dp(7) })

        // Super Liquid Soft Glass mode selector
        panel.addView(sectionLabel("CHẾ ĐỘ KÍNH", topPadDp = 14), matchWrap())
        val currentMode = WidgetVisualConfig.glassMode(this)
        val glassRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        glassButtons.clear()
        WidgetVisualConfig.GlassMode.entries.forEachIndexed { idx, mode ->
            val selected = mode == currentMode
            val (btn, drawable) = segmentChip(mode.label, selected) {
                WidgetVisualConfig.setGlassMode(this@MainActivity, mode)
                updateGlassSelection(mode)
                StatsWidgetProvider.clearVisualCaches()
                StatsWidgetProvider.refreshWidgets(this@MainActivity, "CACHE")
            }
            glassButtons[mode] = btn to drawable
            glassRow.addView(btn, LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                if (idx > 0) marginStart = dp(6)
            })
        }
        panel.addView(glassRow, matchWrap())

        // Auto-sync interval selector (battery control)
        panel.addView(sectionLabel("ĐỒNG BỘ TỰ ĐỘNG", topPadDp = 12), matchWrap())
        val currentInterval = WidgetVisualConfig.refreshIntervalMinutes(this)
        val syncRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        syncButtons.clear()
        WidgetVisualConfig.refreshOptions.forEachIndexed { idx, (minutes, label) ->
            val selected = minutes == currentInterval
            val (btn, drawable) = segmentChip(label, selected) {
                WidgetVisualConfig.setRefreshIntervalMinutes(this@MainActivity, minutes)
                updateSyncSelection(minutes)
                StatsWidgetProvider.reschedulePeriodicRefresh(this@MainActivity, forceUpdate = true)
            }
            syncButtons[minutes] = btn to drawable
            syncRow.addView(btn, LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                if (idx > 0) marginStart = dp(6)
            })
        }
        panel.addView(syncRow, matchWrap())

        // Reset defaults
        val reset = glassButton(
            label = "ĐẶT LẠI MẶC ĐỊNH",
            topColor = palette.fieldFill,
            bottomColor = palette.surfaceBottom,
            fillAlpha = 180,
            rimStrength = 0.65f,
            textSizeSp = 10.5f,
            textColor = Color.rgb(218, 224, 234)
        ) {
            CharacterLayerComposer.reset(this@MainActivity)
            WidgetVisualConfig.reset(this@MainActivity)
            updateGlassSelection(WidgetVisualConfig.GlassMode.SOFT)
            updateSyncSelection(60)
            StatsWidgetProvider.clearVisualCaches()
            StatsWidgetProvider.clearCharacterCache()
            StatsWidgetProvider.reschedulePeriodicRefresh(this@MainActivity, forceUpdate = true)
            StatsWidgetProvider.refreshWidgets(this@MainActivity, "CACHE")
            Toast.makeText(this@MainActivity, "Đã đặt lại vị trí nhân vật, kính và đồng bộ.", Toast.LENGTH_SHORT).show()
        }
        panel.addView(reset, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(14) })

        scroll.addView(panel)
        setContentView(scroll)
        LiquidSoftGlass.animateEnter(panel)
    }

    /** Floating metric picker with category filter chips for the 46 Statnova metrics. */
    private fun buildMetricPicker() {
        val slot = intent.getIntExtra(EXTRA_METRIC_SLOT, -1)
        if (slot !in 0 until WidgetMetricCatalog.MAX_SELECTED) {
            finish()
            return
        }
        val selected = WidgetMetricCatalog.selected(this)
        val current = selected.getOrNull(slot)
        val selectedIds = selected.map { it.id }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(12))
            background = LiquidSoftGlass.SoftGlassDrawable(
                topColor = palette.surfaceTop,
                bottomColor = palette.surfaceBottom,
                cornerRadiusPx = dp(24).toFloat(),
                fillAlpha = if (palette.blurActive) 118 else 214,
                rimStrength = 1.05f,
                sheenStrength = 0.95f,
                strokeWidthPx = dpF(1.1f)
            )
        }
        panel.addView(TextView(this).apply {
            text = "CHỌN CHỈ SỐ"
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_bold)
            letterSpacing = 0.03f
        }, matchWrap())
        panel.addView(TextView(this).apply {
            text = "Ô ${slot + 1}/4  ·  ${current?.label ?: "CHƯA CHỌN"}"
            textSize = 10.5f
            setTextColor(palette.accentText)
            typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_semibold)
            setPadding(0, dp(2), 0, dp(8))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, matchWrap())

        val filterGroups = listOf(
            null to "Tất cả",
            "SEASON · RANKED" to "Ranked",
            "FIGHTS" to "Fights",
            "SKILLS & OBJECTIVE" to "Skills",
            "BEST GAME RECORDS" to "Best",
            "STORED MATCHES" to "Matches"
        )
        var activeFilter: String? = null
        val filterChips = mutableMapOf<String?, TextView>()

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            isFillViewport = false
            clipToPadding = false
            setPadding(0, dp(2), dp(1), 0)
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        scroll.addView(list)

        fun populateMetrics(filterGroup: String?) {
            list.removeAllViews()
            val filtered = if (filterGroup == null) {
                WidgetMetricCatalog.metrics
            } else {
                WidgetMetricCatalog.metrics.filter { it.group == filterGroup }
            }
            filtered.groupBy { it.group }.forEach { (group, metrics) ->
                val groupHeader = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(1), dp(8), dp(1), dp(5))
                }
                groupHeader.addView(TextView(this).apply {
                    text = group.uppercase(Locale.ROOT)
                    textSize = 9f
                    setTextColor(palette.accentText)
                    typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_bold)
                    letterSpacing = 0.055f
                }, LinearLayout.LayoutParams(-2, -2))
                val rule = View(this).apply { setBackgroundColor(Color.argb(34, 255, 255, 255)) }
                groupHeader.addView(rule, LinearLayout.LayoutParams(0, dp(1), 1f).apply { marginStart = dp(8) })
                list.addView(groupHeader, matchWrap())

                metrics.forEach { metric ->
                    val selectedAt = selectedIds.indexOf(metric.id)
                    val isCurrent = metric.id == current?.id
                    val rowDrawable = LiquidSoftGlass.SoftGlassDrawable(
                        topColor = if (isCurrent) LiquidSoftGlass.blend(palette.accent, palette.fieldFill, 0.34f) else palette.fieldFill,
                        bottomColor = if (isCurrent) LiquidSoftGlass.blend(palette.accent, palette.surfaceBottom, 0.50f) else palette.surfaceBottom,
                        cornerRadiusPx = dp(10).toFloat(),
                        fillAlpha = if (isCurrent) 208 else if (palette.blurActive) 98 else 146,
                        rimStrength = if (isCurrent) 1.0f else 0.38f,
                        sheenStrength = if (isCurrent) 0.8f else 0.35f,
                        strokeWidthPx = dpF(0.9f)
                    )
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(10), dp(7), dp(9), dp(7))
                        background = rowDrawable
                        isClickable = true
                        isFocusable = true
                        minimumHeight = dp(48)
                        setOnClickListener {
                            if (WidgetMetricCatalog.replaceSlot(this@MainActivity, slot, metric.id)) {
                                StatsWidgetProvider.refreshWidgets(this@MainActivity, "CACHE")
                                Toast.makeText(this@MainActivity, "Ô ${slot + 1}: ${metric.label}", Toast.LENGTH_SHORT).show()
                                finish()
                            } else {
                                Toast.makeText(this@MainActivity, "Không thể lưu lựa chọn chỉ số.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    LiquidSoftGlass.attachLiquidTouch(row, rowDrawable)

                    val copy = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    copy.addView(TextView(this).apply {
                        text = metric.label
                        textSize = 11.5f
                        setTextColor(Color.WHITE)
                        typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_bold)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }, matchWrap())
                    copy.addView(TextView(this).apply {
                        text = metric.description
                        textSize = 9f
                        setTextColor(Color.rgb(179, 188, 200))
                        typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_regular)
                        setPadding(0, dp(1), 0, 0)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }, matchWrap())
                    row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))

                    val stateText = when {
                        isCurrent -> "ĐANG CHỌN"
                        selectedAt >= 0 -> "Ô ${selectedAt + 1}"
                        else -> ""
                    }
                    if (stateText.isNotEmpty()) {
                        row.addView(TextView(this).apply {
                            text = stateText
                            textSize = 7.5f
                            setTextColor(if (isCurrent) Color.WHITE else palette.accentText)
                            typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_bold)
                            letterSpacing = 0.025f
                            gravity = Gravity.CENTER
                            setPadding(dp(7), dp(4), dp(7), dp(4))
                            background = LiquidSoftGlass.SoftGlassDrawable(
                                topColor = if (isCurrent) palette.accent else palette.subtleFill,
                                bottomColor = if (isCurrent) LiquidSoftGlass.blend(palette.accent, Color.BLACK, 0.25f) else palette.fieldFill,
                                cornerRadiusPx = dp(7).toFloat(),
                                fillAlpha = if (isCurrent) 210 else 168,
                                rimStrength = 0.55f,
                                sheenStrength = 0.4f,
                                strokeWidthPx = dpF(0.8f)
                            )
                        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(7) })
                    }
                    list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4) })
                }
            }
            scroll.scrollTo(0, 0)
        }

        fun updateFilterChips(selectedKey: String?) {
            filterChips.forEach { (key, chip) ->
                val active = key == selectedKey
                val bg = LiquidSoftGlass.SoftGlassDrawable(
                    topColor = if (active) LiquidSoftGlass.blend(palette.accent, Color.WHITE, 0.08f) else palette.subtleFill,
                    bottomColor = if (active) LiquidSoftGlass.blend(palette.accent, Color.BLACK, 0.22f) else palette.fieldFill,
                    cornerRadiusPx = dp(10).toFloat(),
                    fillAlpha = if (active) 220 else 156,
                    rimStrength = if (active) 1.0f else 0.5f,
                    sheenStrength = if (active) 0.75f else 0.35f,
                    strokeWidthPx = dpF(0.9f)
                )
                chip.background = bg
                chip.setTextColor(if (active) Color.WHITE else Color.rgb(198, 206, 218))
                LiquidSoftGlass.attachLiquidTouch(chip, bg)
            }
        }

        val chipBar = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }
        filterGroups.forEachIndexed { idx, (groupKey, title) ->
            val chip = TextView(this).apply {
                text = title
                textSize = 10f
                typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_semibold)
                gravity = Gravity.CENTER
                setPadding(dp(11), dp(6), dp(11), dp(6))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (activeFilter != groupKey) {
                        activeFilter = groupKey
                        updateFilterChips(activeFilter)
                        populateMetrics(activeFilter)
                    }
                }
            }
            filterChips[groupKey] = chip
            chipRow.addView(chip, LinearLayout.LayoutParams(-2, -2).apply {
                if (idx > 0) marginStart = dp(6)
            })
        }
        chipBar.addView(chipRow)
        panel.addView(chipBar, matchWrap())
        updateFilterChips(null)
        populateMetrics(null)

        panel.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val cancel = glassButton(
            label = "ĐÓNG",
            topColor = palette.subtleFill,
            bottomColor = palette.fieldFill,
            fillAlpha = 196,
            rimStrength = 0.75f
        ) { finish() }
        panel.addView(cancel, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(8) })
        setContentView(panel)
        LiquidSoftGlass.animateEnter(panel)
    }

    private fun currentStatusSummary(): String {
        val uid = StatnovaRepository.currentUid(this) ?: return "Chưa nhập UID"
        val prefs = getSharedPreferences("strinova_stats_cache", MODE_PRIVATE)
        val nick = prefs.getString("profile", null)?.let {
            runCatching { JSONObject(it).optString("nick") }.getOrNull()
        }?.takeIf { it.isNotBlank() && it != "null" }
        return when {
            nick != null -> nick
            StatnovaRepository.hasUsableSession(this) -> "UID $uid"
            else -> "Cần kết nối"
        }
    }

    private fun updateGlassSelection(active: WidgetVisualConfig.GlassMode) {
        glassButtons.forEach { (mode, pair) ->
            val isSelected = mode == active
            val drawable = segmentDrawable(isSelected)
            pair.first.background = drawable
            pair.first.setTextColor(if (isSelected) Color.WHITE else Color.rgb(196, 204, 218))
            LiquidSoftGlass.attachLiquidTouch(pair.first, drawable)
        }
    }

    private fun updateSyncSelection(activeMinutes: Int) {
        syncButtons.forEach { (minutes, pair) ->
            val isSelected = minutes == activeMinutes
            val drawable = segmentDrawable(isSelected)
            pair.first.background = drawable
            pair.first.setTextColor(if (isSelected) Color.WHITE else Color.rgb(196, 204, 218))
            LiquidSoftGlass.attachLiquidTouch(pair.first, drawable)
        }
    }

    private fun segmentDrawable(selected: Boolean) = LiquidSoftGlass.SoftGlassDrawable(
        topColor = if (selected) LiquidSoftGlass.blend(palette.accent, Color.WHITE, 0.08f) else palette.fieldFill,
        bottomColor = if (selected) LiquidSoftGlass.blend(palette.accent, Color.BLACK, 0.22f) else palette.surfaceBottom,
        cornerRadiusPx = dp(10).toFloat(),
        fillAlpha = if (selected) 216 else if (palette.blurActive) 112 else 164,
        rimStrength = if (selected) 1.05f else 0.50f,
        sheenStrength = if (selected) 0.80f else 0.35f,
        strokeWidthPx = dpF(0.9f)
    )

    private fun segmentChip(label: String, selected: Boolean, onClick: () -> Unit): Pair<TextView, LiquidSoftGlass.SoftGlassDrawable> {
        val drawable = segmentDrawable(selected)
        val view = TextView(this).apply {
            text = label
            textSize = 10.5f
            setTextColor(if (selected) Color.WHITE else Color.rgb(196, 204, 218))
            typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_semibold)
            gravity = Gravity.CENTER
            background = drawable
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        LiquidSoftGlass.attachLiquidTouch(view, drawable)
        return view to drawable
    }

    private fun glassButton(
        label: String,
        topColor: Int,
        bottomColor: Int,
        fillAlpha: Int = 216,
        rimStrength: Float = 0.9f,
        textSizeSp: Float = 11.5f,
        textColor: Int = Color.WHITE,
        onClick: () -> Unit
    ): TextView {
        val drawable = LiquidSoftGlass.SoftGlassDrawable(
            topColor = topColor,
            bottomColor = bottomColor,
            cornerRadiusPx = dp(12).toFloat(),
            fillAlpha = fillAlpha,
            rimStrength = rimStrength,
            sheenStrength = 0.85f,
            strokeWidthPx = dpF(1.0f)
        )
        return TextView(this).apply {
            text = label
            textSize = textSizeSp
            setTextColor(textColor)
            typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_bold)
            gravity = Gravity.CENTER
            letterSpacing = 0.03f
            background = drawable
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            LiquidSoftGlass.attachLiquidTouch(this, drawable)
        }
    }

    private fun sectionLabel(title: String, topPadDp: Int = 2) = TextView(this).apply {
        text = title
        textSize = 9.5f
        setTextColor(palette.accentText)
        typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_bold)
        letterSpacing = 0.06f
        setPadding(dp(1), dp(topPadDp), 0, dp(5))
    }

    private fun openCharacterEditor() {
        val intent = Intent(this, CharacterEditorActivity::class.java).apply {
            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
        }
        startActivity(intent)
        finish()
    }

    private fun clearCustomBackground() {
        File(filesDir, CUSTOM_BACKGROUND_FILE).delete()
        File(filesDir, PROCESSED_BACKGROUND_FILE).delete()
        StatsWidgetProvider.clearVisualCaches()
        StatsWidgetProvider.refreshWidgets(this, "CACHE")
        resetBgButton?.visibility = View.GONE
        Toast.makeText(this, "Đã khôi phục ảnh nền mặc định.", Toast.LENGTH_SHORT).show()
    }

    private fun saveUidAndConnect() {
        val uid = uidInput.text?.toString()?.trim().orEmpty()
        if (!uid.matches(Regex("[0-9]{4,15}"))) {
            Toast.makeText(this, "UID phải gồm 4–15 chữ số.", Toast.LENGTH_LONG).show()
            return
        }
        if (!StatnovaRepository.setPlayerUid(this, uid)) {
            Toast.makeText(this, "Không lưu được UID.", Toast.LENGTH_LONG).show()
            return
        }
        StatsWidgetProvider.clearCharacterCache()
        StatsWidgetProvider.refreshWidgets(this, if (StatnovaRepository.hasUsableSession(this)) "UPDATING" else "CONNECT")
        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        }
        Toast.makeText(this, "Đã lưu UID $uid. Đang kết nối Statnova…", Toast.LENGTH_SHORT).show()
        startActivity(Intent(this, SessionBootstrapActivity::class.java))
        finish()
    }

    private fun launchImagePicker() {
        if (openingPicker) return
        openingPicker = true
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try {
            startActivityForResult(picker, REQUEST_PICK_BACKGROUND)
        } catch (_: Exception) {
            openingPicker = false
            Toast.makeText(this, "Thiết bị không mở được trình chọn ảnh.", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Uses the system document picker for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PICK_BACKGROUND) return
        openingPicker = false
        if (resultCode != RESULT_OK) {
            if (intent.action == ACTION_PICK_BACKGROUND) finish()
            return
        }
        val uri = data?.data ?: return
        runCatching {
            val flags = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (flags != 0) contentResolver.takePersistableUriPermission(uri, flags)
        }
        if (copySelectedImage(uri)) {
            File(filesDir, PROCESSED_BACKGROUND_FILE).delete()
            StatsWidgetProvider.clearVisualCaches()
            StatsWidgetProvider.refreshWidgets(this, "CACHE")
            resetBgButton?.visibility = View.VISIBLE
            Toast.makeText(this, "Đã cập nhật ảnh nền Widget.", Toast.LENGTH_SHORT).show()
            if (intent.action == ACTION_PICK_BACKGROUND) finish()
        } else {
            Toast.makeText(this, "Ảnh không hợp lệ hoặc vượt quá 12 MB.", Toast.LENGTH_LONG).show()
        }
    }

    private fun copySelectedImage(uri: Uri): Boolean {
        val target = File(filesDir, CUSTOM_BACKGROUND_FILE)
        val temp = File(filesDir, "$CUSTOM_BACKGROUND_FILE.tmp")
        return try {
            val input = contentResolver.openInputStream(uri) ?: return false
            input.use { source ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_BACKGROUND_BYTES) {
                            temp.delete()
                            return false
                        }
                        output.write(buffer, 0, count)
                    }
                }
            }
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(temp.absolutePath, bounds)
            val valid = bounds.outWidth >= 64 && bounds.outHeight >= 64 && bounds.outWidth <= 16000 && bounds.outHeight <= 16000
            if (!valid) {
                temp.delete()
                return false
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            true
        } catch (_: Exception) {
            temp.delete()
            false
        }
    }

    private fun sizeWindow() {
        val dm = resources.displayMetrics
        val width = (dm.widthPixels - dp(28)).coerceAtMost(dp(420))
        val height = if (intent.action == ACTION_PICK_METRIC) {
            (dm.heightPixels * 0.78f).toInt().coerceAtMost(dp(700))
        } else {
            WindowManager.LayoutParams.WRAP_CONTENT
        }
        window.setLayout(width, height)
        window.attributes = window.attributes.apply { gravity = Gravity.CENTER }
    }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun dpF(value: Float) = value * resources.displayMetrics.density

    companion object {
        const val ACTION_PICK_BACKGROUND = "net.namsky.strinovastats.PICK_BACKGROUND"
        const val ACTION_PICK_METRIC = "net.namsky.strinovastats.PICK_METRIC"
        const val EXTRA_METRIC_SLOT = "metric_slot"
        const val CUSTOM_BACKGROUND_FILE = "custom_widget_background.img"
        const val PROCESSED_BACKGROUND_FILE = "widget_background_processed.webp"
        private const val REQUEST_PICK_BACKGROUND = 7112
        private const val MAX_BACKGROUND_BYTES = 12L * 1024L * 1024L
    }
}
