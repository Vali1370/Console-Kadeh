package ir.consolekadeh.app

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class CoverCandidate(val title: String, val imageUrl: String)

object GameCoverRepository {
    suspend fun search(title: String): List<CoverCandidate> = withContext(Dispatchers.IO) {
        val query = URLEncoder.encode(title, "UTF-8")
        val endpoint = "https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=$query&gsrlimit=8&prop=pageimages&piprop=thumbnail&pithumbsize=600&format=json"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 12000
            setRequestProperty("User-Agent", "ConsoleKadehAndroid/1.0 (game-library cover lookup)")
        }
        try {
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return@withContext emptyList()
            val result = mutableListOf<CoverCandidate>()
            val keys = pages.keys()
            while (keys.hasNext()) {
                val page = pages.optJSONObject(keys.next()) ?: continue
                val image = page.optJSONObject("thumbnail")?.optString("source").orEmpty()
                val pageTitle = page.optString("title").orEmpty()
                if (image.startsWith("https://") && pageTitle.isNotBlank()) {
                    result += CoverCandidate(pageTitle, image)
                }
            }
            result
        } finally {
            connection.disconnect()
        }
    }

    suspend fun download(context: Context, candidate: CoverCandidate): String = withContext(Dispatchers.IO) {
        val connection = (URL(candidate.imageUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("User-Agent", "ConsoleKadehAndroid/1.0")
        }
        try {
            val type = connection.contentType.orEmpty()
            if (!type.startsWith("image/")) error("پاسخ سرور تصویر معتبر نیست.")
            val directory = File(context.filesDir, "game_covers").apply { mkdirs() }
            val safeName = candidate.imageUrl.hashCode().toUInt().toString(16) + ".img"
            val destination = File(directory, safeName)
            connection.inputStream.use { input ->
                destination.outputStream().use { output -> input.copyTo(output) }
            }
            Uri.fromFile(destination).toString()
        } finally {
            connection.disconnect()
        }
    }
}
