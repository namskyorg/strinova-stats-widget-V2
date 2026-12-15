package net.namsky.strinovastats

import android.app.Activity
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.Locale

/** Compact floating menu opened directly from the widget. */
class MainActivity : Activity() {
    private lateinit var uidInput: EditText
    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var openingPicker = false
    private var accent = Color.rgb(206, 11, 41)
    private var surface = Color.rgb(13, 20, 32)
    private var inputSurface = Color.rgb(24, 32, 46)
    private var border = Color.argb(75, 255, 255, 255)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        accent = wallpaperAccent()
        surface = blend(accent, Color.rgb(8, 14, 25), 0.84f)
        inputSurface = blend(accent, Color.rgb(17, 24, 37), 0.76f)

        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0.44f)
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
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(17), dp(18), dp(16))
            background = rounded(surface, border, 18)
        }
        panel.addView(TextView(this).apply {
            text = "UID NGƯỜI CHƠI"
            textSize = 10f
            setTextColor(accentText())
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.06f
            setPadding(0, dp(2), 0, dp(6))
        }, matchWrap())

        uidInput = EditText(this).apply {
            hint = "Nhập UID Strinova"
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            textSize = 16f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(150, 160, 174))
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = rounded(inputSurface, border, 11)
            StatnovaRepository.currentUid(this@MainActivity)?.let { setText(it) }
        }
        panel.addView(uidInput, LinearLayout.LayoutParams(-1, dp(50)))

        val save = button("LƯU UID  VÀ  KẾT NỐI", accent, Color.WHITE).apply {
            setOnClickListener { saveUidAndConnect() }
        }
        panel.addView(save, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(10) })

        panel.addView(TextView(this).apply {
            text = "Chạm vào từng ô thống kê trên Widget để chọn chỉ số. Chạm ảnh nhân vật để chỉnh vị trí và kích thước."
            textSize = 10.5f
            setTextColor(Color.rgb(165, 175, 190))
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(0, dp(15), 0, dp(14))
        }, matchWrap())

        val reset = button("ĐẶT LẠI SETTING", blend(accent, Color.rgb(32, 41, 54), 0.64f), Color.WHITE).apply {
            setOnClickListener {
                CharacterLayerComposer.reset(this@MainActivity)
                StatsWidgetProvider.clearCharacterCache()
                StatsWidgetProvider.refreshWidgets(this@MainActivity, "CACHE")
                Toast.makeText(this@MainActivity, "Đã đặt lại vị trí và kích thước ảnh nhân vật.", Toast.LENGTH_SHORT).show()
            }
        }
        panel.addView(reset, LinearLayout.LayoutParams(-1, dp(44)))
        setContentView(panel)
    }

    /** Metric picker is an internal floating Activity opened only by a Widget stat tile. */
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
            background = rounded(surface, border, 18)
        }
        panel.addView(TextView(this).apply {
            text = "CHỌN CHỈ SỐ"
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.025f
        }, matchWrap())
        panel.addView(TextView(this).apply {
            text = "Ô ${slot + 1}/4  ·  ${current?.label ?: "CHƯA CHỌN"}"
            textSize = 10.5f
            setTextColor(accentText())
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, dp(4), 0, dp(7))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, matchWrap())

        val scroll = ScrollView(this).apply {
            isFillViewport = false
            clipToPadding = false
            setPadding(0, 0, dp(1), 0)
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        WidgetMetricCatalog.metrics.groupBy { it.group }.forEach { (group, metrics) ->
            val groupHeader = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(1), dp(9), dp(1), dp(5))
            }
            groupHeader.addView(TextView(this).apply {
                text = group.uppercase(Locale.ROOT)
                textSize = 9f
                setTextColor(accentText())
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                letterSpacing = 0.055f
            }, LinearLayout.LayoutParams(-2, -2))
            val rule = View(this).apply { setBackgroundColor(Color.argb(38, 255, 255, 255)) }
            groupHeader.addView(rule, LinearLayout.LayoutParams(0, dp(1), 1f).apply { marginStart = dp(9) })
            list.addView(groupHeader, matchWrap())

            metrics.forEach { metric ->
                val selectedAt = selectedIds.indexOf(metric.id)
                val isCurrent = metric.id == current?.id
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(7), dp(9), dp(7))
                    background = rounded(
                        if (isCurrent) blend(accent, inputSurface, 0.30f) else Color.argb(16, 255, 255, 255),
                        if (isCurrent) Color.argb(92, 255, 255, 255) else Color.TRANSPARENT,
                        8
                    )
                    isClickable = true
                    isFocusable = true
                    minimumHeight = dp(49)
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
                val copy = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                copy.addView(TextView(this).apply {
                    text = metric.label
                    textSize = 11.5f
                    setTextColor(Color.WHITE)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }, matchWrap())
                copy.addView(TextView(this).apply {
                    text = metric.description
                    textSize = 9f
                    setTextColor(Color.rgb(177, 185, 197))
                    setPadding(0, dp(1), 0, 0)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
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
                        setTextColor(if (isCurrent) Color.WHITE else accentText())
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        letterSpacing = 0.025f
                        gravity = Gravity.CENTER
                        setPadding(dp(6), dp(4), dp(6), dp(4))
                        background = rounded(
                            if (isCurrent) Color.argb(68, 255, 255, 255) else Color.argb(24, 255, 255, 255),
                            Color.argb(35, 255, 255, 255), 6
                        )
                    }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(7) })
                }
                list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(3) })
            }
        }
        scroll.addView(list)
        panel.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val cancel = button("ĐÓNG", blend(accent, Color.rgb(32, 41, 54), 0.64f), Color.WHITE).apply {
            setOnClickListener { finish() }
        }
        panel.addView(cancel, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(7) })
        setContentView(panel)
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
        try { startActivityForResult(picker, REQUEST_PICK_BACKGROUND) }
        catch (_: Exception) {
            openingPicker = false
            Toast.makeText(this, "Thiết bị không mở được trình chọn ảnh.", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Uses the system document picker for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PICK_BACKGROUND) return
        openingPicker = false
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        runCatching {
            val flags = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (flags != 0) contentResolver.takePersistableUriPermission(uri, flags)
        }
        if (copySelectedImage(uri)) {
            File(filesDir, PROCESSED_BACKGROUND_FILE).delete()
            StatsWidgetProvider.refreshWidgets(this, "CACHE")
            Toast.makeText(this, "Đã cập nhật ảnh nền Widget.", Toast.LENGTH_SHORT).show()
        } else Toast.makeText(this, "Ảnh không hợp lệ hoặc vượt quá 12 MB.", Toast.LENGTH_LONG).show()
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
                        if (total > MAX_BACKGROUND_BYTES) { temp.delete(); return false }
                        output.write(buffer, 0, count)
                    }
                }
            }
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(temp.absolutePath, bounds)
            val valid = bounds.outWidth >= 64 && bounds.outHeight >= 64 && bounds.outWidth <= 16000 && bounds.outHeight <= 16000
            if (!valid) { temp.delete(); return false }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) { temp.copyTo(target, overwrite = true); temp.delete() }
            true
        } catch (_: Exception) { temp.delete(); false }
    }

    private fun sizeWindow() {
        val dm = resources.displayMetrics
        val width = (dm.widthPixels - dp(28)).coerceAtMost(dp(420))
        val height = if (intent.action == ACTION_PICK_METRIC) {
            (dm.heightPixels * 0.76f).toInt().coerceAtMost(dp(680))
        } else {
            WindowManager.LayoutParams.WRAP_CONTENT
        }
        window.setLayout(width, height)
        window.attributes = window.attributes.apply { gravity = Gravity.CENTER }
    }

    private fun wallpaperAccent(): Int {
        if (Build.VERSION.SDK_INT >= 27) {
            val wallpaper = runCatching {
                WallpaperManager.getInstance(this).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)?.primaryColor?.toArgb()
            }.getOrNull()
            if (wallpaper != null) return blend(wallpaper, Color.WHITE, 0.20f)
        }
        return Color.rgb(206, 11, 41)
    }

    private fun accentText(): Int = blend(accent, Color.WHITE, 0.32f)

    private fun blend(a: Int, b: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) * (1 - t) + Color.red(b) * t).toInt(),
            (Color.green(a) * (1 - t) + Color.green(b) * t).toInt(),
            (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt()
        )
    }

    private fun button(label: String, fill: Int, foreground: Int) = TextView(this).apply {
        text = label
        textSize = 11.5f
        setTextColor(foreground)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        gravity = Gravity.CENTER
        letterSpacing = 0.025f
        background = rounded(fill, border, 10)
        isClickable = true
        isFocusable = true
    }

    private fun rounded(fill: Int, stroke: Int, radius: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
    }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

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
