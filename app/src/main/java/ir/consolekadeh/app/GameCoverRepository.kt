package ir.consolekadeh.app

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

data class CoverCandidate(val title: String, val imageUrl: String)

object GameCoverRepository {
    private const val MAX_COVER_BYTES = 10L * 1024L * 1024L
    private const val MAX_IMAGE_DIMENSION = 8192
    private const val MAX_IMAGE_PIXELS = 40_000_000L
    private const val MAX_DECODE_PIXELS = 1_500_000L

    internal fun isImageDimensionsAllowed(width: Int, height: Int): Boolean =
        width > 0 && height > 0 &&
            width <= MAX_IMAGE_DIMENSION && height <= MAX_IMAGE_DIMENSION &&
            width.toLong() * height.toLong() <= MAX_IMAGE_PIXELS

    private fun validateDecodedImage(file: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (!isImageDimensionsAllowed(width, height)) {
            error("ابعاد تصویر نامعتبر یا بیش از حد مجاز است.")
        }

        var sampleSize = 1
        while ((width / sampleSize).toLong() * (height / sampleSize).toLong() > MAX_DECODE_PIXELS) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, options)
            ?: error("فایل تصویر خراب است یا به‌طور کامل رمزگشایی نمی‌شود.")
        bitmap.recycle()
    }

    suspend fun search(title: String, console: String): List<CoverCandidate> = withContext(Dispatchers.IO) {
        val searchText = "$title $console video game cover".trim()
        val query = URLEncoder.encode(searchText, "UTF-8")
        val endpoint = "https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=$query&gsrlimit=8&prop=pageimages&piprop=thumbnail&pithumbsize=600&format=json"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 12000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ConsoleKadehAndroid/1.0 (game-library cover lookup)")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                error("جستجوی کاور با خطای HTTP $status روبه‌رو شد.")
            }
            val contentType = connection.contentType.orEmpty()
                .substringBefore(';').trim().lowercase()
            if (contentType != "application/json" && !contentType.endsWith("+json")) {
                error("پاسخ سرویس جستجوی کاور معتبر نیست.")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(body)
            val pages = root.optJSONObject("query")?.optJSONObject("pages")
                ?: return@withContext emptyList()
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
            found.length >= 4 && found == wanted
        }
    }

    internal fun imageExtensionFromHeader(header: ByteArray): String? {
        fun byteAt(index: Int): Int = header.getOrNull(index)?.toInt()?.and(0xff) ?: -1
        if (header.size >= 3 && byteAt(0) == 0xff && byteAt(1) == 0xd8 && byteAt(2) == 0xff) return "jpg"
        if (header.size >= 8 && header.copyOfRange(0, 8).contentEquals(
                byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
            )) return "png"
        if (header.size >= 6) {
            val signature = String(header, 0, 6, Charsets.US_ASCII)
            if (signature == "GIF87a" || signature == "GIF89a") return "gif"
        }
        if (header.size >= 12 &&
            String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(header, 8, 4, Charsets.US_ASCII) == "WEBP"
        ) return "webp"
        return null
    }

    suspend fun download(context: Context, candidate: CoverCandidate): String = withContext(Dispatchers.IO) {
        val imageUrl = URL(candidate.imageUrl)
        require(imageUrl.protocol == "https") { "نشانی تصویر امن نیست." }
        val connection = (imageUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 20000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ConsoleKadehAndroid/1.0")
            setRequestProperty("Accept", "image/*")
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                error("دریافت تصویر با خطای HTTP $status روبه‌رو شد.")
            }
            require(connection.url.protocol.equals("https", ignoreCase = true)) {
                "نشانی نهایی تصویر امن نیست."
            }
            val type = connection.contentType.orEmpty().substringBefore(';').trim().lowercase()
            val extension = when (type) {
                "image/jpeg", "image/jpg" -> "jpg"
                "image/png" -> "png"
                "image/webp" -> "webp"
                "image/gif" -> "gif"
                else -> error("قالب تصویر پشتیبانی نمی‌شود.")
            }
            val declaredLength = connection.contentLengthLong
            if (declaredLength > MAX_COVER_BYTES) error("حجم تصویر بیش از ۱۰ مگابایت است.")
            val directory = File(context.filesDir, "game_covers").apply { mkdirs() }
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(candidate.imageUrl.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            val safeName = "${digest}.$extension"
            val destination = File(directory, safeName)
            val temporary = File(directory, safeName + ".part")
            try {
                var total = 0L
                BufferedInputStream(connection.inputStream).use { input ->
                    input.mark(16)
                    val header = ByteArray(12)
                    var headerSize = 0
                    while (headerSize < header.size) {
                        val count = input.read(header, headerSize, header.size - headerSize)
                        if (count < 0) break
                        headerSize += count
                    }
                    input.reset()
                    val detectedExtension = imageExtensionFromHeader(header.copyOf(headerSize))
                        ?: error("محتوای دریافتی یک تصویر معتبر نیست.")
                    if (detectedExtension != extension) {
                        error("قالب واقعی تصویر با نوع اعلام‌شدهٔ سرور مطابقت ندارد.")
                    }
                    temporary.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_COVER_BYTES) error("حجم تصویر بیش از ۱۰ مگابایت است.")
                            output.write(buffer, 0, count)
                        }
                    }
                }
                if (total == 0L) error("فایل تصویر خالی است.")
                validateDecodedImage(temporary)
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
