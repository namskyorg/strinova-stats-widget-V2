package net.namsky.strinovastats

import android.app.PendingIntent
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.TimeUnit

class StatsWidgetProvider : AppWidgetProvider() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        schedulePeriodicRefresh(context.applicationContext)
    }

    override fun onDisabled(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_PERIODIC_WORK)
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_REFRESH_WORK)
        super.onDisabled(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val hasCache = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains("profile")
        val status = when {
            StatnovaRepository.currentUid(context) == null -> "SETUP"
            hasCache -> "CACHE"
            StatnovaRepository.hasUsableSession(context) -> "UPDATING"
            else -> "CONNECT"
        }
        renderFromCache(context, appWidgetManager, appWidgetId, status)
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AppWidgetManager.ACTION_APPWIDGET_UPDATE, ACTION_REFRESH -> {
                val manager = AppWidgetManager.getInstance(context)
                val ids = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)
                    ?: manager.getAppWidgetIds(ComponentName(context, StatsWidgetProvider::class.java))
                val uidMissing = StatnovaRepository.currentUid(context) == null
                val hasCache = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains("profile")
                val initialStatus = when {
                    uidMissing -> "SETUP"
                    StatnovaRepository.hasUsableSession(context) -> "UPDATING"
                    hasCache -> "CACHE"
                    else -> "CONNECT"
                }
                ids.forEach { renderFromCache(context, manager, it, initialStatus) }
                if (!uidMissing) requestRefresh(context.applicationContext, fetchApi = true, status = initialStatus)
                return
            }
        }
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_REFRESH = "net.namsky.strinovastats.REFRESH"
        private const val PREFS = "strinova_stats_cache"
        private const val UNIQUE_REFRESH_WORK = "strinova-statnova-widget-refresh"
        private const val UNIQUE_PERIODIC_WORK = "strinova-statnova-widget-periodic-refresh"
        private const val COMPACT_LAYOUT_HEIGHT_DP = 185
        private const val CHARACTER_CACHE_FILE = "player_main_character.webp"

        @Volatile private var cachedCharacter: Bitmap? = null

        private fun schedulePeriodicRefresh(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val periodic = PeriodicWorkRequestBuilder<RefreshWidgetWorker>(60, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setInputData(workDataOf(
                    RefreshWidgetWorker.KEY_FETCH_API to true,
                    RefreshWidgetWorker.KEY_STATUS to "UPDATING"
                ))
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                periodic
            )
        }

        fun requestRefresh(context: Context, fetchApi: Boolean = true, status: String = "UPDATING") {
            val request = OneTimeWorkRequestBuilder<RefreshWidgetWorker>()
                .setInputData(workDataOf(
                    RefreshWidgetWorker.KEY_FETCH_API to fetchApi,
                    RefreshWidgetWorker.KEY_STATUS to status
                ))
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_REFRESH_WORK, ExistingWorkPolicy.REPLACE, request)
        }

        fun performWorkerRefresh(context: Context, fetchApi: Boolean, requestedStatus: String) {
            var shownStatus = requestedStatus
            val uid = StatnovaRepository.currentUid(context)
            if (uid == null) {
                shownStatus = "SETUP"
            } else if (fetchApi) {
                val hasCache = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains("profile")
                if (!StatnovaRepository.hasUsableSession(context)) {
                    shownStatus = if (hasCache) "CACHE" else "CONNECT"
                } else {
                    val outcome = StatnovaRepository.refreshAndCache(context)
                    val cacheAvailable = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains("profile")
                    shownStatus = if (!outcome.success && cacheAvailable) "CACHE" else outcome.status
                }
            }

            val shouldFetchArtwork = uid != null && (
                (!fetchApi && requestedStatus == "LIVE") ||
                    (fetchApi && StatnovaRepository.hasUsableSession(context))
                )
            if (shouldFetchArtwork) {
                val artUrl = StatnovaRepository.characterArtUrl(context)
                if (artUrl != null) {
                    loadImage(context, artUrl, CHARACTER_CACHE_FILE, fadeBottom = true)?.let { cachedCharacter = it }
                }
                val badgeUrl = StatnovaRepository.rankBadgeUrl(context)
                if (badgeUrl != null) loadImage(context, badgeUrl, StatnovaRepository.rankBadgeCacheFileName(badgeUrl), false)
            }
            refreshWidgets(context, shownStatus)
        }

        fun clearCharacterCache() {
            // Do not recycle here: a previous RemoteViews parcel may still hold the bitmap.
            cachedCharacter = null
        }

        fun loadCharacterForEditor(context: Context): Bitmap? {
            val memoryCopy = cachedCharacter
            val source = memoryCopy ?: readCachedImage(context, CHARACTER_CACHE_FILE, true) ?: return null
            val result = runCatching { source.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
            if (memoryCopy == null && source !== result) source.recycle()
            return result
        }

        fun loadBackgroundForEditor(context: Context): Bitmap? = loadCustomBackground(context)
            ?: runCatching { BitmapFactory.decodeResource(context.resources, R.drawable.widget_bg) }.getOrNull()

        fun refreshWidgets(context: Context, status: String) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val profile = prefs.getString("profile", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
            val summary = prefs.getString("summary", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
            val pageMetrics = StatnovaRepository.careerPageMetrics(context)
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, StatsWidgetProvider::class.java))
            ids.forEach { render(context, manager, it, profile, pageMetrics, summary, status) }
        }

        private fun renderFromCache(context: Context, manager: AppWidgetManager, widgetId: Int, status: String) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val profile = prefs.getString("profile", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
            val summary = prefs.getString("summary", null)?.let { runCatching { JSONObject(it) }.getOrNull() }
            val pageMetrics = StatnovaRepository.careerPageMetrics(context)
            render(context, manager, widgetId, profile, pageMetrics, summary, status)
        }

        private fun render(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
            profile: JSONObject?,
            pageMetrics: JSONObject?,
            summary: JSONObject?,
            status: String
        ) {
            val options = manager.getAppWidgetOptions(widgetId)
            val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
            val availableHeight = when {
                minHeight > 0 -> minHeight
                maxHeight > 0 -> maxHeight
                else -> 200
            }
            val compact = availableHeight < COMPACT_LAYOUT_HEIGHT_DP
            val widgetWidthDp = options.getInt(
                AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 250)
            ).coerceAtLeast(180)
            val nameWidthDp = (widgetWidthDp - (if (compact) 167 + 27 else 174 + 32)).coerceAtLeast(36)
            val layoutId = if (compact) R.layout.widget_stats_compact else R.layout.widget_stats
            val views = RemoteViews(context.packageName, layoutId)

            val customBackground = loadCustomBackground(context)
            if (customBackground != null) views.setImageViewBitmap(R.id.widget_bg, customBackground)
            else views.setImageViewResource(R.id.widget_bg, R.drawable.widget_bg)

            // Keep widget-only bitmap payloads modest for launcher Binder/RemoteViews updates.
            val glass = createGlassPanel(context, if (compact) 640 else 760, if (compact) 112 else 132, if (compact) 10.5f else 12.5f)
            views.setImageViewBitmap(R.id.widget_stats_panel_bg, glass)

            val uid = StatnovaRepository.currentUid(context)
            val ladder = profile?.optJSONObject("ladder")

            val nick = profile?.optString("nick")
                ?.takeIf { it.isNotBlank() && it != "null" }
                ?.uppercase(Locale.ROOT) ?: if (uid == null) "NHẬP UID" else "—"
            val level = (ladder?.intValue("level") ?: profile?.intValue("level"))?.takeIf { it > 0 }
            val rankPosition = profile?.intValue("rank_pos")?.takeIf { it > 0 }
            val globalPosition = ladder?.intValue("global_rank")?.takeIf { it > 0 }
            val rankName = StatnovaRepository.rankBadgeName(context)?.uppercase(Locale.ROOT) ?: "—"

            val selectedMetrics = WidgetMetricCatalog.selected(context)
            val metricValues = selectedMetrics.map { metric ->
                if (uid == null) "—" else WidgetMetricCatalog.value(metric.id, profile, pageMetrics, summary)
            }
            val meta = buildList {
                rankPosition?.let { add("TOP #$it") }
                    ?: globalPosition?.let { add("TOP TOÀN CẦU #$it") }
                level?.let { add("LV $it") }
            }.joinToString("  ·  ").ifBlank { "CHƯA CÓ DỮ LIỆU HẠNG" }

            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val lastSuccess = prefs.getLong("last_success_ms", 0L)
            val nameBitmap = renderFlatText(
                context, nick, if (compact) 27f else 42f,
                nameWidthDp.toFloat()
            )
            views.setImageViewBitmap(R.id.widget_name, nameBitmap)
            views.setTextViewText(R.id.widget_rank_name, rankName)
            views.setTextViewText(R.id.widget_rank_meta, if (uid == null) "NHẬP UID TRONG MENU" else meta)
            val valueIds = intArrayOf(R.id.widget_wr, R.id.widget_kd, R.id.widget_adr, R.id.widget_games)
            val labelIds = intArrayOf(R.id.widget_stat_label_1, R.id.widget_stat_label_2, R.id.widget_stat_label_3, R.id.widget_stat_label_4)
            val tileIds = intArrayOf(
                R.id.widget_metric_tile_1, R.id.widget_metric_tile_2,
                R.id.widget_metric_tile_3, R.id.widget_metric_tile_4
            )
            selectedMetrics.forEachIndexed { index, metric ->
                val bitmap = renderFlatText(
                    context, metricValues[index], if (compact) 17f else 21f,
                    if (compact) 58f else 72f
                )
                views.setImageViewBitmap(valueIds[index], bitmap)
                views.setTextViewText(labelIds[index], metric.label)
                val pickMetricIntent = Intent(context, MainActivity::class.java).apply {
                    action = MainActivity.ACTION_PICK_METRIC
                    putExtra(MainActivity.EXTRA_METRIC_SLOT, index)
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                }
                val pickMetricPendingIntent = PendingIntent.getActivity(
                    context, widgetId + 60_000 + index,
                    pickMetricIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(tileIds[index], pickMetricPendingIntent)
                views.setContentDescription(tileIds[index], "Đổi chỉ số ${index + 1}: ${metric.label}")
            }

            val updatedText = when {
                uid == null -> "CHẠM MENU ĐỂ NHẬP UID STRINOVA"
                lastSuccess > 0L && status != "LIVE" -> {
                    val time = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT, Locale.getDefault())
                        .format(java.util.Date(lastSuccess))
                    "CẬP NHẬT $time"
                }
                else -> when (status) {
                    "CONNECT" -> "CHẠM LÀM MỚI ĐỂ KẾT NỐI STATNOVA"
                    "UPDATING" -> "ĐANG ĐỒNG BỘ DỮ LIỆU"
                    "LIVE" -> "VỪA CẬP NHẬT"
                    "CACHE" -> "ĐANG DÙNG DỮ LIỆU ĐÃ LƯU"
                    "SETUP" -> "CHẠM MENU ĐỂ NHẬP UID STRINOVA"
                    "BLOCKED" -> "STATNOVA TỪ CHỐI YÊU CẦU · THỬ LẠI SAU"
                    "TIMEOUT" -> "KẾT NỐI QUÁ THỜI GIAN · DÙNG DỮ LIỆU ĐÃ LƯU"
                    "NETWORK" -> "KHÔNG CÓ MẠNG · DÙNG DỮ LIỆU ĐÃ LƯU"
                    "BAD DATA" -> "DỮ LIỆU TRẢ VỀ KHÔNG HỢP LỆ"
                    else -> prefs.getString("last_error", status) ?: status
                }
            }
            views.setTextViewText(R.id.widget_updated, updatedText)

            // Keep all three header controls equally legible over bright and dark wallpapers.
            views.setImageViewResource(R.id.widget_refresh_action, R.drawable.ic_refresh_action)
            views.setFloat(R.id.widget_refresh_action, "setAlpha", 0.30f)
            views.setContentDescription(R.id.widget_refresh_action, "Cập nhật dữ liệu")
            views.setImageViewResource(R.id.widget_upload_action, R.drawable.ic_upload_action)
            views.setFloat(R.id.widget_upload_action, "setAlpha", 0.30f)
            views.setContentDescription(R.id.widget_upload_action, "Thay ảnh nền")
            views.setImageViewResource(R.id.widget_settings_action, R.drawable.ic_menu_action)
            views.setFloat(R.id.widget_settings_action, "setAlpha", 0.30f)
            views.setContentDescription(R.id.widget_settings_action, "Mở menu Widget")

            val character = cachedCharacter ?: readCachedImage(context, CHARACTER_CACHE_FILE, true)
            if (uid != null && character != null) {
                val density = context.resources.displayMetrics.density
                val heightDp = availableHeight.coerceAtLeast(120)
                // Preserve the exact widget aspect ratio. Independent min/max clamps here
                // changed the bitmap ratio, so ImageView fitCenter scaled it differently
                // from the editor preview and clipped the character's outer limbs.
                val rawWidthPx = (widgetWidthDp * density).toInt().coerceAtLeast(1)
                val rawHeightPx = (heightDp * density).toInt().coerceAtLeast(1)
                val downScale = minOf(
                    1f,
                    760f / rawWidthPx.toFloat(),
                    680f / rawHeightPx.toFloat()
                )
                val layerWidthPx = (rawWidthPx * downScale).toInt().coerceAtLeast(1)
                val layerHeightPx = (rawHeightPx * downScale).toInt().coerceAtLeast(1)
                val layer = CharacterLayerComposer.compose(
                    character,
                    layerWidthPx,
                    layerHeightPx,
                    compact,
                    CharacterLayerComposer.read(context)
                )
                views.setImageViewBitmap(R.id.widget_character, layer)
                views.setViewVisibility(R.id.widget_character, View.VISIBLE)
                views.setViewVisibility(R.id.widget_character_edit_hitbox, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_character, View.GONE)
                views.setViewVisibility(R.id.widget_character_edit_hitbox, View.GONE)
            }

            val badgeUrl = StatnovaRepository.rankBadgeUrl(context)
            val badge = badgeUrl?.let { readCachedImage(context, StatnovaRepository.rankBadgeCacheFileName(it), false) }
            if (uid != null && badge != null) {
                views.setImageViewBitmap(R.id.widget_rank_badge, badge)
                views.setViewVisibility(R.id.widget_rank_badge, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_rank_badge, View.GONE)
            }

            val characterEditIntent = Intent(context, CharacterEditorActivity::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
            val characterEditPendingIntent = PendingIntent.getActivity(
                context, widgetId + 50_000, characterEditIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_character_edit_hitbox, characterEditPendingIntent)

            val profileUrl = StatnovaRepository.profileUrl(context)
            val rootIntent = if (profileUrl != null) {
                Intent(Intent.ACTION_VIEW, Uri.parse(profileUrl))
            } else {
                Intent(context, MainActivity::class.java)
            }
            val openProfile = PendingIntent.getActivity(
                context, widgetId + 100, rootIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openProfile)

            val refreshIntent = when {
                uid == null -> Intent(context, MainActivity::class.java)
                StatnovaRepository.hasUsableSession(context) -> Intent(context, StatsWidgetProvider::class.java).apply { action = ACTION_REFRESH }
                else -> Intent(context, SessionBootstrapActivity::class.java)
            }
            val refreshPendingIntent = if (uid != null && StatnovaRepository.hasUsableSession(context)) {
                PendingIntent.getBroadcast(
                    context, widgetId + 10_000, refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                PendingIntent.getActivity(
                    context, widgetId + 20_000, refreshIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            views.setOnClickPendingIntent(R.id.widget_refresh_action, refreshPendingIntent)

            val uploadIntent = Intent(context, MainActivity::class.java).apply {
                action = MainActivity.ACTION_PICK_BACKGROUND
            }
            val uploadPendingIntent = PendingIntent.getActivity(
                context, widgetId + 30_000, uploadIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_upload_action, uploadPendingIntent)

            val settingsIntent = Intent(context, MainActivity::class.java)
            val settingsPendingIntent = PendingIntent.getActivity(
                context, widgetId + 40_000, settingsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_settings_action, settingsPendingIntent)
            manager.updateAppWidget(widgetId, views)
        }

        private fun loadImage(context: Context, address: String, fileName: String, fadeBottom: Boolean): Bitmap? {
            val cached = readCachedImage(context, fileName, fadeBottom)
            if (cached != null) return cached
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val userAgent = prefs.getString("statnova_webview_user_agent", null)
                ?: "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            val connection = runCatching {
                (URL(address).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    setRequestProperty("Referer", StatnovaRepository.profileUrl(context) ?: "https://statnova.net/")
                    setRequestProperty("User-Agent", userAgent)
                }
            }.getOrNull() ?: return null
            return try {
                if (connection.responseCode !in 200..299) return null
                val bytes = connection.inputStream.use { it.readBytes() }
                if (bytes.isEmpty() || bytes.size > 5 * 1024 * 1024) return null
                val file = File(context.filesDir, fileName)
                val temp = File(context.filesDir, "$fileName.tmp")
                temp.writeBytes(bytes)
                if (!temp.renameTo(file)) {
                    file.writeBytes(bytes)
                    temp.delete()
                }
                decodeScaled(bytes, fadeBottom)
            } catch (_: Exception) {
                null
            } finally {
                connection.disconnect()
            }
        }

        private fun readCachedImage(context: Context, fileName: String, fadeBottom: Boolean): Bitmap? {
            val file = File(context.filesDir, fileName)
            if (!file.isFile || file.length() <= 0L) return null
            return runCatching { decodeScaled(file.readBytes(), fadeBottom) }.getOrNull()
        }

        private fun decodeScaled(bytes: ByteArray, fadeBottom: Boolean): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > 900 || bounds.outHeight / sample > 1200) sample *= 2
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample.coerceAtLeast(1)
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
                inDither = true
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
            if (!fadeBottom) return decoded
            return fadeCharacterBottom(trimTransparentBounds(decoded))
        }

        private fun trimTransparentBounds(source: Bitmap): Bitmap {
            if (!source.hasAlpha()) return source
            val width = source.width
            val height = source.height
            val row = IntArray(width)
            var minX = width
            var minY = height
            var maxX = -1
            var maxY = -1
            for (y in 0 until height) {
                source.getPixels(row, 0, width, 0, y, width, 1)
                for (x in 0 until width) {
                    if (((row[x] ushr 24) and 0xFF) > 48) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
            if (maxX < minX || maxY < minY) return source
            val contentWidth = maxX - minX + 1
            val contentHeight = maxY - minY + 1
            if (contentWidth < width * 0.12f || contentHeight < height * 0.18f) return source
            val padX = (contentWidth * 0.02f).toInt().coerceAtLeast(2)
            val padY = (contentHeight * 0.02f).toInt().coerceAtLeast(2)
            val left = (minX - padX).coerceAtLeast(0)
            val top = (minY - padY).coerceAtLeast(0)
            val right = (maxX + padX + 1).coerceAtMost(width)
            val bottom = (maxY + padY + 1).coerceAtMost(height)
            if (left == 0 && top == 0 && right == width && bottom == height) return source
            val cropped = Bitmap.createBitmap(source, left, top, right - left, bottom - top)
            source.recycle()
            return cropped
        }

        private fun fadeCharacterBottom(source: Bitmap): Bitmap {
            val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            canvas.drawBitmap(source, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

            // Extended, eased alpha taper: no hard baseline remains where the source art ends.
            // The last lower portion becomes fully transparent so the wallpaper/panel can show through.
            val fadeStart = source.height * 0.48f
            val mask = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                shader = LinearGradient(
                    0f, fadeStart, 0f, source.height.toFloat(),
                    intArrayOf(
                        Color.WHITE,
                        Color.argb(254, 255, 255, 255),
                        Color.argb(249, 255, 255, 255),
                        Color.argb(238, 255, 255, 255),
                        Color.argb(218, 255, 255, 255),
                        Color.argb(188, 255, 255, 255),
                        Color.argb(148, 255, 255, 255),
                        Color.argb(100, 255, 255, 255),
                        Color.argb(48, 255, 255, 255),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.08f, 0.19f, 0.32f, 0.46f, 0.60f, 0.73f, 0.85f, 0.95f, 1f),
                    Shader.TileMode.CLAMP
                )
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            canvas.drawRect(0f, fadeStart, source.width.toFloat(), source.height.toFloat(), mask)
            source.recycle()
            return output
        }

        /** User backgrounds receive a left-to-right alpha fade so the phone wallpaper shows through. */
        private fun loadCustomBackground(context: Context): Bitmap? {
            val source = File(context.filesDir, MainActivity.CUSTOM_BACKGROUND_FILE)
            if (!source.isFile || source.length() <= 0L) return null
            val cache = File(context.filesDir, MainActivity.PROCESSED_BACKGROUND_FILE)
            if (cache.isFile && cache.lastModified() >= source.lastModified() && cache.length() > 0L) {
                return runCatching { BitmapFactory.decodeFile(cache.absolutePath) }.getOrNull()
            }
            val decoded = decodeBackgroundFile(source) ?: return null
            val processed = applyBackgroundFade(decoded)
            runCatching { cache.outputStream().use { processed.compress(Bitmap.CompressFormat.WEBP, 92, it) } }
            decoded.recycle()
            return processed
        }

        private fun decodeBackgroundFile(file: File): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > 1500 || bounds.outHeight / sample > 1150) sample *= 2
            return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inDither = true
                inScaled = false
            })
        }

        private fun applyBackgroundFade(source: Bitmap): Bitmap {
            val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            canvas.drawBitmap(source, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            val mask = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, source.width.toFloat(), 0f,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.WHITE),
                    floatArrayOf(0f, 0.12f, 0.56f),
                    Shader.TileMode.CLAMP
                )
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            canvas.drawRect(0f, 0f, source.width.toFloat(), source.height.toFloat(), mask)
            return output
        }

        /** Glass tint follows the current system wallpaper colors while retaining dark contrast. */
        private fun createGlassPanel(context: Context, width: Int, height: Int, radiusDp: Float): Bitmap {
            val wallpaperColors: WallpaperColors? = if (Build.VERSION.SDK_INT >= 27) {
                runCatching {
                    WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
                }.getOrNull()
            } else null
            val primary = wallpaperColors?.primaryColor?.toArgb() ?: Color.rgb(92, 105, 129)
            val secondary = wallpaperColors?.secondaryColor?.toArgb() ?: Color.rgb(54, 64, 82)
            val tertiary = if (Build.VERSION.SDK_INT >= 31) {
                wallpaperColors?.tertiaryColor?.toArgb() ?: secondary
            } else {
                secondary
            }
            val c1 = blendColor(primary, Color.BLACK, 0.66f)
            val c2 = blendColor(secondary, Color.BLACK, 0.70f)
            val c3 = blendColor(tertiary, Color.BLACK, 0.74f)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val rect = RectF(1f, 1f, width - 1f, height - 1f)
            // Bitmap is scaled to a phone-width widget; map dp radius to the 360dp design width.
            val radius = radiusDp * (width / 360f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    intArrayOf(withAlpha(c1, 164), withAlpha(c2, 172), withAlpha(c3, 168)),
                    floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(rect, radius, radius, paint)
            // A narrow, low-opacity specular line avoids the broad pale band seen in the old panel.
            val highlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 1f, 0f, height * 0.12f,
                    Color.argb(13, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            }
            canvas.drawRoundRect(RectF(2f, 2f, width - 2f, height * 0.12f), radius, radius, highlight)
            val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (width / 620f).coerceAtLeast(1.0f)
                color = Color.argb(82, 255, 255, 255)
            }
            canvas.drawRoundRect(rect, radius, radius, border)
            return bitmap
        }

        private fun blendColor(source: Int, target: Int, targetWeight: Float): Int {
            val t = targetWeight.coerceIn(0f, 1f)
            val s = 1f - t
            return Color.rgb(
                (Color.red(source) * s + Color.red(target) * t).toInt().coerceIn(0, 255),
                (Color.green(source) * s + Color.green(target) * t).toInt().coerceIn(0, 255),
                (Color.blue(source) * s + Color.blue(target) * t).toInt().coerceIn(0, 255)
            )
        }

        private fun withAlpha(color: Int, alpha: Int): Int = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))


        /** Draw clean, fill-only text into a bitmap; no stroke or artificial outline. */
        private fun renderFlatText(
            context: Context,
            value: String,
            sizeSp: Float,
            maxWidthDp: Float
        ): Bitmap {
            val density = context.resources.displayMetrics.density
            val scaledDensity = context.resources.displayMetrics.scaledDensity
            val maxWidth = (maxWidthDp * density).toInt().coerceAtLeast(24)
            val typeface = runCatching { context.resources.getFont(R.font.saira_extrabold) }
                .getOrElse { android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD) }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
                this.typeface = typeface
                textSize = sizeSp * scaledDensity
            }
            val safeValue = value.trim().ifBlank { "—" }
            val usableWidth = (maxWidth - dp(context, 3)).coerceAtLeast(dp(context, 20)).toFloat()
            val minimumTextSize = (if (sizeSp >= 30f) 11f else 10f) * scaledDensity
            while (paint.measureText(safeValue) > usableWidth && paint.textSize > minimumTextSize) {
                paint.textSize = (paint.textSize - 0.5f * scaledDensity).coerceAtLeast(minimumTextSize)
            }
            var displayValue = safeValue
            if (paint.measureText(displayValue) > usableWidth) {
                val ellipsis = "…"
                while (displayValue.isNotEmpty() && paint.measureText(displayValue + ellipsis) > usableWidth) {
                    displayValue = displayValue.dropLast(1)
                }
                displayValue += ellipsis
            }
            val metrics = paint.fontMetrics
            val verticalPad = dp(context, 1)
            val bitmapWidth = (paint.measureText(displayValue) + dp(context, 2)).toInt()
                .coerceAtMost(maxWidth).coerceAtLeast(8)
            val bitmapHeight = (metrics.descent - metrics.ascent + verticalPad * 2)
                .toInt().coerceAtLeast(dp(context, 15))
            val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawText(displayValue, 0f, verticalPad - metrics.ascent, paint)
            return bitmap
        }

        private fun dp(context: Context, value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

        private fun JSONObject.intValue(key: String): Int? {
            if (!has(key) || isNull(key)) return null
            return runCatching { getInt(key) }.getOrNull()
                ?: runCatching { getDouble(key).toInt() }.getOrNull()
        }

        private fun JSONObject.doubleValue(key: String): Double? {
            if (!has(key) || isNull(key)) return null
            return runCatching { getDouble(key) }.getOrNull()?.takeIf { it.isFinite() }
        }
    }
}
