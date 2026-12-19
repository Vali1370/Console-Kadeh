package ir.consolekadeh.app

object DiscGrouping {
    private val discPattern = Regex(
        """(?i)(?:[._ -]|\\()(?:disc|disk|cd)[._ -]*([0-9]+)\\)?$"""
    )

    fun groupCueDiscs(
        games: List<DetectedGame>,
        parentByUri: Map<String, String>
    ): List<DetectedGame> {
        val cueGames = games.filter { it.extension.equals("CUE", true) }
        val otherGames = games.filterNot { it.extension.equals("CUE", true) }.toMutableList()
        val groups = cueGames.groupBy { game ->
            val parent = parentByUri[game.uri].orEmpty()
            val title = GameFormatDetector.cleanTitle(game.name)
                .lowercase()
                .replace(Regex("\\s+"), " ")
                .trim()
            "$parent|$title"
        }

        groups.values.forEach { group ->
            val indexed = group.mapNotNull { game ->
                val match = discPattern.find(game.name)
                val number = match?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (number == null) null else number to game
            }.sortedBy { it.first }

            if (indexed.size > 1 && indexed.map { it.first }.distinct().size == indexed.size) {
                val ordered = indexed.map { it.second }
                val first = ordered.first()
                otherGames += first.copy(
                    name = GameFormatDetector.cleanTitle(first.name),
                    discUris = ordered.map { it.uri }
                )
            } else {
                otherGames.addAll(group)
            }
        }
        return otherGames.distinctBy { it.uri }.sortedBy { it.name.lowercase() }
    }
}
