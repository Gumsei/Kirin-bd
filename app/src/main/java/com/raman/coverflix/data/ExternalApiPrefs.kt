
package com.raman.coverflix.data

import android.content.Context
import android.net.Uri

object ExternalApiPrefs {
    const val DEFAULT_MOVIE_TEMPLATE = "https://bingeapi.st/embed/movie/{id}"
    const val DEFAULT_TV_TEMPLATE = "https://bingeapi.st/embed/tv/{id}/{season}/{episode}"

    private const val PREFS = "reikai_external_api"
    private const val ENABLED = "enabled"
    private const val MOVIE = "movie_template"
    private const val TV = "tv_template"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(ENABLED, enabled).apply()
    }

    fun movieTemplate(context: Context): String =
        prefs(context).getString(MOVIE, DEFAULT_MOVIE_TEMPLATE) ?: DEFAULT_MOVIE_TEMPLATE

    fun tvTemplate(context: Context): String =
        prefs(context).getString(TV, DEFAULT_TV_TEMPLATE) ?: DEFAULT_TV_TEMPLATE

    fun saveTemplates(context: Context, movie: String, tv: String): Boolean {
        val m = movie.trim()
        val s = tv.trim()

        if (!validTemplate(m, setOf("{id}")) ||
            !validTemplate(s, setOf("{id}", "{season}", "{episode}"))
        ) return false

        prefs(context).edit()
            .putString(MOVIE, m)
            .putString(TV, s)
            .apply()

        return true
    }

    fun restoreDefaults(context: Context) {
        prefs(context).edit()
            .putString(MOVIE, DEFAULT_MOVIE_TEMPLATE)
            .putString(TV, DEFAULT_TV_TEMPLATE)
            .apply()
    }

    fun movieUrl(context: Context, id: String): String? {
        if (!validId(id)) return null
        return safeUrl(movieTemplate(context).replace("{id}", id))
    }

    fun tvUrl(context: Context, id: String, season: Int, episode: Int): String? {
        if (!validId(id) || season < 1 || episode < 1) return null

        val url = tvTemplate(context)
            .replace("{id}", id)
            .replace("{season}", season.toString())
            .replace("{episode}", episode.toString())

        return safeUrl(url)
    }

    private fun validId(id: String): Boolean =
        id.matches(Regex("(?:[0-9]{1,12}|tt[0-9]{5,12})"))

    private fun validTemplate(value: String, required: Set<String>): Boolean {
        if (value.isBlank() || required.any { it !in value }) return false

        if (value.contains('{') &&
            Regex("\\{[^}]+}").findAll(value).any {
                it.value !in setOf("{id}", "{season}", "{episode}")
            }
        ) return false

        return value.startsWith("https://", ignoreCase = true)
    }

    private fun safeUrl(value: String): String? =
        runCatching {
            Uri.parse(value)
                .takeIf { it.scheme == "https" && !it.host.isNullOrBlank() }
                ?.toString()
        }.getOrNull()
}
