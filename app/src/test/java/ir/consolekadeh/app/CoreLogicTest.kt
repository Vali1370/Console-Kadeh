package ir.consolekadeh.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {
    @Test
    fun coverMatchingAcceptsExactTitlesAcrossUnicodeScripts() {
        val candidate = CoverCandidate("ポケットモンスター", "https://example.test/cover.jpg")
        assertEquals(candidate, GameCoverRepository.findLikelyMatch("ポケットモンスター", listOf(candidate)))
    }

    @Test
    fun coverMatchingIgnoresPunctuationButRejectsDifferentEditions() {
        val exact = CoverCandidate("Final Fantasy VII", "https://example.test/exact.jpg")
        val deluxe = CoverCandidate("Final Fantasy VII Deluxe", "https://example.test/deluxe.jpg")
        assertEquals(exact, GameCoverRepository.findLikelyMatch("Final-Fantasy_VII", listOf(deluxe, exact)))
        assertNull(GameCoverRepository.findLikelyMatch("Final Fantasy VII", listOf(deluxe)))
    }


    @Test
    fun validatesImageMagicBytesBeforeSavingCovers() {
        assertEquals("jpg", GameCoverRepository.imageExtensionFromHeader(
            byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0x00)
        ))
        assertEquals("png", GameCoverRepository.imageExtensionFromHeader(
            byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
        ))
        assertEquals("gif", GameCoverRepository.imageExtensionFromHeader("GIF89a".toByteArray()))
        assertEquals("webp", GameCoverRepository.imageExtensionFromHeader(
            "RIFF0000WEBP".toByteArray()
        ))
        assertNull(GameCoverRepository.imageExtensionFromHeader("not an image".toByteArray()))
        assertNull(GameCoverRepository.imageExtensionFromHeader("RIFF0000WEB".toByteArray()))
        assertNull(GameCoverRepository.imageExtensionFromHeader(byteArrayOf(0x89.toByte(), 0x50)))
    }

    @Test
    fun detectsNintendo64HeaderByteOrders() {
        val headers = listOf(
            byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40),
            byteArrayOf(0x37, 0x80.toByte(), 0x40, 0x12),
            byteArrayOf(0x40, 0x12, 0x37, 0x80.toByte())
        )
        headers.forEach { header ->
            assertEquals(ConsoleSystem.N64, GameFormatDetector.detectFromHeader("game.bin", header))
        }
    }

    @Test
    fun recognizesSwitchHeadersOnlyWithExpectedMarkers() {
        val xci = ByteArray(0x104)
        byteArrayOf(0x48, 0x45, 0x41, 0x44).copyInto(xci, 0x100)
        assertEquals(ConsoleSystem.SWITCH, GameFormatDetector.detectFromHeader("game.xci", xci))

        assertEquals(
            ConsoleSystem.SWITCH,
            GameFormatDetector.detectFromHeader("game.nsp", byteArrayOf(0x50, 0x46, 0x53, 0x30))
        )
        assertEquals(
            ConsoleSystem.SWITCH,
            GameFormatDetector.detectFromHeader("game.nsz", byteArrayOf(0x50, 0x46, 0x53, 0x30))
        )
        assertNull(GameFormatDetector.detectFromHeader("game.bin", byteArrayOf(0x50, 0x46, 0x53, 0x30)))

        val unrelated = ByteArray(0x104)
        byteArrayOf(0x48, 0x45, 0x41, 0x44).copyInto(unrelated, 0x100)
        assertNull(GameFormatDetector.detectFromHeader("game.bin", unrelated))
        assertNull(GameFormatDetector.detectFromHeader("game.iso", unrelated))
    }

    @Test
    fun keepsAmbiguousExtensionsAmbiguous() {
        assertEquals(
            setOf(ConsoleSystem.PS2, ConsoleSystem.PSP, ConsoleSystem.GAMECUBE, ConsoleSystem.WII),
            GameFormatDetector.candidates("disc.iso")
        )
        assertEquals(
            setOf(ConsoleSystem.PS1, ConsoleSystem.PSP),
            GameFormatDetector.candidates("game.pbp")
        )
    }

    @Test
    fun inspectsHeadersOnlyForAmbiguousExtensions() {
        assertTrue(GameFormatDetector.requiresHeaderInspection("game.iso"))
        assertTrue(GameFormatDetector.requiresHeaderInspection("game.pbp"))
        assertTrue(GameFormatDetector.requiresHeaderInspection("game.bin"))
        assertTrue(!GameFormatDetector.requiresHeaderInspection("game.cue"))
        assertTrue(!GameFormatDetector.requiresHeaderInspection("game.n64"))
        assertTrue(!GameFormatDetector.requiresHeaderInspection("game.xci"))
    }

    @Test
    fun matchesConsoleNameHintsOnlyAsSeparateTokens() {
        assertEquals(ConsoleSystem.UNKNOWN, GameFormatDetector.detectByExtension("Switchback.iso"))
        assertEquals(ConsoleSystem.UNKNOWN, GameFormatDetector.detectByExtension("ThePS2Adventure.iso"))
        assertEquals(ConsoleSystem.SWITCH, GameFormatDetector.detectByExtension("The_Switch_Edition.iso"))
        assertEquals(ConsoleSystem.PS2, GameFormatDetector.detectByExtension("Adventure-PS2.iso"))
        assertEquals(ConsoleSystem.GAMECUBE, GameFormatDetector.detectByExtension("gc-racing.iso"))
    }

    @Test
    fun detectsPossibleDuplicatesWithoutMixingConsolesOrBlankTitles() {
        val first = DetectedGame("Final Fantasy VII", ConsoleSystem.PS1, "ISO", "uri-1")
        val duplicate = DetectedGame("final_fantasy-vii", ConsoleSystem.PS1, "BIN", "uri-2")
        val otherConsole = DetectedGame("Final Fantasy VII", ConsoleSystem.PS2, "ISO", "uri-3")
        val blankA = DetectedGame("...", ConsoleSystem.PS1, "BIN", "uri-4")
        val blankB = DetectedGame("---", ConsoleSystem.PS1, "BIN", "uri-5")

        val groups = DuplicateGameDetector.findPossibleDuplicates(
            listOf(first, duplicate, otherConsole, blankA, blankB)
        )

        assertEquals(1, groups.size)
        assertEquals(setOf("uri-1", "uri-2"), groups.single().map { it.uri }.toSet())
    }

    @Test
    fun duplicateDetectionNormalizesPersianArabicLettersAndDigits() {
        val persian = DetectedGame("کارت ۲", ConsoleSystem.PS1, "BIN", "uri-fa")
        val arabic = DetectedGame("كارت ٢", ConsoleSystem.PS1, "ISO", "uri-ar")
        val latin = DetectedGame("Kart 2", ConsoleSystem.PS1, "ISO", "uri-latin")

        val groups = DuplicateGameDetector.findPossibleDuplicates(listOf(persian, arabic, latin))

        assertEquals(1, groups.size)
        assertEquals(setOf("uri-fa", "uri-ar"), groups.single().map { it.uri }.toSet())
    }

    @Test
    fun duplicateDetectionDoesNotUseFuzzyMatchingForDifferentEditions() {
        val standard = DetectedGame("Game Collection", ConsoleSystem.PS2, "ISO", "uri-standard")
        val deluxe = DetectedGame("Game Collection Deluxe", ConsoleSystem.PS2, "ISO", "uri-deluxe")

        assertTrue(DuplicateGameDetector.findPossibleDuplicates(listOf(standard, deluxe)).isEmpty())
    }

    @Test
    fun reportsMissingAndDuplicateDiscNumbersWithinSameFolder() {
        val games = listOf(
            DetectedGame("Saga Disc 1", ConsoleSystem.PS1, "CUE", "one"),
            DetectedGame("Saga Disc 3", ConsoleSystem.PS1, "CUE", "three"),
            DetectedGame("Saga Disc 3", ConsoleSystem.PS1, "CUE", "three-copy"),
            DetectedGame("Saga Disc 4", ConsoleSystem.PS1, "CUE", "four"),
            DetectedGame("Saga Disc 2", ConsoleSystem.PS1, "CUE", "other-folder")
        )
        val issues = DiscGrouping.inspectNumberedSets(
            games,
            mapOf("one" to "folder", "three" to "folder", "three-copy" to "folder",
                "four" to "folder", "other-folder" to "another")
        )

        assertEquals(1, issues.size)
        assertEquals(listOf(1, 3, 4), issues.single().presentNumbers)
        assertEquals(listOf(2), issues.single().missingNumbers)
        assertEquals(listOf(3), issues.single().duplicateNumbers)
    }

    @Test
    fun doesNotFlagCompleteDiscSetsOrSingleDiscs() {
        val games = listOf(
            DetectedGame("Complete CD 1", ConsoleSystem.PS1, "CUE", "c1"),
            DetectedGame("Complete CD 2", ConsoleSystem.PS1, "CUE", "c2"),
            DetectedGame("Solo Disc 1", ConsoleSystem.PS1, "CUE", "solo")
        )
        val issues = DiscGrouping.inspectNumberedSets(
            games, mapOf("c1" to "folder", "c2" to "folder", "solo" to "folder")
        )
        assertTrue(issues.isEmpty())
    }

    @Test
    fun cleansDiscSuffixFromTitles() {
        assertEquals("Chrono Trigger", GameFormatDetector.cleanTitle("Chrono_Trigger_Disc_2.iso"))
    }

    @Test
    fun parsesQuotedCuePathsAndIgnoresOtherRecords() {
        val cue = """
            REM GENERATED BY TEST
            FILE "Disc One.bin" BINARY
              TRACK 01 MODE2/2352
              INDEX 01 00:00:00
            FILE track02.wav WAVE
        """.trimIndent()

        assertEquals(
            linkedSetOf("Disc One.bin", "track02.wav"),
            CueSheetParser.referencedFiles(cue)
        )
    }

    @Test
    fun groupsCueDiscsInNumericOrder() {
        val disc2 = DetectedGame("Adventure Disc 2", ConsoleSystem.PS1, "CUE", "uri-2")
        val disc1 = DetectedGame("Adventure Disc 1", ConsoleSystem.PS1, "CUE", "uri-1")

        val grouped = DiscGrouping.groupCueDiscs(
            listOf(disc2, disc1),
            mapOf("uri-1" to "folder", "uri-2" to "folder")
        )

        assertEquals(1, grouped.size)
        assertEquals("Adventure", grouped.single().name)
        assertEquals(listOf("uri-1", "uri-2"), grouped.single().discUris)
        assertTrue(grouped.single().uri == "uri-1")
    }


    @Test
    fun ignoresMalformedCueFileRecords() {
        val cue = """
            FILE "valid track.bin" BINARY
            FILE "missing type"
            FILE  BINARY
            FILE "unterminated.bin BINARY
            TRACK 01 MODE1/2352
        """.trimIndent()

        assertEquals(setOf("valid track.bin"), CueSheetParser.referencedFiles(cue))
    }

    @Test
    fun doesNotGroupCueDiscsAcrossDifferentFolders() {
        val disc1 = DetectedGame("Racing Disc 1", ConsoleSystem.PS1, "CUE", "folder-a/disc1.cue")
        val disc2 = DetectedGame("Racing Disc 2", ConsoleSystem.PS1, "CUE", "folder-b/disc2.cue")

        val grouped = DiscGrouping.groupCueDiscs(
            listOf(disc1, disc2),
            mapOf(disc1.uri to "folder-a", disc2.uri to "folder-b")
        )

        assertEquals(2, grouped.size)
        assertTrue(grouped.all { it.discUris.size == 1 })
    }

    @Test
    fun keepsDuplicateDiscNumbersAsSeparateEntries() {
        val first = DetectedGame("Adventure Disc 1", ConsoleSystem.PS1, "CUE", "uri-a")
        val duplicate = DetectedGame("Adventure Disc 1", ConsoleSystem.PS1, "CUE", "uri-b")

        val grouped = DiscGrouping.groupCueDiscs(
            listOf(first, duplicate),
            mapOf("uri-a" to "folder", "uri-b" to "folder")
        )

        assertEquals(2, grouped.size)
        assertTrue(grouped.all { it.discUris.size == 1 })
    }

    @Test
    fun doesNotGroupCueDiscsWhenParentFolderIsUnknown() {
        val disc1 = DetectedGame("Mystery Disc 1", ConsoleSystem.PS1, "CUE", "uri-1")
        val disc2 = DetectedGame("Mystery Disc 2", ConsoleSystem.PS1, "CUE", "uri-2")

        val grouped = DiscGrouping.groupCueDiscs(listOf(disc1, disc2), emptyMap())

        assertEquals(2, grouped.size)
        assertTrue(grouped.all { it.discUris.size == 1 })
    }


    @Test
    fun onlyMatchesDirectSiblingCueReferences() {
        val cue = """
            FILE "track.bin" BINARY
            FILE "Track.BIN" BINARY
            FILE "subfolder/track.bin" BINARY
            FILE "other\nested.bin" BINARY
        """.trimIndent()

        assertEquals(setOf("track.bin", "Track.BIN"), CueSheetParser.referencedSiblingFileNames(cue))
    }


    @Test
    fun exactDuplicateCandidatesIncludeEveryDiscAndDeduplicateUris() {
        val multiDisc = DetectedGame(
            "Adventure", ConsoleSystem.PS1, "CUE", "disc-1",
            discUris = listOf("disc-1", "disc-2", "disc-3")
        )
        val singleDisc = DetectedGame("Other", ConsoleSystem.PS2, "ISO", "disc-2")

        val candidates = ExactDuplicateDetector.filesToFingerprint(listOf(multiDisc, singleDisc))

        assertEquals(listOf("disc-1", "disc-2", "disc-3"), candidates.map { it.uri })
        assertEquals(listOf("Adventure — دیسک 1", "Adventure — دیسک 2", "Adventure — دیسک 3"),
            candidates.take(3).map { it.name })
        assertTrue(candidates.all { it.discUris == listOf(it.uri) })
    }

    @Test
    fun exactDuplicateCandidatesIncludeCueTrackFilesAndDeduplicateSharedTracks() {
        val game = DetectedGame(
            "Saga", ConsoleSystem.PS1, "CUE", "cue-1",
            discUris = listOf("cue-1", "cue-2")
        )
        val cueTracks = mapOf(
            "cue-1" to listOf("track-a.bin" to "track-a-uri"),
            "cue-2" to listOf(
                "track-a.bin" to "track-a-uri",
                "track-b.wav" to "track-b-uri"
            )
        )

        val candidates = ExactDuplicateDetector.filesToFingerprint(listOf(game), cueTracks)

        assertEquals(
            listOf("cue-1", "cue-2", "track-a-uri", "track-b-uri"),
            candidates.map { it.uri }
        )
        assertTrue(candidates.all { it.discUris == listOf(it.uri) })
        assertTrue(candidates.any { it.name.contains("track-a.bin") && it.extension == "BIN" })
        assertTrue(candidates.any { it.name.contains("track-b.wav") && it.extension == "WAV" })
    }

    @Test
    fun fingerprintsMatchOnlyIdenticalFileBytes() = kotlinx.coroutines.runBlocking {
        val first = FileFingerprint.fromStream(java.io.ByteArrayInputStream("same game data".toByteArray()))
        val identical = FileFingerprint.fromStream(java.io.ByteArrayInputStream("same game data".toByteArray()))
        val different = FileFingerprint.fromStream(java.io.ByteArrayInputStream("different data".toByteArray()))

        assertEquals(first.sizeBytes, identical.sizeBytes)
        assertEquals(first.sha256, identical.sha256)
        assertTrue(first.sha256 != different.sha256)
    }

    @Test
    fun fingerprintsEmptyFilesAndRecognizesTheirExactDuplicates() = kotlinx.coroutines.runBlocking {
        val empty = FileFingerprint.fromStream(java.io.ByteArrayInputStream(byteArrayOf()))
        assertEquals(0L, empty.sizeBytes)
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            empty.sha256
        )

        val first = DetectedGame("Empty A.bin", ConsoleSystem.PS1, "BIN", "empty-a")
        val second = DetectedGame("Empty B.iso", ConsoleSystem.PS2, "ISO", "empty-b")
        val groups = ExactDuplicateDetector.findGroups(listOf(first to empty, second to empty))
        assertEquals(1, groups.size)
        assertEquals(0L, ExactDuplicateDetector.potentialReclaimableBytes(groups))
    }

    @Test
    fun fingerprintUsesActualStreamLength() = kotlinx.coroutines.runBlocking {
        val bytes = ByteArray(4097) { (it % 251).toByte() }
        val fingerprint = FileFingerprint.fromStream(java.io.ByteArrayInputStream(bytes))
        assertEquals(bytes.size.toLong(), fingerprint.sizeBytes)
        assertEquals(64, fingerprint.sha256.length)
    }

    @Test
    fun findsIdenticalContentEvenWhenFileNamesDiffer() {
        val first = DetectedGame("Game A.iso", ConsoleSystem.PS2, "ISO", "uri-a")
        val renamedCopy = DetectedGame("Totally Different Name.chd", ConsoleSystem.PS1, "CHD", "uri-b")
        val unrelated = DetectedGame("Another Game.iso", ConsoleSystem.PS2, "ISO", "uri-c")
        val same = FileFingerprint(4096L, "a".repeat(64))
        val different = FileFingerprint(4096L, "b".repeat(64))
        val groups = ExactDuplicateDetector.findGroups(listOf(first to same, renamedCopy to same, unrelated to different))
        assertEquals(1, groups.size)
        assertEquals(setOf("uri-a", "uri-b"), groups.single().map { it.first.uri }.toSet())
        assertEquals(4096L, ExactDuplicateDetector.potentialReclaimableBytes(groups))
    }

    @Test
    fun potentialReclaimableSpaceKeepsOneCopyPerExactGroup() {
        val one = DetectedGame("One", ConsoleSystem.PS1, "ISO", "one")
        val two = DetectedGame("Two", ConsoleSystem.PS1, "ISO", "two")
        val three = DetectedGame("Three", ConsoleSystem.PS1, "ISO", "three")
        val fingerprint = FileFingerprint(1000L, "c".repeat(64))
        val groups = ExactDuplicateDetector.findGroups(listOf(one to fingerprint, two to fingerprint, three to fingerprint))
        assertEquals(2000L, ExactDuplicateDetector.potentialReclaimableBytes(groups))
    }

    @Test
    fun exactDuplicateDetectionDoesNotCountSameSafUriTwice() {
        val game = DetectedGame("Same file.iso", ConsoleSystem.PS2, "ISO", "content://same-document")
        val fingerprint = FileFingerprint(2048L, "d".repeat(64))

        val groups = ExactDuplicateDetector.findGroups(
            listOf(game to fingerprint, game.copy(name = "Renamed entry") to fingerprint)
        )

        assertTrue(groups.isEmpty())
        assertEquals(0L, ExactDuplicateDetector.potentialReclaimableBytes(groups))
    }

    @Test
    fun libraryHealthReportKeepsEveryDistinctFileAndSortsLabels() {
        val entries = LibraryHealthReport.entries(
            setOf("disc-2-uri", "track-uri", "disc-1-uri", "missing-label-uri"),
            mapOf(
                "disc-1-uri" to "دیسک ۱",
                "disc-2-uri" to "دیسک ۲",
                "track-uri" to "فایل وابسته: track.bin"
            )
        )

        assertEquals(
            listOf("disc-1-uri", "disc-2-uri", "track-uri"),
            entries.map { it.uri }
        )
        assertEquals(3, entries.size)
        assertTrue(entries.none { it.uri == "missing-label-uri" })
    }

    @Test
    fun libraryHealthReportReturnsEmptyListWhenNoFilesAreFlagged() {
        assertTrue(LibraryHealthReport.entries(emptySet(), emptyMap()).isEmpty())
    }

    @Test
    fun libraryHealthReportOmitsBlankLabels() {
        val entries = LibraryHealthReport.entries(
            setOf("valid-uri", "blank-uri", "space-uri"),
            mapOf(
                "valid-uri" to "Game.iso",
                "blank-uri" to "",
                "space-uri" to "   "
            )
        )

        assertEquals(listOf("valid-uri"), entries.map { it.uri })
    }


    @Test
    fun backupMergePreservesExistingRecordsAndAddsNewOnes() {
        val existing = GameEntity(
            uri = "content://existing",
            name = "Current name",
            system = ConsoleSystem.PS2.name,
            extension = "ISO",
            coverUri = "content://local-cover",
            favorite = true,
            customName = "My title",
            notes = "Local notes",
            collection = "Favorites",
            status = "PLAYING",
            rating = 5,
            playTimeMinutes = 240L,
            lastPlayedAt = 1234L
        )
        val importedDuplicate = existing.copy(
            name = "Older backup name",
            coverUri = null,
            favorite = false,
            customName = null,
            notes = "",
            collection = "",
            status = "NONE",
            rating = 0,
            playTimeMinutes = 0L,
            lastPlayedAt = null
        )
        val importedNew = GameEntity(
            uri = "content://new",
            name = "New game",
            system = ConsoleSystem.PSP.name,
            extension = "ISO"
        )

        val merged = mergeBackupLibrary(
            existing = listOf(existing),
            imported = listOf(importedDuplicate, importedNew)
        )

        assertEquals(listOf(existing, importedNew), merged)
    }



    @Test
    fun rejectsInvalidOrExcessiveCoverDimensions() {
        assertTrue(GameCoverRepository.isImageDimensionsAllowed(600, 900))
        assertTrue(GameCoverRepository.isImageDimensionsAllowed(8192, 4882))
        assertTrue(!GameCoverRepository.isImageDimensionsAllowed(0, 900))
        assertTrue(!GameCoverRepository.isImageDimensionsAllowed(600, -1))
        assertTrue(!GameCoverRepository.isImageDimensionsAllowed(8193, 100))
        assertTrue(!GameCoverRepository.isImageDimensionsAllowed(8192, 4883))
    }

}
