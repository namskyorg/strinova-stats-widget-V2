package net.namsky.strinovastats

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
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

/** Floating native Soft Light Glass menu opened directly from the widget. */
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
        palette = LiquidSoftGlass.applyWindowGlass(this, cornerRadiusDp = 24f, blurRadiusDp = 46)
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

        // Window background already provides the native GPU-blurred Soft Light Glass card (no double border).
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(17), dp(18), dp(17))
        }

        // Top header row: concise title + live status pill
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        header.addView(TextView(this).apply {
            text = "STRINOVA WIDGET"
            textSize = 14.5f
            setTextColor(Color.WHITE)
            typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_bold)
            letterSpacing = 0.04f
        }, LinearLayout.LayoutParams(0, -2, 1f))

        header.addView(TextView(this).apply {
            text = currentStatusSummary()
            textSize = 9.5f
            setTextColor(palette.accentText)
            typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_semibold)
            letterSpacing = 0.03f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(9), dp(4), dp(9), dp(4))
            background = LiquidSoftGlass.SoftGlassDrawable(
                topColor = palette.subtleFill,
                bottomColor = palette.fieldFill,
                cornerRadiusPx = dpF(11f),
                fillAlpha = if (palette.blurActive) 86 else 148,
                rimAlpha = 44,
                sheenAlpha = 14,
                strokeWidthPx = hairlinePx()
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
            setHintTextColor(Color.argb(145, 204, 214, 228))
            typeface = LiquidSoftGlass.sairaFont(this@MainActivity, R.font.saira_medium)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = LiquidSoftGlass.SoftGlassDrawable(
                topColor = palette.fieldFill,
                bottomColor = LiquidSoftGlass.blend(palette.fieldFill, Color.BLACK, 0.14f),
                cornerRadiusPx = dpF(13f),
                fillAlpha = if (palette.blurActive) 104 else 172,
                rimAlpha = 48,
                sheenAlpha = 12,
                strokeWidthPx = hairlinePx()
            )
            StatnovaRepository.currentUid(this@MainActivity)?.let { setText(it) }
        }
        panel.addView(uidInput, LinearLayout.LayoutParams(-1, dp(48)))

        val saveBtn = glassButton(
            label = "LƯU UID & KẾT NỐI",
            topColor = LiquidSoftGlass.blend(palette.accent, Color.WHITE, 0.08f),
            bottomColor = LiquidSoftGlass.blend(palette.accent, Color.BLACK, 0.20f),
            fillAlpha = 214,
            rimAlpha = 74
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
            fillAlpha = if (palette.blurActive) 92 else 156,
            rimAlpha = 48
        ) { launchImagePicker() }
        val charBtn = glassButton(
            label = "CĂN NHÂN VẬT",
            topColor = palette.subtleFill,
            bottomColor = palette.fieldFill,
            fillAlpha = if (palette.blurActive) 92 else 156,
            rimAlpha = 48
        ) { openCharacterEditor() }
        actionsRow.addView(bgBtn, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(5) })
        actionsRow.addView(charBtn, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginStart = dp(5) })
        panel.addView(actionsRow, matchWrap())

        val hasCustomBg = File(filesDir, CUSTOM_BACKGROUND_FILE).isFile
        val clearBg = glassButton(
            label = "DÙNG LẠI ẢNH NỀN MẶC ĐỊNH",
            topColor = palette.fieldFill,
            bottomColor = palette.surfaceBottom,
            fillAlpha = if (palette.blurActive) 76 else 138,
            rimAlpha = 38,
            textSizeSp = 10f,
            textColor = Color.rgb(212, 220, 232)
        ) { clearCustomBackground() }.apply {
            visibility = if (hasCustomBg) View.VISIBLE else View.GONE
        }
        resetBgButton = clearBg
        panel.addView(clearBg, LinearLayout.LayoutParams(-1, dp(34)).apply { topMargin = dp(7) })

        // Glass mode selector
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

        // Auto-sync interval selector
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
            fillAlpha = if (palette.blurActive) 82 else 148,
            rimAlpha = 42,
            textSizeSp = 10.5f,
            textColor = Color.rgb(222, 228, 238)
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
            setPadding(dp(16), dp(15), dp(16), dp(13))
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
                val rule = View(this).apply { setBackgroundColor(Color.argb(26, 255, 255, 255)) }
                groupHeader.addView(rule, LinearLayout.LayoutParams(0, dp(1), 1f).apply { marginStart = dp(8) })
                list.addView(groupHeader, matchWrap())

                metrics.forEach { metric ->
                    val selectedAt = selectedIds.indexOf(metric.id)
                    val isCurrent = metric.id == current?.id
                    val rowDrawable = LiquidSoftGlass.SoftGlassDrawable(
                        topColor = if (isCurrent) LiquidSoftGlass.blend(palette.accent, palette.fieldFill, 0.36f) else palette.fieldFill,
                        bottomColor = if (isCurrent) LiquidSoftGlass.blend(palette.accent, palette.surfaceBottom, 0.50f) else palette.surfaceBottom,
                        cornerRadiusPx = dpF(11f),
                        fillAlpha = if (isCurrent) 186 else if (palette.blurActive) 68 else 118,
                        rimAlpha = if (isCurrent) 66 else 28,
                        sheenAlpha = if (isCurrent) 20 else 10,
                        strokeWidthPx = hairlinePx()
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
                        setTextColor(Color.rgb(186, 195, 208))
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
                                bottomColor = if (isCurrent) LiquidSoftGlass.blend(palette.accent, Color.BLACK, 0.22f) else palette.fieldFill,
                                cornerRadiusPx = dpF(7f),
                                fillAlpha = if (isCurrent) 196 else 128,
                                rimAlpha = 36,
                                sheenAlpha = 10,
                                strokeWidthPx = hairlinePx()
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
                    bottomColor = if (active) LiquidSoftGlass.blend(palette.accent, Color.BLACK, 0.20f) else palette.fieldFill,
                    cornerRadiusPx = dpF(11f),
                    fillAlpha = if (active) 206 else if (palette.blurActive) 76 else 136,
                    rimAlpha = if (active) 64 else 36,
                    sheenAlpha = if (active) 20 else 10,
                    strokeWidthPx = hairlinePx()
                )
                chip.background = bg
                chip.setTextColor(if (active) Color.WHITE else Color.rgb(204, 212, 224))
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
            fillAlpha = if (palette.blurActive) 92 else 160,
            rimAlpha = 46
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
            pair.first.setTextColor(if (isSelected) Color.WHITE else Color.rgb(202, 210, 222))
            LiquidSoftGlass.attachLiquidTouch(pair.first, drawable)
        }
    }

    private fun updateSyncSelection(activeMinutes: Int) {
        syncButtons.forEach { (minutes, pair) ->
            val isSelected = minutes == activeMinutes
            val drawable = segmentDrawable(isSelected)
            pair.first.background = drawable
            pair.first.setTextColor(if (isSelected) Color.WHITE else Color.rgb(202, 210, 222))
            LiquidSoftGlass.attachLiquidTouch(pair.first, drawable)
        }
    }

    private fun segmentDrawable(selected: Boolean) = LiquidSoftGlass.SoftGlassDrawable(
        topColor = if (selected) LiquidSoftGlass.blend(palette.accent, Color.WHITE, 0.08f) else palette.fieldFill,
        bottomColor = if (selected) LiquidSoftGlass.blend(palette.accent, Color.BLACK, 0.20f) else palette.surfaceBottom,
        cornerRadiusPx = dpF(11f),
        fillAlpha = if (selected) 208 else if (palette.blurActive) 76 else 136,
        rimAlpha = if (selected) 68 else 36,
        sheenAlpha = if (selected) 22 else 10,
        strokeWidthPx = hairlinePx()
    )

    private fun segmentChip(label: String, selected: Boolean, onClick: () -> Unit): Pair<TextView, LiquidSoftGlass.SoftGlassDrawable> {
        val drawable = segmentDrawable(selected)
        val view = TextView(this).apply {
            text = label
            textSize = 10.5f
            setTextColor(if (selected) Color.WHITE else Color.rgb(202, 210, 222))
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
        fillAlpha: Int = 180,
        rimAlpha: Int = 52,
        textSizeSp: Float = 11.5f,
        textColor: Int = Color.WHITE,
        onClick: () -> Unit
    ): TextView {
        val drawable = LiquidSoftGlass.SoftGlassDrawable(
            topColor = topColor,
            bottomColor = bottomColor,
            cornerRadiusPx = dpF(13f),
            fillAlpha = fillAlpha,
            rimAlpha = rimAlpha,
            sheenAlpha = 20,
            strokeWidthPx = hairlinePx()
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
        StatsWidgetProvider.clearVisualCaches()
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
    private fun hairlinePx() = (0.52f * resources.displayMetrics.density).coerceAtLeast(1.0f)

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
