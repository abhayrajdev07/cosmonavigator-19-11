
package com.cosmotrinity.cosmonavigator.ui.planner

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.cosmotrinity.cosmonavigator.data.CosmoDatabase
import com.cosmotrinity.cosmonavigator.data.upsc.lecture.UpscLectureEntity
import com.cosmotrinity.cosmonavigator.data.upsc.lecture.UpscLectureRepository
import com.cosmotrinity.cosmonavigator.data.upsc.lectureschedule.UpscLectureScheduleEntity
import com.cosmotrinity.cosmonavigator.data.upsc.lectureschedule.UpscLectureScheduleRepository
import com.cosmotrinity.cosmonavigator.data.upsc.subject.UpscSubjectRepository
import com.cosmotrinity.cosmonavigator.ui.theme.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private fun parseLectureDate(value: String): Calendar? {
    if (value.isBlank()) return null
    return try {
        val format = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).apply {
            isLenient = false
        }
        val date = format.parse(value) ?: return null
        Calendar.getInstance().apply { time = date }
    } catch (_: Exception) {
        null
    }
}

private fun todayText(): String =
    SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Calendar.getInstance().time)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LectureManagementScreen(
    subjectId: Int,
    subjectName: String,
    lectureRepository: UpscLectureRepository,
    subjectRepository: UpscSubjectRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val scheduleRepository = remember(context) {
        val database = CosmoDatabase.getDatabase(context)
        UpscLectureScheduleRepository(
            context.applicationContext,
            database.upscLectureScheduleDao(),
            database.upscLectureDao()
        )
    }

    val lectures by lectureRepository.getLecturesBySubject(subjectId)
        .collectAsState(initial = emptyList())

    var schedule by remember { mutableStateOf<UpscLectureScheduleEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showGenerateDialog by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showResetScheduleDialog by remember { mutableStateOf(false) }
    var showDeleteAllDialog by remember { mutableStateOf(false) }
    var editingLecture by remember { mutableStateOf<UpscLectureEntity?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    var manualTitle by remember { mutableStateOf("") }
    var manualDate by remember { mutableStateOf("") }
    var manualNotes by remember { mutableStateOf("") }

    var generateCountInput by remember { mutableStateOf("1") }
    var generateStartDate by remember { mutableStateOf(todayText()) }
    var startDate by remember { mutableStateOf(todayText()) }
    var timeText by remember { mutableStateOf("08:00") }
    // Fixed schedule: Monday to Saturday. Sunday is always excluded.
    val selectedDays = remember { setOf(1, 2, 3, 4, 5, 6) }
    val skipSunday = true

    LaunchedEffect(subjectId) {
        schedule = scheduleRepository.get(subjectId)
        schedule?.let {
            startDate = it.startDate
            timeText = "%02d:%02d".format(it.lectureTimeMinutes / 60, it.lectureTimeMinutes % 60)
        }
    }

    val completedCount = lectures.count { it.isCompleted }
    val pendingCount = lectures.size - completedCount
    val progress = if (lectures.isNotEmpty()) completedCount.toFloat() / lectures.size else 0f

    suspend fun syncSubjectStats() {
        val total = lectureRepository.getTotalLectureCount(subjectId)
        val completed = lectureRepository.getCompletedLectureCount(subjectId)
        val subject = subjectRepository.getSubjectById(subjectId).first()
        if (subject != null) {
            subjectRepository.updateSubject(
                subject.copy(
                    totalLectures = total,
                    completedLectures = completed
                )
            )
        }
    }

    // Generate a separate batch of 1–200 lectures, independent of schedule settings.
    suspend fun generateLectureBatch(count: Int, firstDate: String) {
        require(count in 1..200) { "Choose between 1 and 100 lectures." }
        val calendar = parseLectureDate(firstDate)
            ?: throw IllegalArgumentException("Choose a valid starting date.")

        val existingCount = lectureRepository.getTotalLectureCount(subjectId)
        lectureRepository.generateLectures(subjectId, existingCount + count)

        val allLectures = lectureRepository.getLecturesBySubject(subjectId)
            .first()
            .sortedBy { it.lectureNumber }
        val newLectures = allLectures.takeLast(count)
        if (newLectures.size != count) {
            throw IllegalStateException("Could not create all requested lecture records.")
        }

        val dateFormat = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
        newLectures.forEach { lecture ->
            while (calendar.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
                calendar.add(Calendar.DAY_OF_MONTH, 1)
            }
            lectureRepository.updateLecture(
                lecture.copy(
                    scheduledDate = dateFormat.format(calendar.time),
                    // Generated lectures are completed by default.
                    // Unticking the lecture checkbox changes it back to Pending.
                    isCompleted = true,
                    completedAt = System.currentTimeMillis()
                )
            )
            calendar.add(Calendar.DAY_OF_MONTH, 1)
        }
        syncSubjectStats()
    }

    Scaffold(
        containerColor = CosmicBackground,
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = CosmicTextPrimary)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "Lecture Management",
                        color = CosmicTextPrimary,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(subjectName, color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = CosmicPrimary, modifier = Modifier.size(28.dp))
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = CosmicSurface)
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Analytics, contentDescription = null, tint = CosmicSecondary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "LECTURE PROGRESS",
                                color = CosmicTextSecondary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            LectureSummary("Total", lectures.size, Color(0xFF75B8FF), Icons.AutoMirrored.Filled.LibraryBooks)
                            LectureSummary("Completed", completedCount, Color(0xFF55D6A0), Icons.Default.CheckCircle)
                            LectureSummary("Pending", pendingCount, Color(0xFFFFC857), Icons.Default.Schedule)
                        }
                        Spacer(Modifier.height(16.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(8.dp),
                            color = Color(0xFF55D6A0),
                            trackColor = CosmicSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("${(progress * 100).toInt()}% completed", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }

                // Schedule setup and batch generation are independent features.
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = CosmicSurface)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = CosmicPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("CLASS SCHEDULE", color = CosmicTextPrimary, fontWeight = FontWeight.Bold)
                        }
                        if (schedule == null) {
                            Text("Set your regular class date and time. This does not limit manual lecture generation.", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                        } else {
                            Text("Starts ${schedule!!.startDate} · ${"%02d:%02d".format(schedule!!.lectureTimeMinutes / 60, schedule!!.lectureTimeMinutes % 60)}", color = CosmicTextPrimary)
                            Text("Monday – Saturday · Sunday off", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(
                            onClick = { showScheduleDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (schedule == null) "Schedule setup" else "Edit schedule")
                        }
                        if (schedule != null) {
                            OutlinedButton(
                                onClick = { showResetScheduleDialog = true },
                                enabled = !isProcessing,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = CosmicError)
                            ) {
                                Icon(Icons.Default.RestartAlt, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Reset Schedule")
                            }
                        }
                        Button(
                            onClick = {
                                generateCountInput = "1"
                                generateStartDate = todayText()
                                showGenerateDialog = true
                            },
                            enabled = !isProcessing,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = CosmicPrimary),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Generate now")
                        }
                        Text("Generate a new batch whenever you need. Choose 1–200 lectures and a starting date.", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }

                OutlinedButton(
                    onClick = { showDeleteAllDialog = true },
                    enabled = lectures.isNotEmpty() && !isProcessing,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = CosmicError)
                    Spacer(Modifier.width(5.dp))
                    Text("Delete all", color = CosmicError)
                }

                if (message != null) {
                    Text(message!!, color = CosmicSecondary, style = MaterialTheme.typography.bodySmall)
                }
                if (isProcessing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CosmicPrimary)

                Text(
                    "YOUR LECTURES (${lectures.size})",
                    color = CosmicTextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )

                if (lectures.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 44.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = CosmicTextSecondary, modifier = Modifier.size(52.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("No lectures added yet", color = CosmicTextPrimary, fontWeight = FontWeight.SemiBold)
                        Text("Configure automatic generation or add a lecture manually.", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    lectures.forEach { lecture ->
                        val statusColor = if (lecture.isCompleted) Color(0xFF55D6A0) else Color(0xFFFFC857)
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = CosmicSurface)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = lecture.isCompleted,
                                    onCheckedChange = { checked ->
                                        scope.launch {
                                            try {
                                                lectureRepository.markLectureCompleted(lecture, checked)
                                                syncSubjectStats()
                                                message = "Lecture progress saved."
                                            } catch (_: Exception) {
                                                message = "Unable to update lecture."
                                            }
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = Color(0xFF55D6A0))
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("LECTURE ${lecture.lectureNumber}", color = CosmicSecondary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    Text(lecture.title, color = CosmicTextPrimary, fontWeight = FontWeight.SemiBold)
                                    if (lecture.scheduledDate.isNotBlank()) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = CosmicSecondary, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(lecture.scheduledDate, color = CosmicTextSecondary, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    if (lecture.notes.isNotBlank()) {
                                        Text("Notes added", color = CosmicSecondary, style = MaterialTheme.typography.labelSmall)
                                    }
                                    Text(if (lecture.isCompleted) "Completed" else "Pending", color = statusColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
                                }
                                IconButton(onClick = { editingLecture = lecture }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit lecture", tint = CosmicSecondary)
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            try {
                                                lectureRepository.deleteLecture(lecture.id, subjectId)
                                                syncSubjectStats()
                                                message = "Lecture deleted and remaining lectures renumbered."
                                            } catch (_: Exception) {
                                                message = "Unable to delete lecture."
                                            }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete lecture", tint = CosmicError)
                                }
                            }
                        }
                    }
                }
            }

            ExtendedFloatingActionButton(
                onClick = {
                    manualTitle = ""
                    manualDate = ""
                    manualNotes = ""
                    showAddDialog = true
                },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, bottom = 16.dp),
                icon = {
                    Icon(Icons.Default.Add, contentDescription = null)
                },
                text = {
                    Text("Add lecture", fontWeight = FontWeight.SemiBold)
                },
                containerColor = CosmicPrimary,
                contentColor = Color.White,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 8.dp,
                    pressedElevation = 12.dp
                )
            )
        }
    }

    // Add one manual lecture. This remains available after the automatic target is reached.
    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            icon = { Icon(Icons.Default.LibraryAdd, contentDescription = null, tint = CosmicPrimary) },
            title = { Text("Add lecture", color = CosmicTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = manualTitle,
                        onValueChange = { manualTitle = it },
                        label = { Text("Lecture title") },
                        leadingIcon = { Icon(Icons.Default.MenuBook, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = manualDate,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Lecture date (optional)") },
                        placeholder = { Text("Select date") },
                        leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (manualDate.isNotBlank()) {
                                    IconButton(onClick = { manualDate = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear date")
                                    }
                                }
                                IconButton(onClick = {
                                    val cal = parseLectureDate(manualDate) ?: Calendar.getInstance()
                                    DatePickerDialog(
                                        context,
                                        { _, year, month, day ->
                                            manualDate = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
                                                .format(Calendar.getInstance().apply { set(year, month, day) }.time)
                                        },
                                        cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
                                    ).show()
                                }) {
                                    Icon(Icons.Default.CalendarMonth, contentDescription = "Choose lecture date")
                                }
                            }
                        }
                    )
                    OutlinedTextField(
                        value = manualNotes,
                        onValueChange = { updated -> manualNotes = updated.take(1000) },
                        label = { Text("Notes (optional)") },
                        leadingIcon = { Icon(Icons.Default.Notes, contentDescription = null) },
                        placeholder = { Text("Write your lecture notes here…") },
                        minLines = 3,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { clipboardManager.setText(AnnotatedString(manualNotes)) }, enabled = manualNotes.isNotEmpty()) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Copy")
                            }
                            TextButton(onClick = {
                                val pasted = clipboardManager.getText()?.text.orEmpty()
                                manualNotes = (manualNotes + pasted).take(1000)
                            }) {
                                Icon(Icons.Default.ContentPaste, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Paste")
                            }
                        }
                        Text("${manualNotes.length}/1000", color = CosmicTextSecondary, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = manualTitle.isNotBlank() &&
                            (manualDate.isBlank() || parseLectureDate(manualDate) != null),
                    onClick = {
                        scope.launch {
                            try {
                                lectureRepository.addManualLecture(
                                    subjectId = subjectId,
                                    title = manualTitle,
                                    scheduledDate = manualDate,
                                    durationMinutes = 0,
                                    notes = manualNotes.trim()
                                )
                                syncSubjectStats()
                                message = "Manual lecture added."
                                showAddDialog = false
                            } catch (error: Exception) {
                                message = error.message ?: "Unable to add lecture."
                            }
                        }
                    }
                ) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }

    // Generate Now dialog: each press creates only the requested new batch.
    if (showGenerateDialog) {
        val requestedCount = generateCountInput.toIntOrNull()
        AlertDialog(
            onDismissRequest = { showGenerateDialog = false },
            icon = { Icon(Icons.Default.PlaylistAdd, contentDescription = null, tint = CosmicPrimary) },
            title = { Text("Generate lectures", color = CosmicTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = generateCountInput,
                        onValueChange = { generateCountInput = it.filter(Char::isDigit).take(3) },
                        label = { Text("Number of lectures (1–200)") },
                        leadingIcon = { Icon(Icons.Default.Numbers, contentDescription = null) },
                        singleLine = true,
                        isError = requestedCount != null && requestedCount !in 1..200,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = generateStartDate,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Starting date") },
                        leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = {
                                val cal = parseLectureDate(generateStartDate) ?: Calendar.getInstance()
                                DatePickerDialog(
                                    context,
                                    { _, year, month, day ->
                                        generateStartDate = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
                                            .format(Calendar.getInstance().apply { set(year, month, day) }.time)
                                    },
                                    cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            }) { Icon(Icons.Default.EditCalendar, contentDescription = "Choose starting date") }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Dates are assigned one lecture per day. Sundays are skipped. New lectures start as Completed. Untick any lecture to mark it Pending.", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Button(
                    enabled = requestedCount != null && requestedCount in 1..200 &&
                            parseLectureDate(generateStartDate) != null && !isProcessing,
                    onClick = {
                        scope.launch {
                            try {
                                isProcessing = true
                                generateLectureBatch(requestedCount!!, generateStartDate)
                                message = "$requestedCount lectures generated successfully."
                                showGenerateDialog = false
                            } catch (error: Exception) {
                                message = error.message ?: "Unable to generate lectures."
                            } finally {
                                isProcessing = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CosmicPrimary)
                ) { Text("Generate") }
            },
            dismissButton = { TextButton(onClick = { showGenerateDialog = false }) { Text("Cancel") } },
            containerColor = CosmicSurface,
            shape = RoundedCornerShape(22.dp)
        )
    }

    // Compact automatic schedule setup. Monday-Saturday are fixed; Sunday is always off.
    if (showScheduleDialog) {
        val parsedTime = timeText.split(":").let { parts ->
            if (parts.size == 2) {
                val h = parts[0].toIntOrNull()
                val m = parts[1].toIntOrNull()
                if (h != null && m != null && h in 0..23 && m in 0..59) h * 60 + m else null
            } else null
        }
        AlertDialog(
            onDismissRequest = { showScheduleDialog = false },
            icon = { Icon(Icons.Default.EventRepeat, contentDescription = null, tint = CosmicPrimary) },
            title = { Text("Lecture schedule", color = CosmicTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    OutlinedTextField(
                        value = startDate,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Start date") },
                        leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = {
                                val cal = parseLectureDate(startDate) ?: Calendar.getInstance()
                                DatePickerDialog(
                                    context,
                                    { _, year, month, day ->
                                        startDate = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
                                            .format(Calendar.getInstance().apply { set(year, month, day) }.time)
                                    },
                                    cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            }) { Icon(Icons.Default.EditCalendar, contentDescription = "Choose start date") }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            val parts = timeText.split(":")
                            val hour = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 8
                            val minute = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
                            TimePickerDialog(
                                context,
                                { _, h, m -> timeText = "%02d:%02d".format(h, m) },
                                hour, minute, false
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.AccessTime, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Daily class time · $timeText")
                    }
                    Surface(
                        color = CosmicSurfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Icon(Icons.Default.EventAvailable, contentDescription = null, tint = Color(0xFF55D6A0))
                            Column {
                                Text("Monday – Saturday", color = CosmicTextPrimary, fontWeight = FontWeight.SemiBold)
                                Text("Sunday is always off", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Text(
                        "Class time is saved as a reference only. Use Generate Now whenever you want to create a separate batch of lectures.",
                        color = CosmicTextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = parseLectureDate(startDate) != null && parsedTime != null && !isProcessing,
                    onClick = {
                        scope.launch {
                            try {
                                isProcessing = true
                                schedule = scheduleRepository.configure(
                                    subjectId = subjectId,
                                    // Kept only for compatibility with the existing schedule model.
                                    // Batch size is selected separately in Generate Now.
                                    targetLectureCount = schedule?.targetLectureCount ?: 500,
                                    startDate = startDate,
                                    timeMinutes = parsedTime!!,
                                    allowedDays = selectedDays,
                                    skipSunday = true
                                )
                                message = "Class schedule saved. Monday to Saturday; Sunday off."
                                showScheduleDialog = false
                            } catch (error: Exception) {
                                message = error.message ?: "Unable to save schedule."
                            } finally {
                                isProcessing = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CosmicPrimary)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Save")
                }
            },
            dismissButton = { TextButton(onClick = { showScheduleDialog = false }) { Text("Cancel") } },
            containerColor = CosmicSurface,
            shape = RoundedCornerShape(22.dp)
        )
    }

    if (showResetScheduleDialog) {
        AlertDialog(
            onDismissRequest = { showResetScheduleDialog = false },
            icon = { Icon(Icons.Default.RestartAlt, contentDescription = null, tint = CosmicError) },
            title = { Text("Reset class schedule?", color = CosmicTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This cancels the automatic schedule and removes its saved settings for this subject. Existing lectures, dates, completion status, and notes will remain unchanged. You can set up a new schedule anytime.",
                    color = CosmicTextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !isProcessing,
                    onClick = {
                        scope.launch {
                            try {
                                isProcessing = true
                                scheduleRepository.reset(subjectId)
                                schedule = null
                                startDate = todayText()
                                timeText = "08:00"
                                message = "Class schedule reset. Existing lectures were kept."
                            } catch (error: Exception) {
                                message = error.message ?: "Unable to reset class schedule."
                            } finally {
                                isProcessing = false
                                showResetScheduleDialog = false
                            }
                        }
                    }
                ) { Text("Reset Schedule", color = CosmicError) }
            },
            dismissButton = {
                TextButton(onClick = { showResetScheduleDialog = false }) { Text("Cancel") }
            },
            containerColor = CosmicSurface,
            shape = RoundedCornerShape(22.dp)
        )
    }

    if (showDeleteAllDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAllDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = CosmicError) },
            title = { Text("Delete all lectures?") },
            text = { Text("This permanently removes all lecture records and their notes for this subject. Your automatic schedule settings remain saved.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            try {
                                lectureRepository.deleteAllLectures(subjectId)
                                syncSubjectStats()
                                message = "All lectures deleted."
                            } catch (_: Exception) {
                                message = "Unable to delete lectures."
                            } finally {
                                showDeleteAllDialog = false
                            }
                        }
                    }
                ) { Text("Delete all", color = CosmicError) }
            },
            dismissButton = { TextButton(onClick = { showDeleteAllDialog = false }) { Text("Cancel") } }
        )
    }

    editingLecture?.let { lecture ->
        var title by remember(lecture.id) { mutableStateOf(lecture.title) }
        var date by remember(lecture.id) { mutableStateOf(lecture.scheduledDate) }
        var notes by remember(lecture.id) { mutableStateOf(lecture.notes) }

        AlertDialog(
            onDismissRequest = { editingLecture = null },
            icon = { Icon(Icons.Default.EditNote, contentDescription = null, tint = CosmicSecondary) },
            title = { Text("Edit Lecture ${lecture.lectureNumber}") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Lecture title") },
                        leadingIcon = { Icon(Icons.Default.MenuBook, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = date,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Lecture date") },
                        leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = {
                                val cal = parseLectureDate(date) ?: Calendar.getInstance()
                                DatePickerDialog(
                                    context,
                                    { _, year, month, day ->
                                        date = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
                                            .format(Calendar.getInstance().apply { set(year, month, day) }.time)
                                    },
                                    cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            }) {
                                Icon(Icons.Default.CalendarMonth, contentDescription = "Choose lecture date")
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it.take(1000) },
                        label = { Text("Lecture notes") },
                        leadingIcon = { Icon(Icons.Default.Notes, contentDescription = null) },
                        placeholder = { Text("View or edit the complete lecture note…") },
                        minLines = 4,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { clipboardManager.setText(AnnotatedString(notes)) }, enabled = notes.isNotEmpty()) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Copy")
                            }
                            TextButton(onClick = {
                                val pasted = clipboardManager.getText()?.text.orEmpty()
                                notes = (notes + pasted).take(1000)
                            }) {
                                Icon(Icons.Default.ContentPaste, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Paste")
                            }
                        }
                        Text("${notes.length}/1000", color = CosmicTextSecondary, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = title.isNotBlank() &&
                            (date.isBlank() || parseLectureDate(date) != null),
                    onClick = {
                        scope.launch {
                            try {
                                lectureRepository.updateLecture(
                                    lecture.copy(
                                        title = title.trim(),
                                        scheduledDate = date,
                                        notes = notes.trim()
                                    )
                                )
                                syncSubjectStats()
                                message = "Lecture details saved."
                                editingLecture = null
                            } catch (_: Exception) {
                                message = "Unable to save lecture details."
                            }
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingLecture = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun LectureSummary(
    label: String,
    value: Int,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Text(value.toString(), color = color, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        Text(label, color = CosmicTextSecondary, style = MaterialTheme.typography.labelSmall)
    }
}




