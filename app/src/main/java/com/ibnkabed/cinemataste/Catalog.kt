package com.ibnkabed.cinemataste

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Film and series data from TMDb with the user's own free API key (Settings), so no key ships inside the app.
 * And an optional link to the user's own Jellyfin server, to mark titles already in their library («مكتبتي»).
 */
object Catalog {
    private const val API = "https://api.themoviedb.org/3"
    const val IMG = "https://image.tmdb.org/t/p/w342"

    private val GENRE_IDS = mapOf(
        28 to "Action", 10759 to "Action", 16 to "Animation", 35 to "Comedy", 80 to "Crime", 99 to "Documentary", 18 to "Drama",
        10751 to "Family", 14 to "Fantasy", 10765 to "Sci-Fi", 36 to "History", 27 to "Horror", 9648 to "Mystery",
        10749 to "Romance", 878 to "Sci-Fi", 53 to "Thriller", 10752 to "War", 10768 to "War",
    )

    private suspend fun get(url: String, headers: Map<String, String> = emptyMap()): String = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 20000
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        val code = c.responseCode
        val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
        if (code !in 200..299) throw IllegalStateException("HTTP $code")
        body
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun lang(ar: Boolean) = if (ar) "ar" else "en-US"

    private fun toTitle(o: JSONObject, forceSeries: Boolean? = null): Title? {
        val type = o.optString("media_type")
        val series = forceSeries ?: (type == "tv")
        if (forceSeries == null && type != "tv" && type != "movie") return null
        val name = o.optString(if (series) "name" else "title").ifBlank { o.optString("original_title") }
        val date = o.optString(if (series) "first_air_date" else "release_date")
        val ids = o.optJSONArray("genre_ids") ?: JSONArray()
        return Title(
            name = name, year = date.take(4).toIntOrNull(), series = series, tmdbId = o.optInt("id"),
            synopsis = o.optString("overview"), poster = o.optString("poster_path").takeIf { it.isNotBlank() && it != "null" }?.let { IMG + it } ?: "",
            score = o.optDouble("vote_average").takeIf { !it.isNaN() && it > 0 },
            genres = (0 until ids.length()).mapNotNull { GENRE_IDS[ids.getInt(it)] }.distinct(),
        )
    }

    suspend fun search(key: String, query: String, ar: Boolean): List<Title> {
        val j = JSONObject(get("$API/search/multi?api_key=${enc(key)}&language=${lang(ar)}&query=${enc(query)}"))
        val r = j.getJSONArray("results")
        return (0 until r.length()).mapNotNull { toTitle(r.getJSONObject(it)) }.take(20)
    }

    /** Details: genres by name and, for a series, the number of seasons released. */
    suspend fun details(key: String, t: Title, ar: Boolean): Title {
        val id = t.tmdbId ?: return t
        val j = JSONObject(get("$API/${if (t.series) "tv" else "movie"}/$id?api_key=${enc(key)}&language=${lang(ar)}"))
        val g = j.optJSONArray("genres") ?: JSONArray()
        val genres = (0 until g.length()).mapNotNull { GENRE_IDS[g.getJSONObject(it).optInt("id")] }.distinct()
        return t.copy(genres = genres.ifEmpty { t.genres }, synopsis = j.optString("overview").ifBlank { t.synopsis },
            seasons = if (t.series) j.optInt("number_of_seasons") else 0)
    }

    /** «الأعمال الجديدة»: this week's trending films and series. */
    suspend fun trending(key: String, ar: Boolean): List<Title> {
        val r = JSONObject(get("$API/trending/all/week?api_key=${enc(key)}&language=${lang(ar)}")).getJSONArray("results")
        return (0 until r.length()).mapNotNull { toTitle(r.getJSONObject(it)) }
    }

    /** TMDb ids of the films and series in the user's Jellyfin library. */
    suspend fun jellyfinTmdbIds(url: String, key: String): Set<Int> {
        val base = url.trimEnd('/')
        val j = JSONObject(get("$base/Items?Recursive=true&IncludeItemTypes=Movie,Series&Fields=ProviderIds", mapOf("X-Emby-Token" to key)))
        val items = j.optJSONArray("Items") ?: JSONArray()
        return (0 until items.length()).mapNotNull { items.getJSONObject(it).optJSONObject("ProviderIds")?.optString("Tmdb")?.toIntOrNull() }.toSet()
    }
}
