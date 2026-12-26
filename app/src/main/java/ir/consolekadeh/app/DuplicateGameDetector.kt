package ir.consolekadeh.app

/**
 * Finds possible duplicate library entries without deleting or merging files.
 * Matching is limited to the same console and normalized title.
 */
object DuplicateGameDetector {
    private fun normalizedTitle(name: String): String =
        name.lowercase().filter { it.isLetterOrDigit() }

    fun findPossibleDuplicates(games: List<DetectedGame>): List<List<DetectedGame>> =
        games.groupBy { game ->
            game.system to normalizedTitle(game.name)
        }.values
            .filter { group -> group.size > 1 && group.first().secondKeyIsUsable() }
            .map { group -> group.sortedBy { it.name.lowercase() } }
            .sortedBy { it.first().name.lowercase() }

    private fun DetectedGame.secondKeyIsUsable(): Boolean =
        normalizedTitle(name).isNotBlank()
}
