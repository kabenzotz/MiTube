package es.mitube.app

import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class YouTubeResult(
    val videoId: String,
    val title: String,
    val channel: String
)

/** Búsqueda con la API oficial YouTube Data API v3 (necesita una clave gratuita). */
object YouTubeSearch {

    suspend fun search(query: String, apiKey: String): List<YouTubeResult> =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank()) {
                throw IllegalStateException("Falta la clave YOUTUBE_API_KEY en el build")
            }
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = URL(
                "https://www.googleapis.com/youtube/v3/search" +
                    "?part=snippet&type=video&maxResults=20&q=$encoded&key=$apiKey"
            )
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code al buscar en YouTube")
                }
                val items = JSONObject(body).getJSONArray("items")
                List(items.length()) { i ->
                    val item = items.getJSONObject(i)
                    val snippet = item.getJSONObject("snippet")
                    YouTubeResult(
                        videoId = item.getJSONObject("id").getString("videoId"),
                        title = Html.fromHtml(
                            snippet.getString("title"),
                            Html.FROM_HTML_MODE_LEGACY
                        ).toString(),
                        channel = snippet.getString("channelTitle")
                    )
                }
            } finally {
                conn.disconnect()
            }
        }
}
