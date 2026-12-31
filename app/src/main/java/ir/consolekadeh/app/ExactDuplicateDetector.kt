package ir.consolekadeh.app

/** Finds byte-for-byte identical files, independent of their filenames or console labels. */
object ExactDuplicateDetector {
    /** Expands grouped multi-disc games into one hash candidate per disc URI. */
    fun filesToFingerprint(games: List<DetectedGame>): List<DetectedGame> =
        games.flatMap { game ->
            game.discUris.distinct().mapIndexed { index, discUri ->
                game.copy(
                    name = if (game.discUris.size > 1) "${game.name} — دیسک ${index + 1}" else game.name,
                    uri = discUri,
                    discUris = listOf(discUri)
                )
            }
        }.distinctBy { it.uri }

    fun findGroups(
        fingerprints: List<Pair<DetectedGame, FileFingerprint>>
    ): List<List<Pair<DetectedGame, FileFingerprint>>> =
        fingerprints.distinctBy { it.first.uri }
            .groupBy { it.second }.values
            .filter { it.size > 1 }
            .sortedByDescending { group -> group.first().second.sizeBytes }

    /** Potential space saved if all but one copy in each group were removed manually. */
    fun potentialReclaimableBytes(
        groups: List<List<Pair<DetectedGame, FileFingerprint>>>
    ): Long = groups.sumOf { group ->
        group.first().second.sizeBytes * (group.size - 1).toLong()
    }
}


/** Full, non-destructive report produced by the library-wide SHA-256 scan. */
data class ExactDuplicateReport(
    val groups: List<List<Pair<DetectedGame, FileFingerprint>>>,
    val checkedCount: Int,
    val unreadableCount: Int,
    val unknownSizeCount: Int,
    val potentialReclaimableBytes: Long
)
