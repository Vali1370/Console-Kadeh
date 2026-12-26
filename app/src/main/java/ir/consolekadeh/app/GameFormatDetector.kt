package ir.consolekadeh.app

enum class ConsoleSystem(val title: String) {
    PS1("PlayStation 1"), PS2("PlayStation 2"), N64("Nintendo 64"),
    PSP("PSP"), GAMECUBE("GameCube"), WII("Wii"), SWITCH("Nintendo Switch"),
    UNKNOWN("ناشناخته")
}

data class DetectedGame(
    val name: String, val system: ConsoleSystem, val extension: String, val uri: String,
    val discUris: List<String> = listOf(uri),
    val coverUri: String? = null,
    val favorite: Boolean = false,
    val manualSystem: Boolean = false,
    val customName: String? = null,
    val notes: String = "",
    val collection: String = "",
    val status: String = "NONE",
    val rating: Int = 0,
    val playTimeMinutes: Long = 0L,
    val lastPlayedAt: Long? = null
)

object GameFormatDetector {
    private val extensions = mapOf(
        "iso" to setOf(ConsoleSystem.PS2, ConsoleSystem.PSP, ConsoleSystem.GAMECUBE, ConsoleSystem.WII),
        "chd" to setOf(ConsoleSystem.PS1, ConsoleSystem.PS2),
        "bin" to setOf(ConsoleSystem.PS1, ConsoleSystem.PS2),
        "cue" to setOf(ConsoleSystem.PS1),
        "img" to setOf(ConsoleSystem.PS1),
        "pbp" to setOf(ConsoleSystem.PS1, ConsoleSystem.PSP),
        "cso" to setOf(ConsoleSystem.PSP, ConsoleSystem.PS2),
        "n64" to setOf(ConsoleSystem.N64), "z64" to setOf(ConsoleSystem.N64),
        "v64" to setOf(ConsoleSystem.N64), "rom" to setOf(ConsoleSystem.N64),
        "gcm" to setOf(ConsoleSystem.GAMECUBE), "ciso" to setOf(ConsoleSystem.GAMECUBE),
        "rvz" to setOf(ConsoleSystem.GAMECUBE, ConsoleSystem.WII),
        "wbfs" to setOf(ConsoleSystem.WII), "wia" to setOf(ConsoleSystem.WII),
        "nsp" to setOf(ConsoleSystem.SWITCH), "xci" to setOf(ConsoleSystem.SWITCH),
        "nsz" to setOf(ConsoleSystem.SWITCH), "xcz" to setOf(ConsoleSystem.SWITCH)
    )

    /**
     * Returns a console only when a known binary signature is present.
     * A null result means that the header is inconclusive; callers should fall back
     * to extension/name hints rather than guessing.
     */
    fun detectFromHeader(fileName: String, header: ByteArray): ConsoleSystem? {
        fun hasBytes(offset: Int, signature: IntArray): Boolean {
            if (offset < 0 || header.size < offset + signature.size) return false
            return signature.indices.all { i ->
                (header[offset + i].toInt() and 0xFF) == signature[i]
            }
        }

        // Nintendo 64 ROM byte orders: big-endian, byte-swapped and word-swapped.
        val n64Magic = listOf(
            intArrayOf(0x80, 0x37, 0x12, 0x40),
            intArrayOf(0x37, 0x80, 0x40, 0x12),
            intArrayOf(0x40, 0x12, 0x37, 0x80)
        )
        if (n64Magic.any { hasBytes(0, it) }) return ConsoleSystem.N64

        // PBP can contain either PSP software or a PS1 title; its signature
        // alone cannot safely identify which console it belongs to.
        // Nintendo Switch XCI header marker is meaningful only for XCI files.
        // Requiring the matching extension avoids classifying unrelated ISO/BIN data
        // that happens to contain the four-byte sequence at this offset.
        val extension = fileName.substringAfterLast('.', "").lowercase()
        if (extension == "xci" && hasBytes(0x100, intArrayOf(0x48, 0x45, 0x41, 0x44))) {
            return ConsoleSystem.SWITCH
        }
        // NSP/NSZ packages use the PFS0 container marker.
        if (extension in setOf("nsp", "nsz") &&
            hasBytes(0, intArrayOf(0x50, 0x46, 0x53, 0x30))) {
            return ConsoleSystem.SWITCH
        }

        // CHD is a generic compressed-disc container, not a console identifier.
        // GameCube/Wii disc magic is shared and is intentionally not guessed here.
        return null
    }

    fun candidates(fileName: String): Set<ConsoleSystem> {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return extensions[ext].orEmpty()
    }

    /** Header I/O is only useful when an extension maps to multiple consoles. */
    fun requiresHeaderInspection(fileName: String): Boolean = candidates(fileName).size > 1

    private fun hasNameHint(fileName: String, vararg hints: String): Boolean =
        hints.any { hint ->
            Regex("(?i)(?:^|[._\\s-])${Regex.escape(hint)}(?:$|[._\\s-])")
                .containsMatchIn(fileName)
        }

    fun detectByExtension(fileName: String): ConsoleSystem {
        val candidates = candidates(fileName)
        if (candidates.size == 1) return candidates.first()
        // Treat console names as separate filename tokens. Substring matching
        // misclassified unrelated titles such as "Switchback" as Switch games.
        return when {
            hasNameHint(fileName, "ps2") -> ConsoleSystem.PS2
            hasNameHint(fileName, "ps1", "psx") -> ConsoleSystem.PS1
            hasNameHint(fileName, "psp") -> ConsoleSystem.PSP
            hasNameHint(fileName, "wii") -> ConsoleSystem.WII
            hasNameHint(fileName, "gamecube", "gc") -> ConsoleSystem.GAMECUBE
            hasNameHint(fileName, "n64") -> ConsoleSystem.N64
            hasNameHint(fileName, "switch") -> ConsoleSystem.SWITCH
            else -> ConsoleSystem.UNKNOWN
        }
    }

    fun cleanTitle(fileName: String): String =
        fileName.substringBeforeLast('.', fileName)
            .replace(Regex("(?i)[._-](disc|disk|cd)[._ -]*[0-9]+$"), "")
            .replace(Regex("[._]+"), " ")
            .trim()
}
