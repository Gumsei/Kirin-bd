package com.raman.coverflix.data

import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class Kind { MOVIE, SERIES, ANIME, FREE }

data class Title(
    val id: String,
    val kind: Kind,
    val name: String,
    val overview: String = "",
    val poster: String? = null,
    val backdrop: String? = null,
    val year: String = "",
    val rating: Double = 0.0,
    val extra: String = "",
    /** Base URL of the addon this title came from (empty for TMDB / Jikan / Archive). */
    val src: String = "",
    val type: String = "",
    /** "Completed", "Ongoing", "Upcoming", "Released" or "Canceled" when known. */
    val status: String = "",
    /** ISO date (yyyy-MM-dd) of the release / first air date when known. */
    val released: String = "",
    /** MyAnimeList id when known (anime only), used to sync with MAL. */
    val malId: String = "",
    /** Episode count when known (anime only). 0 = unknown / still airing. */
    val episodes: Int = 0,
    /** Original language of the content (ISO code such as "ja", "ko", "en") when known. Anime without one counts as Japanese. */
    val origLang: String = ""
) {
    /** Language the content was made in: what the audio picker marks "(Original)". */
    val originalLang: String get() = origLang.ifBlank { if (kind == Kind.ANIME) "ja" else "" }
    val isUpcoming: Boolean get() = status == "Upcoming" || (released.length >= 10 && released.take(10) > LocalDate.now().toString())
    val isNew: Boolean
        get() = released.length >= 10 && !isUpcoming &&
            runCatching { ChronoUnit.DAYS.between(LocalDate.parse(released.take(10)), LocalDate.now()) in 0..45 }.getOrDefault(false)

    val key: String get() = if (src.isEmpty()) "${kind.name}:$id" else "${kind.name}:$src:$id"

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("kind", kind.name).put("name", name).put("overview", overview)
        .put("poster", poster ?: JSONObject.NULL).put("backdrop", backdrop ?: JSONObject.NULL)
        .put("year", year).put("rating", rating).put("extra", extra)
        .put("src", src).put("type", type).put("status", status).put("released", released)
        .put("malId", malId).put("episodes", episodes).put("origLang", origLang)

    companion object {
        fun fromJson(o: JSONObject) = Title(
            id = o.getString("id"),
            kind = Kind.valueOf(o.getString("kind")),
            name = o.getString("name"),
            overview = o.optString("overview"),
            poster = o.str("poster"),
            backdrop = o.str("backdrop"),
            year = o.optString("year"),
            rating = o.optDouble("rating", 0.0),
            extra = o.optString("extra"),
            src = o.optString("src"),
            type = o.optString("type"),
            status = o.optString("status"),
            released = o.optString("released"),
            malId = o.optString("malId"),
            episodes = o.optInt("episodes"),
            origLang = o.optString("origLang")
        )
    }
}

/** [id] is the TMDB person id when known (blank for addon-supplied cast: the person page then looks the name up). */
data class CastMember(val name: String, val photo: String? = null, val role: String = "", val id: String = "") {
    val ref: PersonRef get() = if (id.isNotBlank()) PersonRef(PersonRef.TMDB, id, name, photo) else PersonRef(PersonRef.TMDB_NAME, "", name, photo)
}

/** Someone with a page in the app: a TMDB person (actor, director…) or an AniList staff member (voice actor, director…). */
data class PersonRef(val source: String, val id: String, val name: String, val photo: String? = null) {
    companion object { const val TMDB = "tmdb"; const val TMDB_NAME = "tmdb-name"; const val ANILIST = "anilist" }
}

/** An anime character with the voice actors AniList lists for them (Japanese and English). */
data class AnimeCharacter(
    val id: String, val name: String, val image: String?, val role: String,
    val voiceJa: PersonRef? = null, val voiceEn: PersonRef? = null
)

data class AnimeCredits(val characters: List<AnimeCharacter> = emptyList(), val directors: List<PersonRef> = emptyList())

/** One title on a person's page; [note] is the character played / voiced or the job done. */
data class PersonCredit(val title: Title, val note: String = "")

data class PersonPage(
    val name: String, val photo: String?, val subtitle: String, val bio: String,
    val facts: List<Pair<String, String>>,
    /** Section title → credits, e.g. "Acting", "Directing", "Voice roles". */
    val sections: List<Pair<String, List<PersonCredit>>>
)

data class Provider(val name: String, val url: String?)

data class Detail(
    val genres: List<String> = emptyList(),
    val tagline: String = "",
    val trailerUrl: String? = null,
    val providers: List<Provider> = emptyList(),
    val cast: List<CastMember> = emptyList(),
    /** Directors (movies) or creators (series), shown under the Download button. */
    val directors: List<CastMember> = emptyList(),
    val directorLabel: String = "Directed by",
    val runtime: String = "",
    val imdbId: String? = null,
    val seasonCount: Int = 0,
    val status: String = "",
    val similar: List<Title> = emptyList(),
    /** Every trailer / teaser / clip (YouTube). */
    val videos: List<Video> = emptyList(),
    /** Related anime as (relation label, title). */
    val relations: List<Pair<String, Title>> = emptyList(),
    /** Label → value rows for the clean "Details" card at the bottom of the page. */
    val info: List<Pair<String, String>> = emptyList()
)

/** A YouTube video attached to a title. [type] is "Trailer", "Teaser", "Clip"… */
data class Video(val name: String, val ytId: String, val type: String = "Trailer") {
    val thumbnail: String get() = "https://img.youtube.com/vi/$ytId/hqdefault.jpg"
    val url: String get() = "https://www.youtube.com/watch?v=$ytId"
}

data class Episode(
    val videoId: String, val season: Int, val number: Int, val title: String,
    /** Episode still (16:9) when the catalogue has one. */
    val still: String? = null,
    val overview: String? = null,
    /** ISO date (yyyy-MM-dd) when known. */
    val airDate: String? = null,
    /** Minutes, 0 = unknown. */
    val runtime: Int = 0
)

/**
 * One playable result from an addon. [headers] are request headers the addon asks us to send (Stremio proxyHeaders);
 * [external] means the link isn't a direct video (open it in the browser / YouTube instead).
 */
data class SubtitleTrack(val url: String, val lang: String, val label: String = lang)

data class Stream(
    val addon: String, val name: String, val title: String, val url: String,
    val headers: Map<String, String> = emptyMap(), val external: Boolean = false,
    val subtitles: List<SubtitleTrack> = emptyList(),
    /** Vertical resolution (2160, 1080, 720…), 0 when unknown. Used to sort the list. */
    val quality: Int = 0,
    /** Torrent results: [url] is then the magnet link and the file inside the torrent to play (null = largest video). */
    val torrent: Boolean = false, val fileIdx: Int? = null
)

/** What is being played, so the player can save/restore the position. */
data class PlayCtx(
    val title: Title, val videoId: String, val label: String, val headers: Map<String, String> = emptyMap(),
    /** Anime episode number within the title (0 = unknown / not an anime episode); used for list sync. */
    val episode: Int = 0,
    /** Subtitle tracks that came with the stream or from subtitle addons. */
    val subtitles: List<SubtitleTrack> = emptyList(),
    /** Torrent playback only: which file of the torrent to stream (null = the largest video). */
    val fileIdx: Int? = null,
    /** "movie", "series" or "anime": lets the player re-query the sources so you can switch stream mid-playback. Blank = no switching. */
    val streamType: String = "",
    /** Which source (addon / CloudStream plugin) the stream being played came from: health tracking and the loading screen. */
    val source: String = "",
    /** Next-best streams, in order. If the current one can't start or keeps stalling, playback moves on to these. */
    val alternates: List<Stream> = emptyList(),
    /** Audio language code the viewer chose (see [StreamLang]); blank = any. */
    val language: String = "",
    /** The url is a website player page (External API), shown in a WebView instead of ExoPlayer. */
    val embed: Boolean = false
)

/** Saved playback position ("Continue watching"). */
data class Progress(
    val title: Title, val videoId: String, val label: String,
    val url: String, val pos: Long, val dur: Long, val updated: Long, val episode: Int = 0
) {
    val fraction: Float get() = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    val id: String get() = "${title.key}|$videoId"
}

enum class RowStyle { POSTER, LANDSCAPE, TOP10, HERO }

/** Null for missing keys, JSON null and blank strings. */
fun JSONObject.str(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

fun statusLabel(raw: String?): String = when (raw?.trim()?.lowercase()) {
    "ended", "finished airing", "completed", "finished" -> "Completed"
    "returning series", "currently airing", "ongoing", "releasing" -> "Ongoing"
    "released" -> "Released"
    "canceled", "cancelled" -> "Canceled"
    "in production", "planned", "post production", "not yet aired", "upcoming", "rumored", "not_yet_released" -> "Upcoming"
    else -> ""
}

fun kindLabel(k: Kind) = when (k) {
    Kind.MOVIE -> "Movie"
    Kind.SERIES -> "Series"
    Kind.ANIME -> "Anime"
    Kind.FREE -> "Free film"
}

/** One page-able list ("Bollywood", "Shonen"...). Tabs are sort/format variations shown as chips on the page. */
class CollectionTab(val label: String, val load: suspend (page: Int) -> List<Title>)

class MediaCollection(val id: String, val title: String, val subtitle: String, val tabs: List<CollectionTab>)

/** One list status shared by both services. */
enum class ListStatus(val label: String, val ani: String, val mal: String) {
    WATCHING("Watching", "CURRENT", "watching"),
    REWATCHING("Rewatching", "REPEATING", "watching"), // MAL has no such status: it is "watching" + is_rewatching
    PLANNING("Plan to watch", "PLANNING", "plan_to_watch"),
    COMPLETED("Completed", "COMPLETED", "completed"),
    PAUSED("On hold", "PAUSED", "on_hold"),
    DROPPED("Dropped", "DROPPED", "dropped");

    companion object {
        fun fromAni(s: String?) = when (s) {
            "CURRENT" -> WATCHING
            "REPEATING" -> REWATCHING
            "COMPLETED" -> COMPLETED
            "PAUSED" -> PAUSED
            "DROPPED" -> DROPPED
            else -> PLANNING
        }

        fun fromMal(s: String?, rewatching: Boolean = false) = when {
            rewatching -> REWATCHING
            else -> entries.firstOrNull { it != REWATCHING && it.mal == s } ?: PLANNING
        }
    }
}

/** A connected AniList / MyAnimeList account. [service] is "anilist" or "mal". */
data class TrackerAccount(
    val service: String, val token: String, val refresh: String, val expires: Long,
    val userId: String, val name: String, val avatar: String?,
    /** True once the provider rejected the session (revoked / expired): the user has to reconnect. */
    val expired: Boolean = false
)

/** One anime on the user's list. [score] is 0..10 (0 = not scored). */
data class TrackEntry(
    val title: Title, val status: ListStatus, val progress: Int, val score: Double, val updated: Long,
    val fromAni: Boolean = false, val fromMal: Boolean = false, val favourite: Boolean = false
) {
    val total: Int get() = title.episodes
    val fraction: Float get() = if (total > 0) (progress.toFloat() / total).coerceIn(0f, 1f) else 0f

    fun toJson(): JSONObject = JSONObject().put("title", title.toJson()).put("status", status.name)
        .put("progress", progress).put("score", score).put("updated", updated)
        .put("fromAni", fromAni).put("fromMal", fromMal).put("favourite", favourite)

    companion object {
        fun fromJson(o: JSONObject) = TrackEntry(
            Title.fromJson(o.getJSONObject("title")),
            ListStatus.entries.firstOrNull { it.name == o.optString("status") } ?: ListStatus.PLANNING,
            o.optInt("progress"), o.optDouble("score", 0.0), o.optLong("updated"),
            o.optBoolean("fromAni"), o.optBoolean("fromMal"), o.optBoolean("favourite")
        )
    }
}

class TrackResult(val ok: Boolean, val message: String)

/**
 * One change waiting to be written to a service (queued so it survives being offline / the app being killed).
 * [kind] is [SyncOp.SAVE], [SyncOp.REMOVE] or [SyncOp.FAVOURITE]; [key] is the library key of the anime.
 */
data class SyncOp(
    val service: String, val kind: String, val key: String, val aniId: String, val malId: String,
    val status: ListStatus, val progress: Int, val score: Double, val favourite: Boolean,
    val ts: Long, val tries: Int = 0, val error: String = "", val name: String = ""
) {
    /** One slot per (service, anime, list-vs-favourite): a newer change replaces an older one instead of stacking. */
    val slot: String get() = "$service|$key|${if (kind == FAVOURITE) "fav" else "list"}"

    fun toJson(): JSONObject = JSONObject().put("service", service).put("kind", kind).put("key", key)
        .put("aniId", aniId).put("malId", malId).put("status", status.name).put("progress", progress)
        .put("score", score).put("fav", favourite).put("ts", ts).put("tries", tries).put("error", error).put("name", name)

    companion object {
        const val SAVE = "save"
        const val REMOVE = "remove"
        const val FAVOURITE = "fav"

        fun fromJson(o: JSONObject) = SyncOp(
            o.getString("service"), o.getString("kind"), o.getString("key"), o.optString("aniId"), o.optString("malId"),
            ListStatus.entries.firstOrNull { it.name == o.optString("status") } ?: ListStatus.PLANNING,
            o.optInt("progress"), o.optDouble("score", 0.0), o.optBoolean("fav"), o.optLong("ts"),
            o.optInt("tries"), o.optString("error"), o.optString("name")
        )
    }
}

data class CsPlugin(
    val name: String, val internalName: String, val url: String, val version: Int, val description: String,
    val authors: List<String>, val language: String, val types: List<String>, val icon: String?, val size: Long, val working: Boolean
)

/** A CloudStream repository (repo.json + its plugin lists). */
data class CsRepo(val url: String, val name: String, val description: String, val pluginLists: List<String>)
