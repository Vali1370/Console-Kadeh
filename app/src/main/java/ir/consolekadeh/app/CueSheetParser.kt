package ir.consolekadeh.app

/**
 * Small, defensive parser for the FILE records in a CUE sheet.
 * It deliberately does not attempt to validate disc contents or track layouts.
 */
object CueSheetParser {
    private val fileRecord = Regex(
        """^\s*FILE\s+(?:"([^"]+)"|(?!")(.+?))\s+\S+\s*$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Returns referenced file paths in declaration order.
     * Quoted paths (including spaces) and unquoted paths are supported.
     * TRACK, INDEX, PREGAP and other records are ignored.
     */
    fun referencedFiles(cueText: String): Set<String> {
        val result = linkedSetOf<String>()
        cueText.lineSequence().forEach { rawLine ->
            val line = rawLine.removePrefix("\uFEFF").trim()
            val match = fileRecord.matchEntire(line) ?: return@forEach
            val path = (match.groupValues[1].ifBlank { match.groupValues[2] }).trim()
            if (path.isNotEmpty()) result += path
        }
        return result
    }

    /**
     * Names of files that can safely be matched to siblings of the CUE file.
     * Paths containing directories are deliberately excluded to avoid hiding an
     * unrelated sibling that happens to share the same basename.
     */
    fun referencedSiblingFileNames(cueText: String): Set<String> =
        referencedFiles(cueText)
            .filter { path ->
                val normalized = path.replace('\\\\', '/')
                normalized.isNotBlank() && '/' !in normalized
            }
            .map { it.lowercase() }
            .toSet()

}
