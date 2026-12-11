package com.cosmotrinity.cosmonavigator.ui.vault

import android.content.ContentValues
import android.content.Intent
import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.window.DialogProperties
import android.content.ClipData
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.cosmotrinity.cosmonavigator.data.testperformance.TestPerformanceEntity
import com.cosmotrinity.cosmonavigator.data.testperformance.TestPerformanceRepository
import com.cosmotrinity.cosmonavigator.data.upsc.subject.UpscSubjectEntity
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val PageBg = Color(0xFF0B1020)
private val SurfaceCard = Color(0xFF151F35)
private val FieldBg = Color(0xFF101A2D)
private val Ink = Color(0xFFEAF0FF)
private val Muted = Color(0xFFAAB7D0)
private val Violet = Color(0xFF9B8AFF)
private val Aqua = Color(0xFF55D6C2)
private val PaleBlue = Color(0xFF1B3150)
private val PaleViolet = Color(0xFF2A244B)
private val PaleGreen = Color(0xFF183D35)
private val PaleRose = Color(0xFF472633)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TestPerformanceScreen(
    year: Int,
    subjects: List<UpscSubjectEntity>,
    optionalSubjectName: String = "",
    repository: TestPerformanceRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val records by repository.observeAll(year).collectAsState(initial = emptyList())
    val dateSortedRecords = remember(records) { records.sortedWith(compareByDescending<TestPerformanceEntity> { parseTestDate(it.testDate) }.thenByDescending { it.createdAt }) }
    var searchQuery by remember { mutableStateOf("") }
    val visibleRecords = remember(dateSortedRecords, searchQuery) {
        val query = searchQuery.trim()
        if (query.isBlank()) dateSortedRecords else dateSortedRecords.filter { record ->
            record.subjectName.contains(query, ignoreCase = true) ||
                    record.testTitle.contains(query, ignoreCase = true) ||
                    record.testDate.contains(query, ignoreCase = true)
        }
    }
    var showEditor by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(TestDraft()) }
    var editing by remember { mutableStateOf<TestPerformanceEntity?>(null) }
    var pendingDelete by remember { mutableStateOf<TestPerformanceEntity?>(null) }
    var scorecard by remember { mutableStateOf<TestPerformanceEntity?>(null) }
    var duplicateSource by remember { mutableStateOf<TestPerformanceEntity?>(null) }
    var showMultiDate by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = PageBg,
        topBar = {
            TopAppBar(
                title = { Column { Text("Test Performance", color = Ink, fontWeight = FontWeight.ExtraBold); Text("Your preparation, measured clearly", color = Muted, style = MaterialTheme.typography.labelSmall) } },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back", tint = Ink) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PageBg)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editing = null; draft = TestDraft(); showEditor = true },
                containerColor = Violet, contentColor = Color.White,
                icon = { Icon(Icons.Default.Add, null) }, text = { Text("Add test") }
            )
        },
        snackbarHost = { SnackbarHost(remember { SnackbarHostState() }) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(Modifier.background(Brush.linearGradient(listOf(Color(0xFF7561E8), Color(0xFF3D9ED8), Color(0xFF38B7A5)))).padding(18.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.AutoGraph, null, tint = Color.White, modifier = Modifier.size(28.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("UPSC TEST TRACKER", color = Color.White.copy(alpha = .85f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                            Text("Turn every test into progress.", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                            Text("Review scores, spot weak areas and stay consistent.", color = Color.White.copy(alpha = .9f), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                    SummaryTile("Total", records.size.toString(), Icons.Default.Assignment, PaleBlue, Modifier.weight(1f))
                    SummaryTile("Done", records.count { it.status == "Done" }.toString(), Icons.Default.CheckCircle, PaleGreen, Modifier.weight(1f))
                    SummaryTile("Missed", records.count { it.status == "Missed" }.toString(), Icons.Default.EventBusy, PaleRose, Modifier.weight(1f))
                }
            }
            item {
                OutlinedButton(onClick = { showMultiDate = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Violet)) {
                    Icon(Icons.Default.CalendarMonth, null); Spacer(Modifier.width(8.dp)); Text("Generate tests for multiple dates")
                }
            }
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("Search by subject, test or date (dd-MM-yyyy)") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search tests", tint = Violet) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = FieldBg,
                        unfocusedContainerColor = FieldBg,
                        focusedBorderColor = Violet,
                        unfocusedBorderColor = Color(0xFF43516D),
                        focusedTextColor = Ink,
                        unfocusedTextColor = Ink,
                        focusedPlaceholderColor = Muted,
                        unfocusedPlaceholderColor = Muted
                    )
                )
            }
            item { Text(if (searchQuery.isBlank()) "YOUR TEST RECORDS" else "SEARCH RESULTS (${visibleRecords.size})", color = Muted, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) }
            if (visibleRecords.isEmpty()) item { if (searchQuery.isBlank()) EmptyTestState() else EmptyTestSearchState(searchQuery) }
            items(visibleRecords, key = { it.id }) { record ->
                TestRecordCard(record, onOpen = { scorecard = record }, onEdit = {
                    editing = record; draft = TestDraft.from(record); showEditor = true
                }, onDuplicate = {
                    duplicateSource = record
                    editing = null
                    draft = TestDraft.from(record).copy(id = 0, testDate = "")
                    showEditor = true
                }, onDelete = { pendingDelete = record })
            }
            item {
                val scored = records.filter { it.status == "Done" && it.marksObtained != null && it.maximumMarks != null && it.maximumMarks > 0 }
                val average = if (scored.isEmpty()) null else scored.map { it.marksObtained!! / it.maximumMarks!! * 100.0 }.average()
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = SurfaceCard)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Insights, null, tint = Violet); Spacer(Modifier.width(8.dp))
                            Text("Performance overview", color = Ink, fontWeight = FontWeight.Bold)
                        }
                        Text(average?.let { "Average score: ${"%.1f".format(it)}%" } ?: "Add completed test marks to calculate your average.", color = Ink)
                        Text("Upcoming and Missed tests are excluded from score averages.", style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
            }
        }
    }

    if (showEditor) {
        TestEditorDialog(subjects, draft, optionalSubjectName = optionalSubjectName, requireDateDifferentFrom = duplicateSource?.testDate, onDismiss = { showEditor = false; duplicateSource = null }, onSave = { value ->
            scope.launch {
                val entity = value.toEntity(year, editing?.id ?: 0)
                if (editing == null) repository.insert(entity) else repository.update(entity)
                showEditor = false
                duplicateSource = null
                scorecard = entity
            }
        })
    }

    if (showMultiDate) {
        MultiDateTestDialog(subjects = subjects, optionalSubjectName = optionalSubjectName, onDismiss = { showMultiDate = false }, onGenerate = { selectedSubjectName, selectedCategory, selectedDates ->
            scope.launch {
                selectedDates.forEach { date ->
                    val savedSubject = subjects.firstOrNull { it.subjectName.equals(selectedSubjectName, ignoreCase = true) }
                    val base = TestDraft(subjectId = savedSubject?.id, subjectName = selectedSubjectName, category = selectedCategory, testTitle = "$selectedSubjectName Test", testDate = date, status = "Upcoming")
                    repository.insert(base.toEntity(year, 0))
                }
                showMultiDate = false
                Toast.makeText(context, "${selectedDates.size} test records created", Toast.LENGTH_SHORT).show()
            }
        })
    }

    scorecard?.let { record ->
        ScorecardDialog(
            record = record,
            onDismiss = { scorecard = null },
            onShareJpg = { shareScorecard(context, record, "jpg") },
            onSharePdf = { shareScorecard(context, record, "pdf") },
            onDownloadJpg = { saveScorecard(context, record, "jpg") { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } },
            onDownloadPdf = { saveScorecard(context, record, "pdf") { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }
        )
    }

    pendingDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete test record?") },
            text = { Text("${record.testTitle} will be deleted.") },
            confirmButton = { TextButton(onClick = { scope.launch { repository.delete(record); pendingDelete = null } }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SummaryTile(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = SurfaceCard)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, tint = Violet, modifier = Modifier.background(tint, RoundedCornerShape(9.dp)).padding(6.dp).size(28.dp))
            Text(value, color = Ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            Text(title, color = Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun EmptyTestState() {
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = SurfaceCard)) {
        Column(Modifier.fillMaxWidth().padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.AutoAwesome, null, tint = Violet, modifier = Modifier.size(42.dp))
            Spacer(Modifier.height(10.dp))
            Text("Your score journey starts here", color = Ink, fontWeight = FontWeight.Bold)
            Text("Add your first test to start tracking your performance.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun EmptyTestSearchState(query: String) {
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = SurfaceCard)) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.SearchOff, null, tint = Violet, modifier = Modifier.size(38.dp))
            Spacer(Modifier.height(8.dp))
            Text("No matching tests found", color = Ink, fontWeight = FontWeight.Bold)
            Text("No test matches \"$query\". Try another subject or date.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun TestRecordCard(record: TestPerformanceEntity, onOpen: () -> Unit, onEdit: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit) {
    val subjectPalette = listOf(
        Color(0xFF3568C8) to Color(0xFFEAF1FF),
        Color(0xFF168779) to Color(0xFFE5F7F2),
        Color(0xFF9A5AC4) to Color(0xFFF4EAFE),
        Color(0xFFC07827) to Color(0xFFFFF2E2),
        Color(0xFFCA526B) to Color(0xFFFFEAF0),
        Color(0xFF397FA2) to Color(0xFFE8F5FB),
        Color(0xFF6572B8) to Color(0xFFEEF0FF)
    )
    val subjectColors = subjectPalette[Math.floorMod(record.subjectName.hashCode(), subjectPalette.size)]
    val statusColor = when (displayTestStatus(record.status)) {
        "Done" -> Color(0xFF20A464)
        "Missed" -> Color(0xFFE05252)
        else -> Color(0xFFE0A323)
    }
    val borderBrush = Brush.linearGradient(
        listOf(statusColor.copy(alpha = .95f), statusColor.copy(alpha = .55f), statusColor.copy(alpha = .9f))
    )

    Box(
        Modifier.fillMaxWidth()
            .padding(horizontal = 3.dp, vertical = 2.dp)
            .border(width = 1.4.dp, brush = borderBrush, shape = RoundedCornerShape(21.dp))
            .padding(1.5.dp)
    ) {
        Card(shape = RoundedCornerShape(19.dp), colors = CardDefaults.cardColors(containerColor = SurfaceCard)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).background(subjectColors.second, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Assessment, null, tint = subjectColors.first, modifier = Modifier.size(21.dp))
                    }
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(record.testTitle, color = Ink, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(record.subjectName, color = subjectColors.first, modifier = Modifier
                            .background(subjectColors.second, RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text("${record.testCategory} • ${record.testType}", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    StatusPill(displayTestStatus(record.status))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CalendarMonth, null, tint = Muted, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp)); Text(record.testDate, color = Muted, style = MaterialTheme.typography.bodySmall)
                    if (record.testTime.isNotBlank()) {
                        Spacer(Modifier.width(10.dp)); Icon(Icons.Default.Schedule, null, tint = Muted, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp)); Text(record.testTime, color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (record.status == "Done" && record.marksObtained != null && record.maximumMarks != null) {
                    Text("Score  ${record.marksObtained} / ${record.maximumMarks}", color = Aqua, fontWeight = FontWeight.ExtraBold)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onOpen, contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp)) {
                        Icon(Icons.Default.ReceiptLong, null, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(4.dp)); Text("Scorecard", style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDuplicate, contentPadding = PaddingValues(horizontal = 7.dp, vertical = 2.dp)) {
                        Icon(Icons.Default.FileCopy, null, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(3.dp)); Text("Clone", style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit test", tint = Violet, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(2.dp))
                    IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete test", tint = Color(0xFFD85C70), modifier = Modifier.size(19.dp))
                    }
                }
            }
        }
    }
}

private fun displayTestStatus(status: String): String =
    if (status.equals("Not Done", ignoreCase = true)) "Upcoming" else status

@Composable
private fun StatusPill(status: String) {
    val color = when (displayTestStatus(status)) { "Done" -> Color(0xFF20A464); "Missed" -> Color(0xFFE05252); else -> Color(0xFFE0A323) }
    Text(status, color = color, modifier = Modifier.background(color.copy(alpha = .12f), RoundedCornerShape(30.dp)).padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TestEditorDialog(subjects: List<UpscSubjectEntity>, initial: TestDraft, optionalSubjectName: String = "", requireDateDifferentFrom: String? = null, onDismiss: () -> Unit, onSave: (TestDraft) -> Unit) {
    var draft by remember(initial) { mutableStateOf(initial) }
    var subjectExpanded by remember { mutableStateOf(false) }
    var categoryExpanded by remember { mutableStateOf(false) }
    var typeExpanded by remember { mutableStateOf(false) }
    var statusExpanded by remember { mutableStateOf(false) }
    var attachmentUris by remember(initial) { mutableStateOf(initial.attachmentUris) }
    var customSubject by remember { mutableStateOf(initial.subjectId == null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val copiedUris = mutableListOf<String>()
            val failures = mutableListOf<String>()
            uris.forEach { pickedUri ->
                runCatching { copyTestAttachmentToPrivateStorage(context, pickedUri).toString() }
                    .onSuccess { copiedUris += it }
                    .onFailure { failures += (it.message ?: "unknown error") }
            }
            if (copiedUris.isNotEmpty()) {
                attachmentUris = (attachmentUris.split("|").filter { it.isNotBlank() } + copiedUris)
                    .distinct().joinToString("|")
            }
            if (failures.isNotEmpty()) {
                Toast.makeText(context, "Some attachments could not be copied: ${failures.first()}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(0.96f),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        shape = RoundedCornerShape(22.dp),
        containerColor = SurfaceCard,
        title = {
            Column {
                Text("${if (initial.id == 0) "Add a test" else "Edit test"}", color = Ink, fontWeight = FontWeight.ExtraBold)
                Text("Enter your test details below", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        },
        text = {
            Column(Modifier.heightIn(max = screenHeight * 0.60f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !customSubject, onClick = { customSubject = false; draft = draft.copy(subjectName = "", subjectId = null) }, label = { Text("UPSC subject") }, leadingIcon = { Icon(Icons.Default.MenuBook, null) })
                    FilterChip(selected = customSubject, onClick = { customSubject = true; draft = draft.copy(subjectId = null, category = "Custom") }, label = { Text("Custom name") }, leadingIcon = { Icon(Icons.Default.EditNote, null) })
                }
                if (!customSubject) {
                    ExposedDropdownMenuBox(expanded = subjectExpanded, onExpandedChange = { subjectExpanded = it }) {
                        OutlinedTextField(value = draft.subjectName, onValueChange = {}, readOnly = true, label = { Text("UPSC subject") }, leadingIcon = { Icon(Icons.Default.Book, null) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(subjectExpanded) }, modifier = Modifier.fillMaxWidth().menuAnchor(), shape = RoundedCornerShape(14.dp), colors = lightFieldColors(), singleLine = true, textStyle = MaterialTheme.typography.bodySmall.copy(color = Ink))
                        ExposedDropdownMenu(expanded = subjectExpanded, onDismissRequest = { subjectExpanded = false }) {
                            // Canonical GS subjects from the user's UPSC syllabus table (items 6–21).
                            val groupedSubjects = linkedMapOf(
                                "GS Paper I" to listOf(
                                    "Ancient History",
                                    "Medieval History",
                                    "Modern History",
                                    "Post Independence",
                                    "Art & Culture",
                                    "Indian Society",
                                    "World Geography"
                                ),
                                "GS Paper II" to listOf(
                                    "Indian Polity",
                                    "Governance",
                                    "International Relations",
                                    "Social Justice"
                                ),
                                "GS Paper III" to listOf(
                                    "General Science & Technology",
                                    "Indian Economy",
                                    "Environment & Ecology",
                                    "Internal Security",
                                    "Disaster Management"
                                ),
                                "GS Paper IV" to listOf(
                                    "Ethics, Integrity & Aptitude"
                                )
                            )

                            fun normalizedSubjectName(value: String): String =
                                value.lowercase()
                                    .replace("&", "and")
                                    .replace(Regex("[^a-z0-9 ]"), " ")
                                    .replace(Regex("\\s+"), " ")
                                    .trim()

                            groupedSubjects.forEach { (groupName, groupItems) ->
                                DropdownMenuItem(
                                    text = { Text(groupName.uppercase(), color = Violet, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall) },
                                    onClick = {},
                                    enabled = false
                                )
                                groupItems.forEach { subjectName ->
                                    DropdownMenuItem(
                                        text = { Text(subjectName, maxLines = 1) },
                                        onClick = {
                                            val normalized = normalizedSubjectName(subjectName)
                                            val savedSubject = subjects.firstOrNull {
                                                normalizedSubjectName(it.subjectName) == normalized
                                            }
                                            draft = draft.copy(
                                                subjectId = savedSubject?.id,
                                                subjectName = subjectName,
                                                category = groupName
                                            )
                                            subjectExpanded = false
                                        }
                                    )
                                }
                            }

                            // Standalone test subjects shown after GS Paper IV.
                            val optionalName = optionalSubjectName.trim()
                            val optionalPaperOne = if (optionalName.isNotBlank()) "$optionalName Paper I" else "Optional Paper I"
                            val optionalPaperTwo = if (optionalName.isNotBlank()) "$optionalName Paper II" else "Optional Paper II"
                            val additionalTestSubjects = listOf(
                                "Essay" to "Essay",
                                optionalPaperOne to "Optional",
                                optionalPaperTwo to "Optional",
                                "English" to "Language Papers",
                                "Hindi" to "Language Papers",
                                "CSAT" to "CSAT",
                                "Current Affair Magazine Test" to "Current Affairs"
                            )

                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "OTHER TEST SUBJECTS",
                                        color = Violet,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                onClick = {},
                                enabled = false
                            )

                            additionalTestSubjects.forEach { (subjectName, subjectCategory) ->
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(subjectName, maxLines = 1)
                                        }
                                    },
                                    onClick = {
                                        val normalized = normalizedSubjectName(subjectName)
                                        val savedSubject = subjects.firstOrNull {
                                            normalizedSubjectName(it.subjectName) == normalized
                                        }
                                        draft = draft.copy(
                                            subjectId = savedSubject?.id,
                                            subjectName = subjectName,
                                            category = subjectCategory
                                        )
                                        subjectExpanded = false
                                    }
                                )
                            }

                        }
                    }
                } else {
                    Field(draft.subjectName, { draft = draft.copy(subjectName = it) }, "Your subject / test name", Icons.Default.Subject)
                }
                Field(draft.testTitle, { draft = draft.copy(testTitle = it) }, "Test title", Icons.Default.Title)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        DropdownField("Category", draft.testCategory, listOf("Weekly Test", "Test Series"), categoryExpanded, { categoryExpanded = it }, { draft = draft.copy(testCategory = it); categoryExpanded = false }, Icons.Default.Category)
                    }
                    Box(Modifier.weight(1f)) {
                        DropdownField("Test type", draft.testType, listOf("Objective", "Subjective"), typeExpanded, { typeExpanded = it }, { draft = draft.copy(testType = it); typeExpanded = false }, Icons.Default.Quiz)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showDatePicker = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)) {
                        Icon(Icons.Default.CalendarMonth, null); Spacer(Modifier.width(5.dp)); Text(draft.testDate.ifBlank { "Date" }, maxLines = 1)
                    }
                    OutlinedButton(onClick = { showTimePicker = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)) {
                        Icon(Icons.Default.Schedule, null); Spacer(Modifier.width(5.dp)); Text(draft.testTime.ifBlank { "Time (AM/PM)" }, maxLines = 1)
                    }
                }
                DropdownField("Status", displayTestStatus(draft.status), listOf("Done", "Upcoming", "Missed"), statusExpanded, { statusExpanded = it }, { draft = draft.copy(status = it); statusExpanded = false }, Icons.Default.Flag)
                if (draft.status == "Done") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { Field(draft.marks, { draft = draft.copy(marks = it) }, "Marks obtained", Icons.Default.Grade) }
                        Box(Modifier.weight(1f)) { Field(draft.maximum, { draft = draft.copy(maximum = it) }, "Maximum marks", Icons.Default.Star) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { Field(draft.questions, { draft = draft.copy(questions = it) }, "Questions asked", Icons.Default.Quiz) }
                        Box(Modifier.weight(1f)) { Field(draft.attempted, { draft = draft.copy(attempted = it) }, "Attempted", Icons.Default.Checklist) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { Field(draft.rank, { draft = draft.copy(rank = it) }, "Rank", Icons.Default.Leaderboard) }
                        Box(Modifier.weight(1f)) { Field(draft.highest, { draft = draft.copy(highest = it) }, "Highest marks", Icons.Default.TrendingUp) }
                    }
                    Field(draft.lowest, { draft = draft.copy(lowest = it) }, "Lowest marks in test", Icons.Default.TrendingDown)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { Field(draft.venue, { draft = draft.copy(venue = it) }, "Venue", Icons.Default.LocationOn) }
                    Box(Modifier.weight(1f)) { Field(draft.syllabus, { draft = draft.copy(syllabus = it) }, "Syllabus", Icons.Default.LibraryBooks) }
                }
                OutlinedButton(onClick = { attachmentPicker.launch(arrayOf("application/pdf", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "image/jpeg", "image/png")) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Default.AttachFile, null); Spacer(Modifier.width(7.dp)); Text("Add question paper")
                }
                if (attachmentUris.isNotBlank()) Text("${attachmentUris.split("|").size} attachment(s) selected", color = Aqua, style = MaterialTheme.typography.labelSmall)
                OutlinedTextField(
                    value = draft.notes, onValueChange = { draft = draft.copy(notes = it) },
                    label = { Text("Notes / strengths / weaknesses") },
                    leadingIcon = { Icon(Icons.Default.Notes, null) }, modifier = Modifier.fillMaxWidth(),
                    minLines = 2, shape = RoundedCornerShape(14.dp),
                    colors = lightFieldColors()
                )
            }
        },
        confirmButton = {
            Button(
                // A subject selection is enough to create a draft test record.
                enabled = draft.subjectName.isNotBlank() && (requireDateDifferentFrom == null || (draft.testDate.isNotBlank() && draft.testDate != requireDateDifferentFrom)),
                onClick = {
                    val savedDraft = draft.copy(
                        testTitle = draft.testTitle.ifBlank { "Untitled test" },
                        testDate = draft.testDate.ifBlank {
                            SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date())
                        },
                        status = if (draft.testTitle.isBlank() && draft.status == "Done") "Upcoming" else displayTestStatus(draft.status),
                        attachmentUris = attachmentUris
                    )
                    onSave(savedDraft)
                },
                colors = ButtonDefaults.buttonColors(containerColor = Violet),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Save test") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Muted) } }
    )

    if (showDatePicker) {
        val initialMillis = runCatching { SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).parse(draft.testDate)?.time }.getOrNull() ?: System.currentTimeMillis()
        val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(onDismissRequest = { showDatePicker = false }, confirmButton = {
            TextButton(onClick = { state.selectedDateMillis?.let { draft = draft.copy(testDate = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date(it + 12 * 60 * 60 * 1000))) }; showDatePicker = false }) { Text("Select") }
        }, dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } }) { DatePicker(state) }
    }

    if (showTimePicker) {
        val timeState = rememberTimePickerState(
            initialHour = draft.testTime.substringBefore(":").toIntOrNull()?.coerceIn(0, 23) ?: 10,
            initialMinute = draft.testTime.substringAfter(":").take(2).toIntOrNull()?.coerceIn(0, 59) ?: 0,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            icon = { Icon(Icons.Default.Schedule, null, tint = Violet) },
            title = { Text("Select test time") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    val hour = timeState.hour % 12
                    val displayHour = if (hour == 0) 12 else hour
                    val suffix = if (timeState.hour < 12) "AM" else "PM"
                    draft = draft.copy(testTime = "%02d:%02d %s".format(displayHour, timeState.minute, suffix))
                    showTimePicker = false
                }) { Text("Set time") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun Field(value: String, onValueChange: (String) -> Unit, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, label = { Text(label) },
        leadingIcon = { Icon(icon, null, tint = Muted) },
        modifier = Modifier.fillMaxWidth(), singleLine = true,
        shape = RoundedCornerShape(14.dp), colors = lightFieldColors()
    )
}

@Composable
private fun lightFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Violet, unfocusedBorderColor = Color(0xFF43516D),
    cursorColor = Violet,
    focusedTextColor = Ink, unfocusedTextColor = Ink,
    focusedLabelColor = Violet, unfocusedLabelColor = Muted,
    focusedContainerColor = FieldBg, unfocusedContainerColor = FieldBg
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DropdownField(label: String, value: String, options: List<String>, expanded: Boolean, onExpand: (Boolean) -> Unit, onSelect: (String) -> Unit, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = onExpand) {
        OutlinedTextField(value, {}, readOnly = true, label = { Text(label, maxLines = 1, softWrap = false, fontSize = MaterialTheme.typography.labelSmall.fontSize) }, leadingIcon = { Icon(icon, null, tint = Muted) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, modifier = Modifier.fillMaxWidth().menuAnchor(), shape = RoundedCornerShape(14.dp), colors = lightFieldColors(), singleLine = true, textStyle = MaterialTheme.typography.bodySmall.copy(color = Ink))
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { onExpand(false) }) {
            options.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { onSelect(it) }) }
        }
    }
}


/** Maps saved syllabus categories and legacy subject labels to the requested picker groups. */
private fun subjectDropdownGroup(subjectName: String, category: String): String {
    fun normalize(value: String): String = value.lowercase()
        .replace("-", " ")
        .replace("_", " ")
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    val name = normalize(subjectName)
    val cat = normalize(category)
    val categoryText = cat.ifBlank { name }

    fun isPaper(number: Int, roman: String): Boolean {
        val tokens = listOf(
            "gs paper $roman", "gs paper $number", "gs $roman", "gs $number",
            "general studies paper $roman", "general studies paper $number",
            "general studies $roman", "general studies $number"
        )
        return tokens.any { token -> categoryText.contains(token) }
    }

    return when {
        isPaper(1, "i") -> "GS Paper I"
        isPaper(2, "ii") -> "GS Paper II"
        isPaper(3, "iii") -> "GS Paper III"
        isPaper(4, "iv") -> "GS Paper IV"
        name == "essay" || cat.contains("essay") -> "Essay"
        cat.contains("optional") || name.contains("optional") -> "Optional"
        else -> "Other Subjects"
    }
}

@Composable
private fun ScorecardDialog(record: TestPerformanceEntity, onDismiss: () -> Unit, onShareJpg: () -> Unit, onSharePdf: () -> Unit, onDownloadJpg: () -> Unit, onDownloadPdf: () -> Unit) {
    val percent = if (record.maximumMarks != null && record.maximumMarks > 0 && record.marksObtained != null) record.marksObtained / record.maximumMarks * 100 else null
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val context = LocalContext.current
    var showAttachments by remember(record.id, record.attachmentUris) { mutableStateOf(false) }
    val attachments = remember(record.attachmentUris) { record.attachmentUris.split("|").map { it.trim() }.filter { it.isNotBlank() }.distinct() }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(0.96f),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        shape = RoundedCornerShape(22.dp),
        containerColor = PageBg,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.EmojiEvents, null, tint = Color(0xFFE2A52B))
                Spacer(Modifier.width(8.dp))
                Text("Test scorecard", color = Ink, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss, modifier = Modifier.size(52.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close scorecard", tint = Ink, modifier = Modifier.size(30.dp))
                }
            }
        },
        text = {
            Column(Modifier.heightIn(max = screenHeight * 0.60f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = SurfaceCard)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("COSMONAVIGATOR • UPSC ${record.targetExamYear}", color = Violet, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        Text(record.testTitle, color = Ink, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                        Text(record.subjectName, color = Muted)
                        Text(if (percent != null) "${"%.1f".format(percent)}%" else record.status, color = Aqua, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black)
                        if (record.marksObtained != null && record.maximumMarks != null) Text("${record.marksObtained} / ${record.maximumMarks} marks", color = Ink, fontWeight = FontWeight.Bold)
                    }
                }
                ScoreLine("Date & time", "${record.testDate} ${record.testTime}", Icons.Default.CalendarMonth)
                ScoreLine("Category / type", "${record.testCategory} • ${record.testType}", Icons.Default.Category)
                ScoreLine("Status", record.status, Icons.Default.Flag)
                record.rank.takeIf { it.isNotBlank() }?.let { ScoreLine("Rank", it, Icons.Default.Leaderboard) }
                record.questionsAsked?.let { ScoreLine("Questions", "$it asked • ${record.questionsAttempted ?: 0} attempted", Icons.Default.Quiz) }
                record.highestMarks?.let { ScoreLine("Highest marks", it.toString(), Icons.Default.TrendingUp) }
                record.lowestMarks?.let { ScoreLine("Lowest marks", it.toString(), Icons.Default.TrendingDown) }
                record.venue.takeIf { it.isNotBlank() }?.let { ScoreLine("Venue", it, Icons.Default.LocationOn) }
                record.syllabus.takeIf { it.isNotBlank() }?.let { ScoreLine("Syllabus", it, Icons.Default.MenuBook) }
                record.notes.takeIf { it.isNotBlank() }?.let { ScoreLine("Remarks", it, Icons.Default.Notes) }
                if (attachments.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { showAttachments = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Aqua)
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = "View attachments")
                        Spacer(Modifier.width(8.dp))
                        Text("View Attachments (${attachments.size})")
                    }
                }
            }
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Icon-only sharing controls: JPG and PDF both expose the Android share sheet.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onShareJpg, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Image, contentDescription = "Share JPG", tint = Violet, modifier = Modifier.size(25.dp))
                    }
                    IconButton(onClick = onSharePdf, modifier = Modifier.size(48.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = Violet, modifier = Modifier.size(23.dp))
                            Icon(Icons.Default.Share, contentDescription = "Share PDF", tint = Violet, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onDownloadJpg, shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.Download, contentDescription = null)
                        Spacer(Modifier.width(5.dp))
                        Text("Save JPG")
                    }
                    Button(onClick = onDownloadPdf, colors = ButtonDefaults.buttonColors(containerColor = Violet), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.Download, contentDescription = null)
                        Spacer(Modifier.width(5.dp))
                        Text("Save PDF")
                    }
                }
            }
        },
        dismissButton = {}
    )

    if (showAttachments) {
        AlertDialog(
            onDismissRequest = { showAttachments = false },
            containerColor = SurfaceCard,
            title = { Text("Attached files", color = Ink, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    attachments.forEachIndexed { index, rawUri ->
                        val uri = remember(rawUri) { runCatching { Uri.parse(rawUri) }.getOrNull() }
                        val displayName = remember(rawUri) {
                            uri?.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')?.takeIf { it.isNotBlank() }
                                ?: "Attachment ${index + 1}"
                        }
                        Row(
                            Modifier.fillMaxWidth().background(FieldBg, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (displayName.endsWith(".pdf", true)) Icons.Default.PictureAsPdf else Icons.Default.Image,
                                contentDescription = null, tint = Violet
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(displayName, color = Ink, modifier = Modifier.weight(1f), maxLines = 2)
                            IconButton(onClick = {
                                if (uri != null) openTestAttachment(context, uri)
                                else Toast.makeText(context, "Invalid attachment", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(Icons.Default.Visibility, contentDescription = "Open $displayName", tint = Aqua)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAttachments = false }) { Text("Close", color = Aqua) }
            }
        )
    }
}

private fun openTestAttachment(context: android.content.Context, uri: Uri) {
    try {
        val mimeType = context.contentResolver.getType(uri)
            ?: when (uri.toString().substringBefore('?').substringAfterLast('.', "").lowercase(Locale.ROOT)) {
                "pdf" -> "application/pdf"
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                else -> "*/*"
            }
        val viewerUri = if (uri.scheme == "file") {
            val file = File(requireNotNull(uri.path) { "Invalid attachment path." })
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } else uri
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(viewerUri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open attachment"))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app found to open this attachment", Toast.LENGTH_LONG).show()
    } catch (e: Exception) {
        Toast.makeText(context, "Unable to open attachment: ${e.localizedMessage ?: "Unknown error"}", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun ScoreLine(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(Modifier.fillMaxWidth().background(SurfaceCard, RoundedCornerShape(12.dp)).padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Violet); Spacer(Modifier.width(9.dp))
        Column {
            Text(label, color = Muted, style = MaterialTheme.typography.labelSmall)
            Text(value, color = Ink, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun createScoreBitmap(record: TestPerformanceEntity): Bitmap {
    val bitmap = Bitmap.createBitmap(1200, 1500, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.rgb(245, 247, 255); canvas.drawColor(paint.color)
    fun text(value: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false) {
        paint.color = color; paint.textSize = size; paint.typeface = if (bold) Typeface.create("sans-serif", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
        canvas.drawText(value.take(65), x, y, paint)
    }
    val violet = android.graphics.Color.rgb(93, 76, 190)
    val ink = android.graphics.Color.rgb(32, 43, 69)
    val muted = android.graphics.Color.rgb(102, 115, 141)
    paint.color = violet; canvas.drawRoundRect(55f, 55f, 1145f, 380f, 38f, 38f, paint)
    text("COSMONAVIGATOR  |  UPSC ${record.targetExamYear}", 100f, 135f, 34f, android.graphics.Color.WHITE, true)
    text("TEST PERFORMANCE SCORECARD", 100f, 210f, 52f, android.graphics.Color.WHITE, true)
    text(record.testTitle, 100f, 290f, 38f, android.graphics.Color.WHITE, true)
    text(record.subjectName, 100f, 345f, 28f, android.graphics.Color.WHITE)
    var y = 480f
    val rows = listOf(
        "Date & time" to "${record.testDate} ${record.testTime}",
        "Status" to record.status,
        "Category / type" to "${record.testCategory} / ${record.testType}",
        "Marks obtained" to "${record.marksObtained ?: "-"} / ${record.maximumMarks ?: "-"}",
        "Percentage" to if (record.maximumMarks != null && record.maximumMarks > 0 && record.marksObtained != null) "%.1f%%".format(record.marksObtained / record.maximumMarks * 100) else "-",
        "Questions" to "${record.questionsAsked ?: "-"} asked / ${record.questionsAttempted ?: "-"} attempted",
        "Rank" to record.rank.ifBlank { "-" },
        "Highest / lowest" to "${record.highestMarks ?: "-"} / ${record.lowestMarks ?: "-"}",
        "Venue" to record.venue.ifBlank { "-" },
        "Syllabus" to record.syllabus.ifBlank { "-" },
        "Remarks" to record.notes.ifBlank { "-" }
    )
    rows.forEachIndexed { index, pair ->
        paint.color = if (index % 2 == 0) android.graphics.Color.WHITE else android.graphics.Color.rgb(235, 239, 250)
        canvas.drawRoundRect(60f, y - 42f, 1140f, y + 35f, 16f, 16f, paint)
        text(pair.first, 90f, y + 8f, 25f, muted, true)
        text(pair.second, 430f, y + 8f, 25f, ink)
        y += 88f
    }
    text("Generated by CosmoNavigator", 80f, 1450f, 22f, muted)
    return bitmap
}

private fun saveScorecard(context: android.content.Context, record: TestPerformanceEntity, format: String, result: (String) -> Unit) {
    runCatching {
        val safeTitle = record.testTitle.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val name = "CosmoNavigator_${safeTitle}_${System.currentTimeMillis()}"
        val mime = if (format == "jpg") "image/jpeg" else "application/pdf"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.$format")
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/CosmoNavigator")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("Could not create download")
            context.contentResolver.openOutputStream(uri)?.use { output ->
                if (format == "jpg") check(createScoreBitmap(record).compress(Bitmap.CompressFormat.JPEG, 94, output)) { "Could not encode JPG" }
                else writeScorePdf(record, output)
            } ?: error("Could not write file")
        } else {
            val folder = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "CosmoNavigator").apply { mkdirs() }
            val file = File(folder, "$name.$format")
            FileOutputStream(file).use { output ->
                if (format == "jpg") check(createScoreBitmap(record).compress(Bitmap.CompressFormat.JPEG, 94, output)) { "Could not encode JPG" }
                else writeScorePdf(record, output)
            }
        }
        result(if (Build.VERSION.SDK_INT >= 29) "Saved to Downloads/CosmoNavigator" else "Saved in app Downloads/CosmoNavigator")
    }.onFailure { result("Export failed: ${it.message}") }
}

private fun writeScorePdf(record: TestPerformanceEntity, output: java.io.OutputStream) {
    val pdf = PdfDocument()
    val bitmap = createScoreBitmap(record)
    var scaled: Bitmap? = null
    try {
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        scaled = Bitmap.createScaledBitmap(bitmap, 595, 744, true)
        page.canvas.drawBitmap(scaled, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG))
        pdf.finishPage(page)
        pdf.writeTo(output)
        output.flush()
    } finally {
        scaled?.recycle()
        bitmap.recycle()
        pdf.close()
    }
}

private fun shareScorecard(context: android.content.Context, record: TestPerformanceEntity, format: String) {
    try {
        val folder = File(context.cacheDir, "scorecards").apply { mkdirs() }
        val extension = if (format == "jpg") "jpg" else "pdf"
        val outputFile = File(folder, "CosmoNavigator_Scorecard_${System.currentTimeMillis()}.$extension")
        FileOutputStream(outputFile).use { output ->
            if (format == "jpg") {
                check(createScoreBitmap(record).compress(Bitmap.CompressFormat.JPEG, 94, output)) { "Could not encode JPG" }
            } else writeScorePdf(record, output)
        }
        check(outputFile.exists() && outputFile.length() > 0L) { "Scorecard file is empty" }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outputFile)
        val mime = if (format == "jpg") "image/jpeg" else "application/pdf"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "CosmoNavigator scorecard", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share test scorecard"))
    } catch (error: Exception) {
        Toast.makeText(context, "Share failed: ${error.localizedMessage ?: error.javaClass.simpleName}", Toast.LENGTH_LONG).show()
    }
}

private fun parseTestDate(value: String): Long = try {
    SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).apply { isLenient = false }.parse(value)?.time ?: 0L
} catch (_: Exception) { 0L }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MultiDateTestDialog(
    subjects: List<UpscSubjectEntity>,
    optionalSubjectName: String = "",
    onDismiss: () -> Unit,
    onGenerate: (String, String, List<String>) -> Unit
) {
    var selectedSubjectName by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("UPSC") }
    var subjectExpanded by remember { mutableStateOf(false) }
    val selectedDates = remember { mutableStateListOf<String>() }
    var showPicker by remember { mutableStateOf(false) }

    val groupedSubjects = linkedMapOf(
        "GS Paper I" to listOf("Ancient History", "Medieval History", "Modern History", "Post Independence", "Art & Culture", "Indian Society", "World Geography"),
        "GS Paper II" to listOf("Indian Polity", "Governance", "International Relations", "Social Justice"),
        "GS Paper III" to listOf("General Science & Technology", "Indian Economy", "Environment & Ecology", "Internal Security", "Disaster Management"),
        "GS Paper IV" to listOf("Ethics, Integrity & Aptitude")
    )
    val optionalName = optionalSubjectName.trim()
    val additionalTestSubjects = listOf(
        "Essay" to "Essay",
        (if (optionalName.isNotBlank()) "$optionalName Paper I" else "Optional Paper I") to "Optional",
        (if (optionalName.isNotBlank()) "$optionalName Paper II" else "Optional Paper II") to "Optional",
        "English" to "Language Papers",
        "Hindi" to "Language Papers",
        "CSAT" to "CSAT",
        "Current Affair Magazine Test" to "Current Affairs"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(0.96f),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Generate multiple test records", color = Ink, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 430.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Choose one subject from the same UPSC subject list used in Add/Edit Test, then add every test date.", color = Muted, style = MaterialTheme.typography.bodySmall)
                ExposedDropdownMenuBox(expanded = subjectExpanded, onExpandedChange = { subjectExpanded = it }) {
                    OutlinedTextField(
                        value = selectedSubjectName,
                        onValueChange = {}, readOnly = true,
                        label = { Text("UPSC subject", color = Muted) },
                        leadingIcon = { Icon(Icons.Default.MenuBook, null, tint = Violet) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(subjectExpanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(),
                        shape = RoundedCornerShape(14.dp), colors = lightFieldColors(),
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = Ink), singleLine = true
                    )
                    ExposedDropdownMenu(expanded = subjectExpanded, onDismissRequest = { subjectExpanded = false }, modifier = Modifier.background(SurfaceCard)) {
                        groupedSubjects.forEach { (groupName, groupItems) ->
                            DropdownMenuItem(text = { Text(groupName.uppercase(), color = Violet, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall) }, onClick = {}, enabled = false)
                            groupItems.forEach { name ->
                                DropdownMenuItem(text = { Text(name, color = Ink, maxLines = 1) }, onClick = {
                                    selectedSubjectName = name; selectedCategory = groupName; subjectExpanded = false
                                }, colors = MenuDefaults.itemColors(textColor = Ink))
                            }
                        }
                        DropdownMenuItem(text = { Text("OTHER TEST SUBJECTS", color = Violet, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall) }, onClick = {}, enabled = false)
                        additionalTestSubjects.forEach { (name, category) ->
                            DropdownMenuItem(text = { Text(name, color = Ink, maxLines = 1) }, onClick = {
                                selectedSubjectName = name; selectedCategory = category; subjectExpanded = false
                            }, colors = MenuDefaults.itemColors(textColor = Ink))
                        }
                    }
                }
                OutlinedButton(onClick = { showPicker = true }, enabled = selectedSubjectName.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Add test date") }
                if (selectedDates.isNotEmpty()) {
                    Text("Selected dates (${selectedDates.size})", color = Ink, fontWeight = FontWeight.Bold)
                    selectedDates.sortedBy { parseTestDate(it) }.forEach { date ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CalendarToday, null, tint = Violet); Spacer(Modifier.width(8.dp)); Text(date, modifier = Modifier.weight(1f), color = Ink)
                            IconButton(onClick = { selectedDates.remove(date) }) { Icon(Icons.Default.Close, "Remove date", tint = Color(0xFFD85C70)) }
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { if (selectedSubjectName.isNotBlank()) onGenerate(selectedSubjectName, selectedCategory, selectedDates.distinct().sortedBy { parseTestDate(it) }) }, enabled = selectedSubjectName.isNotBlank() && selectedDates.isNotEmpty(), colors = ButtonDefaults.buttonColors(containerColor = Violet)) { Text("Generate ${selectedDates.size} records") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = SurfaceCard
    )
    if (showPicker) {
        val dateState = rememberDatePickerState(initialSelectedDateMillis = System.currentTimeMillis())
        DatePickerDialog(onDismissRequest = { showPicker = false }, confirmButton = {
            TextButton(onClick = {
                dateState.selectedDateMillis?.let { millis ->
                    val date = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date(millis + 12 * 60 * 60 * 1000))
                    if (date !in selectedDates) selectedDates.add(date)
                }
                showPicker = false
            }) { Text("Add date") }
        }, dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancel") } }) { DatePicker(dateState) }
    }
}

internal data class TestDraft(
    val id: Int = 0, val subjectId: Int? = null, val subjectName: String = "", val category: String = "Custom", val testTitle: String = "",
    val testCategory: String = "Weekly Test", val testType: String = "Objective", val testDate: String = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date()),
    val testTime: String = "", val status: String = "Upcoming", val marks: String = "", val maximum: String = "", val questions: String = "", val attempted: String = "", val rank: String = "", val highest: String = "", val lowest: String = "", val attachmentUris: String = "", val venue: String = "", val syllabus: String = "", val notes: String = ""
) {
    fun toEntity(year: Int, recordId: Int) = TestPerformanceEntity(id = recordId, targetExamYear = year, subjectId = subjectId, subjectName = subjectName.trim(), category = category, testTitle = testTitle.trim(), testCategory = testCategory, testType = testType, testDate = testDate.trim(), testTime = testTime.trim(), status = status, marksObtained = marks.toDoubleOrNull(), maximumMarks = maximum.toDoubleOrNull(), questionsAsked = questions.toIntOrNull(), questionsAttempted = attempted.toIntOrNull(), rank = rank, highestMarks = highest.toDoubleOrNull(), lowestMarks = lowest.toDoubleOrNull(), attachmentUris = attachmentUris, venue = venue, syllabus = syllabus, notes = notes)
    companion object {
        fun from(r: TestPerformanceEntity) = TestDraft(r.id, r.subjectId, r.subjectName, r.category, r.testTitle, r.testCategory, r.testType, r.testDate, r.testTime, displayTestStatus(r.status), r.marksObtained?.toString() ?: "", r.maximumMarks?.toString() ?: "", r.questionsAsked?.toString() ?: "", r.questionsAttempted?.toString() ?: "", r.rank, r.highestMarks?.toString() ?: "", r.lowestMarks?.toString() ?: "", r.attachmentUris, r.venue, r.syllabus, r.notes)
    }
}



/**
 * Copies selected Test Performance attachments to private storage immediately.
 * Their persisted file URIs remain readable by backup after the picker closes.
 */
private fun copyTestAttachmentToPrivateStorage(context: android.content.Context, source: Uri): Uri {
    val folder = File(context.filesDir, "test_performance_attachments").apply { if (!exists()) mkdirs() }
    val resolver = context.contentResolver
    val displayName = resolver.query(source, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        ?.takeIf { !it.isNullOrBlank() }
    val safeName = (displayName ?: "attachment").replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
    val extension = safeName.substringAfterLast('.', "").takeIf { it.matches(Regex("[A-Za-z0-9]{1,8}")) }
        ?.let { ".$it" } ?: ".bin"
    val destination = File.createTempFile("test_${System.currentTimeMillis()}_", extension, folder)
    try {
        resolver.openInputStream(source)?.use { input ->
            FileOutputStream(destination).use { output -> input.copyTo(output) }
        } ?: throw java.io.IOException("Unable to open selected attachment.")
        return Uri.fromFile(destination)
    } catch (error: Exception) {
        destination.delete()
        throw error
    }
}
