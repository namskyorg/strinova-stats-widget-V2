package net.namsky.strinovastats

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/** Metric choices exposed by the Statnova player page. Keep season and lifetime scopes separate. */
object WidgetMetricCatalog {
    const val PREF_SELECTED = "selected_widget_metrics"
    const val MAX_SELECTED = 4

    data class Metric(
        val id: String,
        val label: String,
        val description: String,
        val group: String
    )

    val metrics = listOf(
        Metric("games", "SỐ TRẬN", "Số trận trong Season · Ranked", "SEASON · RANKED"),
        Metric("win_rate", "TỶ LỆ THẮNG", "Win rate của Season · Ranked", "SEASON · RANKED"),
        Metric("kd", "K/D", "Kills chia Deaths của Season · Ranked", "SEASON · RANKED"),
        Metric("adr", "ADR", "Sát thương trung bình mỗi trận", "SEASON · RANKED"),
        Metric("kills_per_game", "KILLS/TRẬN", "Số mạng hạ gục trung bình mỗi trận", "FIGHTS"),
        Metric("assists_per_game", "ASSISTS/TRẬN", "Số hỗ trợ trung bình mỗi trận", "FIGHTS"),
        Metric("hs_kills", "HEADSHOT", "Tỷ lệ hạ gục bằng headshot", "FIGHTS"),
        Metric("aces", "ACES", "Số lần đạt Ace", "FIGHTS"),
        Metric("melee_kills", "CẬN CHIẾN", "Số mạng hạ gục cận chiến", "FIGHTS"),
        Metric("mvp_rate", "TỶ LỆ MVP", "Tỷ lệ trận đạt MVP", "FIGHTS"),
        Metric("mvps", "SỐ MVP", "Số lần đạt MVP", "FIGHTS"),
        Metric("skill_kills", "SKILL KILLS", "Số mạng hạ gục bằng kỹ năng", "SKILLS & OBJECTIVE"),
        Metric("skill_assists", "SKILL ASSISTS", "Số lượt hỗ trợ bằng kỹ năng", "SKILLS & OBJECTIVE"),
        Metric("skill_damage_per_game", "SKILL DMG/G", "Sát thương kỹ năng trung bình mỗi trận", "SKILLS & OBJECTIVE"),
        Metric("plants", "ĐẶT SPIKE", "Số lần đặt Spike", "SKILLS & OBJECTIVE"),
        Metric("defuses", "GỠ SPIKE", "Số lần gỡ Spike", "SKILLS & OBJECTIVE"),
        Metric("total_wld", "W/L/D", "Thắng · Thua · Hòa trong 322 trận đã lưu", "LAST 322 RANKED"),
        Metric("overall_win_rate", "WR · 322", "Tỷ lệ thắng trong 322 trận đã lưu", "LAST 322 RANKED"),
        Metric("overall_kda", "KDA · 322", "KDA trong 322 trận đã lưu", "LAST 322 RANKED"),
        Metric("avg_damage", "ST TB · 322", "Sát thương trung bình trong 322 trận đã lưu", "LAST 322 RANKED"),
        Metric("mvp_svp", "MVP · SVP", "Tổng số MVP và SVP trong 322 trận đã lưu", "LAST 322 RANKED"),
        Metric("heal_per_round", "HEAL/R", "Hồi máu trung bình mỗi round", "LAST 322 RANKED"),
        Metric("taken_per_round", "TAKEN/R", "Sát thương nhận trung bình mỗi round", "LAST 322 RANKED"),
        Metric("best_game_kills", "BEST KILLS", "Số mạng cao nhất trong một trận", "BEST GAME RECORDS"),
        Metric("best_game_damage", "BEST DMG", "Sát thương cao nhất trong một trận", "BEST GAME RECORDS"),
        Metric("best_game_assists", "BEST AST", "Số hỗ trợ cao nhất trong một trận", "BEST GAME RECORDS"),
        Metric("best_game_melee", "BEST MELEE", "Số hạ gục cận chiến cao nhất trong một trận", "BEST GAME RECORDS"),
        Metric("best_game_single_life", "BEST 1-LIFE", "Số mạng cao nhất trong một lượt sống", "BEST GAME RECORDS")
    )

    val defaults = listOf("win_rate", "kd", "adr", "games")

    fun selected(context: Context): List<Metric> {
        val prefs = context.getSharedPreferences("strinova_stats_cache", Context.MODE_PRIVATE)
        val raw = prefs.getString(PREF_SELECTED, null)
        val ids = raw?.split(',')?.map { it.trim() }?.filter { id -> metrics.any { it.id == id } }
            ?.distinct().orEmpty()
        val resolved = (ids + defaults.filterNot { it in ids }).take(MAX_SELECTED)
        return resolved.mapNotNull { id -> metrics.firstOrNull { it.id == id } }
    }

    fun saveSelected(context: Context, ids: List<String>): Boolean {
        val clean = ids.distinct().filter { id -> metrics.any { it.id == id } }
        if (clean.size != MAX_SELECTED) return false
        context.getSharedPreferences("strinova_stats_cache", Context.MODE_PRIVATE)
            .edit().putString(PREF_SELECTED, clean.joinToString(",")).apply()
        return true
    }

    fun value(id: String, profile: JSONObject?, pageMetrics: JSONObject?): String {
        val career = profile?.optJSONObject("career")
        val ranked = career?.optJSONObject("ranked")
        fun int(key: String): Int? = ranked?.let { obj ->
            if (!obj.has(key) || obj.isNull(key)) null
            else runCatching { obj.getInt(key) }.getOrNull()
                ?: runCatching { obj.getDouble(key).toInt() }.getOrNull()
        }
        fun decimal(key: String): Double? = ranked?.let { obj ->
            if (!obj.has(key) || obj.isNull(key)) null
            else runCatching { obj.getDouble(key) }.getOrNull()?.takeIf { it.isFinite() }
        }
        val core = when (id) {
            "games" -> int("games")?.takeIf { it > 0 }?.toString()
            "win_rate" -> {
                val games = int("games") ?: 0
                val wins = int("wins") ?: 0
                if (games > 0) "${(wins * 100.0 / games).toInt()}%" else null
            }
            "kd" -> {
                val kills = int("kills") ?: 0
                val deaths = int("deaths") ?: 0
                if (deaths > 0) String.format(Locale.US, "%.2f", kills.toDouble() / deaths) else null
            }
            "adr" -> decimal("adr")?.toInt()?.toString()
            else -> null
        }
        if (!core.isNullOrBlank()) return core
        val pageValue = pageMetrics?.optString(id)?.trim()
            ?.takeIf { it.isNotEmpty() && it != "null" && it != "—" }
        return when {
            pageValue == null -> "—"
            id == "total_wld" -> pageValue.replace(" · ", "/")
            else -> pageValue
        }
    }
}
