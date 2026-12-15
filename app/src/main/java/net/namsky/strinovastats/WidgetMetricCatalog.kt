package net.namsky.strinovastats

import android.content.Context
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Statnova-backed metric catalogue for the four selectable Widget tiles.
 * Season career data and stored-match summary data remain separate scopes.
 */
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
        // Career / current season (profile.career.ranked)
        Metric("games", "SỐ TRẬN", "Số trận trong Season · Ranked", "SEASON · RANKED"),
        Metric("season_wins", "SEASON WINS", "Số trận thắng trong Season · Ranked", "SEASON · RANKED"),
        Metric("win_rate", "TỶ LỆ THẮNG", "Wins / Games, làm tròn như Statnova", "SEASON · RANKED"),
        Metric("kd", "K/D", "Kills / Deaths", "SEASON · RANKED"),
        Metric("kda", "KDA", "(Kills + Assists) / Deaths", "SEASON · RANKED"),
        Metric("adr", "ADR", "Sát thương trung bình mỗi trận", "SEASON · RANKED"),
        Metric("kills", "KILLS", "Tổng số mạng hạ gục", "SEASON · RANKED"),
        Metric("deaths", "DEATHS", "Tổng số lần bị hạ gục", "SEASON · RANKED"),
        Metric("assists", "ASSISTS", "Tổng số hỗ trợ", "SEASON · RANKED"),
        Metric("kills_per_game", "KILLS/TRẬN", "Số mạng hạ gục trung bình mỗi trận", "FIGHTS"),
        Metric("assists_per_game", "ASSISTS/TRẬN", "Số hỗ trợ trung bình mỗi trận", "FIGHTS"),
        Metric("hs_kills", "HS KILLS %", "Headshot kills / Kills", "FIGHTS"),
        Metric("head_kills", "HEADSHOT KILLS", "Tổng số headshot kills", "FIGHTS"),
        Metric("head_hit_rate", "HEAD HITS %", "Head hits / tổng hits · chỉ số tự tính từ API", "FIGHTS"),
        Metric("head_hits", "HEAD HITS", "Tổng số lần bắn trúng đầu", "FIGHTS"),
        Metric("hits", "HITS", "Tổng số lần bắn trúng", "FIGHTS"),
        Metric("aces", "ACES", "Số lần đạt Ace (pentas trong API)", "FIGHTS"),
        Metric("melee_kills", "CẬN CHIẾN", "Số mạng hạ gục cận chiến", "FIGHTS"),
        Metric("mvp_rate", "TỶ LỆ MVP", "MVPs / Games", "FIGHTS"),
        Metric("mvps", "SỐ MVP", "Tổng số lần đạt MVP", "FIGHTS"),
        Metric("skill_kills", "SKILL KILLS", "Số mạng hạ gục bằng kỹ năng", "SKILLS & OBJECTIVE"),
        Metric("skill_assists", "SKILL ASSISTS", "Số lượt hỗ trợ bằng kỹ năng", "SKILLS & OBJECTIVE"),
        Metric("skill_damage_per_game", "SKILL DMG/G", "Sát thương kỹ năng trung bình mỗi trận, theo Statnova", "SKILLS & OBJECTIVE"),
        Metric("plants", "ĐẶT SPIKE", "Số lần đặt Spike", "SKILLS & OBJECTIVE"),
        Metric("defuses", "GỠ SPIKE", "Số lần gỡ Spike", "SKILLS & OBJECTIVE"),
        Metric("total_damage", "TỔNG DAMAGE", "Tổng sát thương trong Season · Ranked", "SEASON · RANKED"),
        Metric("best_game_kills", "BEST KILLS", "Số mạng cao nhất trong một trận", "BEST GAME RECORDS"),
        Metric("best_game_damage", "BEST DAMAGE", "Sát thương cao nhất trong một trận", "BEST GAME RECORDS"),
        Metric("best_game_assists", "BEST ASSISTS", "Số hỗ trợ cao nhất trong một trận", "BEST GAME RECORDS"),
        Metric("best_game_melee", "BEST MELEE", "Số hạ gục cận chiến cao nhất trong một trận", "BEST GAME RECORDS"),
        Metric("best_game_single_life", "BEST 1-LIFE", "Số mạng cao nhất trong một lượt sống", "BEST GAME RECORDS"),

        // Persisted ranked match summary (/api/players/{uid}/summary)
        Metric("matches", "MATCHES LƯU", "Số trận ranked Statnova đang lưu", "STORED MATCHES"),
        Metric("total_wld", "W / L / D", "Thắng / thua / hòa từ các trận đã lưu", "STORED MATCHES"),
        Metric("overall_win_rate", "WR · LƯU", "Win rate của các trận đã lưu", "STORED MATCHES"),
        Metric("overall_kda", "KDA · LƯU", "KDA từ các trận đã lưu", "STORED MATCHES"),
        Metric("overall_kd", "K/D · LƯU", "Kills / Deaths từ các trận đã lưu", "STORED MATCHES"),
        Metric("avg_damage", "DAMAGE TB", "Sát thương trung bình mỗi trận đã lưu", "STORED MATCHES"),
        Metric("stored_kills", "KILLS · LƯU", "Kills trong các trận đã lưu", "STORED MATCHES"),
        Metric("stored_deaths", "DEATHS · LƯU", "Deaths trong các trận đã lưu", "STORED MATCHES"),
        Metric("stored_assists", "ASSISTS · LƯU", "Assists trong các trận đã lưu", "STORED MATCHES"),
        Metric("mvp_svp", "MVP · SVP", "Tổng MVP và SVP trong các trận đã lưu", "STORED MATCHES"),
        Metric("mvp_count", "MVP · LƯU", "Số MVP trong các trận đã lưu", "STORED MATCHES"),
        Metric("svp_count", "SVP · LƯU", "Số SVP trong các trận đã lưu", "STORED MATCHES"),
        Metric("heal_per_round", "HEAL/R", "Hồi máu trung bình mỗi round", "STORED MATCHES"),
        Metric("taken_per_round", "TAKEN/R", "Sát thương nhận trung bình mỗi round", "STORED MATCHES")
    )

    val defaults = listOf("win_rate", "kd", "adr", "games")

    fun selected(context: Context): List<Metric> {
        val prefs = context.getSharedPreferences("strinova_stats_cache", Context.MODE_PRIVATE)
        val raw = prefs.getString(PREF_SELECTED, null)
        val ids = raw?.split(',')
            ?.map { it.trim() }
            ?.filter { id -> metrics.any { it.id == id } }
            ?.distinct()
            .orEmpty()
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

    /** Replace a tile selection; if the metric is already in another tile, swap them. */
    fun replaceSlot(context: Context, slot: Int, metricId: String): Boolean {
        if (slot !in 0 until MAX_SELECTED || metrics.none { it.id == metricId }) return false
        val ids = selected(context).map { it.id }.toMutableList()
        if (ids.size != MAX_SELECTED) return false
        val other = ids.indexOf(metricId)
        val previous = ids[slot]
        ids[slot] = metricId
        if (other >= 0 && other != slot) ids[other] = previous
        return saveSelected(context, ids)
    }

    fun metric(id: String): Metric? = metrics.firstOrNull { it.id == id }

    fun value(
        id: String,
        profile: JSONObject?,
        pageMetrics: JSONObject?,
        summary: JSONObject?
    ): String {
        val career = profile?.optJSONObject("career")
        val ranked = career?.optJSONObject("ranked")

        fun number(obj: JSONObject?, key: String): Double? {
            if (obj == null || !obj.has(key) || obj.isNull(key)) return null
            return runCatching { obj.getDouble(key) }.getOrNull()?.takeIf { it.isFinite() }
        }
        fun int(obj: JSONObject?, key: String): Long? = number(obj, key)?.roundToLong()
        fun integer(value: Double?): String = value?.let { formatInteger(it) } ?: "—"
        fun numberText(value: Double?): String = value?.let { formatNumber(it) } ?: "—"
        // Statnova's K/D and KDA helpers divide by max(deaths, 1), not by zero.
        fun combatRatio(numerator: Double?, denominator: Double?, decimals: Int = 2): String {
            if (numerator == null || denominator == null) return "—"
            return String.format(Locale.US, "%.${decimals}f", numerator / denominator.coerceAtLeast(1.0))
        }
        fun ratio(numerator: Double?, denominator: Double?, decimals: Int = 2): String {
            if (numerator == null || denominator == null || denominator <= 0.0) return "—"
            return String.format(Locale.US, "%.${decimals}f", numerator / denominator)
        }
        fun percent(numerator: Double?, denominator: Double?): String {
            if (numerator == null || denominator == null || denominator <= 0.0) return "—"
            return "${(numerator / denominator * 100.0).roundToLong()}%"
        }
        fun directPageValue(key: String = id): String? = pageMetrics?.optString(key)
            ?.trim()
            ?.takeIf { it.isNotEmpty() && it != "null" && it != "—" }

        val games = number(ranked, "games")
        val kills = number(ranked, "kills")
        val deaths = number(ranked, "deaths")
        val assists = number(ranked, "assists")
        val wins = number(ranked, "wins")
        val mvps = number(ranked, "mvps")
        val core = when (id) {
            "games" -> integer(games)
            "season_wins" -> integer(wins)
            "win_rate" -> percent(wins, games)
            "kd" -> combatRatio(kills, deaths)
            "kda" -> if (kills != null && assists != null) combatRatio(kills + assists, deaths) else "—"
            "adr" -> integer(number(ranked, "adr"))
            "kills" -> integer(kills)
            "deaths" -> integer(deaths)
            "assists" -> integer(assists)
            "kills_per_game" -> ratio(kills, games, 1)
            "assists_per_game" -> ratio(assists, games, 1)
            "hs_kills" -> percent(number(ranked, "head_kills"), kills)
            "head_hit_rate" -> percent(number(ranked, "head_hits"), number(ranked, "hits"))
            "head_kills" -> integer(number(ranked, "head_kills"))
            "head_hits" -> integer(number(ranked, "head_hits"))
            "hits" -> integer(number(ranked, "hits"))
            "aces" -> integer(number(ranked, "pentas") ?: number(ranked, "aces"))
            "melee_kills" -> integer(number(ranked, "melee_kills"))
            "mvp_rate" -> percent(mvps, games)
            "mvps" -> integer(mvps)
            "skill_kills" -> integer(number(ranked, "skill_kills"))
            "skill_assists" -> integer(number(ranked, "skill_assists"))
            "skill_damage_per_game" -> {
                // Prefer the value Statnova actually renders in its Season panel.
                val fromPage = directPageValue()
                if (fromPage != null) fromPage
                else {
                    val laterGames = number(career?.optJSONObject("later"), "games") ?: 0.0
                    val botGames = number(career?.optJSONObject("bot_matches"), "games") ?: 0.0
                    val adjustedGames = (games ?: 0.0) - laterGames + botGames
                    if (adjustedGames > 0.0) integer(number(ranked, "skill_damage")?.div(adjustedGames)) else "—"
                }
            }
            "plants" -> integer(number(ranked, "plants"))
            "defuses" -> integer(number(ranked, "defuses"))
            "total_damage" -> integer(number(ranked, "damage"))
            "best_game_kills" -> integer(number(ranked, "best_kills"))
            "best_game_damage" -> integer(number(ranked, "best_damage"))
            "best_game_assists" -> integer(number(ranked, "best_assists"))
            "best_game_melee" -> integer(number(ranked, "best_melee_kills"))
            "best_game_single_life" -> integer(number(ranked, "best_life_kills"))
            else -> null
        }
        if (core != null && core != "—") return core

        val scoreboardMatches = number(summary, "scoreboard_matches") ?: number(summary, "matches") ?: 0.0
        val extraMatches = number(summary, "extra_matches") ?: 0.0
        val stored = when (id) {
            "matches" -> integer(number(summary, "matches"))
            "total_wld" -> {
                val w = int(summary, "wins")
                val l = int(summary, "losses")
                val d = int(summary, "draws")
                if (w != null && l != null && d != null) "$w/$l/$d" else null
            }
            "overall_win_rate" -> percent(number(summary, "wins"), number(summary, "matches"))
            "overall_kda" -> {
                val sKills = number(summary, "kills")
                val sAssists = number(summary, "assists")
                val sDeaths = number(summary, "deaths")
                if (sKills != null && sAssists != null && sDeaths != null) combatRatio(sKills + sAssists, sDeaths) else null
            }
            "overall_kd" -> combatRatio(number(summary, "kills"), number(summary, "deaths"))
            "avg_damage" -> if (scoreboardMatches > 0.0) numberText(number(summary, "damage_avg")) else "—"
            "stored_kills" -> integer(number(summary, "kills"))
            "stored_deaths" -> integer(number(summary, "deaths"))
            "stored_assists" -> integer(number(summary, "assists"))
            "mvp_svp" -> {
                val mvp = int(summary, "mvp")
                val svp = int(summary, "svp")
                if (scoreboardMatches > 0.0 && mvp != null && svp != null) "$mvp · $svp" else null
            }
            "mvp_count" -> if (scoreboardMatches > 0.0) integer(number(summary, "mvp")) else "—"
            "svp_count" -> if (scoreboardMatches > 0.0) integer(number(summary, "svp")) else "—"
            "heal_per_round" -> if (extraMatches > 0.0) numberText(number(summary, "healing_per_round")) else "—"
            "taken_per_round" -> if (extraMatches > 0.0) numberText(number(summary, "taken_per_round")) else "—"
            else -> null
        }
        if (!stored.isNullOrBlank() && stored != "—") return stored

        val pageValue = directPageValue()
        return when {
            pageValue == null -> "—"
            id == "total_wld" -> pageValue.replace(" · ", "/")
            else -> pageValue
        }
    }

    private fun formatInteger(value: Double): String =
        NumberFormat.getIntegerInstance(Locale.US).format(value.roundToLong())

    /** Mirrors Statnova's Number.toLocaleString("en-US") for summary values. */
    private fun formatNumber(value: Double): String = NumberFormat.getNumberInstance(Locale.US).apply {
        maximumFractionDigits = 3
        minimumFractionDigits = 0
    }.format(value)
}
