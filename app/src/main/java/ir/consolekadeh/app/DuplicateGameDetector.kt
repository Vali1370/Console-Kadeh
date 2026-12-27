package ir.consolekadeh.app

import java.text.Normalizer
import java.util.Locale

/**
 * Finds possible duplicate library entries without deleting or merging files.
 * Matching is limited to the same console and normalized title. It intentionally
 * avoids fuzzy matching so unrelated editions are not silently conflated.
 */
object DuplicateGameDetector {
    private fun normalizedTitle(name: String): String {
        val normalized = Normalizer.normalize(name, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace('ي', 'ی')
            .replace('ك', 'ک')
        return normalized.map { char ->
            when (char) {
                in '٠'..'٩' -> ('0'.code + (char.code - '٠'.code)).toChar()
                in '۰'..'۹' -> ('0'.code + (char.code - '۰'.code)).toChar()
                else -> char
            }
        }.joinToString("").filter { it.isLetterOrDigit() }
    }

    fun findPossibleDuplicates(games: List<DetectedGame>): List<List<DetectedGame>> =
        games.groupBy { game ->
            game.system to normalizedTitle(game.name)
        }.values
            .filter { group -> group.size > 1 && group.first().secondKeyIsUsable() }
            .map { group -> group.sortedBy { it.name.lowercase(Locale.ROOT) } }
            .sortedBy { it.first().name.lowercase(Locale.ROOT) }

    private fun DetectedGame.secondKeyIsUsable(): Boolean =
        normalizedTitle(name).isNotBlank()
}
