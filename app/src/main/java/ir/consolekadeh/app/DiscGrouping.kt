package ir.consolekadeh.app

data class DiscSetIssue(
    val title: String,
    val presentNumbers: List<Int>,
    val missingNumbers: List<Int>,
    val duplicateNumbers: List<Int>
)

object DiscGrouping {
    private val discPattern = Regex(
        """(?i)[._ -]*\(?\s*(?:disc|disk|cd)[._ -]*([0-9]+)\)?$"""
    )

    private fun baseTitle(name: String): String =
        discPattern.replace(name, "").trim().trimEnd('(', ' ', '.', '-', '_')

    /**
     * Reports gaps and repeated disc numbers for numbered sets in the same folder.
     * A single numbered file is not enough evidence to call a set incomplete.
     */
    fun inspectNumberedSets(
        games: List<DetectedGame>,
        parentByUri: Map<String, String>
    ): List<DiscSetIssue> {
        val groups = games.mapNotNull { game ->
            val parent = parentByUri[game.uri] ?: return@mapNotNull null
            val number = discPattern.find(game.name)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: return@mapNotNull null
            if (number !in 1..999) return@mapNotNull null
            val title = baseTitle(game.name).lowercase().replace(Regex("\\\\s+"), " ").trim()
            if (title.isBlank()) return@mapNotNull null
            Triple("$parent|$title", game.name.let { baseTitle(it) }, number)
        }.groupBy { it.first }

        return groups.values.mapNotNull { entries ->
            if (entries.size < 2) return@mapNotNull null
            val numbers = entries.map { it.third }.sorted()
            val distinct = numbers.distinct()
            val duplicates = numbers.groupingBy { it }.eachCount()
                .filterValues { it > 1 }.keys.sorted()
            val missing = if (distinct.last() - distinct.first() <= 100) {
                (distinct.first()..distinct.last()).filterNot { it in distinct }
            } else emptyList()
            if (missing.isEmpty() && duplicates.isEmpty()) return@mapNotNull null
            DiscSetIssue(entries.first().second, distinct, missing, duplicates)
        }.sortedBy { it.title.lowercase() }
    }

    fun groupCueDiscs(
        games: List<DetectedGame>,
        parentByUri: Map<String, String>
    ): List<DetectedGame> {
        val cueGames = games.filter { it.extension.equals("CUE", true) }
        val otherGames = games.filterNot { it.extension.equals("CUE", true) }.toMutableList()
        val groups = cueGames.groupBy { game ->
            val parent = parentByUri[game.uri] ?: "unresolved:${game.uri}"
            "$parent|${baseTitle(game.name).lowercase().replace(Regex("\\s+"), " ").trim()}"
        }

        groups.values.forEach { group ->
            val indexed = group.mapNotNull { game ->
                val number = discPattern.find(game.name)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (number == null) null else number to game
            }.sortedBy { it.first }

            if (indexed.size > 1 && indexed.map { it.first }.distinct().size == indexed.size) {
                val ordered = indexed.map { it.second }
                val first = ordered.first()
                otherGames += first.copy(
                    name = baseTitle(first.name),
                    discUris = ordered.map { it.uri }
                )
            } else {
                otherGames.addAll(group)
            }
        }
        return otherGames.distinctBy { it.uri }.sortedBy { it.name.lowercase() }
    }
}
