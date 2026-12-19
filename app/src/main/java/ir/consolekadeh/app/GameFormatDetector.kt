package ir.consolekadeh.app

enum class ConsoleSystem(val title: String) {
    PS1("PlayStation 1"), PS2("PlayStation 2"), N64("Nintendo 64"),
    PSP("PSP"), GAMECUBE("GameCube"), WII("Wii"), SWITCH("Nintendo Switch"),
    UNKNOWN("ناشناخته")
}

data class DetectedGame(val name: String, val system: ConsoleSystem, val extension: String, val uri: String)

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

    fun candidates(fileName: String): Set<ConsoleSystem> {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return extensions[ext].orEmpty()
    }

    fun detectByExtension(fileName: String): ConsoleSystem {
        val candidates = candidates(fileName)
        if (candidates.size == 1) return candidates.first()
        val n = fileName.lowercase()
        return when {
            "ps2" in n -> ConsoleSystem.PS2
            "ps1" in n || "psx" in n -> ConsoleSystem.PS1
            "psp" in n -> ConsoleSystem.PSP
            "wii" in n -> ConsoleSystem.WII
            "gamecube" in n || "gc-" in n -> ConsoleSystem.GAMECUBE
            "n64" in n -> ConsoleSystem.N64
            "switch" in n -> ConsoleSystem.SWITCH
            else -> ConsoleSystem.UNKNOWN
        }
    }

    fun cleanTitle(fileName: String): String =
        fileName.substringBeforeLast('.', fileName)
            .replace(Regex("(?i)[._-](disc|disk|cd)[._ -]*[0-9]+$"), "")
            .replace(Regex("[._]+"), " ")
            .trim()
}
