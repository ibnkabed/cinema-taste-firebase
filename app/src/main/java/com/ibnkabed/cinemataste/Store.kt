package com.ibnkabed.cinemataste

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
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

data class Title(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val year: Int? = null,
    val series: Boolean = false,
    val watched: Boolean,
    /** 1..5, only for watched titles. */
    val rating: Int = 0,
    val lenses: Map<Lens, Int> = emptyMap(),
    val genres: List<String> = emptyList(),
    /** What the title is about, for titles on the watchlist (pasted from anywhere). */
    val synopsis: String = "",
    val note: String = "",
    val added: LocalDate = LocalDate.now(),
)

/** What the journal says about the user's taste, computed without any model. */
data class Profile(val genre: Map<String, Double>, val lens: Map<Lens, Double>, val loved: List<Title>, val disliked: List<Title>)

class Store(context: Context) {
    private val file = File(context.filesDir, "taste.json")
    val titles = mutableStateListOf<Title>()

    init { load() }

    val watched get() = titles.filter { it.watched }.sortedByDescending { it.added }
    val watchlist get() = titles.filter { !it.watched }

    fun add(t: Title) { titles.add(t); save() }
    fun update(t: Title) { val i = titles.indexOfFirst { it.id == t.id }; if (i >= 0) titles[i] = t; save() }
    fun remove(t: Title) { titles.removeAll { it.id == t.id }; save() }
    fun clear() { titles.clear(); save() }

    fun profile(): Profile {
        val w = titles.filter { it.watched && it.rating > 0 }
        // Each genre's affinity: the mean rating of watched titles in it, centred on 3 (neutral) and scaled to -1..1.
        val genre = GENRES.associateWith { g -> w.filter { g in it.genres }.map { (it.rating - 3) / 2.0 } }
            .filterValues { it.isNotEmpty() }.mapValues { (_, v) -> v.average() }
        val lens = Lens.entries.associateWith { l -> w.mapNotNull { it.lenses[l] }.map { (it - 3) / 2.0 } }
            .filterValues { it.isNotEmpty() }.mapValues { (_, v) -> v.average() }
        return Profile(genre, lens, w.filter { it.rating >= 4 }.sortedByDescending { it.rating }, w.filter { it.rating <= 2 })
    }

    /** 0..100 fit of a watchlist title from its genres alone: 50 is neutral, unknown genres stay neutral. */
    fun ruleScore(t: Title, p: Profile = profile()): Int {
        val known = t.genres.mapNotNull { p.genre[it] }
        if (known.isEmpty()) return 50
        return (50 + 50 * known.average()).roundToInt().coerceIn(0, 100)
    }

    fun exportJson(): String = toJson().toString(2)
    fun importJson(text: String) { titles.clear(); fromJson(JSONObject(text)); save() }

    private fun toJson() = JSONObject().apply {
        put("version", 1)
        put("titles", JSONArray().apply {
            titles.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id); put("name", t.name); t.year?.let { put("year", it) }; put("series", t.series)
                    put("watched", t.watched); put("rating", t.rating)
                    put("lenses", JSONObject().apply { t.lenses.forEach { (k, v) -> put(k.name, v) } })
                    put("genres", JSONArray(t.genres)); put("synopsis", t.synopsis); put("note", t.note)
                    put("added", t.added.toString())
                })
            }
        })
    }

    private fun fromJson(o: JSONObject) {
        val a = o.optJSONArray("titles") ?: return
        for (i in 0 until a.length()) {
            val t = a.getJSONObject(i)
            val lens = t.optJSONObject("lenses")
            val genres = t.optJSONArray("genres")
            titles.add(Title(
                id = t.optString("id", UUID.randomUUID().toString()), name = t.getString("name"),
                year = if (t.has("year")) t.getInt("year") else null, series = t.optBoolean("series"),
                watched = t.optBoolean("watched"), rating = t.optInt("rating"),
                lenses = Lens.entries.filter { lens?.has(it.name) == true }.associateWith { lens!!.getInt(it.name) },
                genres = (0 until (genres?.length() ?: 0)).map { genres!!.getString(it) },
                synopsis = t.optString("synopsis"), note = t.optString("note"),
                added = runCatching { LocalDate.parse(t.optString("added")) }.getOrDefault(LocalDate.now()),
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
