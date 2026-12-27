package ir.consolekadeh.app

import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Streaming SHA-256 fingerprint; file bytes are never retained in memory. */
data class FileFingerprint(val sizeBytes: Long, val sha256: String) {
    companion object {
        suspend fun fromStream(input: InputStream): FileFingerprint {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(1024 * 1024)
            var total = 0L
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                digest.update(buffer, 0, count)
                total += count
            }
            val hash = digest.digest().joinToString("") { byte ->
                "%02x".format(byte.toInt() and 0xff)
            }
            return FileFingerprint(total, hash)
        }
    }
}
