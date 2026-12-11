package com.cosmotrinity.cosmonavigator.ui.timetable

import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.cosmotrinity.cosmonavigator.data.sundaytimetable.SundayTimetableEntity
import com.cosmotrinity.cosmonavigator.data.sundaytimetable.SundayTimetableRepository
import com.cosmotrinity.cosmonavigator.ui.theme.*
import kotlinx.coroutines.launch

private data class SundayActivityType(
    val title: String,
    val icon: ImageVector,
    val countsAsStudy: Boolean
)

private val sundayActivityTypes = listOf(
    SundayActivityType("Classroom Lecture", Icons.Default.School, true),
    SundayActivityType("Self Study", Icons.Default.MenuBook, true),
    SundayActivityType("Notes Revision", Icons.Default.History, true),
    SundayActivityType("PYQs", Icons.Default.Quiz, true),
    SundayActivityType("Answer Writing", Icons.Default.Edit, true),
    SundayActivityType("Current Affairs", Icons.Default.Newspaper, true),
    SundayActivityType("Other", Icons.Default.MoreHoriz, false)
)

private fun getSundayActivityType(title: String): SundayActivityType {
    return sundayActivityTypes.firstOrNull { it.title == title }
        ?: sundayActivityTypes.first { it.title == "Self Study" }
}


private fun sundayFormatTime(minutes: Int): String {
    val value = ((minutes % 1440) + 1440) % 1440
    val hour = value / 60
    val minute = value % 60
    val period = if (hour < 12) "AM" else "PM"
    val displayHour = if (hour % 12 == 0) 12 else hour % 12
    return "%02d:%02d %s".format(displayHour, minute, period)
}

@Composable
fun SundayTimetableEditorScreen(
    repository: SundayTimetableRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activities by repository.observeActivities().collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<SundayTimetableEntity?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<SundayTimetableEntity?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    // Handle Android system Back / edge-swipe while this editor is visible.
    // Dialogs keep their own back-dismiss behavior.
    BackHandler(enabled = !showDialog && deleteTarget == null) {
        onBack()
    }

    Scaffold(
        containerColor = CosmicBackground,
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth().background(CosmicBackground).padding(horizontal = 12.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = CosmicTextPrimary) }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sunday Timetable", color = CosmicTextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("A separate routine for Sundays only", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                Icon(Icons.Default.Schedule, contentDescription = null, tint = CosmicPrimary, modifier = Modifier.size(25.dp))
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = null; showDialog = true }, containerColor = CosmicPrimary, contentColor = CosmicBackground) {
                Icon(Icons.Default.Add, contentDescription = "Add Sunday activity")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(CosmicBackground).padding(padding).padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = CosmicSurface)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Sunday is independent", color = CosmicTextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Text("Your regular daily timetable remains unchanged. Sunday classroom lectures are disabled by default when newly added; enable them only when you want an extra class.", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Text("${activities.count { it.isEnabled }} active • ${activities.count { !it.isEnabled }} disabled", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
            }
            if (activities.isEmpty()) {
                item {
                    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = CosmicSurface)) {
                        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Schedule, contentDescription = null, tint = CosmicPrimary, modifier = Modifier.size(32.dp))
                            Text("No Sunday activities yet", color = CosmicTextPrimary, fontWeight = FontWeight.SemiBold)
                            Text("Tap + to create your Sunday routine.", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            items(activities, key = { it.id }) { activity ->
                Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = CosmicSurface)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(activity.title, color = if (activity.isEnabled) CosmicTextPrimary else CosmicTextSecondary, fontWeight = FontWeight.SemiBold)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        getSundayActivityType(activity.activityType).icon,
                                        contentDescription = null,
                                        tint = CosmicPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        if (activity.isEnabled) activity.activityType else "${activity.activityType} • Disabled",
                                        color = CosmicTextSecondary,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            Switch(checked = activity.isEnabled, onCheckedChange = { enabled ->
                                scope.launch { runCatching { repository.setActivityEnabled(activity.id, enabled) }.onFailure { message = it.message ?: "Unable to update activity." } }
                            })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Schedule, contentDescription = null, tint = CosmicSecondary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("${sundayFormatTime(activity.startTimeMinutes)} – ${sundayFormatTime(activity.endTimeMinutes)}${if (activity.endTimeMinutes >= 1440) " (+1 day)" else ""}", color = CosmicTextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.weight(1f))
                            Text("${(activity.endTimeMinutes - activity.startTimeMinutes) / 60}h ${(activity.endTimeMinutes - activity.startTimeMinutes) % 60}m", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            IconButton(onClick = { editing = activity; showDialog = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit", tint = CosmicPrimary) }
                            IconButton(onClick = { deleteTarget = activity }) { Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        SundayActivityDialog(activity = editing, onDismiss = { showDialog = false; editing = null }, onSave = { item ->
            scope.launch {
                runCatching { repository.saveActivity(item) }
                    .onSuccess { message = if (item.id == 0) "Sunday activity added." else "Sunday activity updated."; showDialog = false; editing = null }
                    .onFailure { message = it.message ?: "Unable to save activity." }
            }
        })
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Sunday activity?") },
            text = { Text("Delete ${target.title} from your Sunday timetable?") },
            confirmButton = { TextButton(onClick = { scope.launch { runCatching { repository.deleteActivity(target.id) }.onSuccess { message = "Activity deleted." }.onFailure { message = it.message ?: "Unable to delete activity." }; deleteTarget = null } }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }

    message?.let { current ->
        LaunchedEffect(current) { kotlinx.coroutines.delay(2500); if (message == current) message = null }
        Snackbar(modifier = Modifier.padding(16.dp), containerColor = CosmicSurfaceVariant) { Text(current, color = CosmicTextPrimary) }
    }
}

@Composable
private fun SundayActivityDialog(
    activity: SundayTimetableEntity?,
    onDismiss: () -> Unit,
    onSave: (SundayTimetableEntity) -> Unit
) {
    val context = LocalContext.current

    var title by remember(activity) {
        mutableStateOf(activity?.title ?: "")
    }
    var activityType by remember(activity) {
        mutableStateOf(getSundayActivityType(activity?.activityType ?: "Self Study").title)
    }
    var startTime by remember(activity) {
        mutableIntStateOf(activity?.startTimeMinutes ?: 360)
    }
    var endTime by remember(activity) {
        mutableIntStateOf(activity?.endTimeMinutes?.rem(1440) ?: 420)
    }
    var enabled by remember(activity) {
        mutableStateOf(activity?.isEnabled ?: true)
    }
    var categoryExpanded by remember {
        mutableStateOf(false)
    }
    var titleError by remember {
        mutableStateOf(false)
    }

    val selectedType = getSundayActivityType(activityType)

    fun showTimePicker(initialMinutes: Int, onSelected: (Int) -> Unit) {
        val normalized = ((initialMinutes % 1440) + 1440) % 1440
        TimePickerDialog(
            context,
            { _, hour, minute -> onSelected(hour * 60 + minute) },
            normalized / 60,
            normalized % 60,
            false
        ).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        containerColor = CosmicSurface,
        title = {
            Text(
                if (activity == null) "Add Sunday Activity" else "Edit Sunday Activity",
                color = CosmicTextPrimary,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        titleError = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = titleError,
                    label = { Text("Activity name") },
                    placeholder = { Text("e.g. Sociology revision") },
                    shape = RoundedCornerShape(12.dp)
                )

                if (titleError) {
                    Text(
                        "Enter activity name",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                // Category selector styled exactly like the Daily Timetable dialog.
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { categoryExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        color = CosmicBackground,
                        border = BorderStroke(1.dp, CosmicPrimary.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                selectedType.icon,
                                contentDescription = null,
                                tint = CosmicPrimary
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                selectedType.title,
                                modifier = Modifier.weight(1f),
                                color = CosmicTextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            Icon(
                                Icons.Default.ExpandMore,
                                contentDescription = "Select category",
                                tint = CosmicPrimary
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = categoryExpanded,
                        onDismissRequest = { categoryExpanded = false },
                        modifier = Modifier
                            .widthIn(min = 180.dp, max = 250.dp)
                            .background(CosmicSurface)
                    ) {
                        sundayActivityTypes.forEach { type ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        type.title,
                                        color = CosmicTextPrimary,
                                        maxLines = 1
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        type.icon,
                                        contentDescription = null,
                                        tint = CosmicPrimary
                                    )
                                },
                                trailingIcon = {
                                    if (activityType == type.title) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = CosmicPrimary
                                        )
                                    }
                                },
                                onClick = {
                                    activityType = type.title
                                    if (activity == null) {
                                        enabled = type.title != "Classroom Lecture"
                                    }
                                    categoryExpanded = false
                                }
                            )
                        }
                    }
                }

                // Start and end time selectors use the Daily Timetable dialog layout.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            showTimePicker(startTime) { startTime = it }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("START", style = MaterialTheme.typography.labelSmall)
                            Text(
                                sundayFormatTime(startTime),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            showTimePicker(endTime) { endTime = it }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("END", style = MaterialTheme.typography.labelSmall)
                            Text(
                                sundayFormatTime(endTime),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Active on Sundays",
                        color = CosmicTextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it }
                    )
                }

                if (activityType == "Classroom Lecture" && activity == null) {
                    Text(
                        "New classroom lectures start disabled. Turn them on when needed.",
                        color = CosmicTextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isBlank()) {
                        titleError = true
                        return@Button
                    }

                    onSave(
                        SundayTimetableEntity(
                            id = activity?.id ?: 0,
                            title = title.trim(),
                            startTimeMinutes = startTime,
                            endTimeMinutes = endTime,
                            activityType = activityType,
                            countsAsStudy = selectedType.countsAsStudy,
                            sortOrder = activity?.sortOrder ?: startTime,
                            notes = activity?.notes ?: "",
                            isEnabled = enabled,
                            createdAt = activity?.createdAt ?: System.currentTimeMillis(),
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CosmicPrimary,
                    contentColor = CosmicBackground
                )
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = CosmicTextSecondary)
            }
        }
    )
}
