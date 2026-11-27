package com.ibnkabed.cinemataste

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlin.math.roundToInt

/** The lenses a title is judged by. A user rates only the ones that mattered to them. */
enum class Lens { STORY, CHARACTERS, PACE, ATMOSPHERE, ENDING }

val GENRES = listOf("Drama", "Thriller", "Crime", "Mystery", "Sci-Fi", "Fantasy", "Comedy", "Action",
    "Romance", "Horror", "History", "War", "Documentary", "Animation", "Family", "Biography")

/**
 * Where a title sits, as on the desktop Cinema Taste: «Watchlist» holds candidates being considered, «قائمة المشاهدة»
 * the ones accepted to watch next, «شاهدته» what was watched and rated, and the archive what was set aside.
 */
enum class Shelf { WATCHLIST, QUEUE, WATCHED, ARCHIVE }

data class Title(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val year: Int? = null,
    val series: Boolean = false,
    val shelf: Shelf = Shelf.WATCHLIST,
    /** 1..5, only for watched titles. */
    val rating: Int = 0,
    val lenses: Map<Lens, Int> = emptyMap(),
    val genres: List<String> = emptyList(),
    /** What the title is about (from TMDb or pasted). */
    val synopsis: String = "",
    val note: String = "",
    val added: LocalDate = LocalDate.now(),
    val tmdbId: Int? = null,
    val poster: String = "",
    /** Public rating 0..10 from TMDb, when known. */
    val score: Double? = null,
    /** Series only: seasons released and seasons watched. */
    val seasons: Int = 0,
    val seasonsWatched: Int = 0,
    /** True when the title is in the user's own media library (Jellyfin). */
    val inLibrary: Boolean = false,
    /** The last fit measured by the model: overall and per lens, 0..100. */
    val fit: Int? = null,
    val lensFit: Map<Lens, Int> = emptyMap(),
) {
    val watched get() = shelf == Shelf.WATCHED
    val newSeason get() = series && seasons > seasonsWatched && seasonsWatched > 0
}

/** What the journal says about the user's taste, computed without any model. */
data class Profile(val genre: Map<String, Double>, val lens: Map<Lens, Double>, val loved: List<Title>, val disliked: List<Title>)

data class Settings(val tmdbKey: String = "", val jellyfinUrl: String = "", val jellyfinKey: String = "")

class Store(context: Context) {
    private val file = File(context.filesDir, "taste.json")
    val titles = mutableStateListOf<Title>()
    val settings = mutableStateOf(Settings())

    init { load() }

    fun shelf(s: Shelf) = titles.filter { it.shelf == s }.sortedByDescending { it.added }
    val watched get() = shelf(Shelf.WATCHED)
    val watchlist get() = titles.filter { it.shelf == Shelf.WATCHLIST || it.shelf == Shelf.QUEUE }

    fun add(t: Title) { titles.add(t); save() }
    fun update(t: Title) { val i = titles.indexOfFirst { it.id == t.id }; if (i >= 0) titles[i] = t; save() }
    fun upsert(t: Title) { if (titles.any { it.id == t.id }) update(t) else add(t) }
    fun remove(t: Title) { titles.removeAll { it.id == t.id }; save() }
    fun clear() { titles.clear(); save() }
    fun setSettings(s: Settings) { settings.value = s; save() }
    fun byTmdb(id: Int?, series: Boolean) = id?.let { i -> titles.firstOrNull { it.tmdbId == i && it.series == series } }

    fun profile(): Profile {
        val w = titles.filter { it.watched && it.rating > 0 }
        val genre = GENRES.associateWith { g -> w.filter { g in it.genres }.map { (it.rating - 3) / 2.0 } }
            .filterValues { it.isNotEmpty() }.mapValues { (_, v) -> v.average() }
        val lens = Lens.entries.associateWith { l -> w.mapNotNull { it.lenses[l] }.map { (it - 3) / 2.0 } }
            .filterValues { it.isNotEmpty() }.mapValues { (_, v) -> v.average() }
        return Profile(genre, lens, w.filter { it.rating >= 4 }.sortedByDescending { it.rating }, w.filter { it.rating <= 2 })
    }

    /** 0..100 fit of a title from its genres alone: 50 is neutral, unknown genres stay neutral. */
    fun ruleScore(t: Title, p: Profile = profile()): Int {
        val known = t.genres.mapNotNull { p.genre[it] }
        if (known.isEmpty()) return 50
        return (50 + 50 * known.average()).roundToInt().coerceIn(0, 100)
    }

    fun score(t: Title, p: Profile = profile()) = t.fit ?: ruleScore(t, p)

    fun exportJson(): String = toJson().toString(2)
    fun importJson(text: String) { titles.clear(); fromJson(JSONObject(text)); save() }

    private fun toJson() = JSONObject().apply {
        put("version", 2)
        put("settings", JSONObject().put("tmdbKey", settings.value.tmdbKey).put("jellyfinUrl", settings.value.jellyfinUrl)
            .put("jellyfinKey", settings.value.jellyfinKey))
        put("titles", JSONArray().apply {
            titles.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id); put("name", t.name); t.year?.let { put("year", it) }; put("series", t.series)
                    put("shelf", t.shelf.name); put("rating", t.rating)
                    put("lenses", JSONObject().apply { t.lenses.forEach { (k, v) -> put(k.name, v) } })
                    put("genres", JSONArray(t.genres)); put("synopsis", t.synopsis); put("note", t.note)
                    put("added", t.added.toString()); t.tmdbId?.let { put("tmdbId", it) }; put("poster", t.poster)
                    t.score?.let { put("score", it) }; put("seasons", t.seasons); put("seasonsWatched", t.seasonsWatched)
                    put("inLibrary", t.inLibrary); t.fit?.let { put("fit", it) }
                    put("lensFit", JSONObject().apply { t.lensFit.forEach { (k, v) -> put(k.name, v) } })
                })
            }
        })
    }

    private fun fromJson(o: JSONObject) {
        o.optJSONObject("settings")?.let { s -> settings.value = Settings(s.optString("tmdbKey"), s.optString("jellyfinUrl"), s.optString("jellyfinKey")) }
        val a = o.optJSONArray("titles") ?: return
        for (i in 0 until a.length()) {
            val t = a.getJSONObject(i)
            val lens = t.optJSONObject("lenses")
            val lensFit = t.optJSONObject("lensFit")
            val genres = t.optJSONArray("genres")
            val shelf = runCatching { Shelf.valueOf(t.getString("shelf")) }.getOrElse { if (t.optBoolean("watched")) Shelf.WATCHED else Shelf.WATCHLIST }
            titles.add(Title(
                id = t.optString("id", UUID.randomUUID().toString()), name = t.getString("name"),
                year = if (t.has("year")) t.getInt("year") else null, series = t.optBoolean("series"), shelf = shelf,
                rating = t.optInt("rating"),
                lenses = Lens.entries.filter { lens?.has(it.name) == true }.associateWith { lens!!.getInt(it.name) },
                genres = (0 until (genres?.length() ?: 0)).map { genres!!.getString(it) },
                synopsis = t.optString("synopsis"), note = t.optString("note"),
                added = runCatching { LocalDate.parse(t.optString("added")) }.getOrDefault(LocalDate.now()),
                tmdbId = if (t.has("tmdbId")) t.getInt("tmdbId") else null, poster = t.optString("poster"),
                score = if (t.has("score")) t.getDouble("score") else null, seasons = t.optInt("seasons"),
                seasonsWatched = t.optInt("seasonsWatched"), inLibrary = t.optBoolean("inLibrary"),
                fit = if (t.has("fit")) t.getInt("fit") else null,
                lensFit = Lens.entries.filter { lensFit?.has(it.name) == true }.associateWith { lensFit!!.getInt(it.name) },
            ))
        }
    }

    private fun load() { if (file.exists()) runCatching { fromJson(JSONObject(file.readText())) } }

    private fun save() {
        val tmp = File(file.parentFile, "taste.json.tmp")
        tmp.writeText(toJson().toString())
        tmp.renameTo(file)
    }
}

/** The user's taste in plain lines, given to the model as context. */
fun tasteBrief(p: Profile): String = buildString {
    if (p.loved.isNotEmpty()) appendLine("Loved: " + p.loved.take(12).joinToString("; ") { t ->
        "${t.name}${t.year?.let { " ($it)" } ?: ""} ${t.rating}/5" + (if (t.note.isNotBlank()) " — ${t.note}" else "") })
    if (p.disliked.isNotEmpty()) appendLine("Disliked: " + p.disliked.take(8).joinToString("; ") { t ->
        "${t.name} ${t.rating}/5" + (if (t.note.isNotBlank()) " — ${t.note}" else "") })
    if (p.genre.isNotEmpty()) appendLine("Genre affinity (-1..1): " + p.genre.entries.sortedByDescending { it.value }
        .joinToString(", ") { "${it.key} ${"%.1f".format(it.value)}" })
    if (p.lens.isNotEmpty()) appendLine("What matters (-1..1): " + p.lens.entries.sortedByDescending { it.value }
        .joinToString(", ") { "${it.key.name.lowercase()} ${"%.1f".format(it.value)}" })
}.trim()
