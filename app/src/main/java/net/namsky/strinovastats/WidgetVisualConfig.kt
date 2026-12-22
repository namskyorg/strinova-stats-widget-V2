package net.namsky.strinovastats

import android.content.Context

object WidgetVisualConfig {
    private const val PREFS = "strinova_visual_config"
    private const val KEY_GLASS_MODE = "glass_mode"
    private const val KEY_REFRESH_MINUTES = "refresh_minutes"

    enum class GlassMode(val id: String, val label: String) {
        SOFT("soft", "Soft"),
        CLEAR("clear", "Clear"),
        SMOKED("smoked", "Smoked");

        companion object {
            fun fromId(raw: String?): GlassMode = entries.firstOrNull { it.id == raw } ?: SOFT
        }
    }

    val refreshOptions = listOf(
        30 to "30p",
        60 to "60p",
        120 to "2g",
        0 to "Tắt"
    )

    fun glassMode(context: Context): GlassMode {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_GLASS_MODE, GlassMode.SOFT.id)
        return GlassMode.fromId(raw)
    }

    fun setGlassMode(context: Context, mode: GlassMode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GLASS_MODE, mode.id)
            .apply()
    }

    fun refreshIntervalMinutes(context: Context): Int {
        val value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_REFRESH_MINUTES, 60)
        return if (refreshOptions.any { it.first == value }) value else 60
    }

    fun setRefreshIntervalMinutes(context: Context, minutes: Int) {
        val safe = if (refreshOptions.any { it.first == minutes }) minutes else 60
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_REFRESH_MINUTES, safe)
            .apply()
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_GLASS_MODE)
            .remove(KEY_REFRESH_MINUTES)
            .apply()
    }
}
