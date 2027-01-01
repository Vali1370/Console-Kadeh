package ir.consolekadeh.app

import android.content.ClipData
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ArrowBack
import coil.compose.AsyncImage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import androidx.room.Room
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Bg = Color(0xFF0B1020)
private val Panel = Color(0xFF151E32)
private val Accent = Color(0xFF7C5CFC)

class MainActivity : ComponentActivity() {
    private val scanned = mutableStateListOf<DetectedGame>()
    private var discSetIssues by mutableStateOf<List<DiscSetIssue>>(emptyList())
    private var zeroByteFileUris by mutableStateOf<Set<String>>(emptySet())
    private var unreadableFileUris by mutableStateOf<Set<String>>(emptySet())
    private var healthFileLabels by mutableStateOf<Map<String, String>>(emptyMap())
    private var cueTrackUrisByCueUri by mutableStateOf<Map<String, List<Pair<String, String>>>>(emptyMap())
    private var exactDuplicateReport by mutableStateOf<ExactDuplicateReport?>(null)
    private var exactDuplicateProgress by mutableStateOf<String?>(null)
    private var exactDuplicateScanJob: Job? = null
    private var scanning by mutableStateOf(false)
    private var libraryStats by mutableStateOf<String?>(null)
    private var libraryStatsLoading by mutableStateOf(false)
    private var libraryStatsJob: Job? = null
    private var selectedFolder by mutableStateOf("هنوز پوشه‌ای انتخاب نشده")
    private val database by lazy {
        Room.databaseBuilder(applicationContext, ConsoleDatabase::class.java, "console-kadeh.db")
            .addMigrations(ConsoleDatabase.MIGRATION_1_2, ConsoleDatabase.MIGRATION_2_3, ConsoleDatabase.MIGRATION_3_4, ConsoleDatabase.MIGRATION_4_5, ConsoleDatabase.MIGRATION_5_6, ConsoleDatabase.MIGRATION_6_7, ConsoleDatabase.MIGRATION_7_8, ConsoleDatabase.MIGRATION_8_9, ConsoleDatabase.MIGRATION_9_10, ConsoleDatabase.MIGRATION_10_11)
            .build()
    }
    private val preferences by lazy {
        getSharedPreferences("console_kadeh_settings", MODE_PRIVATE)
    }
    private var selectedCoverTarget by mutableStateOf<String?>(null)
    private var coverCandidates by mutableStateOf<List<CoverCandidate>>(emptyList())
    private var coverSearching by mutableStateOf(false)
    private var coverSearchError by mutableStateOf<String?>(null)
    private var pendingCsvExport: String? = null
    private var pendingPdfReport: String? = null
    private val statsPdfExporter = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        val report = pendingPdfReport
        pendingPdfReport = null
        if (uri != null && report != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                val result = runCatching {
                    val document = PdfDocument()
                    try {
                        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.BLACK
                            textSize = 11f
                            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
                        }
                        val layout = StaticLayout.Builder.obtain(report, 0, report.length, paint, 535)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setTextDirection(TextDirectionHeuristics.RTL)
                            .setLineSpacing(2f, 1f)
                            .setIncludePad(true)
                            .build()
                        val lineHeight = (layout.getLineBottom(0) - layout.getLineTop(0)).coerceAtLeast(1)
                        val contentTop = 48
                        val contentBottom = 48
                        val linesPerPage = ((842 - contentTop - contentBottom) / lineHeight).coerceAtLeast(1)
                        val pageCount = ((layout.lineCount + linesPerPage - 1) / linesPerPage).coerceAtLeast(1)
                        val chromePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.DKGRAY
                            textSize = 9f
                            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                        }
                        val rulePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.LTGRAY
                            strokeWidth = 0.7f
                        }
                        for (pageIndex in 0 until pageCount) {
                            val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, pageIndex + 1).create())
                            page.canvas.drawText("Console Kadeh  •  Statistics", 30f, 27f, chromePaint)
                            page.canvas.drawLine(30f, 36f, 565f, 36f, rulePaint)
                            page.canvas.save()
                            page.canvas.translate(30f, contentTop.toFloat() - pageIndex * linesPerPage * lineHeight)
                            layout.draw(page.canvas)
                            page.canvas.restore()
                            page.canvas.drawLine(30f, 810f, 565f, 810f, rulePaint)
                            page.canvas.drawText("Page ${pageIndex + 1} of ${pageCount}", 30f, 827f, chromePaint)
                            document.finishPage(page)
                        }
                        contentResolver.openOutputStream(uri)?.use { output -> document.writeTo(output) }
                            ?: error("Cannot open PDF destination")
                    } finally {
                        document.close()
                    }
                }
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, if (result.isSuccess) "گزارش PDF ذخیره شد." else "ساخت یا ذخیره PDF ناموفق بود.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    private var pendingBackupJson: String? = null
    private val backupExporter = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        val json = pendingBackupJson
        pendingBackupJson = null
        if (uri != null && json != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                val result = runCatching {
                    contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        ?: error("Cannot open backup destination")
                }
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, if (result.isSuccess) "پشتیبان کتابخانه ذخیره شد." else "ذخیره پشتیبان ناموفق بود.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    private val backupImporter = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                val result = runCatching {
                    val json = contentResolver.openInputStream(uri)?.use { input ->
                        val buffer = ByteArray(8192)
                        val content = java.io.ByteArrayOutputStream()
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            require(content.size() + count <= 20 * 1024 * 1024) { "Backup too large" }
                            content.write(buffer, 0, count)
                        }
                        content.toString(Charsets.UTF_8.name())
                    } ?: error("Cannot read backup")
                    restoreBackup(json)
                }
                withContext(Dispatchers.Main) {
                    result.onSuccess { added ->
                        Toast.makeText(this@MainActivity, "$added بازی جدید اضافه شد؛ اطلاعات قبلی حفظ شدند. در گوشی دیگر، پوشه بازی‌ها را دوباره انتخاب کن و برای یافتن موارد تکراری بررسی SHA-256 را اجرا کن.", Toast.LENGTH_LONG).show()
                    }.onFailure {
                        Toast.makeText(this@MainActivity, "فایل پشتیبان معتبر نیست یا قابل خواندن نیست.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }
    private val csvExporter = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        val csv = pendingCsvExport
        pendingCsvExport = null
        if (uri != null && csv != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                val result = runCatching {
                    contentResolver.openOutputStream(uri)?.use { output ->
                        output.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                        output.write(csv.toByteArray(Charsets.UTF_8))
                    } ?: error("Cannot open destination")
                }
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, if (result.isSuccess) "فهرست بازی‌ها با موفقیت ذخیره شد." else "ذخیره فایل CSV انجام نشد.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    private val coverPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val gameUri = selectedCoverTarget
        if (uri != null && gameUri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                Toast.makeText(this, "مجوز دسترسی پایدار به تصویر دریافت نشد؛ تصویر دیگری انتخاب کن.", Toast.LENGTH_LONG).show()
                selectedCoverTarget = null
                return@registerForActivityResult
            }
            lifecycleScope.launch(Dispatchers.IO) {
                database.gameDao().updateCover(gameUri, uri.toString())
                withContext(Dispatchers.Main) {
                    val index = scanned.indexOfFirst { it.uri == gameUri }
                    if (index >= 0) scanned[index] = scanned[index].copy(coverUri = uri.toString())
                }
            }
        }
        selectedCoverTarget = null
    }
    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        uri?.let {
            if (scanning) {
                Toast.makeText(this, "اسکن فعلی هنوز تمام نشده؛ پس از پایان دوباره پوشه را انتخاب کن.", Toast.LENGTH_LONG).show()
                return@registerForActivityResult
            }
            try {
                contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                Toast.makeText(this, "مجوز دسترسی پایدار به پوشه دریافت نشد؛ پوشه دیگری انتخاب کن.", Toast.LENGTH_LONG).show()
                return@registerForActivityResult
            }
            scanFolder(it)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ConsoleKadehScreen(
                scanned, scanning, selectedFolder, discSetIssues, zeroByteFileUris, unreadableFileUris, healthFileLabels, exactDuplicateReport, exactDuplicateProgress,
                coverSearching, coverCandidates, coverSearchError,
                libraryStats, libraryStatsLoading,
                { dismissLibraryStats() },
                { picker.launch(null) },
                { rescanSavedFolder() },
                { uri -> openGameWithInstalledApp(uri) },
                { uri -> getFileInfo(uri) },
                { group -> compareDuplicateFiles(group) },
                { findExactDuplicateFiles() },
                { exactDuplicateReport = null },
                { report -> exportExactDuplicateReportCsv(report) },
                { exactDuplicateScanJob?.cancel() },
                { gameUri -> selectedCoverTarget = gameUri; coverPicker.launch(arrayOf("image/*")) },
                { uri -> removeGameCover(uri) },
                { gameUri, name -> searchOnlineCovers(gameUri, name) },
                { candidate -> saveOnlineCover(candidate) },
                { coverCandidates = emptyList(); coverSearchError = null },
                { uri, favorite -> setFavorite(uri, favorite) },
                { uri, system -> setGameSystem(uri, system) },
                { uri, name -> setGameName(uri, name) },
                { uri, notes -> setGameNotes(uri, notes) },
                { uri, collection -> setGameCollection(uri, collection) },
                { uri -> removeFromLibrary(uri) },
                { shareLibraryCatalog() },
                { exportLibraryCsv() },
                { exportLibraryBackup() },
                { backupImporter.launch(arrayOf("application/json", "text/*", "*/*")) },
                { cleanupUnusedCoverCache() },
                { loadLibraryStats() },
                { exportLibraryStatsCsv() },
                { exportLibraryStatsPdf() },
                { uris, favorite -> setFavoritesBulk(uris, favorite) },
                { uris -> removeGamesBulk(uris) },
                { uris -> shareSelectedGames(uris) },
                { uris -> exportSelectedGamesCsv(uris) },
                { uris -> exportSelectedGamesBackup(uris) },
                { uris, system -> setGameSystemsBulk(uris, system) },
                { uris, prefix -> addBulkNamePrefix(uris, prefix) },
                { uris, suffix -> addBulkNameSuffix(uris, suffix) },
                { uris -> restoreBulkOriginalNames(uris) },
                { uris, oldText, newText -> replaceBulkNameText(uris, oldText, newText) },
                { uris, notes -> setGameNotesBulk(uris, notes) },
                { uris, collection -> setGameCollectionsBulk(uris, collection) },
                { uri, status -> setGameStatus(uri, status) },
                { uris, status -> setGameStatusesBulk(uris, status) },
                { uri, rating -> setGameRating(uri, rating) },
                { uri, minutes -> setGamePlayTime(uri, minutes) }
            )
        }
        lifecycleScope.launch(Dispatchers.IO) {
            val cached = database.gameDao().getAll().mapNotNull { entity ->
                val system = runCatching { ConsoleSystem.valueOf(entity.system) }.getOrNull()
                system?.let {
                    val discs = entity.discUris.split("\n").filter { value -> value.isNotBlank() }.ifEmpty { listOf(entity.uri) }
                    DetectedGame(entity.customName ?: entity.name, it, entity.extension, entity.uri, discs, entity.coverUri, entity.favorite, entity.manualSystem, entity.customName, entity.notes, entity.collection, entity.status, entity.rating, entity.playTimeMinutes, entity.lastPlayedAt)
                }
            }
            withContext(Dispatchers.Main) { scanned.clear(); scanned.addAll(cached) }
            val savedTree = preferences.getString("library_tree_uri", null)?.let(Uri::parse)
            if (savedTree != null) {
                withContext(Dispatchers.Main) {
                    selectedFolder = savedTree.lastPathSegment ?: "پوشه ذخیره‌شده"
                }
                runCatching { scanFolder(savedTree) }
            }
        }
    }


    private fun searchOnlineCovers(gameUri: String, gameName: String) {
        selectedCoverTarget = gameUri
        coverCandidates = emptyList()
        coverSearchError = null
        coverSearching = true
        lifecycleScope.launch {
            try {
                val consoleTitle = scanned.firstOrNull { it.uri == gameUri }?.system?.title.orEmpty()
                val results = GameCoverRepository.search(gameName, consoleTitle)
                coverCandidates = results
                if (results.isEmpty()) coverSearchError = "تصویر مناسبی پیدا نشد. می‌توانی نام بازی را با عنوان انگلیسی جستجو کنی."
            } catch (_: Exception) {
                coverSearchError = "دریافت تصاویر ممکن نشد. اتصال اینترنت را بررسی کن."
            } finally {
                coverSearching = false
            }
        }
    }

    private fun saveOnlineCover(candidate: CoverCandidate) {
        val gameUri = selectedCoverTarget ?: return
        lifecycleScope.launch {
            try {
                val localUri = GameCoverRepository.download(this@MainActivity, candidate)
                withContext(Dispatchers.IO) {
                    database.gameDao().updateCover(gameUri, localUri)
                }
                withContext(Dispatchers.Main) {
                    val index = scanned.indexOfFirst { it.uri == gameUri }
                    if (index >= 0) scanned[index] = scanned[index].copy(coverUri = localUri)
                    coverCandidates = emptyList()
                    coverSearchError = null
                    Toast.makeText(this@MainActivity, "کاور روی گوشی ذخیره شد.", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(this@MainActivity, "ذخیره کاور انجام نشد؛ دوباره تلاش کن.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun shareLibraryCatalog() {
        if (scanned.isEmpty()) {
            Toast.makeText(this, "کتابخانه خالی است؛ چیزی برای اشتراک‌گذاری وجود ندارد.", Toast.LENGTH_SHORT).show()
            return
        }
        val grouped = scanned.groupBy { it.system.title }.toSortedMap()
        val lines = mutableListOf("فهرست بازی‌های کنسول کده", "تعداد کل: ${scanned.size}", "")
        grouped.forEach { (system, games) ->
            lines += "【$system】"
            games.sortedBy { it.name.lowercase() }.forEach { game ->
                val discs = if (game.discUris.size > 1) " (${game.discUris.size} دیسک)" else ""
                val favorite = if (game.favorite) " ★" else ""
                lines += "• ${game.name} — ${game.extension}$discs$favorite"
            }
            lines += ""
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "فهرست بازی‌های کنسول کده")
            putExtra(Intent.EXTRA_TEXT, lines.joinToString("\n"))
        }
        startActivity(Intent.createChooser(send, "اشتراک‌گذاری فهرست بازی‌ها"))
    }

    private fun shareSelectedGames(uris: List<String>) {
        val selected = scanned.filter { it.uri in uris }
        if (selected.isEmpty()) {
            Toast.makeText(this, "بازی‌ای برای اشتراک‌گذاری انتخاب نشده است.", Toast.LENGTH_SHORT).show()
            return
        }
        val grouped = selected.groupBy { it.system.title }.toSortedMap()
        val lines = mutableListOf("بازی‌های انتخاب‌شده از کنسول کده", "تعداد کل: ${selected.size}", "")
        grouped.forEach { (system, games) ->
            lines += "【$system】"
            games.sortedBy { it.name.lowercase() }.forEach { game ->
                val discs = if (game.discUris.size > 1) " (${game.discUris.size} دیسک)" else ""
                val favorite = if (game.favorite) " ★" else ""
                lines += "• ${game.name} — ${game.extension}$discs$favorite"
            }
            lines += ""
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "بازی‌های انتخاب‌شده از کنسول کده")
            putExtra(Intent.EXTRA_TEXT, lines.joinToString("\n"))
        }
        startActivity(Intent.createChooser(send, "اشتراک‌گذاری بازی‌های انتخاب‌شده"))
    }

    private fun csvEscape(value: String): String {
        // Prevent spreadsheet formula injection while preserving RFC 4180 quoting.
        val firstMeaningful = value.trimStart().firstOrNull()
        val safeValue = if (value.firstOrNull() in listOf('\t', '\r') || firstMeaningful in listOf('=', '+', '-', '@')) "'$value" else value
        return "\"" + safeValue.replace("\"", "\"\"") + "\""
    }

    private fun exportExactDuplicateReportCsv(report: ExactDuplicateReport) {
        val rows = mutableListOf("Group ID,File Name,Console,Format,Size Bytes,SHA-256,SAF URI")
        report.groups.forEachIndexed { groupIndex, group ->
            group.forEach { entry ->
                val game = entry.first
                val fingerprint = entry.second
                val fields = listOf(
                    (groupIndex + 1).toString(), game.name, game.system.title, game.extension,
                    fingerprint.sizeBytes.toString(), fingerprint.sha256, game.uri
                )
                rows += fields.joinToString(",") { csvEscape(it) }
            }
        }
        pendingCsvExport = rows.joinToString("\r\n")
        csvExporter.launch("console-kadeh-exact-duplicates.csv")
    }

    private fun exportLibraryCsv() {
        if (scanned.isEmpty()) {
            Toast.makeText(this, "کتابخانه خالی است؛ چیزی برای خروجی گرفتن وجود ندارد.", Toast.LENGTH_SHORT).show()
            return
        }
        val rows = mutableListOf("Game,Console,Format,Disc count,Favorite")
        scanned.sortedWith(compareBy<DetectedGame> { it.system.title }.thenBy { it.name.lowercase() }).forEach { game ->
            val fields = listOf(
                game.name,
                game.system.title,
                game.extension,
                game.discUris.size.toString(),
                if (game.favorite) "yes" else "no"
            )
            rows += fields.joinToString(",") { csvEscape(it) }
        }
        pendingCsvExport = rows.joinToString("\r\n")
        csvExporter.launch("console-kadeh-library.csv")
    }



    private fun exportSelectedGamesCsv(uris: List<String>) {
        val selected = scanned.filter { it.uri in uris }
        if (selected.isEmpty()) {
            Toast.makeText(this, "بازی‌ای برای خروجی گرفتن انتخاب نشده است.", Toast.LENGTH_SHORT).show()
            return
        }
        val rows = mutableListOf("Game,Console,Format,Disc count,Favorite")
        selected.sortedWith(compareBy<DetectedGame> { it.system.title }.thenBy { it.name.lowercase() }).forEach { game ->
            val fields = listOf(
                game.name,
                game.system.title,
                game.extension,
                game.discUris.size.toString(),
                if (game.favorite) "yes" else "no"
            )
            rows += fields.joinToString(",") { csvEscape(it) }
        }
        pendingCsvExport = rows.joinToString("\r\n")
        csvExporter.launch("console-kadeh-selected-games.csv")
    }

    private fun dismissLibraryStats() {
        libraryStatsJob?.cancel()
        libraryStatsJob = null
        libraryStats = null
        libraryStatsLoading = false
    }

    private fun loadLibraryStats() {
        libraryStatsJob?.cancel()
        libraryStats = null
        libraryStatsLoading = true
        val gamesSnapshot = scanned.toList()
        libraryStatsJob = lifecycleScope.launch(Dispatchers.IO) {
            val uniqueFiles = gamesSnapshot.flatMap { it.discUris }.distinct()
            var totalBytes = 0L
            var knownFiles = 0
            uniqueFiles.forEach { value ->
                val length = runCatching { DocumentFile.fromSingleUri(this@MainActivity, Uri.parse(value))?.length() ?: 0L }.getOrDefault(0L)
                if (length > 0L) {
                    totalBytes += length
                    knownFiles++
                }
            }
            val totalMinutes = gamesSnapshot.sumOf { it.playTimeMinutes.coerceAtLeast(0L) }
            val ratedGames = gamesSnapshot.filter { it.rating in 1..5 }
            val averageRating = if (ratedGames.isNotEmpty()) ratedGames.map { it.rating }.average() else 0.0
            val completed = gamesSnapshot.count { it.status == "COMPLETED" }
            val playing = gamesSnapshot.count { it.status == "PLAYING" }
            val onHold = gamesSnapshot.count { it.status == "ON_HOLD" }
            val backlog = gamesSnapshot.count { it.status == "BACKLOG" }
            val lastPlayed = gamesSnapshot.filter { (it.lastPlayedAt ?: 0L) > 0L }.maxByOrNull { it.lastPlayedAt ?: 0L }
            val topPlayed = gamesSnapshot.filter { it.playTimeMinutes > 0L }
                .sortedByDescending { it.playTimeMinutes }.take(5)
            val libraryUris = gamesSnapshot.map { it.uri }.toSet()
            val launchHistory = database.gameDao().getLaunchHistory().filter { it.gameUri in libraryUris }
            val monthKeyFormat = java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.US)
            val monthLabelFormat = java.text.SimpleDateFormat("yyyy/MM", java.util.Locale.getDefault())
            val monthCalendar = java.util.Calendar.getInstance()
            monthCalendar.set(java.util.Calendar.DAY_OF_MONTH, 1)
            monthCalendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
            monthCalendar.set(java.util.Calendar.MINUTE, 0)
            monthCalendar.set(java.util.Calendar.SECOND, 0)
            monthCalendar.set(java.util.Calendar.MILLISECOND, 0)
            val monthlyLaunches = (5 downTo 0).map { offset ->
                val month = (monthCalendar.clone() as java.util.Calendar).apply {
                    add(java.util.Calendar.MONTH, -offset)
                }
                val key = monthKeyFormat.format(month.time)
                monthLabelFormat.format(month.time) to launchHistory.count { monthKeyFormat.format(java.util.Date(it.launchedAt)) == key }
            }
            val gameNames = gamesSnapshot.associate { it.uri to it.name }
            val mostLaunched = launchHistory.groupingBy { it.gameUri }.eachCount()
                .entries.sortedByDescending { it.value }.take(5)
            val recentLaunches = launchHistory.sortedByDescending { it.launchedAt }.take(10)
            val launchDateFormat = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", java.util.Locale.getDefault())
            val lines = buildList {
                add("━━ نمای کلی کتابخانه ━━")
                add("تعداد بازی‌ها: ${gamesSnapshot.size}")
                add("تعداد فایل‌های دیسک: ${uniqueFiles.size}")
                add("حجم فایل‌های قابل‌اندازه‌گیری: ${formatLibraryBytes(totalBytes)}")
                add("فایل‌های دارای حجم مشخص: $knownFiles از ${uniqueFiles.size}")
                add("")
                add("━━ وضعیت پیشرفت ━━")
                add("تمام‌شده: $completed")
                add("در حال بازی: $playing")
                add("ناتمام / متوقف‌شده: $onHold")
                add("برای بعد: $backlog")
                add("بدون وضعیت: ${gamesSnapshot.count { it.status == "NONE" || it.status.isBlank() }}")
                val completionPercent = if (gamesSnapshot.isNotEmpty()) completed * 100.0 / gamesSnapshot.size else 0.0
                add("درصد تکمیل کل کتابخانه: ${String.format(java.util.Locale.US, "%.1f", completionPercent)}٪")
                add("")
                add("━━ زمان و امتیاز ━━")
                add("مجموع زمان ثبت‌شده: ${totalMinutes / 60} ساعت و ${totalMinutes % 60} دقیقه")
                add("بازی‌های دارای امتیاز: ${ratedGames.size}")
                add("میانگین امتیاز: ${if (ratedGames.isNotEmpty()) String.format(java.util.Locale.US, "%.1f از ۵", averageRating) else "ثبت نشده"}")
                add("آخرین بازی اجراشده: ${lastPlayed?.let { it.name + " — " + android.text.format.DateFormat.format("yyyy/MM/dd HH:mm", java.util.Date(it.lastPlayedAt!!)) } ?: "ثبت نشده"}")
                add("")
                add("━━ تفکیک بر اساس کنسول ━━")
                ConsoleSystem.values().filter { system -> gamesSnapshot.any { it.system == system } }.forEach { system ->
                    val consoleGames = gamesSnapshot.filter { it.system == system }
                    val consoleMinutes = consoleGames.sumOf { it.playTimeMinutes.coerceAtLeast(0L) }
                    add("${system.title}: ${consoleGames.size} بازی، ${consoleMinutes / 60} ساعت و ${consoleMinutes % 60} دقیقه")
                }
                if (topPlayed.isNotEmpty()) {
                    add("")
                    add("━━ بیشترین زمان بازی ━━")
                    topPlayed.forEachIndexed { index, game ->
                        add("${index + 1}. ${game.name}: ${game.playTimeMinutes / 60} ساعت و ${game.playTimeMinutes % 60} دقیقه")
                    }
                }
                add("")
                add("━━ تاریخچه ماهانه تلاش برای اجرا ━━")
                add("این آمار از این نسخه به بعد ثبت می‌شود و به معنی اجرای قطعی شبیه‌ساز نیست.")
                add("مجموع تلاش‌های ثبت‌شده: ${launchHistory.size}")
                monthlyLaunches.forEach { (month, count) -> add("$month: $count بار") }
                if (mostLaunched.isNotEmpty()) {
                    add("")
                    add("━━ بیشترین دفعات تلاش برای اجرا ━━")
                    mostLaunched.forEachIndexed { index, entry ->
                        add("${index + 1}. ${gameNames[entry.key] ?: "بازی حذف‌شده"}: ${entry.value} بار")
                    }
                }
                if (recentLaunches.isNotEmpty()) {
                    add("")
                    add("━━ ۱۰ تلاش اخیر ━━")
                    recentLaunches.forEach { entry ->
                        val title = gameNames[entry.gameUri] ?: "بازی حذف‌شده"
                        add("$title — ${launchDateFormat.format(java.util.Date(entry.launchedAt))}")
                    }
                }
            }
            withContext(Dispatchers.Main) {
                libraryStats = lines.joinToString("\n")
                libraryStatsLoading = false
            }
        }
    }

    private fun exportLibraryStatsCsv() {
        val snapshot = scanned.toList()
        val report = libraryStats
        if (snapshot.isEmpty() || report.isNullOrBlank()) {
            Toast.makeText(this, "ابتدا گزارش آماری را بارگذاری کنید.", Toast.LENGTH_SHORT).show()
            return
        }
        val rows = mutableListOf(
            "Section,Metric,Value",
            listOf("گزارش", "عنوان", "گزارش آماری کنسول کده").joinToString(",") { csvEscape(it) }
        )
        report.lines().forEach { line ->
            if (line.isNotBlank()) {
                val parts = line.split(":", limit = 2)
                val metric = parts.firstOrNull().orEmpty().trim()
                val value = parts.getOrNull(1)?.trim().orEmpty()
                rows += listOf("خلاصه", metric, value).joinToString(",") { csvEscape(it) }
            }
        }
        rows += ""
        rows += listOf("بازی‌ها", "نام", "کنسول", "فرمت", "تعداد دیسک", "وضعیت", "امتیاز", "زمان بازی (دقیقه)", "آخرین تلاش/اجرا", "مجموعه", "علاقه‌مندی", "یادداشت").joinToString(",") { csvEscape(it) }
        val dateFormat = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
        snapshot.sortedWith(compareBy<DetectedGame> { it.system.title }.thenBy { it.name.lowercase() }).forEach { game ->
            val statusLabel = when (game.status) {
                "PLAYING" -> "در حال بازی"
                "COMPLETED" -> "تمام‌شده"
                "ON_HOLD" -> "متوقف‌شده"
                "BACKLOG" -> "برای بعد"
                else -> "بدون وضعیت"
            }
            val fields = listOf(
                "بازی‌ها", game.name, game.system.title, game.extension,
                game.discUris.size.toString(), statusLabel, game.rating.toString(),
                game.playTimeMinutes.coerceAtLeast(0L).toString(),
                game.lastPlayedAt?.let { dateFormat.format(java.util.Date(it)) }.orEmpty(),
                game.collection, if (game.favorite) "بله" else "خیر", game.notes
            )
            rows += fields.joinToString(",") { csvEscape(it) }
        }
        pendingCsvExport = rows.joinToString("\r\n")
        csvExporter.launch("console-kadeh-statistics.csv")
    }

    private fun exportLibraryStatsPdf() {
        val snapshot = scanned.toList()
        val summary = libraryStats
        if (snapshot.isEmpty() || summary.isNullOrBlank()) {
            Toast.makeText(this, "ابتدا گزارش آماری را بارگذاری کنید.", Toast.LENGTH_SHORT).show()
            return
        }
        val dateFormat = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", java.util.Locale.getDefault())
        val gameLines = snapshot.sortedWith(compareBy<DetectedGame> { it.system.title }.thenBy { it.name.lowercase() })
            .mapIndexed { index, game ->
                val status = when (game.status) {
                    "PLAYING" -> "در حال بازی"
                    "COMPLETED" -> "تمام‌شده"
                    "ON_HOLD" -> "متوقف‌شده"
                    "BACKLOG" -> "برای بعد"
                    else -> "بدون وضعیت"
                }
                val lastPlayed = game.lastPlayedAt?.let { dateFormat.format(java.util.Date(it)) } ?: "ثبت نشده"
                "${index + 1}. ${game.name}\n   ${game.system.title} | ${game.extension} | ${game.discUris.size} دیسک\n   وضعیت: $status | امتیاز: ${game.rating}/5 | زمان: ${game.playTimeMinutes} دقیقه\n   آخرین تلاش برای اجرا: $lastPlayed\n   مجموعه: ${game.collection.ifBlank { "بدون مجموعه" }} | علاقه‌مندی: ${if (game.favorite) "بله" else "خیر"}\n   یادداشت: ${game.notes.ifBlank { "—" }}"
            }
        pendingPdfReport = "گزارش آماری کنسول کده\nتاریخ تهیه: ${dateFormat.format(java.util.Date())}\n\n$summary\n\n━━ فهرست کامل بازی‌ها ━━\n\n${gameLines.joinToString("\n\n")}"
        statsPdfExporter.launch("console-kadeh-statistics.pdf")
    }

    private fun formatLibraryBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    private fun cleanupUnusedCoverCache() {
        lifecycleScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val referenced = database.gameDao().getAll()
                    .mapNotNull { it.coverUri }
                    .toSet()
                val directory = java.io.File(filesDir, "game_covers")
                val safeDirectory = directory.canonicalFile
                var deletedCount = 0
                var deletedBytes = 0L
                val files = directory.listFiles().orEmpty()
                files.forEach { file ->
                    val safeFile = runCatching { file.canonicalFile }.getOrNull() ?: return@forEach
                    if (safeFile.parentFile == safeDirectory && safeFile.isFile &&
                        safeFile.extension.equals("img", ignoreCase = true) &&
                        Uri.fromFile(safeFile).toString() !in referenced
                    ) {
                        val length = safeFile.length()
                        if (safeFile.delete()) {
                            deletedCount++
                            deletedBytes += length
                        }
                    }
                }
                deletedCount to deletedBytes
            }
            withContext(Dispatchers.Main) {
                result.onSuccess { (count, bytes) ->
                    val size = when {
                        bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
                        bytes >= 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
                        else -> "$bytes B"
                    }
                    Toast.makeText(this@MainActivity, "$count کاور بلااستفاده پاک شد؛ $size آزاد شد.", Toast.LENGTH_LONG).show()
                }.onFailure {
                    Toast.makeText(this@MainActivity, "پاکسازی کاورها انجام نشد.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun removeGameCover(gameUri: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            database.gameDao().updateCover(gameUri, null)
            withContext(Dispatchers.Main) {
                val index = scanned.indexOfFirst { it.uri == gameUri }
                if (index >= 0) scanned[index] = scanned[index].copy(coverUri = null)
                Toast.makeText(this@MainActivity, "تصویر کاور از بازی جدا شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun exportLibraryBackup() {
        if (scanned.isEmpty()) {
            Toast.makeText(this, "کتابخانه خالی است؛ چیزی برای پشتیبان‌گیری وجود ندارد.", Toast.LENGTH_SHORT).show()
            return
        }
        val games = org.json.JSONArray()
        scanned.forEach { game ->
            games.put(org.json.JSONObject().apply {
                put("uri", game.uri)
                put("name", game.name)
                put("system", game.system.name)
                put("extension", game.extension)
                put("discUris", org.json.JSONArray(game.discUris))
                put("coverUri", game.coverUri ?: org.json.JSONObject.NULL)
                put("favorite", game.favorite)
                put("manualSystem", game.manualSystem)
                put("customName", game.customName ?: org.json.JSONObject.NULL)
                put("notes", game.notes)
                put("collection", game.collection)
                put("status", game.status)
                put("rating", game.rating)
                put("playTimeMinutes", game.playTimeMinutes)
                put("lastPlayedAt", game.lastPlayedAt ?: org.json.JSONObject.NULL)
            })
        }
        val backup = org.json.JSONObject()
            .put("format", "console-kadeh-backup")
            .put("version", 1)
            .put("games", games)
        pendingBackupJson = backup.toString(2)
        backupExporter.launch("console-kadeh-backup.json")
    }

    private fun exportSelectedGamesBackup(uris: List<String>) {
        val selected = scanned.filter { it.uri in uris }
        if (selected.isEmpty()) {
            Toast.makeText(this, "بازی‌ای برای پشتیبان‌گیری انتخاب نشده است.", Toast.LENGTH_SHORT).show()
            return
        }
        val games = org.json.JSONArray()
        selected.forEach { game ->
            games.put(org.json.JSONObject().apply {
                put("uri", game.uri)
                put("name", game.name)
                put("system", game.system.name)
                put("extension", game.extension)
                put("discUris", org.json.JSONArray(game.discUris))
                put("coverUri", game.coverUri ?: org.json.JSONObject.NULL)
                put("favorite", game.favorite)
                put("manualSystem", game.manualSystem)
                put("customName", game.customName ?: org.json.JSONObject.NULL)
                put("notes", game.notes)
                put("collection", game.collection)
                put("status", game.status)
                put("rating", game.rating)
                put("playTimeMinutes", game.playTimeMinutes)
                put("lastPlayedAt", game.lastPlayedAt ?: org.json.JSONObject.NULL)
            })
        }
        val backup = org.json.JSONObject()
            .put("format", "console-kadeh-backup")
            .put("version", 1)
            .put("games", games)
        pendingBackupJson = backup.toString(2)
        backupExporter.launch("console-kadeh-selected-backup.json")
    }

    private suspend fun restoreBackup(content: String): Int {
        require(content.length <= 20 * 1024 * 1024) { "Backup too large" }
        val root = org.json.JSONObject(content)
        require(root.optString("format") == "console-kadeh-backup") { "Wrong backup format" }
        require(root.optInt("version", -1) == 1) { "Unsupported backup version" }
        val array = root.getJSONArray("games")
        require(array.length() in 1..10000) { "Invalid game count" }

        val imported = mutableListOf<GameEntity>()
        val seenUris = mutableSetOf<String>()
        for (index in 0 until array.length()) {
            val item = array.getJSONObject(index)
            val uri = item.getString("uri").trim()
            val name = item.getString("name").trim()
            require(uri.isNotBlank() && uri.length <= 4096) { "Invalid game URI" }
            require(name.isNotBlank() && name.length <= 4096) { "Invalid game name" }
            require(seenUris.add(uri)) { "Duplicate game URI" }

            val systemName = item.getString("system")
            val system = ConsoleSystem.valueOf(systemName)
            val extension = item.getString("extension")
            require(extension.length <= 32) { "Invalid extension" }

            val discArray = item.optJSONArray("discUris")
            require(!item.has("discUris") || discArray != null) { "Invalid disc list" }
            val discs = if (discArray == null || discArray.length() == 0) {
                listOf(uri)
            } else {
                require(discArray.length() <= 100) { "Too many discs" }
                (0 until discArray.length()).map { discIndex ->
                    discArray.getString(discIndex).trim().also { disc ->
                        require(disc.isNotBlank() && disc.length <= 4096) { "Invalid disc URI" }
                    }
                }.distinct()
            }

            fun optionalString(key: String): String? {
                if (!item.has(key) || item.isNull(key)) return null
                return item.getString(key)
            }

            val cover = optionalString("coverUri")
            val custom = optionalString("customName")
            val favorite = if (item.has("favorite")) item.getBoolean("favorite") else false
            val manualSystem = if (item.has("manualSystem")) item.getBoolean("manualSystem") else false
            val notes = optionalString("notes") ?: ""
            val collection = optionalString("collection") ?: ""
            val status = optionalString("status") ?: "NONE"
            require(status in setOf("NONE", "PLAYING", "COMPLETED", "ON_HOLD", "BACKLOG")) {
                "Invalid game status"
            }
            val rating = if (item.has("rating")) item.getInt("rating") else 0
            require(rating in 0..5) { "Invalid rating" }
            val playTimeMinutes = if (item.has("playTimeMinutes")) item.getLong("playTimeMinutes") else 0L
            require(playTimeMinutes >= 0L) { "Invalid play time" }
            val lastPlayedAt = if (!item.has("lastPlayedAt") || item.isNull("lastPlayedAt")) {
                null
            } else {
                item.getLong("lastPlayedAt").also { require(it >= 0L) { "Invalid last played date" } }
            }

            imported += GameEntity(
                uri = uri,
                name = name,
                system = system.name,
                extension = extension,
                discUris = discs.joinToString("\n"),
                coverUri = cover,
                favorite = favorite,
                manualSystem = manualSystem,
                customName = custom,
                notes = notes,
                collection = collection,
                status = status,
                rating = rating,
                playTimeMinutes = playTimeMinutes,
                lastPlayedAt = lastPlayedAt
            )
        }

        // Validate the complete backup before touching the existing library.
        val existing = database.gameDao().getAll()
        val merged = mergeBackupLibrary(existing, imported)
        val addedCount = (merged.size - existing.size).coerceAtLeast(0)
        val restored = merged.map { entity ->
            val system = ConsoleSystem.valueOf(entity.system)
            val discs = entity.discUris.split("\n").filter { it.isNotBlank() }.ifEmpty { listOf(entity.uri) }
            DetectedGame(
                entity.customName ?: entity.name, system, entity.extension, entity.uri, discs,
                entity.coverUri, entity.favorite, entity.manualSystem, entity.customName, entity.notes,
                entity.collection, entity.status, entity.rating, entity.playTimeMinutes, entity.lastPlayedAt
            )
        }

        database.gameDao().replaceLibrary(merged)
        withContext(Dispatchers.Main) {
            scanned.clear()
            scanned.addAll(restored)
        }
        return addedCount
    }

    private fun removeFromLibrary(gameUri: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            database.gameDao().deleteGame(gameUri)
            withContext(Dispatchers.Main) {
                scanned.removeAll { it.uri == gameUri }
                Toast.makeText(this@MainActivity, "بازی از کتابخانه حذف شد؛ فایل اصلی دست‌نخورده باقی ماند.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun setFavoritesBulk(gameUris: List<String>, favorite: Boolean) {
        if (gameUris.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) {
            gameUris.forEach { database.gameDao().updateFavorite(it, favorite) }
            withContext(Dispatchers.Main) {
                gameUris.forEach { uri ->
                    val index = scanned.indexOfFirst { it.uri == uri }
                    if (index >= 0) scanned[index] = scanned[index].copy(favorite = favorite)
                }
                Toast.makeText(this@MainActivity, "${gameUris.size} بازی به‌روزرسانی شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun removeGamesBulk(gameUris: List<String>) {
        if (gameUris.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) {
            gameUris.forEach { database.gameDao().deleteGame(it) }
            withContext(Dispatchers.Main) {
                scanned.removeAll { it.uri in gameUris }
                Toast.makeText(this@MainActivity, "${gameUris.size} بازی از کتابخانه حذف شد؛ فایل‌های اصلی باقی ماندند.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun setFavorite(gameUri: String, favorite: Boolean) {
        lifecycleScope.launch(Dispatchers.IO) {
            database.gameDao().updateFavorite(gameUri, favorite)
            withContext(Dispatchers.Main) {
                val index = scanned.indexOfFirst { it.uri == gameUri }
                if (index >= 0) scanned[index] = scanned[index].copy(favorite = favorite)
            }
        }
    }

    private fun setGameNotesBulk(gameUris: List<String>, notes: String) {
        if (gameUris.isEmpty()) return
        val cleanNotes = notes.trim()
        lifecycleScope.launch(Dispatchers.IO) {
            val entities = database.gameDao().getAll().filter { it.uri in gameUris }
            entities.forEach { entity -> database.gameDao().updateNotes(entity.uri, cleanNotes) }
            withContext(Dispatchers.Main) {
                entities.forEach { entity ->
                    val index = scanned.indexOfFirst { it.uri == entity.uri }
                    if (index >= 0) scanned[index] = scanned[index].copy(notes = cleanNotes)
                }
                Toast.makeText(this@MainActivity, "یادداشت ${entities.size} بازی به‌روزرسانی شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setGameNotes(gameUri: String, notes: String) {
        val cleanNotes = notes.trim()
        lifecycleScope.launch(Dispatchers.IO) {
            database.gameDao().updateNotes(gameUri, cleanNotes)
            withContext(Dispatchers.Main) {
                val index = scanned.indexOfFirst { it.uri == gameUri }
                if (index >= 0) scanned[index] = scanned[index].copy(notes = cleanNotes)
                Toast.makeText(this@MainActivity, "یادداشت بازی ذخیره شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setGameStatus(gameUri: String, status: String) {
        val safeStatus = status.takeIf { it in setOf("NONE", "PLAYING", "COMPLETED", "ON_HOLD", "BACKLOG") } ?: "NONE"
        lifecycleScope.launch(Dispatchers.IO) {
            database.gameDao().updateGameStatus(gameUri, safeStatus)
            withContext(Dispatchers.Main) {
                val index = scanned.indexOfFirst { it.uri == gameUri }
                if (index >= 0) scanned[index] = scanned[index].copy(status = safeStatus)
                Toast.makeText(this@MainActivity, "وضعیت بازی ذخیره شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setGameRating(gameUri: String, rating: Int) {
        val safeRating = rating.coerceIn(0, 5)
        lifecycleScope.launch(Dispatchers.IO) {
            database.gameDao().updateRating(gameUri, safeRating)
            withContext(Dispatchers.Main) {
                val index = scanned.indexOfFirst { it.uri == gameUri }
                if (index >= 0) scanned[index] = scanned[index].copy(rating = safeRating)
            }
        }
    }

    private fun setGamePlayTime(gameUri: String, minutes: Long) {
        val safeMinutes = minutes.coerceAtLeast(0L).coerceAtMost(10_000_000L)
        lifecycleScope.launch(Dispatchers.IO) {
            database.gameDao().updatePlayTime(gameUri, safeMinutes)
            withContext(Dispatchers.Main) {
                val index = scanned.indexOfFirst { it.uri == gameUri }
                if (index >= 0) scanned[index] = scanned[index].copy(playTimeMinutes = safeMinutes)
                Toast.makeText(this@MainActivity, "زمان بازی ذخیره شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun recordGameLaunch(gameUri: String) {
        val timestamp = System.currentTimeMillis()
        lifecycleScope.launch(Dispatchers.IO) {
            database.gameDao().updateLastPlayed(gameUri, timestamp)
            database.gameDao().insertLaunch(GameLaunchEntity(gameUri = gameUri, launchedAt = timestamp))
            withContext(Dispatchers.Main) {
                val index = scanned.indexOfFirst { it.uri == gameUri }
                if (index >= 0) scanned[index] = scanned[index].copy(lastPlayedAt = timestamp)
            }
        }
    }

    private fun setGameStatusesBulk(gameUris: List<String>, status: String) {
        val targets = gameUris.distinct()
        val safeStatus = status.takeIf { it in setOf("NONE", "PLAYING", "COMPLETED", "ON_HOLD", "BACKLOG") } ?: "NONE"
        if (targets.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) {
            targets.forEach { database.gameDao().updateGameStatus(it, safeStatus) }
            withContext(Dispatchers.Main) {
                targets.forEach { uri ->
                    val index = scanned.indexOfFirst { it.uri == uri }
                    if (index >= 0) scanned[index] = scanned[index].copy(status = safeStatus)
                }
                Toast.makeText(this@MainActivity, "وضعیت ${targets.size} بازی به‌روزرسانی شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setGameCollectionsBulk(gameUris: List<String>, collection: String) {
        val targets = gameUris.distinct()
        val cleanCollection = collection.trim().take(48)
        if (targets.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) {
            targets.forEach { uri -> database.gameDao().updateCollection(uri, cleanCollection) }
            withContext(Dispatchers.Main) {
                targets.forEach { uri ->
                    val index = scanned.indexOfFirst { it.uri == uri }
                    if (index >= 0) scanned[index] = scanned[index].copy(collection = cleanCollection)
                }
                Toast.makeText(
                    this@MainActivity,
                    if (cleanCollection.isBlank()) "مجموعه ${targets.size} بازی پاک شد." else "${targets.size} بازی به مجموعه «$cleanCollection» منتقل شد.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun setGameCollection(gameUri: String, collection: String) {
        val cleanCollection = collection.trim().take(48)
        lifecycleScope.launch(Dispatchers.IO) {
            database.gameDao().updateCollection(gameUri, cleanCollection)
            withContext(Dispatchers.Main) {
                val index = scanned.indexOfFirst { it.uri == gameUri }
                if (index >= 0) scanned[index] = scanned[index].copy(collection = cleanCollection)
                Toast.makeText(this@MainActivity, if (cleanCollection.isBlank()) "بازی از مجموعه جدا شد." else "بازی به مجموعه «$cleanCollection» اضافه شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setGameName(gameUri: String, name: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val current = database.gameDao().getAll().firstOrNull { it.uri == gameUri } ?: return@launch
            val cleanName = name.trim()
            val customName = cleanName.takeIf { it.isNotBlank() && it != current.name }
            database.gameDao().updateCustomName(gameUri, customName)
            withContext(Dispatchers.Main) {
                val index = scanned.indexOfFirst { it.uri == gameUri }
                if (index >= 0) scanned[index] = scanned[index].copy(name = customName ?: current.name, customName = customName)
                Toast.makeText(this@MainActivity, "نام بازی ذخیره شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun addBulkNamePrefix(gameUris: List<String>, prefix: String) {
        val cleanPrefix = prefix.trim()
        if (gameUris.isEmpty() || cleanPrefix.isBlank()) return
        lifecycleScope.launch(Dispatchers.IO) {
            val entities = database.gameDao().getAll().filter { it.uri in gameUris }
            val updatedNames = entities.mapNotNull { entity ->
                val currentName = entity.customName ?: entity.name
                if (currentName.startsWith(cleanPrefix, ignoreCase = true)) null
                else entity.uri to "$cleanPrefix $currentName"
            }
            updatedNames.forEach { (uri, name) -> database.gameDao().updateCustomName(uri, name) }
            withContext(Dispatchers.Main) {
                updatedNames.forEach { (uri, name) ->
                    val index = scanned.indexOfFirst { it.uri == uri }
                    if (index >= 0) scanned[index] = scanned[index].copy(name = name, customName = name)
                }
                Toast.makeText(this@MainActivity, "پیشوند به ${updatedNames.size} بازی اضافه شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun addBulkNameSuffix(gameUris: List<String>, suffix: String) {
        val cleanSuffix = suffix.trim()
        if (gameUris.isEmpty() || cleanSuffix.isBlank()) return
        lifecycleScope.launch(Dispatchers.IO) {
            val entities = database.gameDao().getAll().filter { it.uri in gameUris }
            val updatedNames = entities.mapNotNull { entity ->
                val currentName = entity.customName ?: entity.name
                if (currentName.endsWith(cleanSuffix, ignoreCase = true)) null
                else entity.uri to "$currentName $cleanSuffix"
            }
            updatedNames.forEach { (uri, name) -> database.gameDao().updateCustomName(uri, name) }
            withContext(Dispatchers.Main) {
                updatedNames.forEach { (uri, name) ->
                    val index = scanned.indexOfFirst { it.uri == uri }
                    if (index >= 0) scanned[index] = scanned[index].copy(name = name, customName = name)
                }
                Toast.makeText(this@MainActivity, "پسوند به ${updatedNames.size} بازی اضافه شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun restoreBulkOriginalNames(gameUris: List<String>) {
        if (gameUris.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) {
            val entities = database.gameDao().getAll().filter { it.uri in gameUris && it.customName != null }
            entities.forEach { entity -> database.gameDao().updateCustomName(entity.uri, null) }
            withContext(Dispatchers.Main) {
                entities.forEach { entity ->
                    val index = scanned.indexOfFirst { it.uri == entity.uri }
                    if (index >= 0) scanned[index] = scanned[index].copy(name = entity.name, customName = null)
                }
                Toast.makeText(this@MainActivity, "نام اصلی ${entities.size} بازی بازگردانی شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun replaceBulkNameText(gameUris: List<String>, oldText: String, newText: String) {
        val searchText = oldText.trim()
        if (gameUris.isEmpty() || searchText.isBlank()) return
        lifecycleScope.launch(Dispatchers.IO) {
            val entities = database.gameDao().getAll().filter { it.uri in gameUris }
            val updates = entities.mapNotNull { entity ->
                val currentName = entity.customName ?: entity.name
                if (!currentName.contains(searchText, ignoreCase = true)) null
                else {
                    val replaced = currentName.replace(searchText, newText.trim(), ignoreCase = true).trim()
                    entity.uri to (replaced.takeIf { it.isNotBlank() && it != entity.name })
                }
            }
            updates.forEach { (uri, name) -> database.gameDao().updateCustomName(uri, name) }
            withContext(Dispatchers.Main) {
                updates.forEach { (uri, name) ->
                    val index = scanned.indexOfFirst { it.uri == uri }
                    if (index >= 0) {
                        val originalName = database.gameDao().getAll().firstOrNull { it.uri == uri }?.name ?: scanned[index].name
                        scanned[index] = scanned[index].copy(name = name ?: originalName, customName = name)
                    }
                }
                Toast.makeText(this@MainActivity, "نام ${updates.size} بازی به‌روزرسانی شد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setGameSystemsBulk(gameUris: List<String>, system: ConsoleSystem) {
        if (gameUris.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) {
            database.gameDao().updateSystems(gameUris, system.name)
            withContext(Dispatchers.Main) {
                gameUris.forEach { uri ->
                    val index = scanned.indexOfFirst { it.uri == uri }
                    if (index >= 0) scanned[index] = scanned[index].copy(system = system, manualSystem = true)
                }
                Toast.makeText(this@MainActivity, "کنسول ${gameUris.size} بازی به ${system.title} تغییر کرد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setGameSystem(gameUri: String, system: ConsoleSystem) {
        lifecycleScope.launch(Dispatchers.IO) {
            database.gameDao().updateSystem(gameUri, system.name)
            withContext(Dispatchers.Main) {
                val index = scanned.indexOfFirst { it.uri == gameUri }
                if (index >= 0) scanned[index] = scanned[index].copy(system = system)
                Toast.makeText(this@MainActivity, "کنسول بازی به ${system.title} تغییر کرد.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun rescanSavedFolder() {
        val savedTree = preferences.getString("library_tree_uri", null)?.let(Uri::parse)
        if (savedTree == null) {
            Toast.makeText(this, "ابتدا پوشه بازی‌ها را انتخاب کنید.", Toast.LENGTH_SHORT).show()
        } else {
            scanFolder(savedTree)
        }
    }

    private fun compareDuplicateFiles(group: List<DetectedGame>) {
        if (group.size < 2) return
        Toast.makeText(this, "محاسبه هش فایل‌ها آغاز شد؛ لطفاً منتظر بمانید.", Toast.LENGTH_LONG).show()
        lifecycleScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val fingerprints = mutableListOf<Pair<DetectedGame, FileFingerprint>>()
                var unreadable = 0
                group.forEach { game ->
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val fingerprint = try {
                        val uri = Uri.parse(game.uri)
                        val document = DocumentFile.fromSingleUri(this@MainActivity, uri)
                            ?: error("File metadata unavailable")
                        check(document.exists() && document.isFile) { "File is unavailable" }
                        contentResolver.openInputStream(uri)?.use { input -> FileFingerprint.fromStream(input) }
                            ?: error("Cannot open file")
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                    if (fingerprint == null) unreadable++ else fingerprints += game to fingerprint
                }
                val exactGroups = fingerprints.groupBy { it.second }.values.filter { it.size > 1 }
                Triple(exactGroups, unreadable, fingerprints.size)
            }
            val exactGroups = outcome.first
            val unreadable = outcome.second
            val checked = outcome.third
            val message = buildString {
                append("بررسی SHA-256 تمام شد: ").append(checked).append(" فایل بررسی شد.")
                if (exactGroups.isEmpty()) append(" فایل کاملاً یکسانی پیدا نشد.")
                else {
                    append(" ").append(exactGroups.size).append(" گروه با محتوای کاملاً یکسان پیدا شد: ")
                    append(exactGroups.joinToString("؛ ") { matches -> matches.joinToString(" = ") { it.first.name } })
                }
                if (unreadable > 0) append(" ").append(unreadable).append(" فایل قابل خواندن نبود.")
                append(" هیچ فایلی تغییر یا حذف نشد.")
            }
            Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
        }
    }
    private fun findExactDuplicateFiles() {
        if (exactDuplicateScanJob?.isActive == true) return
        exactDuplicateReport = null
        val snapshot = ExactDuplicateDetector.filesToFingerprint(scanned.toList(), cueTrackUrisByCueUri)
        if (snapshot.size < 2) {
            Toast.makeText(this, "برای مقایسه، حداقل دو فایل لازم است.", Toast.LENGTH_SHORT).show()
            return
        }
        exactDuplicateProgress = "در حال بررسی اندازه فایل‌ها…"
        exactDuplicateScanJob = lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val candidates = mutableListOf<Pair<DetectedGame, Long>>()
                    var unknownSize = 0
                    var unreadable = 0
                    snapshot.forEach { game ->
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val document = DocumentFile.fromSingleUri(this@MainActivity, Uri.parse(game.uri))
                        if (document == null || !document.exists() || !document.isFile) {
                            unknownSize++
                            return@forEach
                        }
                        if (!document.canRead()) {
                            unreadable++
                            return@forEach
                        }
                        val size = document.length()
                        if (size < 0L) unknownSize++ else candidates += game to size
                    }
                    // Zero-byte files have a known size and a valid SHA-256 fingerprint too.
                    val hashGroups = candidates.groupBy { it.second }.values.filter { it.size > 1 }
                    val totalToHash = hashGroups.sumOf { it.size }
                    withContext(Dispatchers.Main) {
                        exactDuplicateProgress = "در حال محاسبه SHA-256: ۰ از $totalToHash فایل"
                    }
                    val fingerprints = mutableListOf<Pair<DetectedGame, FileFingerprint>>()
                    var checked = 0
                    var processed = 0
                    hashGroups.forEach { sameSize ->
                        sameSize.forEach { (game, _) ->
                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                            try {
                                val fingerprint = contentResolver.openInputStream(Uri.parse(game.uri))?.use { FileFingerprint.fromStream(it) }
                                    ?: error("Cannot open file")
                                fingerprints += game to fingerprint
                                checked++
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                unreadable++
                            } finally {
                                processed++
                                withContext(Dispatchers.Main) {
                                    exactDuplicateProgress = "در حال محاسبه SHA-256: $processed از $totalToHash فایل"
                                }
                            }
                        }
                    }
                    val groups = ExactDuplicateDetector.findGroups(fingerprints)
                    val reclaimable = ExactDuplicateDetector.potentialReclaimableBytes(groups)
                    Triple(groups, Triple(checked, unreadable, unknownSize), reclaimable)
                }
                exactDuplicateReport = ExactDuplicateReport(
                    groups = result.first,
                    checkedCount = result.second.first,
                    unreadableCount = result.second.second,
                    unknownSizeCount = result.second.third,
                    potentialReclaimableBytes = result.third
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                Toast.makeText(this@MainActivity, "جستجوی SHA-256 لغو شد؛ هیچ فایلی تغییر نکرد.", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(this@MainActivity, "بررسی فایل‌ها کامل نشد؛ دسترسی فایل‌ها را بررسی کن.", Toast.LENGTH_LONG).show()
            } finally {
                exactDuplicateProgress = null
                exactDuplicateScanJob = null
            }
        }
    }
    private fun getFileInfo(uriString: String): String {
        val document = DocumentFile.fromSingleUri(this, Uri.parse(uriString))
        val name = document?.name ?: "نامشخص"
        val bytes = document?.length() ?: -1L
        val size = when {
            bytes < 0L -> "حجم نامشخص"
            bytes >= 1024L * 1024L * 1024L -> String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
            bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            bytes >= 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
        return "نام فایل: $name\nحجم: $size"
    }

    private fun openGameWithInstalledApp(uriString: String) {
        val uri = Uri.parse(uriString)
        // Most Android emulator file handlers register application/octet-stream.
        // Keep the content URI and its temporary read grant; never copy or upload game data.
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/octet-stream")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri("game file", uri)
        }
        try {
            startActivity(Intent.createChooser(intent, "انتخاب شبیه‌ساز"))
            recordGameLaunch(uriString)
        } catch (_: android.content.ActivityNotFoundException) {
            // A few apps register only wildcard MIME handlers.
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "*/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri("game file", uri)
            }
            try {
                startActivity(Intent.createChooser(fallback, "انتخاب شبیه‌ساز"))
                recordGameLaunch(uriString)
            } catch (_: android.content.ActivityNotFoundException) {
                Toast.makeText(this, "برنامه سازگار برای باز کردن این فایل پیدا نشد.", Toast.LENGTH_LONG).show()
            }
        } catch (_: Exception) {
            Toast.makeText(this, "امکان باز کردن فایل وجود ندارد.", Toast.LENGTH_LONG).show()
        }
    }

    // Read only the small prefix needed for format signatures; never load the game image itself.
    private fun readHeader(uri: Uri): ByteArray? = runCatching {
        contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(0x104)
            var offset = 0
            while (offset < buffer.size) {
                val count = input.read(buffer, offset, buffer.size - offset)
                if (count <= 0) break
                offset += count
            }
            if (offset == 0) null else buffer.copyOf(offset)
        }
    }.getOrNull()

    private fun scanFolder(uri: Uri) {
        // Ignore duplicate requests while a scan is already in progress.
        if (scanning) return
        scanning = true
        lifecycleScope.launch(Dispatchers.IO) {
            val found = mutableListOf<DetectedGame>()
            val cueParentByUri = mutableMapOf<String, String>()
            val foundCueTrackUrisByCueUri = mutableMapOf<String, List<Pair<String, String>>>()
            fun readCueReferences(cue: DocumentFile): Set<String> {
                check(cue.exists() && cue.isFile && cue.canRead()) {
                    "A CUE sheet is unavailable or unreadable"
                }
                val text = contentResolver.openInputStream(cue.uri)?.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    var total = 0
                    val maxBytes = 1024 * 1024
                    while (total < maxBytes) {
                        val count = input.read(buffer, 0, minOf(buffer.size, maxBytes - total))
                        if (count < 0) break
                        if (count == 0) continue
                        output.write(buffer, 0, count)
                        total += count
                    }
                    // Do not silently parse a truncated CUE file: it could hide the wrong BIN.
                    check(total < maxBytes || input.read() < 0) {
                        "CUE sheet exceeds the supported 1 MiB size limit"
                    }
                    output.toString(Charsets.UTF_8.name())
                } ?: error("Cannot open CUE sheet")
                return CueSheetParser.referencedSiblingFileNames(text)
            }

            // Snapshot SAF metadata once per child. DocumentFile properties can cross
            // the DocumentsProvider boundary, so repeated name/type lookups add avoidable I/O.
            data class ScannedChild(
                val document: DocumentFile,
                val name: String?,
                val isDirectory: Boolean,
                val isFile: Boolean
            )

            val zeroByteUris = mutableSetOf<String>()
            val unreadableUris = mutableSetOf<String>()
            val healthLabels = linkedMapOf<String, String>()

            fun probeFileHealth(file: DocumentFile, label: String) {
                val fileUri = file.uri.toString()
                // A track can be referenced by more than one CUE sheet; inspect each URI once.
                if (healthLabels.putIfAbsent(fileUri, label) != null) return
                val firstByte = runCatching {
                    contentResolver.openInputStream(file.uri)?.use { it.read() }
                        ?: error("DocumentProvider returned no input stream")
                }
                if (firstByte.isFailure) unreadableUris += fileUri
                else if (firstByte.getOrThrow() == -1) zeroByteUris += fileUri
            }

            fun walk(dir: DocumentFile) {
                // A partially readable tree must never be committed as a complete scan.
                check(dir.exists() && dir.isDirectory && dir.canRead()) {
                    "A library subfolder is unavailable or unreadable"
                }
                val children = dir.listFiles().map { child ->
                    ScannedChild(child, child.name, child.isDirectory, child.isFile)
                }
                val cueReferencesByUri = children
                    .filter { it.isFile && it.name?.substringAfterLast('.', "")?.equals("cue", true) == true }
                    .associate { child ->
                        child.document.uri.toString() to readCueReferences(child.document)
                    }
                val referencedCueFileNames = cueReferencesByUri.values.flatten().toSet()
                cueReferencesByUri.forEach { (cueUri, referencedNames) ->
                    foundCueTrackUrisByCueUri[cueUri] = children
                        .filter { it.isFile && it.name in referencedNames }
                        .mapNotNull { sibling -> sibling.name?.let { it to sibling.document.uri.toString() } }
                }

                children.forEach { child ->
                    val file = child.document
                    if (child.isDirectory) walk(file)
                    else if (child.isFile) {
                        val fileName = child.name ?: ""
                        val extension = fileName.substringAfterLast('.', "").lowercase()
                        // Probe every file referenced by a CUE (including hidden BIN/WAV tracks)
                        // without exposing those supporting tracks as separate games.
                        if (fileName in referencedCueFileNames) {
                            probeFileHealth(file, "فایل وابسته به CUE: $fileName")
                        }
                        // A BIN is hidden only when a sibling CUE explicitly references it.
                        // Unreferenced BIN files remain visible so scanning never loses user files.
                        if (extension == "bin" && fileName in referencedCueFileNames) {
                            return@forEach
                        }
                        // Avoid opening every game file: inspect binary headers only when
                        // the extension is shared by multiple console formats.
                        val headerSystem = if (GameFormatDetector.requiresHeaderInspection(fileName)) {
                            readHeader(file.uri)?.let {
                                GameFormatDetector.detectFromHeader(fileName, it)
                            }
                        } else null
                        val system = headerSystem ?: GameFormatDetector.detectByExtension(fileName)
                        if (system != ConsoleSystem.UNKNOWN ||
                            GameFormatDetector.candidates(fileName).isNotEmpty()) {
                            // Probe supported game files too; referenced tracks are already probed above.
                            if (file.uri.toString() !in healthLabels) {
                                probeFileHealth(file, "${fileName.substringBeforeLast('.', fileName)} — ${extension.uppercase()}")
                            }
                            found += DetectedGame(
                                if (extension == "cue") fileName.substringBeforeLast('.', fileName)
                                else GameFormatDetector.cleanTitle(fileName),
                                system, extension.uppercase(), file.uri.toString()
                            )
                            // Keep parent-folder context for every supported format so
                            // numbered ISO/CHD/CSO/RVZ sets are inspected too, not only CUE files.
                            cueParentByUri[file.uri.toString()] = dir.uri.toString()
                        }
                    }
                }
            }
            try {
                // Never replace a populated library when the saved SAF folder is missing,
                // no longer readable, or no longer a directory (for example, revoked access).
                val root = DocumentFile.fromTreeUri(this@MainActivity, uri)
                    ?: error("Selected library folder is unavailable")
                check(root.exists() && root.isDirectory && root.canRead()) {
                    "Selected library folder is unavailable or unreadable"
                }
                walk(root)
                val scannedFiles = found.distinctBy { it.uri }
                val foundDiscSetIssues = DiscGrouping.inspectNumberedSets(scannedFiles, cueParentByUri)
                val unique = DiscGrouping.groupCueDiscs(scannedFiles, cueParentByUri)
                val previousGames = database.gameDao().getAll().associateBy { it.uri }
                val withCovers = unique.map { game ->
                    val previous = previousGames[game.uri]
                    game.copy(name = previous?.customName ?: game.name, system = if (previous?.manualSystem == true) ConsoleSystem.valueOf(previous.system) else game.system, coverUri = previous?.coverUri, favorite = previous?.favorite ?: false, manualSystem = previous?.manualSystem ?: false, customName = previous?.customName, notes = previous?.notes ?: "", collection = previous?.collection ?: "", status = previous?.status ?: "NONE", rating = previous?.rating ?: 0, playTimeMinutes = previous?.playTimeMinutes ?: 0L, lastPlayedAt = previous?.lastPlayedAt)
                }
                val possibleDuplicateCount = DuplicateGameDetector.findPossibleDuplicates(withCovers).sumOf { it.size }
                database.gameDao().replaceLibrary(withCovers.map { game ->
                    GameEntity(game.uri, previousGames[game.uri]?.name ?: game.name, game.system.name, game.extension, game.discUris.joinToString("\n"), game.coverUri, game.favorite, game.manualSystem, game.customName, game.notes, game.collection, game.status, game.rating, game.playTimeMinutes, game.lastPlayedAt)
                })
                withContext(Dispatchers.Main) {
                    // Commit the selected folder only after its scan and database update succeed.
                    preferences.edit().putString("library_tree_uri", uri.toString()).apply()
                    selectedFolder = uri.lastPathSegment ?: "پوشه انتخاب‌شده"
                    scanned.clear()
                    scanned.addAll(withCovers)
                    discSetIssues = foundDiscSetIssues
                    zeroByteFileUris = zeroByteUris
                    unreadableFileUris = unreadableUris
                    healthFileLabels = healthLabels.toMap()
                    cueTrackUrisByCueUri = foundCueTrackUrisByCueUri.toMap()
                    scanning = false
                    val scanWarnings = buildList {
                        if (possibleDuplicateCount > 0) {
                            add("$" + "possibleDuplicateCount مورد مشکوک به تکراری بودن")
                        }
                        if (foundDiscSetIssues.isNotEmpty()) {
                            add(foundDiscSetIssues.size.toString() + " مجموعه چنددیسکی با شماره‌های ناقص یا تکراری")
                        }
                    }
                    if (scanWarnings.isNotEmpty()) {
                        Toast.makeText(
                            this@MainActivity,
                            scanWarnings.joinToString("؛ ") + " پیدا شد. هیچ فایلی حذف یا ادغام نشد.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                // Cancellation is a lifecycle/control-flow event, not a scan failure.
                throw cancelled
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    scanning = false
                    Toast.makeText(this@MainActivity, "اسکن کامل نشد؛ کتابخانه قبلی حفظ شد.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

@Composable
private fun ConsoleKadehScreen(
    games: List<DetectedGame>, scanning: Boolean, folder: String,
    discSetIssues: List<DiscSetIssue>, zeroByteFileUris: Set<String>, unreadableFileUris: Set<String>, healthFileLabels: Map<String, String>,
    exactDuplicateReport: ExactDuplicateReport?, exactDuplicateProgress: String?,
    coverSearching: Boolean, coverCandidates: List<CoverCandidate>, coverSearchError: String?,
    libraryStats: String?, libraryStatsLoading: Boolean,
    onDismissLibraryStats: () -> Unit,
    onPick: () -> Unit, onRescan: () -> Unit, onOpenDisc: (String) -> Unit,
    onFileInfo: (String) -> String,
    onCompareDuplicateFiles: (List<DetectedGame>) -> Unit,
    onFindExactDuplicates: () -> Unit,
    onDismissExactDuplicateReport: () -> Unit,
    onExportExactDuplicateReportCsv: (ExactDuplicateReport) -> Unit,
    onCancelExactDuplicateScan: () -> Unit,
    onChooseCover: (String) -> Unit,
    onRemoveCover: (String) -> Unit,
    onSearchCover: (String, String) -> Unit,
    onSelectOnlineCover: (CoverCandidate) -> Unit,
    onDismissCoverSearch: () -> Unit,
    onToggleFavorite: (String, Boolean) -> Unit,
    onChangeSystem: (String, ConsoleSystem) -> Unit,
    onRenameGame: (String, String) -> Unit,
    onSaveNotes: (String, String) -> Unit,
    onSaveCollection: (String, String) -> Unit,
    onRemoveGame: (String) -> Unit,
    onShareCatalog: () -> Unit,
    onExportCatalog: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onCleanupCoverCache: () -> Unit,
    onLoadLibraryStats: () -> Unit,
    onExportStatsCsv: () -> Unit,
    onExportStatsPdf: () -> Unit,
    onBulkFavorite: (List<String>, Boolean) -> Unit,
    onBulkRemove: (List<String>) -> Unit,
    onBulkShare: (List<String>) -> Unit,
    onBulkExportCsv: (List<String>) -> Unit,
    onBulkExportBackup: (List<String>) -> Unit,
    onBulkChangeSystem: (List<String>, ConsoleSystem) -> Unit,
    onBulkAddNamePrefix: (List<String>, String) -> Unit,
    onBulkAddNameSuffix: (List<String>, String) -> Unit,
    onBulkRestoreNames: (List<String>) -> Unit,
    onBulkReplaceNameText: (List<String>, String, String) -> Unit,
    onBulkSaveNotes: (List<String>, String) -> Unit,
    onBulkAssignCollection: (List<String>, String) -> Unit,
    onSaveGameStatus: (String, String) -> Unit,
    onBulkSaveGameStatus: (List<String>, String) -> Unit,
    onSaveGameRating: (String, Int) -> Unit,
    onSaveGamePlayTime: (String, Long) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var showSettingsPage by remember { mutableStateOf(false) }
    var showLibraryHealth by remember { mutableStateOf(false) }
    var duplicateReviewGroup by remember { mutableStateOf<List<DetectedGame>?>(null) }
    var confirmCleanupCovers by remember { mutableStateOf(false) }
    var selectedGame by remember { mutableStateOf<DetectedGame?>(null) }
    var confirmRemoveGame by remember { mutableStateOf<DetectedGame?>(null) }
    var systemPickerGame by remember { mutableStateOf<DetectedGame?>(null) }
    var renameGame by remember { mutableStateOf<DetectedGame?>(null) }
    var editedGameName by remember { mutableStateOf("") }
    var notesGame by remember { mutableStateOf<DetectedGame?>(null) }
    var editedNotes by remember { mutableStateOf("") }
    var collectionGame by remember { mutableStateOf<DetectedGame?>(null) }
    var editedCollection by remember { mutableStateOf("") }
    var statusGame by remember { mutableStateOf<DetectedGame?>(null) }
    var editedStatus by remember { mutableStateOf("NONE") }
    var ratingGame by remember { mutableStateOf<DetectedGame?>(null) }
    var editedRating by remember { mutableIntStateOf(0) }
    var playTimeGame by remember { mutableStateOf<DetectedGame?>(null) }
    var editedPlayTime by remember { mutableStateOf("") }
    var selectedStatus by remember { mutableStateOf<String?>(null) }
    val statuses = listOf("PLAYING" to "در حال بازی", "COMPLETED" to "تمام‌شده", "ON_HOLD" to "ناتمام / متوقف‌شده", "BACKLOG" to "برای بعد")
    var showBulkStatusDialog by remember { mutableStateOf(false) }
    var bulkStatus by remember { mutableStateOf("PLAYING") }
    var selectedCollection by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<ConsoleSystem?>(null) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var multiDiscOnly by remember { mutableStateOf(false) }
    var missingCoverOnly by remember { mutableStateOf(false) }
    var notesFilter by remember { mutableStateOf(0) } // 0=all, 1=has notes, 2=no notes
    var favoritesFirst by remember { mutableStateOf(false) }
    var sortDescending by remember { mutableStateOf(false) }
    var sortMode by remember { mutableStateOf(0) } // 0=name, 1=console, 2=format, 3=disc count, 4=rating, 5=play time, 6=last played
    var sortMenuExpanded by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    var showLibraryTools by remember { mutableStateOf(false) }
    var showMoreFilters by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val uiPreferences = remember(context) { context.getSharedPreferences("console_kadeh_settings", android.content.Context.MODE_PRIVATE) }
    var compactGrid by remember { mutableStateOf(uiPreferences.getBoolean("compact_cover_grid", false)) }
    var listLayout by remember { mutableStateOf(uiPreferences.getBoolean("list_layout", false)) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedGameUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var bottomDestination by remember { mutableIntStateOf(0) }
    var confirmBulkRemove by remember { mutableStateOf(false) }
    var showBulkSystemPicker by remember { mutableStateOf(false) }
    var showBulkPrefixDialog by remember { mutableStateOf(false) }
    var bulkNamePrefix by remember { mutableStateOf("") }
    var showBulkSuffixDialog by remember { mutableStateOf(false) }
    var bulkNameSuffix by remember { mutableStateOf("") }
    var confirmBulkRestoreNames by remember { mutableStateOf(false) }
    var showBulkReplaceDialog by remember { mutableStateOf(false) }
    var bulkFindText by remember { mutableStateOf("") }
    var bulkReplaceText by remember { mutableStateOf("") }
    var showBulkReplacePreview by remember { mutableStateOf(false) }
    var showBulkNotesDialog by remember { mutableStateOf(false) }
    var bulkNotesText by remember { mutableStateOf("") }
    var showBulkCollectionDialog by remember { mutableStateOf(false) }
    var bulkCollectionName by remember { mutableStateOf("") }
    val filtered = games.filter {
        (selected == null || it.system == selected) &&
        (!favoritesOnly || it.favorite) &&
        (!multiDiscOnly || it.discUris.size > 1) &&
        (!missingCoverOnly || it.coverUri.isNullOrBlank()) &&
        (notesFilter == 0 || (notesFilter == 1 && it.notes.isNotBlank()) || (notesFilter == 2 && it.notes.isBlank())) &&
        (selectedCollection == null || it.collection == selectedCollection) &&
        (selectedStatus == null || it.status == selectedStatus) &&
        (query.isBlank() || it.name.contains(query.trim(), true) ||
            it.extension.contains(query.trim(), true) || it.system.title.contains(query.trim(), true) ||
            it.notes.contains(query.trim(), true))
    }
    val visible = filtered.sortedWith { first, second ->
        val favoriteOrder = if (favoritesFirst) second.favorite.compareTo(first.favorite) else 0
        if (favoriteOrder != 0) favoriteOrder
        else {
            val primaryOrder = when (sortMode) {
                1 -> first.system.title.compareTo(second.system.title, ignoreCase = true)
                2 -> first.extension.compareTo(second.extension, ignoreCase = true)
                3 -> first.discUris.size.compareTo(second.discUris.size)
                4 -> first.rating.compareTo(second.rating)
                5 -> first.playTimeMinutes.compareTo(second.playTimeMinutes)
                6 -> (first.lastPlayedAt ?: 0L).compareTo(second.lastPlayedAt ?: 0L)
                else -> first.name.compareTo(second.name, ignoreCase = true)
            }
            val stableOrder = if (primaryOrder != 0 || sortMode == 0) primaryOrder
                else first.name.compareTo(second.name, ignoreCase = true)
            if (sortDescending) -stableOrder else stableOrder
        }
    }
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Accent, background = Bg, surface = Panel,
        onBackground = Color.White, onSurface = Color.White
    )) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = Panel,
                    drawerContentColor = Color.White
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF202A45)), elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Surface(color = Accent.copy(alpha = 0.20f), shape = RoundedCornerShape(16.dp)) {
                                    Icon(Icons.Default.Gamepad, contentDescription = null, tint = Color(0xFFB9A8FF), modifier = Modifier.padding(12.dp).size(30.dp))
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("دنیای کنسول‌کده", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = Color.White)
                                    Text("کتابخانه بازی‌ها بر اساس کنسول", color = Color(0xFFB9A8FF), style = MaterialTheme.typography.bodySmall)
                                    Text(games.size.toString() + " بازی ثبت‌شده", color = Color.LightGray, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        Text("انتخاب کنسول", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                        Text("برای فیلتر کتابخانه، کنسول موردنظرت را انتخاب کن.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 12.dp))
                        Divider(color = Color(0xFF34415A))
                        NavigationDrawerItem(
                            label = { Text("همه کنسول‌ها", fontWeight = if (selected == null) FontWeight.Bold else FontWeight.Medium) },
                            selected = selected == null,
                            onClick = { selected = null; drawerScope.launch { drawerState.close() } },
                            icon = { Icon(Icons.Default.Gamepad, contentDescription = null, tint = if (selected == null) Color(0xFFB9A8FF) else Color.LightGray) },
                            badge = { Surface(color = if (selected == null) Accent.copy(alpha = 0.28f) else Color(0xFF26334D), shape = RoundedCornerShape(10.dp)) { Text(games.size.toString(), modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp), color = Color.White, fontWeight = FontWeight.Bold) } },
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = Accent.copy(alpha = 0.22f),
                                selectedTextColor = Color.White,
                                unselectedTextColor = Color.LightGray
                            )
                        )
                        (listOf(ConsoleSystem.PS1, ConsoleSystem.PS2, ConsoleSystem.N64, ConsoleSystem.PSP, ConsoleSystem.GAMECUBE, ConsoleSystem.WII, ConsoleSystem.SWITCH, ConsoleSystem.UNKNOWN)).forEach { system ->
                            NavigationDrawerItem(
                                label = { Text(system.title, fontWeight = if (selected == system) FontWeight.Bold else FontWeight.Medium) },
                                selected = selected == system,
                                onClick = { selected = system; drawerScope.launch { drawerState.close() } },
                                icon = { Icon(Icons.Default.Gamepad, contentDescription = null, tint = if (selected == system) Color(0xFFB9A8FF) else Color.LightGray) },
                                badge = { Surface(color = if (selected == system) Accent.copy(alpha = 0.28f) else Color(0xFF26334D), shape = RoundedCornerShape(10.dp)) { Text(games.count { it.system == system }.toString(), modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp), color = Color.White, fontWeight = FontWeight.Bold) } },
                                colors = NavigationDrawerItemDefaults.colors(
                                    selectedContainerColor = Accent.copy(alpha = 0.22f),
                                    selectedTextColor = Color.White,
                                    unselectedTextColor = Color.LightGray
                                )
                            )
                        }
                    }
                }
            }
        ) {
        Scaffold(
            containerColor = Bg,
            bottomBar = {
                if (selected != null && !showSettingsPage) NavigationBar(containerColor = Color(0xFF111A2D), contentColor = Color.White, tonalElevation = 8.dp) {
                    NavigationBarItem(selected = bottomDestination == 0, onClick = {
                        bottomDestination = 0
                        favoritesOnly = false
                        selectedStatus = null
                        selectedCollection = null
                    }, icon = { Icon(Icons.Default.Home, contentDescription = null) }, label = { Text("خانه") }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Color.White, selectedTextColor = Color(0xFFB9A8FF), indicatorColor = Accent.copy(alpha = 0.30f), unselectedIconColor = Color(0xFF8995AD), unselectedTextColor = Color(0xFF9AA6BD)))
                    NavigationBarItem(selected = bottomDestination == 1, onClick = {
                        bottomDestination = 1
                        favoritesOnly = !favoritesOnly
                    }, icon = { Icon(Icons.Default.Favorite, contentDescription = null) }, label = { Text("علاقه‌مندی‌ها") }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Color.White, selectedTextColor = Color(0xFFB9A8FF), indicatorColor = Accent.copy(alpha = 0.30f), unselectedIconColor = Color(0xFF8995AD), unselectedTextColor = Color(0xFF9AA6BD)))
                    NavigationBarItem(selected = bottomDestination == 2, onClick = {
                        bottomDestination = 2
                        sortMode = 6
                        sortDescending = true
                    }, icon = { Icon(Icons.Default.History, contentDescription = null) }, label = { Text("تاریخچه") }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Color.White, selectedTextColor = Color(0xFFB9A8FF), indicatorColor = Accent.copy(alpha = 0.30f), unselectedIconColor = Color(0xFF8995AD), unselectedTextColor = Color(0xFF9AA6BD)))
                    NavigationBarItem(selected = bottomDestination == 3, onClick = {
                        bottomDestination = 3
                        showLibraryTools = !showLibraryTools
                    }, icon = { Icon(Icons.Default.Apps, contentDescription = null) }, label = { Text("بیشتر") }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Color.White, selectedTextColor = Color(0xFFB9A8FF), indicatorColor = Accent.copy(alpha = 0.30f), unselectedIconColor = Color(0xFF8995AD), unselectedTextColor = Color(0xFF9AA6BD)))
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp, vertical = 10.dp)) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF111A2D)),
                    shape = RoundedCornerShape(20.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Accent.copy(alpha = 0.24f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = {
                            if (showSettingsPage) showSettingsPage = false
                            else drawerScope.launch { drawerState.open() }
                        }) {
                            Icon(if (showSettingsPage) Icons.Default.ArrowBack else Icons.Default.Menu, contentDescription = if (showSettingsPage) "بازگشت" else "باز کردن فهرست کنسول‌ها", tint = Accent, modifier = Modifier.size(28.dp))
                        }
                        Icon(Icons.Default.Gamepad, null, tint = Accent, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (showSettingsPage) "تنظیمات" else "کنسول‌کده", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, color = Color.White)
                            Text(if (showSettingsPage) "شخصی‌سازی کتابخانه بازی‌ها" else selected?.title ?: "دنیای بازی‌های کنسولی", color = Color(0xFFB9A8FF), style = MaterialTheme.typography.bodySmall)
                        }
                        if (!showSettingsPage) {
                            IconButton(onClick = { showSettingsPage = true }) {
                                Icon(Icons.Default.Settings, contentDescription = "تنظیمات", tint = Color(0xFFB9A8FF), modifier = Modifier.size(27.dp))
                            }
                        }
                        if (selected != null && !showSettingsPage) {
                            Surface(color = Accent.copy(alpha = 0.16f), shape = RoundedCornerShape(14.dp)) {
                                Text(" ${games.count { it.system == selected }} بازی ", modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp), color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (showSettingsPage) {
                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("مدیریت کتابخانه", color = Color(0xFFC9BCFF), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF121C31)),
                            shape = RoundedCornerShape(20.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Accent.copy(alpha = 0.32f))
                        ) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Default.FolderOpen, null, tint = Color(0xFFFFC857), modifier = Modifier.size(30.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("پوشه بازی‌ها", color = Color.White, fontWeight = FontWeight.Bold)
                                        Text(folder, color = Color(0xFFB9A8FF), style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                    }
                                }
                                Button(
                                    onClick = onPick,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)
                                ) {
                                    Icon(Icons.Default.FolderOpen, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("انتخاب پوشه بازی‌ها")
                                }
                                OutlinedButton(
                                    onClick = onRescan,
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !scanning,
                                    shape = RoundedCornerShape(14.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Accent.copy(alpha = 0.70f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD8D0FF))
                                ) {
                                    Icon(Icons.Default.Search, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (scanning) "در حال اسکن..." else "اسکن مجدد کتابخانه")
                                }
                                if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent)
                            }
                        }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF121C31)),
                            shape = RoundedCornerShape(20.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Accent.copy(alpha = 0.24f))
                        ) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("ظاهر کتابخانه", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = !listLayout,
                                        onClick = { listLayout = false; uiPreferences.edit().putBoolean("list_layout", false).apply() },
                                        label = { Text("نمایش شبکه‌ای") },
                                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent.copy(alpha = 0.30f), selectedLabelColor = Color.White)
                                    )
                                    FilterChip(
                                        selected = listLayout,
                                        onClick = { listLayout = true; uiPreferences.edit().putBoolean("list_layout", true).apply() },
                                        label = { Text("نمایش فهرستی") },
                                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent.copy(alpha = 0.30f), selectedLabelColor = Color.White)
                                    )
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("کاورهای فشرده", color = Color(0xFFD8D0FF))
                                    Switch(
                                        checked = compactGrid,
                                        onCheckedChange = { compactGrid = it; uiPreferences.edit().putBoolean("compact_cover_grid", it).apply() },
                                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Accent)
                                    )
                                }
                            }
                        }
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF121C31)),
                            shape = RoundedCornerShape(20.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Accent.copy(alpha = 0.24f))
                        ) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                Text("ابزارهای کتابخانه", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                OutlinedButton(onClick = onShareCatalog, modifier = Modifier.fillMaxWidth(), enabled = games.isNotEmpty()) { Icon(Icons.Default.Share, null); Spacer(Modifier.width(8.dp)); Text("اشتراک‌گذاری فهرست بازی‌ها") }
                                OutlinedButton(onClick = onExportCatalog, modifier = Modifier.fillMaxWidth(), enabled = games.isNotEmpty()) { Icon(Icons.Default.FileDownload, null); Spacer(Modifier.width(8.dp)); Text("خروجی CSV") }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = onExportBackup, modifier = Modifier.weight(1f), enabled = games.isNotEmpty()) { Text("پشتیبان JSON") }
                                    OutlinedButton(onClick = onImportBackup, modifier = Modifier.weight(1f)) { Text("بازیابی پشتیبان") }
                                }
                                OutlinedButton(onClick = onLoadLibraryStats, modifier = Modifier.fillMaxWidth()) { Text("آمار کتابخانه") }
                                OutlinedButton(onClick = { confirmCleanupCovers = true }, modifier = Modifier.fillMaxWidth()) { Text("پاکسازی کاورهای بلااستفاده") }
                            }
                        }
                    }
                } else if (selected == null) {
                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier.size(210.dp).background(Accent.copy(alpha = 0.12f), RoundedCornerShape(100.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier.size(166.dp).background(Color(0xFF101A35), RoundedCornerShape(84.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Gamepad, contentDescription = null, tint = Color(0xFFBCA8FF), modifier = Modifier.size(104.dp))
                            }
                        }
                        Spacer(Modifier.height(28.dp))
                        Text("کنسول‌کده", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black, color = Color.White)
                        Text("کتابخانه بازی‌های کنسولی شما", color = Color(0xFFB9A8FF), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(24.dp))
                        Text("برای شروع، از منوی کناری یک کنسول را انتخاب کنید.", color = Color(0xFFD4D9E8), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { drawerScope.launch { drawerState.open() } },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)
                        ) {
                            Icon(Icons.Default.Gamepad, null)
                            Spacer(Modifier.width(8.dp))
                            Text("انتخاب کنسول")
                        }
                    }
                } else {
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                    value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("جستجوی بازی‌ها", color = Color(0xFFB9A8FF)) },
                    leadingIcon = { Icon(Icons.Default.Search, null, tint = Accent) },
                    trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { query = "" }) { Text("پاک‌کردن") } },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color(0xFFE5E9F3),
                        focusedContainerColor = Color(0xFF121B2E), unfocusedContainerColor = Color(0xFF121B2E),
                        focusedBorderColor = Accent, unfocusedBorderColor = Color(0xFF46536D),
                        focusedLeadingIconColor = Accent, unfocusedLeadingIconColor = Color(0xFF9AA6BD),
                        cursorColor = Accent
                    )
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = favoritesOnly,
                        onClick = { favoritesOnly = !favoritesOnly },
                        label = { Text("⭐ علاقه‌مندی‌ها (${games.count { it.favorite }})") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color(0xFF18243A),
                            labelColor = Color(0xFFB8C3D8),
                            selectedContainerColor = Accent.copy(alpha = 0.30f),
                            selectedLabelColor = Color.White
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true, selected = favoritesOnly,
                            borderColor = Color(0xFF46536D),
                            selectedBorderColor = Accent.copy(alpha = 0.85f)
                        )
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            TextButton(onClick = { sortMenuExpanded = true }, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFD8D0FF))) {
                                Text("مرتب‌سازی: " + when (sortMode) {
                                    1 -> "کنسول"
                                    2 -> "فرمت"
                                    3 -> "تعداد دیسک"
                                    4 -> "امتیاز"
                                    5 -> "زمان بازی"
                                    6 -> "آخرین اجرا"
                                    else -> "نام"
                                })
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false },
                                containerColor = Color(0xFF18243A)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("بر اساس نام") },
                                    onClick = { sortMode = 0; sortMenuExpanded = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("بر اساس کنسول") },
                                    onClick = { sortMode = 1; sortMenuExpanded = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("بر اساس فرمت") },
                                    onClick = { sortMode = 2; sortMenuExpanded = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("بر اساس تعداد دیسک") },
                                    onClick = { sortMode = 3; sortMenuExpanded = false }
                                )
                                DropdownMenuItem(text = { Text("بر اساس امتیاز") }, onClick = { sortMode = 4; sortMenuExpanded = false })
                                DropdownMenuItem(text = { Text("بر اساس زمان بازی") }, onClick = { sortMode = 5; sortMenuExpanded = false })
                                DropdownMenuItem(text = { Text("بر اساس آخرین اجرا") }, onClick = { sortMode = 6; sortMenuExpanded = false })
                            }
                        }
                        TextButton(onClick = { sortDescending = !sortDescending }, colors = ButtonDefaults.textButtonColors(contentColor = Accent)) {
                            Text(if (sortDescending) "↓ نزولی" else "↑ صعودی")
                        }
                    }
                }
                OutlinedButton(
                    onClick = { showMoreFilters = !showMoreFilters },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD8D0FF))
                ) {
                    Text(
                        if (showMoreFilters) "بستن فیلترهای بیشتر ▲"
                        else "فیلترهای بیشتر و مجموعه‌ها ▼" +
                            if (selectedCollection != null || selectedStatus != null) "  •  فیلتر فعال" else ""
                    )
                }
                if (showMoreFilters) {
                    val collections = games.map { it.collection }.filter { it.isNotBlank() }.distinct().sorted()
                    if (collections.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            item { FilterChip(selected = selectedCollection == null, onClick = { selectedCollection = null }, label = { Text("همه مجموعه‌ها") }, colors = FilterChipDefaults.filterChipColors(containerColor = Color(0xFF18243A), labelColor = Color(0xFFB8C3D8), selectedContainerColor = Accent.copy(alpha = 0.30f), selectedLabelColor = Color.White), border = FilterChipDefaults.filterChipBorder(enabled = true, selected = selectedCollection == null, borderColor = Color(0xFF46536D), selectedBorderColor = Accent)) }
                            items(collections) { name ->
                                FilterChip(selected = selectedCollection == name, onClick = { selectedCollection = if (selectedCollection == name) null else name }, label = { Text(name + " (" + games.count { it.collection == name } + ")") }, colors = FilterChipDefaults.filterChipColors(containerColor = Color(0xFF18243A), labelColor = Color(0xFFB8C3D8), selectedContainerColor = Accent.copy(alpha = 0.30f), selectedLabelColor = Color.White), border = FilterChipDefaults.filterChipBorder(enabled = true, selected = selectedCollection == name, borderColor = Color(0xFF46536D), selectedBorderColor = Accent)) 
                            }
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        item { FilterChip(selected = selectedStatus == null, onClick = { selectedStatus = null }, label = { Text("همه وضعیت‌ها") }, colors = FilterChipDefaults.filterChipColors(containerColor = Color(0xFF18243A), labelColor = Color(0xFFB8C3D8), selectedContainerColor = Accent.copy(alpha = 0.30f), selectedLabelColor = Color.White), border = FilterChipDefaults.filterChipBorder(enabled = true, selected = selectedStatus == null, borderColor = Color(0xFF46536D), selectedBorderColor = Accent)) }
                        items(statuses) { (key, label) ->
                            FilterChip(selected = selectedStatus == key, onClick = { selectedStatus = if (selectedStatus == key) null else key }, label = { Text("$label (${games.count { it.status == key }})") }, colors = FilterChipDefaults.filterChipColors(containerColor = Color(0xFF18243A), labelColor = Color(0xFFB8C3D8), selectedContainerColor = Accent.copy(alpha = 0.30f), selectedLabelColor = Color.White), border = FilterChipDefaults.filterChipBorder(enabled = true, selected = selectedStatus == key, borderColor = Color(0xFF46536D), selectedBorderColor = Accent))
                        }
                    }
    
                }
                val possibleDuplicates = remember(games) { DuplicateGameDetector.findPossibleDuplicates(games) }
                val gamesWithoutCover = remember(games) { games.filter { it.coverUri.isNullOrBlank() } }
                if (games.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { showLibraryHealth = true },
                        shape = RoundedCornerShape(18.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Accent.copy(alpha = 0.42f)),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF121C31)),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("سلامت کتابخانه", style = MaterialTheme.typography.titleMedium, color = Color.White)
                                Text(
                                    "تکراری: ${possibleDuplicates.size} گروه  •  دیسک ناقص: ${discSetIssues.size}  •  بدون کاور: ${gamesWithoutCover.size}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFC5B8FF)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(Accent.copy(alpha = 0.18f), RoundedCornerShape(13.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Search, contentDescription = "گزارش سلامت کتابخانه", tint = Accent)
                            }
                        }
                    }
                }
                if (showLibraryHealth) {
                    AlertDialog(
                        onDismissRequest = { showLibraryHealth = false },
                        title = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .background(Accent.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Search, contentDescription = null, tint = Accent)
                                }
                                Text("گزارش سلامت کتابخانه", color = Color.White)
                            }
                        },
                        text = {
                            Column(
                                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Accent.copy(alpha = 0.30f)),
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFF18243A))
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(13.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("بازی‌های ثبت‌شده", color = Color(0xFFB8C3D8))
                                            Text(games.size.toString(), color = Color.White, fontWeight = FontWeight.Bold)
                                        }
                                        Divider(color = Color(0xFF34415A))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("گروه‌های احتمالا تکراری", color = Color(0xFFB8C3D8))
                                            Text(possibleDuplicates.size.toString(), color = if (possibleDuplicates.isEmpty()) Color(0xFF9FE0B5) else Color(0xFFFFC078), fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Text("بررسی فایل‌های کاملاً یکسان", color = Color(0xFFC5B8FF), fontWeight = FontWeight.SemiBold)
                                if (exactDuplicateProgress == null) {
                                    TextButton(onClick = onFindExactDuplicates, modifier = Modifier.fillMaxWidth()) {
                                        Text("جستجوی فایل‌های کاملاً یکسان با SHA-256")
                                    }
                                } else {
                                    Text(exactDuplicateProgress, color = Color(0xFFB9A8FF), style = MaterialTheme.typography.bodySmall)
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Accent)
                                    TextButton(onClick = onCancelExactDuplicateScan, modifier = Modifier.fillMaxWidth()) {
                                        Text("لغو بررسی", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                                possibleDuplicates.forEach { group ->
                                    TextButton(
                                        onClick = { duplicateReviewGroup = group },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("بررسی «${group.first().name}» — ${group.size} مورد", color = Color(0xFFFFC078))
                                    }
                                }
                                Text("مجموعه‌های دارای شماره دیسک گمشده یا تکراری: ${discSetIssues.size}", color = Color(0xFFC5B8FF), fontWeight = FontWeight.SemiBold)
                                discSetIssues.forEach { issue ->
                                    val details = buildList {
                                        if (issue.missingNumbers.isNotEmpty()) add("گمشده: " + issue.missingNumbers.joinToString("، "))
                                        if (issue.duplicateNumbers.isNotEmpty()) add("تکراری: " + issue.duplicateNumbers.joinToString("، "))
                                    }.joinToString("؛ ")
                                    Text("• ${issue.title}: $details", color = Color(0xFFFFB4AB))
                                }
                                val zeroByteEntries = LibraryHealthReport.entries(zeroByteFileUris, healthFileLabels)
                                val unreadableEntries = LibraryHealthReport.entries(unreadableFileUris, healthFileLabels)
                                Text("فایل‌هایی با حجم صفر طبق گزارش SAF: ${zeroByteEntries.size}", color = if (zeroByteEntries.isEmpty()) Color(0xFF9FE0B5) else Color(0xFFFFB4AB), fontWeight = FontWeight.SemiBold)
                                zeroByteEntries.forEach { entry ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("• ${entry.label}", color = Color(0xFFFFB4AB), modifier = Modifier.weight(1f))
                                        TextButton(onClick = {
                                            showLibraryHealth = false
                                            onOpenDisc(entry.uri)
                                        }) { Text("آزمایش باز کردن") }
                                    }
                                }
                                Text("فایل‌هایی که SAF دسترسی خواندنشان را تأیید نکرد: ${unreadableEntries.size}", color = if (unreadableEntries.isEmpty()) Color(0xFF9FE0B5) else Color(0xFFFFB4AB), fontWeight = FontWeight.SemiBold)
                                unreadableEntries.forEach { entry ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("• ${entry.label}", color = Color(0xFFFFB4AB), modifier = Modifier.weight(1f))
                                        TextButton(onClick = {
                                            showLibraryHealth = false
                                            onOpenDisc(entry.uri)
                                        }) { Text("آزمایش باز کردن") }
                                    }
                                }
                                Text("بازی‌های بدون کاور: ${gamesWithoutCover.size}", color = Color(0xFFC5B8FF), fontWeight = FontWeight.SemiBold)
                                gamesWithoutCover.forEach { Text("• " + it.name, color = Color(0xFFB8C3D8)) }
                                Text("بررسی دسترسی با بازکردن جریان فایل و خواندن حداکثر یک بایت انجام می‌شود؛ اگر جریان فوراً پایان یابد، فایل صفر‌بایتی گزارش می‌شود. خطای بازکردن/خواندن به معنی عدم دسترسی در زمان اسکن است، نه اثبات خرابی. هیچ فایل یا رکوردی خودکار حذف یا تغییر نمی‌شود.", style = MaterialTheme.typography.bodySmall, color = Color.LightGray)
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { showLibraryHealth = false }) {
                                Text("بستن", color = Color(0xFFC5B8FF))
                            }
                        },
                        shape = RoundedCornerShape(24.dp),
                        containerColor = Color(0xFF101A2D),
                        titleContentColor = Color.White,
                        textContentColor = Color(0xFFE0E6F2)
                    )
                }
                exactDuplicateReport?.let { report ->
                    AlertDialog(
                        onDismissRequest = onDismissExactDuplicateReport,
                        title = { Text("گزارش فایل‌های کاملاً یکسان") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val reclaimable = when {
                                    report.potentialReclaimableBytes >= 1024L * 1024L * 1024L ->
                                        String.format(java.util.Locale.US, "%.2f GB", report.potentialReclaimableBytes / (1024.0 * 1024.0 * 1024.0))
                                    else -> String.format(java.util.Locale.US, "%.2f MB", report.potentialReclaimableBytes / (1024.0 * 1024.0))
                                }
                                Text("فایل‌های هش‌شده: ${report.checkedCount}")
                                Text("گروه‌های دارای محتوای یکسان: ${report.groups.size}")
                                Text("فضای بالقوه قابل آزادسازی: $reclaimable")
                                Text("غیرقابل‌خواندن: ${report.unreadableCount}  •  حجم نامشخص: ${report.unknownSizeCount}")
                                Text("هش یکسان SHA-256 یعنی محتوای بایت‌به‌بایت یکسان؛ این نتیجه لزوماً به معنی یکسان‌بودن ساختار بازی یا دیسک‌ها نیست.", style = MaterialTheme.typography.bodySmall, color = Color.LightGray)
                                if (report.groups.isEmpty()) {
                                    Text("هیچ فایل کاملاً یکسانی پیدا نشد.")
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.heightIn(max = 420.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(report.groups.size) { groupIndex ->
                                            val group = report.groups[groupIndex]
                                            Card(
                                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1B263B)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    Modifier.fillMaxWidth().padding(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text("گروه ${groupIndex + 1} — ${group.size} نسخه", color = Color.White, fontWeight = FontWeight.SemiBold)
                                                    Text("حجم هر نسخه: " + String.format(java.util.Locale.US, "%.2f MB", group.first().second.sizeBytes / (1024.0 * 1024.0)), color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                                    group.forEachIndexed { fileIndex, entry ->
                                                        val game = entry.first
                                                        val fingerprint = entry.second
                                                        Divider(color = Color(0xFF34415A))
                                                        Text("${fileIndex + 1}. ${game.name}", color = Color.White)
                                                        Text("کنسول: ${game.system.title}  •  فرمت: ${game.extension}", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                                        Text("SHA-256: ${fingerprint.sha256}", color = Color(0xFFB9A8FF), style = MaterialTheme.typography.bodySmall)
                                                        Text("شناسه SAF / URI: ${game.uri}", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            TextButton(onClick = {
                                                                onDismissExactDuplicateReport()
                                                                onOpenDisc(game.uri)
                                                            }) { Text("باز کردن فایل") }
                                                            TextButton(onClick = {
                                                                onDismissExactDuplicateReport()
                                                                selectedGame = game
                                                            }) { Text("جزئیات بازی") }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                Text("هیچ فایلی حذف، جابه‌جا یا تغییر داده نشده است. URI شناسه دسترسی SAF است و الزاماً مسیر واقعی فایل نیست.", style = MaterialTheme.typography.bodySmall, color = Color.LightGray)
                            }
                        },
                        confirmButton = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { onExportExactDuplicateReportCsv(report) }) { Text("خروجی CSV") }
                                TextButton(onClick = onDismissExactDuplicateReport) { Text("بستن گزارش") }
                            }
                        },
                        containerColor = Panel
                    )
                }
                duplicateReviewGroup?.let { group ->
                    AlertDialog(
                        onDismissRequest = { duplicateReviewGroup = null },
                        title = { Text("مقایسه موارد احتمالا تکراری") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("مقایسه فقط برای کمک به تصمیم‌گیری است. عنوان و کنسول یکسان به‌تنهایی اثبات تکراری‌بودن فایل نیست.")
                                group.forEachIndexed { index, game ->
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1B263B)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            Modifier.fillMaxWidth().padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text("مورد ${index + 1}: ${game.name}", color = Color.White, fontWeight = FontWeight.SemiBold)
                                            Text("کنسول: ${game.system.title}  •  فرمت: ${game.extension}  •  دیسک‌ها: ${game.discUris.size}", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                            Text("کاور: ${if (game.coverUri.isNullOrBlank()) "ندارد" else "دارد"}  •  علاقه‌مندی: ${if (game.favorite) "بله" else "خیر"}", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                            Text("وضعیت: ${game.status}  •  امتیاز: ${game.rating}/5  •  زمان بازی: ${game.playTimeMinutes} دقیقه", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                            Text(onFileInfo(game.uri), color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                            OutlinedButton(
                                                onClick = {
                                                    duplicateReviewGroup = null
                                                    showLibraryHealth = false
                                                    selectedGame = game
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            ) { Text("بازکردن جزئیات این مورد") }
                                        }
                                    }
                                }
                                OutlinedButton(onClick = { onCompareDuplicateFiles(group) }, modifier = Modifier.fillMaxWidth()) {
                                    Text("مقایسه دقیق فایل‌ها با SHA-256")
                                }
                                Text("برای فایل‌های بزرگ ممکن است چند دقیقه زمان لازم باشد. محاسبه فقط با درخواست شما انجام می‌شود.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                Text("هیچ فایل یا رکوردی در این صفحه حذف، ادغام یا بازنویسی نمی‌شود.", color = Color(0xFFFFC078), style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        confirmButton = { TextButton(onClick = { duplicateReviewGroup = null }) { Text("بستن") } },
                        containerColor = Panel
                    )
                }
                OutlinedButton(
                    onClick = { selectedGame = visible.random() },
                    enabled = visible.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("🎲 انتخاب یک بازی تصادفی")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = notesFilter == 1,
                        onClick = { notesFilter = if (notesFilter == 1) 0 else 1 },
                        label = { Text("دارای یادداشت (" + games.count { it.notes.isNotBlank() } + ")") }
                    )
                    FilterChip(
                        selected = notesFilter == 2,
                        onClick = { notesFilter = if (notesFilter == 2) 0 else 2 },
                        label = { Text("بدون یادداشت (" + games.count { it.notes.isBlank() } + ")") }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = missingCoverOnly,
                        onClick = { missingCoverOnly = !missingCoverOnly },
                        label = { Text("بدون کاور (" + games.count { it.coverUri.isNullOrBlank() } + ")") }
                    )
                    FilterChip(
                        selected = multiDiscOnly,
                        onClick = { multiDiscOnly = !multiDiscOnly },
                        label = { Text("چنددیسکی (" + games.count { it.discUris.size > 1 } + ")") }
                    )
                    FilterChip(
                        selected = favoritesFirst,
                        onClick = { favoritesFirst = !favoritesFirst },
                        label = { Text(if (favoritesFirst) "⭐ علاقه‌مندی‌ها در ابتدا" else "نمایش علاقه‌مندی‌ها در ابتدا") }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("نحوه نمایش", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = !listLayout,
                            onClick = { listLayout = false; uiPreferences.edit().putBoolean("list_layout", false).apply() },
                            label = { Text("شبکه‌ای") }
                        )
                        FilterChip(
                            selected = listLayout,
                            onClick = { listLayout = true; uiPreferences.edit().putBoolean("list_layout", true).apply() },
                            label = { Text("فهرستی") }
                        )
                    }
                }
                if (!listLayout) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("اندازه کاورها", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = !compactGrid,
                                onClick = { compactGrid = false; uiPreferences.edit().putBoolean("compact_cover_grid", false).apply() },
                                label = { Text("بزرگ") }
                            )
                            FilterChip(
                                selected = compactGrid,
                                onClick = { compactGrid = true; uiPreferences.edit().putBoolean("compact_cover_grid", true).apply() },
                                label = { Text("فشرده") }
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = {
                        selectionMode = !selectionMode
                        selectedGameUris = emptySet()
                    }, modifier = Modifier.weight(1f)) {
                        Text(if (selectionMode) "پایان انتخاب" else "انتخاب چندتایی")
                    }
                    if (selectionMode) {
                        Text("${selectedGameUris.size} انتخاب", color = Accent)
                        TextButton(onClick = { selectedGameUris = visible.map { it.uri }.toSet() }) { Text("انتخاب همه") }
                    }
                }
                if (selectionMode && selectedGameUris.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onBulkFavorite(selectedGameUris.toList(), true); selectedGameUris = emptySet(); selectionMode = false }, modifier = Modifier.weight(1f)) {
                            Text("افزودن به علاقه‌مندی")
                        }
                        OutlinedButton(onClick = { onBulkFavorite(selectedGameUris.toList(), false); selectedGameUris = emptySet(); selectionMode = false }, modifier = Modifier.weight(1f)) {
                            Text("حذف از علاقه‌مندی")
                        }
                    }
                    OutlinedButton(onClick = { bulkNamePrefix = ""; showBulkPrefixDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("افزودن پیشوند به نام بازی‌ها")
                    }
                    OutlinedButton(onClick = { bulkNameSuffix = ""; showBulkSuffixDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("افزودن پسوند به نام بازی‌ها")
                    }
                    OutlinedButton(onClick = { bulkFindText = ""; bulkReplaceText = ""; showBulkReplaceDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("جایگزینی بخشی از نام بازی‌ها")
                    }
                    OutlinedButton(onClick = { confirmBulkRestoreNames = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("بازگرداندن نام اصلی بازی‌ها")
                    }
                    OutlinedButton(onClick = { bulkNotesText = ""; showBulkNotesDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("ثبت یادداشت برای بازی‌های انتخاب‌شده")
                    }
                    OutlinedButton(onClick = { bulkCollectionName = ""; showBulkCollectionDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("انتقال گروهی به مجموعه")
                    }
                    OutlinedButton(onClick = { showBulkStatusDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("تغییر وضعیت بازی‌های انتخاب‌شده")
                    }
                    OutlinedButton(onClick = { showBulkSystemPicker = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("تغییر کنسول بازی‌های انتخاب‌شده")
                    }
                    OutlinedButton(onClick = { onBulkShare(selectedGameUris.toList()) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("اشتراک‌گذاری انتخاب‌شده‌ها")
                    }
                    OutlinedButton(onClick = { onBulkExportCsv(selectedGameUris.toList()) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.FileDownload, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("خروجی CSV از بازی‌های انتخاب‌شده")
                    }
                    OutlinedButton(onClick = { onBulkExportBackup(selectedGameUris.toList()) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.FileDownload, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("پشتیبان JSON از بازی‌های انتخاب‌شده")
                    }
                    OutlinedButton(onClick = { confirmBulkRemove = true }, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Text("حذف انتخاب‌شده‌ها از کتابخانه")
                    }
                }
                if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                if (listLayout) {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(visible, key = { it.uri }) { game ->
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (selectionMode) {
                                        selectedGameUris = if (game.uri in selectedGameUris) selectedGameUris - game.uri else selectedGameUris + game.uri
                                    } else {
                                        selectedGame = game
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Accent.copy(alpha = 0.28f)),
                                colors = CardDefaults.cardColors(containerColor = Panel)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.size(width = 88.dp, height = 116.dp)
                                            .background(Color(0xFF202B45), RoundedCornerShape(10.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!game.coverUri.isNullOrBlank()) {
                                            AsyncImage(
                                                model = game.coverUri,
                                                contentDescription = "کاور ${game.name}",
                                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                                                contentScale = ContentScale.Crop
                                            )
                                        } else {
                                            Icon(Icons.Default.Gamepad, contentDescription = null, tint = Accent, modifier = Modifier.size(34.dp))
                                        }
                                        if (selectionMode) {
                                            Checkbox(
                                                checked = game.uri in selectedGameUris,
                                                onCheckedChange = { checked ->
                                                    selectedGameUris = if (checked) selectedGameUris + game.uri else selectedGameUris - game.uri
                                                },
                                                modifier = Modifier.align(Alignment.TopStart)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onToggleFavorite(game.uri, !game.favorite) },
                                            modifier = Modifier.align(Alignment.TopEnd)
                                        ) {
                                            Text(if (game.favorite) "⭐" else "☆")
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Text(game.name, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                                        Text(
                                            game.system.title + " • " + game.extension +
                                                if (game.discUris.size > 1) " • ${game.discUris.size} دیسک" else "",
                                            color = Color.LightGray,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        if (game.rating > 0) {
                                            Text("★".repeat(game.rating), color = Color(0xFFFFD166), style = MaterialTheme.typography.labelSmall)
                                        }
                                        if (game.status != "NONE") {
                                            Text(
                                                statuses.firstOrNull { it.first == game.status }?.second ?: "نامشخص",
                                                color = Color(0xFFB9A8FF),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (visible.isEmpty() && !scanning) {
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                                    shape = RoundedCornerShape(24.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFF151E32)),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Surface(color = Accent.copy(alpha = 0.18f), shape = RoundedCornerShape(22.dp)) {
                                            Icon(if (games.isEmpty()) Icons.Default.FolderOpen else Icons.Default.Search, contentDescription = null, tint = Color(0xFFB9A8FF), modifier = Modifier.padding(16.dp).size(48.dp))
                                        }
                                        Text(if (games.isEmpty()) "کتابخانه هنوز خالی است" else "بازی‌ای با این مشخصات پیدا نشد", fontWeight = FontWeight.Bold, color = Color.White, style = MaterialTheme.typography.titleMedium)
                                        if (games.isEmpty()) {
                                            Text("برای شروع، پوشه‌ای را انتخاب کن که فایل‌های بازی در آن قرار دارند.", color = Color.LightGray)
                                            Button(onClick = { showSettingsPage = true }, shape = RoundedCornerShape(14.dp)) {
                                                Icon(Icons.Default.FolderOpen, contentDescription = null)
                                                Spacer(Modifier.width(6.dp))
                                                Text("انتخاب پوشه بازی‌ها")
                                            }
                                        } else {
                                            OutlinedButton(onClick = { query = ""; selected = null }, shape = RoundedCornerShape(14.dp)) { Text("پاک کردن جستجو و فیلتر") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = if (compactGrid) 112.dp else 155.dp),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(visible, key = { it.uri }) { game ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (selectionMode) {
                                    selectedGameUris = if (game.uri in selectedGameUris) selectedGameUris - game.uri else selectedGameUris + game.uri
                                } else {
                                    selectedGame = game
                                }
                            },
                            shape = RoundedCornerShape(18.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Accent.copy(alpha = 0.34f)),
                            elevation = CardDefaults.cardElevation(defaultElevation = 5.dp),
                            colors = CardDefaults.cardColors(containerColor = Panel)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(if (compactGrid) 6.dp else 9.dp),
                                verticalArrangement = Arrangement.spacedBy(if (compactGrid) 5.dp else 7.dp)
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().aspectRatio(if (compactGrid) 0.78f else 0.72f)
                                        .background(Color(0xFF202B45), RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!game.coverUri.isNullOrBlank()) {
                                        AsyncImage(
                                            model = game.coverUri,
                                            contentDescription = "کاور ${game.name}",
                                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Icon(Icons.Default.Gamepad, contentDescription = null, tint = Accent, modifier = Modifier.size(if (compactGrid) 32.dp else 42.dp))
                                    }
                                    if (selectionMode) {
                                        Checkbox(
                                            checked = game.uri in selectedGameUris,
                                            onCheckedChange = { checked ->
                                                selectedGameUris = if (checked) selectedGameUris + game.uri else selectedGameUris - game.uri
                                            },
                                            modifier = Modifier.align(Alignment.TopStart)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onToggleFavorite(game.uri, !game.favorite) },
                                        modifier = Modifier.align(Alignment.TopEnd)
                                    ) {
                                        Text(if (game.favorite) "⭐" else "☆", style = MaterialTheme.typography.titleLarge)
                                    }
                                }
                                Text(
                                    game.name,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    style = if (compactGrid) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    minLines = 2
                                )
                                Text(
                                    game.system.title + " • " + game.extension +
                                        if (game.discUris.size > 1) " • ${game.discUris.size} دیسک" else "",
                                    color = Color.LightGray,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                                if (game.rating > 0) {
                                    Text("★".repeat(game.rating), color = Color(0xFFFFD166), style = MaterialTheme.typography.labelSmall)
                                }
                                if (game.status != "NONE") {
                                    Text(
                                        statuses.firstOrNull { it.first == game.status }?.second ?: "نامشخص",
                                        color = Color(0xFFB9A8FF),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    if (visible.isEmpty() && !scanning) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(8.dp),
                                shape = RoundedCornerShape(24.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF151E32)),
                                elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(color = Accent.copy(alpha = 0.18f), shape = RoundedCornerShape(22.dp)) {
                                        Icon(
                                            if (games.isEmpty()) Icons.Default.FolderOpen else Icons.Default.Search,
                                            contentDescription = null,
                                            tint = Color(0xFFB9A8FF),
                                            modifier = Modifier.padding(16.dp).size(48.dp)
                                        )
                                    }
                                    if (games.isEmpty()) {
                                        Text("کتابخانه هنوز خالی است", fontWeight = FontWeight.Bold, color = Color.White, style = MaterialTheme.typography.titleMedium)
                                        Text("برای شروع، پوشه‌ای را انتخاب کن که فایل‌های بازی در آن قرار دارند.", color = Color.LightGray)
                                        Button(onClick = { showSettingsPage = true }, shape = RoundedCornerShape(14.dp)) {
                                            Icon(Icons.Default.FolderOpen, contentDescription = null)
                                            Spacer(Modifier.width(6.dp))
                                            Text("انتخاب پوشه بازی‌ها")
                                        }
                                    } else {
                                        Text("بازی‌ای با این مشخصات پیدا نشد", fontWeight = FontWeight.Bold, color = Color.White, style = MaterialTheme.typography.titleMedium)
                                        Text("عبارت جستجو یا فیلتر کنسول را تغییر بده، یا همه فیلترها را پاک کن.", color = Color.LightGray)
                                        OutlinedButton(onClick = { query = ""; selected = null }, shape = RoundedCornerShape(14.dp)) {
                                            Text("پاک کردن جستجو و فیلتر")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
        }
        }
        }
        if (showBulkPrefixDialog) {
            AlertDialog(
                onDismissRequest = { showBulkPrefixDialog = false },
                title = { Text("افزودن پیشوند گروهی") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("این متن ابتدای نام ${selectedGameUris.size} بازی انتخاب‌شده قرار می‌گیرد. نام فایل‌های اصلی تغییر نمی‌کند.")
                        OutlinedTextField(
                            value = bulkNamePrefix,
                            onValueChange = { bulkNamePrefix = it },
                            label = { Text("پیشوند دلخواه") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = bulkNamePrefix.isNotBlank(),
                        onClick = {
                            onBulkAddNamePrefix(selectedGameUris.toList(), bulkNamePrefix)
                            selectedGameUris = emptySet()
                            selectionMode = false
                            showBulkPrefixDialog = false
                        }
                    ) { Text("اعمال") }
                },
                dismissButton = { TextButton(onClick = { showBulkPrefixDialog = false }) { Text("انصراف") } },
                containerColor = Panel
            )
        }
        if (showBulkSuffixDialog) {
            AlertDialog(
                onDismissRequest = { showBulkSuffixDialog = false },
                title = { Text("افزودن پسوند گروهی") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("این متن به انتهای نام ${selectedGameUris.size} بازی انتخاب‌شده اضافه می‌شود. نام فایل اصلی تغییر نمی‌کند.")
                        OutlinedTextField(
                            value = bulkNameSuffix,
                            onValueChange = { bulkNameSuffix = it },
                            label = { Text("پسوند دلخواه") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = bulkNameSuffix.isNotBlank(),
                        onClick = {
                            onBulkAddNameSuffix(selectedGameUris.toList(), bulkNameSuffix)
                            selectedGameUris = emptySet()
                            selectionMode = false
                            showBulkSuffixDialog = false
                        }
                    ) { Text("اعمال") }
                },
                dismissButton = { TextButton(onClick = { showBulkSuffixDialog = false }) { Text("انصراف") } },
                containerColor = Panel
            )
        }
        val replaceMatches = if (bulkFindText.isBlank()) emptyList() else games
            .filter { it.uri in selectedGameUris && it.name.contains(bulkFindText.trim(), ignoreCase = true) }
            .map { game ->
                val changed = game.name.replace(bulkFindText.trim(), bulkReplaceText.trim(), ignoreCase = true).trim()
                game.name to changed.ifBlank { "(نام خالی؛ نام اصلی نمایش داده می‌شود)" }
            }
        if (showBulkReplaceDialog) {
            AlertDialog(
                onDismissRequest = { showBulkReplaceDialog = false },
                title = { Text("جایگزینی گروهی متن نام‌ها") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("فقط نام نمایشی بازی‌های انتخاب‌شده تغییر می‌کند؛ فایل اصلی دست‌نخورده می‌ماند. جستجو بدون حساسیت به حروف بزرگ و کوچک است.")
                        OutlinedTextField(
                            value = bulkFindText,
                            onValueChange = { bulkFindText = it },
                            label = { Text("عبارت فعلی") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = bulkReplaceText,
                            onValueChange = { bulkReplaceText = it },
                            label = { Text("جایگزین با (خالی = حذف عبارت)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("پس از وارد کردن عبارت، پیش‌نمایش را ببین.")
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = bulkFindText.isNotBlank(),
                        onClick = {
                            showBulkReplaceDialog = false
                            showBulkReplacePreview = true
                        }
                    ) { Text("پیش‌نمایش") }
                },
                dismissButton = { TextButton(onClick = { showBulkReplaceDialog = false }) { Text("انصراف") } },
                containerColor = Panel
            )
        }
        if (showBulkReplacePreview) {
            AlertDialog(
                onDismissRequest = { showBulkReplacePreview = false },
                title = { Text("پیش‌نمایش جایگزینی") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("تعداد بازی‌های دارای عبارت: ${replaceMatches.size} از ${selectedGameUris.size}")
                        if (replaceMatches.isEmpty()) {
                            Text("هیچ نامی با این عبارت پیدا نشد.")
                        } else {
                            Text("نمونه تغییرات (حداکثر ۵ مورد):", color = Color.LightGray)
                            replaceMatches.take(5).forEach { (before, after) ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(before, fontWeight = FontWeight.SemiBold)
                                    Text("← $after", color = Accent)
                                }
                            }
                            if (replaceMatches.size > 5) Text("و ${replaceMatches.size - 5} مورد دیگر…", color = Color.LightGray)
                            Text("فایل‌های بازی تغییر نمی‌کنند.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = replaceMatches.isNotEmpty(),
                        onClick = {
                            onBulkReplaceNameText(selectedGameUris.toList(), bulkFindText, bulkReplaceText)
                            selectedGameUris = emptySet()
                            selectionMode = false
                            showBulkReplacePreview = false
                        }
                    ) { Text("تأیید و اعمال") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showBulkReplacePreview = false
                        showBulkReplaceDialog = true
                    }) { Text("بازگشت") }
                },
                containerColor = Panel
            )
        }
        if (showBulkCollectionDialog) {
            val existingCollections = games.map { it.collection }.filter { it.isNotBlank() }.distinct().sorted()
            AlertDialog(
                onDismissRequest = { showBulkCollectionDialog = false },
                title = { Text("انتقال گروهی به مجموعه") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("این عملیات روی ${selectedGameUris.size} بازی انتخاب‌شده انجام می‌شود.")
                        OutlinedTextField(
                            value = bulkCollectionName,
                            onValueChange = { bulkCollectionName = it },
                            label = { Text("نام مجموعه") },
                            placeholder = { Text("مثلاً در حال بازی") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        existingCollections.forEach { name ->
                            TextButton(onClick = { bulkCollectionName = name }) { Text(name) }
                        }
                        Text("برای خارج‌کردن بازی‌ها از مجموعه، نام را خالی بگذار.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        onBulkAssignCollection(selectedGameUris.toList(), bulkCollectionName)
                        selectedGameUris = emptySet()
                        selectionMode = false
                        showBulkCollectionDialog = false
                    }) { Text("اعمال روی بازی‌ها") }
                },
                dismissButton = { TextButton(onClick = { showBulkCollectionDialog = false }) { Text("انصراف") } },
                containerColor = Panel
            )
        }
        if (showBulkNotesDialog) {
            AlertDialog(
                onDismissRequest = { showBulkNotesDialog = false },
                title = { Text("یادداشت گروهی بازی‌ها") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("این متن برای ${selectedGameUris.size} بازی انتخاب‌شده ذخیره می‌شود و یادداشت قبلی آن‌ها را جایگزین می‌کند.")
                        OutlinedTextField(
                            value = bulkNotesText,
                            onValueChange = { bulkNotesText = it },
                            label = { Text("یادداشت مشترک") },
                            minLines = 3,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("برای پاک‌کردن یادداشت‌های قبلی، کادر را خالی بگذار.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        onBulkSaveNotes(selectedGameUris.toList(), bulkNotesText)
                        selectedGameUris = emptySet()
                        selectionMode = false
                        showBulkNotesDialog = false
                    }) { Text("ذخیره برای همه") }
                },
                dismissButton = { TextButton(onClick = { showBulkNotesDialog = false }) { Text("انصراف") } },
                containerColor = Panel
            )
        }
        if (confirmBulkRestoreNames) {
            AlertDialog(
                onDismissRequest = { confirmBulkRestoreNames = false },
                title = { Text("بازگرداندن نام اصلی؟") },
                text = { Text("نام سفارشی ${selectedGameUris.size} بازی انتخاب‌شده پاک می‌شود و نام اصلی ثبت‌شده در کتابخانه نمایش داده خواهد شد. فایل‌های بازی تغییر نمی‌کنند.") },
                confirmButton = {
                    TextButton(onClick = {
                        onBulkRestoreNames(selectedGameUris.toList())
                        selectedGameUris = emptySet()
                        selectionMode = false
                        confirmBulkRestoreNames = false
                    }) { Text("بازگرداندن نام‌ها") }
                },
                dismissButton = { TextButton(onClick = { confirmBulkRestoreNames = false }) { Text("انصراف") } },
                containerColor = Panel
            )
        }
        if (showBulkSystemPicker) {
            AlertDialog(
                onDismissRequest = { showBulkSystemPicker = false },
                title = { Text("تغییر کنسول بازی‌های انتخاب‌شده") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${selectedGameUris.size} بازی انتخاب شده‌اند.")
                        listOf(ConsoleSystem.PS1, ConsoleSystem.PS2, ConsoleSystem.N64, ConsoleSystem.PSP,
                            ConsoleSystem.GAMECUBE, ConsoleSystem.WII, ConsoleSystem.SWITCH).forEach { system ->
                            OutlinedButton(
                                onClick = {
                                    onBulkChangeSystem(selectedGameUris.toList(), system)
                                    selectedGameUris = emptySet()
                                    selectionMode = false
                                    showBulkSystemPicker = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(system.title) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showBulkSystemPicker = false }) { Text("انصراف") } },
                containerColor = Panel
            )
        }
        if (confirmBulkRemove) {
            AlertDialog(
                onDismissRequest = { confirmBulkRemove = false },
                title = { Text("حذف بازی‌های انتخاب‌شده؟") },
                text = { Text("${selectedGameUris.size} بازی فقط از کتابخانه حذف می‌شوند. فایل‌های اصلی روی حافظه دست‌نخورده باقی می‌مانند.") },
                confirmButton = {
                    TextButton(onClick = {
                        onBulkRemove(selectedGameUris.toList())
                        selectedGameUris = emptySet()
                        selectionMode = false
                        confirmBulkRemove = false
                    }) { Text("حذف از کتابخانه", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { confirmBulkRemove = false }) { Text("انصراف") } },
                containerColor = Panel
            )
        }
        selectedGame?.let { game ->
            AlertDialog(
                onDismissRequest = { selectedGame = null },
                title = {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(game.name, maxLines = 2, style = MaterialTheme.typography.titleLarge)
                        Text(game.system.title + " • " + game.extension, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    }
                },
                text = {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF202B45))
                            ) {
                                if (game.coverUri != null) {
                                    AsyncImage(
                                        model = game.coverUri,
                                        contentDescription = "کاور ${game.name}",
                                        modifier = Modifier.fillMaxWidth().height(210.dp)
                                    )
                                } else {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().height(130.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(Icons.Default.Gamepad, contentDescription = null, tint = Accent, modifier = Modifier.size(44.dp))
                                        Text("تصویر کاور ثبت نشده", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AssistChip(onClick = { onToggleFavorite(game.uri, !game.favorite); selectedGame = game.copy(favorite = !game.favorite) }, label = { Text(if (game.favorite) "⭐ محبوب" else "☆ افزودن به محبوب‌ها") })
                                AssistChip(onClick = { editedStatus = game.status; statusGame = game }, label = { Text(statuses.firstOrNull { it.first == game.status }?.second ?: "بدون وضعیت") })
                            }
                        }
                        item { Text(game.system.title + " • " + game.extension, color = Accent, fontWeight = FontWeight.SemiBold) }
                        item { Text("اطلاعات و عملیات", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                        item { Text("این بازی ${game.discUris.size} دیسک دارد.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall) }
                        item { Text("امتیاز شخصی: " + if (game.rating == 0) "ثبت نشده" else "${game.rating} از ۵", color = Color(0xFFFFD166)) }
                        item { Text("زمان بازی: ${game.playTimeMinutes / 60} ساعت و ${game.playTimeMinutes % 60} دقیقه", color = Color.LightGray) }
                        item { Text("آخرین اجرا: " + (game.lastPlayedAt?.let { android.text.format.DateFormat.format("yyyy/MM/dd HH:mm", java.util.Date(it)).toString() } ?: "ثبت نشده"), color = Color.LightGray, style = MaterialTheme.typography.bodySmall) }
                        item { Text("مدیریت بازی", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        discSetIssues.firstOrNull { it.title.equals(game.name, ignoreCase = true) }?.let { issue ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF3A2B1D)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("بررسی مجموعه دیسک‌ها", color = Color(0xFFFFC078), style = MaterialTheme.typography.titleSmall)
                                    Text("شماره‌های موجود: " + issue.presentNumbers.joinToString("، "))
                                    if (issue.missingNumbers.isNotEmpty()) {
                                        Text("دیسک‌های احتمالا گمشده: " + issue.missingNumbers.joinToString("، "), color = Color(0xFFFFB4AB))
                                    }
                                    if (issue.duplicateNumbers.isNotEmpty()) {
                                        Text("شماره‌های تکراری: " + issue.duplicateNumbers.joinToString("، "), color = Color(0xFFFFB4AB))
                                    }
                                    Text("این فقط هشدار بر اساس نام فایل‌هاست؛ محتویات دیسک‌ها بررسی نشده است.", style = MaterialTheme.typography.bodySmall, color = Color.LightGray)
                                }
                            }
                        }
                        if (game.discUris.size <= 1) {
                            Text(onFileInfo(game.uri), color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = { onChooseCover(game.uri) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Image, null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (game.coverUri == null) "انتخاب تصویر از گوشی" else "تغییر تصویر کاور")
                        }
                        if (game.coverUri != null) {
                            OutlinedButton(
                                onClick = { onRemoveCover(game.uri); selectedGame = game.copy(coverUri = null) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("حذف کاور از این بازی")
                            }
                        }
                        OutlinedButton(onClick = { onSearchCover(game.uri, game.name); selectedGame = null }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Search, null)
                            Spacer(Modifier.width(6.dp))
                            Text("جستجوی کاور در اینترنت")
                        }
                        Text(if (game.discUris.size > 1) "این بازی ${game.discUris.size} دیسک دارد." else "فایل بازی آماده ارسال به برنامه سازگار است.")
                        OutlinedButton(
                            onClick = { editedStatus = game.status; statusGame = game },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("وضعیت بازی: " + (statuses.firstOrNull { it.first == game.status }?.second ?: "بدون وضعیت"))
                        }
                        Text("امتیاز شخصی: " + if (game.rating == 0) "ثبت نشده" else "${game.rating} از ۵", color = Color(0xFFFFD166))
                        Text("زمان بازی: ${game.playTimeMinutes / 60} ساعت و ${game.playTimeMinutes % 60} دقیقه")
                        Text("آخرین اجرا: " + (game.lastPlayedAt?.let { android.text.format.DateFormat.format("yyyy/MM/dd HH:mm", java.util.Date(it)).toString() } ?: "ثبت نشده"), color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { editedRating = game.rating; ratingGame = game }, modifier = Modifier.fillMaxWidth()) { Text("ثبت / ویرایش امتیاز") }
                        OutlinedButton(onClick = { editedPlayTime = game.playTimeMinutes.toString(); playTimeGame = game }, modifier = Modifier.fillMaxWidth()) { Text("ثبت / ویرایش زمان بازی") }
                        OutlinedButton(
                            onClick = { editedCollection = game.collection; collectionGame = game },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (game.collection.isBlank()) "افزودن به مجموعه" else "مجموعه: ${game.collection}")
                        }
                        OutlinedButton(
                            onClick = { editedNotes = game.notes; notesGame = game },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (game.notes.isBlank()) "افزودن یادداشت" else "ویرایش یادداشت")
                        }
                        if (game.notes.isNotBlank()) Text(game.notes, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(
                            onClick = { editedGameName = game.name; renameGame = game },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("ویرایش نام بازی")
                        }
                        OutlinedButton(
                            onClick = { systemPickerGame = game },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("تغییر کنسول بازی")
                        }
                        OutlinedButton(
                            onClick = { confirmRemoveGame = game },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("حذف از کتابخانه")
                        }
                        game.discUris.forEachIndexed { index, uri ->
                            if (game.discUris.size > 1) {
                                Text("دیسک ${index + 1}", fontWeight = FontWeight.SemiBold)
                                Text(
                                    onFileInfo(uri),
                                    color = Color.LightGray,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            OutlinedButton(
                                onClick = { selectedGame = null; onOpenDisc(uri) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (game.discUris.size > 1) "اجرای دیسک ${index + 1}" else "باز کردن با شبیه‌ساز")
                            }
                        }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { selectedGame = null }) { Text("بستن") }
                },
                containerColor = Panel
            )
        }
        if (libraryStatsLoading || libraryStats != null) {
            AlertDialog(
                onDismissRequest = onDismissLibraryStats,
                title = { Text("آمار کتابخانه") },
                text = {
                    if (libraryStatsLoading) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator()
                            Text("در حال محاسبه حجم فایل‌ها…")
                        }
                    } else {
                        val statusRows = listOf(
                            "تمام‌شده" to games.count { it.status == "COMPLETED" },
                            "در حال بازی" to games.count { it.status == "PLAYING" },
                            "متوقف‌شده" to games.count { it.status == "ON_HOLD" },
                            "برای بعد" to games.count { it.status == "BACKLOG" },
                            "بدون وضعیت" to games.count { it.status == "NONE" || it.status.isBlank() }
                        )
                        val consoleRows = ConsoleSystem.values().map { system ->
                            system.title to games.filter { it.system == system }.sumOf { it.playTimeMinutes.coerceAtLeast(0L) }
                        }.filter { it.second > 0L || games.any { game -> game.system.title == it.first } }
                        val ratingRows = (5 downTo 1).map { rating ->
                            "$rating ستاره" to games.count { it.rating == rating }
                        }
                        val maxStatus = statusRows.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
                        val maxConsoleTime = consoleRows.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
                        val maxRating = ratingRows.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 560.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item {
                                Text("پیشرفت کتابخانه", fontWeight = FontWeight.Bold, color = Color.White)
                                val total = games.size.coerceAtLeast(1)
                                val completedCount = statusRows.first { it.first == "تمام‌شده" }.second
                                StatsBarRow("تکمیل کل", completedCount, total, "$completedCount از ${games.size} بازی")
                                statusRows.forEach { (label, count) ->
                                    StatsBarRow(label, count, maxStatus, "$count بازی")
                                }
                            }
                            item {
                                Text("زمان بازی بر اساس کنسول", fontWeight = FontWeight.Bold, color = Color.White)
                                if (consoleRows.isEmpty() || consoleRows.all { it.second == 0L }) {
                                    Text("هنوز زمان بازی برای کنسول‌ها ثبت نشده است.", color = Color.LightGray)
                                } else {
                                    consoleRows.forEach { (label, minutes) ->
                                        val hours = minutes / 60
                                        StatsBarRow(label, minutes.toFloat(), maxConsoleTime.toFloat(), "$hours ساعت و ${minutes % 60} دقیقه")
                                    }
                                }
                            }
                            item {
                                Text("توزیع امتیازها", fontWeight = FontWeight.Bold, color = Color.White)
                                ratingRows.forEach { (label, count) ->
                                    StatsBarRow(label, count, maxRating, "$count بازی")
                                }
                            }
                            item {
                                Text("گزارش متنی کامل", fontWeight = FontWeight.Bold, color = Color.White)
                                Text(libraryStats.orEmpty(), color = Color.White)
                            }
                        }
                    }
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!libraryStatsLoading && libraryStats != null) {
                            TextButton(onClick = onExportStatsCsv) { Text("خروجی CSV") }
                            TextButton(onClick = onExportStatsPdf) { Text("خروجی PDF") }
                        }
                        TextButton(onClick = onDismissLibraryStats) { Text("بستن") }
                    }
                },
                containerColor = Panel
            )
        }
        if (confirmCleanupCovers) {
            AlertDialog(
                onDismissRequest = { confirmCleanupCovers = false },
                title = { Text("پاکسازی تصاویر اضافی؟") },
                text = {
                    Text("فقط تصاویر دانلودشده با پسوند داخلی .img که دیگر در کتابخانه به هیچ بازی متصل نیستند حذف می‌شوند. تصاویر انتخاب‌شده از گوشی، فایل‌های بازی و سایر فایل‌ها دست‌نخورده می‌مانند.")
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmCleanupCovers = false
                        onCleanupCoverCache()
                    }) { Text("پاکسازی") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmCleanupCovers = false }) { Text("انصراف") }
                },
                containerColor = Panel
            )
        }
        if (showBulkStatusDialog) {
            AlertDialog(
                onDismissRequest = { showBulkStatusDialog = false },
                title = { Text("وضعیت بازی‌های انتخاب‌شده") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("وضعیت برای ${selectedGameUris.size} بازی اعمال می‌شود.")
                        listOf("NONE" to "بدون وضعیت", "PLAYING" to "در حال بازی", "COMPLETED" to "تمام‌شده", "ON_HOLD" to "ناتمام / متوقف‌شده", "BACKLOG" to "برای بعد").forEach { (key, label) ->
                            OutlinedButton(onClick = { bulkStatus = key }, modifier = Modifier.fillMaxWidth()) {
                                Text((if (bulkStatus == key) "✓ " else "") + label)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        onBulkSaveGameStatus(selectedGameUris.toList(), bulkStatus)
                        selectedGameUris = emptySet()
                        selectionMode = false
                        showBulkStatusDialog = false
                    }) { Text("اعمال وضعیت") }
                },
                dismissButton = { TextButton(onClick = { showBulkStatusDialog = false }) { Text("انصراف") } },
                containerColor = Panel
            )
        }
        ratingGame?.let { game ->
            AlertDialog(
                onDismissRequest = { ratingGame = null },
                title = { Text("امتیاز شخصی بازی") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("از صفر تا پنج ستاره انتخاب کن.")
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            (0..5).forEach { value ->
                                TextButton(onClick = { editedRating = value }) { Text(if (value == 0) "۰" else if (value <= editedRating) "★" else "☆", color = Color(0xFFFFD166)) }
                            }
                        }
                        Text(if (editedRating == 0) "بدون امتیاز" else "$editedRating از ۵")
                    }
                },
                confirmButton = { TextButton(onClick = { onSaveGameRating(game.uri, editedRating); selectedGame = game.copy(rating = editedRating); ratingGame = null }) { Text("ذخیره") } },
                dismissButton = { TextButton(onClick = { ratingGame = null }) { Text("انصراف") } },
                containerColor = Panel
            )
        }
        playTimeGame?.let { game ->
            AlertDialog(
                onDismissRequest = { playTimeGame = null },
                title = { Text("زمان بازی") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("مجموع زمان بازی را بر حسب دقیقه وارد کن؛ مثلاً ۱۵۰ یعنی ۲ ساعت و ۳۰ دقیقه.")
                        OutlinedTextField(value = editedPlayTime, onValueChange = { editedPlayTime = it.filter(Char::isDigit).take(8) }, label = { Text("مجموع دقیقه") }, singleLine = true)
                    }
                },
                confirmButton = { TextButton(onClick = { val minutes = editedPlayTime.toLongOrNull() ?: 0L; onSaveGamePlayTime(game.uri, minutes); selectedGame = game.copy(playTimeMinutes = minutes.coerceAtLeast(0L)); playTimeGame = null }) { Text("ذخیره") } },
                dismissButton = { TextButton(onClick = { playTimeGame = null }) { Text("انصراف") } },
                containerColor = Panel
            )
        }
        statusGame?.let { game ->
            AlertDialog(
                onDismissRequest = { statusGame = null },
                title = { Text("وضعیت بازی") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("NONE" to "بدون وضعیت", "PLAYING" to "در حال بازی", "COMPLETED" to "تمام‌شده", "ON_HOLD" to "ناتمام / متوقف‌شده", "BACKLOG" to "برای بعد").forEach { (key, label) ->
                            OutlinedButton(onClick = { editedStatus = key }, modifier = Modifier.fillMaxWidth()) {
                                Text((if (editedStatus == key) "✓ " else "") + label)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        onSaveGameStatus(game.uri, editedStatus)
                        selectedGame = game.copy(status = editedStatus)
                        statusGame = null
                    }) { Text("ذخیره") }
                },
                dismissButton = { TextButton(onClick = { statusGame = null }) { Text("انصراف") } },
                containerColor = Panel
            )
        }
        collectionGame?.let { game ->
            AlertDialog(
                onDismissRequest = { collectionGame = null },
                title = { Text("مجموعه اختصاصی بازی") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = editedCollection,
                            onValueChange = { editedCollection = it },
                            label = { Text("نام مجموعه") },
                            placeholder = { Text("مثلاً در حال بازی، تمام‌شده…") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("نام دلخواه وارد کن؛ مجموعه‌های قبلی نیز با پیشنهادهای پایین قابل استفاده‌اند.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        games.map { it.collection }.filter { it.isNotBlank() }.distinct().take(8).forEach { name ->
                            TextButton(onClick = { editedCollection = name }) { Text(name) }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        onSaveCollection(game.uri, editedCollection)
                        selectedGame = game.copy(collection = editedCollection.trim())
                        collectionGame = null
                    }) { Text("ذخیره") }
                },
                dismissButton = { TextButton(onClick = { collectionGame = null }) { Text("انصراف") } },
                containerColor = Panel
            )
        }
        notesGame?.let { game ->
            AlertDialog(
                onDismissRequest = { notesGame = null },
                title = { Text("یادداشت بازی") },
                text = {
                    OutlinedTextField(
                        value = editedNotes,
                        onValueChange = { editedNotes = it },
                        label = { Text("مثلاً تنظیمات شبیه‌ساز یا محل ذخیره") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        onSaveNotes(game.uri, editedNotes)
                        selectedGame = game.copy(notes = editedNotes.trim())
                        notesGame = null
                    }) { Text("ذخیره") }
                },
                dismissButton = {
                    TextButton(onClick = { notesGame = null }) { Text("انصراف") }
                },
                containerColor = Panel
            )
        }
        renameGame?.let { game ->
            AlertDialog(
                onDismissRequest = { renameGame = null },
                title = { Text("ویرایش نام بازی") },
                text = {
                    OutlinedTextField(
                        value = editedGameName,
                        onValueChange = { editedGameName = it },
                        label = { Text("نام دلخواه بازی") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        onRenameGame(game.uri, editedGameName)
                        selectedGame = game.copy(name = editedGameName.trim().ifBlank { game.name })
                        renameGame = null
                    }) { Text("ذخیره") }
                },
                dismissButton = {
                    TextButton(onClick = { renameGame = null }) { Text("انصراف") }
                },
                containerColor = Panel
            )
        }
        systemPickerGame?.let { game ->
            AlertDialog(
                onDismissRequest = { systemPickerGame = null },
                title = { Text("انتخاب کنسول") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(ConsoleSystem.PS1, ConsoleSystem.PS2, ConsoleSystem.N64, ConsoleSystem.PSP,
                            ConsoleSystem.GAMECUBE, ConsoleSystem.WII, ConsoleSystem.SWITCH).forEach { system ->
                            OutlinedButton(
                                onClick = {
                                    onChangeSystem(game.uri, system)
                                    selectedGame = game.copy(system = system)
                                    systemPickerGame = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (game.system == system) "✓ ${system.title}" else system.title)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { systemPickerGame = null }) { Text("انصراف") }
                },
                containerColor = Panel
            )
        }
        confirmRemoveGame?.let { game ->
            AlertDialog(
                onDismissRequest = { confirmRemoveGame = null },
                title = { Text("حذف بازی از کتابخانه؟") },
                text = { Text("«${game.name}» فقط از فهرست کنسول کده حذف می‌شود و فایل‌های بازی از حافظه پاک نخواهند شد.") },
                confirmButton = {
                    TextButton(onClick = {
                        onRemoveGame(game.uri)
                        confirmRemoveGame = null
                        selectedGame = null
                    }) { Text("حذف از فهرست", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmRemoveGame = null }) { Text("انصراف") }
                },
                containerColor = Panel
            )
        }
        if (coverSearching || coverCandidates.isNotEmpty() || coverSearchError != null) {
            AlertDialog(
                onDismissRequest = onDismissCoverSearch,
                title = { Text("انتخاب کاور بازی") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (coverSearching) {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                            Text("در حال جستجوی تصاویر…")
                        }
                        coverSearchError?.let { Text(it, color = Color.LightGray) }
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 360.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(coverCandidates) { candidate ->
                                Card(
                                    modifier = Modifier.fillMaxWidth().clickable { onSelectOnlineCover(candidate) },
                                    colors = CardDefaults.cardColors(containerColor = Panel)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AsyncImage(
                                            model = candidate.imageUrl,
                                            contentDescription = candidate.title,
                                            modifier = Modifier.size(width = 68.dp, height = 88.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(candidate.title, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismissCoverSearch) { Text("بستن") }
                },
                containerColor = Panel
            )
        }
    }
}


@Composable
private fun StatsBarRow(
    label: String,
    value: Number,
    maxValue: Number,
    detail: String
) {
    val current = value.toFloat().coerceAtLeast(0f)
    val maximum = maxValue.toFloat().coerceAtLeast(1f)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = Color.White, style = MaterialTheme.typography.bodyMedium)
            Text(detail, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
        }
        LinearProgressIndicator(
            progress = { (current / maximum).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(7.dp),
            color = Accent,
            trackColor = Panel
        )
    }
}
