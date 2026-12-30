package ir.consolekadeh.app

data class LibraryHealthEntry(
    val uri: String,
    val label: String
)

/**
 * Builds a stable, display-ready list from the health probe results.
 * URIs without a label are omitted rather than shown as an unexplained row.
 */
object LibraryHealthReport {
    fun entries(
        fileUris: Set<String>,
        labelsByUri: Map<String, String>
    ): List<LibraryHealthEntry> =
        fileUris.mapNotNull { uri ->
            labelsByUri[uri]?.takeIf { it.isNotBlank() }?.let { label -> LibraryHealthEntry(uri, label) }
        }.sortedWith(
            compareBy<LibraryHealthEntry> { it.label.lowercase() }
                .thenBy { it.uri }
        )
}
