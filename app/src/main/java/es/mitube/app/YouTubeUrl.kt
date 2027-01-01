package es.mitube.app

import android.net.Uri

fun extractYouTubeId(url: String): String? {
    return try {
        val uri = Uri.parse(url)
        val host = uri.host?.lowercase() ?: return null

        if (
            host != "youtube.com" &&
            host != "www.youtube.com" &&
            host != "m.youtube.com" &&
            host != "youtu.be" &&
            host != "www.youtu.be"
        ) return null

        when {
            host == "youtu.be" || host == "www.youtu.be" ->
                uri.lastPathSegment

            uri.path == "/watch" ->
                uri.getQueryParameter("v")

            uri.path?.startsWith("/shorts/") == true ->
                uri.pathSegments.getOrNull(1)

            uri.path?.startsWith("/embed/") == true ->
                uri.pathSegments.getOrNull(1)

            uri.path?.startsWith("/live/") == true ->
                uri.pathSegments.getOrNull(1)

            else -> null
        }
    } catch (e: Exception) {
        null
    }
}

/** Clave de biblioteca para una URL introducida por el usuario. Ver FavoriteEntity. */
fun mediaKeyFor(candidate: String): String =
    extractYouTubeId(candidate)?.let { "yt:$it" } ?: candidate
