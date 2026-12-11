
package com.cosmotrinity.cosmonavigator.more

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.cosmotrinity.cosmonavigator.data.CosmoDatabase
import com.cosmotrinity.cosmonavigator.data.DataStoreManager
import com.cosmotrinity.cosmonavigator.data.timetable.DailyTimetableRepository
import com.cosmotrinity.cosmonavigator.data.sundaytimetable.SundayTimetableRepository
import com.cosmotrinity.cosmonavigator.data.StoredAspirantGoals
import com.cosmotrinity.cosmonavigator.data.StoredAspirantProfile
import com.cosmotrinity.cosmonavigator.data.backup.CosmoBackupManager
import com.cosmotrinity.cosmonavigator.data.backup.CosmoBackupCategory
import com.cosmotrinity.cosmonavigator.ui.theme.*
import com.cosmotrinity.cosmonavigator.ui.timetable.DailyTimetableEditorScreen
import com.cosmotrinity.cosmonavigator.ui.timetable.SundayTimetableEditorScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class BackupDialog {
    NONE,
    CREATE,
    RESTORE_PASSWORD,
    CONFIRM_RESTORE
}

private const val BACKUP_PASSWORD_LENGTH = 8
private const val COSMONAVIGATOR_WEBSITE_URL = "https://cosmotrinity.com/cosmonavigator"
private const val COSMONAVIGATOR_UPDATE_URL = "https://cosmotrinity.com/cosmonavigator/download/index.html"
private const val COSMONAVIGATOR_SUPPORT_EMAIL = "cosmonavigatorupsc@gmail.com"

private fun isValidBackupPassword(password: String): Boolean {
    return password.length == BACKUP_PASSWORD_LENGTH &&
            password.all { it.isLetterOrDigit() } &&
            password.any { it.isLetter() } &&
            password.any { it.isDigit() }
}

@Composable
fun MoreScreen(
    dataStore: DataStoreManager,
    onProfileClick: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Explicit theme-aware colors prevent password text from becoming low-contrast
    // when the app switches between light and dark mode.
    val backupTextFieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = CosmicTextPrimary,
        unfocusedTextColor = CosmicTextPrimary,
        disabledTextColor = CosmicTextSecondary.copy(alpha = 0.6f),
        cursorColor = CosmicPrimary,
        focusedBorderColor = CosmicPrimary,
        unfocusedBorderColor = CosmicTextSecondary.copy(alpha = 0.55f),
        disabledBorderColor = CosmicTextSecondary.copy(alpha = 0.3f),
        focusedLabelColor = CosmicPrimary,
        unfocusedLabelColor = CosmicTextSecondary,
        focusedPlaceholderColor = CosmicTextSecondary.copy(alpha = 0.85f),
        unfocusedPlaceholderColor = CosmicTextSecondary.copy(alpha = 0.85f),
        focusedTrailingIconColor = CosmicTextSecondary,
        unfocusedTrailingIconColor = CosmicTextSecondary,
        focusedContainerColor = CosmicSurface,
        unfocusedContainerColor = CosmicSurface,
        disabledContainerColor = CosmicSurface
    )

    var showPassword by remember {
        mutableStateOf(false)
    }

    var showConfirmPassword by remember {
        mutableStateOf(false)
    }

    var showTimetableEditor by remember {
        mutableStateOf(false)
    }
    var showSundayTimetableEditor by remember {
        mutableStateOf(false)
    }

    var showDownloadQr by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showHowItWorksDialog by remember { mutableStateOf(false) }
    var showFeedbackDialog by remember { mutableStateOf(false) }
    var feedbackRating by remember { mutableIntStateOf(0) }
    var feedbackMessage by remember { mutableStateOf("") }
    val downloadQrBitmap = remember { createDownloadQrBitmap(COSMONAVIGATOR_WEBSITE_URL) }

    val profile by dataStore.profileFlow.collectAsState(
        initial = StoredAspirantProfile()
    )

    val goals by dataStore.goalsFlow.collectAsState(
        initial = StoredAspirantGoals()
    )

    var profileBitmap by remember {
        mutableStateOf<Bitmap?>(null)
    }

    var dialogMode by remember {
        mutableStateOf(BackupDialog.NONE)
    }

    var password by remember {
        mutableStateOf("")
    }

    var confirmPassword by remember {
        mutableStateOf("")
    }

    var selectedBackupUri by remember {
        mutableStateOf<Uri?>(null)
    }

    var isProcessing by remember {
        mutableStateOf(false)
    }
    val selectedBackupCategories = remember {
        CosmoBackupCategory.entries.toSet()
    }

    val database = remember {
        CosmoDatabase.getDatabase(context)
    }

    val timetableRepository = remember {
        DailyTimetableRepository(
            database.dailyTimetableDao()
        )
    }

    val sundayTimetableRepository = remember {
        SundayTimetableRepository(database.sundayTimetableDao())
    }

    val backupManager = remember {
        CosmoBackupManager(
            context = context,
            database = database,
            dataStore = dataStore
        )
    }

    fun showMessage(message: String) {
        Toast.makeText(
            context,
            message,
            Toast.LENGTH_LONG
        ).show()
    }

    fun shareApp() {
        val shareText = "CosmoNavigator 1.1\nFirst Update Release: 12 December 2026\nDownload the latest version: $COSMONAVIGATOR_WEBSITE_URL"
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "CosmoNavigator 1.1")
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share CosmoNavigator"))
    }

    val saveQrLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        if (uri != null) {
            try {
                val bitmap = downloadQrBitmap
                if (bitmap == null) {
                    showMessage("Unable to generate QR code.")
                } else {
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                    }
                    showMessage("QR code saved successfully.")
                }
            } catch (error: Exception) {
                showMessage(error.message ?: "Unable to save QR code.")
            }
        }
    }

    fun shareQrCode() {
        val bitmap = downloadQrBitmap
        if (bitmap == null) {
            showMessage("Unable to generate QR code.")
            return
        }
        try {
            @Suppress("DEPRECATION")
            val imageUri = MediaStore.Images.Media.insertImage(
                context.contentResolver,
                bitmap,
                "CosmoNavigator_QR",
                "Official CosmoNavigator download QR code"
            )
            if (imageUri.isNullOrBlank()) {
                showMessage("Unable to prepare QR code for sharing.")
                return
            }
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, Uri.parse(imageUri))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share CosmoNavigator QR Code"))
        } catch (error: Exception) {
            showMessage(error.message ?: "Unable to share QR code.")
        }
    }

    fun openSupportEmail() {
        val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:$COSMONAVIGATOR_SUPPORT_EMAIL")
            putExtra(Intent.EXTRA_SUBJECT, "CosmoNavigator Support")
        }
        try {
            context.startActivity(emailIntent)
        } catch (_: Exception) {
            showMessage("No email app found on this device.")
        }
    }

    fun sendFeedbackEmail() {
        if (feedbackRating !in 1..5) {
            showMessage("Please select a star rating from 1 to 5.")
            return
        }

        val stars = buildString {
            repeat(5) { index ->
                append(if (index < feedbackRating) "★" else "☆")
            }
        }

        val emailBody = buildString {
            appendLine("CosmoNavigator App Feedback")
            appendLine()
            appendLine("Rating: $stars ($feedbackRating/5)")
            appendLine("App version: 1.1")
            appendLine()
            appendLine("Feedback:")
            appendLine(feedbackMessage.trim().ifBlank { "No additional comments." })
            appendLine()
            appendLine("Thank you,")
            appendLine("CosmoNavigator User")
        }

        val feedbackIntent = Intent(Intent.ACTION_SEND).apply {
            type = "message/rfc822"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(COSMONAVIGATOR_SUPPORT_EMAIL))
            putExtra(Intent.EXTRA_SUBJECT, "CosmoNavigator Feedback - $stars ($feedbackRating/5)")
            putExtra(Intent.EXTRA_TEXT, emailBody)
        }

        try {
            context.startActivity(
                Intent.createChooser(feedbackIntent, "Send CosmoNavigator Feedback")
            )
            showFeedbackDialog = false
        } catch (_: Exception) {
            showMessage("No compatible email app found. Please install or configure an email app.")
        }
    }

    fun resetBackupDialog() {
        dialogMode = BackupDialog.NONE
        password = ""
        confirmPassword = ""
        selectedBackupUri = null
        showPassword = false
        showConfirmPassword = false
    }

    LaunchedEffect(profile.profileImageUri) {
        profileBitmap = if (profile.profileImageUri != null) {
            withContext(Dispatchers.IO) {
                try {
                    context.contentResolver
                        .openInputStream(
                            Uri.parse(profile.profileImageUri)
                        )
                        ?.use {
                            BitmapFactory.decodeStream(it)
                        }
                } catch (_: Exception) {
                    null
                }
            }
        } else {
            null
        }
    }

    // CREATE BACKUP FILE PICKER

    val createBackupLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument(
                "application/octet-stream"
            )
        ) { uri ->

            if (uri != null) {
                val backupPassword = password.toCharArray()

                scope.launch {
                    isProcessing = true

                    try {
                        backupManager.exportBackup(
                            destination = uri,
                            password = backupPassword,
                            selectedCategories = selectedBackupCategories
                        )

                        showMessage(
                            "Encrypted backup created successfully."
                        )

                    } catch (error: Exception) {
                        showMessage(
                            error.message ?: "Backup creation failed."
                        )

                    } finally {
                        backupPassword.fill('\u0000')
                        isProcessing = false
                        resetBackupDialog()
                    }
                }
            } else {
                resetBackupDialog()
            }
        }

    // RESTORE BACKUP FILE PICKER

    val restoreBackupLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument()
        ) { uri ->

            if (uri != null) {
                try {
                    // OpenDocument grants temporary access. Persist the read
                    // permission so the selected backup remains readable while
                    // the confirmation dialog and restore operation are active.
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )

                    // Validate that Android actually lets this app read the
                    // selected document before showing the restore confirmation.
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        if (input.read() < 0) {
                            throw IllegalStateException("The selected backup file is empty.")
                        }
                    } ?: throw IllegalStateException("Unable to access the selected backup file.")

                    selectedBackupUri = uri
                    dialogMode = BackupDialog.CONFIRM_RESTORE
                } catch (error: Exception) {
                    selectedBackupUri = null
                    resetBackupDialog()
                    showMessage(
                        error.localizedMessage
                            ?: "Unable to access the selected backup file. Please select it again."
                    )
                }
            } else {
                resetBackupDialog()
            }
        }

    // MAIN SCREEN OR TIMETABLE EDITOR

    if (showSundayTimetableEditor) {

        SundayTimetableEditorScreen(
            repository = sundayTimetableRepository,
            onBack = { showSundayTimetableEditor = false }
        )

    } else if (showTimetableEditor) {

        DailyTimetableEditorScreen(
            repository = timetableRepository,
            onBack = {
                showTimetableEditor = false
            }
        )

    } else {

        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CosmicBackground)
                    .verticalScroll(rememberScrollState())
                    .padding(
                        horizontal = 20.dp,
                        vertical = 24.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {

                // HEADER

                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "More",
                        style = MaterialTheme.typography.headlineMedium,
                        color = CosmicTextPrimary,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = "Manage your CosmoNavigator experience",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CosmicTextSecondary
                    )
                }

                // PROFILE CARD

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onProfileClick),
                    shape = RoundedCornerShape(20.dp),
                    color = CosmicSurface
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {

                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(
                                    CosmicPrimary.copy(alpha = 0.15f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (profileBitmap != null) {
                                Image(
                                    bitmap = profileBitmap!!.asImageBitmap(),
                                    contentDescription = "Aspirant profile photo",
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = "Default profile photo",
                                    tint = CosmicPrimary,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = profile.fullName.ifBlank {
                                    "Complete Your Profile"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = CosmicTextPrimary
                            )

                            Text(
                                text = "UPSC CSE ${goals.targetExamYear}",
                                style = MaterialTheme.typography.bodySmall,
                                color = CosmicPrimary
                            )

                            Text(
                                text = profile.preparationStage,
                                style = MaterialTheme.typography.bodySmall,
                                color = CosmicTextSecondary
                            )
                        }

                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = "Edit profile",
                            tint = CosmicTextSecondary
                        )
                    }
                }

                // DAILY ROUTINE

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "DAILY ROUTINE",
                        style = MaterialTheme.typography.labelMedium,
                        color = CosmicTextSecondary
                    )

                    MoreMenuItem(
                        title = "Daily Timetable",
                        subtitle = "Manage your regular daily routine",
                        icon = Icons.Default.Schedule,
                        onClick = { showTimetableEditor = true }
                    )

                    MoreMenuItem(
                        title = "Sunday Timetable",
                        subtitle = "Create a separate Sunday-only routine",
                        icon = Icons.Default.CalendarMonth,
                        onClick = { showSundayTimetableEditor = true }
                    )
                }

                // DATA AND BACKUP

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "DATA & BACKUP",
                        style = MaterialTheme.typography.labelMedium,
                        color = CosmicTextSecondary
                    )

                    MoreMenuItem(
                        title = "Backup & Restore",
                        subtitle = "Create or restore an encrypted backup",
                        icon = Icons.Default.Backup,
                        onClick = {
                            password = ""
                            confirmPassword = ""
                            showPassword = false
                            showConfirmPassword = false
                            dialogMode = BackupDialog.CREATE
                        }
                    )
                }

                // APP SECTION

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "APP",
                        style = MaterialTheme.typography.labelMedium,

                        color = CosmicTextSecondary
                    )

                    MoreMenuItem(
                        title = "Update App",
                        subtitle = "Version 1.1 • First update released 12 December 2026",
                        icon = Icons.Default.CalendarMonth,
                        onClick = {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(COSMONAVIGATOR_UPDATE_URL))
                            )
                        }
                    )

                    MoreMenuItem(
                        title = "Contact Support",
                        subtitle = COSMONAVIGATOR_SUPPORT_EMAIL,
                        icon = Icons.Default.Info,
                        onClick = { openSupportEmail() }
                    )

                    MoreMenuItem(
                        title = "Rate This App & Feedback",
                        subtitle = "Give a 1–5 star rating and share your suggestions",
                        icon = Icons.Default.Info,
                        onClick = {
                            feedbackRating = 0
                            feedbackMessage = ""
                            showFeedbackDialog = true
                        }
                    )

                    MoreMenuItem(
                        title = "How CosmoNavigator Works",
                        subtitle = "Learn how to use the app and its features",
                        icon = Icons.Default.Info,
                        onClick = { showHowItWorksDialog = true }
                    )

                    MoreMenuItem(
                        title = "Privacy Policy",
                        subtitle = "Understand how your data is stored and protected",
                        icon = Icons.Default.Visibility,
                        onClick = { showPrivacyDialog = true }
                    )

                    MoreMenuItem(
                        title = "About CosmoNavigator",
                        subtitle = "Version 1.1 • First update: 12 December 2026",
                        icon = Icons.Default.Info,
                        onClick = { showAboutDialog = true }
                    )
                }

                // SHARE APP
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "SHARE APP",
                        style = MaterialTheme.typography.labelMedium,
                        color = CosmicTextSecondary
                    )

                    MoreMenuItem(
                        title = "Share CosmoNavigator",
                        subtitle = "Share the website download link with others",
                        icon = Icons.Default.Share,
                        onClick = { shareApp() }
                    )

                    MoreMenuItem(
                        title = "Download QR Code",
                        subtitle = "Scan to open the official download website",
                        icon = Icons.Default.QrCode2,
                        onClick = { showDownloadQr = true }
                    )
                }

            }

            FloatingActionButton(
                onClick = { showDownloadQr = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp),
                containerColor = CosmicPrimary,
                contentColor = Color.White
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = "Share or download CosmoNavigator"
                )
            }
        }
    }

    if (showFeedbackDialog) {
        AlertDialog(
            onDismissRequest = { showFeedbackDialog = false },
            containerColor = CosmicSurface,
            title = {
                Text("Rate CosmoNavigator", color = CosmicTextPrimary)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        "How would you rate your experience?",
                        color = CosmicTextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        (1..5).forEach { star ->
                            Text(
                                text = if (star <= feedbackRating) "★" else "☆",
                                color = if (star <= feedbackRating) Color(0xFFFFC247) else CosmicTextSecondary,
                                style = MaterialTheme.typography.headlineLarge,
                                modifier = Modifier
                                    .clickable { feedbackRating = star }
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = when (feedbackRating) {
                            1 -> "Poor"
                            2 -> "Needs improvement"
                            3 -> "Good"
                            4 -> "Very good"
                            5 -> "Excellent"
                            else -> "Tap a star to rate"
                        },
                        color = CosmicPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )

                    OutlinedTextField(
                        value = feedbackMessage,
                        onValueChange = { feedbackMessage = it.take(1500) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Your feedback (optional)") },
                        placeholder = { Text("Tell us what you liked or what we can improve...") },
                        minLines = 3,
                        maxLines = 5
                    )

                    Text(
                        "Your rating and feedback are filled in automatically in an email to $COSMONAVIGATOR_SUPPORT_EMAIL. You do not need to type a subject or message. Just review it and tap Send in your email app.",
                        color = CosmicTextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = feedbackRating in 1..5,
                    onClick = { sendFeedbackEmail() }
                ) {
                    Text("Send Feedback")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFeedbackDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showHowItWorksDialog) {
        AlertDialog(
            onDismissRequest = { showHowItWorksDialog = false },
            containerColor = CosmicSurface,
            title = { Text("How CosmoNavigator Works", color = CosmicTextPrimary) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "CosmoNavigator is an offline-first study companion designed to help UPSC aspirants organise their preparation. Your entries are saved locally on your Android device and remain available without an internet connection.",
                        color = CosmicTextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    AboutFeatureRow(Icons.Default.Person, "1. Set up your profile", "Add your aspirant details and preparation goals.")
                    AboutFeatureRow(Icons.Default.CalendarMonth, "2. Plan your preparation", "Organise subjects, targets, study tasks and exam timelines.")
                    AboutFeatureRow(Icons.Default.Schedule, "3. Manage your routine", "Create daily and Sunday timetables to structure your study hours.")
                    AboutFeatureRow(Icons.Default.FolderOpen, "4. Keep study resources", "Use CosmoVault to organise your notes and study documents on your device.")
                    AboutFeatureRow(Icons.Default.Backup, "5. Back up your data", "Create a password-protected backup file and keep it in a location you control. Restore it when needed.")
                    AboutFeatureRow(Icons.Default.CalendarMonth, "6. Update the app", "Use the official update page to check for newer releases. Internet is needed to open the website and download an update.")
                    Text(
                        "CosmoNavigator does not require an account or cloud sync for its core offline features.",
                        color = CosmicTextPrimary,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showHowItWorksDialog = false }) { Text("Close") }
            }
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            containerColor = CosmicSurface,
            title = { Text("Privacy Policy", color = CosmicTextPrimary) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Effective date: 12 December 2026", color = CosmicPrimary, style = MaterialTheme.typography.labelMedium)
                    Text("CosmoNavigator is designed with an offline-first approach. This policy explains how information is handled when you use the app.", color = CosmicTextSecondary, style = MaterialTheme.typography.bodyMedium)
                    Text("1. Information stored", color = CosmicTextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Profile details, preparation goals, timetable entries, study progress, and information you add to supported app features are stored locally in the app's storage on your device.", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Text("2. No routine server upload", color = CosmicTextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("The app is intended to work without an online account, cloud database, or automatic server synchronisation. Your study information is not intentionally transmitted to CosmoTrinity servers by the app. Internet access may be used when you choose to open the official website, contact support, share the app, or download an update.", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Text("3. Backup and restore", color = CosmicTextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Backups are created on your device as password-protected files. You choose where to save, copy, or share a backup. The app does not automatically upload backup files to a server. Keep your password safe; losing it may prevent restoration. A backup file saved to a cloud-synchronised folder may be handled by that storage provider under its own policy.", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Text("4. Permissions and sharing", color = CosmicTextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Android may ask for access when you select a profile photo, choose a backup file, or save an exported file. These actions are initiated by you. If you use Android's share feature or contact support, information you choose to share is handled by the selected app or service.", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Text("5. Data control and security", color = CosmicTextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("You control the information you enter and the backup files you create. Uninstalling the app or clearing its app data may permanently delete locally stored information unless you have a separate backup. No digital storage method can be guaranteed to be completely secure; protect your device and backup password.", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Text("6. Children's privacy and policy changes", color = CosmicTextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("CosmoNavigator is a general study and productivity app and is not designed to collect personal information from children. This policy may be updated when app features or legal requirements change. The latest policy will be provided with the app or on the official website.", color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
                    Text("Contact: $COSMONAVIGATOR_SUPPORT_EMAIL", color = CosmicPrimary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.clickable { openSupportEmail() })
                    Text("Developer: CosmoTrinity • Er. Abhayraj Patel", color = CosmicTextPrimary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                }
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) { Text("Close") }
            }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            containerColor = CosmicSurface,
            title = {
                Text("About CosmoNavigator 1.1", color = CosmicTextPrimary)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Your UPSC preparation companion — organize your preparation, " +
                                "track progress, and keep your study resources in one place.",
                        color = CosmicTextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    AboutFeatureRow(
                        Icons.Default.Info,
                        "Current Version",
                        "CosmoNavigator 1.1"
                    )
                    AboutFeatureRow(
                        Icons.Default.CalendarMonth,
                        "First Update Release",
                        "Version 1.1 • 12 December 2026"
                    )
                    AboutFeatureRow(
                        Icons.Default.Backup,
                        "Version 1.1 Highlights",
                        "Improved encrypted backup and restore, including profile-photo backup. CosmoVault backup keeps supported folder details and metadata rather than copying stored documents and media files."
                    )
                    AboutFeatureRow(
                        Icons.Default.Visibility,
                        "Privacy-first storage",
                        "Core study data is designed to stay in local device storage, with no automatic cloud synchronisation."
                    )
                    AboutFeatureRow(Icons.Default.Person, "Aspirant Profile", "Keep your profile and preparation details.")
                    AboutFeatureRow(Icons.Default.CalendarMonth, "Study Planner", "Organize UPSC subjects, targets, and preparation tasks.")
                    AboutFeatureRow(Icons.Default.Schedule, "Daily Timetable", "Plan and manage your daily 24-hour routine.")
                    AboutFeatureRow(Icons.Default.Backup, "Encrypted Backup & Restore", "Create password-protected backups and restore your data.")
                    AboutFeatureRow(Icons.Default.FolderOpen, "CosmoVault", "Store and organize notes, PDFs, images, and study documents.")
                    AboutFeatureRow(Icons.Default.Share, "Share & Download", "Share the official app link or scan its download QR code.")
                    AboutFeatureRow(Icons.Default.CalendarMonth, "App Updates", "Always visit the official download page to check and download the latest version.")
                    Text(
                        "Support: $COSMONAVIGATOR_SUPPORT_EMAIL",
                        color = CosmicPrimary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.clickable { openSupportEmail() }
                    )
                    Divider(color = CosmicTextSecondary.copy(alpha = 0.25f))
                    Text(
                        "Developed By Er. Abhayraj Patel ( CosmoTrinity )",
                        color = CosmicTextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        COSMONAVIGATOR_WEBSITE_URL,
                        color = CosmicPrimary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.clickable {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(COSMONAVIGATOR_WEBSITE_URL)))
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text("Close") }
            },
            dismissButton = {
                TextButton(onClick = { shareApp() }) {
                    Icon(Icons.Default.Share, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Share App")
                }
            }
        )
    }

    if (showDownloadQr) {
        AlertDialog(
            onDismissRequest = { showDownloadQr = false },
            containerColor = CosmicSurface,
            title = {
                Text("Download CosmoNavigator", color = CosmicTextPrimary)
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    downloadQrBitmap?.let {
                        Image(
                            bitmap = it.asImageBitmap(),
                            contentDescription = "QR code to download CosmoNavigator",
                            modifier = Modifier.size(220.dp),
                            contentScale = ContentScale.Fit
                        )
                    } ?: Text(
                        "Unable to generate QR code.",
                        color = CosmicTextSecondary
                    )
                    Text(
                        text = "Scan this QR code to visit the official download page.",
                        color = CosmicTextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = COSMONAVIGATOR_WEBSITE_URL,
                        color = CosmicPrimary,
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(
                        onClick = { saveQrLauncher.launch("CosmoNavigator_QR.png") },
                        enabled = downloadQrBitmap != null
                    ) {
                        Text("Download QR")
                    }
                    TextButton(onClick = { shareQrCode() }, enabled = downloadQrBitmap != null) {
                        Text("Share QR")
                    }
                    TextButton(onClick = { shareApp() }) {
                        Text("Share Link")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showDownloadQr = false }) {
                    Text("Close")
                }
            }
        )
    }

    // BACKUP AND RESTORE DIALOGS

    when (dialogMode) {

        // CREATE BACKUP

        BackupDialog.CREATE -> {

            AlertDialog(
                onDismissRequest = {
                    if (!isProcessing) resetBackupDialog()
                },
                shape = RoundedCornerShape(28.dp),
                containerColor = CosmicSurface,
                titleContentColor = CosmicTextPrimary,
                textContentColor = CosmicTextSecondary,
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Backup,
                            contentDescription = null,
                            tint = CosmicPrimary,
                            modifier = Modifier.size(28.dp)
                        )

                        Text(
                            text = "Create Encrypted Backup",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {

                        Text(
                            text = "Create an 8-character alphanumeric password. " +
                                    "You will need this password to restore your backup.",
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Text(
                            text = "BACKUP PASSWORD",
                            style = MaterialTheme.typography.labelSmall,
                            color = CosmicTextSecondary,
                            fontWeight = FontWeight.SemiBold
                        )

                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                    .filter { char -> char.isLetterOrDigit() }
                                    .take(BACKUP_PASSWORD_LENGTH)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = backupTextFieldColors,
                            placeholder = {
                                Text("Enter 8-char password")
                            },
                            visualTransformation = if (showPassword) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        showPassword = !showPassword
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (showPassword) {
                                            Icons.Default.VisibilityOff
                                        } else {
                                            Icons.Default.Visibility
                                        },
                                        contentDescription = if (showPassword) {
                                            "Hide password"
                                        } else {
                                            "Show password"
                                        }
                                    )
                                }
                            },
                            singleLine = true,
                            enabled = !isProcessing
                        )

                        Text(
                            text = "CONFIRM PASSWORD",
                            style = MaterialTheme.typography.labelSmall,
                            color = CosmicTextSecondary,
                            fontWeight = FontWeight.SemiBold
                        )

                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = {
                                confirmPassword = it
                                    .filter { char -> char.isLetterOrDigit() }
                                    .take(BACKUP_PASSWORD_LENGTH)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = backupTextFieldColors,
                            placeholder = {
                                Text("Re-enter your password")
                            },
                            visualTransformation = if (showConfirmPassword) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        showConfirmPassword =
                                            !showConfirmPassword
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (showConfirmPassword) {
                                            Icons.Default.VisibilityOff
                                        } else {
                                            Icons.Default.Visibility
                                        },
                                        contentDescription = if (showConfirmPassword) {
                                            "Hide password"
                                        } else {
                                            "Show password"
                                        }
                                    )
                                }
                            },
                            singleLine = true,
                            enabled = !isProcessing
                        )

                        Text(
                            text = "All supported app data is included automatically. " +
                                    "Backups include your profile photo, text and metadata. CosmoVault documents, PDFs and other files are not included.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CosmicTextSecondary
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = !isProcessing && selectedBackupCategories.isNotEmpty() &&
                                isValidBackupPassword(password) &&
                                isValidBackupPassword(confirmPassword) &&
                                password == confirmPassword,
                        onClick = {
                            if (!isValidBackupPassword(password)) {
                                showMessage(
                                    "Password must contain exactly 8 letters and numbers."
                                )
                            } else if (password != confirmPassword) {
                                showMessage("Passwords do not match.")
                            } else {
                                createBackupLauncher.launch(
                                    "CosmoNavigator_backup.cosmobackup"
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Backup,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Create Backup")
                    }
                },
                dismissButton = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            enabled = !isProcessing,
                            onClick = {
                                password = ""
                                confirmPassword = ""
                                showPassword = false
                                showConfirmPassword = false
                                dialogMode = BackupDialog.RESTORE_PASSWORD
                            }
                        ) {
                            Text("Restore Existing")
                        }

                        TextButton(
                            enabled = !isProcessing,
                            onClick = {
                                resetBackupDialog()
                            }
                        ) {
                            Text("Cancel")
                        }
                    }
                }
            )
        }

        // RESTORE PASSWORD

        BackupDialog.RESTORE_PASSWORD -> {

            AlertDialog(
                onDismissRequest = {
                    if (!isProcessing) resetBackupDialog()
                },
                shape = RoundedCornerShape(28.dp),
                containerColor = CosmicSurface,
                titleContentColor = CosmicTextPrimary,
                textContentColor = CosmicTextSecondary,
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            tint = CosmicPrimary,
                            modifier = Modifier.size(28.dp)
                        )

                        Text(
                            text = "Restore Backup",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "Enter the 8-character password used " +
                                    "when creating this backup."
                        )

                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                    .filter { char -> char.isLetterOrDigit() }
                                    .take(BACKUP_PASSWORD_LENGTH)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = backupTextFieldColors,
                            placeholder = {
                                Text("Enter your 8-character password")
                            },
                            singleLine = true,
                            enabled = !isProcessing,
                            visualTransformation = if (showPassword) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        showPassword = !showPassword
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (showPassword) {
                                            Icons.Default.VisibilityOff
                                        } else {
                                            Icons.Default.Visibility
                                        },
                                        contentDescription = if (showPassword) {
                                            "Hide password"
                                        } else {
                                            "Show password"
                                        }
                                    )
                                }
                            }
                        )

                        Text(
                            text = "Password must contain letters and numbers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CosmicTextSecondary
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = isValidBackupPassword(password) &&
                                !isProcessing,
                        onClick = {
                            restoreBackupLauncher.launch(
                                arrayOf("*/*")
                            )
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Select Backup File")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            resetBackupDialog()
                        }
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }

        // CONFIRM RESTORE

        BackupDialog.CONFIRM_RESTORE -> {

            AlertDialog(
                onDismissRequest = {
                    if (!isProcessing) resetBackupDialog()
                },
                shape = RoundedCornerShape(28.dp),
                containerColor = CosmicSurface,
                titleContentColor = CosmicTextPrimary,
                textContentColor = CosmicTextSecondary,
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            tint = CosmicPrimary,
                            modifier = Modifier.size(28.dp)
                        )

                        Text(
                            text = "Replace Existing Data?",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Restore the supported text and metadata from this backup?", color = CosmicTextSecondary)
                        Text(
                            text = "Matching app data on this device will be replaced. Your profile photo is included; CosmoVault documents, PDFs and Test Performance attachments are not included."
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = !isProcessing && selectedBackupCategories.isNotEmpty(),
                        onClick = {
                            val uri = selectedBackupUri

                            if (uri != null) {
                                val restorePassword =
                                    password.toCharArray()

                                scope.launch {
                                    isProcessing = true

                                    try {
                                        backupManager.restoreBackup(
                                            source = uri,
                                            password = restorePassword,
                                            selectedCategories = selectedBackupCategories
                                        )

                                        showMessage(
                                            "Backup restored successfully. " +
                                                    "Restart the app to refresh all screens."
                                        )

                                    } catch (error: Exception) {
                                        showMessage(
                                            error.message
                                                ?: "Backup restoration failed."
                                        )

                                    } finally {
                                        restorePassword.fill('\u0000')
                                        isProcessing = false
                                        resetBackupDialog()
                                    }
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Restore Backup")
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !isProcessing,
                        onClick = {
                            resetBackupDialog()
                        }
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }

        BackupDialog.NONE -> Unit
    }

    // PROCESSING DIALOG

    if (isProcessing) {
        AlertDialog(
            onDismissRequest = {},
            shape = RoundedCornerShape(24.dp),
            containerColor = CosmicSurface,
            title = {
                Text("Please wait")
            },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator(
                        color = CosmicPrimary
                    )

                    Text("Processing your backup...")
                }
            },
            confirmButton = {}
        )
    }
}



private fun createDownloadQrBitmap(content: String): Bitmap? {
    return try {
        val matrix = QRCodeWriter().encode(
            content,
            BarcodeFormat.QR_CODE,
            640,
            640
        )
        val bitmap = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
        for (x in 0 until 640) {
            for (y in 0 until 640) {
                bitmap.setPixel(
                    x,
                    y,
                    if (matrix[x, y]) android.graphics.Color.BLACK
                    else android.graphics.Color.WHITE
                )
            }
        }
        bitmap
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun AboutFeatureRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(icon, contentDescription = null, tint = CosmicPrimary, modifier = Modifier.size(22.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = CosmicTextPrimary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(description, color = CosmicTextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun MoreMenuItem(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = CosmicSurface
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(46.dp),
                shape = RoundedCornerShape(14.dp),
                color = CosmicPrimary.copy(alpha = 0.15f)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.padding(11.dp),
                    tint = CosmicPrimary
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    color = CosmicTextPrimary,
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    text = subtitle,
                    color = CosmicTextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = CosmicTextSecondary
            )
        }
    }
}
