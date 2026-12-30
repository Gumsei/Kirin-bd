package com.raman.coverflix.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate

/** Language / genre collections that power the "See all" pages and the browse chips. */
object Feeds {
    class Lang(val name: String, val code: String, val blurb: String)

    val languages = listOf(
        Lang("Bollywood", "hi", "Hindi movies & series"),
        Lang("Telugu", "te", "Tollywood movies & series"),
        Lang("Tamil", "ta", "Kollywood movies & series"),
        Lang("Malayalam", "ml", "Mollywood movies & series"),
        Lang("Kannada", "kn", "Sandalwood movies & series"),
        Lang("Punjabi", "pa", "Punjabi movies & series"),
        Lang("Korean", "ko", "K-dramas & Korean cinema"),
        Lang("Japanese", "ja", "Japanese movies & series"),
        Lang("Spanish", "es", "Spanish-language movies & series"),
        Lang("French", "fr", "French movies & series"),
        Lang("Turkish", "tr", "Turkish dramas & movies")
    )
    private val south = listOf("te", "ta", "ml", "kn")

    val movieGenres = listOf(
        "Action" to 28, "Adventure" to 12, "Animation" to 16, "Comedy" to 35, "Crime" to 80, "Documentary" to 99,
        "Drama" to 18, "Family" to 10751, "Fantasy" to 14, "Horror" to 27, "Mystery" to 9648, "Romance" to 10749,
        "Sci-Fi" to 878, "Thriller" to 53, "War" to 10752
    )

    private fun discover(k: String, media: String, extra: String, kind: Kind): suspend (Int) -> List<Title> =
        { p -> Tmdb.list(k, "/discover/$media?include_adult=${AdultGate.tmdbFlag}$extra&page=$p", forced = kind) }

    private fun <T> interleave(lists: List<List<T>>): List<T> = buildList {
        val max = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) lists.forEach { l -> l.getOrNull(i)?.let { add(it) } }
    }

    fun language(k: String, l: Lang) = MediaCollection(
        "lang:${l.code}", l.name, l.blurb, listOf(
            CollectionTab("Movies", discover(k, "movie", "&sort_by=popularity.desc&with_original_language=${l.code}", Kind.MOVIE)),
            CollectionTab("Series", discover(k, "tv", "&sort_by=popularity.desc&with_original_language=${l.code}", Kind.SERIES)),
            CollectionTab("Top rated", discover(k, "movie", "&sort_by=vote_average.desc&with_original_language=${l.code}&vote_count.gte=5", Kind.MOVIE)),
            CollectionTab(
                "Latest",
                discover(k, "movie", "&sort_by=primary_release_date.desc&with_original_language=${l.code}&primary_release_date.lte=${LocalDate.now()}", Kind.MOVIE)
            )
        )
    )

    private suspend fun southPage(k: String, sort: String, votes: Int, page: Int): List<Title> = coroutineScope {
        interleave(south.map { c ->
            async { softLoad { discover(k, "movie", "&sort_by=$sort&with_original_language=$c&vote_count.gte=$votes", Kind.MOVIE)(page) } }
        }.awaitAll()).distinctBy { it.id }
    }

    fun southIndian(k: String) = MediaCollection(
        "lang:south", "South Indian", "Telugu • Tamil • Malayalam • Kannada", listOf(
            CollectionTab("Popular") { p -> southPage(k, "popularity.desc", 0, p) },
            CollectionTab("Top rated") { p -> southPage(k, "vote_average.desc", 5, p) }
        )
    )

    fun movieGenre(k: String, name: String, id: Int) = MediaCollection(
        "genre:$id", name, "$name movies", listOf(
            CollectionTab("Popular", discover(k, "movie", "&sort_by=popularity.desc&with_genres=$id&vote_count.gte=50", Kind.MOVIE)),
            CollectionTab("Top rated", discover(k, "movie", "&sort_by=vote_average.desc&with_genres=$id&vote_count.gte=500", Kind.MOVIE)),
            CollectionTab(
                "Latest",
                discover(k, "movie", "&sort_by=primary_release_date.desc&with_genres=$id&vote_count.gte=20&primary_release_date.lte=${LocalDate.now()}", Kind.MOVIE)
            )
        )
    )

    fun tmdb(k: String, id: String, title: String, subtitle: String, path: String, query: String = "", kind: Kind? = null) =
        MediaCollection(id, title, subtitle, listOf(CollectionTab("All") { p -> Tmdb.list(k, path, "$query&page=$p", kind) }))

    class AnimeGenre(val name: String, val blurb: String, val genres: List<String> = emptyList(), val tags: List<String> = emptyList())

    val animeGenres = listOf(
        AnimeGenre("Shonen", "Battles, rivals and big friendships", tags = listOf("Shounen")),
        AnimeGenre("Rom-Com", "Romance with plenty of laughs", genres = listOf("Romance", "Comedy")),
        AnimeGenre("Isekai", "Reborn in another world", tags = listOf("Isekai")),
        AnimeGenre("Action", "Fights, chases and spectacle", genres = listOf("Action")),
        AnimeGenre("Slice of Life", "Calm, cosy and relatable", genres = listOf("Slice of Life")),
        AnimeGenre("Sports", "Underdogs, teams and rivalries", genres = listOf("Sports")),
        AnimeGenre("Fantasy", "Magic, quests and kingdoms", genres = listOf("Fantasy")),
        AnimeGenre("Psychological", "Mind games and mystery", genres = listOf("Psychological")),
        AnimeGenre("Mecha", "Giant robots", genres = listOf("Mecha")),
        AnimeGenre("Horror", "Dark and unsettling", genres = listOf("Horror")),
        AnimeGenre("Supernatural", "Spirits, powers and the unknown", genres = listOf("Supernatural")),
        AnimeGenre("Shojo", "Romance and heart", tags = listOf("Shoujo")),
        AnimeGenre("Seinen", "Mature, darker stories", tags = listOf("Seinen")),
        AnimeGenre("Mystery", "Whodunits and twists", genres = listOf("Mystery")),
        AnimeGenre("Sci-Fi", "Space, tech and the future", genres = listOf("Sci-Fi")),
        AnimeGenre("Comedy", "Pure fun", genres = listOf("Comedy")),
        AnimeGenre("Drama", "Emotional stories", genres = listOf("Drama"))
    )

    fun anime(g: AnimeGenre) = MediaCollection(
        "anime:${g.name}", g.name, g.blurb, listOf(
            CollectionTab("Popular") { p -> AniList.browse(sort = "POPULARITY_DESC", genres = g.genres, tags = g.tags, page = p) },
            CollectionTab("Trending") { p -> AniList.browse(sort = "TRENDING_DESC", genres = g.genres, tags = g.tags, page = p) },
            CollectionTab("Top rated") { p -> AniList.browse(sort = "SCORE_DESC", genres = g.genres, tags = g.tags, page = p) },
            CollectionTab("Airing") { p -> AniList.browse(sort = "POPULARITY_DESC", status = "RELEASING", genres = g.genres, tags = g.tags, page = p) }
        )
    )

    private fun animeList(
        id: String, title: String, sub: String, sort: String,
        season: Pair<String, Int>? = null, status: String? = null, format: String? = null
    ) = MediaCollection(id, title, sub, listOf(CollectionTab("All") { p ->
        AniList.browse(sort = sort, season = season?.first, year = season?.second, status = status, format = format, page = p)
    }))

    class AnimeRow(val name: String, val style: RowStyle, val collection: MediaCollection)

    fun animeRows(): List<AnimeRow> {
        val now = AniList.season(0)
        val next = AniList.season(1)
        fun g(n: String) = anime(animeGenres.first { it.name == n })
        return listOf(
            AnimeRow("Trending now", RowStyle.LANDSCAPE, animeList("a:trend", "Trending now", "What everyone is watching", "TRENDING_DESC")),
            AnimeRow("Airing this season", RowStyle.POSTER, animeList("a:season", "Airing this season", "Currently on air", "POPULARITY_DESC", now)),
            AnimeRow("Shonen", RowStyle.LANDSCAPE, g("Shonen")),
            AnimeRow("Rom-Com", RowStyle.POSTER, g("Rom-Com")),
            AnimeRow("Top 10 anime", RowStyle.TOP10, animeList("a:top", "Top rated", "Highest scored of all time", "SCORE_DESC")),
            AnimeRow("Isekai", RowStyle.LANDSCAPE, g("Isekai")),
            AnimeRow("Action", RowStyle.POSTER, g("Action")),
            AnimeRow("Slice of Life", RowStyle.POSTER, g("Slice of Life")),
            AnimeRow("Sports", RowStyle.LANDSCAPE, g("Sports")),
            AnimeRow("Fantasy", RowStyle.POSTER, g("Fantasy")),
            AnimeRow("Psychological", RowStyle.POSTER, g("Psychological")),
            AnimeRow("Coming soon", RowStyle.LANDSCAPE, animeList("a:soon", "Coming soon", "Upcoming anime", "POPULARITY_DESC", next, "NOT_YET_RELEASED")),
            AnimeRow("Mecha", RowStyle.POSTER, g("Mecha")),
            AnimeRow("Horror", RowStyle.POSTER, g("Horror")),
            AnimeRow("Anime movies", RowStyle.POSTER, animeList("a:movies", "Anime movies", "Feature films", "POPULARITY_DESC", format = "MOVIE"))
        )
    }
}
