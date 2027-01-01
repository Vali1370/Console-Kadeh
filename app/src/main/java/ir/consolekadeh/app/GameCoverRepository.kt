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
    private const val MAX_COVER_BYTES = 10L * 1024L * 1024L

    suspend fun search(title: String, console: String): List<CoverCandidate> = withContext(Dispatchers.IO) {
        val searchText = "$title $console video game cover".trim()
        val query = URLEncoder.encode(searchText, "UTF-8")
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

    fun findLikelyMatch(title: String, candidates: List<CoverCandidate>): CoverCandidate? {
        fun normalize(value: String): String = value.lowercase()
            .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
            .replace(Regex("[^\\p{L}\\p{N}]"), "")
        val wanted = normalize(title)
        if (wanted.length < 4) return null
        return candidates.firstOrNull { candidate ->
            val found = normalize(candidate.title)
            found.length >= 5 && (found.contains(wanted) || wanted.contains(found))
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
            val type = connection.contentType.orEmpty().substringBefore(';').trim().lowercase()
            if (!type.startsWith("image/")) error("پاسخ سرور تصویر معتبر نیست.")
            val declaredLength = connection.contentLengthLong
            if (declaredLength > MAX_COVER_BYTES) error("حجم تصویر بیش از ۱۰ مگابایت است.")
            val directory = File(context.filesDir, "game_covers").apply { mkdirs() }
            val safeName = candidate.imageUrl.hashCode().toUInt().toString(16) + ".img"
            val destination = File(directory, safeName)
            val temporary = File(directory, safeName + ".part")
            try {
                connection.inputStream.use { input ->
                    temporary.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_COVER_BYTES) error("حجم تصویر بیش از ۱۰ مگابایت است.")
                            output.write(buffer, 0, count)
                        }
                    }
                }
                if (!temporary.renameTo(destination)) {
                    temporary.copyTo(destination, overwrite = true)
                    temporary.delete()
                }
            } catch (error: Exception) {
                temporary.delete()
                throw error
            }
            Uri.fromFile(destination).toString()
        } finally {
            connection.disconnect()
        }
    }
}